package no.nav.bidrag.transport.felles

data class Sporingsdata(
    val correlationId: String? = null,
    val brukerident: String? = null,
    val saksbehandlersNavn: String? = "ukjent saksbehandler",
    val enhetsnummer: String? = null,
) {
    fun lagSaksbehandlerInfo(saksbehandlerEnhet: String? = null) = if (brukerident == null && saksbehandlersNavn == null) {
        "ukjent saksbehandler"
    } else {
        hentBrukeridentMedSaksbehandler(
            saksbehandlerEnhet ?: enhetsnummer ?: "ukjent enhet",
        )
    }

    private fun hentBrukeridentMedSaksbehandler(enhetsnummer: String) = "${saksbehandlersNavn ?: "Ukjent"} ${brukerident?.let { "($it, $enhetsnummer)" } ?: "($enhetsnummer)"}"
}
