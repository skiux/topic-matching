-- The administrator who brought the round into its present stage. It tells a repeated request, which gets the
-- present state, from the request of another administrator.
ALTER TABLE selection_round
    ADD COLUMN stage_changed_by BIGINT NULL AFTER stage;
