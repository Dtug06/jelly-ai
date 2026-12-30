CREATE TABLE published_source (
 owner uuid NOT NULL,
 attempt_id uuid NOT NULL,
 source_id text NOT NULL,
 title text NOT NULL,
 url text CHECK(url IS NULL OR url='https://news.example.test/'),
 fetched_at text NOT NULL,
 published_at text, valid_until text, unit text,
 PRIMARY KEY(owner,attempt_id),
 FOREIGN KEY(owner,attempt_id) REFERENCES attempt(owner,id) ON DELETE CASCADE
);
CREATE FUNCTION clear_published_source() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 DELETE FROM published_source WHERE owner=NEW.owner AND attempt_id=NEW.id;
 RETURN NEW;
END $$;
CREATE TRIGGER clear_invalid_publication AFTER UPDATE OF privacy_invalid ON attempt
 FOR EACH ROW WHEN (NEW.privacy_invalid) EXECUTE FUNCTION clear_published_source();
