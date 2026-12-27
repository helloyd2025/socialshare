-- Existing storage coordinates are deliberately NOT copied into public data.
ALTER TABLE user_books ADD COLUMN handoff_visibility varchar(12);
ALTER TABLE user_books ADD COLUMN handoff_label varchar(120);
ALTER TABLE user_books ADD COLUMN handoff_address varchar(500);
ALTER TABLE user_books ADD COLUMN handoff_lat double precision;
ALTER TABLE user_books ADD COLUMN handoff_lon double precision;
ALTER TABLE user_books ADD COLUMN handoff_availability varchar(300);
ALTER TABLE user_books ADD CONSTRAINT ck_handoff_place CHECK (handoff_visibility IS NULL OR
 (handoff_visibility IN ('PUBLIC','AREA') AND handoff_label IS NOT NULL AND handoff_lat BETWEEN -90 AND 90 AND handoff_lon BETWEEN -180 AND 180
 AND handoff_lat IS NOT NULL AND handoff_lon IS NOT NULL AND
 ((handoff_visibility='PUBLIC' AND handoff_address IS NOT NULL) OR (handoff_visibility='AREA' AND handoff_address IS NULL))));

ALTER TABLE loan_histories ADD COLUMN meeting_label varchar(120);
ALTER TABLE loan_histories ADD COLUMN meeting_address varchar(500);
ALTER TABLE loan_histories ADD COLUMN meeting_lat double precision;
ALTER TABLE loan_histories ADD COLUMN meeting_lon double precision;
ALTER TABLE loan_histories ADD COLUMN meeting_proposed_at timestamptz;
ALTER TABLE loan_histories ADD COLUMN meeting_confirmed_at timestamptz;
ALTER TABLE loan_histories ADD COLUMN meeting_revision integer NOT NULL DEFAULT 0;
ALTER TABLE giveaway_histories ADD COLUMN meeting_label varchar(120);
ALTER TABLE giveaway_histories ADD COLUMN meeting_address varchar(500);
ALTER TABLE giveaway_histories ADD COLUMN meeting_lat double precision;
ALTER TABLE giveaway_histories ADD COLUMN meeting_lon double precision;
ALTER TABLE giveaway_histories ADD COLUMN meeting_proposed_at timestamptz;
ALTER TABLE giveaway_histories ADD COLUMN meeting_confirmed_at timestamptz;
ALTER TABLE giveaway_histories ADD COLUMN meeting_revision integer NOT NULL DEFAULT 0;
