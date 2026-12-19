-- Historical references must survive edits to current membership.
ALTER TABLE attempt_memory_root
    DROP CONSTRAINT attempt_memory_root_owner_block_id_source_id_fkey,
    ADD FOREIGN KEY (owner,block_id) REFERENCES memory_block(owner,id);
-- One current, two recent and two derived units of at most eight roots each.
ALTER TABLE attempt_context_binding
    DROP CONSTRAINT attempt_context_binding_lineage_count_check,
    ADD CHECK (lineage_count BETWEEN 1 AND 19);
