package no.nav.bidrag.transport.grunnlag

import io.swagger.v3.oas.annotations.media.Schema
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

data class ValutakursgrunnlagDto(
    @Schema(description = "Valutakursgrunnlag-id")
    val valutakursgrunnlagId: Int = 0,

    @Schema(description = "Angir om nåværende tidspunkt er på eller etter brukFra og før brukTil. Beregnes ved lesing, uavhengig av kursstatus.")
    val aktiv: Boolean = true,

    @Schema(description = "Tidspunkt valutakursgrunnlaget tas i bruk")
    val brukFra: LocalDateTime = LocalDateTime.now(),

    @Schema(description = "Tidspunkt valutakursgrunnlaget ikke lenger er aktivt, nøyaktig seks måneder etter brukFra. Sluttidspunktet er ekskludert.")
    val brukTil: LocalDateTime = brukFra.plusMonths(6),

    @Schema(description = "Hentet tidspunkt")
    val hentetTidspunkt: LocalDateTime = LocalDateTime.now(),

    @Schema(description = "Observert kurs. Null dersom henting av valuta feilet")
    val kurs: BigDecimal?,

    @Schema(description = "Eksponent i tiende potens slik at en multiplikasjon av observasjonsverdien med 10^multiplikator gir verdien av en enhet. Null dersom henting av valuta feilet")
    val multiplikator: Int?,

    @Schema(description = "Første valuta i et valutakvoteringspar. Også kalt transaksjonsvaluta")
    val basisvaluta: Valutakode,

    @Schema(description = "Andre valuta i et valutakvoteringspar. Også kalt motvaluta")
    val kvoteringsvaluta: Valutakode = Valutakode.NOK,

    @Schema(description = "Dersom true har henting av valutakurs feilet. Det kan være på grunn av at valutakurs ikke er støttet eller en annen teknisk feil")
    val feiletHenting: Boolean = false,

    @Schema(description = "Status for kursgrunnlaget")
    val status: ValutakursgrunnlagStatus = if (feiletHenting) ValutakursgrunnlagStatus.FEILET else ValutakursgrunnlagStatus.HENTET,

    @Schema(description = "Tidspunktet kursgrunnlaget sist ble oppdatert")
    val oppdatertTidspunkt: LocalDateTime? = null,

    @Schema(description = "Kilden til kursen, eller null hvis ingen kurs ble funnet")
    val kilde: ValutakursgrunnlagKilde? = null,

    @Schema(description = "Første dag i måneden kursen er hentet fra, eller null hvis ingen kurs ble funnet")
    val observasjonsdato: LocalDate? = null,
)
enum class ValutakursgrunnlagStatus {
    FEILET,
    HENTET,
    OVERSTYRT,
}

enum class ValutakursgrunnlagKilde {
    ECB,
    NORGES_BANK,
    FRANKFURTER,
    MANUELL,
}
