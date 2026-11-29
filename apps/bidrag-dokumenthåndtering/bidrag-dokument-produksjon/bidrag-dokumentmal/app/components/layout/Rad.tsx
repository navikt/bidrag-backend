import type { CSSProperties, PropsWithChildren } from "react";
import {
  avstand,
  type AvstandProps,
  mellomrom,
  type Mellomrom,
} from "~/components/layout/mellomrom";

type FlexProps = PropsWithChildren<
  AvstandProps & {
    /** Luft mellom elementene. */
    mellomrom?: Mellomrom;
    bredde?: CSSProperties["width"];
  }
>;

type RadProps = FlexProps & {
  /** `mellomrom`: første element til venstre og siste til høyre. */
  justering?: "mellomrom";
};

function flexstil({
  mellomrom: luft,
  bredde,
  ...avstandProps
}: Omit<FlexProps, "children">): CSSProperties {
  return {
    ...(luft && { gap: mellomrom[luft] }),
    ...(bredde && { width: bredde }),
    ...avstand(avstandProps),
  };
}

/** Elementer ved siden av hverandre, f.eks. tittel til venstre og dato til høyre. */
export function Rad({ justering, children, ...props }: RadProps) {
  return (
    <div
      className="rad"
      style={{
        ...(justering === "mellomrom" && { justifyContent: "space-between" }),
        ...flexstil(props),
      }}
    >
      {children}
    </div>
  );
}

/** Elementer under hverandre. */
export function Stabel({ children, ...props }: FlexProps) {
  return (
    <div className="stabel" style={flexstil(props)}>
      {children}
    </div>
  );
}
