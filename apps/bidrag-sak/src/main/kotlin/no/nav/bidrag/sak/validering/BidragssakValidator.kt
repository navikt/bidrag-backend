package no.nav.bidrag.sak.validering

import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.sak.Arbeidsfordeling
import no.nav.bidrag.domene.land.Landkode
import no.nav.bidrag.sak.domain.Rolle
import no.nav.bidrag.transport.sak.OppdaterSakRequest
import no.nav.bidrag.transport.sak.OpprettSakRequest
import no.nav.bidrag.transport.sak.RolleDto
import org.springframework.stereotype.Component

@Component
class BidragssakValidator {
    data class Saksrolle(val id: Int?, val type: Rolletype, val ident: String?) {
        constructor(rolle: Rolle) : this(rolle.rolleId, rolle.rolleType, rolle.fødselsnummer?.takeIf { it.isNotBlank() })
        constructor(rolle: RolleDto) : this(null, rolle.type, rolle.fødselsnummer?.verdi?.takeIf { it.isNotBlank() })

        val erKjent get() = ident != null
    }

    fun valider(opprettSakRequest: OpprettSakRequest, grunnlag: Valideringsgrunnlag) = valider(
        opprettSakRequest.roller,
        opprettSakRequest.land,
        opprettSakRequest.arbeidsfordeling,
        grunnlag,
    )

    fun valider(forespurteRoller: Set<RolleDto>, land: Landkode?, arbeidsfordeling: Arbeidsfordeling, grunnlag: Valideringsgrunnlag) {
        land?.let {
            require(it in grunnlag.landkoder) {
                "Bidragssak forsøkt opprettet med ugyldig land: ${land.verdi}"
            }
        }

        validerForespurteRoller(forespurteRoller, grunnlag)

        if (arbeidsfordeling == Arbeidsfordeling.EIERENHET && forespurteRoller.none { it.type == Rolletype.BARN }) {
            secureLogger.info { "Oppretter sak med arbeidsfordeling EEN uten barn." }
        }

        val roller = forespurteRoller.map { Saksrolle(it) }
        validerMinstÉnKjentRolle(roller)
        validerÉnRollePerPerson(roller, grunnlag)
        validerReellMottakere(
            roller,
            forespurteRoller.filter { it.type == Rolletype.BARN }.mapNotNull { it.rmFødselsnummer()?.verdi },
            grunnlag,
        )
    }

    fun validerSaksopplysninger(oppdaterSakRequest: OppdaterSakRequest, grunnlag: Valideringsgrunnlag) {
        oppdaterSakRequest.landkode?.let {
            require(it in grunnlag.landkoder) {
                "Bidragssak ${oppdaterSakRequest.saksnummer} forsøkt oppdatert med ugyldig land: ${oppdaterSakRequest.landkode}"
            }
        }
    }

    private fun validerRolle(rolle: RolleDto, grunnlag: Valideringsgrunnlag) {
        rolle.fødselsnummer?.let { fnr ->
            require(fnr.verdi.isNotBlank()) { "Fødselsnummer kan ikke være tom streng." }
        }
        require(rolle.reellMottaker?.ident?.verdi?.isNotBlank() ?: true) { "Reell mottaker må ha en ident." }
        require(!rolle.erVerge() || rolle.harRM()) { "Verge krever reell mottaker." }
        require(!rolle.erVerge() || rolle.rmSamhandlerId() == null) { "Verge må være en person." }

        require(rolle.type != Rolletype.REELMOTTAKER) {
            "Reell mottaker (RM) kan kun registreres på barn (BA)."
        }
        require(rolle.type == Rolletype.BARN || !rolle.harRM()) {
            "Reell mottaker (RM) kan kun registreres på barn (BA)."
        }
        validerSammeReellMottakerIBeggeFelt(rolle)

        val fnr = rolle.fødselsnummer ?: return
        require(grunnlag.finnes(fnr)) { "Person finnes ikke for rolle av type ${rolle.type}." }
    }

    @Deprecated("Fjernes sammen med RolleDto.reellMottager.")
    @Suppress("DEPRECATION")
    private fun validerSammeReellMottakerIBeggeFelt(rolle: RolleDto) {
        val reellMottaker = rolle.reellMottaker?.ident?.takeUnless { it.verdi.isBlank() }
        val utgåttReellMottager = rolle.reellMottager?.takeUnless { it.verdi.isBlank() }
        require(reellMottaker == null || utgåttReellMottager == null || reellMottaker == utgåttReellMottager) {
            "RM er oppgitt med ulik verdi i reellMottaker og reellMottager."
        }
    }

    fun validerForespurteRoller(roller: Collection<RolleDto>, grunnlag: Valideringsgrunnlag) {
        validerMaksEnBpOgBm(roller.map { Saksrolle(it) })
        validerBarnMaksÉnGang(roller)
        roller.forEach { validerRolle(it, grunnlag) }
    }

    private fun validerBarnMaksÉnGang(roller: Collection<RolleDto>) {
        val barn = roller.filter { it.type == Rolletype.BARN }.mapNotNull { it.fødselsnummer?.verdi?.takeIf { fnr -> fnr.isNotBlank() } }
        require(barn.size == barn.distinct().size) { FEILMELDING_FLERE_ROLLER_FOR_PERSON }
    }

    private fun validerMaksEnBpOgBm(roller: List<Saksrolle>) {
        require(roller.count { it.type == Rolletype.BIDRAGSMOTTAKER } <= 1) { "Kan ikke ha flere enn én bidragsmottaker (BM)." }
        require(roller.count { it.type == Rolletype.BIDRAGSPLIKTIG } <= 1) { "Kan ikke ha flere enn én bidragspliktig (BP)." }
    }

    private fun validerMinstÉnKjentRolle(roller: List<Saksrolle>) {
        require(roller.any { it.erKjent && erBpBmEllerBarn(it.type) }) { "Minst én person må ha en kjent rolle i saken." }
    }

    private fun validerÉnRollePerPerson(roller: List<Saksrolle>, grunnlag: Valideringsgrunnlag) {
        val personroller = roller.filter { it.erKjent && !erUnntattÉnRollePerPerson(it.type) }
        require(personroller.all { rolle -> personroller.count { grunnlag.sammePerson(rolle.ident, it.ident) } == 1 }) {
            FEILMELDING_FLERE_ROLLER_FOR_PERSON
        }
    }

    private fun erUnntattÉnRollePerPerson(type: Rolletype): Boolean = when (type) {
        Rolletype.REELMOTTAKER, Rolletype.FEILREGISTRERT -> true
        Rolletype.BARN, Rolletype.BIDRAGSMOTTAKER, Rolletype.BIDRAGSPLIKTIG -> false
    }

    private fun erBpBmEllerBarn(type: Rolletype): Boolean = when (type) {
        Rolletype.BARN, Rolletype.BIDRAGSMOTTAKER, Rolletype.BIDRAGSPLIKTIG -> true
        Rolletype.REELMOTTAKER, Rolletype.FEILREGISTRERT -> false
    }

    fun validerRolleendring(
        rollerFør: List<Saksrolle>,
        lagredeRoller: Collection<Rolle>,
        grunnlag: Valideringsgrunnlag,
        forespurteRoller: Collection<RolleDto> = emptyList(),
    ) {
        val rollerEtter = lagredeRoller.map { Saksrolle(it) }
        validerMaksEnBpOgBm(rollerEtter)
        validerMinstÉnKjentRolle(rollerEtter)
        validerKjenteRollerBeholdt(rollerFør, rollerEtter, grunnlag)
        validerÉnRollePerPerson(rollerEtter, grunnlag)
        validerReelleMottakereVedRolleendring(rollerFør, rollerEtter, lagredeRoller, forespurteRoller, grunnlag)
    }

    private fun validerReelleMottakereVedRolleendring(
        rollerFør: List<Saksrolle>,
        rollerEtter: List<Saksrolle>,
        lagredeRoller: Collection<Rolle>,
        forespurteRoller: Collection<RolleDto>,
        grunnlag: Valideringsgrunnlag,
    ) {
        val forespurteMottakere = forespurteRoller.filter { it.type == Rolletype.BARN }.mapNotNull { it.rmFødselsnummer()?.verdi }
        val brukteRmIder = lagredeRoller.filter { it.rolleType == Rolletype.BARN }.mapNotNull { it.rmRolleId }.toSet()
        val lagredeMottakere = lagredeRoller
            .filter { it.rolleType == Rolletype.REELMOTTAKER && it.rolleId in brukteRmIder }
            .mapNotNull { it.fødselsnummer }
        val nyeForeldre = rollerEtter.filter { rolle ->
            (rolle.type == Rolletype.BIDRAGSPLIKTIG || rolle.type == Rolletype.BIDRAGSMOTTAKER) &&
                rolle.erKjent && rollerFør.none { it.type == rolle.type && grunnlag.sammePerson(it.ident, rolle.ident) }
        }
        validerReellMottakere(rollerEtter, forespurteMottakere, grunnlag)
        validerReellMottakere(nyeForeldre, lagredeMottakere, grunnlag)
    }

    private fun validerReellMottakere(roller: Collection<Saksrolle>, mottakere: Collection<String>, grunnlag: Valideringsgrunnlag) {
        roller.filter { it.type == Rolletype.BIDRAGSPLIKTIG || it.type == Rolletype.BIDRAGSMOTTAKER }.forEach { forelder ->
            require(mottakere.none { grunnlag.sammePerson(forelder.ident, it) }) {
                "Bidragspliktig og bidragsmottaker kan ikke registreres som reell mottaker."
            }
        }
    }

    private fun validerKjenteRollerBeholdt(rollerFør: List<Saksrolle>, rollerEtter: List<Saksrolle>, grunnlag: Valideringsgrunnlag) {
        rollerFør.filter { it.erKjent && !kanEndres(it.type) }.forEach { opprinnelig ->
            require(
                rollerEtter.any { rolle ->
                    rolle.id == opprinnelig.id && rolle.type == opprinnelig.type && grunnlag.sammePerson(rolle.ident, opprinnelig.ident)
                },
            ) { "En kjent rolle kan ikke fjernes eller endres." }
        }
    }

    private fun kanEndres(type: Rolletype): Boolean = when (type) {
        Rolletype.REELMOTTAKER, Rolletype.FEILREGISTRERT -> true
        Rolletype.BARN, Rolletype.BIDRAGSMOTTAKER, Rolletype.BIDRAGSPLIKTIG -> false
    }
}

private const val FEILMELDING_FLERE_ROLLER_FOR_PERSON = "En person kan bare ha én rolle i saken, unntatt RM og FR."
