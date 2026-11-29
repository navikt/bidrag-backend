import {
  Children,
  CSSProperties,
  Fragment,
  isValidElement,
  PropsWithChildren,
  ReactNode,
} from "react";
import {
  avstand,
  type AvstandProps,
  mellomrom,
  type Mellomrom,
} from "~/components/layout/mellomrom";

type DokumentStabelProps = PropsWithChildren<
  AvstandProps & {
    /** Luft mellom delene. */
    mellomrom: Mellomrom;
  }
>;

function stabelDeler(children: ReactNode): ReactNode[] {
  return Children.toArray(children).flatMap((child) =>
    isValidElement<PropsWithChildren>(child) && child.type === Fragment
      ? stabelDeler(child.props.children)
      : [child],
  );
}

/**
 * Deler under hverandre med fast luft mellom, også i PDF-en.
 * WeasyPrint deler ikke flex-bokser over sider, så i utskrift blir luften lagt på som polstring i stedet for `gap`.
 */
export default function DokumentStabel({
  mellomrom: luft,
  children,
  ...avstandProps
}: DokumentStabelProps) {
  const style: CSSProperties & { "--dokument-stabel-gap": string } = {
    "--dokument-stabel-gap": mellomrom[luft],
    gap: mellomrom[luft],
    ...avstand(avstandProps),
  };
  return (
    <div className="dokument-stabel" style={style}>
      {stabelDeler(children).map((child, index) => (
        <div className="dokument-stabel-del" key={index}>
          {child}
        </div>
      ))}
    </div>
  );
}
