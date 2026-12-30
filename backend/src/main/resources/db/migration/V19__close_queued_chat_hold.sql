ALTER TABLE offline_chat_hold ADD COLUMN settled_units bigint
 CHECK (settled_units BETWEEN 0 AND 56000);

-- Only RUNNING attempts can cross the gateway. A queued attempt has no allocated slots.
CREATE FUNCTION close_queued_chat_hold() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
 accepted_day date;
BEGIN
 UPDATE offline_chat_hold SET settled_units=0
 WHERE owner=OLD.owner AND attempt_id=OLD.id AND settled_units IS NULL
 RETURNING day_utc INTO accepted_day;
 IF FOUND THEN
  UPDATE usage_day SET reserved_units=reserved_units-56000, version=version+1
  WHERE owner=OLD.owner AND day_utc=accepted_day AND reserved_units>=56000;
  IF NOT FOUND THEN
   RAISE EXCEPTION 'Queued chat reservation missing';
  END IF;
 END IF;
 RETURN NEW;
END;
$$;

CREATE TRIGGER close_queued_chat_hold AFTER UPDATE OF status ON attempt
 FOR EACH ROW WHEN (OLD.status='QUEUED' AND NEW.status IN ('FAILED','CANCELLED'))
 EXECUTE FUNCTION close_queued_chat_hold();
