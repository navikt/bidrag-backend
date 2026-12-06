package no.nav.bidrag.transport.person

data class PersonidentDto(
    val ident: String,
    val historisk: Boolean,
    val gruppe: Identgruppe,
)

data class HentePersonidenterRequest(
    val ident: String,
    val grupper: Set<Identgruppe> = Identgruppe.values().toSet(),
    val inkludereHistoriske: Boolean = true,
)

/**
 * Henter identene til flere personer i ett kall.
 * Svaret er et map fra hver ident i forespørselen til identene til personen. Identer som PDL ikke kjenner, er ikke med i svaret.
 */
data class HentePersonidenterBulkRequest(
    val identer: Set<String>,
    val grupper: Set<Identgruppe> = Identgruppe.values().toSet(),
    val inkludereHistoriske: Boolean = true,
)

enum class Identgruppe { AKTORID, FOLKEREGISTERIDENT, NPID }
