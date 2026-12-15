package no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.periode

import no.nav.bidrag.beregn.core.bo.Periode
import no.nav.bidrag.beregn.core.dto.PeriodeCore
import no.nav.bidrag.beregn.core.periode.Periodiserer
import no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.beregning.BPsBeregnedeTotalbidragBeregning
import no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.bo.BeregnBPsBeregnedeTotalbidragResultat
import no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.bo.ResultatPeriode
import no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.dto.LøpendeBidragCore
import no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.dto.LøpendeBidragGrunnlagCore
import no.nav.bidrag.beregn.særbidrag.core.bpsberegnedetotalbidrag.dto.ValutakursPeriodeCore
import no.nav.bidrag.beregn.særbidrag.core.felles.FellesPeriode
import no.nav.bidrag.domene.enums.samhandler.Valutakode

class BPsBeregnedeTotalbidragPeriode(
    private val bPsBeregnedeTotalbidragBeregning: BPsBeregnedeTotalbidragBeregning = BPsBeregnedeTotalbidragBeregning(),
) : FellesPeriode() {

    fun beregnPerioder(grunnlag: LøpendeBidragGrunnlagCore): BeregnBPsBeregnedeTotalbidragResultat {
        val valutakurser = relevanteValutakurser(grunnlag)
        val resultater = finnBeregningsperioder(grunnlag, valutakurser).map { periode ->
            val periodegrunnlag = lagPeriodegrunnlag(grunnlag, periode, valutakurser)
            ResultatPeriode(
                periode = periode,
                resultat = bPsBeregnedeTotalbidragBeregning.beregn(periodegrunnlag),
                grunnlag = periodegrunnlag,
            )
        }
        return BeregnBPsBeregnedeTotalbidragResultat(resultater)
    }

    private fun relevanteValutakurser(grunnlag: LøpendeBidragGrunnlagCore): List<ValutakursPeriodeCore> {
        val utenlandskeValutaer = grunnlag.løpendeBidragCoreListe
            .map { it.valutakode }
            .filter { it != Valutakode.NOK }
            .toSet()
        if (utenlandskeValutaer.isEmpty()) return emptyList()

        return grunnlag.valutakursPeriodeListe
            .filter { kurs ->
                kurs.valutakursListe.any { it.valutakode1 in utenlandskeValutaer && it.valutakode2 == Valutakode.NOK }
            }
            .onEach {
                require(it.periode.erGyldig()) {
                    "Valutakursgrunnlaget må ha en gyldig periode"
                }
            }
    }

    private fun finnBeregningsperioder(
        grunnlag: LøpendeBidragGrunnlagCore,
        valutakurser: List<ValutakursPeriodeCore>,
    ): List<Periode> {
        val periodiserer = Periodiserer()
            .addBruddpunkt(grunnlag.beregnDatoFra)
            .addBruddpunkt(grunnlag.beregnDatoTil)

        valutakurser
            .flatMap { listOfNotNull(it.periode.datoFom, it.periode.datoTil) }
            .forEach(periodiserer::addBruddpunkt)

        return periodiserer.finnPerioder(grunnlag.beregnDatoFra, grunnlag.beregnDatoTil)
    }

    private fun lagPeriodegrunnlag(
        grunnlag: LøpendeBidragGrunnlagCore,
        periode: Periode,
        valutakurser: List<ValutakursPeriodeCore>,
    ) = grunnlag.copy(
        beregnDatoFra = periode.datoFom,
        beregnDatoTil = requireNotNull(periode.datoTil),
        sjablonPeriodeListe = grunnlag.sjablonPeriodeListe.filter { it.getPeriode().overlapperMed(periode) },
        løpendeBidragCoreListe = grunnlag.løpendeBidragCoreListe.map { finnKursForPeriode(it, periode, valutakurser) },
    )

    private fun finnKursForPeriode(
        bidrag: LøpendeBidragCore,
        periode: Periode,
        valutakurser: List<ValutakursPeriodeCore>,
    ): LøpendeBidragCore {
        if (bidrag.valutakode == Valutakode.NOK) {
            return bidrag.copy(valutakursTilNOK = null, valutakursGrunnlagsreferanse = null)
        }
        val kurser = valutakurser
            .filter { it.periode.dekker(periode) }
            .flatMap { grunnlag ->
                grunnlag.valutakursListe
                    .filter { it.valutakode1 == bidrag.valutakode && it.valutakode2 == Valutakode.NOK }
                    .map { grunnlag.referanse to it.valutakurs }
            }
        require(kurser.isNotEmpty()) { "Kurs kreves for å regne ut bidrag i NOK" }
        require(kurser.size == 1) { "Flere valutakurser dekker samme valuta og beregningsperiode" }
        val (referanse, kurs) = kurser.single()
        require(kurs.signum() > 0) { "Valutakurs til NOK må være større enn null" }
        return bidrag.copy(valutakursTilNOK = kurs, valutakursGrunnlagsreferanse = referanse)
    }

    private fun PeriodeCore.erGyldig(): Boolean = datoTil?.isAfter(datoFom) ?: true

    private fun PeriodeCore.dekker(annen: Periode): Boolean {
        val til = datoTil
        return !datoFom.isAfter(annen.datoFom) && (til == null || !til.isBefore(requireNotNull(annen.datoTil)))
    }
}
