-- Synthetic oracle identity only. Titles and document membership are never facts.
ALTER TABLE memory_block ADD COLUMN order_direction text
    CHECK (order_direction IN ('DIAGRAM_FIRST','CODE_FIRST'));
CREATE TABLE memory_order_change (
    owner uuid NOT NULL,
    earlier uuid NOT NULL,
    earlier_version bigint NOT NULL,
    earlier_source uuid NOT NULL,
    later uuid NOT NULL,
    changed_at timestamptz NOT NULL,
    protected_conflict boolean NOT NULL,
    PRIMARY KEY (owner,earlier,earlier_source,later),
    FOREIGN KEY (owner,earlier) REFERENCES memory_block(owner,id) ON DELETE CASCADE,
    FOREIGN KEY (owner,later) REFERENCES memory_block(owner,id) ON DELETE CASCADE,
    FOREIGN KEY (owner,earlier_source) REFERENCES evidence(owner,id),
    CHECK (earlier<>later)
);
CREATE INDEX changed_order_source ON memory_order_change(owner,earlier_source);
