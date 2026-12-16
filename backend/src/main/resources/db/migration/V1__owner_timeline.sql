CREATE TABLE account (
    id uuid PRIMARY KEY,
    username varchar(64) NOT NULL UNIQUE,
    display_name varchar(120) NOT NULL,
    credential_hash varchar(60) NOT NULL,
    status varchar(12) NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE settings (
    owner uuid PRIMARY KEY REFERENCES account(id),
    version bigint NOT NULL DEFAULT 1 CHECK (version >= 1)
);

CREATE TABLE timeline (
    id uuid PRIMARY KEY,
    owner uuid NOT NULL UNIQUE REFERENCES account(id),
    next_seq bigint NOT NULL DEFAULT 1 CHECK (next_seq >= 1)
);
