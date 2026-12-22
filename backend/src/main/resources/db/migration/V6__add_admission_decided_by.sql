-- The user who confirmed, declined or revoked an admission; NULL for the system. It tells a repeated
-- request, which gets the present state, from a request that comes too late.
ALTER TABLE admission
    ADD COLUMN decided_by BIGINT NULL AFTER decided_at;
