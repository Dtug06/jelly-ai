-- Existing attestations remain in the S1 catalog. No retroactive authority.
ALTER TABLE recall_attestation ADD COLUMN eligibility_at_verification bigint
    CHECK (eligibility_at_verification >= 1);

CREATE TABLE durable_memory_consent (
    owner uuid NOT NULL,
    source_id uuid NOT NULL,
    decision text NOT NULL CHECK (decision IN ('GRANTED','DENIED','REVOKED')),
    revision bigint NOT NULL CHECK (revision >= 1),
    retry_blocked boolean NOT NULL,
    PRIMARY KEY (owner,source_id),
    FOREIGN KEY (owner,source_id) REFERENCES evidence(owner,id),
    CHECK (decision = 'GRANTED' OR retry_blocked)
);

CREATE TABLE policy_use (
    owner uuid NOT NULL,
    source_id uuid NOT NULL,
    purpose text NOT NULL CHECK (purpose IN ('RECENT_RECALL','DERIVED_RECALL','AUTO_SYNTHESIS')),
    enabled boolean NOT NULL,
    revision bigint NOT NULL CHECK (revision >= 1),
    consent_revision bigint NOT NULL CHECK (consent_revision >= 1),
    policy_epoch bigint NOT NULL CHECK (policy_epoch >= 1),
    PRIMARY KEY (owner,source_id,purpose),
    FOREIGN KEY (owner,source_id) REFERENCES durable_memory_consent(owner,source_id),
    FOREIGN KEY (owner,source_id) REFERENCES recall_attestation(owner,source_id)
);

CREATE TABLE policy_receipt (
    owner uuid NOT NULL REFERENCES account(id),
    request_id uuid NOT NULL,
    payload_digest text NOT NULL CHECK (payload_digest ~ '^[a-f0-9]{64}$'),
    operation text NOT NULL,
    changed boolean NOT NULL,
    epoch bigint NOT NULL CHECK (epoch >= 1),
    versions jsonb NOT NULL CHECK (jsonb_typeof(versions) = 'object'),
    PRIMARY KEY (owner,request_id)
);
