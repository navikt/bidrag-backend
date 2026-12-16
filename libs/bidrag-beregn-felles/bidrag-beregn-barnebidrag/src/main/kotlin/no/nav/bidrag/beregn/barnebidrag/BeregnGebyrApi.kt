package no.nav.bidrag.beregn.barnebidrag

import no.nav.bidrag.beregn.barnebidrag.beregning.BeregnGebyrService
import no.nav.bidrag.commons.service.sjablon.SjablonService
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.Grunnlagsreferanse
import org.springframework.stereotype.Service

@Service
class BeregnGebyrApi(sjablonService: SjablonService) {

    private val service = BeregnGebyrService(sjablonService)

    /**
     * @param ikkeFørstegangsfastsettelse bidraget er tatt opp av Nav etter forskotteringsloven § 3 og det løper bidrag fra før. Da ilegges
     * det ikke gebyr, uavhengig av inntekt. Manuelt overstyrt gebyr gjelder fortsatt.
     */
    fun beregnGebyr(
        grunnlagsliste: List<GrunnlagDto>,
        referanseTilRolle: Grunnlagsreferanse,
        referansePostfix: String? = null,
        ikkeFørstegangsfastsettelse: Boolean = false,
    ) = service.beregnGebyr(grunnlagsliste, referanseTilRolle, referansePostfix, ikkeFørstegangsfastsettelse)
}
