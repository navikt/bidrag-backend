package no.nav.bidrag.sak.service

import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.rolle.TypeEndring
import no.nav.bidrag.domene.enums.sak.UkjentPart
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.ident.ReellMottaker
import no.nav.bidrag.sak.domain.Bidragssak
import no.nav.bidrag.sak.domain.FØRSTE_OBJEKTNUMMER_BARN
import no.nav.bidrag.sak.domain.Rolle
import no.nav.bidrag.sak.domain.Rollehistorikk
import no.nav.bidrag.sak.integration.samhandler.BidragSamhandlerClient
import no.nav.bidrag.sak.mapper.BidragssakMapper.mapBarnTilRoller
import no.nav.bidrag.sak.mapper.BidragssakMapper.mapBpBmTilRoller
import no.nav.bidrag.sak.mapper.medFødselsdato
import no.nav.bidrag.sak.mapper.model.RolleMedFødselsdato
import no.nav.bidrag.sak.mapper.model.fødselsnummer
import no.nav.bidrag.sak.mapper.model.harRM
import no.nav.bidrag.sak.mapper.model.rmFødselsnummer
import no.nav.bidrag.sak.mapper.model.rmSamhandlerId
import no.nav.bidrag.sak.mapper.model.type
import no.nav.bidrag.transport.sak.ReellMottakerType
import no.nav.bidrag.transport.sak.RolleDto
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.LocalDateTime

@Service
class RolleService(
    private val identConsumer: IdentConsumer,
    private val samhandlerClient: BidragSamhandlerClient,
) {
    fun oppdaterRollerMedReelleMottager(
        lagredeRoller: Set<Rolle>,
        rollerMedReelleMottagere: List<RolleDto>,
    ): Set<Rolle> {
        if (rollerMedReelleMottagere.isEmpty()) {
            return lagredeRoller
        }

        val rolleTilReellMottagerRolleIdMap = assosierRollerMedIdForReellMottager(lagredeRoller, rollerMedReelleMottagere)
        return lagredeRoller
            .map { r ->
                rolleTilReellMottagerRolleIdMap[r]?.let { r.rmRolleId = it }
                r
            }.toSet()
    }

    private fun assosierRollerMedIdForReellMottager(
        lagredeRoller: Set<Rolle>,
        rollerMedReelleMottagere: List<RolleDto>,
    ): Map<Rolle, Int> = rollerMedReelleMottagere.associate { rolleDto ->
        val barn =
            lagredeRoller.firstOrNull {
                it.rolleType == Rolletype.BARN &&
                    it.fødselsnummer == rolleDto.fødselsnummer?.verdi
            } ?: error("Fant ikke BARN-rolle for ${rolleDto.fødselsnummer?.verdi}")

        val rmFnr = rolleDto.rmFødselsnummer()?.verdi
        val rmSam = rolleDto.rmSamhandlerId()?.verdi

        val mottakerroller = lagredeRoller.filter {
            it.erReellMottakerMedIdent(rmFnr, rmSam) && it.mottagerErVerge == rolleDto.erVerge()
        }
        val rm = mottakerroller.firstOrNull { it.rolleId == barn.rmRolleId }
            ?: mottakerroller.firstOrNull()
            ?: error("Fant ikke reell mottaker med forespurt vergestatus")

        barn to rm.rolleId
    }

    fun oppdaterTilGjeldendeIdent(roller: Collection<Rolle>) {
        roller.filter { it.rolleType != Rolletype.FEILREGISTRERT }.forEach { rolle ->
            val gammelIdent = rolle.fødselsnummer ?: return@forEach
            val nyIdent = gjeldendeIdent(gammelIdent)
            if (nyIdent == gammelIdent) return@forEach
            rolle.fødselsnummer = nyIdent
            rolle.rollehistorikk.add(
                Rollehistorikk(
                    saksnummer = rolle.bidragssak!!.saksnummer,
                    rolleFødselsnummer = gammelIdent,
                    type = rolle.rolleType,
                    rmRolleFødselsnummer = nyIdent,
                    typeEndring = TypeEndring.ENDRE_FNR,
                    opprettetAv = TokenUtils.hentSaksbehandlerIdent() ?: TokenUtils.hentApplikasjonsnavn() ?: "",
                    opprettetTidspunkt = LocalDateTime.now(),
                    rolle = rolle,
                ),
            )
        }
    }

    fun brukGjeldendeIdent(forespørsel: Set<RolleDto>): Set<RolleDto> {
        val roller = forespørsel.map { rolle ->
            val ident = rolle.fødselsnummer?.takeIf { rolle.type != Rolletype.FEILREGISTRERT }?.let { Personident(gjeldendeIdent(it.verdi)) }
            rolle.copy(
                fødselsnummer = ident ?: rolle.fødselsnummer,
                foedselsnummer = ident ?: rolle.foedselsnummer,
                reellMottaker = rolle.reellMottaker?.let {
                    it.copy(
                        ident = when (it.type) {
                            ReellMottakerType.PERSON -> ReellMottaker(gjeldendeIdent(it.ident.verdi))
                            ReellMottakerType.SAMHANDLER -> it.ident
                            null -> gjeldendeReellMottakerIdent(it.ident)
                        },
                    )
                },
                reellMottager = rolle.reellMottager?.let { gjeldendeReellMottakerIdent(it) },
            )
        }
        val unikeRoller = roller.toSet()
        require(roller.size == unikeRoller.size) { "En person kan bare ha én rolle i saken, unntatt RM og FR." }
        return unikeRoller
    }

    private fun gjeldendeReellMottakerIdent(rm: ReellMottaker) = if (rm.erPersonIdent()) ReellMottaker(gjeldendeIdent(rm.verdi)) else rm

    private fun gjeldendeIdent(ident: String) = identConsumer.hentGjeldendeIdent(ident) ?: ident

    fun oppdaterRoller(
        eksisterendeBidragssak: Bidragssak,
        requestRolleDtoer: Set<RolleDto>,
        fødselsdatoer: Map<Personident, LocalDate?>,
    ): Set<Rolle> {
        val lagredeRoller = eksisterendeBidragssak.roller
        val berikRequestRolleDtoer = berikRollerMedFødselsdato(requestRolleDtoer, fødselsdatoer)

        val (dtoRollerTilOppdatering, nyeDtoRoller) =
            berikRequestRolleDtoer.partition {
                when (it.type) {
                    Rolletype.BIDRAGSMOTTAKER, Rolletype.BIDRAGSPLIKTIG ->
                        lagredeRoller.any { eksisterende -> eksisterende.rolleType == it.type }

                    else ->
                        lagredeRoller.any { eksisterende ->
                            it.fødselsnummer?.verdi == eksisterende.fødselsnummer && eksisterende.rolleType == Rolletype.BARN
                        }
                }
            }

        val oppdaterteRoller = oppdaterEksiterendeRoller(dtoRollerTilOppdatering, eksisterendeBidragssak, fødselsdatoer)
        val nyeRolleDtoer = nyeDtoRoller.map { it.rolle }
        val nyeBarn =
            nyeRolleDtoer.mapBarnTilRoller(
                fødselsdatoer,
                finnFørsteLedigeObjektnummer(lagredeRoller),
                eksisterendeBidragssak,
            )
        val nyeBidragspliktigeOgMottakere =
            nyeRolleDtoer.mapBpBmTilRoller(fødselsdatoer, eksisterendeBidragssak)

        return (oppdaterteRoller + nyeBarn + nyeBidragspliktigeOgMottakere).toSet()
    }

    fun validerRoller(roller: Set<RolleDto>, fødselsdatoer: Map<Personident, LocalDate?>) {
        val fødselsnumre = roller.mapNotNull { it.fødselsnummer } + roller.mapNotNull { it.rmFødselsnummer() }

        require(fødselsdatoer.keys.containsAll(fødselsnumre)) {
            "Rolle forsøk opprettet for person som ikke finnes."
        }

        val samhandlere = roller.mapNotNull { it.rmSamhandlerId() }
        samhandlere.forEach {
            // Sjekk at samhandlere eksisterer (kaster feil hvis de ikke finnes).
            samhandlerClient.hentSamhandler(it)
        }
    }

    fun berikRollerMedFødselsdato(roller: Set<RolleDto>, fødselsdatoer: Map<Personident, LocalDate?>): List<RolleMedFødselsdato> {
        validerRoller(roller, fødselsdatoer)
        return roller.map { it.medFødselsdato(fødselsdatoer) }
    }

    private fun finnFørsteLedigeObjektnummer(eksisterendeRoller: Collection<Rolle>): Int {
        val høyesteBrukte = eksisterendeRoller.mapNotNull { it.objektnummer?.toInt() }.maxOrNull() ?: 0
        return maxOf(høyesteBrukte + 1, FØRSTE_OBJEKTNUMMER_BARN)
    }

    private fun oppdaterEksiterendeRoller(
        dtoRollerTilOppdatering: List<RolleMedFødselsdato>,
        eksisterendeBidragssak: Bidragssak,
        fødselsdatoer: Map<Personident, LocalDate?>,
    ): List<Rolle> {
        val barnDtoMap =
            dtoRollerTilOppdatering
                .filter { it.rolle.type == Rolletype.BARN && it.fødselsnummer != null }
                .associateBy { it.fødselsnummer!!.verdi }
        val originalDtoer = dtoRollerTilOppdatering.map { it.rolle }

        return eksisterendeBidragssak.roller.flatMap { eksisterendeRolle ->
            when (eksisterendeRolle.rolleType) {
                Rolletype.BARN -> oppdaterBarnRolle(eksisterendeRolle, barnDtoMap[eksisterendeRolle.fødselsnummer], eksisterendeBidragssak, fødselsdatoer)
                Rolletype.BIDRAGSPLIKTIG, Rolletype.BIDRAGSMOTTAKER -> oppdaterBmBpRolle(originalDtoer, eksisterendeRolle)
                else -> listOf(eksisterendeRolle)
            }
        }
    }

    private fun oppdaterBmBpRolle(
        rolleDtoer: List<RolleDto>,
        rolle: Rolle,
    ): Set<Rolle> {
        val rolleDto = rolleDtoer.find { it.type == rolle.rolleType }
        return if (rolleDto == null) {
            setOf(rolle)
        } else {
            setOf(
                rolle.apply {
                    fødselsnummer = rolleDto.fødselsnummer?.verdi
                    ukjentPart = if (rolle.fødselsnummer == null && rolle.samhandlerIdent == null) UkjentPart.UK else null
                },
            )
        }
    }

    private fun oppdaterBarnRolle(
        eksisterendeRolle: Rolle,
        dtoTilOppdatering: RolleMedFødselsdato?,
        eksisterendeBidragssak: Bidragssak,
        fødselsdatoer: Map<Personident, LocalDate?>,
    ): List<Rolle> {
        if (dtoTilOppdatering == null) {
            return listOf(eksisterendeRolle)
        }

        val ønsketRmFnr = dtoTilOppdatering.rmFødselsnummer?.verdi
        val ønsketRmSam = dtoTilOppdatering.rmSamhandlerId?.verdi

        // Finn nåværende RM basert på rmRolleId (koblingen barnet har i dag)
        val nåværendeRm: Rolle? =
            eksisterendeRolle.rmRolleId?.let { rmId ->
                eksisterendeBidragssak.roller.firstOrNull { it.rolleId == rmId && it.rolleType == Rolletype.REELMOTTAKER }
            }

        val verge = dtoTilOppdatering.harRM && dtoTilOppdatering.rolle.erVerge()
        eksisterendeRolle.mottagerErVerge = verge

        if (!dtoTilOppdatering.harRM) {
            eksisterendeRolle.rmRolleId = null
            return listOf(eksisterendeRolle)
        }

        if (nåværendeRm != null && nåværendeRm.erReellMottakerMedIdent(ønsketRmFnr, ønsketRmSam)) {
            val delesMedAndre = eksisterendeBidragssak.roller.any {
                it !== eksisterendeRolle && it.rmRolleId == nåværendeRm.rolleId
            }
            if (nåværendeRm.mottagerErVerge == verge || !delesMedAndre) {
                nåværendeRm.mottagerErVerge = verge
                return listOf(eksisterendeRolle)
            }
        }

        val matchendeMottaker = eksisterendeBidragssak.roller.firstOrNull {
            it.erReellMottakerMedIdent(ønsketRmFnr, ønsketRmSam) && it.mottagerErVerge == verge
        }
        eksisterendeRolle.rmRolleId = matchendeMottaker?.rolleId
        if (matchendeMottaker != null) {
            return listOf(eksisterendeRolle)
        }

        val mottakerFødselsdato = dtoTilOppdatering.rmFødselsnummer?.let { mottakerIdent ->
            val lagretFødselsdato = nåværendeRm
                ?.takeIf { it.fødselsnummer == mottakerIdent.verdi }
                ?.fødselsdato
            lagretFødselsdato ?: fødselsdatoer[mottakerIdent]
        }
        val nyReellMottaker =
            Rolle(
                fødselsnummer = ønsketRmFnr,
                samhandlerIdent = ønsketRmSam,
                rolleType = Rolletype.REELMOTTAKER,
                fødselsdato = mottakerFødselsdato,
                mottagerErVerge = verge,
                bidragssak = eksisterendeBidragssak,
            )

        return listOf(eksisterendeRolle, nyReellMottaker)
    }

    private fun Rolle.erReellMottakerMedIdent(fødselsnummer: String?, samhandlerIdent: String?): Boolean = rolleType == Rolletype.REELMOTTAKER &&
        (
            (fødselsnummer != null && this.fødselsnummer == fødselsnummer) ||
                (samhandlerIdent != null && this.samhandlerIdent == samhandlerIdent)
            )
}
