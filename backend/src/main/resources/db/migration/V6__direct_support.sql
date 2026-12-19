-- Keep the singleton link as the legacy origin. New readers require the complete set.
ALTER TABLE memory_block ADD COLUMN support_count smallint NOT NULL DEFAULT 1
    CHECK (support_count BETWEEN 1 AND 8);

CREATE TABLE memory_support (
    owner uuid NOT NULL,
    block_id uuid NOT NULL,
    source_id uuid NOT NULL,
    message_id uuid NOT NULL,
    eligibility_revision bigint NOT NULL CHECK (eligibility_revision >= 1),
    message_revision bigint NOT NULL CHECK (message_revision >= 1),
    PRIMARY KEY (owner,block_id,source_id),
    FOREIGN KEY (owner,block_id) REFERENCES memory_block(owner,id) ON DELETE CASCADE,
    FOREIGN KEY (owner,source_id,message_id) REFERENCES evidence(owner,id,message_id)
);
CREATE INDEX memory_support_by_source ON memory_support(owner,source_id,block_id);

INSERT INTO memory_support
SELECT r.owner,r.block_id,r.source_id,e.message_id,e.eligibility_revision,m.content_revision
FROM memory_block_source r JOIN evidence e ON e.owner=r.owner AND e.id=r.source_id
JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER';

DO $$
BEGIN
    IF EXISTS (
        SELECT owner,id,source_id FROM memory_block
        EXCEPT SELECT owner,block_id,source_id FROM memory_support
    ) OR EXISTS (
        SELECT owner,block_id,source_id FROM memory_support
        EXCEPT SELECT owner,id,source_id FROM memory_block
    ) THEN RAISE EXCEPTION 'Unresolved legacy block support' USING ERRCODE='23514';
    END IF;
END $$;

CREATE FUNCTION memory_seed_support() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO memory_support
    SELECT e.owner,NEW.block_id,e.id,e.message_id,e.eligibility_revision,m.content_revision
    FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
    WHERE e.owner=NEW.owner AND e.id=NEW.source_id;
    RETURN NULL;
END $$;
CREATE TRIGGER memory_initial_support AFTER INSERT ON memory_block_source
FOR EACH ROW EXECUTE FUNCTION memory_seed_support();

CREATE FUNCTION memory_check_support() RETURNS trigger LANGUAGE plpgsql AS $$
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
    SELECT owner,support_count,source_id INTO person,wanted,origin FROM memory_block WHERE id=target FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF (SELECT count(*) FROM memory_support WHERE owner=person AND block_id=target)<>wanted
       OR NOT EXISTS (SELECT 1 FROM memory_support WHERE owner=person AND block_id=target AND source_id=origin)
       OR EXISTS (
           SELECT 1 FROM memory_support r JOIN message m ON m.owner=r.owner AND m.id=r.message_id
           WHERE r.owner=person AND r.block_id=target AND m.role<>'USER'
       ) THEN RAISE EXCEPTION 'Incomplete direct support' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER memory_support_complete AFTER INSERT OR DELETE ON memory_support
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION memory_check_support();
CREATE CONSTRAINT TRIGGER memory_block_complete AFTER INSERT OR UPDATE ON memory_block
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION memory_check_support();
CREATE FUNCTION memory_no_support_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Replace direct links transactionally' USING ERRCODE='23514';
END $$;
CREATE TRIGGER memory_immutable_support BEFORE UPDATE ON memory_support
FOR EACH ROW EXECUTE FUNCTION memory_no_support_update();
