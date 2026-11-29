import {
  rolleTilVisningsnavnV2,
  søktAvTilVisningsnavn,
} from "~/utils/visningsnavn";
import { dateToDDMMYYYY } from "~/utils/date-utils";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import { ForHverSak, ForHvertBarn } from "~/components/notat_felles/ForHver";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { FeltTabell, Feltrad, Feltrader } from "~/components/tabell/FeltTabell";
import { NotatVirkningstidspunktBarnDto, Stonadstype } from "~/types/Api";
import Beregningsperiode from "~/routes/notat/begrunnelse/bidrag/Beregningsperiode";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { Rad } from "~/components/layout/Rad";
export default function Virkningstidspunkt() {
  const { data, gjelderFlereSaker } = useNotatFelles();
  const virkningstidspunkt = data.virkningstidspunkt;
  return (
    <div className={"virkningstidspunkt"}>
      <h2>
        {tekst(
          "notat.begrunnelse.felles.virkningstidspunkt.tittel",
          "Virkningstidspunkt",
        )}
      </h2>
      {gjelderFlereSaker ? (
        <VirkningstidspunktPerSak />
      ) : virkningstidspunkt.erLikForAlle ? (
        <VirkningstidspunktFelles barnListe={virkningstidspunkt.barn} />
      ) : (
        <VirkningstidspunktPerBarn barnListe={virkningstidspunkt.barn} />
      )}
    </div>
  );
}
function VirkningstidspunktPerSak() {
  const { data } = useNotatFelles();
  const virkningstidspunkt = data.virkningstidspunkt;
  const erLikForAlleISaken = (saksnummer: string) =>
    virkningstidspunkt.erLikForAlleBasertPåSak.find(
      (sak) => sak.saksnummer == saksnummer,
    )?.erLikForAlle;
  return (
    <ForHverSak
      liste={virkningstidspunkt.barn}
      sak={(barn) => barn.rolle.saksnummer}
      ledetekstBredde="70px"
    >
      {(barnISaken, saksnummer) =>
        erLikForAlleISaken(saksnummer) ? (
          <VirkningstidspunktFelles barnListe={barnISaken} />
        ) : (
          <VirkningstidspunktPerBarn barnListe={barnISaken} />
        )
      }
    </ForHverSak>
  );
}
function VirkningstidspunktPerBarn({
  barnListe,
}: {
  barnListe: NotatVirkningstidspunktBarnDto[];
}) {
  const { data } = useNotatFelles();
  return (
    <ForHvertBarn
      liste={barnListe}
      barn={(barn) => barn.rolle}
      mellomrom="liten"
    >
      {(barn) => (
        <div>
          <div>
            <FeltTabell>
              <Feltrad label={rolleTilVisningsnavnV2(barn.rolle)} labelBold>
                {barn.rolle.navn}
              </Feltrad>
            </FeltTabell>
          </div>
          <Rad justering="mellomrom" bredde="500px">
            <div>
              <FeltTabell labelColWidth={"70px"}>
                <Feltrader
                  rows={[
                    {
                      label: tekst("ord.søknadstype", "Søknadstype"),
                      value: barn.behandlingstypeVisningsnavn,
                    },
                    {
                      label: tekst("ord.søknadFra", "Søknad fra"),
                      value: søktAvTilVisningsnavn(barn.søktAv),
                    },
                    {
                      label: tekst(
                        "notat.begrunnelse.felles.virkningstidspunkt.innkreving",
                        "Innkreving",
                      ),
                      value: barn.innkreving
                        ? tekst("ord.ja", "Ja")
                        : tekst("ord.nei", "Nei"),
                    },
                    ...[
                      barn.avslag
                        ? {
                            label: tekst("ord.avslag", "Avslag"),
                            value: barn.avslagVisningsnavn,
                          }
                        : {
                            label: tekst("ord.årsak", "Årsak"),
                            value: barn.årsakVisningsnavn,
                          },
                    ],
                  ]}
                />
              </FeltTabell>
            </div>
            <Avstand under="liten">
              <FeltTabell labelColWidth={"100px"}>
                <Feltrad label={tekst("ord.mottattDato", "Mottatt dato")}>
                  {dateToDDMMYYYY(barn.mottattDato as string)}
                </Feltrad>
                <Feltrad label={tekst("ord.søktFraDato", "Søkt fra dato")}>
                  {dateToDDMMYYYY(barn.søktFraDato as string)}
                </Feltrad>
              </FeltTabell>
            </Avstand>
          </Rad>
          <div>
            <div>
              <FeltTabell labelColWidth={"100px"}>
                <Feltrad
                  label={tekst(
                    "notat.begrunnelse.felles.virkningstidspunkt.virkningstidspunkt",
                    "Virkningstidspunkt",
                  )}
                >
                  {dateToDDMMYYYY(barn.virkningstidspunkt)}
                </Feltrad>
              </FeltTabell>
            </div>
            {barn.opphørsdato && (
              <div key={barn.rolle.ident}>
                <FeltTabell labelColWidth={"100px"}>
                  <Feltrad
                    label={tekst(
                      "notat.begrunnelse.felles.virkningstidspunkt.opphørsdato",
                      "Opphørsdato",
                    )}
                  >
                    {dateToDDMMYYYY(barn.opphørsdato as string)}
                  </Feltrad>
                </FeltTabell>
              </div>
            )}
            <Beregningsperiode virkningstidspunkt={barn} />
            <NotatBegrunnelse data={barn.begrunnelse} />
            {data.stønadstype == Stonadstype.BIDRAG18AAR && (
              <NotatBegrunnelse
                label={tekst(
                  "notat.begrunnelse.felles.virkningstidspunkt.vurderingAvSkolegang",
                  "Vurdering av skolegang",
                )}
                data={barn.begrunnelseVurderingAvSkolegang}
              />
            )}
          </div>
        </div>
      )}
    </ForHvertBarn>
  );
}
function VirkningstidspunktFelles({
  barnListe,
}: {
  barnListe: NotatVirkningstidspunktBarnDto[];
}) {
  const { data } = useNotatFelles();
  const virkningstidspunkt = data.virkningstidspunkt;
  const virkningstidspunktBarn = barnListe[0];
  return (
    <div>
      <Rad justering="mellomrom" bredde="500px">
        <div>
          <FeltTabell labelColWidth={"70px"}>
            <Feltrader
              rows={[
                {
                  label: tekst("ord.søknadstype", "Søknadstype"),
                  value: virkningstidspunktBarn.behandlingstypeVisningsnavn,
                },
                {
                  label: tekst(
                    "notat.begrunnelse.felles.virkningstidspunkt.innkreving",
                    "Innkreving",
                  ),
                  value: virkningstidspunktBarn.innkreving
                    ? tekst("ord.ja", "Ja")
                    : tekst("ord.nei", "Nei"),
                },
                {
                  label: tekst("ord.søknadFra", "Søknad fra"),
                  value: søktAvTilVisningsnavn(virkningstidspunktBarn.søktAv),
                },
                ...[
                  virkningstidspunkt.erAvslagForAlle
                    ? {
                        label: tekst("ord.avslag", "Avslag"),
                        value: virkningstidspunktBarn.avslagVisningsnavn,
                      }
                    : {
                        label: tekst("ord.årsak", "Årsak"),
                        value: virkningstidspunktBarn.årsakVisningsnavn,
                      },
                ],
              ]}
            />
          </FeltTabell>
        </div>
        <div>
          <FeltTabell labelColWidth={"100px"}>
            <Feltrad label={tekst("ord.mottattDato", "Mottatt dato")}>
              {dateToDDMMYYYY(virkningstidspunktBarn.mottattDato as string)}
            </Feltrad>
            <Feltrad label={tekst("ord.søktFraDato", "Søkt fra dato")}>
              {dateToDDMMYYYY(virkningstidspunktBarn.søktFraDato as string)}
            </Feltrad>
          </FeltTabell>
        </div>
      </Rad>
      <Avstand over="stor">
        <FeltTabell labelColWidth={"100px"}>
          <Feltrad
            label={tekst(
              "notat.begrunnelse.felles.virkningstidspunkt.virkningstidspunkt",
              "Virkningstidspunkt",
            )}
          >
            {dateToDDMMYYYY(virkningstidspunktBarn.virkningstidspunkt)}
          </Feltrad>
        </FeltTabell>
      </Avstand>
      {virkningstidspunktBarn.opphørsdato && (
        <div>
          <FeltTabell labelColWidth={"100px"}>
            <Feltrad
              label={tekst(
                "notat.begrunnelse.felles.virkningstidspunkt.opphørsdato",
                "Opphørsdato",
              )}
            >
              {dateToDDMMYYYY(virkningstidspunktBarn.opphørsdato as string)}
            </Feltrad>
          </FeltTabell>
        </div>
      )}
      <Beregningsperiode virkningstidspunkt={virkningstidspunktBarn} />
      <NotatBegrunnelse data={virkningstidspunktBarn.begrunnelse} />
      {data.stønadstype == Stonadstype.BIDRAG18AAR && (
        <NotatBegrunnelse
          label={tekst(
            "notat.begrunnelse.felles.virkningstidspunkt.vurderingAvSkolegang",
            "Vurdering av skolegang",
          )}
          data={virkningstidspunktBarn.begrunnelseVurderingAvSkolegang}
        />
      )}
    </div>
  );
}
