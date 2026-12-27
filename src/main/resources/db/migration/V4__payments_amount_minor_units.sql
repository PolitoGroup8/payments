-- Convert payments.sales_amount from decimal string (e.g. '13.00') to integer minor units
-- (ISO 4217, e.g. 1300 for EUR/USD/GBP, 1300 for JPY with 0 decimal places).
ALTER TABLE payments
    DROP CONSTRAINT chk_payments_amount;

ALTER TABLE payments
    ALTER COLUMN sales_amount TYPE BIGINT
    USING (
        CASE
            WHEN sales_currency = 'JPY' THEN ROUND(sales_amount::NUMERIC)::BIGINT
            ELSE ROUND(sales_amount::NUMERIC * 100)::BIGINT
        END
    );

ALTER TABLE payments
    ADD CONSTRAINT chk_payments_amount
        CHECK (sales_amount > 0);
