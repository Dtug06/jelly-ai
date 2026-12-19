CREATE TABLE block_recall (
    owner uuid NOT NULL,
    block_id uuid NOT NULL,
    version bigint NOT NULL,
    policy_epoch bigint NOT NULL,
    enabled boolean NOT NULL,
    PRIMARY KEY(owner,block_id),
    FOREIGN KEY(owner,block_id) REFERENCES memory_block(owner,id) ON DELETE CASCADE
);
CREATE TABLE block_permission_root (
    owner uuid NOT NULL,
    block_id uuid NOT NULL,
    source_id uuid NOT NULL,
    binding jsonb NOT NULL,
    PRIMARY KEY(owner,block_id,source_id),
    FOREIGN KEY(owner,block_id) REFERENCES block_recall(owner,block_id) ON DELETE CASCADE,
    FOREIGN KEY(owner,source_id) REFERENCES evidence(owner,id)
);
CREATE TABLE block_allow_receipt(
    owner uuid NOT NULL REFERENCES account(id),
    request_id uuid NOT NULL,
    preview_id uuid NOT NULL,
    PRIMARY KEY(owner,request_id)
);

CREATE VIEW eligible_block_root AS
SELECT s.owner,s.block_id,s.source_id,a.fixture_id,a.catalog_version,a.content_digest,
       jsonb_build_array(e.id,e.message_id,e.source_seq,e.eligibility_revision,m.content_revision,
          a.fixture_id,a.catalog_version,a.content_digest,a.verification_epoch,a.verified_at,
          c.revision,e.observed_at,b.version) AS binding
FROM memory_support s
JOIN memory_block b ON b.owner=s.owner AND b.id=s.block_id
JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id
JOIN evidence e ON s.owner=e.owner AND s.source_id=e.id AND e.message_id=s.message_id
JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id AND a.message_id=m.id
JOIN settings cfg ON cfg.owner=e.owner
LEFT JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
WHERE b.state='ACTIVE' AND NOT b.archived AND NOT d.archived AND e.metadata_visible AND e.state='ACTIVE'
  AND a.verification_epoch<=cfg.epoch AND a.source_seq=e.source_seq AND a.observed_at=e.observed_at
  AND s.message_revision=m.content_revision AND a.message_revision=m.content_revision
  AND s.eligibility_revision=e.eligibility_revision
  AND ((a.fixture_id IN ('preference','switch') AND e.eligibility_revision=1)
    OR (a.fixture_id='S201-A' AND c.decision='GRANTED' AND a.eligibility_at_verification=e.eligibility_revision));
