package no.nav.bidrag.transport.person

import jakarta.validation.constraints.Size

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

/** Øvre grense for antall identer i én forespørsel om identer i bulk, slik at én forespørsel ikke gir svært mange kall mot PDL. */
const val MAKS_IDENTER_I_BULK_FORESPØRSEL = 10_000

/**
 * Henter identene til flere personer i ett kall.
 * Svaret er et map fra hver ident i forespørselen til identene til personen. Identer som PDL ikke kjenner, er ikke med i svaret.
 */
data class HentePersonidenterBulkRequest(
    @field:Size(max = MAKS_IDENTER_I_BULK_FORESPØRSEL)
    val identer: Set<String>,
    val grupper: Set<Identgruppe> = Identgruppe.values().toSet(),
    val inkludereHistoriske: Boolean = true,
)

enum class Identgruppe { AKTORID, FOLKEREGISTERIDENT, NPID }
