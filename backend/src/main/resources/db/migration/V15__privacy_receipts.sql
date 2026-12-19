CREATE TABLE privacy_store(
    singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),
    store_id uuid NOT NULL
);
CREATE TABLE privacy_receipt(
    owner uuid NOT NULL REFERENCES account(id),
    request_id uuid NOT NULL,
    sequence bigint NOT NULL UNIQUE CHECK(sequence>0),
    digest text NOT NULL,
    operation text NOT NULL,
    status text NOT NULL CHECK(status IN ('MANIFEST_PENDING','EFFECTIVE')),
    purge text NOT NULL CHECK(purge IN ('NONE','PENDING','VERIFIED')),
    PRIMARY KEY(owner,request_id)
);
