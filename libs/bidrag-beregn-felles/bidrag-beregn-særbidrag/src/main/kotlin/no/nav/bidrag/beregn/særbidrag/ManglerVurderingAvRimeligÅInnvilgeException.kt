package no.nav.bidrag.beregn.særbidrag

/**
 * Barnets inntekt er lik eller høyere enn 100 ganger forskuddssats, og grunnlaget mangler saksbehandlers vurdering av om det er rimelig å
 * innvilge særbidrag (Grunnlagstype.SÆRBIDRAG_RIMELIG_Å_INNVILGE).
 */
class ManglerVurderingAvRimeligÅInnvilgeException :
    RuntimeException(
        "Barnets inntekt er lik eller høyere enn 100 ganger forskuddssats, og grunnlaget mangler vurdering av om det er rimelig å " +
            "innvilge særbidrag",
    )
