-- =====================================================
-- SEED DATA: PAYMENT PROVIDERS
-- =====================================================
INSERT INTO payment_providers (code, display_name, is_active)
VALUES
    ('STRIPE', 'Stripe Checkout', TRUE),
    ('SKRILL', 'Skrill', TRUE)
    ON CONFLICT (code) DO UPDATE
    SET
        display_name = EXCLUDED.display_name,
    is_active = EXCLUDED.is_active;