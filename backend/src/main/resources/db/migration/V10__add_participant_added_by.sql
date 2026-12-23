-- The administrator who added the student. It tells a repeated request, which gets the present state, from a
-- request for a student whom somebody else has added.
ALTER TABLE batch_student
    ADD COLUMN added_by BIGINT NULL AFTER joined_at;
