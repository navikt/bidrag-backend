import type { CSSProperties } from "react";

/** Avstandene som brukes i dokumentene. Bruk navnet, ikke piksler, så avstandene blir like overalt. */
export const mellomrom = {
  ekstraLiten: "4px",
  liten: "8px",
  medium: "12px",
  stor: "16px",
  ekstraStor: "20px",
} as const;

export type Mellomrom = keyof typeof mellomrom;

export type AvstandProps = {
  /** Luft over elementet. */
  over?: Mellomrom;
  /** Luft under elementet. */
  under?: Mellomrom;
  /** Luft innenfor elementet, øverst. Bruk når luften ikke skal slås sammen med marginen til innholdet. */
  polstringOver?: Mellomrom;
  /** Luft innenfor elementet, nederst. */
  polstringUnder?: Mellomrom;
};

/** Gjør avstandene om til stil, f.eks. `style={avstand({ over: "liten" })}` på en overskrift. */
export function avstand({
  over,
  under,
  polstringOver,
  polstringUnder,
}: AvstandProps): CSSProperties {
  return {
    ...(over && { marginTop: mellomrom[over] }),
    ...(under && { marginBottom: mellomrom[under] }),
    ...(polstringOver && { paddingTop: mellomrom[polstringOver] }),
    ...(polstringUnder && { paddingBottom: mellomrom[polstringUnder] }),
  };
}
