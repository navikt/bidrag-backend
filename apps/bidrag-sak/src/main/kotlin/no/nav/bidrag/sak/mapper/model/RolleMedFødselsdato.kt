package no.nav.bidrag.sak.mapper.model

import java.time.LocalDate

data class RolleMedFødselsdato(
    val rolle: no.nav.bidrag.transport.sak.RolleDto,
    val fødselsdato: LocalDate?,
)

val RolleMedFødselsdato.type get() = rolle.type
val RolleMedFødselsdato.fødselsnummer get() = rolle.fødselsnummer
val RolleMedFødselsdato.rmSamhandlerId get() = rolle.rmSamhandlerId()
val RolleMedFødselsdato.rmFødselsnummer get() = rolle.rmFødselsnummer()
val RolleMedFødselsdato.harRM get() = rolle.harRM()
val RolleMedFødselsdato.reellMottaker get() =
    when {
        !rolle.rmFødselsnummer()?.verdi.isNullOrBlank() -> rolle.rmFødselsnummer()
        !rolle.rmSamhandlerId()?.verdi.isNullOrBlank() -> rolle.rmSamhandlerId()
        else -> null
    }
