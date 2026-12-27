-- Move checkout session id tracking onto payments so payment_provider_data
-- is only populated once a final outcome is known (SUCCEEDED, EXPIRED, FAILED).
ALTER TABLE payments
    ADD COLUMN provider_session_id VARCHAR(128);

UPDATE payments p
SET provider_session_id = d.provider_session_id
FROM payment_provider_data d
WHERE d.payment_id = p.id
  AND p.provider_session_id IS NULL;

CREATE INDEX idx_payments_unprocessed_session
    ON payments (created_at)
    WHERE status = 'UNPROCESSED' AND provider_session_id IS NOT NULL;
