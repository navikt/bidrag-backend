package no.nav.bidrag.arbeidsflyt.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.arbeidsflyt.UnleashFeatures
import no.nav.bidrag.arbeidsflyt.consumer.BidragBBMConsumer
import no.nav.bidrag.arbeidsflyt.consumer.BidragBehandlingConsumer
import no.nav.bidrag.arbeidsflyt.consumer.BidragOppgaveConsumer
import no.nav.bidrag.arbeidsflyt.consumer.BidragSakConsumer
import no.nav.bidrag.arbeidsflyt.consumer.FlyttBehandlingerVedEnhetsbytteRequest
import no.nav.bidrag.arbeidsflyt.consumer.FlyttOppgaverVedEnhetsbytteRequest
import no.nav.bidrag.arbeidsflyt.consumer.FlyttSøknaderVedEnhetsbytteRequest
import no.nav.bidrag.arbeidsflyt.persistence.entity.Sak
import no.nav.bidrag.arbeidsflyt.persistence.repository.SakRepository
import no.nav.bidrag.domene.enums.sak.Tilgangstype
import no.nav.bidrag.transport.felles.Sporingsdata
import no.nav.bidrag.transport.sak.SakHendelse
import no.nav.bidrag.transport.sak.SakKafkaHendelsestype
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime

private val LOGGER = KotlinLogging.logger {}

enum class SakHendelseResultat {
    FERDIG,
    VENTER_PÅ_FLYTTING,
}

@Service
class BehandleSakHendelseService(
    private val sakConsumer: BidragSakConsumer,
    private val behandlingConsumer: BidragBehandlingConsumer,
    private val bbmConsumer: BidragBBMConsumer,
    private val bidragOppgaveConsumer: BidragOppgaveConsumer,
    private val sakRepository: SakRepository,
) {
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun behandleHendelse(hendelse: SakHendelse): SakHendelseResultat {
        val saksnummer = hendelse.saksnummer.verdi
        val eierfogd = sakConsumer.hentSakUtenCache(saksnummer).eierfogd.verdi
        val resultat = if (UnleashFeatures.SAKSHENDELSER.isEnabled) {
            flyttOppgaverTilEierfogd(saksnummer, eierfogd, hendelse.sporing)
            SakHendelseResultat.FERDIG
        } else {
            lagreEierfogdUtenFlytting(saksnummer, eierfogd, hendelse.sporing)
        }
        if (hendelse.hendelsestype == SakKafkaHendelsestype.OPPRETTELSE) {
            check(resultat == SakHendelseResultat.FERDIG) { "Opprettelse av oppgave i sak $saksnummer venter på flytting" }
            bidragOppgaveConsumer.opprettSøknadsoppgave(
                saksnummer = saksnummer,
                brukerident = hendelse.sporing?.brukerident,
                enhetsnummer = hendelse.sporing?.enhetsnummer,
            )
        }
        return resultat
    }

    private fun flyttOppgaverTilEierfogd(saksnummer: String, eierfogd: String, sporing: Sporingsdata?) {
        val lagretSak = sakRepository.findBySaksnummer(saksnummer)
            ?: sakRepository.save(Sak(saksnummer = saksnummer, eierfogd = forrigeEierfogdFraHistorikk(saksnummer) ?: eierfogd))
        val flytterFraEierfogder = lagretSak.flytterFraEierfogder + lagretSak.eierfogd - eierfogd
        if (flytterFraEierfogder.isEmpty()) return
        val sporingForFlytting = if (lagretSak.eierfogd == eierfogd) lagretSak.sporing else sporing
        val sak = lagre(
            lagretSak.copy(
                eierfogd = eierfogd,
                flytterFraEierfogder = flytterFraEierfogder,
                sporing = sporingForFlytting,
            ),
        )
        bbmConsumer.flyttSøknaderVedEnhetsbytte(
            FlyttSøknaderVedEnhetsbytteRequest(saksnummer, flytterFraEierfogder, eierfogd),
        )
        behandlingConsumer.flyttBehandlingerVedEnhetsbytte(
            FlyttBehandlingerVedEnhetsbytteRequest(saksnummer, flytterFraEierfogder, eierfogd),
        )
        bidragOppgaveConsumer.flyttOppgaverVedEnhetsbytte(
            FlyttOppgaverVedEnhetsbytteRequest(saksnummer, flytterFraEierfogder, eierfogd, sporingForFlytting),
        )
        LOGGER.info { "Flyttet behandlinger, søknader og oppgaver i sak $saksnummer fra enhetene $flytterFraEierfogder til $eierfogd" }
        lagre(sak.copy(flytterFraEierfogder = emptySet(), sporing = null))
    }

    private fun forrigeEierfogdFraHistorikk(saksnummer: String): String? = sakConsumer.hentFogdhistorikk(saksnummer)
        .filter { it.type == Tilgangstype.EIER }
        .filter { it.tilgangTomDato?.isBefore(LocalDate.now().minusDays(1)) == false }
        .maxByOrNull { it.tilgangId }
        ?.enhetsnummer

    private fun lagreEierfogdUtenFlytting(saksnummer: String, eierfogd: String, sporing: Sporingsdata?): SakHendelseResultat {
        val lagretSak = sakRepository.findBySaksnummer(saksnummer)
        if (lagretSak == null) {
            sakRepository.save(Sak(saksnummer = saksnummer, eierfogd = eierfogd))
            return SakHendelseResultat.FERDIG
        }

        val harVentendeFlytting = lagretSak.flytterFraEierfogder.isNotEmpty()
        val resultat = if (harVentendeFlytting) SakHendelseResultat.VENTER_PÅ_FLYTTING else SakHendelseResultat.FERDIG
        if (lagretSak.eierfogd == eierfogd) return resultat

        val fraEnheter = if (harVentendeFlytting) lagretSak.flytterFraEierfogder + lagretSak.eierfogd else emptySet()
        lagre(
            lagretSak.copy(
                eierfogd = eierfogd,
                flytterFraEierfogder = fraEnheter,
                sporing = if (harVentendeFlytting) sporing else null,
            ),
        )
        return resultat
    }

    private fun lagre(sak: Sak): Sak = sakRepository.save(sak.copy(endretTidspunkt = LocalDateTime.now()))
}
