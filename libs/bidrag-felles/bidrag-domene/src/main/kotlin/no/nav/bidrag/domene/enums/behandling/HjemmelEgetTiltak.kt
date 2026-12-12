package no.nav.bidrag.domene.enums.behandling

import io.swagger.v3.oas.annotations.media.Schema

/** Hjemler Nav kan bruke for å ta opp et bidrag på eget initiativ. Partene skal varsles om hjemmelen før den kan brukes. */
@Schema(enumAsRef = true)
enum class HjemmelEgetTiltak {
    /** Begrenset revurdering. Gir bare hjemmel i perioder der det løper forskudd for barnet, og bare opp til forskuddet. */
    FORSKOTTERINGSLOVEN_PARAGRAF_3,

    /** Gir bare hjemmel i perioder der bidragspliktig mottar barnetillegg for barnet. */
    BARNELOVA_PARAGRAF_70_SJETTE_LEDD,

    /** Forholdsmessig fordeling. Er ikke i seg selv en hjemmel til å ta opp et bidrag. */
    BARNELOVA_PARAGRAF_75_ANDRE_LEDD,
}
