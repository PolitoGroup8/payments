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
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_payment_providers_code
        CHECK (code IN ('STRIPE', 'SKRILL'))
);

-- =====================================================
-- PAYMENTS
-- =====================================================
CREATE TABLE payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sales_provider_id UUID NOT NULL,
    sales_order_id UUID NOT NULL,
    sales_customer_id UUID NOT NULL,
    sales_amount VARCHAR(20) NOT NULL,
    sales_currency CHAR(3) NOT NULL CHECK (sales_currency IN ('EUR', 'USD', 'JPY', 'GBP')),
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
        FOREIGN KEY (sales_provider_id) REFERENCES payment_providers(id),
    CONSTRAINT chk_payments_amount
        CHECK (sales_amount ~ '^\d+(\.\d+)?$' AND sales_amount::NUMERIC > 0)
    );

CREATE INDEX idx_payments_provider_id
    ON payments (sales_provider_id);

CREATE INDEX idx_payments_order_id
    ON payments (sales_order_id);

CREATE INDEX idx_payments_status_created_at
    ON payments (status, created_at);

CREATE UNIQUE INDEX uq_payments_one_succeeded_per_order
    ON payments (sales_order_id)
    WHERE status = 'SUCCEEDED';


-- =====================================================
-- PAYMENT PROVIDER DATA
-- =====================================================
CREATE TABLE payment_provider_data (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id UUID NOT NULL,
    provider_payment_id VARCHAR(128) NOT NULL,
    provider_session_id VARCHAR(128) NOT NULL,
    payment_method_type VARCHAR(64),
    failure_code VARCHAR(128),
    failure_message TEXT,
    raw_payload JSONB,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_payment_provider_data_payment
        FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE CASCADE,
    CONSTRAINT uq_payment_provider_data_payment_id
        UNIQUE (payment_id),
    CONSTRAINT uq_payment_provider_data_provider_payment_id
        UNIQUE (provider_payment_id)
);

CREATE INDEX idx_payment_provider_data_session_id
    ON payment_provider_data (provider_session_id);