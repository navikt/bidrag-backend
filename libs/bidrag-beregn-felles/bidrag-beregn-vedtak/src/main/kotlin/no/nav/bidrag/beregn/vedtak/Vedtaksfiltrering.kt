package no.nav.bidrag.beregn.vedtak

import no.nav.bidrag.beregn.core.util.justerVedtakstidspunkt
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.vedtak.Vedtakskilde
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Stønadsid
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakForStønad
import no.nav.bidrag.transport.behandling.vedtak.response.søknadKlageRefId
import org.springframework.stereotype.Service

@Service
class Vedtaksfiltrering {

    /**
     * Finner vedtak som skal benyttes i evnevurdering fra en samling vedtak knyttet til en bestemt stønad. Returnerer null dersom metoden
     * ikke finner relevant vedtak. Dette kan ansees som en unntaktstilstand.
     *
     * @param vedtak samling vedtak for stønad som sendes inn til metoden
     * @param personidentSøknadsbarn personidenSøknadsbarn typisk fødselsnummer til søknadsbarnet stønaden og vedtakene gjelder for
     * @return vedtak for evnevurdering for stønaden
     */
    fun finneVedtakForEvnevurderingNy(vedtak: Collection<VedtakForStønad>, personidentSøknadsbarn: Personident): VedtakForStønad? = finneSisteManuelleVedtak(vedtak, hoppOverUendretBidrag = true)

    /**
     * Finner vedtak siste manuelle vedtak for stønadstype
     * @param vedtak samling vedtak for stønad som sendes inn til metoden
     * @return Siste manuelle vedtak
     */
    fun finneSisteManuelleVedtak(vedtak: Collection<VedtakForStønad>): VedtakForStønad? = finneSisteManuelleVedtak(vedtak, hoppOverUendretBidrag = false)

    /**
     * @param hoppOverUendretBidrag hopper over vedtak der siste periode har uendret bidrag. Et slikt vedtak har ingen egen beregning for
     * perioden, så beregningen må hentes fra vedtaket før. Er vedtaket en omgjøring, hoppes det også over vedtaket som er omgjort.
     */
    private fun finneSisteManuelleVedtak(vedtak: Collection<VedtakForStønad>, hoppOverUendretBidrag: Boolean): VedtakForStønad? {
        val omgjortAvVedtakMedUendretBidrag = mutableSetOf<Int>()
        val iterator =
            Vedtaksiterator(
                vedtak.filter { it.filtrereBortIrrelevanteVedtak() }
                    .map(VedtakForStønad::justerVedtakstidspunkt)
                    .sortedByDescending { it.vedtakstidspunkt }.tilVedtaksdetaljer(),
            )

        while (iterator.hasNext()) {
            val vedtaksdetaljer = iterator.next()

            // Et vedtak som hoppes over skal ikke påvirke søket, heller ikke når det har resultat fra annet vedtak
            if (hoppOverUendretBidrag &&
                (vedtaksdetaljer.vedtak.erSistePeriodeUendretBidrag() || vedtaksdetaljer.vedtak.vedtaksid in omgjortAvVedtakMedUendretBidrag)
            ) {
                vedtaksdetaljer.vedtak.idTilOmgjortVedtak()?.let { omgjortAvVedtakMedUendretBidrag.add(it) }
                continue
            }

            // Håndtere resultat fra annet vedtak
            if (vedtaksdetaljer.vedtak.erResultatFraAnnetVedtak()) {
                iterator.hoppeTilBeløp(vedtaksdetaljer.periode.beløp)
                if (!iterator.hasNext()) return null
                continue
            }

            // Hopp over indeksregulering
            if (vedtaksdetaljer.vedtak.erOpprettetAvBatchEllerAldersjusteringIndeksregulering()) {
                continue
            }

            return vedtaksdetaljer.vedtak
        }

        secureLogger.warn { "Fant ikke tidligere vedtak for barn med personident ${vedtak.firstOrNull()?.stønadsendring?.kravhaver?.verdi}" }
        return null
    }

    /**
     * Finner alle manuelle vedtak per stønad
     * @param vedtak samling vedtak som sendes inn til metoden
     * @return Alle manuelle vedtak
     */
    fun finneAlleManuelleVedtak(vedtak: Collection<VedtakForStønad>): List<VedtakForStønad> = vedtak
        .groupBy {
            Stønadsid(
                type = it.stønadsendring.type,
                kravhaver = it.stønadsendring.kravhaver,
                skyldner = it.stønadsendring.skyldner,
                sak = it.stønadsendring.sak,
            )
        }
        .values
        .flatMap { finneAlleManuelleVedtakForStønad(it) }

    private fun finneAlleManuelleVedtakForStønad(vedtak: Collection<VedtakForStønad>): List<VedtakForStønad> {
        val iterator =
            Vedtaksiterator(
                vedtak.filter { it.filtrereBortIrrelevanteVedtak() }
                    .map(VedtakForStønad::justerVedtakstidspunkt)
                    .sortedByDescending { it.vedtakstidspunkt }.tilVedtaksdetaljer(),
            )

        val vedtaksdetaljerListe = mutableListOf<VedtakForStønad>()
        // Vedtak som er omgjort av et vedtak med uendret bidrag. Beregningen for en periode med uendret bidrag hentes fra vedtaket før
        // det omgjorte vedtaket. Samlingen kan inneholde vedtak for flere stønader, så omgjøringen gjelder bare for samme stønad.
        val omgjortAvVedtakMedUendretBidrag = mutableSetOf<Pair<Stønadsid, Int>>()
        // Omgjorte vedtak som utelates, og vedtaket de selv omgjør
        val utelatteOmgjorteVedtak = mutableMapOf<Pair<Stønadsid, Int>, Int?>()

        while (iterator.hasNext()) {
            val vedtaksdetaljer = iterator.next()
            val stønadsid = vedtaksdetaljer.vedtak.stønadsendring.let { Stønadsid(it.type, it.kravhaver, it.skyldner, it.sak) }
            val erOmgjortAvVedtakMedUendretBidrag = (stønadsid to vedtaksdetaljer.vedtak.vedtaksid) in omgjortAvVedtakMedUendretBidrag
            if (vedtaksdetaljer.vedtak.harPeriodeMedUendretBidrag() || erOmgjortAvVedtakMedUendretBidrag) {
                vedtaksdetaljer.vedtak.idTilOmgjortVedtak()?.let { omgjortAvVedtakMedUendretBidrag.add(stønadsid to it) }
            }

            // Håndtere resultat fra annet vedtak
            if (vedtaksdetaljer.vedtak.erResultatFraAnnetVedtak()) {
                // Et omgjort vedtak skal ikke flytte søket forbi vedtaket før det
                if (erOmgjortAvVedtakMedUendretBidrag) {
                    utelatteOmgjorteVedtak[stønadsid to vedtaksdetaljer.vedtak.vedtaksid] = vedtaksdetaljer.vedtak.idTilOmgjortVedtak()
                    continue
                }
                iterator.hoppeTilBeløp(vedtaksdetaljer.periode.beløp)
                if (!iterator.hasNext()) return emptyList()
                continue
            }

            // Hopp over indeksregulering
            if (vedtaksdetaljer.vedtak.erOpprettetAvBatchEllerAldersjusteringIndeksregulering()) {
                continue
            }

            vedtaksdetaljerListe.add(vedtaksdetaljer.vedtak)
        }

        if (vedtaksdetaljerListe.isEmpty()) {
            secureLogger.warn { "Fant ingen tidligere vedtak for barn med personident ${vedtak.firstOrNull()?.stønadsendring?.kravhaver?.verdi}" }
        }

        // Et utelatt vedtak finnes ikke i listen. Vedtak som omgjør det, peker derfor videre til vedtaket det utelatte vedtaket omgjør,
        // slik at omgjøringskjeden er hel.
        return vedtaksdetaljerListe.map { vedtak ->
            val stønadsid = vedtak.stønadsendring.let { Stønadsid(it.type, it.kravhaver, it.skyldner, it.sak) }
            var omgjortVedtaksid = vedtak.idTilOmgjortVedtak()
            var antallUtelatte = 0
            while (omgjortVedtaksid != null && (stønadsid to omgjortVedtaksid) in utelatteOmgjorteVedtak && antallUtelatte < utelatteOmgjorteVedtak.size) {
                omgjortVedtaksid = utelatteOmgjorteVedtak[stønadsid to omgjortVedtaksid]
                antallUtelatte++
            }
            if (antallUtelatte > 0) vedtak.copy(stønadsendring = vedtak.stønadsendring.copy(omgjørVedtakId = omgjortVedtaksid)) else vedtak
        }.distinctBy { it.vedtaksid }
    }

    private fun VedtakForStønad.erOpprettetAvBatchEllerAldersjusteringIndeksregulering(): Boolean = kilde == Vedtakskilde.AUTOMATISK || type == Vedtakstype.INDEKSREGULERING || type == Vedtakstype.ALDERSJUSTERING

    private fun VedtakForStønad.filtrereBortIrrelevanteVedtak(): Boolean = erInnkreving() && !erIkkeRelevant()
}
