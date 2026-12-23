-- The administrator who excluded the student or took that back. It tells a repeated request, which gets the present
-- state, from the request of another administrator. NULL after every other change of the status.
ALTER TABLE batch_student
    ADD COLUMN status_changed_by BIGINT NULL AFTER match_status;
