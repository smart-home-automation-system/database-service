-- The waste collections of the house (HAS-624, epic HAS-622): the yearly schedule of the collection company,
-- stored as dated days, never as a rule - holidays move collections, and the leaflet gives the dates. One row per
-- collection day, the day is the key: a day written again changes its fractions and keeps what else the row holds
-- (the marks of the next task, HAS-625).
--
-- fractions: the names of the WasteFraction constants (smart-home-sdk 1.32.0), as every enum in this database is
-- stored, in the order the schedule gives them. An array column like the rooms and the permissions of a member (V11,
-- V12): which names exist is the SDK enum's to say - a CHECK of the names would need a migration for every new
-- fraction. The service refuses an empty day, a NULL and a fraction listed twice and can say so in its answer; the
-- schema refuses the first two as well, and more than the six fractions there are.
CREATE TABLE waste_collections
(
    date       DATE PRIMARY KEY,
    fractions  TEXT[]    NOT NULL,
    created_at TIMESTAMP NOT NULL
);

ALTER TABLE waste_collections
    ADD CONSTRAINT waste_collections_fractions_count CHECK (cardinality(fractions) BETWEEN 1 AND 6);

ALTER TABLE waste_collections
    ADD CONSTRAINT waste_collections_fractions_no_null CHECK (array_position(fractions, NULL) IS NULL);
