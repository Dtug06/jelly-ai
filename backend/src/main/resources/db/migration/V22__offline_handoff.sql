ALTER TABLE offline_call
 ADD COLUMN crossing_at timestamptz,
 ADD COLUMN no_handoff_id uuid UNIQUE,
 ADD CONSTRAINT exclusive_handoff CHECK(
   no_handoff_id IS NULL OR (crossing_at IS NULL AND proof_id IS NULL)
 );
