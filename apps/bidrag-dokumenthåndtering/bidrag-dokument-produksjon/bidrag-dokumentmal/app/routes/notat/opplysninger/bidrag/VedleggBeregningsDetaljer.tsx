import type { ReactNode } from "react";
import {
  DokumentmalResultatBidragsberegningBarnDto,
  ResultatBarnebidragsberegningPeriodeDto,
  Rolletype,
  Vedtakstype,
} from "~/types/Api";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
import { VedleggSeksjon } from "~/components/notat_felles/Seksjon";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { formaterPeriode } from "~/components/tabell/ForHverPeriode";
import { Avstand } from "~/components/layout/Avstand";
import HorizontalLine from "~/components/HorizontalLine";
import { PersonV2 } from "~/components/Person";
import { BPsEvneTable } from "~/components/vedtak/BPsEvneTable";
import { rolleTilVisningsnavnV2 } from "~/utils/visningsnavn";
import { tekst } from "~/utils/tekst";
import {
  BeregningsdetaljerForPeriode,
  useBeregningDetaljer,
} from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningsdetaljerKontekst";
import {
  erBeregnetAvslagUtenBeløp,
  forholdsmessigFordelingVarsel,
  visSteg,
} from "~/routes/notat/opplysninger/bidrag/BidragHelpers";
import { BPAndelUnderholdskostnad } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BPAndelUnderholdskostnad";
import { Samværsfradrag } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/Samværsfradrag";
import { NettoBarnetilleggTable } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/NettoBarnetilleggTable";
import { BeregningFordeltBidragEvne } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningFordeltBidragEvne";
import { EndeligBidragTable } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/EndeligBidrag";
import { BarnetilleggSkattesats } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BarnetilleggSkattesats";
import { BeregningBegrensetRevurdering } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningBegrensetRevurdering";
import { EndringUnderGrense } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/EndringUnderGrense";
import { AldersjusteringDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/AldersjusteringDetaljer";
import { IndeksreguleringDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/IndeksreguleringDetaljer";
import { BarnetErSelvforsørget } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BarnetErSelvforsørget";
import { ForholdsmessigFordeling } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/forholdsmessigFordeling/ForholdsmessigFordeling";

type Resultat = DokumentmalResultatBidragsberegningBarnDto;
type Periode = ResultatBarnebidragsberegningPeriodeDto;

/**
 * Vedlegget med beregningsdetaljer for bidrag. For hvert barn vises hver periode med
 * stegene i beregningen, i samme rekkefølge som i behandlingen.
 */
export default function VedleggBeregningsDetaljer() {
  const { erAvslag, data, erInnkrevingsgrunnlag } = useNotatFelles();
  if (erAvslag || erInnkrevingsgrunnlag) return null;
  return (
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
      <Beregningsdetaljer />
      {data.erOrkestrertVedtak && (
        <div>
          <h2>
            {tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.tittelEndeligVedtak",
              "Beregningsdetaljer endelig vedtak",
            )}
          </h2>
          <BeregningsdetaljerEndeligVedtak />
        </div>
      )}
    </VedleggSeksjon>
  );
}

function IngenBeregningsdetaljer() {
  return (
    <div>
      {tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.ingenBeregningsdetaljer",
        "Ingen beregningsdetaljer å vise",
      )}
    </div>
  );
}

/** Én periode: perioden øverst, så innholdet, og en strek under. */
function BeregningsperiodeBlokk({
  periode,
  øverst,
  children,
}: {
  periode: Periode;
  /** Det som står sammen med perioden i første del. */
  øverst: ReactNode;
  /** Resten av stegene. */
  children?: ReactNode;
}) {
  const { data } = useNotatFelles();
  return (
    <>
      <BeregningsdetaljerForPeriode
        periode={periode}
        kanFatteVedtakForRevurderingsbarn={
          data.vedtak.kanFatteVedtakForRevurderingsbarn
        }
      >
        <Avstand polstringUnder="liten">
          <Avstand under="liten">
            <FeltTabell>
              <Feltrad label={tekst("ord.periode", "Periode")} labelBold>
                {formaterPeriode(periode.periode, true)}
              </Feltrad>
            </FeltTabell>
          </Avstand>
          {øverst}
        </Avstand>
        {children}
      </BeregningsdetaljerForPeriode>
      <HorizontalLine />
    </>
  );
}

function Beregningsdetaljer() {
  const { data } = useNotatFelles();
  const resultater = data.vedtak?.resultat as Resultat[];
  if (resultater.length == 0)
    return <div>{tekst("ord.manglerResultat", "Mangler resultat")}</div>;
  return (
    <>
      <VarselOmForholdsmessigFordeling resultater={resultater} />
      <ForHvertBarn liste={resultater} barn={(resultat) => resultat.barn}>
        {(resultat) => {
          const perioder = resultat.perioder.filter(
            (periode) => !periode.erDirekteAvslag,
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
              {perioder.length === 0 ? (
                <IngenBeregningsdetaljer />
              ) : (
                perioder
                  .filter(
                    (periode) =>
                      periode.beregningsdetaljer?.sluttberegning &&
                      !periode.beregningsdetaljer.sluttberegning
                        .ikkeOmsorgForBarnet,
                  )
                  .map((periode) => (
                    <BeregningsperiodeForBidrag
                      key={periode.periode.fom}
                      periode={periode}
                    />
                  ))
              )}
            </>
          );
        }}
      </ForHvertBarn>
    </>
  );
}

function VarselOmForholdsmessigFordeling({
  resultater,
}: {
  resultater: Resultat[];
}) {
  const varsel = forholdsmessigFordelingVarsel(resultater);
  if (!varsel) return null;
  return (
    <Avstand polstringUnder="liten">
      <h4>
        {tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordelingVarsel.tittel",
          "Forholdsmessig fordeling",
        )}
      </h4>
      {varsel.pga25ProsentAvInntekt &&
        tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordelingVarsel.pga25Prosent",
          "BPs totale andel av U overstiger 25% av inntekten. Bidraget er derfor forholdsmessig fordelt i minst en av periodene",
        )}
      {varsel.pgaRedusertEvne &&
        tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordelingVarsel.pgaRedusertEvne",
          "BP har ikke full bidragsevne. Bidraget er derfor forholdsmessig fordelt i minst en av periodene",
        )}
    </Avstand>
  );
}

/**
 * Én periode i bidragsberegningen. Ved avslag fra beregningen vises bare grunnlaget
 * for avslaget, som i steg 8 i behandlingen.
 */
function BeregningsperiodeForBidrag({ periode }: { periode: Periode }) {
  const sluttberegning = periode.beregningsdetaljer!.sluttberegning;
  if (erBeregnetAvslagUtenBeløp(sluttberegning)) {
    return (
      <BeregningsperiodeBlokk
        periode={periode}
        øverst={
          sluttberegning!.barnetErSelvforsørget ? (
            <BarnetErSelvforsørget />
          ) : (
            <BPAndelUnderholdskostnad />
          )
        }
      />
    );
  }
  return (
    <BeregningsperiodeBlokk
      periode={periode}
      øverst={<BPAndelUnderholdskostnad />}
    >
      <Beregningssteg />
    </BeregningsperiodeBlokk>
  );
}

// Luft mellom stegene i beregningen.
function MellomSteg() {
  return <Avstand polstringOver="liten" polstringUnder="liten" />;
}

/** Stegene etter BPs andel av underholdskostnaden, i samme rekkefølge som i behandlingen. */
function Beregningssteg() {
  const detaljer = useBeregningDetaljer();
  const steg = visSteg(detaljer);
  return (
    <>
      {steg.samværsfradrag && (
        <>
          <Samværsfradrag />
          <MellomSteg />
        </>
      )}
      {steg.barnetilleggBM && (
        <>
          <BarnetilleggSkattesats rolle={Rolletype.BM} />
          <NettoBarnetilleggTable rolle={Rolletype.BM} />
          <MellomSteg />
        </>
      )}
      <Avstand polstringOver="liten" polstringUnder="liten">
        <BPsEvneTable
          inntekter={detaljer.inntekter}
          delberegningBidragsevne={detaljer.delberegningBidragsevne}
        />
        <BeregningFordeltBidragEvne />
        <ForholdsmessigFordeling />
      </Avstand>
      <BeregningBegrensetRevurdering />
      {steg.barnetilleggBP && (
        <>
          <BarnetilleggSkattesats rolle={Rolletype.BP} />
          <NettoBarnetilleggTable rolle={Rolletype.BP} />
          <MellomSteg />
        </>
      )}
      <EndeligBidragTable />
      <EndringUnderGrense />
    </>
  );
}

const AUTOMATISKE_JUSTERINGER: Vedtakstype[] = [
  Vedtakstype.INDEKSREGULERING,
  Vedtakstype.ALDERSJUSTERING,
];

/** Beregningsdetaljer for indeksregulering og aldersjustering i det endelige vedtaket etter klage. */
function BeregningsdetaljerEndeligVedtak() {
  const { data } = useNotatFelles();
  const resultater = data.vedtak?.resultat as Resultat[];
  const justeringer = (resultat: Resultat) =>
    (resultat.orkestrertVedtak?.perioder ?? []).filter((periode) =>
      AUTOMATISKE_JUSTERINGER.includes(periode.vedtakstype as Vedtakstype),
    );
  if (
    resultater.every(
      (resultat) =>
        justeringer(resultat).filter((periode) => !periode.erDirekteAvslag)
          .length === 0,
    )
  ) {
    return <IngenBeregningsdetaljer />;
  }
  return (
    <ForHvertBarn liste={resultater} barn={(resultat) => resultat.barn}>
      {(resultat) => (
        <>
          <div>
            <FeltTabell>
              <Feltrad label={rolleTilVisningsnavnV2(resultat.barn)} labelBold>
                <PersonV2 {...resultat.barn} visFødselsdato={false} />
              </Feltrad>
            </FeltTabell>
          </div>
          {resultat.orkestrertVedtak?.perioder.length === 0 ? (
            <IngenBeregningsdetaljer />
          ) : (
            justeringer(resultat).map((periode) => (
              <BeregningsperiodeBlokk
                key={periode.periode.fom}
                periode={periode}
                øverst={
                  periode.vedtakstype === Vedtakstype.ALDERSJUSTERING ? (
                    <>
                      <AldersjusteringDetaljer />
                      <EndeligBidragTable />
                    </>
                  ) : (
                    <IndeksreguleringDetaljer />
                  )
                }
              />
            ))
          )}
        </>
      )}
    </ForHvertBarn>
  );
}
