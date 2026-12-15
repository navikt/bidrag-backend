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
                saksnummer = resultat?.saksnummer,
                stønadstype = resultat?.stønadstype,
                status = resultat?.status,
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
        val avvik = hentAlleAvvik()
        val csv = buildString {
            appendLine(CSV_HEADER)
            avvik.forEach {
                appendLine(
                    listOf(
                        it.vedtaksid,
                        it.saksnummer,
                        it.barnIdent ?: "",
                        it.stønadstype ?: "",
                        it.vedtaksidLøpendeBidrag ?: "",
                        "${it.periode.fom} - ${it.periode.til ?: ""}".trimEnd(),
                        it.løpendeBidrag ?: "",
                        it.resultatVedtak.samværsklasse ?: "",
                        it.resultatNyBeregning.samværsklasse ?: "",
                        it.resultatVedtak.beregnetTotalbidrag ?: "",
                        it.resultatNyBeregning.beregnetTotalbidrag ?: "",
                        it.beregnetTotalbidragDiff ?: "",
                        it.resultatVedtak.evnesprekk ?: "",
                        it.resultatNyBeregning.evnesprekk ?: "",
                        it.resultatVedtak.beregnetBeløp ?: "",
                        it.resultatNyBeregning.beregnetBeløp ?: "",
                        it.beregnetBeløpDiff ?: "",
                        it.beregningFeilmelding ?: "",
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
        saksnummer = saksnummer,
        barnIdent = barnIdent,
        stønadstype = stønadstype,
        vedtaksidLøpendeBidrag = vedtaksidLøpendeBidrag,
        periode = periode,
        løpendeBidrag = løpendeBidrag,
        resultatVedtak = resultatVedtak,
        resultatNyBeregning = resultatNyBeregning,
        beregnetTotalbidragDiff = beregnetTotalbidragDiff,
        beregnetBeløpDiff = beregnetBeløpDiff,
        beregningFeilmelding = beregningFeilmelding,
    )

    companion object {
        private const val CSV_HEADER =
            "vedtaksid;saksnummer;barnIdent;stonadstype;vedtaksidLopendeBidrag;periode;lopendeBidrag;" +
                "samvaersklasseVedtak;samvaersklasseNyBeregning;beregnetTotalbidragVedtak;beregnetTotalbidragNyBeregning;beregnetTotalbidragDiff;" +
                "evnesprekkVedtak;evnesprekkNyBeregning;beregnetBelopVedtak;beregnetBelopNyBeregning;beregnetBelopDiff;beregningFeilmelding"
    }
}

data class ValiderBeregningVedtakResponsDto(
    val vedtaksid: Int,
    val saksnummer: String?,
    val stønadstype: Stønadstype?,
    val status: ValiderBeregningStatus?,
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
    val saksnummer: String,
    val barnIdent: String?,
    val stønadstype: Stønadstype?,
    val vedtaksidLøpendeBidrag: Int?,
    val periode: ÅrMånedsperiode,
    val løpendeBidrag: BigDecimal?,
    val resultatVedtak: ValiderBeregningResultatData = ValiderBeregningResultatData(),
    val resultatNyBeregning: ValiderBeregningResultatData = ValiderBeregningResultatData(),
    val beregnetTotalbidragDiff: BigDecimal? = null,
    val beregnetBeløpDiff: BigDecimal? = null,
    val beregningFeilmelding: String? = null,
)
