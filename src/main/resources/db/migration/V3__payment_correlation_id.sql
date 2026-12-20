-- Correlation id of the checkout: the Stripe confirmation arrives later, in another request
-- without our header, and takes it from here. Null for the payments created before this column.
-- (Version 2 is the seed data in db/dev-data.)
ALTER TABLE payments
    ADD COLUMN correlation_id VARCHAR(100);
