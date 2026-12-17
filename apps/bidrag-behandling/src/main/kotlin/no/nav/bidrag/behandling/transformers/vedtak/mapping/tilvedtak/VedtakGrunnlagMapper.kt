package no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak

import com.fasterxml.jackson.databind.node.POJONode
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.PrivatAvtale
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.dto.v2.vedtak.FatteVedtakRequestDto
import no.nav.bidrag.behandling.fantIkkeFødselsdatoTilSøknadsbarn
import no.nav.bidrag.behandling.fantIkkeRolleISak
import no.nav.bidrag.behandling.service.BarnebidragGrunnlagInnhenting
import no.nav.bidrag.behandling.service.BeregningEvnevurderingService
import no.nav.bidrag.behandling.service.PersonService
import no.nav.bidrag.behandling.transformers.beregning.EvnevurderingBeregningResultat
import no.nav.bidrag.behandling.transformers.beregning.ValiderBeregning
import no.nav.bidrag.behandling.transformers.dato18ÅrsBidrag
import no.nav.bidrag.behandling.transformers.erBidrag
import no.nav.bidrag.behandling.transformers.erDirekteAvslag
import no.nav.bidrag.behandling.transformers.erForskudd
import no.nav.bidrag.behandling.transformers.erTattOppEtterForskotteringslovenMedLøpendeBidrag
import no.nav.bidrag.behandling.transformers.filtrerOgJusterFraVirkningstidspunkt
import no.nav.bidrag.behandling.transformers.filtrerUtPrivatAvtalerSomIkkeErInnenforBeregningsperiode
import no.nav.bidrag.behandling.transformers.finnEksisterendeVedtakMedOpphør
import no.nav.bidrag.behandling.transformers.finnEksisterendeVedtakMedOpphørForRolle
import no.nav.bidrag.behandling.transformers.grunnlag.manglerRolleIGrunnlag
import no.nav.bidrag.behandling.transformers.grunnlag.mapAinntekt
import no.nav.bidrag.behandling.transformers.grunnlag.tilGrunnlagsreferanse
import no.nav.bidrag.behandling.transformers.grunnlag.tilInnhentetGrunnlagInntekt
import no.nav.bidrag.behandling.transformers.grunnlag.valider
import no.nav.bidrag.behandling.transformers.hentGrunnlagBeløpshistorikkForRolle
import no.nav.bidrag.behandling.transformers.hentNesteEtterfølgendeVedtak
import no.nav.bidrag.behandling.transformers.konverterTilStønadDto
import no.nav.bidrag.behandling.transformers.løperPeriodeEtterEldsteVirkningstidspunkt
import no.nav.bidrag.behandling.transformers.maxOfNullable
import no.nav.bidrag.behandling.transformers.minOfNullable
import no.nav.bidrag.behandling.transformers.tilInntektberegningDto
import no.nav.bidrag.behandling.transformers.tilType
import no.nav.bidrag.behandling.vedtakmappingFeilet
import no.nav.bidrag.beregn.barnebidrag.BeregnGebyrApi
import no.nav.bidrag.beregn.barnebidrag.BeregnIndeksreguleringPrivatAvtaleApi
import no.nav.bidrag.beregn.barnebidrag.utils.tilDto
import no.nav.bidrag.beregn.core.BeregnApi
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Beregningstype
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erAvvisning
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erDirekteAvslag
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.vedtak.BeregnTil
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragssak
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningOrkestratorRequest
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.OmgjøringOrkestratorGrunnlag
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.OmgjøringorkestratorManuellAldersjustering
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningGebyr
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragsmottaker
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragspliktig
import no.nav.bidrag.transport.behandling.felles.grunnlag.erPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerBasertPåFremmedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåFremmedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnGrunnlagSomErReferertAv
import no.nav.bidrag.transport.behandling.felles.grunnlag.gebyrBeløp
import no.nav.bidrag.transport.behandling.felles.grunnlag.gebyrDelberegningSumInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.sluttberegningGebyr
import no.nav.bidrag.transport.behandling.felles.grunnlag.tilPersonreferanse
import no.nav.bidrag.transport.felles.toCompactString
import no.nav.bidrag.transport.felles.toLocalDate
import no.nav.bidrag.transport.felles.toYearMonth
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.RolleDto
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.collections.emptyList

fun Behandling.finnSkalInnkrevesPeriode(søknadsbarnRolle: Rolle): List<ÅrMånedsperiode> = if (innkrevingstype == Innkrevingstype.UTEN_INNKREVING && !søknadsbarnRolle.erRevurderingsbarn) {
    val beløpshistorikk = hentGrunnlagBeløpshistorikkForRolle(søknadsbarnRolle, false).konverterTilStønadDto() ?: return emptyList()
    val sistePeriode = beløpshistorikk.periodeListe.maxByOrNull { it.periode.fom }
    val virkningstidspunkt = søknadsbarnRolle.virkningstidspunktRolle.toYearMonth()
    val beregnTil = søknadsbarnRolle.finnBeregnTil()
    val perioderFraVirkningstidspunkt =
        beløpshistorikk.periodeListe
            .map { it.periode }
            .filtrerOgJusterFraVirkningstidspunkt(ÅrMånedsperiode(virkningstidspunkt.toLocalDate(), søknadsbarnRolle.opphørsdato))
    val harPerioderUtenInnkreving =
        perioderFraVirkningstidspunkt
            .inneholderPerioderUtenInnkreving(virkningstidspunkt, beregnTil)
    if (sistePeriode?.periode?.til != null && sistePeriode.periode.til!! <= beregnTil && !harPerioderUtenInnkreving) {
        emptyList()
    } else {
        perioderFraVirkningstidspunkt
    }
} else if (søknadsbarnRolle.erRevurderingsbarn) {
    val beløpshistorikk = hentGrunnlagBeløpshistorikkForRolle(søknadsbarnRolle, false).konverterTilStønadDto() ?: return emptyList()
    val førstePeriodeFom =
        beløpshistorikk.periodeListe
            .minByOrNull { it.periode.fom }
            ?.periode
            ?.fom
    val virkningstidspunkt = maxOf(søknadsbarnRolle.virkningstidspunktRolle.toYearMonth(), søknadsbarnRolle.finnBeregnFra())
    val perioderFraVirkningstidspunkt =
        beløpshistorikk.periodeListe
            .map { it.periode }
            .filtrerOgJusterFraVirkningstidspunkt(
                ÅrMånedsperiode(
                    virkningstidspunkt.toLocalDate(),
                    if (søknadsbarnRolle.opphørsdato != null) {
                        maxOfNullable(søknadsbarnRolle.opphørsdato, virkningstidspunkt.toLocalDate())
                    } else {
                        null
                    },
                ),
            )

    val harPerioderUtenInnkreving =
        perioderFraVirkningstidspunkt
            .inneholderPerioderUtenInnkreving(virkningstidspunkt, søknadsbarnRolle.finnBeregnTil())
    // Hvis det skal innkreves fra virkningtidspunkt så returnerer metoden null mtp at det er med innkreving
    // Dette brukes for å innkreve deler av periodene
    if (førstePeriodeFom == null || !harPerioderUtenInnkreving) {
        emptyList()
    } else {
        perioderFraVirkningstidspunkt
            .map {
                ÅrMånedsperiode(
                    it.fom,
                    minOfNullable(it.til, søknadsbarnRolle.opphørsdato?.toYearMonth()) ?: it.til,
                )
            }.slåSammenEtterfølgendePerioder()
    }
} else {
    emptyList()
}

internal fun List<ÅrMånedsperiode>.inneholderPerioderUtenInnkreving(
    fraOgMed: YearMonth,
    tilOgMed: YearMonth,
): Boolean {
    var nesteMånedSomMåDekkes = fraOgMed
    val relevantePerioder =
        sortedBy { it.fom }
            .filter { periode ->
                periode.til == null || periode.til!! > fraOgMed
            }

    for ((fom, til) in relevantePerioder) {
        if (fom > nesteMånedSomMåDekkes) {
            return true
        }

        if (til == null) {
            return false
        }

        if (til > nesteMånedSomMåDekkes) {
            nesteMånedSomMåDekkes = til
        }

        if (nesteMånedSomMåDekkes > tilOgMed) {
            return false
        }
    }

    return nesteMånedSomMåDekkes <= tilOgMed
}

internal fun List<ÅrMånedsperiode>.slåSammenEtterfølgendePerioder(): List<ÅrMånedsperiode> {
    if (isEmpty()) {
        return emptyList()
    }

    val sammenslåttePerioder = mutableListOf<ÅrMånedsperiode>()

    sortedBy { it.fom }.forEach { periode ->
        val forrigePeriode = sammenslåttePerioder.lastOrNull()
        if (forrigePeriode == null) {
            sammenslåttePerioder.add(periode)
        } else if (forrigePeriode.til == null || forrigePeriode.til == periode.fom) {
            sammenslåttePerioder[sammenslåttePerioder.lastIndex] =
                ÅrMånedsperiode(
                    forrigePeriode.fom,
                    when {
                        forrigePeriode.til == null || periode.til == null -> null
                        else -> maxOf(forrigePeriode.til!!, periode.til!!)
                    },
                )
        } else {
            sammenslåttePerioder.add(periode)
        }
    }

    return sammenslåttePerioder
}

fun Behandling.finnInnkrevesFraDato(søknadsbarnRolle: Rolle) = finnSkalInnkrevesPeriode(søknadsbarnRolle).firstOrNull()?.fom

fun Behandling.finnBeregningsperiode() = ÅrMånedsperiode(
    eldsteVirkningstidspunkt,
    finnBeregnTilDato(),
)

fun Behandling.finnBeregnTilDato() = if (erBidrag()) {
    søknadsbarn.maxOf { finnBeregnTilDatoBehandling(it) }
} else {
    finnBeregnTilDatoBehandling()
}

fun Rolle.finnBeregnTil(): YearMonth = when (rolletype) {
    Rolletype.BARN -> behandling.finnBeregnTilDatoBehandling(this).toYearMonth()

    Rolletype.BIDRAGSMOTTAKER ->
        behandling.søknadsbarn
            .filter { it.bidragsmottaker != null && it.bidragsmottaker?.ident == ident }
            .maxOfOrNull { behandling.finnBeregnTilDatoBehandling(it).toYearMonth() }
            ?: behandling.finnBeregnTilDato().toYearMonth()

    Rolletype.BIDRAGSPLIKTIG -> behandling.finnBeregnTilDato().toYearMonth()

    Rolletype.REELMOTTAKER -> throw IllegalArgumentException("Skal ikke beregne for Reel mottaker")

    Rolletype.FEILREGISTRERT -> throw IllegalArgumentException("Skal ikke beregne for feilregistrerte roller")
}

fun Rolle.finnBeregnFra(): YearMonth = when (rolletype) {
    Rolletype.BIDRAGSMOTTAKER ->
        behandling.søknadsbarn
            .filter { it.bidragsmottaker != null && it.bidragsmottaker?.ident == ident }
            .minOfOrNull { it.finnBeregnFra() }
            ?: behandling.eldsteVirkningstidspunkt.toYearMonth()

    Rolletype.BIDRAGSPLIKTIG ->
        behandling.søknadsbarn
            .minOfOrNull { it.finnBeregnFra() }
            ?: behandling.eldsteVirkningstidspunkt.toYearMonth()

    Rolletype.BARN -> {
        val beregnFra = virkningstidspunkt?.toYearMonth() ?: behandling.virkningstidspunktEllerSøktFomDato.toYearMonth()
        if (behandling.erIForholdsmessigFordeling) {
            val eldsteVirkningstidspunkt = behandling.eldsteVirkningstidspunkt.toYearMonth()
            val brukHistorikkFraVedtakSomSkalOmgjøres = when {
                // I lesemodus er vedtakets historikk mappet som ordinært grunnlag.
                behandling.lesemodusVedtak != null -> false

                behandling.erKlageEllerOmgjøring -> true

                else -> false
            }

            val bidragsperioder = behandling
                .hentGrunnlagBeløpshistorikkForRolle(this, brukHistorikkFraVedtakSomSkalOmgjøres)
                ?.konverterTilStønadDto()
                ?.periodeListe
                ?.filter { it.beløp != null }
                ?.map { it.periode }
                ?: emptyList()

            val privatAvtalePerioder = behandling.privatAvtale
                .find { it.gjelderPerson(ident!!, stønadstype) }
                ?.perioderMedBidrag()
                ?: emptyList()

            (bidragsperioder + privatAvtalePerioder)
                .filter { behandling.løperPeriodeEtterEldsteVirkningstidspunkt(it) }
                .minOfOrNull { maxOf(it.fom, eldsteVirkningstidspunkt) }
                ?.takeIf { it.isBefore(beregnFra) }
                ?.let { return it }
        }
        return beregnFra
    }

    Rolletype.REELMOTTAKER -> throw IllegalArgumentException("Skal ikke beregne for Reel mottaker")

    Rolletype.FEILREGISTRERT -> throw IllegalArgumentException("Skal ikke beregne for feilregistrerte roller")
}

private fun PrivatAvtale.perioderMedBidrag(): List<ÅrMånedsperiode> = valgtVedtakFraNav
    ?.perioder
    ?.filter { it.beløp != null }
    ?.map { it.periode }
    ?: perioderInnkreving.map { it.tilÅrMånedsperiode() }

fun Behandling.finnBeregnTilDatoBehandling(
    søknadsbarnRolle: Rolle? = null,
    senesteBeregnTil: LocalDate? = null,
    opphørsdato: YearMonth? = søknadsbarnRolle?.opphørsdato?.toYearMonth() ?: globalOpphørsdatoYearMonth,
): LocalDate {
    val beregnTil =
        if (tilType() == TypeBehandling.SÆRBIDRAG) {
            virkningstidspunkt!!.plusMonths(1).withDayOfMonth(1)
        } else if (erBidrag() && erKlageEllerOmgjøring && omgjøringsdetaljer?.omgjortVedtakstidspunktListe?.isNotEmpty() == true) {
            val opprinneligVedtakstidspunkt =
                omgjøringsdetaljer?.sisteVedtakstidspunktBeregnetUtNåværendeMåned
                    ?: omgjøringsdetaljer?.omgjortVedtakstidspunktListe!!.min()
            val omgjortVedtakVedtakstidspunkt =
                omgjøringsdetaljer?.omgjortVedtakVedtakstidspunkt ?: opprinneligVedtakstidspunkt
            val opprinneligVedtakstidspunktBeregnTil = opprinneligVedtakstidspunkt.plusMonths(1).withDayOfMonth(1).toLocalDate()
            val omgjortVedtakstidspunktBeregnTil = omgjortVedtakVedtakstidspunkt.plusMonths(1).withDayOfMonth(1).toLocalDate()
            when (søknadsbarnRolle?.beregnTil) {
                BeregnTil.INNEVÆRENDE_MÅNED -> {
                    utledBeregnTilDato(
                        søknadsbarnRolle.virkningstidspunkt ?: virkningstidspunkt!!,
                        opphørsdato,
                        senesteBeregnTil = senesteBeregnTil,
                        søknadsbarnRolle = søknadsbarnRolle,
                    )
                }

                BeregnTil.ETTERFØLGENDE_MANUELL_VEDTAK -> {
                    val nesteVirkningstidspunkt = hentNesteEtterfølgendeVedtak(søknadsbarnRolle)?.virkningstidspunkt?.atDay(1)
                    if (nesteVirkningstidspunkt == null || virkningstidspunkt!! >= nesteVirkningstidspunkt) {
                        utledBeregnTilDato(
                            søknadsbarnRolle.virkningstidspunkt ?: virkningstidspunkt!!,
                            opphørsdato,
                            omgjortVedtakstidspunktBeregnTil,
                            søknadsbarnRolle = søknadsbarnRolle,
                        )
                    } else {
                        utledBeregnTilDato(
                            søknadsbarnRolle.virkningstidspunkt ?: virkningstidspunkt!!,
                            opphørsdato,
                            nesteVirkningstidspunkt,
                            søknadsbarnRolle = søknadsbarnRolle,
                        )
                    }
                }

                else -> {
                    val virkningstidspunkt = søknadsbarnRolle?.virkningstidspunkt ?: this.virkningstidspunkt!!
                    val avslag = søknadsbarnRolle?.avslag
                    val erDirekteAvslag = avslag != null && !avslag.erAvvisning() && avslag.erDirekteAvslag()
                    // Ordinære barn skal alltid ha minst én måned å beregne. Direkte avslag beregnes til virkningstidspunktet
                    if (virkningstidspunkt > opprinneligVedtakstidspunktBeregnTil ||
                        (virkningstidspunkt == opprinneligVedtakstidspunktBeregnTil && !erDirekteAvslag)
                    ) {
                        // Revurderingsbarn så kan opphørsdato være før virkningstidspunkt. Feks hvis bidraget har opphørt før virkning men
                        // har løpende bidrag fra eldste virkningstidspunkt
                        minOfNullable(opphørsdato?.toLocalDate(), virkningstidspunkt.plusMonths(1).withDayOfMonth(1))!!
                    } else if (søknadsbarnRolle == null) {
                        finnBeregnTilDato()
                    } else {
                        utledBeregnTilDato(
                            virkningstidspunkt,
                            opphørsdato,
                            opprinneligVedtakstidspunktBeregnTil,
                            senesteBeregnTil = senesteBeregnTil,
                            søknadsbarnRolle = søknadsbarnRolle,
                        )
                    }
                }
            }
        } else if (erForskudd()) {
            utledBeregnTilDato(virkningstidspunkt!!)
        } else {
            utledBeregnTilDato(
                søknadsbarnRolle?.virkningstidspunkt ?: virkningstidspunkt!!,
                opphørsdato,
                senesteBeregnTil = senesteBeregnTil,
                søknadsbarnRolle = søknadsbarnRolle,
            )
        }

    return if (søknadsbarnRolle != null && søknadsbarnRolle.stønadstype == Stønadstype.BIDRAG &&
        søknadsbarnRolle.fødselsdato.dato18ÅrsBidrag.isBefore(beregnTil)
    ) {
        søknadsbarnRolle.fødselsdato.dato18ÅrsBidrag
    } else {
        beregnTil
    }
}

private fun utledBeregnTilDato(
    virkningstidspunkt: LocalDate,
    opphørsdato: YearMonth? = null,
    opprinneligVedtakstidspunkt: LocalDate? = null,
    senesteBeregnTil: LocalDate? = null,
    søknadsbarnRolle: Rolle? = null,
): LocalDate {
    val avslagskode = søknadsbarnRolle?.avslag
    val beregnTilUtenAvslag =
        opprinneligVedtakstidspunkt
            ?: maxOf(senesteBeregnTil ?: YearMonth.now().plusMonths(1).atDay(1), virkningstidspunkt.plusMonths(1).withDayOfMonth(1))
    return if (avslagskode != null && !avslagskode.erAvvisning() && avslagskode.erDirekteAvslag()) {
        val eksisterendeOpphør = søknadsbarnRolle.finnEksisterendeVedtakMedOpphørForRolle()
        // Hvis saksbehandler velger direkte avslag så skal beregn til være virkningstidspunkt fordi etter virkningstidspunkt så opphører bidraget
        // Men hvis det finnes opphør før virkningstidspunktet så skal det ikke være nødvendig å beregne etter det
        maxOfNullable(eksisterendeOpphør?.opphørsdato, maxOf(søknadsbarnRolle.finnBeregnFra().toLocalDate(), virkningstidspunkt))!!
    } else if (avslagskode != null && avslagskode.erAvvisning()) {
        // Avvisning kan bare velges hvis det allerede er et vedtak med opphør på rollen. Derfor hentes opphørsdato fra eksisterende vedtak
        val eksisterendeOpphør = søknadsbarnRolle.finnEksisterendeVedtakMedOpphørForRolle()
        // Default til beregnTilUtenAvslag. Grunnen til det er at hvis avvisning ble valgt ved opprettelse av behandling
        eksisterendeOpphør?.opphørsdato ?: opphørsdato?.atDay(1) ?: søknadsbarnRolle.finnBeregnFra().toLocalDate()
    } else if (opphørsdato == null || opphørsdato.isAfter(YearMonth.now().plusMonths(1))) {
        beregnTilUtenAvslag
    } else if (opprinneligVedtakstidspunkt != null) {
        minOf(opprinneligVedtakstidspunkt, opphørsdato.atDay(1))
    } else {
        opphørsdato.atDay(1)
    }
}

@Component
class VedtakGrunnlagMapper(
    val mapper: BehandlingTilGrunnlagMappingV2,
    val validering: ValiderBeregning,
    private val beregningEvnevurderingService: BeregningEvnevurderingService,
    private val barnebidragGrunnlagInnhenting: BarnebidragGrunnlagInnhenting,
    private val personService: PersonService,
    private val beregnGebyrApi: BeregnGebyrApi,
) {
    fun Behandling.tilSærbidragAvslagskode() = validering.run { tilSærbidragAvslagskode() }

    fun Behandling.tilPersonobjekter(søknadsbarnRolle: Rolle? = null) = mapper.run { tilPersonobjekter(søknadsbarnRolle) }

    fun List<BidragssakDto>.hentRolleMedFnr(fnr: String): RolleDto = flatMap { it.roller }.filter { it.type != Rolletype.REELMOTTAKER }.firstOrNull {
        nyesteIdentEllerSøkt(it.fødselsnummer?.verdi) == nyesteIdentEllerSøkt(fnr)
    }
        ?: fantIkkeRolleISak(joinToString { it.saksnummer.verdi }, fnr)

    fun BidragssakDto.hentRolleMedFnr(fnr: String): RolleDto = roller.filter { it.type != Rolletype.REELMOTTAKER }.firstOrNull {
        nyesteIdentEllerSøkt(it.fødselsnummer?.verdi) == nyesteIdentEllerSøkt(fnr)
    }
        ?: fantIkkeRolleISak(saksnummer.verdi, fnr)

    private fun nyesteIdentEllerSøkt(ident: String?) = ident?.let { personService.hentNyesteIdent(it) ?: Personident(it) }

    fun Behandling.byggGrunnlagForAvslagUgyldigUtgifter() = mapper.run {
        listOf(
            tilPersonobjekter() + byggGrunnlagUtgiftsposter() +
                byggGrunnlagUtgiftDirekteBetalt() +
                byggGrunnlagUtgiftMaksGodkjentBeløp(),
            byggGrunnlagGenereltAvslag(),
        )
    }

    private fun Behandling.gebyrGrunnlagslisteDefaultVerdi(rolle: Rolle) = beregnetInntekterGrunnlagForRolle(rolle, avslag != null || erAvslagForAlle)

    fun beregnGebyr(
        behandling: Behandling,
        rolle: Rolle,
        grunnlagsliste: List<GrunnlagDto> = behandling.gebyrGrunnlagslisteDefaultVerdi(rolle),
        referanse: String? = null,
    ): BeregnGebyrResultat {
        if (behandling.lesemodusVedtak != null && behandling.grunnlagslisteFraVedtak != null && referanse != null) {
            val grunnlagGebyr = behandling.grunnlagslisteFraVedtak!!
                .filtrerOgKonverterBasertPåFremmedReferanse<SluttberegningGebyr>(Grunnlagstype.SLUTTBEREGNING_GEBYR, rolle.tilGrunnlagsreferanse())
            val grunnlagGebyrForReferanse = grunnlagGebyr.find { it.referanse.endsWith(referanse) } ?: grunnlagGebyr.firstOrNull()
            val delberegningSumInntekt = grunnlagGebyrForReferanse?.let {
                behandling.grunnlagslisteFraVedtak!!.finnGrunnlagSomErReferertAv(Grunnlagstype.DELBEREGNING_SUM_INNTEKT, grunnlagGebyrForReferanse.grunnlag).toList()
                    .innholdTilObjekt<DelberegningSumInntekt>()
                    .maxByOrNull { it.barnetillegg ?: BigDecimal.ZERO }
            }
            return BeregnGebyrResultat(
                skattepliktigInntekt =
                delberegningSumInntekt?.skattepliktigInntekt ?: BigDecimal.ZERO,
                maksBarnetillegg = delberegningSumInntekt?.barnetillegg,
                resultatkode = grunnlagGebyrForReferanse?.innhold?.tilResultatkode() ?: Resultatkode.GEBYR_FRITATT,
                beløpGebyrsats = if (grunnlagGebyrForReferanse?.innhold?.ilagtGebyr == true) behandling.grunnlagslisteFraVedtak!!.gebyrBeløp!! else BigDecimal.ZERO,
                grunnlagsreferanseListeEngangsbeløp = emptyList(),
                ilagtGebyr = grunnlagGebyrForReferanse?.innhold?.ilagtGebyr ?: false,
                grunnlagsliste = behandling.grunnlagslisteFraVedtak ?: emptyList(),
                ikkeFørstegangsfastsettelse = grunnlagGebyrForReferanse?.innhold?.ikkeFørstegangsfastsettelse ?: false,
            )
        }
        val grunnlagGebyr = (if (behandling.erAvslagForAlle) (behandling.gebyrGrunnlagslisteDefaultVerdi(rolle) + grunnlagsliste) else grunnlagsliste).toMutableList()
        if (behandling.erAvslagForAlle) {
            grunnlagGebyr.addAll(
                behandling.grunnlag
                    .toList()
                    .mapAinntekt(behandling.tilPersonobjekter())
                    .filter { it.gjelderReferanse == rolle.tilGrunnlagsreferanse() },
            )
            grunnlagGebyr.addAll(
                behandling.grunnlag
                    .toList()
                    .tilInnhentetGrunnlagInntekt(behandling.tilPersonobjekter())
                    .filter { it.gjelderReferanse == rolle.tilGrunnlagsreferanse() },
            )
        }
        val gebyrBeregning = beregnGebyrApi.beregnGebyr(
            grunnlagGebyr,
            rolle.tilGrunnlagsreferanse(),
            referanse,
            ikkeFørstegangsfastsettelse =
            behandling.erTattOppEtterForskotteringslovenMedLøpendeBidrag(
                søknadsid = referanse?.let { rolle.gebyrSøknader.find { gebyrSøknad -> gebyrSøknad.referanse == it }?.søknadsid },
            ),
        )
        val delberegningSumInntekt = gebyrBeregning.gebyrDelberegningSumInntekt
        val delberegningSummInntektGrunnlag = gebyrBeregning.filtrerBasertPåFremmedReferanse(Grunnlagstype.DELBEREGNING_SUM_INNTEKT, rolle.tilGrunnlagsreferanse()).firstOrNull()
        return BeregnGebyrResultat(
            skattepliktigInntekt =
            delberegningSumInntekt?.skattepliktigInntekt ?: BigDecimal.ZERO,
            maksBarnetillegg = delberegningSumInntekt?.barnetillegg,
            resultatkode = gebyrBeregning.sluttberegningGebyr!!.innhold.tilResultatkode(),
            beløpGebyrsats = gebyrBeregning.gebyrBeløp!!,
            grunnlagsreferanseListeEngangsbeløp =
            listOfNotNull(
                gebyrBeregning.sluttberegningGebyr!!.referanse,
                delberegningSummInntektGrunnlag?.referanse,
            ),
            ilagtGebyr = gebyrBeregning.sluttberegningGebyr!!.innhold.ilagtGebyr,
            grunnlagsliste = (gebyrBeregning + grunnlagGebyr).distinct(),
            ikkeFørstegangsfastsettelse = gebyrBeregning.sluttberegningGebyr!!.innhold.ikkeFørstegangsfastsettelse,
        )
    }

    fun Behandling.beregnetInntekterGrunnlagForRolle(rolle: Rolle, taMed12MndInntektHvisIngenValgt: Boolean): List<GrunnlagDto> {
        val inntektGrunnlag = tilInntektberegningDto(rolle, taMed12MndInntektHvisIngenValgt)
        val inntektsperioder =
            mapper.run {
                tilGrunnlagInntekt(
                    personobjekter = tilPersonobjekter(),
                    inkluderAlle = true,
                )
            }.filter { it.gjelderReferanse == rolle.tilGrunnlagsreferanse() }

        return inntektsperioder +
            BeregnApi()
                .beregnInntekt(inntektGrunnlag)
                .inntektPerBarnListe
                .flatMap { beregningBarn ->
                    beregningBarn.summertInntektListe.map { sumInntekt ->
                        GrunnlagDto(
                            referanse = "${Grunnlagstype.DELBEREGNING_SUM_INNTEKT}_${rolle.tilGrunnlagsreferanse()}_${sumInntekt.periode.fom.toLocalDate()}${sumInntekt.periode.til?.toCompactString()?.let { "_$it" } ?: ""}",
                            type = Grunnlagstype.DELBEREGNING_SUM_INNTEKT,
                            innhold = POJONode(sumInntekt),
                            gjelderReferanse = rolle.tilGrunnlagsreferanse(),
                            gjelderBarnReferanse = beregningBarn.inntektGjelderBarn?.ident,
                            grunnlagsreferanseListe = inntektsperioder.map { it.referanse }.distinct(),
                        )
                    }
                }
    }

    fun tilBeregnetPrivatAvtale(
        behandling: Behandling,
        gjelderBarn: Rolle,
    ): List<GrunnlagDto> {
        return if (behandling.grunnlagslisteFraVedtak.isNullOrEmpty()) {
            val privatAvtaler =
                behandling.privatAvtale
                    .filtrerUtPrivatAvtalerSomIkkeErInnenforBeregningsperiode()
            val privatAvtaleBarn = privatAvtaler.find { it.gjelderPerson(gjelderBarn.ident ?: "", gjelderBarn.stønadstype) }
            if (privatAvtaler.isEmpty() || privatAvtaleBarn == null || privatAvtaleBarn.perioderInnkreving.isEmpty()) {
                return emptyList()
            }
            val grunnlag =
                byggGrunnlagForBeregningPrivatAvtale(
                    behandling,
                    gjelderBarn,
                )

            val beregningResutlat =
                BeregnIndeksreguleringPrivatAvtaleApi()
                    .beregnIndeksreguleringPrivatAvtale(grunnlag)
            (beregningResutlat + grunnlag.grunnlagListe).toSet().toList()
        } else {
            val personGrunnlag = behandling.grunnlagslisteFraVedtak!!.hentPerson(gjelderBarn.ident, gjelderBarn.stønadstype)
            behandling.grunnlagslisteFraVedtak!!.filter {
                it.erPerson() || it.gjelderBarnReferanse == personGrunnlag!!.referanse
            }
        }
    }

    fun byggGrunnlagForBeregningPrivatAvtale(
        behandling: Behandling,
        person: Rolle,
    ): BeregnGrunnlag {
        mapper.run {
            behandling.run {
                val privatAvtale = behandling.privatAvtale.find { it.gjelderPerson(person.ident!!, person.stønadstype) }!!
                val minPeriode =
                    privatAvtale.perioderInnkreving.minOfOrNull { it.fom } ?: vedtakmappingFeilet("Mangler periode for privat avtale")
                val maxPeriode = privatAvtale.perioderInnkreving.maxBy { it.fom }.tom
                val personobjekter = tilPersonobjekter(person)
                val privatavtaleGrunnlag = tilPrivatAvtaleGrunnlag(personobjekter, person)

                val personObjekt = personobjekter.hentPerson(person.ident)!!
                val beregnFraDato = minOf(eldsteVirkningstidspunkt, minPeriode)
                val opphørsdato = person.opphørsdatoYearMonth ?: maxPeriode?.toYearMonth()
                val beregningTilDato = finnBeregnTilDatoBehandling(person)
                return BeregnGrunnlag(
                    periode =
                    ÅrMånedsperiode(
                        beregnFraDato,
                        maxOfNullable(beregnFraDato, beregningTilDato),
                    ),
                    opphørsdato = opphørsdato,
                    stønadstype = stonadstype ?: Stønadstype.BIDRAG,
                    søknadsbarnReferanse = personObjekt.referanse,
                    grunnlagListe = (personobjekter + privatavtaleGrunnlag).toSet().toList(),
                )
            }
        }
    }

    fun byggGrunnlagForSimuleringPrivatAvtale(
        behandling: Behandling,
        grunnlagsliste: Set<GrunnlagDto>,
    ): Set<GrunnlagDto> = mapper.run {
        behandling.run {
            tilPrivatAvtaleGrunnlag(grunnlagsliste)
        }
    }

    fun byggGrunnlagForBeregning(
        behandling: Behandling,
        søknadsbarnRolle: Rolle,
        endeligBeregning: Boolean = true,
        inkluderAlleSøknadsbarn: Boolean = true,
        simulerBeregning: Boolean = false,
        skalFatteVedtakForRevurderingsbarn: Boolean? = null,
        inkluderLøpendeBidrag: Boolean = true,
    ): BidragsberegningOrkestratorRequest {
        mapper.run {
            behandling.run {
                val beregnFraDato =
                    if (erBidrag()) {
                        søknadsbarnRolle.finnBeregnFra().toLocalDate()
                    } else {
                        behandling.eldsteVirkningstidspunkt
                    }

                val beregningTilDato = finnBeregnTilDatoBehandling(søknadsbarnRolle)
                val opphørsdato =
                    if (søknadsbarnRolle.avslag != null && søknadsbarnRolle.avslag!!.erAvvisning()) {
                        finnEksisterendeVedtakMedOpphør(søknadsbarnRolle)?.opphørsdato ?: søknadsbarnRolle.virkningstidspunkt ?: søknadsbarnRolle.opphørsdato ?: beregnFraDato
                    } else if (søknadsbarnRolle.avslag != null) {
                        beregningTilDato
                    } else {
                        søknadsbarnRolle.opphørsdato
                    }
                val beregningsperiode =
                    ÅrMånedsperiode(
                        minOf(beregnFraDato, beregningTilDato),
                        beregningTilDato,
                    )
                val søknadsbarn = søknadsbarnRolle.tilGrunnlagPerson()

                val personobjekter = tilPersonobjekter(søknadsbarnRolle, inkluderAlleSøknadsbarn)
                val grunnlagBeregning =
                    if (erDirekteAvslag() && erBidrag()) {
                        BeregnGrunnlag(
                            periode = beregningsperiode,
                            stønadstype = søknadsbarnRolle.stønadstype ?: stonadstype ?: Stønadstype.BIDRAG,
                            opphørsdato = søknadsbarnRolle.opphørsdatoYearMonth,
                            søknadsbarnReferanse = søknadsbarn.referanse,
                            grunnlagListe =
                            (
                                personobjekter + byggGrunnlagSøknad() +
                                    byggGrunnlagVirkningsttidspunkt(grunnlagFraBeregning = personobjekter.map { it.tilDto() })
                                ).toList(),
                        )
                    } else {
                        val bostatusBarn = tilGrunnlagBostatus(personobjekter)
                        val inntekter = tilGrunnlagInntekt(personobjekter, søknadsbarn, inkluderAlle = false)
                        val simulertGrunnlag =
                            if (simulerBeregning) {
                                tilGrunnlagInntektSimulering(personobjekter) + tilGrunnlagSamværSimulering()
                            } else {
                                emptySet()
                            }
                        val grunnlagsliste =
                            (
                                personobjekter + bostatusBarn + inntekter + byggGrunnlagSøknad() + byggGrunnlagVirkningsttidspunkt() +
                                    byggGrunnlagVarsletHjemmel() + simulertGrunnlag
                                ).toMutableSet()

                        when (tilType()) {
                            TypeBehandling.FORSKUDD -> {
                                grunnlagsliste.addAll(
                                    tilGrunnlagSivilstand(
                                        personobjekter.bidragsmottaker ?: manglerRolleIGrunnlag(Rolletype.BIDRAGSMOTTAKER, id),
                                    ),
                                )
                            }

                            TypeBehandling.SÆRBIDRAG -> {
                                grunnlagsliste.add(tilGrunnlagUtgift())
                                grunnlagsliste.addAll(byggGrunnlagSærbidragRimeligÅInnvilge())
                                if (inkluderLøpendeBidrag) {
                                    val grunnlagLøpendeBidrag =
                                        beregningEvnevurderingService
                                            .hentLøpendeBidragForBehandling(behandling)
                                            .tilGrunnlagDto(grunnlagsliste)
                                    grunnlagsliste.addAll(grunnlagLøpendeBidrag)
                                }
                            }

                            TypeBehandling.BIDRAG, TypeBehandling.BIDRAG_18_ÅR -> {
                                grunnlagsliste.addAll(byggGrunnlagLøpendeBidragForholdsmessigFordeling(grunnlagsliste))
                                grunnlagsliste.addAll(tilPrivatAvtaleGrunnlag(grunnlagsliste, søknadsbarnRolle))
                                grunnlagsliste.addAll(
                                    opprettMidlertidligPersonobjekterBMsbarn(grunnlagsliste.filter { it.erPerson() }.toSet()),
                                )
                                grunnlagsliste.addAll(tilGrunnlagUnderholdskostnad(grunnlagsliste))
                                grunnlagsliste.addAll(tilGrunnlagSamvær(søknadsbarn))

                                grunnlagsliste.addAll(barnebidragGrunnlagInnhenting.byggGrunnlagBeløpshistorikk(this, søknadsbarnRolle))
                            }
                        }
                        BeregnGrunnlag(
                            periode = beregningsperiode,
                            stønadstype = søknadsbarnRolle.stønadstype ?: stonadstype ?: Stønadstype.BIDRAG,
                            opphørsdato = opphørsdato?.toYearMonth(),
                            søknadsbarnReferanse = søknadsbarn.referanse,
                            grunnlagListe = grunnlagsliste.toSet().toList(),
                        )
                    }
                val klageBeregning =
                    if (behandling.erKlageEllerOmgjøring && behandling.erBidrag()) {
                        val innkrevesFraPeriode = behandling.finnInnkrevesFraDato(søknadsbarnRolle)?.let { ÅrMånedsperiode(it, null) }
                        val etterfølgendeVedtak = hentNesteEtterfølgendeVedtak(søknadsbarnRolle)
                        val innkrevingstype = søknadsbarnRolle.innkrevingstype ?: behandling.innkrevingstype
                        val skalInnkreves =
                            innkrevingstype == Innkrevingstype.MED_INNKREVING || etterfølgendeVedtak != null ||
                                (innkrevesFraPeriode != null && innkrevesFraPeriode.overlapper(beregningsperiode))
                        OmgjøringOrkestratorGrunnlag(
                            stønad = behandling.tilStønadsid(søknadsbarnRolle),
                            påklagetVedtakId = behandling.omgjøringsdetaljer?.omgjørVedtakId!!,
                            omgjørVedtakId = behandling.omgjøringsdetaljer?.opprinneligVedtakId!!,
                            gjelderKlage = behandling.vedtakstype == Vedtakstype.KLAGE,
                            skalInnkreves = skalInnkreves,
                            erBeregningsperiodeLøpende =
                            søknadsbarnRolle.beregnTil == BeregnTil.INNEVÆRENDE_MÅNED || søknadsbarnRolle.erDirekteAvslag,
                            gjelderParagraf35c =
                            listOf(
                                Behandlingstype.PARAGRAF_35_C,
                                Behandlingstype.PARAGRAF_35_C_BEGRENSET_SATS,
                            ).contains(behandling.søknadstype),
                            skalFatteVedtakForRevurderingsbarn = skalFatteVedtakForRevurderingsbarn,
                            manuellAldersjustering =
                            søknadsbarnRolle.grunnlagFraVedtakListe
                                .filter { it.aldersjusteringForÅr != null && (it.vedtak != null || it.grunnlagFraOmgjøringsvedtak) }
                                .map {
                                    OmgjøringorkestratorManuellAldersjustering(
                                        it.aldersjusteringForÅr!!,
                                        it.vedtak,
                                        it.grunnlagFraOmgjøringsvedtak,
                                    )
                                },
                        )
                    } else {
                        null
                    }
                return BidragsberegningOrkestratorRequest(
                    beregnGrunnlag = grunnlagBeregning,
                    omgjøringOrkestratorGrunnlag = klageBeregning,
                    erDirekteAvslag = erDirekteAvslag(),
                    beregningstype =
                    when {
                        behandling.erKlageEllerOmgjøring -> {
                            if (endeligBeregning) {
                                Beregningstype.OMGJØRING_ENDELIG
                            } else {
                                Beregningstype.OMGJØRING
                            }
                        }

                        else -> {
                            Beregningstype.BIDRAG
                        }
                    },
                )
            }
        }
    }

    fun Behandling.byggGrunnlagForVedtak(
        personobjekterFraBeregning: MutableSet<GrunnlagDto> = mutableSetOf(),
        byggForRoller: List<Rolle> = this.søknadsbarn,
    ): Set<GrunnlagDto> {
        mapper.run {
            val søknadsbarn = byggForRoller.filter { it.rolletype == Rolletype.BARN }
            val bidragsmottaker = byggForRoller.find { it.rolletype == Rolletype.BIDRAGSMOTTAKER }
            val personobjekter =
                (tilPersonobjekter(søknadsbarn = søknadsbarn, bidragsmottaker = bidragsmottaker) + personobjekterFraBeregning).toSet()
            val bostatus = tilGrunnlagBostatus(personobjekter)
            val personobjekterMedHusstandsmedlemmer =
                (personobjekter + bostatus.husstandsmedlemmer()).toMutableSet()
            val innhentetGrunnlagListe = byggInnhentetGrunnlag(personobjekterMedHusstandsmedlemmer, byggForRoller)
            val inntekter = tilGrunnlagInntekt(personobjekter, byggForRoller = byggForRoller)

            val grunnlagListe = (personobjekter + bostatus + inntekter + innhentetGrunnlagListe).toMutableSet()
            when (tilType()) {
                TypeBehandling.FORSKUDD -> {
                    grunnlagListe.addAll(
                        tilGrunnlagSivilstand(
                            personobjekter.bidragsmottaker ?: manglerRolleIGrunnlag(Rolletype.BIDRAGSMOTTAKER, id),
                        ),
                    )
                }

                TypeBehandling.SÆRBIDRAG -> {
                    grunnlagListe.addAll(
                        byggGrunnlagUtgiftsposter() + byggGrunnlagUtgiftDirekteBetalt() + byggGrunnlagUtgiftMaksGodkjentBeløp(),
                    )
                }

                TypeBehandling.BIDRAG -> {
                    grunnlagListe.addAll(tilGrunnlagBarnetilsyn(true, byggForRoller))
                    grunnlagListe.addAll(
                        byggGrunnlagManuelleVedtak(personobjekter.map { it.tilDto() }),
                    )
                }

                else -> {}
            }
            return grunnlagListe.toSet()
        }
    }

    fun Behandling.byggGrunnlagGenereltAvslag(
        request: FatteVedtakRequestDto? = null,
        bleFFTrukket: Boolean = false,
    ): Set<GrunnlagDto> {
        val grunnlagListe = (byggGrunnlagNotaterDirekteAvslag() + byggGrunnlagSøknad()).toMutableSet()
        grunnlagListe.addAll(byggGrunnlagBeløpshistorikkAlle())
        when (tilType()) {
            TypeBehandling.FORSKUDD -> {
                grunnlagListe.addAll(byggGrunnlagVirkningsttidspunkt())
            }

            TypeBehandling.SÆRBIDRAG -> {
                grunnlagListe.addAll(byggGrunnlagVirkningsttidspunkt() + byggGrunnlagSærbidragKategori())
                if (validering.run { tilSærbidragAvslagskode() } == Resultatkode.ALLE_UTGIFTER_ER_FORELDET) {
                    grunnlagListe.addAll(byggGrunnlagUtgiftsposter() + byggGrunnlagUtgiftDirekteBetalt())
                }
            }

            TypeBehandling.BIDRAG -> {
                grunnlagListe.addAll(byggGrunnlagBehandlingDetaljer(request?.fatteVedtakRevurderingsbarn, bleFFTrukket))
            }

            else -> {}
        }
        return grunnlagListe
    }

    fun EvnevurderingBeregningResultat.tilGrunnlagDto(personGrunnlagListe: MutableSet<GrunnlagDto>): List<GrunnlagDto> {
        val grunnlagslistePersoner: MutableList<GrunnlagDto> = mutableListOf()

        fun LøpendeBidragssak.tilPersonGrunnlag(): GrunnlagDto {
            val fødselsdato = personService.hentPersonFødselsdato(kravhaver.verdi) ?: fantIkkeFødselsdatoTilSøknadsbarn(-1)
            val nyesteIdent = (personService.hentNyesteIdent(kravhaver.verdi) ?: kravhaver)

            val referanse =
                Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG.tilPersonreferanse(
                    fødselsdato.toCompactString(),
                    (kravhaver.verdi + 1).hashCode(),
                )
            return GrunnlagDto(
                referanse = referanse,
                type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                gjelderReferanse = referanse,
                innhold =
                POJONode(
                    Person(
                        ident = nyesteIdent,
                        fødselsdato = fødselsdato,
                    ).valider(),
                ),
            )
        }

        fun LøpendeBidragssak.opprettPersonGrunnlag(): GrunnlagDto {
            val relatertPersonGrunnlag = tilPersonGrunnlag()
            grunnlagslistePersoner.add(relatertPersonGrunnlag)
            return relatertPersonGrunnlag
        }

        val grunnlag =
            GrunnlagDto(
                referanse = grunnlagsreferanse_løpende_bidrag,
                gjelderReferanse = personGrunnlagListe.bidragspliktig!!.referanse,
                type = Grunnlagstype.LØPENDE_BIDRAG,
                innhold =
                POJONode(
                    LøpendeBidragGrunnlag(
                        løpendeBidragListe =
                        løpendeBidragsaker.map { løpendeStønad ->
                            val beregning = beregnetBeløpListe.beregningListe.find {
                                it.personidentBarn == løpendeStønad.kravhaver &&
                                    it.saksnummer == løpendeStønad.sak.verdi &&
                                    it.stønadstype == løpendeStønad.type
                            }
                            val personObjekt =
                                personGrunnlagListe.hentPerson(løpendeStønad.kravhaver.verdi)
                                    ?: løpendeStønad.opprettPersonGrunnlag()
                            LøpendeBidrag(
                                faktiskBeløp = beregning?.faktiskBeløp ?: BigDecimal.ZERO,
                                samværsklasse = beregning?.samværsklasse ?: Samværsklasse.SAMVÆRSKLASSE_0,
                                beregnetBeløp = beregning?.beregnetBeløp ?: BigDecimal.ZERO,
                                løpendeBeløp = løpendeStønad.løpendeBeløp,
                                type = løpendeStønad.type,
                                gjelderBarn = personObjekt.referanse,
                                saksnummer = Saksnummer(løpendeStønad.sak.verdi),
                                valutakode = løpendeStønad.valutakode,
                                erVedtakKildeBBM = beregning?.erVedtakKildeBBM ?: true,
                                vedtaksid = beregning?.vedtaksid,
                                bruttoBidragEtterBarnetilleggBP = beregning?.bruttoBidragEtterBarnetilleggBP,
                                bruttoBidragEtterBarnetilleggBM = beregning?.bruttoBidragEtterBarnetilleggBM,
                                bidragJustertForNettoBarnetilleggBP = beregning?.bidragJustertForNettoBarnetilleggBP,
                            )
                        },
                    ),
                ),
            )
        return grunnlagslistePersoner + mutableListOf(grunnlag)
    }
}
