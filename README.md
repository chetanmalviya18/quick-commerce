# QuickCommerce — Microservices Backend

![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square&logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-brightgreen?style=flat-square&logo=springboot)
![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2025.0.3-6DB33F?style=flat-square&logo=spring)
![Apache Kafka](https://img.shields.io/badge/Apache%20Kafka-4.x-231F20?style=flat-square&logo=apachekafka)
![Redis](https://img.shields.io/badge/Redis-8-DC382D?style=flat-square&logo=redis)
![MySQL](https://img.shields.io/badge/MySQL-8.4-4479A1?style=flat-square&logo=mysql)
![Tests](https://img.shields.io/badge/Automated%20Tests-239%20Tests%20%7C%2050%20Classes-blue?style=flat-square)

A distributed, fault-tolerant **quick-commerce backend** engineered with **Spring Boot**, **Spring Cloud**, **Redis (Lua)**, **MySQL (Flyway)**, **Apache Kafka**, and the **Razorpay SDK**.

Built to solve real distributed-systems challenges in high-concurrency commerce: **preventing overselling under simultaneous checkouts**, **guaranteeing exact-once order & payment creation**, **eliminating dual-write data loss via the Transactional Outbox pattern**, and **enforcing zero-trust RS256 authentication across service boundaries**.

---

## Core Engineering Highlights

| Challenge | Solution Implemented | Verified Guarantee |
|---|---|---|
| **Race-condition overselling** | **Atomic Redis Lua script** (`scripts/reserve.lua`) checks & decrements multi-SKU stock in a single round-trip, backed by MySQL reservation rows | **0 oversells** across simultaneous checkouts; stock rolls back automatically on failure |
| **Abandoned checkouts locking stock** | **10-minute reservation TTL** with **30s background sweepers** in both `inventory-service` and `order-service` | Unpaid `STOCK_RESERVED` orders auto-cancel (`PAYMENT_TIMEOUT`) & restore stock |
| **Duplicate orders on retries / double-clicks** | `Idempotency-Key` + **SHA-256 request-hash validation** + DB unique constraint (`uk_orders_user_key`) | Exact retries return `200`, payload mismatches return `422`, **5 concurrent requests → 1 order** |
| **Duplicate payment charges** | Order-scoped **1:1 natural idempotency** (`uk_payments_order`) with `saveAndFlush` race-winner recovery | Repeat calls reuse the same Razorpay order ID without calling Razorpay twice |
| **DB vs. Kafka dual-write inconsistency** | **Transactional Outbox** (`outbox_events` saved inside `Propagation.MANDATORY` tx) + scheduled Kafka publisher (`acks=all`) | **0 lost events** across Kafka broker restarts; strict ordering preserved on retries |
| **Service-to-service trust & tampering** | **RS256 JWTs** via `/.well-known/jwks.json`, dedicated `ROLE_SERVICE` token for inventory calls, and **Feign JWT relay** for payments | Customers cannot pay for another user's order or tamper with `totalPaise` |
| **Cascading downstream failures** | Bounded OpenFeign timeouts (`2s`–`5s` connect, `5s`–`10s` read) and isolated error mapping (`502` / `503`) | Fails fast in **< 2s** when Inventory/Razorpay fails without corrupting DB or cart state |

---

## System Architecture

```mermaid
flowchart LR
    Client["Client / Frontend"] --> GW["API Gateway (:8080)<br/>Routing • CORS • JWT Filter"]

    GW --> US["user-service (:8081)<br/>RS256 Auth • Refresh Rotation • JWKS"]
    GW --> IS["inventory-service (:8082)<br/>Catalog • Lua Stock • Reservations"]
    GW --> OS["order-service (:8083)<br/>Redis Cart • Idempotent Checkout"]
    GW --> PS["payment-service (:8084)<br/>Razorpay SDK • Outbox Publisher"]

    OS -- "OpenFeign (Service JWT)" --> IS
    PS -- "OpenFeign (Customer JWT Relay)" --> OS
    PS -- "HTTPS" --> RZP["Razorpay Orders API"]

    US --> MySQLU[("MySQL<br/>quickcommerce_user_db")]
    IS --> MySQLI[("MySQL<br/>quickcommerce_inventory_db")]
    IS --> Redis[("Redis (:6379)<br/>Stock Counters & Carts")]
    OS --> MySQLO[("MySQL<br/>quickcommerce_order_db")]
    OS --> Redis
    PS --> MySQLP[("MySQL<br/>quickcommerce_payment_db")]
    PS -- "1s Poller • 50/batch • acks=all" --> Kafka["Apache Kafka (:9092)<br/>payment-confirmed • payment-failed"]

    CFG["config-server (:8888)"] -. "Centralized Config" .- US & IS & OS & PS & GW
    EUR["eureka-server (:8761)"] -. "Service Discovery" .- US & IS & OS & PS & GW
```

### Checkout → Payment Flow
1. **Cart & Pricing:** Customer updates items in a **Redis-backed cart** (`order-service`). At checkout, `order-service` fetches trusted product prices from `inventory-service` using an internal `ROLE_SERVICE` JWT.
2. **Idempotent Order & Atomic Stock Lock:** `order-service` hashes the payload (`SHA-256`), inserts the order under `(user_id, idempotency_key)`, and invokes `inventory-service`, which runs `reserve.lua` in Redis + persists a **10-minute** `HELD` reservation in MySQL, then clears the cart.
3. **Payment Creation (`Razorpay`):** `payment-service` relays the customer's JWT via OpenFeign to `order-service` to verify ownership, state (`STOCK_RESERVED` / `PAYMENT_PENDING`), and server-side `totalPaise`, then creates a single Razorpay order (`orderId` unique constraint).
4. **Reliable Event Publishing:** Payment state changes enqueue rows into `outbox_events` inside the **same MySQL transaction** (`Propagation.MANDATORY`); `OutboxPublisher` streams them to Kafka topics (`payment-confirmed`, `payment-failed`).

---

## Microservices Breakdown

| Service | Port | Data Store | Key Responsibilities |
|---|---:|---|---|
| **`api-gateway`** | `8080` | — | Unified entry point via Eureka (`lb://`), CORS, stateless OAuth2 JWT validation |
| **`user-service`** | `8081` | MySQL (`quickcommerce_user_db`) | Registration, BCrypt auth, RS256 access tokens, refresh token rotation, `/.well-known/jwks.json` |
| **`inventory-service`** | `8082` | MySQL (`quickcommerce_inventory_db`), Redis | Admin stock management, Redis Lua atomic stock reservation, 10m hold & 30s expiry sweeper |
| **`order-service`** | `8083` | MySQL (`quickcommerce_order_db`), Redis | Cart management, SHA-256 idempotent checkout, cancellation + stock release, timeout sweeper |
| **`payment-service`** | `8084` | MySQL (`quickcommerce_payment_db`), Kafka | Razorpay Java SDK integration, 1:1 order payment idempotency, Transactional Outbox publisher |
| **`config-server`** | `8888` | Git / Native `config-repo/` | Externalized YAML configuration across all services |
| **`eureka-server`** | `8761` | — | Dynamic service registration and discovery |

---

## Testing & Verified Fault-Tolerance

The workspace contains **50 test classes (239 `@Test` methods)** covering domain unit tests, `@WebMvcTest` security/validation slices, `@DataJpaTest` constraint checks, and `@SpringBootTest` Flyway + H2 (`MODE=MySQL`) integration suites.

In addition to automated tests, key distributed failure modes were verified end-to-end against live MySQL, Redis, Kafka, and Razorpay test mode:
- **Concurrent Race Condition:** 5 parallel checkout requests with the same `Idempotency-Key` produced **exactly 1 order** and decremented stock by **exactly 1**.
- **Kafka Outage Resilience:** Stopping Kafka left new `outbox_events` in `PENDING` while incrementing `attempts`; restarting Kafka automatically flushed them to `SENT`.
- **Downstream Failure Isolation:** Stopping `inventory-service` returned `503` in **~1.35s** with `0` persisted orders and cart intact; invalid Razorpay credentials returned `502` with `0` persisted payments.
- **Timeout Sweeper:** Unpaid `STOCK_RESERVED` orders expired cleanly to `CANCELLED` (`PAYMENT_TIMEOUT`), transitioning reservations to `EXPIRED` and restoring stock.

<details>
<summary><strong>Run Tests per Module</strong></summary>

```bash
cd user-service && ./mvnw -q test
cd inventory-service && ./mvnw -q test
cd order-service && ./mvnw -q test
cd payment-service && ./mvnw -q test
cd api-gateway && ./mvnw -q test
cd config-server && ./mvnw -q test
cd eureka-server && ./mvnw -q test
```

</details>

---

## Local Setup & Quick Start

### 1. Prerequisites
- **Java 21**
- **Docker & Docker Compose** (Redis 8 & Apache Kafka 4.x)
- **MySQL 8.4** running on `localhost:3306`

### 2. Start Redis & Kafka
```bash
docker compose up -d
```

### 3. Configure Secrets (`.env`)
Create a `.env` file in the repository root (already ignored by `.gitignore`):
```env
RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxxx
RAZORPAY_KEY_SECRET=xxxxxxxxxxxxxxxxxxxxxxxx
RAZORPAY_WEBHOOK_SECRET=your_webhook_secret
```
*(Database connection defaults live in `config-repo/` and can be overridden via `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`.)*

### 4. Boot Services in Order
```bash
# Infrastructure
cd config-server && ./mvnw -q spring-boot:run
cd eureka-server && ./mvnw -q spring-boot:run

# Domain Services
cd user-service && ./mvnw -q spring-boot:run
cd inventory-service && ./mvnw -q spring-boot:run
cd order-service && ./mvnw -q spring-boot:run
cd payment-service && set -a && source ../.env && set +a && ./mvnw -q spring-boot:run

# Edge Gateway
cd api-gateway && ./mvnw -q spring-boot:run
```

---

## API Reference (Gateway `:8080`)

<details>
<summary><strong>View All Endpoints by Service</strong></summary>

### Auth & Users (`user-service`)
| Method | Path | Access | Description |
|---|---|---|---|
| `POST` | `/api/v1/auth` | Public | Register a customer account |
| `POST` | `/api/v1/auth/login` | Public | Authenticate & issue RS256 access + refresh tokens |
| `POST` | `/api/v1/auth/refresh` | Public | Rotate refresh token |
| `POST` | `/api/v1/auth/logout` | Public | Revoke refresh token |
| `GET` | `/api/v1/users/me` | Authenticated | Fetch current user profile |
| `GET` | `/.well-known/jwks.json` (`:8081`) | Public | Public RSA key set for JWT verification |

### Products & Reservations (`inventory-service`)
| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/api/v1/products` | Public | List products with real-time available stock |
| `GET` | `/api/v1/products/{id}` | Public | Get product details |
| `POST` | `/api/v1/products` | `ADMIN` | Create a new product |
| `PUT` | `/api/v1/products/{id}/stock` | `ADMIN` | Set product stock quantity |
| `POST` | `/api/v1/reservations` | `ADMIN` / `SERVICE` | Atomically reserve stock for an order |
| `GET` | `/api/v1/reservations/{orderId}` | `ADMIN` / `SERVICE` | Get reservation status |
| `POST` | `/api/v1/reservations/{orderId}/confirm` | `ADMIN` / `SERVICE` | Confirm reservation |
| `POST` | `/api/v1/reservations/{orderId}/release` | `ADMIN` / `SERVICE` | Release held reservation & restore stock |

### Cart & Orders (`order-service`)
| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/api/v1/cart` | `CUSTOMER` | Fetch current cart |
| `PUT` | `/api/v1/cart/items` | `CUSTOMER` | Add, update, or remove a cart item |
| `DELETE` | `/api/v1/cart` | `CUSTOMER` | Clear cart |
| `POST` | `/api/v1/orders/checkout` | `CUSTOMER` | Idempotent checkout (`Idempotency-Key` header required) |
| `GET` | `/api/v1/orders` | `CUSTOMER` | List customer's orders |
| `GET` | `/api/v1/orders/{orderId}` | `CUSTOMER` (owner) / `ADMIN` | Fetch order details |
| `POST` | `/api/v1/orders/{orderId}/cancel` | `CUSTOMER` (owner) | Cancel order & release stock |

### Payments (`payment-service`)
| Method | Path | Access | Description |
|---|---|---|---|
| `POST` | `/api/v1/payments` | `CUSTOMER` (owner) | Create or retrieve Razorpay checkout order for an order |
| `GET` | `/api/v1/payments/order/{orderId}` | `CUSTOMER` (owner) / `ADMIN` | Fetch payment status for an order |

</details>
