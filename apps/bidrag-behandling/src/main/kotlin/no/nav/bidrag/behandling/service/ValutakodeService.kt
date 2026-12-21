package no.nav.bidrag.behandling.service

import no.nav.bidrag.behandling.dto.v1.valuta.ValutakodeDto
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import org.springframework.stereotype.Service
import java.time.LocalDate

@Service
class ValutakodeService {
    fun hentGyldigeValutakoder(
        fom: LocalDate,
        tom: LocalDate?,
    ): List<ValutakodeDto> {
        require(tom == null || !tom.isBefore(fom)) { "tom kan ikke være før fom" }

        return Valutakode.entries
            .filter { it.gyldigForPeriode(fom, tom) }
            .map {
                ValutakodeDto(
                    kode = it.name,
                    visningsnavn = it.visningsnavn,
                )
            }
    }

    private fun Valutakode.gyldigForPeriode(fom: LocalDate, tom: LocalDate?): Boolean = if (tom == null) {
        aktiv(fom)
    } else {
        aktiv(fom) && aktiv(tom)
    }
}
