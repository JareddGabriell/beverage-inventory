-- Staff invites (#52). The manager creates an invite and shares its code; a
-- new-staff invite (staff_id null) creates a staff account, and a reset
-- invite (staff_id set) sets a new password for that staff member.
--
-- The code is 12 base32 characters (domain.InviteCode). The first 4, the
-- lookup, are stored as they are, so the server can find the invite of a
-- typed code; the other 8, the secret, only as a bcrypt hash. A wrong secret
-- counts as an attempt on its invite, and the 5th wrong one invalidates it
-- (decided on #52, 2026-12-24). An invite is valid for 72 hours and works
-- once: redeeming it deletes the row.
--
-- Not synced: no change_seq. An invite is deleted for real once it is
-- redeemed, replaced or expired; no device ever learns about it. The staff
-- account it creates is an app_user row, which is synced.
CREATE TABLE staff_invite (
    id          uuid        PRIMARY KEY,
    lookup      text        NOT NULL,
    secret_hash text        NOT NULL,
    staff_id    uuid,
    created_at  timestamptz NOT NULL,
    expires_at  timestamptz NOT NULL,
    -- Checks tried with this lookup and a wrong secret. An attempt is counted
    -- before the secret is checked, and given back when it is right.
    attempts    integer     NOT NULL,
    -- The lookup finds one invite. With 2^20 lookups and a few invites
    -- pending, the server draws again on the rare collision.
    CONSTRAINT staff_invite_lookup_key UNIQUE (lookup),
    -- At most one pending reset invite per staff member: a new one replaces
    -- it. A unique constraint ignores nulls, so new-staff invites do not collide.
    CONSTRAINT staff_invite_staff_id_key UNIQUE (staff_id),
    CONSTRAINT staff_invite_staff_fk FOREIGN KEY (staff_id) REFERENCES app_user (id),
    CONSTRAINT staff_invite_lookup_check CHECK (lookup ~ '^[A-Z2-7]{4}$'),
    CONSTRAINT staff_invite_expiry_check CHECK (expires_at > created_at),
    CONSTRAINT staff_invite_attempts_check CHECK (attempts >= 0)
);
