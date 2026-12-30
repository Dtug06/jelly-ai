-- The first reservation binding and first dispatch permission commit together.
-- A claimed attempt without that binding has never been eligible to cross.
CREATE TRIGGER close_before_first_intent AFTER UPDATE OF status ON attempt
 FOR EACH ROW WHEN (OLD.status='RUNNING' AND OLD.reservation_id IS NULL
                    AND NEW.status IN ('FAILED','CANCELLED'))
 EXECUTE FUNCTION close_queued_chat_hold();
