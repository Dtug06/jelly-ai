CREATE TABLE offline_tool_intent (
 reservation_id uuid NOT NULL,
 ordinal smallint NOT NULL CHECK (ordinal BETWEEN 1 AND 3),
 position smallint NOT NULL CHECK (position BETWEEN 1 AND 4),
 call_id text NOT NULL CHECK (length(call_id) BETWEEN 1 AND 128),
 tool_name text NOT NULL CHECK (tool_name IN ('get_time','get_weather','web_search','web_fetch')),
 request_digest text NOT NULL CHECK (request_digest ~ '^[0-9a-f]{64}$'),
 lineage_digest text NOT NULL,
 epoch bigint NOT NULL,
 lease_token uuid NOT NULL,
 intent_at timestamptz NOT NULL,
 PRIMARY KEY(reservation_id,position),
 UNIQUE(reservation_id,call_id),
 UNIQUE(reservation_id,request_digest),
 UNIQUE(reservation_id,ordinal,position,call_id,tool_name,request_digest,lineage_digest),
 FOREIGN KEY(reservation_id,ordinal) REFERENCES offline_call(reservation_id,ordinal)
);
-- Historical V25 rows predate intent recording. Never invent dispatch evidence for them.
ALTER TABLE offline_tool_result ADD CONSTRAINT result_requires_intent
 FOREIGN KEY(reservation_id,ordinal,position,call_id,tool_name,request_digest,lineage_digest)
 REFERENCES offline_tool_intent(reservation_id,ordinal,position,call_id,tool_name,request_digest,lineage_digest)
 NOT VALID;
