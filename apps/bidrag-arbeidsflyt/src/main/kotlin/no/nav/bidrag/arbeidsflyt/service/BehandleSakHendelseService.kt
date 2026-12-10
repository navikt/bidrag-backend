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
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime

private val LOGGER = KotlinLogging.logger {}

@Service
class BehandleSakHendelseService(
    private val sakConsumer: BidragSakConsumer,
    private val behandlingConsumer: BidragBehandlingConsumer,
    private val bbmConsumer: BidragBBMConsumer,
    private val bidragOppgaveConsumer: BidragOppgaveConsumer,
    private val sakRepository: SakRepository,
) {
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun behandleHendelse(hendelse: SakHendelse) {
        val saksnummer = hendelse.saksnummer.verdi
        val eierfogd = sakConsumer.hentSakUtenCache(saksnummer).eierfogd.verdi
        if (UnleashFeatures.FLYTT_SAKSDATA_VED_ENHETSBYTTE.isEnabled) {
            flyttOppgaverTilEierfogd(saksnummer, eierfogd, hendelse.sporing)
        } else {
            lagreEierfogdUtenFlytting(saksnummer, eierfogd, hendelse.sporing)
        }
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

    private fun lagreEierfogdUtenFlytting(saksnummer: String, eierfogd: String, sporing: Sporingsdata?) {
        val lagretSak = sakRepository.findBySaksnummer(saksnummer)
        when {
            lagretSak == null -> {
                val tidligereEierfogd = forrigeEierfogdFraHistorikk(saksnummer)?.takeIf { it != eierfogd }
                sakRepository.save(
                    Sak(
                        saksnummer = saksnummer,
                        eierfogd = eierfogd,
                        flytterFraEierfogder = setOfNotNull(tidligereEierfogd),
                        sporing = sporing.takeIf { tidligereEierfogd != null },
                    ),
                )
            }

            lagretSak.eierfogd != eierfogd -> {
                val nyeFraEnheter = lagretSak.flytterFraEierfogder + lagretSak.eierfogd
                lagre(lagretSak.copy(eierfogd = eierfogd, flytterFraEierfogder = nyeFraEnheter, sporing = sporing))
            }
        }
    }

    private fun lagre(sak: Sak): Sak = sakRepository.save(sak.copy(endretTidspunkt = LocalDateTime.now()))
}
