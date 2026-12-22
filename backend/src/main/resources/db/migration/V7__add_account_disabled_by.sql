-- The administrator who disabled the account. It tells a repeated request, which gets the present state,
-- from a request for an account that somebody else has disabled.
ALTER TABLE sys_user
    ADD COLUMN disabled_by BIGINT NULL AFTER enabled;
