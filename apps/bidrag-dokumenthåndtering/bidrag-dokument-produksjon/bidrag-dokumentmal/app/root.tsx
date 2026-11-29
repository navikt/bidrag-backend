import { Links, Meta, Outlet, Scripts, ScrollRestoration } from "react-router";
import stilark from "~/style/stilark.json";

// Stilarkene legges inn i HTML-en, fordi PDF-genereringen ikke henter filer over nettverket.
// Rekkefølgen står i style/stilark.json, som også brukes av tests/test_pdf_layout.py.
const stilarkInnhold = import.meta.glob<string>("./style/*.css", {
  query: "?raw",
  import: "default",
  eager: true,
});
const styles = stilark
  .map((fil) => {
    const innhold = stilarkInnhold[`./style/${fil}`];
    if (innhold === undefined) {
      throw new Error(`Fant ikke stilarket style/${fil}`);
    }
    return innhold;
  })
  .join("\n");

export function Layout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="nb-NO">
      <head>
        <meta charSet="utf-8" />
        <Meta />
        <Links />
        <style
          dangerouslySetInnerHTML={{
            __html: styles,
          }}
        />
      </head>
      <body>
        {children}
        <ScrollRestoration />
        <Scripts />
      </body>
    </html>
  );
}

export default function App() {
  return <Outlet />;
}
