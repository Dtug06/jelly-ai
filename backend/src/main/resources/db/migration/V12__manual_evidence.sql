ALTER TABLE evidence DROP CONSTRAINT evidence_kind_check,
    ALTER COLUMN message_id DROP NOT NULL, ADD COLUMN text varchar(2000),
    ADD CONSTRAINT evidence_variant CHECK (
        (kind='CHAT_USER_MESSAGE' AND message_id IS NOT NULL AND text IS NULL)
        OR (kind IN ('USER_EDIT_TEXT','USER_EXPLICIT_TEXT') AND message_id IS NULL
            AND NOT auto_allowed_at_ingest AND (state='PURGED' OR text IS NOT NULL)));
ALTER TABLE memory_block ADD COLUMN edit_source uuid,
    ADD FOREIGN KEY(owner,edit_source) REFERENCES evidence(owner,id),
    ADD CHECK(edit_source IS NULL OR (manual AND support_count=1));
ALTER TABLE memory_support ALTER COLUMN message_id DROP NOT NULL,
    ADD FOREIGN KEY(owner,source_id) REFERENCES evidence(owner,id);

-- Preserve immutable creation provenance. Check current direct support against the edit if present.
CREATE OR REPLACE FUNCTION memory_check_support() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    target uuid;
    wanted integer;
    origin uuid;
    person uuid;
BEGIN
    IF TG_TABLE_NAME='memory_block' THEN target=NEW.id;
    ELSIF TG_OP='DELETE' THEN target=OLD.block_id;
    ELSE target=NEW.block_id;
    END IF;
    SELECT owner,support_count,coalesce(edit_source,source_id) INTO person,wanted,origin FROM memory_block WHERE id=target FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF EXISTS (
        SELECT 1 FROM memory_support s JOIN evidence e ON e.owner=s.owner AND e.id=s.source_id
        JOIN memory_block b ON b.owner=s.owner AND b.id=s.block_id
        WHERE s.owner=person AND s.block_id=target AND (s.message_id IS DISTINCT FROM e.message_id
            OR (b.edit_source IS NOT NULL AND e.kind<>'USER_EDIT_TEXT'))
    ) OR (SELECT count(*) FROM memory_support WHERE owner=person AND block_id=target)<>wanted
       OR NOT EXISTS (SELECT 1 FROM memory_support WHERE owner=person AND block_id=target AND source_id=origin)
       OR EXISTS (
           SELECT 1 FROM memory_support r JOIN message m ON m.owner=r.owner AND m.id=r.message_id
           WHERE r.owner=person AND r.block_id=target AND m.role<>'USER'
       ) THEN RAISE EXCEPTION 'Incomplete direct support' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
