CREATE TABLE offline_chat_hold (
 owner uuid NOT NULL,
 attempt_id uuid NOT NULL,
 reservation_id uuid NOT NULL UNIQUE,
 day_utc date NOT NULL,
 PRIMARY KEY(owner,attempt_id),
 FOREIGN KEY(owner,attempt_id) REFERENCES attempt(owner,id),
 FOREIGN KEY(owner,day_utc) REFERENCES usage_day(owner,day_utc)
);
