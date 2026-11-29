import { Seksjon } from "~/components/notat_felles/Seksjon";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import {
  DokumentmalManuellVedtak,
  NotatBeregnetPrivatAvtalePeriodeDto,
  NotatPrivatAvtaleDto,
  NotatPrivatAvtalePeriodeDto,
  PrivatAvtaleType,
  Vedtakstype,
} from "~/types/Api";
import {
  DokumentTabell,
  Tabellcelle,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";
import { dateToDDMMYYYY } from "~/utils/date-utils";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import {
  formatterBeløp,
  formatterProsent,
  rolleTilVisningsnavnV2,
} from "~/utils/visningsnavn";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { avstand } from "~/components/layout/mellomrom";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
export default function PrivatAvtale() {
  const { data, erAvslag } = useNotatFelles();
  const privatAvtale = data.privatavtale;
  if (privatAvtale.length == 0 || erAvslag) return null;
  return (
    <Seksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.privatAvtale.tittel",
        "Privat avtale",
      )}
    >
      <ForHvertBarn liste={privatAvtale} barn={(barn) => barn.gjelderBarn}>
        {(barn) => (
          <PrivatAvtaleBarn
            data={barn}
            vedtakInnkreving={
              data.behandling.vedtakstype === Vedtakstype.INNKREVING
            }
          />
        )}
      </ForHvertBarn>
    </Seksjon>
  );
}
function PrivatAvtaleBarn({
  data,
  vedtakInnkreving,
}: {
  data: NotatPrivatAvtaleDto;
  vedtakInnkreving: boolean;
}) {
  return (
    <Avstand under="stor">
      <div>
        <FeltTabell>
          <Feltrad label={rolleTilVisningsnavnV2(data.gjelderBarn)} labelBold>
            {data.gjelderBarn.navn}
          </Feltrad>
        </FeltTabell>
      </div>
      <Avstand over="liten">
        <FeltTabell>
          <Feltrad
            label={tekst(
              "notat.begrunnelse.bidrag.privatAvtale.avtale.avtalemåned",
              "Avtalemåned",
            )}
          >
            {dateToDDMMYYYY(data.avtaleDato)}
          </Feltrad>
          <Feltrad
            label={tekst(
              "notat.begrunnelse.bidrag.privatAvtale.avtale.avtaletype",
              "Avtaletype",
            )}
          >
            {data.avtaleTypeVisningsnavn}
          </Feltrad>
        </FeltTabell>
      </Avstand>
      {data.avtaleType == PrivatAvtaleType.VEDTAK_FRA_NAV &&
      vedtakInnkreving ? (
        <PrivatAvtaleManuelleVedtakTabell
          data={data.vedtakslisteUtenInnkreving}
        />
      ) : (
        <PrivatAvtaleTabell data={data.perioder} />
      )}

      <PrivatAvtaleBeregnetTabell data={data.beregnetPrivatAvtalePerioder} />
      <NotatBegrunnelse data={data?.begrunnelse} />
    </Avstand>
  );
}
function PrivatAvtaleManuelleVedtakTabell({
  data,
}: {
  data: DokumentmalManuellVedtak[];
}) {
  return (
    <Avstand polstringOver="liten">
      <h4>
        {tekst(
          "notat.begrunnelse.bidrag.privatAvtale.vedtakFraNav.tittel",
          "Vedtak fra Nav",
        )}
      </h4>
      <DokumentTabell
        bredde="350px"
        kolonner={[
          {
            tittel: tekst(
              "notat.begrunnelse.bidrag.privatAvtale.vedtakFraNav.kolonner.valgt",
              "Valgt",
            ),
          },
          {
            tittel: tekst(
              "notat.begrunnelse.bidrag.privatAvtale.vedtakFraNav.kolonner.virkningsdato",
              "Virkningsdato",
            ),
          },
          {
            tittel: tekst(
              "notat.begrunnelse.bidrag.privatAvtale.vedtakFraNav.kolonner.vedtaksdato",
              "Vedtaksdato",
            ),
          },
          { tittel: tekst("ord.søknadstype", "Søknadstype") },
          {
            tittel: tekst(
              "notat.begrunnelse.bidrag.privatAvtale.vedtakFraNav.kolonner.resultatSistePeriode",
              "Resultat siste periode",
            ),
          },
        ]}
      >
        {data.map((vedtak, index) => (
          <Tabellrad key={index} index={index}>
            <Tabellcelle>
              {vedtak.valgt ? tekst("ord.ja", "Ja") : tekst("ord.nei", "Nei")}
            </Tabellcelle>
            <Tabellcelle>{dateToDDMMYYYY(vedtak.virkningsDato)}</Tabellcelle>
            <Tabellcelle>{dateToDDMMYYYY(vedtak.fattetTidspunkt)}</Tabellcelle>
            <Tabellcelle>{vedtak.søknadstype}</Tabellcelle>
            <Tabellcelle>{vedtak.resultatSistePeriode}</Tabellcelle>
          </Tabellrad>
        ))}
      </DokumentTabell>
    </Avstand>
  );
}
function PrivatAvtaleTabell({ data }: { data: NotatPrivatAvtalePeriodeDto[] }) {
  return (
    <DokumentTabell
      bredde="350px"
      kolonner={[
        {
          tittel: tekst(
            "felles.tabell.felles.fraTilOgMed",
            "Fra og med - Til og med",
          ),
        },
        { tittel: tekst("ord.beløp", "Beløp") },
      ]}
    >
      <ForHverPeriode perioder={data} periode={(periode) => periode.periode}>
        {(periode) => (
          <>
            <Tabellcelle>{formatterBeløp(periode.beløp)}</Tabellcelle>
          </>
        )}
      </ForHverPeriode>
    </DokumentTabell>
  );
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
      <h4 style={avstand({ over: "stor", under: "ekstraLiten" })}>
        {tekst(
          "notat.begrunnelse.bidrag.privatAvtale.beregnetPrivatAvtale.tittel",
          "Beregnet privat avtale",
        )}
      </h4>
      <DokumentTabell
        bredde="350px"
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.felles.fraTilOgMed",
              "Fra og med - Til og med",
            ),
          },
          {
            tittel: tekst(
              "notat.begrunnelse.bidrag.privatAvtale.beregnetPrivatAvtale.indeksprosent",
              "Indeksprosent",
            ),
          },
          { tittel: tekst("ord.beløp", "Beløp") },
        ]}
      >
        <ForHverPeriode
          perioder={perioder}
          periode={(periode) => periode.periode}
        >
          {(periode) => (
            <>
              <Tabellcelle>
                {formatterProsent(periode.indeksfaktor)}
              </Tabellcelle>
              <Tabellcelle>{formatterBeløp(periode.beløp)}</Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </div>
  );
}
