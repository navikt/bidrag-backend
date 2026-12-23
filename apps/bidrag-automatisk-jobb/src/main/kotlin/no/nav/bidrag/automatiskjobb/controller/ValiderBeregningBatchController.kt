package no.nav.bidrag.automatiskjobb.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatch
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregning
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.ValiderBeregningRepository
import no.nav.bidrag.automatiskjobb.service.ValiderBeregningService
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.security.token.support.core.api.Protected
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.math.BigDecimal
import java.time.LocalDate

@Protected
@RestController
@Tag(name = "Valider beregning batch")
class ValiderBeregningBatchController(
    private val validerBeregningBatch: ValiderBeregningBatch,
    private val validerBeregningService: ValiderBeregningService,
    private val validerBeregningRepository: ValiderBeregningRepository,
) {
    @PostMapping("/batch/valider-beregning")
    @Operation(
        summary = "Start batch som validerer beregning på vedtak mot ny beregningsimplementasjon",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun startValiderBeregningBatch(
        @RequestParam(required = false)
        @Parameter(description = "Start fra og med vedtaksid større enn denne verdien")
        fraVedtaksid: Int? = null,
        @RequestParam(required = false)
        @Parameter(description = "Bare vedtak fattet fra og med denne datoen")
        fraVedtakstidspunkt: LocalDate? = null,
        @RequestParam(required = false, defaultValue = "false")
        @Parameter(description = "Fortsett fra høyeste tidligere validerte vedtaksid i databasen")
        fortsettFraSiste: Boolean = false,
        @RequestParam(required = false, defaultValue = "false")
        @Parameter(description = "Valider allerede validerte vedtak på nytt")
        sjekkPåNytt: Boolean = false,
        @RequestParam(required = false)
        @Parameter(description = "Maks antall vedtak som skal behandles i denne kjøringen")
        maksAntall: Int? = null,
        @RequestParam(required = false)
        @Parameter(description = "Kommaseparert liste med spesifikke vedtaksider som skal valideres")
        vedtaksider: String? = null,
    ): ResponseEntity<Any> {
        validerBeregningBatch.start(
            fraVedtaksid = fraVedtaksid,
            fraVedtakstidspunkt = fraVedtakstidspunkt,
            fortsettFraSiste = fortsettFraSiste,
            sjekkPåNytt = sjekkPåNytt,
            maksAntall = maksAntall,
            vedtaksider = vedtaksider,
        )
        return ResponseEntity.ok().build()
    }

    @PostMapping("/admin/valider-beregning/{vedtaksid}")
    @Operation(
        summary = "Valider beregning for ett enkelt vedtak direkte utenom batch og lagre resultatet i databasen",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun validerEnkeltVedtak(
        @PathVariable
        @Parameter(description = "Vedtaksid som skal valideres")
        vedtaksid: Int,
        @RequestParam(required = false, defaultValue = "true")
        @Parameter(description = "Valider vedtaket på nytt selv om det allerede er lagret")
        sjekkPåNytt: Boolean = true,
    ): ResponseEntity<ValiderBeregningVedtakResponsDto> {
        validerBeregningService.validerVedtak(vedtaksid, sjekkPåNytt = sjekkPåNytt)
        val resultat = validerBeregningRepository.findByVedtaksid(vedtaksid)
        val avvik = resultat?.avvik
            ?.sortedBy { it.periode.fom }
            ?.map { it.tilRapportDto(resultat) }
            ?: emptyList()

        return ResponseEntity.ok(
            ValiderBeregningVedtakResponsDto(
                vedtaksid = vedtaksid,
                saksnummer = resultat?.saksnummer?.toList() ?: emptyList(),
                enhetsnummer = resultat?.enhetsnummer,
                stønadstype = resultat?.stønadstype,
                engangsbeløpstype = resultat?.engangsbeløpstype,
                status = resultat?.status,
                evnesprekkIMinstEnPeriodeOpprinnelig = resultat?.avvik?.evnesprekkOpprinnelig(),
                evnesprekkIMinstEnPeriodeNyBeregning = resultat?.avvik?.evnesprekkNyBeregning(),
                feilmelding = resultat?.feilmelding,
                avvik = avvik,
            ),
        )
    }

    @GetMapping("/batch/valider-beregning/rapport")
    @Operation(
        summary = "Hent rapport over vedtak med avvik fra beregningsvalidering",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun hentRapport(): ResponseEntity<ValiderBeregningRapportDto> {
        val antallOk = validerBeregningRepository.countByStatus(ValiderBeregningStatus.OK)
        val antallMedAvvik = validerBeregningRepository.countByStatus(ValiderBeregningStatus.AVVIK)
        val antallFeilet = validerBeregningRepository.countByStatus(ValiderBeregningStatus.FEILET)
        val avvik = hentAlleAvvik()

        return ResponseEntity.ok(
            ValiderBeregningRapportDto(
                antallValidert = antallOk + antallMedAvvik + antallFeilet,
                antallOk = antallOk,
                antallMedAvvik = antallMedAvvik,
                antallFeilet = antallFeilet,
                høyesteVedtaksid = validerBeregningRepository.finnHøyesteVedtaksid(),
                avvik = avvik,
            ),
        )
    }

    @GetMapping("/batch/valider-beregning/rapport/csv", produces = ["text/csv; charset=utf-8"])
    @Operation(
        summary = "Last ned CSV-rapport over vedtak med avvik fra beregningsvalidering",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun hentRapportCsv(): ResponseEntity<String> {
        val vedtakMedAvvik = validerBeregningRepository
            .findAllByStatusOrderByVedtaksidAsc(ValiderBeregningStatus.AVVIK)
        val csv = buildString {
            appendLine(CSV_HEADER)
            vedtakMedAvvik.forEach {
                appendLine(
                    listOf(
                        it.vedtaksid,
                        it.saksnummer ?: "",
                        it.enhetsnummer ?: "",
                        it.stønadstype ?: it.engangsbeløpstype ?: "",
                        it.avvik.evnesprekkOpprinnelig() ?: "",
                        it.avvik.evnesprekkNyBeregning() ?: "",
                    ).joinToString(";"),
                )
            }
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"valider-beregning-avvik.csv\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
            .body(csv)
    }

    private fun hentAlleAvvik(): List<ValiderBeregningAvvikRapportDto> = validerBeregningRepository
        .findAllByStatusOrderByVedtaksidAsc(ValiderBeregningStatus.AVVIK)
        .flatMap { resultat ->
            resultat.avvik
                .sortedBy { it.periode.fom }
                .map { it.tilRapportDto(resultat) }
        }

    private fun ValiderBeregningAvvikData.tilRapportDto(resultat: ValiderBeregning) = ValiderBeregningAvvikRapportDto(
        vedtaksid = resultat.vedtaksid,
        enhetsnummer = resultat.enhetsnummer,
        saksnummer = saksnummer,
        barnIdent = barnIdent,
        erRevurderingsbarn = erRevurderingsbarn,
        stønadstype = stønadstype,
        engangsbeløpstype = engangsbeløpstype,
        periode = periode,
        gjeldendeVedtak = gjeldendeVedtak,
        nyBeregning = nyBeregning,
        sumBeregnetTotalbidragDiff = sumBeregnetTotalbidragDiff,
        beregnetBeløpDiff = beregnetBeløpDiff,
        beregningFeilmelding = beregningFeilmelding,
        manglerVurderingAvRimeligÅInnvilge = manglerVurderingAvRimeligÅInnvilge,
    )

    companion object {
        private const val CSV_HEADER =
            "vedtaksid;saksnummer;enhetsnummer;stonadstype;" +
                "evnesprekkIMinstEnPeriodeOpprinnelig;evnesprekkIMinstEnPeriodeNyBeregning"
    }
}

private fun List<ValiderBeregningAvvikData>.evnesprekkOpprinnelig(): Boolean? = mapNotNull { it.gjeldendeVedtak.evnesprekk }.ifEmpty { null }?.any { it }

private fun List<ValiderBeregningAvvikData>.evnesprekkNyBeregning(): Boolean? = mapNotNull { it.nyBeregning.evnesprekk }.ifEmpty { null }?.any { it }

data class ValiderBeregningVedtakResponsDto(
    val vedtaksid: Int,
    val saksnummer: List<String>,
    val enhetsnummer: String?,
    val stønadstype: Stønadstype?,
    val engangsbeløpstype: Engangsbeløptype? = null,
    val status: ValiderBeregningStatus?,
    val evnesprekkIMinstEnPeriodeOpprinnelig: Boolean?,
    val evnesprekkIMinstEnPeriodeNyBeregning: Boolean?,
    val feilmelding: String?,
    val avvik: List<ValiderBeregningAvvikRapportDto>,
)

data class ValiderBeregningRapportDto(
    val antallValidert: Long,
    val antallOk: Long,
    val antallMedAvvik: Long,
    val antallFeilet: Long,
    val høyesteVedtaksid: Int,
    val avvik: List<ValiderBeregningAvvikRapportDto>,
)

data class ValiderBeregningAvvikRapportDto(
    val vedtaksid: Int,
    val enhetsnummer: String?,
    val saksnummer: String,
    val barnIdent: String?,
    val erRevurderingsbarn: Boolean,
    val stønadstype: Stønadstype?,
    val engangsbeløpstype: Engangsbeløptype? = null,
    val periode: ÅrMånedsperiode,
    val gjeldendeVedtak: ValiderBeregningResultatData = ValiderBeregningResultatData(),
    val nyBeregning: ValiderBeregningResultatData = ValiderBeregningResultatData(),
    val sumBeregnetTotalbidragDiff: BigDecimal? = null,
    val beregnetBeløpDiff: BigDecimal? = null,
    val beregningFeilmelding: String? = null,
    val manglerVurderingAvRimeligÅInnvilge: Boolean? = null,
)
