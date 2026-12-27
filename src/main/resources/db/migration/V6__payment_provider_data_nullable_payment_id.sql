-- Allow provider_payment_id to be NULL because expired Stripe Checkout Sessions
-- (and pre-webhook sessions) may not have a PaymentIntent id yet.
-- PostgreSQL UNIQUE constraint permits multiple NULL values.
ALTER TABLE payment_provider_data
    ALTER COLUMN provider_payment_id DROP NOT NULL;
