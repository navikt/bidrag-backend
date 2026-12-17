package no.nav.bidrag.behandling.service

import io.micrometer.core.annotation.Timed
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.transformers.beregning.EvnevurderingBeregningResultat
import no.nav.bidrag.behandling.ugyldigForespørsel
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragssak
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.felles.toYearMonth
import org.springframework.stereotype.Service

@Service
class BeregningEvnevurderingService(
    private val hentLøpendeBidragService: HentLøpendeBidragService,
) {
    @Timed
    fun hentLøpendeBidragForBehandling(behandling: Behandling): EvnevurderingBeregningResultat {
        val virkningstidspunkt = behandling.virkningstidspunkt
            ?: ugyldigForespørsel("Virkningstidspunkt mangler for behandling ${behandling.id}")
        val bpIdent = behandling.bidragspliktig?.ident?.let(::Personident)
            ?: ugyldigForespørsel("Bidragspliktig mangler for behandling ${behandling.id}")
        val beregningsperiode = ÅrMånedsperiode(virkningstidspunkt.toYearMonth(), virkningstidspunkt.toYearMonth().plusMonths(1))
        val løpendeBidrag = hentLøpendeBidragService.hentLøpendeBidragForPeriode(bpIdent, beregningsperiode)
        val perioder = løpendeBidrag.map { bidrag ->
            bidrag to requireNotNull(bidrag.periodeListe.singleOrNull()) {
                "Forventet én løpende bidragsperiode for sak ${bidrag.sak} og stønadstype ${bidrag.type}"
            }
        }
        return EvnevurderingBeregningResultat(
            beregnetBeløpListe = BidragBeregningResponsDto(
                perioder.mapNotNull { (bidrag, periode) ->
                    periode.beregning?.copy(
                        saksnummer = bidrag.sak.verdi,
                        personidentBarn = bidrag.kravhaver,
                        stønadstype = bidrag.type,
                    )
                },
            ),
            løpendeBidragsaker = perioder.map { (bidrag, periode) ->
                LøpendeBidragssak(
                    sak = bidrag.sak,
                    type = bidrag.type,
                    kravhaver = bidrag.kravhaver,
                    løpendeBeløp = periode.løpendeBeløp,
                    valutakode = periode.valutakode.takeIf { it.isNotEmpty() }?.let { Valutakode.valueOf(it) } ?: Valutakode.NOK,
                )
            },
        )
    }
}
