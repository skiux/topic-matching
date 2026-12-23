-- The user who brought the topic into its present state; NULL for the system. It tells a repeated request, which
-- gets the present state, from a request that comes after somebody else has changed the state.
ALTER TABLE topic
    ADD COLUMN status_changed_by BIGINT NULL AFTER review_status;
