# Payments Service --- Database Design

## Running the project

To run the project, **Docker** must be running and the `.env` file must be configured with the required credentials (use `.env.example` as a reference). All commands are run through the **`deploy`** script located in the **`scripts/`** folder: `deploy.bat` on Windows, `deploy.sh` on Linux and macOS. The scripts work from any directory, because they move to the project root on their own.

On Linux and macOS, make the script executable (only once):

```bash
chmod +x scripts/deploy.sh
```

### 1. Local run (Development)

1. Open a terminal (using **IntelliJ IDEA** is recommended) and run the script to start the local infrastructure:

   **Windows:**

   ```bat
   scripts\deploy.bat local
   ```

   **Linux / macOS:**

   ```bash
   ./scripts/deploy.sh local
   ```

   If you do not specify a parameter, the default mode is `local`. This command starts the **PostgreSQL** and **pgAdmin** containers using the variables defined in the `.env` file.

2. Once the script has finished, start the **Spring Boot** application directly from IntelliJ.

3. On startup, **Flyway** automatically applies the database schema and loads an initial batch of test data.

#### pgAdmin configuration

1. Open pgAdmin in your browser (`http://localhost:5050`) and log in with the email and password set in `.env`.

2. Add a new server (*Add New Server*):

- **General -> Name**: choose any name (e.g. `Payments DB`).

- **Connection -> Host name/address**: enter `payments-db` (or `payments-<name of the postgresql container>`).

- **Connection -> Username / Password**: enter the database credentials defined in `.env`.

---

### 2. Production run

Run the script with the `prod` option:

**Windows:**

```bat
scripts\deploy.bat prod
```

**Linux / macOS:**

```bash
./scripts/deploy.sh prod
```

In this mode:

- The image is built with `--build` (the Gradle build runs inside the Dockerfile).

- The local test data (`dev-data`) is **not** loaded.

- **pgAdmin** is neither downloaded nor started.

- The application is available at `http://localhost:8080`.

---

### 3. Stopping the services

To stop the containers and clean up the environment (including the volumes, for both `local` and `prod` modes):

**Windows:**

```bat
scripts\deploy.bat down
```

**Linux / macOS:**

```bash
./scripts/deploy.sh down
```

**Warning:** this command also removes the volumes, so all database data will be lost.

### 4. Running together with other services

To start Payments together with other microservices (for example `payments_rabbitmq` and `sales`), use the setup script of the `configuration` repository, which handles cloning, starting and stopping the combined environments.

## Authentication

| Endpoint | Who can call it |
|---|---|
| `POST /api/payments/payment-complete` | Stripe: no token, the signature of the webhook is checked |
| `POST /api/v1/payments` | Only Sales, with its service token (role `SALES_SERVICE`) |
| Anything else | Nobody |

`401` if the token of Keycloak is missing or not valid (signature, issuer, audience `ticketing-api`,
expiry), `403` if it is not of Sales. Errors are `application/problem+json`.

**A new endpoint is closed until it has a rule in `security/SecurityConfig.kt`.** Add its row to
`SecurityTest` too. Keycloak is in the `authentication` repository, whose README shows how to get a
token.

## 1. Relational schema

The diagram shows the relationships internal to the Payments database. Identifiers such as `sales_order_id` and `sales_customer_id` refer to external domains/microservices and, intentionally, have no foreign keys.

```mermaid
erDiagram
   payment_providers ||--o{ payments : supports
   payments ||--o| payment_provider_data : tracks

   payment_providers {
      UUID id PK
      VARCHAR code UK "STRIPE, SKRILL"
      VARCHAR display_name
      BOOLEAN is_active
      TIMESTAMPTZ created_at
   }

   payments {
      UUID id PK
      UUID sales_provider_id FK
      UUID sales_order_id
      UUID sales_customer_id
      BIGINT sales_amount "ISO 4217 minor units (> 0)"
      CHAR sales_currency "EUR, USD, JPY, GBP"
      VARCHAR status "UNPROCESSED, SUCCEEDED, FAILED, EXPIRED, CANCELLED"
      TEXT checkout_url
      VARCHAR provider_session_id "nullable (e.g. cs_...)"
      VARCHAR correlation_id
      TIMESTAMPTZ created_at
      TIMESTAMPTZ updated_at
   }

   payment_provider_data {
      UUID id PK
      UUID payment_id FK, UK
      VARCHAR provider_payment_id UK "nullable (e.g. pi_...)"
      VARCHAR provider_session_id "e.g. cs_..."
      VARCHAR payment_method_type
      VARCHAR failure_code
      TEXT failure_message
      JSONB raw_payload
      TIMESTAMPTZ processed_at
      TIMESTAMPTZ created_at
      TIMESTAMPTZ updated_at
   }

   incoming_messages {
      UUID id PK
      VARCHAR external_message_id UK "e.g. Stripe evt_..."
      VARCHAR message_type
      JSONB payload
      TIMESTAMPTZ processed_at "nullable (NULL = pending)"
   }

   outgoing_messages {
      UUID id PK
      VARCHAR message_type
      JSONB payload
      TIMESTAMPTZ created_at
      TIMESTAMPTZ published_at "nullable (NULL = pending)"
   }
```

## 2. Tables

### 2.1 `payment_providers`

Catalog of supported payment gateways managed by the domain.

| Column | Type | Meaning | Agreed values |
|---|---|---|---|
| `id` | `UUID` | Internal identifier (PK) | - |
| `code` | `VARCHAR(50)` | Provider domain code, unique | `STRIPE`, `SKRILL` |
| `display_name` | `VARCHAR(100)` | Human-readable provider name | - |
| `is_active` | `BOOLEAN` | Whether the provider is currently enabled | Default `TRUE` |
| `created_at` | `TIMESTAMPTZ` | Creation timestamp | - |

### 2.2 `payments`

Represents a payment request and its lifecycle across external payment providers (such as Stripe). The `id` generated here is the payment identifier that external services (such as Sales) link once confirmation is emitted. A partial unique index (`uq_payments_one_succeeded_per_order`) guarantees at most one `SUCCEEDED` payment per `sales_order_id`.

| Column | Type | Meaning | Agreed states / values |
|---|---|---|---|
| `id` | `UUID` | Payment identifier generated by Payments (PK) | - |
| `sales_provider_id` | `UUID` | FK to `payment_providers.id` | - |
| `sales_order_id` | `UUID` | External order identifier (no foreign key) | - |
| `sales_customer_id` | `UUID` | External customer identifier (no foreign key) | - |
| `sales_amount` | `BIGINT` | Payment amount in ISO 4217 minor units (e.g. `1300` = `13.00 EUR`, `1300` = `1300 JPY`), `> 0` (`V4`) | Converted to decimal string only in wire DTOs (`MoneyDTO`) |
| `sales_currency` | `CHAR(3)` | ISO 4217 currency code | `EUR`, `USD`, `JPY`, `GBP` |
| `status` | `VARCHAR(32)` | Payment processing status | `UNPROCESSED`: checkout URL ready, awaiting final outcome.<br>`SUCCEEDED`: payment confirmed.<br>`FAILED`: payment failed.<br>`EXPIRED`: checkout session expired.<br>`CANCELLED`: payment cancelled. |
| `checkout_url` | `TEXT` | Hosted checkout URL returned by the provider | Nullable until session creation completes |
| `provider_session_id` | `VARCHAR(128)` | Provider checkout session ID (e.g. Stripe `cs_...`) stored at checkout so reconciliation can query Stripe even if a webhook is lost (`V7`) | Nullable until session creation completes |
| `correlation_id` | `VARCHAR(100)` | Request correlation id persisted at checkout (`V3`) so later webhooks, reconciliation and outbox logs share the same trace | Nullable for legacy rows |
| `created_at` | `TIMESTAMPTZ` | Creation timestamp | - |
| `updated_at` | `TIMESTAMPTZ` | Last modification timestamp | - |

### 2.3 `payment_provider_data`

Stores provider-specific outcome data associated 1:1 with a payment (`uq_payment_provider_data_payment_id`). The row is inserted **once** when a final outcome is known (`SUCCEEDED`, `EXPIRED`, or `FAILED`).

| Column | Type | Meaning |
|---|---|---|
| `id` | `UUID` | Internal identifier (PK) |
| `payment_id` | `UUID` | FK to `payments.id` (`ON DELETE CASCADE`), unique |
| `provider_payment_id` | `VARCHAR(128)` | Provider payment ID (e.g. Stripe `pi_...`), unique, **nullable** (`V6`: expired or pre-webhook sessions may not have a PaymentIntent yet; PostgreSQL `UNIQUE` allows multiple `NULL`s) |
| `provider_session_id` | `VARCHAR(128)` | Provider checkout session ID (e.g. Stripe `cs_...`), indexed |
| `payment_method_type` | `VARCHAR(64)` | Payment method used (e.g. `card`), nullable |
| `failure_code` | `VARCHAR(128)` | Provider failure code, nullable |
| `failure_message` | `TEXT` | Provider failure message, nullable |
| `raw_payload` | `JSONB` | Raw verified webhook event or retrieved session JSON, nullable |
| `processed_at` | `TIMESTAMPTZ` | Last processing timestamp |
| `created_at` | `TIMESTAMPTZ` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | Last modification timestamp |

### 2.4 `incoming_messages`

Inbox table for webhook deduplication and crash-safe asynchronous processing.

| Column | Type | Meaning |
|---|---|---|
| `id` | `UUID` | Internal identifier (PK) |
| `external_message_id` | `VARCHAR(128)` | Sender event ID (e.g. Stripe `evt_...`), unique (`V5`); acts as the idempotency key |
| `message_type` | `VARCHAR(100)` | Event type (e.g. `checkout.session.completed`, `checkout.session.expired`) |
| `payload` | `JSONB` | Original verified payload |
| `processed_at` | `TIMESTAMPTZ` | Processing timestamp, **nullable** (`V5`): `NULL` means received and waiting for the async worker (indexed by `idx_incoming_messages_unprocessed`) |

Insertions use `INSERT ... ON CONFLICT (external_message_id) DO NOTHING`, so duplicate webhook deliveries are absorbed without side effects.

### 2.5 `outgoing_messages`

Transactional outbox table for messages to be published to RabbitMQ.

| Column | Type | Meaning |
|---|---|---|
| `id` | `UUID` | Message identifier (PK) |
| `message_type` | `VARCHAR(100)` | Wire message type (e.g. `PAYMENT_SUCCESS`, `PAYMENT_TIMEOUT`) |
| `payload` | `JSONB` | Serialized event DTO (including `correlationId` and decimal string amount in `MoneyDTO`) |
| `created_at` | `TIMESTAMPTZ` | Creation timestamp |
| `published_at` | `TIMESTAMPTZ` | Timestamp of confirmed RabbitMQ publication; `NULL` until published |

## 3. Payment flow

The service follows the distributed payment and webhook pipeline from Lecture 30 (*verify → record → respond 200 → process asynchronously → outbox + reconciliation*):

```mermaid
sequenceDiagram
    actor User
    participant FE as Frontend (Node, TBD)
    participant P as Payments
    participant DB as PostgreSQL
    participant S as Stripe
    participant W as Webhook Worker
    participant REC as Reconciliation Job
    participant O as Outbox Publisher
    participant MQ as RabbitMQ (to Sales)

    User->>FE: Starts checkout
    FE->>P: Requests payment checkout
    P->>DB: Saves payment as UNPROCESSED
    P->>S: Creates Checkout Session (idempotency key, success_url, cancel_url)
    S-->>P: Returns session ID and checkout URL
    P->>DB: Saves checkout URL and Stripe session ID
    P-->>User: Redirects to Stripe Checkout page

    User->>S: Completes or abandons payment
    S-->>FE: Redirects browser to success_url or cancel_url (NOT authoritative)
    FE-->>User: Shows payment status page

    S->>P: Sends signed webhook event (authoritative)
    P->>P: Verifies signature and timestamp
    P->>DB: Records event in inbox (ignoring duplicates)
    P-->>S: Responds 200 OK immediately

    loop Periodically (inbox worker)
        W->>DB: Fetches unprocessed webhook events
        W->>DB: Updates payment status (SUCCEEDED or EXPIRED)
        W->>DB: Inserts provider details with Stripe outcome
        W->>DB: Enqueues outcome event in outbox
        W->>DB: Marks webhook event as processed
    end

    loop Periodically (reconciliation)
        REC->>DB: Finds stale UNPROCESSED payments
        REC->>S: Checks authoritative session status on Stripe
        REC->>DB: Applies completed or expired outcome idempotently
    end

    loop Periodically (outbox publisher)
        O->>DB: Fetches unpublished outbox events
        O->>MQ: Publishes event and waits for broker confirmation
        O->>DB: Marks event as published
    end
```

### Happy path — database state step by step

Example payment of **25.00 EUR** (`payment_id = p-001`, `order_id = o-100`).

#### Step 1a — Payment created (before calling Stripe)

Payments inserts the row as `UNPROCESSED` (in ISO 4217 minor units) to obtain `payment_id` (used as Stripe's idempotency key and `client_reference_id`) and ensure a local record exists before the external network call.

**`payments`**

| id | sales_order_id | sales_amount | sales_currency | status | checkout_url | provider_session_id | correlation_id |
|---|---|---:|---|---|---|---|---|
| `p-001` | `o-100` | `2500` | `EUR` | **`UNPROCESSED`** | **`NULL`** | **`NULL`** | `corr-checkout-1` |

`payment_provider_data`: *(empty)* · `incoming_messages`: *(empty)* · `outgoing_messages`: *(empty)*

---

#### Step 1b — Stripe Checkout Session created

Once Stripe responds, Payments updates the same row with `checkout_url` and `provider_session_id` (so reconciliation can query Stripe even if a webhook is lost). `payment_provider_data` stays empty until a final outcome arrives.

**`payments`**

| id | sales_order_id | sales_amount | sales_currency | status | checkout_url | provider_session_id | correlation_id |
|---|---|---:|---|---|---|---|---|
| `p-001` | `o-100` | `2500` | `EUR` | `UNPROCESSED` | **`https://checkout.stripe.com/...`** | **`cs_test_...`** | `corr-checkout-1` |

`payment_provider_data`: *(empty)* · `incoming_messages`: *(empty)* · `outgoing_messages`: *(empty)*

---

#### Step 2 — Stripe webhook received (`200 OK` returned immediately)

Stripe sends `checkout.session.completed`. Payments verifies the signature and timestamp, inserts the event into `incoming_messages` with `processed_at = NULL`, and replies `200 OK` without doing business work yet.

**`incoming_messages`**

| id | external_message_id | message_type | payload | processed_at |
|---|---|---|---|---|
| `im-1` | `evt_3Q...` | `checkout.session.completed` | `{ "id": "evt_3Q...", ... }` | **`NULL`** |

`payments`: unchanged (`UNPROCESSED`) · `payment_provider_data`: unchanged · `outgoing_messages`: *(empty)*

---

#### Step 3 — Inbox worker processes the event (single transaction)

`StripeWebhookProcessorService` picks up the row with `processed_at IS NULL` and atomically updates the payment, inserts `payment_provider_data`, enqueues the outbox event, and marks the webhook processed.

**`payments`**

| id | sales_order_id | sales_amount | sales_currency | status | checkout_url | provider_session_id | correlation_id |
|---|---|---:|---|---|---|---|---|
| `p-001` | `o-100` | `2500` | `EUR` | **`SUCCEEDED`** | `https://checkout.stripe.com/...` | `cs_test_...` | `corr-checkout-1` |

**`payment_provider_data`**

| payment_id | provider_payment_id | provider_session_id | payment_method_type | raw_payload |
|---|---|---|---|---|
| `p-001` | **`pi_3Q...`** | `cs_test_...` | **`card`** | `{ "id": "evt_3Q...", ... }` |

**`incoming_messages`**

| id | external_message_id | message_type | processed_at |
|---|---|---|---|
| `im-1` | `evt_3Q...` | `checkout.session.completed` | **`2026-12-27T10:40:01Z`** |

**`outgoing_messages`**

| id | message_type | payload | published_at |
|---|---|---|---|
| `om-1` | **`PAYMENT_SUCCESS`** | `{ "correlationId": "corr-checkout-1", "payload": { "amount": { "amount": "25.00", "currency": "EUR" }, "orderId": "o-100", "paymentId": "p-001" } }` | **`NULL`** |

---

#### Step 4 — Outbox publisher notifies Sales via RabbitMQ

`OutboxPublisherService` picks up the unpublished row, sends it to RabbitMQ, waits for broker confirmation, and sets `published_at`.

**`outgoing_messages`**

| id | message_type | payload | published_at |
|---|---|---|---|
| `om-1` | `PAYMENT_SUCCESS` | `{ "correlationId": "corr-checkout-1", "payload": { "amount": { "amount": "25.00", "currency": "EUR" }, "orderId": "o-100", "paymentId": "p-001" } }` | **`2026-12-27T10:40:02Z`** |

All other tables remain in their final state.