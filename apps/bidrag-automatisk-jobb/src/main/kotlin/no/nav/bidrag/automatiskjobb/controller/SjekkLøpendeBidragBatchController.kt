package no.nav.bidrag.automatiskjobb.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatch
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkAvvikRepository
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkRepository
import no.nav.security.token.support.core.api.Protected
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.math.BigDecimal

@Protected
@RestController
@Tag(name = "Løpende bidrag sjekk batch")
class SjekkLøpendeBidragBatchController(
    private val sjekkLøpendeBidragBatch: SjekkLøpendeBidragBatch,
    private val sjekkRepository: LøpendeBidragSjekkRepository,
    private val avvikRepository: LøpendeBidragSjekkAvvikRepository,
) {
    @PostMapping("/batch/sjekk-lopende-bidrag")
    @Operation(
        summary = "Start batch som sjekker vedtak med LØPENDE_BIDRAG_PERIODE mot ny beregningsimplementasjon",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun startSjekkLøpendeBidragBatch(
        @RequestParam(required = false)
        @Parameter(description = "Start fra og med vedtaksid større enn denne verdien")
        fraVedtaksid: Int? = null,
        @RequestParam(required = false, defaultValue = "false")
        @Parameter(description = "Fortsett fra høyeste tidligere sjekkede vedtaksid i databasen")
        fortsettFraSiste: Boolean = false,
        @RequestParam(required = false, defaultValue = "false")
        @Parameter(description = "Sjekk allerede sjekkede vedtak på nytt")
        sjekkPåNytt: Boolean = false,
        @RequestParam(required = false)
        @Parameter(description = "Maks antall vedtak som skal behandles i denne kjøringen")
        maksAntall: Int? = null,
        @RequestParam(required = false)
        @Parameter(description = "Kommaseparert liste med spesifikke vedtaksider som skal sjekkes")
        vedtaksider: String? = null,
    ): ResponseEntity<Any> {
        sjekkLøpendeBidragBatch.start(
            fraVedtaksid = fraVedtaksid,
            fortsettFraSiste = fortsettFraSiste,
            sjekkPåNytt = sjekkPåNytt,
            maksAntall = maksAntall,
            vedtaksider = vedtaksider,
        )
        return ResponseEntity.ok().build()
    }

    @GetMapping("/batch/sjekk-lopende-bidrag/rapport")
    @Operation(
        summary = "Hent rapport over vedtak med avvik i samværsklasse for løpende bidrag",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun hentRapport(): ResponseEntity<LøpendeBidragSjekkRapportDto> {
        val antallOk = sjekkRepository.countByStatus(LøpendeBidragSjekkStatus.OK)
        val antallMedAvvik = sjekkRepository.countByStatus(LøpendeBidragSjekkStatus.AVVIK)
        val antallFeilet = sjekkRepository.countByStatus(LøpendeBidragSjekkStatus.FEILET)
        val avvik = avvikRepository.findAllByOrderByVedtaksidAscPeriodeFomAsc().map {
            LøpendeBidragAvvikRapportDto(
                vedtaksid = it.vedtaksid,
                saksnummer = it.saksnummer,
                løpendeSaksnummer = it.løpendeSaksnummer,
                løpendeVedtaksid = it.løpendeVedtaksid,
                periodeFom = it.periodeFom,
                periodeTom = it.periodeTom,
                samværsklasseGammel = it.samværsklasseGammel,
                samværsklasseNy = it.samværsklasseNy,
                valutakode = it.valutakode,
                løpendeBeløpGammel = it.løpendeBeløpGammel,
                løpendeBeløpNy = it.løpendeBeløpNy,
                samværsfradragGammelNok = it.samværsfradragGammelNok,
                samværsfradragNyNok = it.samværsfradragNyNok,
                totalUGammelNok = it.totalUGammelNok,
                totalUNyNok = it.totalUNyNok,
                totalUDiffNok = it.totalUDiffNok,
            )
        }

        return ResponseEntity.ok(
            LøpendeBidragSjekkRapportDto(
                antallSjekket = antallOk + antallMedAvvik + antallFeilet,
                antallOk = antallOk,
                antallMedAvvik = antallMedAvvik,
                antallFeilet = antallFeilet,
                høyesteVedtaksid = sjekkRepository.finnHøyesteVedtaksid(),
                avvik = avvik,
            ),
        )
    }

    @GetMapping("/batch/sjekk-lopende-bidrag/rapport/csv", produces = ["text/csv; charset=utf-8"])
    @Operation(
        summary = "Last ned CSV-rapport over vedtak med avvik i samværsklasse for løpende bidrag",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun hentRapportCsv(): ResponseEntity<String> {
        val avvik = avvikRepository.findAllByOrderByVedtaksidAscPeriodeFomAsc()
        val csv = buildString {
            appendLine(CSV_HEADER)
            avvik.forEach {
                appendLine(
                    listOf(
                        it.vedtaksid,
                        it.saksnummer,
                        it.løpendeSaksnummer,
                        it.løpendeVedtaksid ?: "",
                        it.periodeFom,
                        it.periodeTom ?: "",
                        it.samværsklasseGammel ?: "",
                        it.samværsklasseNy ?: "",
                        it.valutakode ?: "",
                        it.løpendeBeløpGammel ?: "",
                        it.løpendeBeløpNy ?: "",
                        it.samværsfradragGammelNok ?: "",
                        it.samværsfradragNyNok ?: "",
                        it.totalUGammelNok ?: "",
                        it.totalUNyNok ?: "",
                        it.totalUDiffNok ?: "",
                    ).joinToString(";"),
                )
            }
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"lopende-bidrag-avvik.csv\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
            .body(csv)
    }

    companion object {
        private const val CSV_HEADER =
            "vedtaksid;saksnummer;lopendeSaksnummer;lopendeVedtaksid;periodeFom;periodeTom;" +
                "samvaersklasseGammel;samvaersklasseNy;valutakode;lopendeBelopGammel;lopendeBelopNy;" +
                "samvaersfradragGammelNok;samvaersfradragNyNok;totalUGammelNok;totalUNyNok;totalUDiffNok"
    }
}

data class LøpendeBidragSjekkRapportDto(
    val antallSjekket: Long,
    val antallOk: Long,
    val antallMedAvvik: Long,
    val antallFeilet: Long,
    val høyesteVedtaksid: Int,
    val avvik: List<LøpendeBidragAvvikRapportDto>,
)

data class LøpendeBidragAvvikRapportDto(
    val vedtaksid: Int,
    val saksnummer: String,
    val løpendeSaksnummer: String,
    val løpendeVedtaksid: Int?,
    val periodeFom: String,
    val periodeTom: String?,
    val samværsklasseGammel: String?,
    val samværsklasseNy: String?,
    val valutakode: String?,
    val løpendeBeløpGammel: BigDecimal?,
    val løpendeBeløpNy: BigDecimal?,
    val samværsfradragGammelNok: BigDecimal?,
    val samværsfradragNyNok: BigDecimal?,
    val totalUGammelNok: BigDecimal?,
    val totalUNyNok: BigDecimal?,
    val totalUDiffNok: BigDecimal?,
)
