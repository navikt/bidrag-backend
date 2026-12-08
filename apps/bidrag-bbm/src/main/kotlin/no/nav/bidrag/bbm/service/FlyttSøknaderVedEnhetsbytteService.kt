package no.nav.bidrag.bbm.service

import com.fasterxml.jackson.annotation.JsonIgnore
import io.micrometer.core.instrument.MeterRegistry
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import no.nav.bidrag.bbm.consumer.BidragSakConsumer
import no.nav.bidrag.bbm.persistence.bisys.repository.SøknadRepository
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.util.Objects

private const val METRIKK = "bidrag.bbm.enhetsbytte"

@Service
@Profile("nais", "lokal-nais")
class FlyttSøknaderVedEnhetsbytteService(
    private val sakConsumer: BidragSakConsumer,
    private val flytting: FlyttSøknaderTransaksjon,
) {
    fun flytt(request: FlyttSøknaderVedEnhetsbytteRequest) {
        val eierfogd = sakConsumer.hentSakUtenCache(request.saksnummer).eierfogd.verdi
        if (eierfogd != request.tilEnhet) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Målenheten er ikke sakens eierfogd")
        }

        flytting.flytt(request)
    }
}

@Service
@Profile("nais", "lokal-nais")
class FlyttSøknaderTransaksjon(
    private val søknadRepository: SøknadRepository,
    private val meterRegistry: MeterRegistry,
) {
    @Transactional("bisysTransactionManager")
    fun flytt(request: FlyttSøknaderVedEnhetsbytteRequest) {
        val antallFlyttet = søknadRepository.flyttÅpenSøknadForEnhetsbytte(
            saksnummer = request.saksnummer,
            fraEnheter = request.fraEnheter,
            tilEnhet = request.tilEnhet,
        )
        meterRegistry.counter(METRIKK, "resultat", "soknad_flyttet").increment(antallFlyttet.toDouble())
    }
}

data class FlyttSøknaderVedEnhetsbytteRequest(
    @field:Pattern(regexp = "[0-9]{7}", message = "Ugyldig saksnummer")
    val saksnummer: String,
    @field:Size(min = 1, max = 100, message = "Oppgi mellom 1 og 100 fra-enheter")
    val fraEnheter: Set<String>,
    @field:Pattern(regexp = "[0-9]{4}", message = "Ugyldig mål-enhet")
    val tilEnhet: String,
) {
    @AssertTrue(message = "Ugyldig fra-enhet")
    @JsonIgnore
    fun isFraEnheterGyldige(): Boolean = fraEnheter.all { Objects.nonNull(it) && it.matches(Regex("[0-9]{4}")) }
}
