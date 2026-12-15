ALTER TABLE sak ADD COLUMN flytter_fra_eierfogder_ny TEXT[] NOT NULL DEFAULT '{}';
UPDATE sak SET flytter_fra_eierfogder_ny = ARRAY(SELECT jsonb_array_elements_text(flytter_fra_eierfogder));
ALTER TABLE sak DROP COLUMN flytter_fra_eierfogder;
ALTER TABLE sak RENAME COLUMN flytter_fra_eierfogder_ny TO flytter_fra_eierfogder;
ALTER TABLE sak ADD COLUMN IF NOT EXISTS sporing JSONB;
