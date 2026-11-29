import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { DateToDDNameYYYYString, dateOrNull } from "~/utils/date-utils";
import { Rad } from "~/components/layout/Rad";

export default function NotatTittel({ title }: { title: string }) {
  return (
    <Rad justering="mellomrom" bredde="var(--content-width)">
      <h1 className="title2">{title}</h1>
      <DagensDato />
    </Rad>
  );
}
function DagensDato() {
  const { data } = useNotatFelles();
  return (
    <p style={{ alignSelf: "center" }}>
      {DateToDDNameYYYYString(
        dateOrNull(data?.vedtak?.fattetTidspunkt) ?? new Date(),
      )}
    </p>
  );
}
