ALTER TABLE valutakursgrunnlag ALTER COLUMN bruk_til DROP NOT NULL;

WITH perioder AS (
    SELECT valutakursgrunnlag_id,
           LEAD(bruk_fra) OVER (PARTITION BY basisvaluta ORDER BY bruk_fra) AS neste_bruk_fra
    FROM valutakursgrunnlag
)
UPDATE valutakursgrunnlag vg
SET bruk_til = perioder.neste_bruk_fra,
    oppdatert_tidspunkt = LOCALTIMESTAMP
FROM perioder
WHERE vg.valutakursgrunnlag_id = perioder.valutakursgrunnlag_id
  AND vg.bruk_til IS DISTINCT FROM perioder.neste_bruk_fra;

CREATE UNIQUE INDEX valutakursgrunnlag_aapen_periode_unique
    ON valutakursgrunnlag (basisvaluta) WHERE bruk_til IS NULL;
