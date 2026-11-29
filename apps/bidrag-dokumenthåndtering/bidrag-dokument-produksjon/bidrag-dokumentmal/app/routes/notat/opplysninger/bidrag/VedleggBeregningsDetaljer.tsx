import {
  BidragPeriodeBeregningsdetaljer,
  DokumentmalResultatBidragsberegningBarnDto,
  ResultatBarnebidragsberegningPeriodeDto,
  Resultatkode,
  Rolletype,
  Vedtakstype,
} from "~/types/Api";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { deductDays, formatPeriode } from "~/utils/date-utils";
import HorizontalLine from "~/components/HorizontalLine";
import { BPAndelUnderholdskostnad } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BPAndelUnderholdskostnad";
import { Samværsfradrag } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/Samværsfradrag";
import { NettoBarnetilleggTable } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/NettoBarnetilleggTable";
import { BeregningFordeltBidragEvne } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningFordeltBidragEvne";
import { createContext, useContext } from "react";
import { EndeligBidragTable } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/EndeligBidrag";
import { BPsEvneTable } from "~/components/vedtak/BPsEvneTable";
import { BarnetilleggSkattesats } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BarnetilleggSkattesats";
import { BeregningBegrensetRevurdering } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningBegrensetRevurdering";
import { EndringUnderGrense } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/EndringUnderGrense";
import { AldersjusteringDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/AldersjusteringDetaljer";
import { IndeksreguleringDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/IndeksreguleringDetaljer";
import { erBeregnetAvslagUtenBeløp } from "~/routes/notat/opplysninger/bidrag/BidragHelpers";
import { BarnetErSelvforsørget } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BarnetErSelvforsørget";
import { BeregningForholdsmessigFordeling } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningForholdsmessigFordelingDetaljer";
import { PersonV2 } from "~/components/Person";
import { rolleTilVisningsnavnV2 } from "~/utils/visningsnavn";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { VedleggSeksjon } from "~/components/notat_felles/Seksjon";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
export default function VedleggBeregningsDetaljer() {
  const { erAvslag, data, erInnkrevingsgrunnlag } = useNotatFelles();
  if (erAvslag || erInnkrevingsgrunnlag) return null;
  return (
    <>
      <VedleggSeksjon
        vedlegg="beregningsdetaljer"
        tittel={(nummer) =>
          tekst(
            "notat.opplysninger.bidrag.beregningsdetaljer.tittel",
            "Vedlegg nr. {{nummer}}: Beregningsdetaljer",
            { nummer },
          )
        }
      >
        <VedleggBeregningsDetaljerInnhold />
        {data.erOrkestrertVedtak && (
          <div>
            <h2>
              {tekst(
                "notat.opplysninger.bidrag.beregningsdetaljer.tittelEndeligVedtak",
                "Beregningsdetaljer endelig vedtak",
              )}
            </h2>
            <VedleggBeregningsDetaljerEndeligVedtakInnhold />
          </div>
        )}
      </VedleggSeksjon>
    </>
  );
}
type BeregnindDetaljerContextProps = BidragPeriodeBeregningsdetaljer & {
  endeligBeløp: number;
  kanFatteVedtakForRevurderingsbarn: boolean;
  periode: ResultatBarnebidragsberegningPeriodeDto;
  erEndringUnderGrense: boolean;
};
export const BidragBeregningContext =
  createContext<BeregnindDetaljerContextProps | null>(null);
export function useBeregningDetaljer(): Required<BeregnindDetaljerContextProps> {
  return useContext(
    BidragBeregningContext,
  ) as Required<BeregnindDetaljerContextProps>;
}
function VedleggBeregningsDetaljerEndeligVedtakInnhold() {
  const { data } = useNotatFelles();
  const resultatPerioder = data.vedtak
    ?.resultat as DokumentmalResultatBidragsberegningBarnDto[];
  const perioder = resultatPerioder.map((d) =>
    d.orkestrertVedtak?.perioder.filter(
      (d) =>
        d.vedtakstype == Vedtakstype.INDEKSREGULERING ||
        d.vedtakstype == Vedtakstype.ALDERSJUSTERING,
    ),
  );
  if (
    perioder.every((p) => p?.filter((pd) => !pd.erDirekteAvslag)?.length === 0)
  ) {
    return (
      <div>
        {tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.ingenBeregningsdetaljer",
          "Ingen beregningsdetaljer å vise",
        )}
      </div>
    );
  }
  return (
    <>
      <ForHvertBarn liste={resultatPerioder} barn={(resultat) => resultat.barn}>
        {(resultat) => {
          return (
            <>
              <div>
                <FeltTabell>
                  <Feltrad
                    label={rolleTilVisningsnavnV2(resultat.barn)}
                    labelBold
                  >
                    {<PersonV2 {...resultat.barn} visFødselsdato={false} />}
                  </Feltrad>
                </FeltTabell>
              </div>
              {resultat.orkestrertVedtak?.perioder.length === 0 ? (
                <div>
                  {tekst(
                    "notat.opplysninger.bidrag.beregningsdetaljer.ingenBeregningsdetaljer",
                    "Ingen beregningsdetaljer å vise",
                  )}
                </div>
              ) : (
                resultat.orkestrertVedtak?.perioder
                  .filter(
                    (d) =>
                      d.vedtakstype == Vedtakstype.INDEKSREGULERING ||
                      d.vedtakstype == Vedtakstype.ALDERSJUSTERING,
                  )
                  .map((periode) => {
                    const detaljer = periode.beregningsdetaljer!;
                    function renderTables() {
                      if (periode.vedtakstype == Vedtakstype.ALDERSJUSTERING) {
                        return (
                          <>
                            <AldersjusteringDetaljer />
                            <EndeligBidragTable />
                          </>
                        );
                      }
                      if (periode.vedtakstype == Vedtakstype.INDEKSREGULERING) {
                        return <IndeksreguleringDetaljer />;
                      }
                    }
                    return (
                      <>
                        <BidragBeregningContext.Provider
                          value={{
                            ...detaljer,
                            periode,
                            kanFatteVedtakForRevurderingsbarn:
                              data.vedtak.kanFatteVedtakForRevurderingsbarn,
                            endeligBeløp: periode.faktiskBidrag,
                            erEndringUnderGrense:
                              periode.resultatKode ===
                              Resultatkode.INGEN_ENDRING_UNDER_GRENSE,
                          }}
                        >
                          <>
                            <Avstand polstringUnder="liten">
                              <Avstand under="liten">
                                <FeltTabell>
                                  <Feltrad
                                    label={tekst("ord.periode", "Periode")}
                                    labelBold
                                  >
                                    {formatPeriode(
                                      periode.periode.fom,
                                      deductDays(periode.periode!.til, 1),
                                    )}
                                  </Feltrad>
                                </FeltTabell>
                              </Avstand>
                              {renderTables()}
                            </Avstand>
                          </>
                        </BidragBeregningContext.Provider>
                        <HorizontalLine />
                      </>
                    );
                  })
              )}
            </>
          );
        }}
      </ForHvertBarn>
    </>
  );
}
function VedleggBeregningsDetaljerInnhold() {
  const { data } = useNotatFelles();
  const resultatPerioder = data.vedtak
    ?.resultat as DokumentmalResultatBidragsberegningBarnDto[];
  if (resultatPerioder.length == 0)
    return <div>{tekst("ord.manglerResultat", "Mangler resultat")}</div>;
  const erForholdsmessigFordelt = resultatPerioder.some(
    (b) => b.minstEnPeriodeHarSlåttUtTilFF,
  );
  const enPeriodeHarSlåttUtTilFFPgaRedusertEvne = resultatPerioder.some(
    (b) =>
      b.minstEnPeriodeHarSlåttUtTilFF &&
      b.perioderSlåttUtTilFF.some(
        (b) => !b.erEvneJustertNedTil25ProsentAvInntekt,
      ),
  );
  const enPeriodeHarSlåttUtTilFFPga25Prosent = resultatPerioder.some(
    (b) =>
      b.minstEnPeriodeHarSlåttUtTilFF &&
      b.perioderSlåttUtTilFF.some(
        (b) => b.erEvneJustertNedTil25ProsentAvInntekt,
      ),
  );
  return (
    <>
      {erForholdsmessigFordelt && (
        <Avstand polstringUnder="liten">
          <h4>
            {tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordelingVarsel.tittel",
              "Forholdsmessig fordeling",
            )}
          </h4>
          {enPeriodeHarSlåttUtTilFFPga25Prosent &&
            tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordelingVarsel.pga25Prosent",
              "BPs totale andel av U overstiger 25% av inntekten. Bidraget er derfor forholdsmessig fordelt i minst en av periodene",
            )}
          {enPeriodeHarSlåttUtTilFFPgaRedusertEvne &&
            tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordelingVarsel.pgaRedusertEvne",
              "BP har ikke full bidragsevne. Bidraget er derfor forholdsmessig fordelt i minst en av periodene",
            )}
        </Avstand>
      )}
      <ForHvertBarn liste={resultatPerioder} barn={(resultat) => resultat.barn}>
        {(resultat) => {
          const perioderUtenAvslag = resultat.perioder.filter(
            (p) => !p.erDirekteAvslag,
          );
          return (
            <>
              <div>
                <FeltTabell>
                  <Feltrad
                    label={rolleTilVisningsnavnV2(resultat.barn)}
                    labelBold
                  >
                    {resultat.barn.navn}
                  </Feltrad>
                </FeltTabell>
              </div>
              {perioderUtenAvslag.length === 0 ? (
                <div>
                  {tekst(
                    "notat.opplysninger.bidrag.beregningsdetaljer.ingenBeregningsdetaljer",
                    "Ingen beregningsdetaljer å vise",
                  )}
                </div>
              ) : (
                perioderUtenAvslag
                  .filter(
                    (d) =>
                      d.beregningsdetaljer?.sluttberegning &&
                      !d.beregningsdetaljer.sluttberegning!.ikkeOmsorgForBarnet,
                  )
                  .map((periode) => {
                    const detaljer = periode.beregningsdetaljer!;
                    const kontekst = {
                      ...detaljer,
                      periode,
                      endeligBeløp: periode.faktiskBidrag,
                      kanFatteVedtakForRevurderingsbarn:
                        data.vedtak.kanFatteVedtakForRevurderingsbarn,
                      erEndringUnderGrense:
                        periode.resultatKode ===
                        Resultatkode.INGEN_ENDRING_UNDER_GRENSE,
                    };
                    // Avslag fra beregningen viser bare grunnlaget for avslaget, som i steg 8 i behandling
                    if (erBeregnetAvslagUtenBeløp(detaljer.sluttberegning)) {
                      return (
                        <>
                          <BidragBeregningContext.Provider value={kontekst}>
                            <Avstand polstringUnder="liten">
                              <Avstand under="liten">
                                <FeltTabell>
                                  <Feltrad
                                    label={tekst("ord.periode", "Periode")}
                                    labelBold
                                  >
                                    {formatPeriode(
                                      periode.periode.fom,
                                      deductDays(periode.periode!.til, 1),
                                    )}
                                  </Feltrad>
                                </FeltTabell>
                              </Avstand>
                              {detaljer.sluttberegning!
                                .barnetErSelvforsørget ? (
                                <BarnetErSelvforsørget />
                              ) : (
                                <BPAndelUnderholdskostnad />
                              )}
                            </Avstand>
                          </BidragBeregningContext.Provider>
                          <HorizontalLine />
                        </>
                      );
                    }
                    return (
                      <>
                        <BidragBeregningContext.Provider value={kontekst}>
                          <>
                            <Avstand polstringUnder="liten">
                              <Avstand under="liten">
                                <FeltTabell>
                                  <Feltrad
                                    label={tekst("ord.periode", "Periode")}
                                    labelBold
                                  >
                                    {formatPeriode(
                                      periode.periode.fom,
                                      deductDays(periode.periode!.til, 1),
                                    )}
                                  </Feltrad>
                                </FeltTabell>
                              </Avstand>
                              <BPAndelUnderholdskostnad />
                            </Avstand>
                            {!detaljer.deltBosted && (
                              <>
                                <Samværsfradrag />
                                <Avstand
                                  polstringOver="liten"
                                  polstringUnder="liten"
                                />
                              </>
                            )}
                            {!detaljer.deltBosted &&
                              detaljer.barnetilleggBM &&
                              detaljer.barnetilleggBM.barnetillegg.length >
                                0 && (
                                <>
                                  <BarnetilleggSkattesats
                                    rolle={Rolletype.BM}
                                  />
                                  <NettoBarnetilleggTable
                                    rolle={Rolletype.BM}
                                  />
                                  <Avstand
                                    polstringOver="liten"
                                    polstringUnder="liten"
                                  />
                                </>
                              )}
                            <Avstand
                              polstringOver="liten"
                              polstringUnder="liten"
                            >
                              <BPsEvneTable
                                inntekter={detaljer!.inntekter!}
                                delberegningBidragsevne={
                                  detaljer!.delberegningBidragsevne!
                                }
                              />
                              <BeregningFordeltBidragEvne />
                              <BeregningForholdsmessigFordeling />
                            </Avstand>

                            <BeregningBegrensetRevurdering />
                            {!detaljer.deltBosted &&
                              detaljer.barnetilleggBP?.barnetillegg &&
                              detaljer.barnetilleggBP?.barnetillegg?.length >
                                0 && (
                                <>
                                  <BarnetilleggSkattesats
                                    rolle={Rolletype.BP}
                                  />
                                  <NettoBarnetilleggTable
                                    rolle={Rolletype.BP}
                                  />
                                  <Avstand
                                    polstringOver="liten"
                                    polstringUnder="liten"
                                  />
                                </>
                              )}
                            <EndeligBidragTable />
                            <EndringUnderGrense />
                          </>
                        </BidragBeregningContext.Provider>
                        <HorizontalLine />
                      </>
                    );
                  })
              )}
            </>
          );
        }}
      </ForHvertBarn>
    </>
  );
}
