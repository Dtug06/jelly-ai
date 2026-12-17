-- Additive synthetic S1-02. V1 identifiers, credentials and timeline sequence stay intact.
ALTER TABLE settings
 ADD COLUMN timezone varchar(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
 ADD COLUMN locale varchar(32) NOT NULL DEFAULT 'vi-VN',
 ADD COLUMN area_ref text,
 ADD COLUMN auto_enabled boolean NOT NULL DEFAULT false,
 ADD COLUMN recall_enabled boolean NOT NULL DEFAULT false,
 ADD COLUMN epoch bigint NOT NULL DEFAULT 1 CHECK(epoch>=1),
 ADD COLUMN next_source_seq bigint NOT NULL DEFAULT 1 CHECK(next_source_seq>=1);
ALTER TABLE timeline ADD CONSTRAINT timeline_owner_id UNIQUE(owner,id);
CREATE TABLE turn (
 id uuid PRIMARY KEY, owner uuid NOT NULL, timeline uuid NOT NULL, client_id uuid NOT NULL,
 selected_attempt uuid, created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(owner,id), UNIQUE(owner,timeline,id), UNIQUE(owner,timeline,client_id),
 FOREIGN KEY(owner,timeline) REFERENCES timeline(owner,id)
);
CREATE TABLE usage_day (
 owner uuid NOT NULL REFERENCES account(id), day_utc date NOT NULL,
 reserved_units bigint NOT NULL DEFAULT 0 CHECK(reserved_units>=0),
 used_units bigint NOT NULL DEFAULT 0 CHECK(used_units>=0),
 version bigint NOT NULL DEFAULT 1 CHECK(version>=1), PRIMARY KEY(owner,day_utc),
 CHECK(reserved_units+used_units<=140000)
);
CREATE TABLE attempt (
 id uuid PRIMARY KEY, owner uuid NOT NULL, timeline uuid NOT NULL, turn_id uuid NOT NULL,
 ordinal bigint NOT NULL CHECK(ordinal>=1), retry_id uuid,
 status varchar(16) NOT NULL CHECK(status IN('QUEUED','RUNNING','COMPLETED','FAILED','CANCELLED')),
 epoch bigint NOT NULL CHECK(epoch>=1), identity_version varchar(64) NOT NULL, identity_hash varchar(64) NOT NULL,
 created_at timestamptz NOT NULL, deadline_at timestamptz NOT NULL CHECK(deadline_at>created_at),
 lease_token uuid, lease_until timestamptz, finished_at timestamptz, error_code varchar(64),
 reservation_id uuid UNIQUE, reservation_day date,
 reserved_units bigint NOT NULL DEFAULT 0 CHECK(reserved_units IN(0,14000)),
 reservation_state varchar(32) NOT NULL DEFAULT 'NONE'
   CHECK(reservation_state IN('NONE','RESERVED','SETTLED_KNOWN','SETTLED_CONSERVATIVE','RELEASED')),
 charged_units bigint NOT NULL DEFAULT 0 CHECK(charged_units BETWEEN 0 AND 14000),
 reconciliation_version bigint NOT NULL DEFAULT 0 CHECK(reconciliation_version>=0),
 dispatch_permitted boolean NOT NULL DEFAULT false,
 usage_input bigint CHECK(usage_input BETWEEN 0 AND 12000), usage_output bigint CHECK(usage_output BETWEEN 0 AND 2000),
 UNIQUE(owner,id), UNIQUE(owner,turn_id,id), UNIQUE(owner,turn_id,ordinal), UNIQUE(owner,turn_id,retry_id),
 FOREIGN KEY(owner,timeline,turn_id) REFERENCES turn(owner,timeline,id),
 FOREIGN KEY(owner,reservation_day) REFERENCES usage_day(owner,day_utc),
 CHECK((ordinal=1 AND retry_id IS NULL) OR (ordinal>1 AND retry_id IS NOT NULL)),
 CHECK((lease_token IS NULL)=(lease_until IS NULL)),
 CHECK(status<>'RUNNING' OR lease_token IS NOT NULL),
 CHECK(status<>'FAILED' OR error_code IS NOT NULL),
 CHECK((reservation_id IS NULL AND reservation_day IS NULL AND reserved_units=0 AND reservation_state='NONE')
    OR (reservation_id IS NOT NULL AND reservation_day IS NOT NULL AND reserved_units=14000 AND reservation_state<>'NONE'))
);
CREATE UNIQUE INDEX attempt_one_active ON attempt(owner,timeline) WHERE status IN('QUEUED','RUNNING');
CREATE INDEX attempt_recovery ON attempt(status,deadline_at,lease_until);
ALTER TABLE turn ADD CONSTRAINT turn_selected_attempt_fk
 FOREIGN KEY(owner,id,selected_attempt) REFERENCES attempt(owner,turn_id,id) DEFERRABLE INITIALLY IMMEDIATE;
CREATE TABLE message (
 id uuid PRIMARY KEY, owner uuid NOT NULL, timeline uuid NOT NULL, turn_id uuid NOT NULL,
 attempt_id uuid, seq bigint NOT NULL CHECK(seq>=1), role varchar(16) NOT NULL CHECK(role IN('USER','ASSISTANT')),
 content text NOT NULL, created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(owner,id), UNIQUE(owner,id,role), UNIQUE(owner,timeline,seq),
 FOREIGN KEY(owner,timeline,turn_id) REFERENCES turn(owner,timeline,id),
 FOREIGN KEY(owner,turn_id,attempt_id) REFERENCES attempt(owner,turn_id,id),
 CHECK((role='USER' AND attempt_id IS NULL) OR (role='ASSISTANT' AND attempt_id IS NOT NULL))
);
CREATE UNIQUE INDEX message_one_user ON message(owner,turn_id) WHERE role='USER';
CREATE UNIQUE INDEX message_one_assistant ON message(owner,attempt_id) WHERE role='ASSISTANT';
CREATE INDEX message_history ON message(owner,timeline,seq DESC);
CREATE TABLE evidence (
 id uuid PRIMARY KEY, owner uuid NOT NULL REFERENCES account(id), source_seq bigint NOT NULL CHECK(source_seq>=1),
 kind varchar(32) NOT NULL DEFAULT 'CHAT_USER_MESSAGE' CHECK(kind='CHAT_USER_MESSAGE'),
 message_id uuid NOT NULL, message_role varchar(16) NOT NULL DEFAULT 'USER' CHECK(message_role='USER'),
 observed_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
 state varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK(state IN('ACTIVE','SUPPRESSED','PURGED')),
 auto_allowed_at_ingest boolean NOT NULL DEFAULT false,
 UNIQUE(owner,id), UNIQUE(owner,source_seq), UNIQUE(owner,message_id),
 FOREIGN KEY(owner,message_id,message_role) REFERENCES message(owner,id,role)
);
CREATE TABLE attempt_evidence (
 owner uuid NOT NULL, attempt_id uuid NOT NULL, evidence_id uuid NOT NULL,
 use_purpose varchar(32) NOT NULL CHECK(use_purpose='CURRENT_INPUT'),
 PRIMARY KEY(owner,attempt_id,evidence_id,use_purpose),
 FOREIGN KEY(owner,attempt_id) REFERENCES attempt(owner,id),
 FOREIGN KEY(owner,evidence_id) REFERENCES evidence(owner,id)
);
