package no.nav.bidrag.automatiskjobb.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatch
import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragSjekk
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkRepository
import no.nav.bidrag.automatiskjobb.service.SjekkLøpendeBidragService
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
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
@Tag(name = "Løpende bidrag sjekk batch")
class SjekkLøpendeBidragBatchController(
    private val sjekkLøpendeBidragBatch: SjekkLøpendeBidragBatch,
    private val sjekkLøpendeBidragService: SjekkLøpendeBidragService,
    private val sjekkRepository: LøpendeBidragSjekkRepository,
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

    @PostMapping("/admin/sjekk-lopende-bidrag/{vedtaksid}")
    @Operation(
        summary = "Sjekk ett enkelt vedtak direkte utenom batch og lagre resultatet i databasen",
        security = [SecurityRequirement(name = "bearer-key")],
    )
    fun sjekkEnkeltVedtak(
        @PathVariable
        @Parameter(description = "Vedtaksid som skal sjekkes")
        vedtaksid: Int,
        @RequestParam(required = false, defaultValue = "true")
        @Parameter(description = "Sjekk vedtaket på nytt selv om det allerede er lagret")
        sjekkPåNytt: Boolean = true,
    ): ResponseEntity<LøpendeBidragSjekkVedtakResponsDto> {
        sjekkLøpendeBidragService.sjekkVedtak(vedtaksid, sjekkPåNytt = sjekkPåNytt)
        val sjekk = sjekkRepository.findByVedtaksid(vedtaksid)
        val avvik = sjekk?.avvik
            ?.sortedBy { it.periode.fom }
            ?.map { it.tilRapportDto(sjekk) }
            ?: emptyList()

        return ResponseEntity.ok(
            LøpendeBidragSjekkVedtakResponsDto(
                vedtaksid = vedtaksid,
                saksnummer = sjekk?.saksnummer,
                status = sjekk?.status,
                feilmelding = sjekk?.feilmelding,
                avvik = avvik,
            ),
        )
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
        val avvik = hentAlleAvvik()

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
                        it.samværsklasseGammel ?: "",
                        it.samværsklasseNy ?: "",
                        it.totalUGammel ?: "",
                        it.totalUNy ?: "",
                        it.totalUDiff ?: "",
                        it.evnesprekkGammel ?: "",
                        it.evnesprekkNy ?: "",
                        it.beregnetBeløpGammel ?: "",
                        it.beregnetBeløpNy ?: "",
                        it.beregnetBeløpDiff ?: "",
                        it.beregningFeilmelding ?: "",
                    ).joinToString(";"),
                )
            }
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"lopende-bidrag-avvik.csv\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
            .body(csv)
    }

    private fun hentAlleAvvik(): List<LøpendeBidragAvvikRapportDto> = sjekkRepository
        .findAllByStatusOrderByVedtaksidAsc(LøpendeBidragSjekkStatus.AVVIK)
        .flatMap { sjekk ->
            sjekk.avvik
                .sortedBy { it.periode.fom }
                .map { it.tilRapportDto(sjekk) }
        }

    private fun LøpendeBidragAvvikData.tilRapportDto(sjekk: LøpendeBidragSjekk) = LøpendeBidragAvvikRapportDto(
        vedtaksid = sjekk.vedtaksid,
        saksnummer = saksnummer,
        barnIdent = barnIdent,
        stønadstype = stønadstype,
        vedtaksidLøpendeBidrag = vedtaksidLøpendeBidrag,
        periode = periode,
        løpendeBidrag = løpendeBidrag,
        samværsklasseGammel = samværsklasseGammel,
        samværsklasseNy = samværsklasseNy,
        totalUGammel = beregnetTotalbidragGammel,
        totalUNy = beregnetTotalbidragNy,
        totalUDiff = beregnetTotalbidragDiff,
        evnesprekkGammel = evnesprekkGammel,
        evnesprekkNy = evnesprekkNy,
        beregnetBeløpGammel = beregnetBeløpGammel,
        beregnetBeløpNy = beregnetBeløpNy,
        beregnetBeløpDiff = beregnetBeløpDiff,
        beregningFeilmelding = beregningFeilmelding,
    )

    companion object {
        private const val CSV_HEADER =
            "vedtaksid;saksnummer;barnIdent;stonadstype;vedtaksidLopendeBidrag;periode;lopendeBidrag;" +
                "samvaersklasseGammel;samvaersklasseNy;totalUGammel;totalUNy;totalUDiff;" +
                "evnesprekkGammel;evnesprekkNy;beregnetBelopGammel;beregnetBelopNy;beregnetBelopDiff;beregningFeilmelding"
    }
}

data class LøpendeBidragSjekkVedtakResponsDto(
    val vedtaksid: Int,
    val saksnummer: String?,
    val status: LøpendeBidragSjekkStatus?,
    val feilmelding: String?,
    val avvik: List<LøpendeBidragAvvikRapportDto>,
)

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
    val barnIdent: String?,
    val stønadstype: Stønadstype?,
    val vedtaksidLøpendeBidrag: Int?,
    val periode: ÅrMånedsperiode,
    val løpendeBidrag: BigDecimal?,
    val samværsklasseGammel: Samværsklasse?,
    val samværsklasseNy: Samværsklasse?,
    val totalUGammel: BigDecimal?,
    val totalUNy: BigDecimal?,
    val totalUDiff: BigDecimal?,
    val evnesprekkGammel: Boolean? = null,
    val evnesprekkNy: Boolean? = null,
    val beregnetBeløpGammel: BigDecimal? = null,
    val beregnetBeløpNy: BigDecimal? = null,
    val beregnetBeløpDiff: BigDecimal? = null,
    val beregningFeilmelding: String? = null,
)
