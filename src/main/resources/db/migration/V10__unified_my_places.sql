-- Keep every book/history FK; expose one private location catalog to clients.
ALTER TABLE saved_places ADD COLUMN storage_location_id bigint REFERENCES user_locations(id);
ALTER TABLE saved_places ADD COLUMN is_active boolean NOT NULL DEFAULT true;
CREATE UNIQUE INDEX uq_saved_place_storage ON saved_places(storage_location_id);

DO $$
DECLARE l record; candidate bigint;
BEGIN
 FOR l IN SELECT * FROM user_locations ORDER BY id LOOP
  IF length(l.address)>500 OR btrim(l.address)='' OR abs(ST_Y(l.location))>90 OR abs(ST_X(l.location))>180 THEN
   RAISE EXCEPTION 'Legacy storage location % must be corrected before catalog migration', l.id;
  END IF;
  SELECT s.id INTO candidate FROM saved_places s
   WHERE s.user_id=l.user_id AND s.storage_location_id IS NULL AND s.handoff_visibility='PUBLIC'
     AND s.handoff_address=l.address AND round(s.handoff_lat::numeric,6)=round(ST_Y(l.location)::numeric,6)
     AND round(s.handoff_lon::numeric,6)=round(ST_X(l.location)::numeric,6)
   ORDER BY s.id LIMIT 1;
  IF candidate IS NOT NULL THEN
   UPDATE saved_places SET storage_location_id=l.id,is_active=l.is_active WHERE id=candidate;
  ELSE
   INSERT INTO saved_places(user_id,handoff_visibility,handoff_label,handoff_address,handoff_lat,handoff_lon,storage_location_id,is_active)
   VALUES(l.user_id,'PUBLIC',COALESCE(NULLIF(btrim(l.label),''),'위치 '||l.id),l.address,ST_Y(l.location),ST_X(l.location),l.id,l.is_active);
  END IF;
 END LOOP;
END $$;
