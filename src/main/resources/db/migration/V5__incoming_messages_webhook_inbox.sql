-- Adapt incoming_messages for Stripe webhooks:
-- - external_message_id becomes VARCHAR(128) to accept Stripe event IDs ('evt_...')
-- - processed_at becomes nullable (NULL = received, not yet processed by the async worker)
ALTER TABLE incoming_messages
    ALTER COLUMN external_message_id TYPE VARCHAR(128)
    USING external_message_id::TEXT;

ALTER TABLE incoming_messages
    ALTER COLUMN processed_at DROP NOT NULL,
    ALTER COLUMN processed_at DROP DEFAULT;

CREATE INDEX idx_incoming_messages_unprocessed
    ON incoming_messages (id)
    WHERE processed_at IS NULL;
