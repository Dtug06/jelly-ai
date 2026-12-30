-- Provisional registrations contain no URL, title, page, snippet or user text.
CREATE TABLE offline_source (
 reservation_id uuid NOT NULL,
 position smallint NOT NULL,
 source_id text NOT NULL,
 metadata_digest text NOT NULL,
 PRIMARY KEY(reservation_id,source_id),
 FOREIGN KEY(reservation_id,position) REFERENCES offline_tool_result(reservation_id,position)
);
