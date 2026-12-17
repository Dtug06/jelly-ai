-- Additive synthetic S1-03. No transcript copies, eager processing or flag changes.
ALTER TABLE settings ADD COLUMN synthesis_cursor bigint NOT NULL DEFAULT 0 CHECK(synthesis_cursor>=0);
ALTER TABLE evidence
 ADD COLUMN eligibility_revision bigint NOT NULL DEFAULT 1 CHECK(eligibility_revision>=1),
 ADD COLUMN synthesis_excluded boolean NOT NULL DEFAULT false,
 ADD COLUMN metadata_visible boolean NOT NULL DEFAULT true,
 ADD COLUMN processing_outcome varchar(16) NOT NULL DEFAULT 'PENDING' CHECK(processing_outcome IN('PENDING','PROCESSED','NOOP','SKIP','GAP')),
 ADD COLUMN processing_reason varchar(32);
ALTER TABLE evidence ADD CONSTRAINT evidence_memory_identity UNIQUE(owner,id,source_seq,message_id);
CREATE TABLE memory_job (
 id uuid PRIMARY KEY, owner uuid NOT NULL, source_id uuid NOT NULL, source_seq bigint NOT NULL CHECK(source_seq>=1),
 kind varchar(8) NOT NULL DEFAULT 'AUTO' CHECK(kind='AUTO'),
 state varchar(16) NOT NULL DEFAULT 'QUEUED' CHECK(state IN('QUEUED','RUNNING','RETRY_WAIT','COMPLETED','FAILED')),
 outcome varchar(16) CHECK(outcome IN('PROCESSED','NOOP','SKIP','GAP')), reason varchar(32),
 phase varchar(16) NOT NULL DEFAULT 'BEFORE_INITIAL' CHECK(phase IN('BEFORE_INITIAL','BEFORE_REPAIR')),
 due_at timestamptz, ordinal integer NOT NULL DEFAULT 0 CHECK(ordinal BETWEEN 0 AND 4),
 deadline_at timestamptz, lease_token uuid, lease_until timestamptz,
 epoch bigint NOT NULL CHECK(epoch>=1), source_revision bigint NOT NULL CHECK(source_revision>=1),
 expected_cursor bigint NOT NULL CHECK(expected_cursor>=0), observed_at timestamptz NOT NULL,
 message_id uuid NOT NULL, document_version bigint NOT NULL DEFAULT 0 CHECK(document_version>=0),
 created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
 UNIQUE(owner,id), UNIQUE(owner,kind,source_seq), UNIQUE(owner,source_id), UNIQUE(owner,id,source_id),
 FOREIGN KEY(owner,source_id) REFERENCES evidence(owner,id),
 FOREIGN KEY(owner,message_id) REFERENCES message(owner,id),
 FOREIGN KEY(owner,source_id,source_seq,message_id) REFERENCES evidence(owner,id,source_seq,message_id),
 CHECK((lease_token IS NULL)=(lease_until IS NULL)),
 CHECK(state<>'RUNNING' OR lease_token IS NOT NULL),
 CHECK(state<>'RETRY_WAIT' OR (due_at IS NOT NULL AND reason IS NOT NULL)),
 CHECK((state IN('COMPLETED','FAILED'))=(outcome IS NOT NULL)),
 CHECK(phase<>'BEFORE_REPAIR' OR (ordinal>0 AND deadline_at IS NOT NULL))
);
CREATE UNIQUE INDEX memory_one_active ON memory_job(owner) WHERE state IN('QUEUED','RUNNING','RETRY_WAIT');
CREATE INDEX memory_job_poll ON memory_job(state,due_at,lease_until);
CREATE INDEX memory_job_list ON memory_job(owner,created_at DESC,id);
CREATE TABLE memory_usage_day (
 owner uuid NOT NULL REFERENCES account(id), day_utc date NOT NULL,
 slots integer NOT NULL DEFAULT 0 CHECK(slots BETWEEN 0 AND 16),
 reserved_bytes bigint NOT NULL DEFAULT 0 CHECK(reserved_bytes>=0),
 charged_bytes bigint NOT NULL DEFAULT 0 CHECK(charged_bytes>=0),
 PRIMARY KEY(owner,day_utc)
);
CREATE TABLE memory_call (
 owner uuid NOT NULL, job_id uuid NOT NULL, ordinal integer NOT NULL CHECK(ordinal BETWEEN 1 AND 4),
 call_ordinal integer NOT NULL CHECK(call_ordinal BETWEEN 1 AND 2), day_utc date NOT NULL,
 state varchar(24) NOT NULL CHECK(state IN('RESERVED','KNOWN','CONSERVATIVE','RELEASED')),
 input_bytes integer NOT NULL CHECK(input_bytes BETWEEN 0 AND 8000),
 output_bytes integer CHECK(output_bytes BETWEEN 0 AND 2000),
 charged_bytes integer NOT NULL DEFAULT 0 CHECK(charged_bytes BETWEEN 0 AND 10000),
 PRIMARY KEY(owner,job_id,ordinal,call_ordinal),
 FOREIGN KEY(owner,job_id) REFERENCES memory_job(owner,id),
 FOREIGN KEY(owner,day_utc) REFERENCES memory_usage_day(owner,day_utc)
);
CREATE TABLE memory_document (
 id uuid PRIMARY KEY, owner uuid NOT NULL REFERENCES account(id),
 document_key varchar(16) NOT NULL DEFAULT 'NEUTRAL' CHECK(document_key='NEUTRAL'),
 version bigint NOT NULL DEFAULT 1 CHECK(version>=1),
 UNIQUE(owner,id), UNIQUE(owner,document_key)
);
CREATE TABLE memory_block (
 id uuid PRIMARY KEY, owner uuid NOT NULL, document_id uuid NOT NULL, job_id uuid NOT NULL, source_id uuid NOT NULL,
 text varchar(2000) NOT NULL, observed_at timestamptz NOT NULL, created_at timestamptz NOT NULL,
 version bigint NOT NULL DEFAULT 1 CHECK(version>=1),
 state varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK(state IN('ACTIVE','SUPPRESSED')),
 priority varchar(8) NOT NULL DEFAULT 'NORMAL' CHECK(priority IN('NORMAL','CORE')),
 epistemic varchar(16) NOT NULL DEFAULT 'USER_REPORTED' CHECK(epistemic='USER_REPORTED'),
 pinned boolean NOT NULL DEFAULT false,
 UNIQUE(owner,id), UNIQUE(owner,source_id), UNIQUE(owner,job_id), UNIQUE(owner,id,source_id),
 FOREIGN KEY(owner,document_id) REFERENCES memory_document(owner,id),
 FOREIGN KEY(owner,job_id,source_id) REFERENCES memory_job(owner,id,source_id)
);
CREATE TABLE memory_block_source (
 owner uuid NOT NULL, block_id uuid NOT NULL, source_id uuid NOT NULL,
 PRIMARY KEY(owner,block_id),
 FOREIGN KEY(owner,block_id,source_id) REFERENCES memory_block(owner,id,source_id),
 FOREIGN KEY(owner,source_id) REFERENCES evidence(owner,id)
);
-- A successful create cannot commit without its one direct USER root.
CREATE FUNCTION memory_require_root() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF EXISTS (SELECT 1 FROM memory_block b WHERE b.owner=NEW.owner AND b.id=NEW.id)
 AND NOT EXISTS (SELECT 1 FROM memory_block_source r WHERE r.owner=NEW.owner AND r.block_id=NEW.id AND r.source_id=NEW.source_id)
 THEN RAISE EXCEPTION 'Memory root required' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER memory_root_required AFTER INSERT OR UPDATE ON memory_block
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION memory_require_root();
