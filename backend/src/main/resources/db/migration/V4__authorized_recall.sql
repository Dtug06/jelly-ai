-- Additive synthetic S1-04. No bodies, prompts or grants are backfilled.
ALTER TABLE message ADD COLUMN content_revision bigint NOT NULL DEFAULT 1 CHECK(content_revision>=1);
CREATE FUNCTION recall_message_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF (NEW.content,NEW.role,NEW.owner,NEW.id) IS DISTINCT FROM (OLD.content,OLD.role,OLD.owner,OLD.id)
 THEN NEW.content_revision := OLD.content_revision+1;
 ELSIF NEW.content_revision<>OLD.content_revision THEN RAISE EXCEPTION 'Message revision is maintained internally' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER recall_message_integrity BEFORE UPDATE ON message FOR EACH ROW EXECUTE FUNCTION recall_message_revision();
ALTER TABLE evidence ADD CONSTRAINT evidence_recall_identity UNIQUE(owner,id,message_id);
CREATE TABLE recall_attestation (
 owner uuid NOT NULL, source_id uuid NOT NULL, message_id uuid NOT NULL, source_seq bigint NOT NULL,
 observed_at timestamptz NOT NULL, message_revision bigint NOT NULL CHECK(message_revision>=1),
 fixture_id varchar(32) NOT NULL, catalog_version varchar(32) NOT NULL,
 content_digest varchar(64) NOT NULL CHECK(content_digest ~ '^[a-f0-9]{64}$'),
 verified_at timestamptz NOT NULL, verification_epoch bigint NOT NULL CHECK(verification_epoch>=1),
 provenance varchar(32) NOT NULL CHECK(provenance='EXACT_AUTHORIZED_USER_UTF8'),
 PRIMARY KEY(owner,source_id),
 FOREIGN KEY(owner,source_id,source_seq,message_id) REFERENCES evidence(owner,id,source_seq,message_id)
);
CREATE TABLE recall_grant (
 owner uuid NOT NULL, source_id uuid NOT NULL,
 purpose varchar(32) NOT NULL CHECK(purpose IN('RECENT_RECALL','DERIVED_RECALL')),
 enabled boolean NOT NULL, revision bigint NOT NULL CHECK(revision>=1),
 policy_epoch bigint NOT NULL CHECK(policy_epoch>=1),
 PRIMARY KEY(owner,source_id,purpose),
 FOREIGN KEY(owner,source_id) REFERENCES recall_attestation(owner,source_id)
);
ALTER TABLE attempt_evidence DROP CONSTRAINT attempt_evidence_use_purpose_check;
ALTER TABLE attempt_evidence ADD CONSTRAINT attempt_evidence_use_purpose_check CHECK(use_purpose IN('CURRENT_INPUT','RECENT_RECALL'));
ALTER TABLE attempt_evidence ADD COLUMN admitted_metadata jsonb
 CHECK(admitted_metadata IS NULL OR (jsonb_typeof(admitted_metadata)='object' AND octet_length(admitted_metadata::text)<=4096 AND NOT admitted_metadata ? 'text'));
CREATE TABLE attempt_memory_root (
 owner uuid NOT NULL, attempt_id uuid NOT NULL, block_id uuid NOT NULL, source_id uuid NOT NULL,
 admitted_metadata jsonb NOT NULL CHECK(jsonb_typeof(admitted_metadata)='object' AND octet_length(admitted_metadata::text)<=4096 AND NOT admitted_metadata ? 'text'),
 PRIMARY KEY(owner,attempt_id,block_id,source_id),
 FOREIGN KEY(owner,attempt_id) REFERENCES attempt(owner,id),
 FOREIGN KEY(owner,block_id,source_id) REFERENCES memory_block(owner,id,source_id),
 FOREIGN KEY(owner,source_id) REFERENCES evidence(owner,id)
);
ALTER TABLE attempt ADD CONSTRAINT attempt_recall_reservation_identity UNIQUE(owner,id,reservation_id);
CREATE TABLE attempt_context_binding (
 owner uuid NOT NULL, attempt_id uuid NOT NULL, reservation_id uuid NOT NULL,
 lease_token uuid NOT NULL, policy_epoch bigint NOT NULL CHECK(policy_epoch>=1),
 envelope_digest varchar(64) NOT NULL CHECK(envelope_digest ~ '^[a-f0-9]{64}$'),
 lineage_digest varchar(64) NOT NULL CHECK(lineage_digest ~ '^[a-f0-9]{64}$'),
 recall_count integer NOT NULL CHECK(recall_count BETWEEN 0 AND 4),
 lineage_count integer NOT NULL CHECK(lineage_count BETWEEN 1 AND 5),
 envelope_bytes integer NOT NULL CHECK(envelope_bytes BETWEEN 1 AND 12000),
 PRIMARY KEY(owner,attempt_id), UNIQUE(reservation_id),
 FOREIGN KEY(owner,attempt_id) REFERENCES attempt(owner,id),
 FOREIGN KEY(owner,attempt_id,reservation_id) REFERENCES attempt(owner,id,reservation_id)
);
