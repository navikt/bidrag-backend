package no.nav.bidrag.tilgangskontroll.model.graph

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonProperty

data class BrukerGrupperResponse(
    val value: List<Gruppe>?,
)

data class BrukerEnheterRespons(
    val enhetIder: List<String>,
)

class BrukerinformasjonResponse(
    val value: List<Brukerinformasjon>?,
)

data class Gruppe(
    @param:JsonProperty("id")
    @param:JsonAlias("gruppeId")
    val id: String?,
    @param:JsonProperty("description")
    @param:JsonAlias("beskrivelse")
    val beskrivelse: String?,
    @param:JsonProperty("displayName")
    @param:JsonAlias("rolle")
    val navn: String,
)

enum class Søknadsgruppe(
    val enheter: List<String>,
) {
    BARNEBORTFØRING(listOf("2103", "4883", "4849")),
    EKTEFELLEBIDRAG(listOf("2103", "4883", "4849", "4865")),
    OPPFOSTRINGSBIDRAG(listOf("2103", "4883", "4833")),
    REISEUTGIFTER(listOf("2103", "4883", "4849")),
}
