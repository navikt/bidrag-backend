package no.nav.bidrag.domene.ident

/**
 * Alle identer (FNR, DNR, NPID, også historiske) som tilhører én person.
 *
 * Bruk denne når data skal finnes uavhengig av hvilken ident dataene ble lagret med, eller hvilken
 * ident det spørres med. Opprett den med builderen i bidrag-commons, som henter identene fra
 * bidrag-person.
 *
 * Note: Den eksisterende klassen Personident er vurdert for denne rollen. Personident holder
 * *ett enkelt* identnummer (et FNR, et DNR eller et syntetisk nummer), ikke alle personens
 * identnumre. Vi kunne refaktorere Personident med et nytt navn, for eksempel Personidentnummer.
 */
class KanoniskPersonidentitet(
    /** Personens gjeldende ident. */
    val gjeldende: Personident,
    folkeregisteridenter: Collection<Personident> = emptyList(),
    npid: Collection<Personident> = emptyList(),
) {
    val npid: Set<Personident> = npid.toSet()

    /** Alle identene til personen, gjeldende ident inkludert. */
    val alle: Set<Personident> = (folkeregisteridenter + npid + gjeldende).toSet()

    // fnr og dnr regnes ut ved bruk, slik at en ident som ikke er et identnummer, ikke feiler når identiteten lages.
    val fnr: Set<Personident> get() = (alle - npid).filterNot { it.erDNummer() }.toSet()

    val dnr: Set<Personident> get() = (alle - npid).filter { it.erDNummer() }.toSet()

    operator fun contains(ident: Personident): Boolean = ident in alle

    operator fun contains(ident: String): Boolean = Personident(ident) in alle

    override fun equals(other: Any?): Boolean = other is KanoniskPersonidentitet && alle == other.alle

    override fun hashCode(): Int = alle.hashCode()

    override fun toString(): String = "KanoniskPersonidentitet(gjeldende=$gjeldende, alle=$alle)"

    companion object {
        /** Identitet som bare kjenner den gitte identen. Typen til identen er ukjent, så den regnes som folkeregisterident. */
        fun kunGittIdent(ident: Personident): KanoniskPersonidentitet = KanoniskPersonidentitet(gjeldende = ident)
    }
}
