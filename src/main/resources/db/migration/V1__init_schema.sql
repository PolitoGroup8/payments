-- =====================================================
-- OUTBOX & INBOX
-- =====================================================
CREATE TABLE outgoing_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    message_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_outgoing_messages_unpublished
    ON outgoing_messages (created_at)
    WHERE published_at IS NULL;

CREATE TABLE incoming_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    external_message_id UUID NOT NULL,
    message_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_incoming_messages_external_message_id
        UNIQUE (external_message_id)
);

-- =====================================================
-- PAYMENT PROVIDERS
-- =====================================================
CREATE TABLE payment_providers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(50) NOT NULL UNIQUE,
    display_name VARCHAR(100) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
    CONSTRAINT chk_payment_providers_code
        CHECK (code IN ('STRIPE', 'SKRILL'))
);

-- =====================================================
-- PAYMENTS
-- =====================================================
CREATE TABLE payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_id UUID NOT NULL,
    order_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    amount VARCHAR(20) NOT NULL,
    currency CHAR(3) NOT NULL CHECK (currency IN ('EUR', 'USD', 'JPY', 'GBP')),
    status VARCHAR(32) NOT NULL DEFAULT 'UNPROCESSED' CHECK (
        status IN (
                   'UNPROCESSED',
                   'SUCCEEDED',
                   'FAILED',
                   'EXPIRED',
                   'CANCELLED'
            )
        ),
    checkout_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_payments_provider
        FOREIGN KEY (provider_id) REFERENCES payment_providers(id),
    CONSTRAINT chk_payments_amount
        CHECK (amount ~ '^\d+(\.\d+)?$' AND amount::NUMERIC > 0)
    );

CREATE INDEX idx_payments_provider_id
    ON payments (provider_id);

CREATE INDEX idx_payments_order_id
    ON payments (order_id);

CREATE INDEX idx_payments_status_created_at
    ON payments (status, created_at);