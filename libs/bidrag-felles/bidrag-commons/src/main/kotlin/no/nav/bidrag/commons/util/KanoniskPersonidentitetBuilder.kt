package no.nav.bidrag.commons.util

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.domene.ident.Ident
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto

private val LOGGER = KotlinLogging.logger {}

/**
 * Lager en [KanoniskPersonidentitet] med identene fra bidrag-person.
 *
 * Eksempel: `KanoniskPersonidentitet.builder(identConsumer).ident(ident).build()`.
 */
fun KanoniskPersonidentitet.Companion.builder(identConsumer: IdentConsumer): KanoniskPersonidentitetBuilder = KanoniskPersonidentitetBuilder(identConsumer)

/**
 * Lager en sjekk som er sann for alle identene til personen med [ident], uansett hvilken ident som er lagret.
 * Identer som ikke er personidenter (for eksempel samhandler-ID eller organisasjonsnummer), sammenlignes direkte.
 * Kaster [KanoniskPersonidentitetException] som builderen.
 */
fun IdentConsumer.sammePersonSom(ident: String?): (String?) -> Boolean {
    if (ident.isNullOrEmpty()) return { false }
    if (!Ident(ident).erPersonIdent()) return { it == ident }
    val identitet = KanoniskPersonidentitet.builder(this).ident(ident).build()
    return { annenIdent -> !annenIdent.isNullOrEmpty() && annenIdent in identitet }
}

/**
 * Kaster [KanoniskPersonidentitetException] når bidrag-person feiler eller PDL ikke kjenner identen.
 * Et oppslag som bare bruker den gitte identen, kan gå glipp av data som er lagret under personens andre identer, uten at noen merker det.
 * Bruk [brukGittIdentHvisBidragPersonFeiler] bare når det er riktig for kalleren, og skriv en kommentar ved kallet som sier hvorfor.
 */
class KanoniskPersonidentitetBuilder(
    private val identConsumer: IdentConsumer,
) {
    private var identer: List<Personident> = emptyList()
    private var brukGittIdentHvisBidragPersonFeiler = false

    fun ident(ident: Personident) = apply { identer = listOf(ident) }

    fun ident(ident: String) = ident(Personident(ident))

    /** Identene til flere personer, for [buildBulk]. */
    fun identer(identer: Collection<Personident>) = apply { this.identer = identer.distinct() }

    /** Lag en identitet med bare den gitte identen, i stedet for å kaste en feil, når bidrag-person feiler eller PDL ikke kjenner identen. */
    fun brukGittIdentHvisBidragPersonFeiler() = apply { brukGittIdentHvisBidragPersonFeiler = true }

    fun build(): KanoniskPersonidentitet {
        val ident = identer.singleOrNull() ?: throw IllegalStateException("Builderen trenger nøyaktig én ident. Bruk buildBulk for flere identer.")
        val personidenter =
            try {
                identConsumer.hentPersonidenter(ident.verdi)
            } catch (e: Exception) {
                return reserveEllerFeil(ident, "Kunne ikke hente identene til personen fra bidrag-person", e)
            }
        return personidenter?.let { tilIdentitet(ident, it) }
            ?: reserveEllerFeil(ident, "PDL kjenner ikke identen, så identene til personen kan ikke hentes")
    }

    /** Henter identene til alle personene i ett kall. Svaret har én identitet for hver ident som ble gitt. */
    fun buildBulk(): Map<Personident, KanoniskPersonidentitet> {
        if (identer.isEmpty()) return emptyMap()
        val personidenter =
            try {
                identConsumer.hentPersonidenterBulk(identer.map { it.verdi }.toSet())
            } catch (e: Exception) {
                return identer.associateWith { reserveEllerFeil(it, "Kunne ikke hente identene til personene fra bidrag-person", e) }
            }
        return identer.associateWith { ident ->
            personidenter[ident.verdi]?.takeIf { it.isNotEmpty() }?.let { tilIdentitet(ident, it) }
                ?: reserveEllerFeil(ident, "PDL kjenner ikke identen, så identene til personen kan ikke hentes")
        }
    }

    private fun reserveEllerFeil(
        ident: Personident,
        melding: String,
        årsak: Exception? = null,
    ): KanoniskPersonidentitet {
        if (!brukGittIdentHvisBidragPersonFeiler) throw KanoniskPersonidentitetException(melding, årsak)
        LOGGER.warn { "$melding. Bruker bare den gitte identen. Feil: ${årsak?.javaClass?.simpleName}" }
        return KanoniskPersonidentitet.kunGittIdent(ident)
    }

    private fun tilIdentitet(
        gittIdent: Personident,
        personidenter: List<PersonidentDto>,
    ): KanoniskPersonidentitet {
        val folkeregisteridenter = personidenter.filter { it.gruppe == Identgruppe.FOLKEREGISTERIDENT }
        val npid = personidenter.filter { it.gruppe == Identgruppe.NPID }
        val gjeldende =
            folkeregisteridenter.firstOrNull { !it.historisk }
                ?: npid.firstOrNull { !it.historisk }
        return KanoniskPersonidentitet(
            gjeldende = gjeldende?.let { Personident(it.ident) } ?: gittIdent,
            folkeregisteridenter = folkeregisteridenter.map { Personident(it.ident) },
            npid = npid.map { Personident(it.ident) },
        )
    }
}

class KanoniskPersonidentitetException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
