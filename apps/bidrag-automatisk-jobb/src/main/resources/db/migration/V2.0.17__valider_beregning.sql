CREATE TABLE IF NOT EXISTS valider_beregning
(
    id                  INTEGER PRIMARY KEY GENERATED ALWAYS AS IDENTITY (INCREMENT 1 START 1 MINVALUE 1),
    vedtaksid           INTEGER   NOT NULL,
    saksnummer          TEXT,
    enhetsnummer        TEXT,
    stonadstype         TEXT,
    engangsbelopstype   TEXT,
    status              TEXT      NOT NULL,
    evnesprekk_opprinnelig BOOLEAN,
    evnesprekk_ny_beregning BOOLEAN,
    avvik               JSONB     NOT NULL DEFAULT '[]'::jsonb,
    feilmelding         TEXT,
    opprettet_tidspunkt TIMESTAMP NOT NULL DEFAULT current_timestamp,
    oppdatert_tidspunkt TIMESTAMP NOT NULL DEFAULT current_timestamp,
    CONSTRAINT valider_beregning_vedtaksid_unique UNIQUE (vedtaksid)
);

CREATE INDEX IF NOT EXISTS valider_beregning_status_index ON valider_beregning (status);
