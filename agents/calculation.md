# Beregningsregler

Regler og invarianter for beregning i `libs/bidrag-beregn-felles` og konsumenter som `bidrag-behandling`. For generelle regler om datoer, `BigDecimal` og `RoundingMode`, les [agents/periods-and-amounts.md](periods-and-amounts.md).

## Sluttberegning og stønadsperiode

- Perioden på et `SLUTTBEREGNING_*`-grunnlag (for eksempel `SluttberegningBarnebidragV2.periode`) samsvarer ikke nødvendigvis med perioden på `stønadsperiode` (`ResultatPeriode` / `VedtakPeriode`).
- To eller flere stønadsperioder kan referere til det samme `sluttberegning`-objektet i `grunnlagsreferanseListe`.
- Bruk alltid stønadsperiodens egen periode som gyldighetsperiode for stønaden. Ikke anta at `sluttberegning.periode` er lik stønadsperioden, eller at forholdet mellom stønadsperiode og `sluttberegning` er 1:1.
- Følg `grunnlagsreferanseListe` når du slår opp `sluttberegning` og underliggende delberegninger for en stønadsperiode, i stedet for å matche kun på periode-likhet.

## Halvåpne perioder og periodisering

- Beregningsperioder (`ÅrMånedsperiode`) er halvåpne intervaller `[fom, til)` der `til` er eksklusiv og `til = null` betyr åpen periode.
- `Periode.overlapper` bruker inklusiv `til`, så tilstøtende halvåpne perioder som `[2024-01, 2024-07)` og `[2024-07, 2024-10)` gir falskt overlapp. Bruk `ÅrMånedsperiode.overlapperEksklusivTil` eller streng `<`-sammenligning (`fom < annen.tilEllerMax() && annen.fom < tilEllerMax()`).
- `Periodiserer.addBruddpunkter(PeriodisertGrunnlag)` setter `åpenSluttdato = true` når `datoTil == null` og legger til en ekstra åpen periode etter `beregnDatoTil`. Når åpne grunnlag ikke skal utvide beregningsperioden, legg inn bruddpunkter med `addBruddpunkt` direkte.

## Grunnlagstre og referanseintegritet

- Beregningsresultater er bygget som en graf av `GrunnlagDto` koblet gjennom `grunnlagsreferanseListe`.
- Når en beregning splitter eller erstatter et grunnlag (for eksempel når 12 %-kontrollen splitter `SLUTTBEREGNING_BARNEBIDRAG`), må alle avhengige grunnlag (som `DELBEREGNING_FATTE_VEDTAK`) oppdatere referansene sine slik at ingen referanser peker til fjernede grunnlag.
- Vedtaks-ID på en beløpshistorikkperiode identifiserer det oppdaterende vedtaket, inkludert automatiske justeringer (aldersjustering, indeksregulering). Følg `RESULTAT_FRA_VEDTAK`-kjeden tilbake til det opprinnelige manuelle vedtaket når du trenger den opprinnelige beregningen.

## Detaljert forretningsdokumentasjon

- Moduloversikt og arkitektur: `libs/bidrag-beregn-felles/README.md`
- Forretningsregler for barnebidrag: `libs/bidrag-beregn-felles/bidrag-beregn-barnebidrag/docs/Beregning av barnebidrag - forretningsregler.md`
- Forretningsregler for sluttberegning V2: `libs/bidrag-beregn-felles/bidrag-beregn-barnebidrag/docs/Beregning av sluttberegning barnebidrag V2 - forretningsregler.md`
