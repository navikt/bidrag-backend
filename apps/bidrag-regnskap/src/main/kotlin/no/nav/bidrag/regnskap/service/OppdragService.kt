package no.nav.bidrag.regnskap.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.IdentIkkeKjentIPdlException
import no.nav.bidrag.commons.util.IdentUtils
import no.nav.bidrag.commons.util.SjekkForNyIdent
import no.nav.bidrag.commons.util.builder
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Ident
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.regnskap.UnleashFeatures
import no.nav.bidrag.regnskap.consumer.BidragSakConsumer
import no.nav.bidrag.regnskap.dto.patch.OppdaterUtsattTilDatoRequest
import no.nav.bidrag.regnskap.dto.vedtak.Hendelse
import no.nav.bidrag.regnskap.persistence.entity.Oppdrag
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.YearMonth

private val LOGGER = KotlinLogging.logger { }

@Service
class OppdragService(
    private val persistenceService: PersistenceService,
    private val oppdragsperiodeService: OppdragsperiodeService,
    private val konteringService: KonteringService,
    private val bidragSakConsumer: BidragSakConsumer,
    private val personhendelseService: PersonhendelseService,
    private val identConsumer: IdentConsumer,
    private val endreMottakerService: EndreMottakerService,
) {

    @Transactional
    fun lagreHendelse(hendelse: Hendelse, erEngangsbeløp: Boolean = false): Int? {
        val oppdrag = hentOppdrag(hendelse)

        return lagreEllerOppdaterOppdrag(oppdrag, hendelse, erEngangsbeløp)
    }

    fun lagreEllerOppdaterOppdrag(hentetOppdrag: Oppdrag?, hendelse: Hendelse, erEngangsbeløp: Boolean): Int? {
        // Dette er en edge case hvor vedtak som inneholder gebyrfritak, eller andre stønadstyper som kun blir sendt inn med avslag, kommer med beløp null og ikke eksisterer fra før av. Disse skal ikke opprettes.
        if (hentetOppdrag == null && hendelse.periodeListe.all { it.beløp == null || it.beløp.compareTo(BigDecimal.ZERO) == 0 }) { //
            LOGGER.info { "Hendelse for vedtak: ${hendelse.vedtakId} har fått fritak for ${hendelse.type}" }
            return null
        }

        val erOppdatering = hentetOppdrag != null
        val mottakerErEndret = erOppdatering && hentetOppdrag.mottakerIdent != hendelse.mottakerIdent
        val oppdrag = hentetOppdrag ?: opprettOppdrag(hendelse)

        if (hendelse.periodeListe.isNotEmpty()) {
            val sisteOverførtePeriode = persistenceService.finnSisteOverførtePeriode()

            // For oppdateringer på engangsbeløp skal fra og til dato være lik det opprinnelige engangsbeløpet.
            if (erOppdatering && erEngangsbeløp) {
                settNyPeriodeFraOgTilDatoForOppdateringPåEngangsbeløp(hendelse, hentetOppdrag)
            }

            behandlePerioder(hendelse, oppdrag, erOppdatering, sisteOverførtePeriode)
        }

        oppdatererVerdierPåOppdrag(hendelse, oppdrag)
        val oppdragId = persistenceService.lagreOppdrag(oppdrag)

        if (mottakerErEndret && (!erEngangsbeløp || hendelse.vedtakType == Vedtakstype.ENDRING_MOTTAKER)) {
            if (UnleashFeatures.ENDRE_MOTTAKER.isEnabled) {
                endreMottakerService.opprettEndreMottaker(
                    vedtakId = hendelse.vedtakId,
                    sakId = hendelse.sakId,
                    barnIdent = checkNotNull(hendelse.kravhaverIdent) { "Mangler kravhaver på mottakerendring for vedtak ${hendelse.vedtakId}" },
                    nyMottakerIdent = hendelse.mottakerIdent,
                )
            } else {
                LOGGER.warn { "Endring av mottaker er ikke slått på enda!" }
            }
        }

        LOGGER.debug { "Oppdrag med ID: $oppdragId er ${if (erOppdatering) "oppdatert." else "opprettet."}" }

        return oppdragId
    }

    private fun behandlePerioder(
        hendelse: Hendelse,
        oppdrag: Oppdrag,
        erOppdatering: Boolean,
        sisteOverførtePeriode: YearMonth,
    ) {
        hendelse.periodeListe.forEach { periode ->
            val oppdragsperiode = oppdragsperiodeService.opprettNyOppdragsperiode(hendelse, periode, oppdrag)

            if (erOppdatering) {
                konteringService.opprettKorreksjonskonteringer(oppdrag, oppdragsperiode, sisteOverførtePeriode, hendelse)
                konteringService.opprettManglendeKonteringerVedOppstartAvOpphørtOppdragsperiode(
                    oppdrag,
                    oppdragsperiode,
                    sisteOverførtePeriode,
                    hendelse,
                )
            }
            oppdragsperiodeService.oppdaterAktivTilDato(oppdrag, oppdragsperiode.periodeFra)
            oppdrag.oppdragsperioder = oppdrag.oppdragsperioder.plus(oppdragsperiode)
            konteringService.opprettNyeKonteringerPåOppdragsperiode(
                oppdragsperiode,
                hendelse,
                sisteOverførtePeriode,
            )
        }
    }

    private fun settNyPeriodeFraOgTilDatoForOppdateringPåEngangsbeløp(hendelse: Hendelse, hentetOppdrag: Oppdrag?) {
        hendelse.periodeListe.forEach {
            it.periodeFomDato = hentetOppdrag!!.oppdragsperioder.first().periodeFra
            it.periodeTilDato = hentetOppdrag.oppdragsperioder.first().periodeTil
        }
    }

    private fun hentOppdrag(hendelse: Hendelse): Oppdrag? {
        if (hendelse.referanse != null && hendelse.omgjørVedtakId != null) {
            return persistenceService.hentOppdragPåReferanseOgOmgjørVedtakId(hendelse.referanse, hendelse.omgjørVedtakId)
        } else if (hendelse.referanse == null) {
            var oppdragPåUnikeIdentifikatorer = persistenceService.hentOppdragPaUnikeIdentifikatorer(
                hendelse.type,
                hendelse.kravhaverIdent,
                hendelse.skyldnerIdent,
                hendelse.sakId,
            )

            if (oppdragPåUnikeIdentifikatorer == null) {
                val kravhaversIdenter = hendelse.kravhaverIdent?.let { alleIdenter(it) } ?: emptyList()
                val skyldnersIdenter = alleIdenter(hendelse.skyldnerIdent)

                for (skyldner in skyldnersIdenter) {
                    for (kravhaver in kravhaversIdenter) {
                        secureLogger.info { "Søker oppdrag på historiske identer. Kravhaver: $kravhaver, Skyldner: $skyldner" }
                        oppdragPåUnikeIdentifikatorer = persistenceService.hentOppdragPaUnikeIdentifikatorer(
                            hendelse.type,
                            kravhaver,
                            skyldner,
                            hendelse.sakId,
                        )
                        if (oppdragPåUnikeIdentifikatorer != null) {
                            if (kravhaver != hendelse.kravhaverIdent) {
                                LOGGER.info { "Kravhaver har fått ny ident, forsøker å oppdatere eksisterende kravhavere før oppdrag hentes på nytt." }
                                personhendelseService.oppdaterKravhaver(kravhaver, hendelse.kravhaverIdent!!)
                            }
                            if (skyldner != hendelse.skyldnerIdent) {
                                LOGGER.info { "Skyldner har fått ny ident, forsøker å oppdatere eksisterende skyldnere før oppdrag hentes på nytt." }
                                personhendelseService.oppdaterSkyldner(skyldner, hendelse.skyldnerIdent)
                            }
                            return oppdragPåUnikeIdentifikatorer
                        }
                    }
                }
            }
            return oppdragPåUnikeIdentifikatorer
        }
        return null
    }

    /**
     * Alle identene til personen fra bidrag-person. Identer som ikke er personidenter (for eksempel samhandler eller NAV), brukes som de er.
     * Kjenner ikke PDL identen, finnes det ingen andre identer å søke på, og bare den gitte identen brukes. Svarer ikke bidrag-person,
     * kastes feilen, slik at hendelsen prøves på nytt.
     */
    private fun alleIdenter(ident: String): List<String> {
        if (!Ident(ident).erPersonIdent()) return listOf(ident)
        return try {
            KanoniskPersonidentitet.builder(identConsumer).ident(ident).build().alle.map { it.verdi }
        } catch (e: IdentIkkeKjentIPdlException) {
            LOGGER.warn { "PDL kjenner ikke identen. Søker oppdrag bare på den gitte identen." }
            listOf(ident)
        }
    }

    private fun opprettOppdrag(hendelse: Hendelse): Oppdrag {
        LOGGER.debug { "Fant ikke eksisterende oppdrag for vedtakID: ${hendelse.vedtakId}. Opprettet nytt oppdrag.." }
        return Oppdrag(
            stønadType = hendelse.type,
            sakId = hendelse.sakId,
            kravhaverIdent = hendelse.kravhaverIdent,
            skyldnerIdent = hendelse.skyldnerIdent,
            gjelderIdent = bidragSakConsumer.hentBmFraSak(hendelse.sakId),
            mottakerIdent = hendelse.mottakerIdent,
            utsattTilDato = hendelse.utsattTilDato,
        )
    }

    fun oppdatererVerdierPåOppdrag(hendelse: Hendelse, oppdrag: Oppdrag) {
        oppdrag.endretTidspunkt = LocalDateTime.now()
        // Utsatt til dato skal ikke kunne forkortes eller fjernes om først satt via vedtak
        if (oppdrag.utsattTilDato == null || hendelse.utsattTilDato?.isAfter(oppdrag.utsattTilDato) == true) {
            oppdrag.utsattTilDato = hendelse.utsattTilDato
        }
        oppdrag.mottakerIdent = hendelse.mottakerIdent
        oppdrag.gjelderIdent = bidragSakConsumer.hentBmFraSak(hendelse.sakId)
        oppdrag.kravhaverIdent = hendelse.kravhaverIdent
        oppdrag.skyldnerIdent = hendelse.skyldnerIdent
    }

    @Transactional
    fun patchMottaker(saksnummer: Saksnummer, @SjekkForNyIdent kravhaver: Personident, mottaker: Personident) {
        val oppdragPåSaksnummerOgKravhaver = persistenceService.hentOppdragPåSaksnummerOgKravhaver(saksnummer, kravhaver)

        val stønadstyperSomSkalOppdatereMedBmEllerRm = arrayOf(
            Stønadstype.FORSKUDD.name,
            Stønadstype.BIDRAG18AAR.name,
            Stønadstype.BIDRAG.name,
            Stønadstype.OPPFOSTRINGSBIDRAG.name,
            Stønadstype.MOTREGNING.name,
            Engangsbeløptype.SÆRBIDRAG.name,
            Engangsbeløptype.SÆRTILSKUDD.name,
            Engangsbeløptype.SAERTILSKUDD.name,
            Engangsbeløptype.ETTERGIVELSE.name,
            Engangsbeløptype.DIREKTE_OPPGJØR.name,
            Engangsbeløptype.DIREKTE_OPPGJOR.name,
        )

        val stønaderSomSkalOppdatereTilNavIdent = arrayOf(
            Engangsbeløptype.GEBYR_MOTTAKER.name,
            Engangsbeløptype.GEBYR_SKYLDNER.name,
            Engangsbeløptype.TILBAKEKREVING.name,
            Engangsbeløptype.ETTERGIVELSE_TILBAKEKREVING.name,
        )

        oppdragPåSaksnummerOgKravhaver.forEach { oppdrag ->
            when (oppdrag.stønadType) {
                in stønadstyperSomSkalOppdatereMedBmEllerRm -> {
                    oppdrag.mottakerIdent = mottaker.verdi
                }

                in stønaderSomSkalOppdatereTilNavIdent -> {
                    oppdrag.mottakerIdent = IdentUtils.NAV_TSS_IDENT
                }

                Stønadstype.EKTEFELLEBIDRAG.name -> {
                    oppdrag.mottakerIdent = oppdrag.kravhaverIdent ?: ""
                }
            }
        }
    }

    @Transactional
    fun oppdaterUtsattTilDato(oppdaterUtsattTilDatoRequest: OppdaterUtsattTilDatoRequest): Int? {
        val oppdrag = persistenceService.hentOppdrag(oppdaterUtsattTilDatoRequest.oppdragsid) ?: return null

        oppdrag.utsattTilDato = oppdaterUtsattTilDatoRequest.nyUtsattTilDato

        return oppdrag.oppdragId
    }
}
