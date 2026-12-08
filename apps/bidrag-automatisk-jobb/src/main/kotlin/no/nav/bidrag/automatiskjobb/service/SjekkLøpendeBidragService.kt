package no.nav.bidrag.automatiskjobb.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.commons.service.sjablon.Samværsfradrag
import no.nav.bidrag.commons.service.sjablon.SjablonProvider
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregningGrunnlagV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningOrkestratorRequestV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragspliktig
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personIdent
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth

private val log = KotlinLogging.logger {}

@Service
class SjekkLøpendeBidragService(
    private val bidragVedtakConsumer: BidragVedtakConsumer,
    private val hentLøpendeBidragService: HentLøpendeBidragService,
    private val persistenceService: LøpendeBidragSjekkPersistenceService,
) {
    fun sjekkVedtak(
        vedtaksid: Int,
        sjekkPåNytt: Boolean = false,
    ): List<LøpendeBidragAvvikData> {
        if (!sjekkPåNytt && persistenceService.erSjekket(vedtaksid)) {
            log.debug { "Vedtak $vedtaksid er allerede sjekket, hopper over" }
            return emptyList()
        }

        val vedtak = bidragVedtakConsumer.hentVedtak(vedtaksid)
        if (vedtak == null) {
            persistenceService.lagreFeil(vedtaksid, null, "Fant ikke vedtak i bidrag-vedtak")
            return emptyList()
        }

        val saksnummer = vedtak.stønadsendringListe.firstOrNull()?.sak?.verdi ?: UKJENT_SAKSNUMMER

        return try {
            val avvik = sammenlignLøpendeBidrag(vedtak, saksnummer)
            persistenceService.lagreResultat(vedtaksid, saksnummer, avvik)
            if (avvik.isNotEmpty()) {
                log.info { "Fant ${avvik.size} samværsklasse-avvik for vedtak $vedtaksid (sak $saksnummer)" }
            }
            avvik
        } catch (e: Exception) {
            log.error(e) { "Feil ved sjekk av løpende bidrag for vedtak $vedtaksid (sak $saksnummer): ${e.message}" }
            persistenceService.lagreFeil(vedtaksid, saksnummer, e.message ?: e::class.simpleName ?: "Ukjent feil")
            emptyList()
        }
    }

    internal fun sammenlignLøpendeBidrag(
        vedtak: VedtakDto,
        saksnummer: String,
        sjablonSamværsfradrag: List<Samværsfradrag> = SjablonProvider.hentSjablonSamværsfradrag(),
    ): List<LøpendeBidragAvvikData> {
        val gamleLøpendeGrunnlag = vedtak.grunnlagListe
            .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE }
        if (gamleLøpendeGrunnlag.isEmpty()) {
            return emptyList()
        }

        val bpIdent = vedtak.grunnlagListe.bidragspliktig?.personIdent?.let { Personident(it) }
            ?: vedtak.stønadsendringListe.firstOrNull()?.skyldner
            ?: throw IllegalStateException("Mangler bidragspliktig på vedtak ${vedtak.vedtaksid}")

        val personPerReferanse = vedtak.grunnlagListe
            .filter { it.type.name.startsWith("PERSON_") }
            .mapNotNull { grunnlag ->
                runCatching { grunnlag.referanse to grunnlag.innholdTilObjekt<Person>() }.getOrNull()
            }.toMap()

        val gamlePerioder = gamleLøpendeGrunnlag.map { grunnlag ->
            val innhold = grunnlag.innholdTilObjekt<LøpendeBidragPeriode>()
            val barn = grunnlag.gjelderBarnReferanse?.let { personPerReferanse[it] }
            GammelLøpendePeriode(
                periode = innhold.periode,
                saksnummer = innhold.saksnummer.verdi,
                stønadstype = innhold.stønadstype,
                barnIdent = barn?.ident?.verdi,
                barnFødselsdato = barn?.fødselsdato,
                samværsklasse = innhold.samværsklasse,
                løpendeBeløp = innhold.løpendeBeløp,
                valutakode = innhold.valutakode,
                vedtaksid = innhold.vedtaksid,
            )
        }

        val beregningBarn = byggBeregningBarn(vedtak)
        val beregningsperiode = finnBeregningsperiode(gamlePerioder, beregningBarn)
        val request = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarn,
            grunnlagsliste = vedtak.grunnlagListe,
            skalHensyntaLøpendeBidrag = true,
        )

        val nyeLøpendeBidrag = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bpIdent = bpIdent,
            beregningsperiode = beregningsperiode,
            request = request,
        )

        val valutakursTilNok = hentValutakurserTilNok(vedtak.grunnlagListe)

        return finnSamværsklasseAvvik(
            vedtaksid = vedtak.vedtaksid,
            saksnummer = saksnummer,
            gamlePerioder = gamlePerioder,
            nyeLøpendeBidrag = nyeLøpendeBidrag,
            valutakursTilNok = valutakursTilNok,
            sjablonSamværsfradrag = sjablonSamværsfradrag,
        )
    }

    internal fun finnSamværsklasseAvvik(
        vedtaksid: Int,
        saksnummer: String,
        gamlePerioder: List<GammelLøpendePeriode>,
        nyeLøpendeBidrag: List<LøpendeBidragMedBeregning>,
        valutakursTilNok: Map<Valutakode, BigDecimal>,
        sjablonSamværsfradrag: List<Samværsfradrag>,
    ): List<LøpendeBidragAvvikData> {
        val nyePerioder = nyeLøpendeBidrag.flatMap { bidrag ->
            bidrag.periodeListe.map { periode ->
                NyLøpendePeriode(
                    periode = periode.periode,
                    saksnummer = bidrag.sak.verdi,
                    stønadstype = bidrag.type,
                    barnIdent = bidrag.kravhaver.verdi,
                    samværsklasse = periode.beregning?.samværsklasse,
                    løpendeBeløp = periode.løpendeBeløp,
                    valutakode = runCatching { Valutakode.valueOf(periode.valutakode) }.getOrNull(),
                    vedtaksid = periode.beregning?.vedtaksid ?: periode.periodeVedtaksid,
                )
            }
        }

        val avvik = mutableListOf<LøpendeBidragAvvikData>()

        gamlePerioder.forEach { gammel ->
            val matchendeNye = nyePerioder.filter { ny ->
                ny.saksnummer == gammel.saksnummer &&
                    ny.stønadstype == gammel.stønadstype &&
                    (gammel.barnIdent == null || ny.barnIdent == gammel.barnIdent)
            }

            matchendeNye.forEach { ny ->
                val overlapp = snittHalvåpent(gammel.periode, ny.periode) ?: return@forEach
                if (gammel.samværsklasse == ny.samværsklasse) return@forEach

                val samværsfradragGammel = beregnSamværsfradragNok(
                    samværsklasse = gammel.samværsklasse,
                    fødselsdato = gammel.barnFødselsdato,
                    måned = overlapp.fom,
                    sjablonListe = sjablonSamværsfradrag,
                )
                val samværsfradragNy = beregnSamværsfradragNok(
                    samværsklasse = ny.samværsklasse,
                    fødselsdato = gammel.barnFødselsdato,
                    måned = overlapp.fom,
                    sjablonListe = sjablonSamværsfradrag,
                )

                val kursGammel = finnKursTilNok(gammel.valutakode, valutakursTilNok)
                val kursNy = finnKursTilNok(ny.valutakode ?: gammel.valutakode, valutakursTilNok)

                val totalUGammel = beregnTotalUNok(gammel.løpendeBeløp, kursGammel, samværsfradragGammel)
                val totalUNy = beregnTotalUNok(ny.løpendeBeløp, kursNy, samværsfradragNy)
                val totalUDiff = if (totalUGammel != null && totalUNy != null) {
                    (totalUNy - totalUGammel).setScale(2, RoundingMode.HALF_UP)
                } else {
                    null
                }

                avvik.add(
                    LøpendeBidragAvvikData(
                        vedtaksid = vedtaksid,
                        saksnummer = saksnummer,
                        løpendeSaksnummer = gammel.saksnummer,
                        løpendeVedtaksid = ny.vedtaksid ?: gammel.vedtaksid,
                        periodeFom = overlapp.fom.toString(),
                        periodeTom = overlapp.til?.toString(),
                        samværsklasseGammel = gammel.samværsklasse?.name,
                        samværsklasseNy = ny.samværsklasse?.name,
                        valutakode = gammel.valutakode.name,
                        løpendeBeløpGammel = gammel.løpendeBeløp.setScale(2, RoundingMode.HALF_UP),
                        løpendeBeløpNy = ny.løpendeBeløp.setScale(2, RoundingMode.HALF_UP),
                        samværsfradragGammelNok = samværsfradragGammel,
                        samværsfradragNyNok = samværsfradragNy,
                        totalUGammelNok = totalUGammel,
                        totalUNyNok = totalUNy,
                        totalUDiffNok = totalUDiff,
                    ),
                )
            }
        }

        return avvik
    }

    private fun byggBeregningBarn(vedtak: VedtakDto): List<BeregningGrunnlagV2> {
        val søknadsbarnGrunnlag = vedtak.grunnlagListe.filter { it.type == Grunnlagstype.PERSON_SØKNADSBARN }
        return vedtak.stønadsendringListe.mapNotNull { stønadsendring ->
            val barnRef = søknadsbarnGrunnlag
                .firstOrNull { it.personIdent == stønadsendring.kravhaver.verdi }
                ?.referanse
                ?: return@mapNotNull null
            if (stønadsendring.periodeListe.isEmpty()) return@mapNotNull null
            val fom = stønadsendring.periodeListe.minOf { it.periode.fom }
            val til = if (stønadsendring.periodeListe.any { it.periode.til == null }) {
                null
            } else {
                stønadsendring.periodeListe.maxOf { it.periode.til!! }
            }
            val periode = ÅrMånedsperiode(fom = fom, til = til)
            BeregningGrunnlagV2(
                søknadsbarnreferanse = barnRef,
                periode = periode,
                beregningsperiode = periode,
                virkningstidspunkt = fom,
                stønadstype = stønadsendring.type,
            )
        }
    }

    private fun finnBeregningsperiode(
        gamlePerioder: List<GammelLøpendePeriode>,
        beregningBarn: List<BeregningGrunnlagV2>,
    ): ÅrMånedsperiode {
        val allePerioder = gamlePerioder.map { it.periode } + beregningBarn.map { it.beregningsperiode }
        val fom = allePerioder.minOf { it.fom }
        val til = if (allePerioder.any { it.til == null }) {
            null
        } else {
            allePerioder.maxOf { it.til!! }
        }
        return ÅrMånedsperiode(fom = fom, til = til)
    }

    private fun hentValutakurserTilNok(grunnlagListe: List<GrunnlagDto>): Map<Valutakode, BigDecimal> = grunnlagListe
        .filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
        .mapNotNull { runCatching { it.innholdTilObjekt<ValutakursGrunnlag>() }.getOrNull() }
        .flatMap { it.valutakursListe }
        .filter { it.valutakode2 == Valutakode.NOK }
        .associate { it.valutakode1 to it.valutakurs }

    private fun finnKursTilNok(
        valutakode: Valutakode,
        valutakursTilNok: Map<Valutakode, BigDecimal>,
    ): BigDecimal? = if (valutakode == Valutakode.NOK) BigDecimal.ONE else valutakursTilNok[valutakode]

    internal fun beregnSamværsfradragNok(
        samværsklasse: Samværsklasse?,
        fødselsdato: LocalDate?,
        måned: YearMonth,
        sjablonListe: List<Samværsfradrag>,
    ): BigDecimal? {
        if (samværsklasse == null || samværsklasse == Samværsklasse.DELT_BOSTED) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        }
        if (fødselsdato == null) return null

        val dato = måned.atDay(1)
        val gyldigeSjabloner = sjablonListe.filter { sjablon ->
            val fom = sjablon.datoFom ?: return@filter false
            val tom = sjablon.datoTom
            !dato.isBefore(fom) && (tom == null || !dato.isAfter(tom))
        }
        if (gyldigeSjabloner.isEmpty()) return null

        val faktiskAlder = Period.between(
            fødselsdato.withMonth(7).withDayOfMonth(1),
            dato,
        ).years

        val alderTomListe = gyldigeSjabloner.mapNotNull { it.alderTom }.distinct().sorted()
        if (alderTomListe.isEmpty()) return null
        val alderTom = alderTomListe.firstOrNull { faktiskAlder <= it } ?: alderTomListe.last()

        val matchendeSjablon = gyldigeSjabloner
            .filter {
                it.alderTom != null &&
                    it.alderTom!! >= alderTom &&
                    Samværsklasse.fromBisysKode(it.samvaersklasse ?: "") == samværsklasse
            }
            .minByOrNull { it.alderTom!! }
            ?: return null

        return matchendeSjablon.belopFradrag?.setScale(2, RoundingMode.HALF_UP)
    }

    private fun beregnTotalUNok(
        løpendeBeløpValuta: BigDecimal,
        valutakursTilNok: BigDecimal?,
        samværsfradragNok: BigDecimal?,
    ): BigDecimal? {
        if (valutakursTilNok == null || samværsfradragNok == null) return null
        return (løpendeBeløpValuta.multiply(valutakursTilNok) + samværsfradragNok).setScale(2, RoundingMode.HALF_UP)
    }

    private fun snittHalvåpent(
        a: ÅrMånedsperiode,
        b: ÅrMånedsperiode,
    ): ÅrMånedsperiode? {
        val fom = maxOf(a.fom, b.fom)
        val til = when {
            a.til == null -> b.til
            b.til == null -> a.til
            else -> minOf(a.til!!, b.til!!)
        }
        return if (til == null || fom.isBefore(til)) ÅrMånedsperiode(fom = fom, til = til) else null
    }

    companion object {
        private const val UKJENT_SAKSNUMMER = "UKJENT"
    }
}

data class GammelLøpendePeriode(
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val stønadstype: Stønadstype,
    val barnIdent: String?,
    val barnFødselsdato: LocalDate?,
    val samværsklasse: Samværsklasse?,
    val løpendeBeløp: BigDecimal,
    val valutakode: Valutakode,
    val vedtaksid: Int?,
)

private data class NyLøpendePeriode(
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val stønadstype: Stønadstype,
    val barnIdent: String,
    val samværsklasse: Samværsklasse?,
    val løpendeBeløp: BigDecimal,
    val valutakode: Valutakode?,
    val vedtaksid: Int?,
)
