package no.nav.bidrag.beregn.særbidrag

import no.nav.bidrag.beregn.core.service.ValutakursService
import no.nav.bidrag.beregn.særbidrag.service.BeregnSærbidragService
import no.nav.bidrag.commons.service.sjablon.EnableSjablonProvider
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.beregning.særbidrag.BeregnetSærbidragResultat
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.stereotype.Service

/**
 * BeregnSærbidragApi eksponerer api for å beregne særbidrag.
 *
 * For å ta i bruk beregnings-apiet må følgende gjøres:
 *
 * Legg til Import-annotering i konfigurasjonen for å initalisere BeregnSærbidragApi-bønnen
 * ```kotlin
 * @Import(BeregnSærbidragApi::class)
 * ```
 *
 * Definer BIDRAG_SJABLON_URL miljøvariabler i naiskonfigurasjonen.
 * ```yaml
 *   BIDRAG_SJABLON_URL: https://bidrag-sjablon.<prod-fss|dev-fss>-pub.nais.io/bidrag-sjablon
 * ```
 *
 *  Åpne outbound traffik for `BIDRAG_SJABLON_URL` i naiskonfigurasjonen
 *
 * Manglende valutakurser hentes gjennom ValutakursService. Spring-oppsett må ha
 * BIDRAG_GRUNNLAG_URL og en RestTemplate med qualifier "azure".
 * Ved direkte opprettelse kan ValutakursService gis i konstruktøren, også som mock.
 * Uten tjenesten må alle nødvendige kurser finnes i grunnlaget.
 */
@EnableSjablonProvider
@Service
@Import(ValutakursService::class)
class BeregnSærbidragApi private constructor(private val service: BeregnSærbidragService) {
    @Autowired
    constructor(valutakursService: ValutakursService) : this(BeregnSærbidragService(valutakursService = valutakursService))

    constructor() : this(BeregnSærbidragService())

    fun beregn(beregnSærbidragGrunnlag: BeregnGrunnlag, vedtakstype: Vedtakstype): BeregnetSærbidragResultat = service.beregn(beregnSærbidragGrunnlag, vedtakstype)

    /**
     * Gir true hvis barnets inntekt er lik eller høyere enn 100 ganger forskuddssats, slik at barnet er selvforsørget hvis ikke
     * saksbehandler vurderer at det er rimelig å innvilge særbidrag. Beregner bare BPs andel, så løpende bidrag trengs ikke i grunnlaget.
     */
    fun barnetsInntektErOverGrensenForSelvforsørget(beregnSærbidragGrunnlag: BeregnGrunnlag, vedtakstype: Vedtakstype): Boolean = service.barnetsInntektErOverGrensenForSelvforsørget(beregnSærbidragGrunnlag, vedtakstype)
}
