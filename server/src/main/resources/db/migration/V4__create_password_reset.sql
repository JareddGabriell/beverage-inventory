-- The pending password reset of the manager (#51). POST /auth/password-reset
-- stores the bcrypt hash of the 6-digit code sent to the manager's email;
-- POST /auth/password-reset/confirm checks it, sets the new password and
-- deletes the row, so a code works once. There is at most one pending reset
-- per user: a new start replaces it (decided on #51, 2026-12-23).
--
-- Not synced: no change_seq. A reset is deleted for real once it is used or
-- replaced; no device ever learns about it.
CREATE TABLE password_reset (
    user_id    uuid        PRIMARY KEY,
    code_hash  text        NOT NULL,
    started_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    -- Confirmations tried with this code, counted before the code is checked.
    attempts   integer     NOT NULL,
    CONSTRAINT password_reset_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT password_reset_expiry_check CHECK (expires_at > started_at),
    CONSTRAINT password_reset_attempts_check CHECK (attempts >= 0)
);
