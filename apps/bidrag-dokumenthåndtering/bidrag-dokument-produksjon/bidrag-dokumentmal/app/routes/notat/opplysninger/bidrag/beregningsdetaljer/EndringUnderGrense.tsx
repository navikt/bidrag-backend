import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import {
  formatterBeløpForBeregning,
  formatterProsent,
} from "~/utils/visningsnavn";
import { useBeregningDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningsdetaljerKontekst";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
export const EndringUnderGrense = () => {
  const {
    endringUnderGrense,
    sluttberegning,
    erEndringUnderGrense,
    endeligBeløp,
  } = useBeregningDetaljer();
  if (!erEndringUnderGrense) return null;
  return (
    <Avstand polstringOver="liten">
      <h4>
        {tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.endringUnderGrense.tittel",
          "Endring under grense",
        )}
      </h4>
      <div>
        <FeltTabell>
          <Feltrad
            label={tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.endringUnderGrense.løpendeBidragsbeløp",
              "Løpende bidragsbeløp",
            )}
          >{`${formatterBeløpForBeregning(endeligBeløp)}`}</Feltrad>
          <Feltrad
            label={tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.endringUnderGrense.endringIProsent",
              "Endring i prosent",
            )}
          >{`(${formatterBeløpForBeregning(endeligBeløp)} - ${formatterBeløpForBeregning(sluttberegning.beregnetBeløp)}) / ${formatterBeløpForBeregning(endeligBeløp)} = ${formatterProsent(endringUnderGrense.faktiskEndringFaktor)}`}</Feltrad>
        </FeltTabell>
      </div>
    </Avstand>
  );
};
