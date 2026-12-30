CREATE TABLE offline_tool_result (
 reservation_id uuid NOT NULL,
 ordinal smallint NOT NULL,
 position smallint NOT NULL CHECK(position BETWEEN 1 AND 4),
 call_id text NOT NULL CHECK(length(call_id) BETWEEN 1 AND 128),
 tool_name text NOT NULL,
 request_digest text NOT NULL,
 result_digest text NOT NULL,
 lineage_digest text NOT NULL,
 registered_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 PRIMARY KEY(reservation_id,position),
 UNIQUE(reservation_id,call_id),
 UNIQUE(reservation_id,request_digest),
 FOREIGN KEY(reservation_id,ordinal) REFERENCES offline_call(reservation_id,ordinal)
);
