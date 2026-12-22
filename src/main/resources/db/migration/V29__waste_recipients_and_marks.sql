-- Who is reminded of the waste collections, whether the bins are out and which reminder already went (HAS-625, epic
-- HAS-622), stored beside the schedule of V28 so that notification-service and the dashboard read one source.
--
-- The marks of a collection day, all in the local time of the house (the SDK says so):
-- - put_out_at / put_out_by: a member confirmed the bins are out. put_out_by is the name as the registry spelled it
--   when the member pressed - history, not a reference (the rule of author and done_by of V21): a later rename leaves
--   the old spelling, a removed member leaves the name. Both or neither; the undo clears both.
-- - advance_reminded_at / evening_reminded_at: notification-service sent that reminder, set once and never moved, so
--   a reminder marked is never sent again.
-- The writes of the schedule (the year of V28, a single day) name the fractions alone, so a day written again keeps
-- every mark.
--
-- The recipients: the members the reminders go to (owner, 2026-12-22: named members only). Referenced by the id, not
-- by the name, for the reason of V21 - the name is unique by an index on upper(name) (V10), which a foreign key cannot
-- reference, and the id keeps a recipient through a rename. A removed member stops being a recipient.

ALTER TABLE waste_collections
    ADD COLUMN put_out_at          TIMESTAMP,
    ADD COLUMN put_out_by          VARCHAR(50),
    ADD COLUMN advance_reminded_at TIMESTAMP,
    ADD COLUMN evening_reminded_at TIMESTAMP;

ALTER TABLE waste_collections
    ADD CONSTRAINT waste_collections_put_out_together CHECK ((put_out_at IS NULL) = (put_out_by IS NULL));

ALTER TABLE waste_collections
    ADD CONSTRAINT waste_collections_put_out_by_name
        CHECK (put_out_by IS NULL OR char_length(put_out_by) BETWEEN 3 AND 50);

CREATE TABLE waste_recipients
(
    member_id  INT PRIMARY KEY REFERENCES household_members (id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL
);
