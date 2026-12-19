-- A terminal auto skip/noop is historical. Keep each lane unique independently.
ALTER TABLE memory_job DROP CONSTRAINT memory_job_owner_source_id_key,
    ADD UNIQUE(owner,kind,source_id);

-- Repair cancelled pre-upgrade calls whose dispatch cannot be ruled out.
WITH repaired AS (
    UPDATE memory_call c SET state='CONSERVATIVE',charged_bytes=10000
    FROM memory_job j WHERE j.owner=c.owner AND j.id=c.job_id
      AND j.kind='EXPLICIT' AND j.reason='CANCELLED' AND c.state='RESERVED'
    RETURNING c.owner,c.day_utc
), totals AS (
    SELECT owner,day_utc,count(*)*10000 AS amount FROM repaired GROUP BY owner,day_utc
)
UPDATE memory_usage_day d SET reserved_bytes=reserved_bytes-t.amount,charged_bytes=charged_bytes+t.amount
FROM totals t WHERE d.owner=t.owner AND d.day_utc=t.day_utc;
