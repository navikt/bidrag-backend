import type { PropsWithChildren } from "react";
import { avstand, type AvstandProps } from "~/components/layout/mellomrom";

/** Legger luft over og/eller under innholdet, f.eks. `<Avstand over="liten" under="liten">`. */
export function Avstand({
  children,
  ...props
}: PropsWithChildren<AvstandProps>) {
  return <div style={avstand(props)}>{children}</div>;
}
