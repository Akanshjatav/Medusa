-- Account security (decision 56): login lock, password changes and resets.
ALTER TABLE users
    ADD COLUMN failed_logins        integer     NOT NULL DEFAULT 0,
    ADD COLUMN lock_count           integer     NOT NULL DEFAULT 0,
    ADD COLUMN locked_until         timestamptz,
    ADD COLUMN password_changed_at  timestamptz,
    ADD COLUMN must_change_password boolean     NOT NULL DEFAULT false,
    ADD CONSTRAINT ck_users_failed_logins CHECK (failed_logins >= 0 AND lock_count >= 0);
-- Tokens issued before this time are refused. Existing users keep their tokens.
UPDATE users SET password_changed_at = created_at;
ALTER TABLE users ALTER COLUMN password_changed_at SET NOT NULL;
