import {
  BoforholdBarn,
  Kilde,
  TypeArManedsperiode,
  NotatAndreVoksneIHusstanden,
  NotatMalType,
} from "~/types/Api";
import Person from "~/components/Person";
import KildeIcon from "~/components/KildeIcon";
import {
  KolonneTabell,
  Tabelloppsett,
} from "~/components/tabell/KolonneTabell";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { Seksjon } from "~/components/notat_felles/Seksjon";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
import {
  DokumentTabell,
  Tabellcelle,
} from "~/components/tabell/DokumentTabell";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
/** Periodene med status fra offentlige registre som er brukt i beregningen. */
const tabellPerioderMedStatus: Tabelloppsett = {
  bredde: "400px",
  kolonner: [
    {
      felt: "periode",
      tittel: tekst(
        "felles.tabell.felles.fraTilOgMed",
        "Fra og med - Til og med",
      ),
      bredde: "150px",
      format: "periodeTilOgMedTilMåned",
    },
    {
      felt: "statusVisningsnavn",
      tittel: tekst("felles.tabell.felles.status", "Status"),
      bredde: "150px",
    },
    { felt: "kilde", tittel: tekst("felles.tabell.felles.kilde", "Kilde") },
  ],
};
function PerioderMedStatus({
  perioder,
}: {
  perioder: {
    periode: TypeArManedsperiode;
    statusVisningsnavn?: string | null;
    kilde: Kilde;
  }[];
}) {
  if (perioder.length === 0)
    return tekst(
      "notat.begrunnelse.felles.boforhold.ingenOffentligeOpplysninger",
      "Ingen offentlige opplysninger",
    );
  return (
    <KolonneTabell
      oppsett={tabellPerioderMedStatus}
      rader={perioder}
      celler={{ kilde: (rad) => <KildeIcon kilde={rad.kilde} /> }}
    />
  );
}
function Sivilstand() {
  const { data } = useNotatFelles();
  return (
    <div style={{ pageBreakBefore: "auto" }}>
      <h3 style={{ marginBottom: 0 }}>
        {tekst(
          "notat.begrunnelse.felles.boforhold.sivilstand.tittel",
          "Sivilstand",
        )}
      </h3>
      <div>
        <PerioderMedStatus
          perioder={data.boforhold.sivilstand.opplysningerBruktTilBeregning}
        />
      </div>
    </div>
  );
}
export default function Boforhold() {
  const { erAvslag, data } = useNotatFelles();
  if (erAvslag) return null;
  return (
    <Seksjon
      tittel={tekst("notat.begrunnelse.felles.boforhold.tittel", "Boforhold")}
      vedlegg="boforhold"
      lenketekst={(nummer) =>
        tekst(
          "ord.seVedleggForOffentligeRegistre",
          "se vedlegg nr. {{nummer}} for opplysninger fra offentlige registre",
          { nummer },
        )
      }
    >
      <ForHvertBarn liste={data.boforhold.barn} barn={(barn) => barn.gjelder}>
        {(barn) => <BoforholdHusstandsmedlem data={barn} />}
      </ForHvertBarn>
      {data.type === NotatMalType.FORSKUDD ? (
        <Sivilstand />
      ) : (
        <BoforholdAndreVoksneIHusstanden
          data={data.boforhold.andreVoksneIHusstanden}
        />
      )}
      <NotatBegrunnelse data={data.boforhold.begrunnelse} />
      <BoforholdBeregnetTabell />
    </Seksjon>
  );
}
function BoforholdBeregnetTabell() {
  const { data } = useNotatFelles();
  const beregnetBoforhold = data.boforhold.beregnetBoforhold;
  if (beregnetBoforhold.length === 0) return null;
  return (
    <>
      <h3>
        {tekst(
          "notat.begrunnelse.felles.boforhold.beregnetBoforhold.tittel",
          "Beregnet boforhold",
        )}
      </h3>

      <DokumentTabell
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.felles.fraTilOgMed",
              "Fra og med - Til og med",
            ),
          },
          {
            tittel: tekst(
              "notat.begrunnelse.felles.boforhold.beregnetBoforhold.kolonner.antallBarnIHusstanden",
              "Antall barn i husstanden",
            ),
          },
          {
            tittel: tekst(
              "notat.begrunnelse.felles.boforhold.beregnetBoforhold.kolonner.borMedAndreVoksne",
              "Bor med andre voksne",
            ),
          },
        ]}
      >
        <ForHverPeriode
          perioder={beregnetBoforhold}
          periode={(boforhold) => boforhold.periode}
        >
          {(boforhold) => (
            <>
              <Tabellcelle>{boforhold.antallBarn}</Tabellcelle>
              <Tabellcelle>
                {boforhold.borMedAndreVoksne
                  ? tekst("ord.ja", "Ja")
                  : tekst("ord.nei", "Nei")}
              </Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </>
  );
}
function BoforholdAndreVoksneIHusstanden({
  data,
}: {
  data?: NotatAndreVoksneIHusstanden;
}) {
  if (!data) return;
  return (
    <Avstand under="liten">
      <h3>
        {tekst(
          "notat.begrunnelse.felles.boforhold.andreVoksneIHusstanden.tittel",
          "Andre voksne i husstanden",
        )}
      </h3>
      <PerioderMedStatus perioder={data.opplysningerBruktTilBeregning} />
    </Avstand>
  );
}
function BoforholdHusstandsmedlem({ data }: { data: BoforholdBarn }) {
  return (
    <Avstand under="medium">
      <Avstand over="liten" under="liten">
        <FeltTabell>
          <Feltrad
            label={
              data.medIBehandling
                ? data.gjelder.revurdering
                  ? tekst(
                      "notat.begrunnelse.felles.boforhold.revurderingsbarn",
                      "Revurderingsbarn",
                    )
                  : tekst(
                      "notat.begrunnelse.felles.boforhold.søknadsbarn",
                      "Søknadsbarn",
                    )
                : tekst(
                    "notat.begrunnelse.felles.boforhold.egetBarnIHusstanden",
                    "Eget barn i husstanden",
                  )
            }
            labelBold
          >
            <Person
              fødselsdato={data.gjelder.fødselsdato!}
              navn={data.gjelder.navn!}
              erBeskyttet={data.gjelder.erBeskyttet}
            />
          </Feltrad>
        </FeltTabell>
      </Avstand>

      <PerioderMedStatus perioder={data.opplysningerBruktTilBeregning} />
    </Avstand>
  );
}
