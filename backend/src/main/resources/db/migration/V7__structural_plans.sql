-- The legacy worker owns one NEUTRAL slot. Other documents have stable IDs.
ALTER TABLE memory_document
    ALTER COLUMN document_key DROP NOT NULL,
    ADD COLUMN title varchar(120) NOT NULL DEFAULT 'Memory',
    ADD COLUMN aliases jsonb NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(aliases)='array'),
    ADD COLUMN archived boolean NOT NULL DEFAULT false;

ALTER TABLE memory_block
    DROP CONSTRAINT memory_block_owner_source_id_key,
    DROP CONSTRAINT memory_block_owner_job_id_key,
    ADD COLUMN position integer NOT NULL DEFAULT 0 CHECK (position >= 0),
    ADD COLUMN manual boolean NOT NULL DEFAULT false,
    ADD COLUMN archived boolean NOT NULL DEFAULT false;

CREATE TABLE memory_plan_root (
    owner uuid NOT NULL,
    plan_id uuid NOT NULL,
    block_id uuid NOT NULL,
    block_version bigint NOT NULL CHECK (block_version>0),
    source_id uuid NOT NULL,
    eligibility_revision bigint NOT NULL CHECK (eligibility_revision>0),
    message_revision bigint NOT NULL CHECK (message_revision>0),
    epoch bigint NOT NULL CHECK (epoch>0),
    PRIMARY KEY (owner,plan_id,block_id,source_id),
    FOREIGN KEY (owner,block_id) REFERENCES memory_block(owner,id) ON DELETE CASCADE,
    FOREIGN KEY (owner,source_id) REFERENCES evidence(owner,id)
);
