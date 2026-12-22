-- The administrator who started the batch; NULL before that. It tells a repeated request, which gets the
-- present state, from the request of another administrator.
ALTER TABLE selection_batch
    ADD COLUMN started_by BIGINT NULL AFTER status;
