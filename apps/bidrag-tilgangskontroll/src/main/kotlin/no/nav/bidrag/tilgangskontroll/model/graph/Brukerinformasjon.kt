package no.nav.bidrag.tilgangskontroll.model.graph

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class Brukerinformasjon(
    @param:JsonProperty("displayName")
    @param:JsonAlias("visningNavn")
    val fulltNavn: String?,
    @param:JsonProperty("givenName")
    @param:JsonAlias("fornavn")
    val fornavnMellomnavn: String?,
    @param:JsonProperty("mail")
    @param:JsonAlias("epost")
    val epost: String?,
    @param:JsonProperty("surname")
    @param:JsonAlias("etternavn")
    val etternavn: String?,
    @param:JsonProperty("onPremisesSamAccountName")
    @param:JsonAlias("navIdent")
    val onPremisesSamAccountName: String,
)
