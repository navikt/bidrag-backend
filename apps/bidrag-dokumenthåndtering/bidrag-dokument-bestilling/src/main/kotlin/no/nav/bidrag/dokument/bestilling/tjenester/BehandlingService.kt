package no.nav.bidrag.dokument.bestilling.tjenester

import no.nav.bidrag.dokument.bestilling.consumer.BidragBBMConsumer
import no.nav.bidrag.dokument.bestilling.consumer.BidragBehandlingConsumer
import no.nav.bidrag.dokument.bestilling.consumer.dto.BehandlingDetaljerDtoV2
import no.nav.bidrag.dokument.bestilling.model.fantIkkeBehandling
import no.nav.bidrag.domene.enums.behandling.Behandlingstema
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.behandling.tilStønadstype
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.transport.dokumentmaler.VedtakDetaljer
import no.nav.bidrag.transport.dokumentmaler.VedtakSaksbehandlerInfo
import org.springframework.stereotype.Service

@Service
class BehandlingService(
    private val bidragBehandlingConsumer: BidragBehandlingConsumer,
    private val bidragBBMConsumer: BidragBBMConsumer,
) {
    fun hentBehandling(behandlingId: Int): BehandlingDetaljerDtoV2? = bidragBehandlingConsumer.hentBehandling(behandlingId)
    fun hentIdentSøknadsbarn(
        behandlingId: Int,
        søknadId: Long?,
    ): List<String>? {
        val behandlingDto = hentBehandling(behandlingId) ?: return null
        return behandlingDto.roller
            .filter { søknadId == null || it.søknader.any { søknad -> søknad.søknadsId == søknadId } }
            .filter { it.rolletype == Rolletype.BARN }
            .map { it.ident!! }
    }

    fun hentVedtakDetaljer(behandlingId: Int): VedtakDetaljer {
        val behandlingDto = hentBehandling(behandlingId) ?: fantIkkeBehandling(behandlingId)
        return VedtakDetaljer(
            årsakKode = behandlingDto.årsak,
            avslagsKode = behandlingDto.avslag,
            type = behandlingDto.type,
            virkningstidspunkt = behandlingDto.virkningstidspunkt,
            mottattDato = behandlingDto.mottattdato,
            søknadFra = behandlingDto.søktAv.tilBakoverkompatibelBrev(),
            soktFraDato = behandlingDto.søktFomDato,
            saksbehandlerInfo =
            VedtakSaksbehandlerInfo(
                navn = behandlingDto.opprettetAv.navn ?: "",
                ident = behandlingDto.opprettetAv.ident,
            ),
            engangsbeløptype = behandlingDto.engangsbeløptype,
            stønadstype = behandlingDto.stønadstype,
            vedtakstype = behandlingDto.vedtakstype,
            resultat = emptyList(),
        )
    }

    fun hentVedtakDetaljer(søknadsid: Long): VedtakDetaljer {
        val søknad = hentSøknad(søknadsid)
        return VedtakDetaljer(
            årsakKode = null,
            avslagsKode = null,
            type = søknad.behandlingstema.tilTypeBehandling(),
            virkningstidspunkt = null,
            mottattDato = søknad.søknadMottattDato,
            søknadFra = søknad.søktAvType.tilBakoverkompatibelBrev(),
            soktFraDato = søknad.søknadFomDato,
            saksbehandlerInfo = VedtakSaksbehandlerInfo(navn = "", ident = ""),
            engangsbeløptype = if (søknad.behandlingstema == Behandlingstema.SÆRBIDRAG) Engangsbeløptype.SÆRBIDRAG else null,
            stønadstype = søknad.behandlingstema.tilStønadstype(),
            vedtakstype = søknad.behandlingstype.tilVedtakstype(),
            resultat = emptyList(),
        )
    }

    private fun hentSøknad(søknadsid: Long) = bidragBBMConsumer.hentSøknad(søknadsid).søknad

    private fun Behandlingstema.tilTypeBehandling() = when (this) {
        Behandlingstema.FORSKUDD -> TypeBehandling.FORSKUDD
        Behandlingstema.SÆRBIDRAG -> TypeBehandling.SÆRBIDRAG
        Behandlingstema.BIDRAG_18_ÅR, Behandlingstema.BIDRAG_18_ÅR_PLUSS_TILLEGGSBIDRAG -> TypeBehandling.BIDRAG_18_ÅR
        else -> TypeBehandling.BIDRAG
    }
}
