ALTER TABLE memory_job DROP CONSTRAINT memory_job_kind_check,
    ALTER COLUMN message_id DROP NOT NULL,
    ADD COLUMN request_id uuid,
    ADD COLUMN payload_digest varchar(64),
    ADD UNIQUE(owner,request_id),
    ADD CHECK ((kind='AUTO' AND message_id IS NOT NULL AND request_id IS NULL AND payload_digest IS NULL)
       OR (kind='EXPLICIT' AND request_id IS NOT NULL AND payload_digest IS NOT NULL));
DROP INDEX memory_one_active;
CREATE UNIQUE INDEX memory_one_active ON memory_job(owner) WHERE kind='AUTO' AND state IN ('QUEUED','RUNNING','RETRY_WAIT');

CREATE OR REPLACE FUNCTION memory_seed_support() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO memory_support
    SELECT e.owner,NEW.block_id,e.id,e.message_id,e.eligibility_revision,coalesce(m.content_revision,1)
    FROM evidence e LEFT JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
    WHERE e.owner=NEW.owner AND e.id=NEW.source_id AND (m.id IS NOT NULL OR e.kind='USER_EXPLICIT_TEXT');
    RETURN NULL;
END $$;
