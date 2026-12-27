-- Legacy coarse locations have lost their original point. Keep them for explicit repair.
UPDATE saved_places SET is_active=false WHERE handoff_visibility='AREA';
ALTER TABLE saved_places ADD CONSTRAINT ck_saved_place_active_exact
 CHECK (NOT is_active OR handoff_visibility='PUBLIC');
ALTER TABLE user_books ADD COLUMN handoff_source_place_id bigint REFERENCES saved_places(id);
CREATE INDEX ix_user_books_handoff_source ON user_books(handoff_source_place_id);
-- Link only genuinely exact historical sources; never infer an exact point from a coarse grid.
UPDATE user_books b SET handoff_source_place_id=(
 SELECT s.id FROM saved_places s WHERE s.user_id=b.owner_id AND s.handoff_visibility='PUBLIC'
 AND s.handoff_address=b.handoff_address
 AND round(s.handoff_lat::numeric,6)=round(b.handoff_lat::numeric,6)
 AND round(s.handoff_lon::numeric,6)=round(b.handoff_lon::numeric,6)
 ORDER BY s.id LIMIT 1)
WHERE b.handoff_visibility='PUBLIC';
