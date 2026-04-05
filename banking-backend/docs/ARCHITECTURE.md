# Architecture Documentation

## ภาพรวมระบบ (System Overview)

Banking Backend เป็น RESTful API สร้างด้วย Spring Boot 3.2.5 ออกแบบตาม Layered Architecture

```
┌──────────────────────────────────────────────────────┐
│                    Client (REST)                      │
└──────────────────────┬───────────────────────────────┘
                       │
┌──────────────────────▼───────────────────────────────┐
│              Security Filter Chain                    │
│  ┌─────────────────┐  ┌──────────────────────────┐   │
│  │ RateLimiterFilter│  │ JwtAuthenticationFilter  │   │
│  │   (Redis-backed) │  │   (Bearer token parse)   │   │
│  └─────────────────┘  └──────────────────────────┘   │
└──────────────────────┬───────────────────────────────┘
                       │
┌──────────────────────▼───────────────────────────────┐
│                  Controller Layer                     │
│  AuthController │ AccountController │ TransactionCtrl │
└──────────────────────┬───────────────────────────────┘
                       │
┌──────────────────────▼───────────────────────────────┐
│                   Service Layer                       │
│  AuthService │ AccountService │ TransactionService    │
│  OtpService  │ AuditService                          │
└───────┬──────────────┬───────────────┬───────────────┘
        │              │               │
   ┌────▼────┐   ┌─────▼─────┐   ┌────▼────┐
   │PostgreSQL│   │   Redis   │   │  Kafka  │
   │  (JPA)  │   │(OTP/Rate) │   │(Events) │
   └─────────┘   └───────────┘   └─────────┘
```

## Layer Responsibilities

### Controller Layer
- รับ HTTP request, validate input ด้วย Jakarta Validation
- แปลง Entity → DTO ก่อนส่งกลับ
- จัดการ authorization ด้วย `@PreAuthorize` และ `@AuthenticationPrincipal`

### Service Layer
- Business logic ทั้งหมดอยู่ที่นี่
- Transaction management ด้วย `@Transactional`
- Async operations ด้วย `@Async` (audit logging)

### Repository Layer
- Spring Data JPA repositories
- Custom queries ด้วย `@Query` (JPQL)
- Pessimistic locking ด้วย `@Lock(PESSIMISTIC_WRITE)`

### Security Layer
- Filter chain: RateLimiter → JWT Authentication → Spring Security
- Stateless session (ไม่ใช้ server-side session)
- Method-level security ด้วย `@EnableMethodSecurity`

## Request Flow

### Transfer Flow (ตัวอย่าง)

```
1. Client ส่ง POST /api/transaction/transfer
   │
2. RateLimiterFilter ตรวจ rate limit (Redis)
   │  ├─ เกิน limit → 429 Too Many Requests
   │  └─ ผ่าน → ต่อไป
   │
3. JwtAuthenticationFilter ตรวจ Bearer token
   │  ├─ ไม่มี/ไม่ถูกต้อง → 401 Unauthorized
   │  └─ ถูกต้อง → set SecurityContext
   │
4. TransactionController.transfer()
   │  ├─ Validate request body
   │  └─ เรียก TransactionService.transfer()
   │
5. TransactionService.transfer()
   │  ├─ ตรวจ idempotencyKey (ซ้ำ? → return เดิม)
   │  ├─ Lock accounts ตามลำดับ (ป้องกัน deadlock)
   │  ├─ ตรวจ account status (FROZEN? → 403)
   │  ├─ ตรวจ balance (ไม่พอ? → 422)
   │  ├─ หักเงินต้นทาง + เพิ่มเงินปลายทาง
   │  ├─ บันทึก Transaction record
   │  ├─ ส่ง event ไป Kafka (async)
   │  └─ บันทึก audit log (async)
   │
6. Response → TransactionResponse DTO
```

## Database Schema

```sql
-- Users table
CREATE TABLE users (
    id          UUID PRIMARY KEY,
    username    VARCHAR(255) UNIQUE NOT NULL,
    password    VARCHAR(255) NOT NULL,
    email       VARCHAR(255) UNIQUE,
    role        VARCHAR(50) NOT NULL,  -- CUSTOMER, ADMIN, TELLER
    enabled     BOOLEAN DEFAULT TRUE,
    created_at  TIMESTAMP,
    updated_at  TIMESTAMP
);

-- Accounts table
CREATE TABLE accounts (
    id              UUID PRIMARY KEY,
    account_number  VARCHAR(10) UNIQUE NOT NULL,
    balance         DECIMAL(19,4) NOT NULL DEFAULT 0,
    account_type    VARCHAR(50) NOT NULL,  -- SAVINGS, CURRENT, FIXED_DEPOSIT
    status          VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE, FROZEN, CLOSED
    user_id         UUID NOT NULL REFERENCES users(id),
    created_at      TIMESTAMP
);

-- Transactions table
CREATE TABLE transactions (
    id                UUID PRIMARY KEY,
    from_account_id   UUID REFERENCES accounts(id),
    to_account_id     UUID REFERENCES accounts(id),
    amount            DECIMAL(19,4) NOT NULL,
    type              VARCHAR(50) NOT NULL,  -- TRANSFER, DEPOSIT, WITHDRAWAL
    status            VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    description       TEXT,
    reference_number  VARCHAR(255) UNIQUE NOT NULL,
    idempotency_key   VARCHAR(255) UNIQUE,
    created_at        TIMESTAMP
);
```

## Concurrency & Safety

### Pessimistic Locking
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT a FROM Account a WHERE a.accountNumber = :accountNumber")
Optional<Account> findByAccountNumberForUpdate(String accountNumber);
```
- ใช้ `SELECT ... FOR UPDATE` เพื่อ lock row ระหว่าง transaction
- ป้องกัน race condition เมื่อหลาย request แก้ไข balance พร้อมกัน

### Deadlock Prevention
- เรียง accountNumber จากน้อยไปมากก่อน lock
- ทุก transfer lock ในลำดับเดียวกันเสมอ → ไม่เกิด circular wait

### Idempotency
- Client ส่ง `idempotencyKey` มากับทุก transfer
- ถ้า key ซ้ำกับ COMPLETED transaction → return เดิม
- ถ้า key ซ้ำกับ FAILED transaction → ลบแล้วทำใหม่
- ป้องกัน double-spending จาก network retry

## Kafka Event Architecture

### Transaction Events (`transaction-events`)
ส่งเมื่อ deposit หรือ transfer สำเร็จ

```json
{
  "transactionId": "uuid",
  "type": "TRANSFER",
  "amount": "1000.00",
  "from": "1234567890",
  "to": "0987654321"
}
```

### Audit Log (`audit-log`)
ส่งทุก action ที่สำคัญ (async ผ่าน `@Async`)

```json
{
  "userId": "uuid",
  "action": "TRANSFER",
  "detail": "Transferred 1000 from 1234567890 to 0987654321",
  "timestamp": "2026-03-29T10:30:00"
}
```

Actions ที่ถูก log:
- `REGISTER` — สมัครสมาชิก
- `LOGIN` — เข้าสู่ระบบ
- `ACCOUNT_CREATED` — สร้างบัญชี
- `DEPOSIT` — ฝากเงิน
- `TRANSFER` — โอนเงิน
- `ACCOUNT_FROZEN` — อายัดบัญชี
- `REVERSAL` — ย้อนธุรกรรม
- `REVERSAL_FAILED` — ย้อนธุรกรรมไม่สำเร็จ

## Redis Usage

| Key Pattern | Purpose | TTL |
|-------------|---------|-----|
| `otp:{phone}` | เก็บ OTP 6 หลัก | 300 วินาที (5 นาที) |
| `rate:login:{ip}` | นับจำนวน login request | 60 วินาที |
| `rate:transfer:{ip}` | นับจำนวน transfer request | 60 วินาที |

## Docker Deployment

### Multi-stage Build
```
Stage 1 (build): eclipse-temurin:17-jdk-alpine
  → Maven dependency caching
  → Compile & package

Stage 2 (run): eclipse-temurin:17-jre-alpine
  → Non-root user (appuser)
  → JVM container-aware tuning
  → Production profile
```

### Service Dependencies
```
banking-app ──depends_on──▶ postgres (healthy)
             ──depends_on──▶ redis (healthy)
             ──depends_on──▶ kafka (started)
kafka ────────depends_on──▶ zookeeper
kafka-ui ─────depends_on──▶ kafka
```
