import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import {
  DokumentTabell,
  Tabellcelle,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";
import DokumentStabel from "~/components/layout/DokumentStabel";
import { NotatSamvaerBarnDto, NotatSamvaersperiodeDto } from "~/types/Api";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { formatPeriode } from "~/utils/date-utils";
import { rolleTilVisningsnavnV2 } from "~/utils/visningsnavn";
import { tekst } from "~/utils/tekst";
import { VedleggSeksjon } from "~/components/notat_felles/Seksjon";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
export default function VedleggSamvær() {
  const { data, erAvslag } = useNotatFelles();
  if (erAvslag) return null;
  return (
    <VedleggSeksjon
      vedlegg="samvær"
      tittel={(nummer) =>
        tekst(
          "notat.opplysninger.bidrag.samvær.tittel",
          "Vedlegg nr. {{nummer}}: Samvær",
          { nummer },
        )
      }
    >
      <ForHvertBarn
        liste={data.samværV2?.barn ?? []}
        barn={(samværBarn) => samværBarn.gjelderBarn}
      >
        {(samværBarn) => (
          <div>
            <SamværsberegningDetaljerBarn samværBarn={samværBarn} />
          </div>
        )}
      </ForHvertBarn>
    </VedleggSeksjon>
  );
}
function SamværsberegningDetaljerBarn({
  samværBarn,
}: {
  samværBarn: NotatSamvaerBarnDto;
}) {
  const samværsperioderMedBeregning = samværBarn.perioder.filter(
    (p) => p.beregning != null,
  );
  return (
    <DokumentStabel mellomrom="liten">
      <div>
        <FeltTabell>
          <Feltrad
            label={rolleTilVisningsnavnV2(samværBarn.gjelderBarn)}
            labelBold
          >
            {samværBarn.gjelderBarn.navn}
          </Feltrad>
        </FeltTabell>
      </div>
      {samværsperioderMedBeregning.length == 0 ? (
        <p>
          {tekst(
            "notat.opplysninger.bidrag.samvær.ingenBeregnetSamvær",
            "Ingen beregnet samvær",
          )}
        </p>
      ) : (
        samværsperioderMedBeregning.map((periode, index) => (
          <div key={index + "_" + periode.samværsklasseVisningsnavn}>
            <div>
              <FeltTabell>
                <Feltrad label={tekst("ord.periode", "Periode")}>
                  {formatPeriode(periode.periode.fom, periode.periode.tom)}
                </Feltrad>
              </FeltTabell>
            </div>
            <SamværKalkulatorTable
              {...periode}
              beregning={periode.beregning!}
              key={`ferie_${index}_${samværBarn.gjelderBarn.navn}`}
            />
          </div>
        ))
      )}
    </DokumentStabel>
  );
}
function SamværKalkulatorTable({
  beregning,
  samværsklasseVisningsnavn,
  gjennomsnittligSamværPerMåned,
  ferieVisningsnavnMap,
  frekvensVisningsnavnMap,
}: NotatSamvaersperiodeDto) {
  const samværNetterBeskrivelse = () => {
    if (gjennomsnittligSamværPerMåned === 0) return "";
    return tekst(
      "notat.opplysninger.bidrag.samvær.beregning.samværPerMåned",
      " (samvær per måned: {{antall}} {{netter}})",
      {
        antall: gjennomsnittligSamværPerMåned,
        netter:
          gjennomsnittligSamværPerMåned === 1
            ? tekst("notat.opplysninger.bidrag.samvær.beregning.natt", "natt")
            : tekst(
                "notat.opplysninger.bidrag.samvær.beregning.netter",
                "netter",
              ),
      },
    );
  };
  return (
    <DokumentStabel
      mellomrom="ekstraLiten"
      polstringOver="liten"
      polstringUnder="liten"
    >
      <div>
        {tekst(
          "notat.opplysninger.bidrag.samvær.regelmessigSamvær.tittel",
          "Regelmessig samvær",
        ) && (
          <h4>
            {tekst(
              "notat.opplysninger.bidrag.samvær.regelmessigSamvær.tittel",
              "Regelmessig samvær",
            )}
          </h4>
        )}
        <FeltTabell>
          <Feltrad
            label={tekst(
              "notat.opplysninger.bidrag.samvær.regelmessigSamvær.antallNetter",
              "Antall netter",
            )}
          >
            {tekst(
              "notat.opplysninger.bidrag.samvær.regelmessigSamvær.antallNetterVerdi",
              "{{verdi}} / 14 dager",
              { verdi: beregning!.regelmessigSamværNetter },
            )}
          </Feltrad>
        </FeltTabell>
      </div>
      <div>
        <DokumentTabell
          kolonner={[
            {
              tittel: tekst(
                "notat.opplysninger.bidrag.samvær.ferieTabell.ferie",
                "Ferie",
              ),
            },
            { tittel: tekst("ord.bidragspliktig", "Bidragspliktig") },
            { tittel: tekst("ord.bidragsmottaker", "Bidragsmottaker") },
            {
              tittel: tekst(
                "notat.opplysninger.bidrag.samvær.ferieTabell.frekvens",
                "Frekvens",
              ),
            },
          ]}
        >
          {beregning!.ferier.map((ferie, index) => (
            <Tabellrad key={index} index={index} borderBottom>
              <Tabellcelle>{ferieVisningsnavnMap[ferie.type]}</Tabellcelle>
              <Tabellcelle>
                {zeroToEmpty(ferie.bidragspliktigNetter)}
              </Tabellcelle>
              <Tabellcelle>
                {zeroToEmpty(ferie.bidragsmottakerNetter)}
              </Tabellcelle>
              <Tabellcelle>
                {frekvensVisningsnavnMap[ferie.frekvens]}
              </Tabellcelle>
            </Tabellrad>
          ))}
        </DokumentTabell>
        <div>
          <FeltTabell>
            <Feltrad
              label={tekst(
                "notat.opplysninger.bidrag.samvær.beregning.ledetekst",
                "Beregning",
              )}
              labelBold
            >
              {tekst(
                "notat.opplysninger.bidrag.samvær.beregning.samværsklasse",
                "Samværsklasse {{samværsklasse}}{{samværPerMåned}}",
                {
                  samværsklasse: samværsklasseVisningsnavn,
                  samværPerMåned: samværNetterBeskrivelse(),
                },
              )}
            </Feltrad>
          </FeltTabell>
        </div>
      </div>
    </DokumentStabel>
  );
}
function zeroToEmpty(value: number) {
  return value === 0 ? "" : value;
}
