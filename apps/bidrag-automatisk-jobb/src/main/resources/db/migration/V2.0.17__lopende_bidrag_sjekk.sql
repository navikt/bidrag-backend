CREATE TABLE IF NOT EXISTS lopende_bidrag_sjekk
(
    id                  INTEGER PRIMARY KEY GENERATED ALWAYS AS IDENTITY (INCREMENT 1 START 1 MINVALUE 1),
    vedtaksid           INTEGER   NOT NULL,
    saksnummer          TEXT,
    status              TEXT      NOT NULL,
    antall_avvik        INTEGER   NOT NULL DEFAULT 0,
    avvik               JSONB     NOT NULL DEFAULT '[]'::jsonb,
    feilmelding         TEXT,
    opprettet_tidspunkt TIMESTAMP NOT NULL DEFAULT current_timestamp,
    oppdatert_tidspunkt TIMESTAMP NOT NULL DEFAULT current_timestamp,
    CONSTRAINT lopende_bidrag_sjekk_vedtaksid_unique UNIQUE (vedtaksid)
);

CREATE INDEX IF NOT EXISTS lopende_bidrag_sjekk_status_index ON lopende_bidrag_sjekk (status);
