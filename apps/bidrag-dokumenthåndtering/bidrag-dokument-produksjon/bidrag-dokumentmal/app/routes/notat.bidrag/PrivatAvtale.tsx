import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import {
  DokumentmalManuellVedtak,
  NotatBeregnetPrivatAvtalePeriodeDto,
  NotatPrivatAvtaleDto,
  NotatPrivatAvtalePeriodeDto,
  PrivatAvtaleType,
  Samvaersklasse,
  Vedtakstype,
} from "~/types/Api";
import { CommonTable } from "~/components/CommonTable";
import tekster from "~/tekster";
import { dateToDDMMYYYY, formatPeriode } from "~/utils/date-utils";
import { DataViewTable, DataViewTableData } from "~/components/DataViewTable";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import {
  formatterBeløp,
  formatterProsent,
  rolleTilVisningsnavnV2,
} from "~/utils/visningsnavn";

export default function PrivatAvtale() {
  const { data, erAvslag } = useNotatFelles();
  const privatAvtale = data.privatavtale;
  if (privatAvtale.length == 0 || erAvslag) return null;
  const søknadsbarn = privatAvtale.filter((avtale) => avtale.gjelderBarn.rolle);
  const andreBarn = privatAvtale.filter((avtale) => !avtale.gjelderBarn.rolle);
  const begrunnelseAndreBarn = andreBarn.find(
    (avtale) =>
      avtale.begrunnelse?.innhold ||
      avtale.begrunnelse?.innholdFraOmgjortVedtak,
  )?.begrunnelse;
  const vedtakInnkreving =
    data.behandling.vedtakstype === Vedtakstype.INNKREVING;

  return (
    <div>
      <div className={"elements_inline section-title"}>
        <h2>Privat avtale</h2>
      </div>
      {søknadsbarn.length > 0 && (
        <section>
          {andreBarn.length > 0 && <h3>Søknadsbarn</h3>}
          {søknadsbarn.map((barn, i) => (
            <PrivatAvtaleBarn
              data={barn}
              key={i + barn.gjelderBarn.ident!}
              vedtakInnkreving={vedtakInnkreving}
            />
          ))}
        </section>
      )}
      {andreBarn.length > 0 && (
        <section>
          <h3>Andre barn</h3>
          {andreBarn.map((barn, i) => (
            <PrivatAvtaleBarn
              data={barn}
              key={i + barn.gjelderBarn.ident!}
              vedtakInnkreving={vedtakInnkreving}
              visBegrunnelse={false}
            />
          ))}
          {begrunnelseAndreBarn && (
            <NotatBegrunnelse data={begrunnelseAndreBarn} />
          )}
        </section>
      )}
    </div>
  );
}

function PrivatAvtaleBarn({
  data,
  vedtakInnkreving,
  visBegrunnelse = true,
}: {
  data: NotatPrivatAvtaleDto;
  vedtakInnkreving: boolean;
  visBegrunnelse?: boolean;
}) {
  return (
    <div className={"mb-medium"}>
      <DataViewTable
        gap={"5px"}
        data={[
          {
            label: !data.gjelderBarn.rolle
              ? "Annet barn"
              : rolleTilVisningsnavnV2(data.gjelderBarn),
            labelBold: true,
            value: data.gjelderBarn.navn,
          },
        ]}
      />
      <DataViewTable
        className={"mt-2"}
        data={
          [
            {
              label: "Avtalemåned",
              labelBold: false,
              value: dateToDDMMYYYY(data.avtaleDato),
            },
            {
              label: "Avtaletype",
              labelBold: false,
              value: data.avtaleTypeVisningsnavn,
            },
            data.utlandsbidrag && {
              label: "Utlandsbidrag",
              labelBold: false,
              value: "Ja",
            },
          ].filter((d) => d != false) as DataViewTableData[]
        }
      />
      {data.avtaleType == PrivatAvtaleType.VEDTAK_FRA_NAV &&
      vedtakInnkreving ? (
        <PrivatAvtaleManuelleVedtakTabell
          data={data.vedtakslisteUtenInnkreving}
        />
      ) : (
        <PrivatAvtaleTabell data={data.perioder} />
      )}

      <PrivatAvtaleBeregnetTabell data={data.beregnetPrivatAvtalePerioder} />
      {visBegrunnelse && <NotatBegrunnelse data={data?.begrunnelse} />}
    </div>
  );
}
function PrivatAvtaleManuelleVedtakTabell({
  data,
}: {
  data: DokumentmalManuellVedtak[];
}) {
  return (
    <div className={"pt-2"}>
      <h4>Vedtak fra Nav</h4>
      <CommonTable
        layoutAuto
        width={"350px"}
        data={{
          headers: [
            {
              name: "Valgt",
            },
            {
              name: "Virkningsdato",
            },
            {
              name: "Vedtaksdato",
            },
            {
              name: "Søknadstype",
            },
            {
              name: "Resultat siste periode",
            },
          ],
          rows: data.map((d) => ({
            columns: [
              { content: d.valgt ? "Ja" : "Nei" },
              { content: dateToDDMMYYYY(d.virkningsDato) },
              { content: dateToDDMMYYYY(d.fattetTidspunkt) },
              { content: d.søknadstype },
              { content: d.resultatSistePeriode },
            ],
          })),
        }}
      />
    </div>
  );
}

function PrivatAvtaleTabell({ data }: { data: NotatPrivatAvtalePeriodeDto[] }) {
  return (
    <CommonTable
      layoutAuto
      width={"450px"}
      data={{
        headers: [
          {
            name: tekster.tabell.felles.fraTilOgMed,
          },
          {
            name: tekster.tabell.felles.beløp,
          },
          {
            name: tekster.tabell.samvær.samværsklasse,
          },
        ],
        rows: data.map((d) => ({
          columns: [
            { content: formatPeriode(d.periode.fom, d.periode.tom) },
            {
              content: `${formatterBeløp(d.beløp)} ${d.valutakode ?? "NOK"}`,
            },
            { content: samværsklasseVisningsnavn(d.samværsklasse) },
          ],
        })),
      }}
    />
  );
}

function samværsklasseVisningsnavn(samværsklasse?: Samvaersklasse | null) {
  switch (samværsklasse) {
    case Samvaersklasse.SAMVAeRSKLASSE0:
      return "0";
    case Samvaersklasse.SAMVAeRSKLASSE1:
      return "1";
    case Samvaersklasse.SAMVAeRSKLASSE2:
      return "2";
    case Samvaersklasse.SAMVAeRSKLASSE3:
      return "3";
    case Samvaersklasse.SAMVAeRSKLASSE4:
      return "4";
    case Samvaersklasse.DELT_BOSTED:
      return "Delt bosted";
    default:
      return "-";
  }
}

function PrivatAvtaleBeregnetTabell({
  data,
}: {
  data?: NotatBeregnetPrivatAvtalePeriodeDto[];
}) {
  if (!data || data.length == 0) return null;
  const perioder = data;
  return (
    <div>
      <h4 className={"mb-1 mt-4"}>Beregnet privat avtale</h4>
      <CommonTable
        layoutAuto
        width={"350px"}
        data={{
          headers: [
            {
              name: tekster.tabell.felles.fraTilOgMed,
            },
            {
              name: "Indeksprosent",
            },
            {
              name: tekster.tabell.felles.beløp,
            },
          ],
          rows: perioder.map((d) => ({
            columns: [
              { content: formatPeriode(d.periode.fom, d.periode.tom) },
              { content: formatterProsent(d.indeksfaktor) },
              { content: formatterBeløp(d.beløp) },
            ],
          })),
        }}
      />
    </div>
  );
}
