CREATE TABLE IF NOT EXISTS lopende_bidrag_sjekk
(
    id                  INTEGER PRIMARY KEY GENERATED ALWAYS AS IDENTITY (INCREMENT 1 START 1 MINVALUE 1),
    vedtaksid           INTEGER   NOT NULL,
    saksnummer          TEXT,
    status              TEXT      NOT NULL,
    antall_avvik        INTEGER   NOT NULL DEFAULT 0,
    feilmelding         TEXT,
    opprettet_tidspunkt TIMESTAMP NOT NULL DEFAULT current_timestamp,
    oppdatert_tidspunkt TIMESTAMP NOT NULL DEFAULT current_timestamp,
    CONSTRAINT lopende_bidrag_sjekk_vedtaksid_unique UNIQUE (vedtaksid)
);

CREATE INDEX IF NOT EXISTS lopende_bidrag_sjekk_status_index ON lopende_bidrag_sjekk (status);

CREATE TABLE IF NOT EXISTS lopende_bidrag_sjekk_avvik
(
    id                         INTEGER PRIMARY KEY GENERATED ALWAYS AS IDENTITY (INCREMENT 1 START 1 MINVALUE 1),
    sjekk_id                   INTEGER   NOT NULL REFERENCES lopende_bidrag_sjekk (id) ON DELETE CASCADE,
    vedtaksid                  INTEGER   NOT NULL,
    saksnummer                 TEXT      NOT NULL,
    lopende_saksnummer         TEXT      NOT NULL,
    lopende_vedtaksid          INTEGER,
    periode_fom                TEXT      NOT NULL,
    periode_tom                TEXT,
    samvaersklasse_gammel      TEXT,
    samvaersklasse_ny          TEXT,
    valutakode                 TEXT,
    lopende_belop_gammel       NUMERIC,
    lopende_belop_ny           NUMERIC,
    samvaersfradrag_gammel_nok NUMERIC,
    samvaersfradrag_ny_nok     NUMERIC,
    total_u_gammel_nok         NUMERIC,
    total_u_ny_nok             NUMERIC,
    total_u_diff_nok           NUMERIC,
    opprettet_tidspunkt        TIMESTAMP NOT NULL DEFAULT current_timestamp
);

CREATE INDEX IF NOT EXISTS lopende_bidrag_sjekk_avvik_sjekk_id_index ON lopende_bidrag_sjekk_avvik (sjekk_id);
CREATE INDEX IF NOT EXISTS lopende_bidrag_sjekk_avvik_saksnummer_index ON lopende_bidrag_sjekk_avvik (saksnummer);
