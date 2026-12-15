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
 * Gjeldende ident for hver av identene, i ett oppslag mot bidrag-person uten cache.
 * Identer som PDL ikke kjenner, er ikke med i svaret, slik at kalleren kan beholde dem. En feil i bidrag-person kastes som
 * [KanoniskPersonidentitetException], som ved oppslaget av én person.
 */
fun IdentConsumer.hentGjeldendeIdenter(identer: Collection<String>): Map<String, String> {
    val unike = identer.filter { it.isNotEmpty() }.toSet()
    if (unike.isEmpty()) return emptyMap()
    val personidenter =
        try {
            hentPersonidenterBulk(unike)
        } catch (e: Exception) {
            throw KanoniskPersonidentitetException("Kunne ikke hente identene til personene fra bidrag-person", e)
        }
    return personidenter
        .filterValues { it.isNotEmpty() }
        .mapValues { (ident, personidenter) ->
            personidenter.firstOrNull { it.gruppe == Identgruppe.FOLKEREGISTERIDENT && !it.historisk }?.ident
                ?: personidenter.firstOrNull { it.gruppe == Identgruppe.NPID && !it.historisk }?.ident
                ?: ident
        }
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
                return reserveEllerFeil(ident, KanoniskPersonidentitetException("Kunne ikke hente identene til personen fra bidrag-person", e))
            }
        return personidenter?.let { tilIdentitet(ident, it) }
            ?: reserveEllerFeil(ident, IdentIkkeKjentIPdlException())
    }

    /** Henter identene til alle personene i ett kall. Svaret har én identitet for hver ident som ble gitt. */
    fun buildBulk(): Map<Personident, KanoniskPersonidentitet> {
        if (identer.isEmpty()) return emptyMap()
        val personidenter =
            try {
                identConsumer.hentPersonidenterBulk(identer.map { it.verdi }.toSet())
            } catch (e: Exception) {
                return identer.associateWith { reserveEllerFeil(it, KanoniskPersonidentitetException("Kunne ikke hente identene til personene fra bidrag-person", e)) }
            }
        return identer.associateWith { ident ->
            personidenter[ident.verdi]?.takeIf { it.isNotEmpty() }?.let { tilIdentitet(ident, it) }
                ?: reserveEllerFeil(ident, IdentIkkeKjentIPdlException())
        }
    }

    private fun reserveEllerFeil(
        ident: Personident,
        feil: KanoniskPersonidentitetException,
    ): KanoniskPersonidentitet {
        if (!brukGittIdentHvisBidragPersonFeiler) throw feil
        LOGGER.warn { "${feil.message}. Bruker bare den gitte identen. Feil: ${feil.cause?.javaClass?.simpleName}" }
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

open class KanoniskPersonidentitetException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * Egen exception for tilfellet der PDL ikke kjenner identen, slik at kalleren kan håndtere det eksplisitt.
 * Et nytt forsøk gir samme svar, i motsetning til når bidrag-person feiler, så kalleren bør ikke prøve på nytt.
 */
class IdentIkkeKjentIPdlException : KanoniskPersonidentitetException("PDL kjenner ikke identen, så identene til personen kan ikke hentes")
