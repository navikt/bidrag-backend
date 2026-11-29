import { hentTekst, SpråkType } from "~/utils/oversettelser";
import { SignaturBoks } from "./SignaturBoks";
import { useId } from "react";
import { Stabel } from "~/components/layout/Rad";

export default function Underskrifter({ språk }: { språk: SpråkType }) {
  const tekster = hentTekst(språk, tekst);
  const headingId = `underskrifter-${useId()}`;

  return (
    <section className="underskrifter" aria-labelledby={headingId}>
      <h2 id={headingId}>{tekster.tittel}</h2>
      <Stabel mellomrom="liten">
        <SignaturBoks bidragstype="MOTTAKER" språk={språk} />
        <SignaturBoks bidragstype="PLIKTIG" språk={språk} />
      </Stabel>
    </section>
  );
}

const tekst = {
  tittel: {
    nb: "Underskrifter",
    nn: "Underskrifter",
    en: "Signatures",
  },
};
