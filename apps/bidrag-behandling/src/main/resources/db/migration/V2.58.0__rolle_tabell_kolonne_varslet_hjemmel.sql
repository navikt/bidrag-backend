alter table rolle add column if not exists varslet_hjemmel jsonb default '[]'::jsonb;
