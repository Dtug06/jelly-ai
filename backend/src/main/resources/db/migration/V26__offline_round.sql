CREATE TABLE offline_round (
    reservation_id uuid NOT NULL,
    ordinal smallint NOT NULL CHECK(ordinal BETWEEN 2 AND 4),
    PRIMARY KEY(reservation_id,ordinal),
    FOREIGN KEY(reservation_id,ordinal) REFERENCES offline_call(reservation_id,ordinal),
    envelope_digest text NOT NULL,
    lineage_digest text NOT NULL,
    admitted_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    call_ids text[] NOT NULL,
    result_digests text[] NOT NULL,
    CHECK(cardinality(call_ids)=cardinality(result_digests) AND cardinality(call_ids)<=4)
);

CREATE FUNCTION immutable_offline_round() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Round admissions are append only';
END;
$$;
CREATE TRIGGER immutable_offline_round BEFORE UPDATE OR DELETE ON offline_round
FOR EACH ROW EXECUTE FUNCTION immutable_offline_round();
