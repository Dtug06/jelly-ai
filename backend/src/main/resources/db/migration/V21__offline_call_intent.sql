CREATE TABLE offline_call (
 reservation_id uuid NOT NULL REFERENCES offline_chat_hold(reservation_id),
 ordinal smallint NOT NULL CHECK(ordinal BETWEEN 1 AND 4),
 PRIMARY KEY(reservation_id,ordinal),
 lease_token uuid NOT NULL,
 epoch bigint NOT NULL CHECK(epoch>0),
 request_digest text NOT NULL CHECK(request_digest ~ '^[0-9a-f]{64}$'),
 intent_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 ceiling integer NOT NULL DEFAULT 14000 CHECK(ceiling=14000),
 input_bytes integer NOT NULL CHECK(input_bytes BETWEEN 0 AND 12000),
 output_bytes integer CHECK(output_bytes BETWEEN 0 AND 2000),
 proof_id uuid UNIQUE,
 review_required boolean NOT NULL DEFAULT false,
 CHECK((proof_id IS NULL)=(output_bytes IS NULL))
);
