-- One independent authorization for the complete frozen set. A changed member
-- invalidates the entire set. There is no raw-read or Conversation grant here.
CREATE TABLE synthesis_support (
    owner uuid NOT NULL,
    block_id uuid NOT NULL,
    block_version bigint NOT NULL CHECK (block_version>0),
    roots uuid[] NOT NULL CHECK (cardinality(roots) BETWEEN 1 AND 7),
    binding text NOT NULL CHECK (binding ~ '^[a-f0-9]{64}$'),
    revision bigint NOT NULL CHECK (revision>0),
    enabled boolean NOT NULL,
    policy_epoch bigint NOT NULL CHECK (policy_epoch>0),
    PRIMARY KEY(owner,block_id),
    FOREIGN KEY(owner,block_id) REFERENCES memory_block(owner,id) ON DELETE CASCADE
);
