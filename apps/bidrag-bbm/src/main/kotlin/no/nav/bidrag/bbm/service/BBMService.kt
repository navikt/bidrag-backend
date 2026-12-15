package no.nav.bidrag.bbm.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.bbm.model.konverterTilBisyskode
import no.nav.bidrag.bbm.model.konverterTilStønadstype
import no.nav.bidrag.bbm.model.søknadIkkeFunnet
import no.nav.bidrag.bbm.persistence.bbm.entity.PeriodeBidrag
import no.nav.bidrag.bbm.persistence.bbm.entity.Samvær
import no.nav.bidrag.bbm.persistence.bbm.repository.PeriodeBidragRepository
import no.nav.bidrag.bbm.persistence.bbm.repository.SamværRepository
import no.nav.bidrag.bbm.persistence.bisys.repository.HendelseRepository
import no.nav.bidrag.bbm.persistence.bisys.repository.SøknadRepository
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.builder
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.behandling.HendelseType
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.felles.BeregningForSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningRequestDto
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknaderRequest
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknaderRespons
import no.nav.bidrag.transport.felles.toYearMonth
import org.springframework.stereotype.Service
import java.time.LocalDate

private val log = KotlinLogging.logger {}

private const val FRA_BBM = '1'

@Service
class BBMService(
    private val periodeBidragRepository: PeriodeBidragRepository,
    private val samværRepository: SamværRepository,
    private val søknadRepository: SøknadRepository,
    private val identConsumer: IdentConsumer,
    private val hendelseRepository: HendelseRepository,
) {
    /**
     * Identitetene til alle barna i forespørselen, hentet i ett kall til bidrag-person. Identitetene brukes til å finne beregninger
     * som er lagret på en tidligere ident for samme barn.
     */
    private fun HentBeregningForSøknaderRequest.identiteterBarn(): Map<Personident, KanoniskPersonidentitet> = KanoniskPersonidentitet
        .builder(identConsumer)
        .identer(søknadListe.map { it.personidentBarn })
        .buildBulk()

    /**
     * Identitetene til alle barna i forespørselen, hentet i ett kall til bidrag-person. Identitetene brukes til å finne beregninger
     * som er lagret på en tidligere ident for samme barn.
     */
    private fun BidragBeregningRequestDto.identiteterBarn(): Map<Personident, KanoniskPersonidentitet> = KanoniskPersonidentitet
        .builder(identConsumer)
        .identer(hentBeregningerFor.map { it.personidentBarn })
        .buildBulk()

    private fun KanoniskPersonidentitet.identverdier(): List<String> = alle.map { it.verdi }

    /**
     * Samme periode kan finnes på flere identer for barnet, for eksempel når BBM har lagret beregningen for søknaden på nytt
     * på ny ident uten å slette radene på den gamle. Beholder da raden på gjeldende ident, ellers blir perioden tom.
     */
    private fun List<PeriodeBidrag>.enRadPerPeriode(identitet: KanoniskPersonidentitet): List<PeriodeBidrag> = sortedBy { it.personidentBarn != identitet.gjeldende.verdi }
        .distinctBy { it.datoFom to it.soknadstype }
        .sortedBy { it.datoFom }

    private fun <T> List<T>.sistePeriode(
        identitet: KanoniskPersonidentitet,
        datoFom: (T) -> LocalDate?,
        personidentBarn: (T) -> String?,
    ): T? {
        val sisteFom = mapNotNull(datoFom).maxOrNull()
        return filter { datoFom(it) == sisteFom }.minByOrNull { if (personidentBarn(it) == identitet.gjeldende.verdi) 0 else 1 }
    }

    fun hentAllePeriodeBidragOgSamværsklasseForSaksnummer(saksnummerListe: List<String>): BidragBeregningResponsDto {
        val beregninger =
            saksnummerListe.flatMap { saksnummer ->
                val samvær = samværRepository.finnAlleSamværForSaksnummer(saksnummer)
                val periodeBidrag =
                    periodeBidragRepository
                        .finnAlleBidragPeriodeForSaksnummer(
                            saksnummer,
                        )

                periodeBidrag.mapNotNull {
                    val samværMatch =
                        samvær.firstOrNull { samvær ->
                            samvær.datoSøknad?.equals(it.datoSøknad) == true &&
                                samvær.personidentBarn == it.personidentBarn &&
                                samvær.datoFom?.equals(it.datoFom) == true
                        }
                    Pair(
                        samværMatch,
                        it,
                    ).mapToRespons()
                }
            }

        return BidragBeregningResponsDto(beregninger)
    }

    fun hentSisteBidragOgSamvær(request: BidragBeregningRequestDto): BidragBeregningResponsDto {
        val identiteter = request.identiteterBarn()
        val beregninger =
            request.hentBeregningerFor.mapNotNull {
                val datoSøknad = it.finnDatoSøknad()

                val søknadstyper = it.stønadstype.konverterTilBisyskode()
                val identitet = identiteter.getValue(it.personidentBarn)
                val identer = identitet.identverdier()
                // Siste periode, og raden på gjeldende ident når samme periode finnes på flere identer.
                val samvær =
                    samværRepository
                        .finnAlleSamvær(it.saksnummer, identer, datoSøknad, søknadstyper)
                        .sistePeriode(identitet, { s -> s.datoFom }, { s -> s.personidentBarn })
                val periodeBidrag =
                    periodeBidragRepository
                        .finnAlleBidragPeriode(it.saksnummer, identer, datoSøknad, søknadstyper)
                        .sistePeriode(identitet, { p -> p.datoFom }, { p -> p.personidentBarn })
                Pair(samvær, periodeBidrag).mapToRespons()?.let { respons ->
                    secureLogger.info {
                        "Fant bidrag beregning for saksnummer ${it.saksnummer}, personidentBarn ${it.personidentBarn.verdi} og datoSøknad = $datoSøknad - $respons"
                    }
                    // Svarer med identen fra forespørselen, fordi kallerne finner beregningen med den.
                    respons.copy(personidentBarn = it.personidentBarn)
                } ?: kotlin.run {
                    log.warn {
                        "Fant ikke bidrag beregning for saksnummer ${it.saksnummer} og datoSøknad = $datoSøknad"
                    }
                    secureLogger.warn {
                        "Fant ikke bidrag beregning for saksnummer ${it.saksnummer}, personidentBarn ${it.personidentBarn.verdi} og datoSøknad = $datoSøknad"
                    }
                    return@mapNotNull null
                }
            }

        return BidragBeregningResponsDto(beregninger)
    }

    fun BidragBeregningRequestDto.HentBidragBeregning.finnDatoSøknad() = datoSøknad ?: run {
        val søknadMottattDato = søknadRepository.finnSøknad(søknadsid!!.toLong())?.søknadMottattDato ?: søknadIkkeFunnet(søknadsid)
        log.info {
            "Fant søknad mottatt dato $søknadMottattDato for søknadsid $søknadsid"
        }
        søknadMottattDato
    }

    fun Pair<Samvær?, PeriodeBidrag?>.mapToRespons(): BidragBeregningResponsDto.BidragBeregning? {
        val (samvær, periodeBidrag) = this
        if (periodeBidrag == null) {
            return null
        }
        if (samvær == null) {
            secureLogger.warn {
                "Fant ikke samvær for saksnummer ${periodeBidrag.saksnummer}, personidentBarn ${periodeBidrag.personidentBarn} og datoSøknad = ${periodeBidrag.datoSøknad}"
            }
            log.warn {
                "Fant ikke samvær for saksnummer ${periodeBidrag.saksnummer} og datoSøknad = ${periodeBidrag.datoSøknad}"
            }
        }
        return BidragBeregningResponsDto.BidragBeregning(
            periode = ÅrMånedsperiode(periodeBidrag.datoFom!!, null),
            saksnummer = periodeBidrag.saksnummer!!,
            personidentBarn = Personident(periodeBidrag.personidentBarn!!),
            datoSøknad = periodeBidrag.datoSøknad!!,
            beregnetBeløp = periodeBidrag.beregnetBeløp!!,
            faktiskBeløp = periodeBidrag.faktiskBeløp!!,
            beløpSamvær = periodeBidrag.beløpSamvær!!,
            stønadstype = konverterTilStønadstype(periodeBidrag.soknadstype!!)!!,
            samværsklasse = samvær?.let { Samværsklasse.fromBisysKode(samvær.samværskode!!) },
        )
    }

    fun hentAlleBeregningerOgSamværForVedtak(request: BidragBeregningRequestDto): BidragBeregningResponsDto {
        val identer = request.identiteterBarn()

        return BidragBeregningResponsDto(
            request.hentBeregningerFor.flatMap {
                hentBeregningerForSøknad(it.saksnummer, it.personidentBarn, identer, it.finnDatoSøknad(), it.stønadstype)
            },
        )
    }

    fun hentBeregningForSøknader(request: HentBeregningForSøknaderRequest): HentBeregningForSøknaderRespons {
        val søknadsider = request.søknadListe.map { it.søknadsid }.toSet()
        val søknader = søknadRepository.finnSøknader(søknadsider).associateBy { it.søknadsid }
        val sisteVedtakshendelser =
            hendelseRepository
                .finnHendelserForSøknader(søknadsider, HendelseType.vedtakstyper.map { it.kode })
                .groupBy { it.søknadsid }
                .mapValues { (_, hendelser) -> hendelser.maxWithOrNull(compareBy({ it.opprettetDato }, { it.hendelsesid })) }

        val identer = request.identiteterBarn()
        return HentBeregningForSøknaderRespons(
            request.søknadListe.map {
                val søknad = søknader[it.søknadsid]
                val søknadMottattDato = søknad?.søknadMottattDato
                val hendelse = sisteVedtakshendelser[it.søknadsid]
                if (søknadMottattDato == null || hendelse == null) {
                    log.warn {
                        "Fant ikke søknad (funnet=${søknadMottattDato != null}) eller vedtakshendelse (funnet=${hendelse != null}) " +
                            "for søknadsid ${it.søknadsid} i sak ${it.saksnummer}"
                    }
                }
                BeregningForSøknad(
                    søknadsid = it.søknadsid,
                    søknadMottattDato = søknadMottattDato,
                    erVedtakMedBeregning = hendelse?.fraBbm == FRA_BBM,
                    hendelseFunnet = søknadMottattDato != null && hendelse != null,
                    beregningListe =
                    søknadMottattDato
                        ?.let { dato -> hentBeregningerForSøknad(it.saksnummer, it.personidentBarn, identer, dato, it.stønadstype) }
                        .orEmpty(),
                )
            },
        )
    }

    private fun hentBeregningerForSøknad(
        saksnummer: String,
        personidentBarn: Personident,
        identiteter: Map<Personident, KanoniskPersonidentitet>,
        datoSøknad: LocalDate,
        stønadstype: Stønadstype,
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        val søknadstyper = stønadstype.konverterTilBisyskode()
        val identitet = identiteter.getValue(personidentBarn)
        val identer = identitet.identverdier()

        val samværsklasseListe =
            samværRepository
                .finnAlleSamvær(saksnummer, identer, datoSøknad, søknadstyper)
                .sortedBy { samvær -> samvær.personidentBarn != identitet.gjeldende.verdi }

        secureLogger.info {
            "Fant samværsklasser for saksnummer $saksnummer, personidentBarn ${personidentBarn.verdi} " +
                "og datoSøknad = $datoSøknad: $samværsklasseListe"
        }

        val periodeBidragListe =
            periodeBidragRepository
                .finnAlleBidragPeriode(
                    saksnummer,
                    identer,
                    datoSøknad,
                    søknadstyper,
                ).enRadPerPeriode(identitet)
        secureLogger.info {
            "Fant periode bidrag for saksnummer $saksnummer, personidentBarn ${personidentBarn.verdi} " +
                "og datoSøknad = $datoSøknad: $periodeBidragListe"
        }

        // Bygger opp en liste med perioder fra periodeBidragListe siden den ikke inneholder datoTom. Listen brukes deretter til å finne
        // matchende samværsklasse siden samværklasser inneholder andre perioder enn periodeBidragListe.
        val periodeliste =
            periodeBidragListe.zipWithNext { current, next ->
                ÅrMånedsperiode(current.datoFom!!, next.datoFom)
            } + periodeBidragListe.lastOrNull()?.let { listOf(ÅrMånedsperiode(it.datoFom!!, null)) }.orEmpty()

        return periodeBidragListe.map { periodeBidrag ->
            val periode = periodeliste.find { it.fom.equals(periodeBidrag.datoFom?.toYearMonth()) }
            val samværsklasse =
                samværsklasseListe
                    .firstOrNull { samvær ->
                        ÅrMånedsperiode(samvær.datoFom!!, samvær.datoTom).overlapper(periode!!)
                    }?.samværskode
                    ?.let { Samværsklasse.fromBisysKode(it) }

            BidragBeregningResponsDto.BidragBeregning(
                periode = periode,
                saksnummer = periodeBidrag.saksnummer!!,
                // Identen fra forespørselen, fordi kallerne finner beregningen med den.
                personidentBarn = personidentBarn,
                datoSøknad = periodeBidrag.datoSøknad!!,
                beregnetBeløp = periodeBidrag.beregnetBeløp!!,
                faktiskBeløp = periodeBidrag.faktiskBeløp!!,
                beløpSamvær = periodeBidrag.beløpSamvær!!,
                stønadstype = konverterTilStønadstype(periodeBidrag.soknadstype!!)!!,
                samværsklasse = samværsklasse,
            )
        }
    }
}
