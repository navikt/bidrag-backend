import { useId } from "react";
import { GeneriskInnholdType } from "~/routes/bidragskalkulator.privatavtale/route";
import { Stabel } from "~/components/layout/Rad";
import { mellomrom } from "~/components/layout/mellomrom";

interface IProps {
  tekst: GeneriskInnholdType;
}

export default function Innholdsseksjon({ tekst }: IProps) {
  const sectionId = useId();
  const headingId = `h-${sectionId}`;

  return (
    <section aria-labelledby={headingId}>
      <h2 id={headingId}>{tekst.overskrift}</h2>
      <dl className="stabel" style={{ gap: mellomrom.medium }}>
        {tekst.innhold.map((linje, index) => {
          if (!linje.vis) return null;

          if (linje.vis && linje.type === "heading") {
            return <h3 key={`h-${index}`}>{linje.label}</h3>;
          }

          return (
            <Stabel key={index}>
              <dt>{linje.label}</dt>
              <dd>{linje.value}</dd>
            </Stabel>
          );
        })}
      </dl>
    </section>
  );
}
