-- A job still creates one primary block. Only attributed structural writes may
-- reuse its origin, and their origin must be among their recorded direct roots.
ALTER TABLE memory_block ADD COLUMN creation_plan uuid;
ALTER TABLE memory_block ADD CONSTRAINT structural_origin
    FOREIGN KEY (owner,creation_plan,id,source_id)
    REFERENCES memory_plan_root(owner,plan_id,block_id,source_id)
    DEFERRABLE INITIALLY DEFERRED;
CREATE UNIQUE INDEX memory_one_job_origin ON memory_block(owner,job_id) WHERE creation_plan IS NULL;
CREATE UNIQUE INDEX memory_one_source_origin ON memory_block(owner,source_id) WHERE creation_plan IS NULL;
