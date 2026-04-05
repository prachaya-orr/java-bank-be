# Banking Backend API

ระบบ Banking Backend สร้างด้วย Spring Boot 3.2.5 รองรับ JWT Authentication, PostgreSQL, Redis และ Apache Kafka

## สถาปัตยกรรม (Architecture)

```
┌─────────────┐     ┌──────────────┐     ┌────────────┐
│   Client     │────▶│  Spring Boot │────▶│ PostgreSQL │
│  (REST API)  │     │   Backend    │     │  (Data)    │
└─────────────┘     └──────┬───────┘     └────────────┘
                           │
                    ┌──────┴───────┐
                    │              │
               ┌────▼────┐  ┌─────▼─────┐
               │  Redis   │  │   Kafka   │
               │(OTP/Rate)│  │  (Events) │
               └──────────┘  └───────────┘
```

## Tech Stack

| Component | Technology | Version |
|-----------|-----------|---------|
| Framework | Spring Boot | 3.2.5 |
| Language | Java | 17 |
| Database | PostgreSQL | 16 |
| Cache | Redis | 7 |
| Message Broker | Apache Kafka | 7.6.0 (Confluent) |
| Auth | JWT (JJWT) | 0.11.5 |
| API Docs | SpringDoc OpenAPI | 2.5.0 |
| Build | Maven | 3.9+ |
| Container | Docker + Docker Compose | - |

## Prerequisites

- Java 17+
- Docker & Docker Compose
- Maven 3.9+ (หรือใช้ `./mvnw` ที่มีมาให้)

## Quick Start

### 1. รันด้วย Docker Compose (แนะนำ)

```bash
# Clone และเข้าไปในโฟลเดอร์
cd banking-backend

# สร้างไฟล์ .env จาก template
cp .env.example .env
# แก้ไขค่าใน .env ตามต้องการ

# รันทุก service พร้อมกัน
docker-compose up -d

# ดู logs
docker-compose logs -f banking-app
```

Services ที่จะถูกสร้าง:

| Service | Port | Description |
|---------|------|-------------|
| banking-app | 8080 | Spring Boot Application |
| postgres | 5432 | PostgreSQL Database |
| redis | 6379 | Redis (OTP + Rate Limiting) |
| kafka | 9092 | Apache Kafka |
| zookeeper | 2181 | Kafka Zookeeper |
| kafka-ui | 8090 | Kafka UI Dashboard |

### 2. รันแบบ Local Development

```bash
# เปิด dependencies ก่อน (PostgreSQL, Redis, Kafka)
docker-compose up -d postgres redis zookeeper kafka

# ตั้งค่า environment variables
export DB_USERNAME=postgres
export DB_PASSWORD=password
export REDIS_HOST=localhost
export KAFKA_SERVERS=localhost:9092
export JWT_SECRET=your-256-bit-secret-key-here-make-it-long-enough

# Build
./mvnw clean compile

# รัน
./mvnw spring-boot:run
```

### 3. รันด้วย Script

```bash
chmod +x run.sh
./run.sh
```

## Default Credentials

เมื่อรันครั้งแรก ระบบจะสร้าง admin user อัตโนมัติ:

| Field | Value |
|-------|-------|
| Username | `admin` |
| Password | `admin123` |
| Role | `ADMIN` |

> ⚠️ เปลี่ยนรหัสผ่านทันทีใน production environment

## Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `DB_HOST` | `localhost` | PostgreSQL host |
| `DB_PORT` | `5432` | PostgreSQL port |
| `DB_NAME` | `bankingdb` | Database name |
| `DB_USERNAME` | `postgres` | Database username |
| `DB_PASSWORD` | `password` | Database password |
| `REDIS_HOST` | `localhost` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `REDIS_PASSWORD` | _(empty)_ | Redis password |
| `KAFKA_SERVERS` | `localhost:9092` | Kafka bootstrap servers |
| `JWT_SECRET` | _(dev default)_ | JWT signing secret (HS256) |
| `SERVER_PORT` | `8080` | Application port |

## API Documentation

Swagger UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)

OpenAPI JSON: [http://localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs)

## API Endpoints

### Authentication (`/api/auth`) — ไม่ต้องใช้ JWT

| Method | Path | Description | Request Body |
|--------|------|-------------|-------------|
| POST | `/api/auth/register` | สมัครสมาชิก | `{ "username", "password", "email" }` |
| POST | `/api/auth/login` | เข้าสู่ระบบ | `{ "username", "password" }` |
| POST | `/api/auth/send-otp` | ส่ง OTP ไปยังเบอร์โทร | `{ "phoneNumber" }` |
| POST | `/api/auth/verify-otp` | ยืนยัน OTP | `{ "phoneNumber", "otp" }` |
| POST | `/api/auth/refresh` | ต่ออายุ token | `{ "refreshToken" }` |

### Account (`/api/account`) — ต้องใช้ JWT

| Method | Path | Description | Request Body |
|--------|------|-------------|-------------|
| GET | `/api/account/my-accounts` | ดูบัญชีทั้งหมดของตัวเอง | - |
| GET | `/api/account/{accountNumber}` | ดูรายละเอียดบัญชี | - |
| POST | `/api/account/create` | สร้างบัญชีใหม่ | `{ "accountType": "SAVINGS\|CURRENT\|FIXED_DEPOSIT" }` |
| POST | `/api/account/{accountNumber}/deposit` | ฝากเงิน | `{ "amount": 1000.00 }` |

### Transaction (`/api/transaction`) — ต้องใช้ JWT

| Method | Path | Description | Request Body |
|--------|------|-------------|-------------|
| POST | `/api/transaction/transfer` | โอนเงิน | `{ "fromAccountNumber", "toAccountNumber", "amount", "description", "idempotencyKey" }` |
| GET | `/api/transaction/history/{accountNumber}` | ประวัติธุรกรรม (paginated) | Query: `?page=0&size=20&sort=createdAt,desc` |
| GET | `/api/transaction/{transactionId}` | ดูรายละเอียดธุรกรรม | - |
| POST | `/api/transaction/reverse/{transactionId}` | ย้อนธุรกรรม (ADMIN เท่านั้น) | - |

## API Usage Examples

### Register + Login

```bash
# สมัครสมาชิก
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username": "john", "password": "secret123", "email": "john@example.com"}'

# เข้าสู่ระบบ
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "john", "password": "secret123"}'

# Response:
# {
#   "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
#   "refreshToken": "eyJhbGciOiJIUzI1NiJ9...",
#   "tokenType": "Bearer",
#   "expiresIn": 86400000
# }
```

### สร้างบัญชีและฝากเงิน

```bash
TOKEN="eyJhbGciOiJIUzI1NiJ9..."

# สร้างบัญชีออมทรัพย์
curl -X POST http://localhost:8080/api/account/create \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"accountType": "SAVINGS"}'

# ฝากเงิน
curl -X POST http://localhost:8080/api/account/1234567890/deposit \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"amount": 5000.00}'
```

### โอนเงิน

```bash
curl -X POST http://localhost:8080/api/transaction/transfer \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "fromAccountNumber": "1234567890",
    "toAccountNumber": "0987654321",
    "amount": 1000.00,
    "description": "ค่าอาหาร",
    "idempotencyKey": "txn-20260329-001"
  }'
```

## Security Features

### JWT Authentication
- Access Token: อายุ 24 ชั่วโมง (86,400,000 ms)
- Refresh Token: อายุ 7 วัน (604,800,000 ms)
- Algorithm: HMAC-SHA256
- Token ส่งผ่าน `Authorization: Bearer <token>` header

### Rate Limiting (Redis-backed)
- Login (`/api/auth/login`): 5 requests / 60 วินาที ต่อ IP
- Transfer (`/api/transaction/transfer`): 10 requests / 60 วินาที ต่อ IP
- เมื่อเกิน limit จะได้ HTTP 429 พร้อม `Retry-After` header
- Fail-open: ถ้า Redis ล่ม จะปล่อย request ผ่าน (ไม่ block)

### OTP (One-Time Password)
- สร้าง OTP 6 หลักแบบ secure (SecureRandom)
- เก็บใน Redis มี TTL 5 นาที (300 วินาที)
- ใช้ได้ครั้งเดียว (ลบหลังยืนยันสำเร็จ)

### Role-Based Access Control
| Role | Permissions |
|------|------------|
| `CUSTOMER` | จัดการบัญชีตัวเอง, โอนเงิน, ดูประวัติ |
| `ADMIN` | ทุกอย่าง + ย้อนธุรกรรม (reverse) |
| `TELLER` | (สำรองไว้สำหรับอนาคต) |

### Password Security
- เข้ารหัสด้วย BCrypt
- ขั้นต่ำ 6 ตัวอักษร

## Transaction Features

### Idempotent Transfers
ทุก transfer ต้องส่ง `idempotencyKey` มาด้วย:
- ถ้า key ซ้ำกับ transaction ที่ COMPLETED แล้ว → return transaction เดิม (ไม่ทำซ้ำ)
- ถ้า key ซ้ำกับ transaction ที่ FAILED → ลบ record เก่าแล้วทำใหม่
- ป้องกัน double-spending จาก network retry

### Deadlock Prevention
- Lock บัญชีตามลำดับ accountNumber (เรียงจากน้อยไปมาก)
- ใช้ `PESSIMISTIC_WRITE` lock ผ่าน `SELECT ... FOR UPDATE`
- ป้องกัน deadlock เมื่อมีหลาย transfer พร้อมกัน

### Transaction Reversal
- เฉพาะ ADMIN เท่านั้น
- ย้อนได้เฉพาะ transaction ที่ COMPLETED
- ตรวจสอบ balance ปลายทางก่อนย้อน
- สร้าง reversal transaction ใหม่เป็นหลักฐาน

## Data Models

### User
| Field | Type | Description |
|-------|------|-------------|
| id | UUID | Primary key |
| username | String | Unique, required |
| password | String | BCrypt encoded |
| email | String | Unique, optional |
| role | Enum | `CUSTOMER`, `ADMIN`, `TELLER` |
| enabled | boolean | Account active flag |
| createdAt | LocalDateTime | Auto-set |
| updatedAt | LocalDateTime | Auto-updated |

### Account
| Field | Type | Description |
|-------|------|-------------|
| id | UUID | Primary key |
| accountNumber | String(10) | Unique, auto-generated |
| balance | BigDecimal(19,4) | Current balance |
| accountType | Enum | `SAVINGS`, `CURRENT`, `FIXED_DEPOSIT` |
| status | Enum | `ACTIVE`, `FROZEN`, `CLOSED` |
| user | User | Owner (ManyToOne) |
| createdAt | LocalDateTime | Auto-set |

### Transaction
| Field | Type | Description |
|-------|------|-------------|
| id | UUID | Primary key |
| fromAccount | Account | Source account |
| toAccount | Account | Destination account |
| amount | BigDecimal(19,4) | Transfer amount |
| type | Enum | `TRANSFER`, `DEPOSIT`, `WITHDRAWAL` |
| status | Enum | `PENDING`, `COMPLETED`, `FAILED`, `REVERSED` |
| description | String | Optional note |
| referenceNumber | String | Unique, auto-generated (16 chars) |
| idempotencyKey | String | Unique, client-provided |
| createdAt | LocalDateTime | Auto-set |

## Kafka Topics

| Topic | Partitions | Description |
|-------|-----------|-------------|
| `transaction-events` | 3 | เหตุการณ์ deposit/transfer (key = accountNumber หรือ referenceNumber) |
| `audit-log` | 3 | Audit log ทุก action (key = userId) |

ดู Kafka messages ผ่าน Kafka UI: [http://localhost:8090](http://localhost:8090)

## Error Handling

ระบบใช้ `GlobalExceptionHandler` จัดการ error ทั้งหมดในรูปแบบเดียวกัน:

```json
{
  "timestamp": "2026-03-29T10:30:00",
  "status": 422,
  "error": "Insufficient Balance",
  "message": "Account does not have enough balance",
  "path": "/api/transaction/transfer"
}
```

| Exception | HTTP Status | Description |
|-----------|------------|-------------|
| `AccountNotFoundException` | 404 | ไม่พบบัญชี |
| `AccountFrozenException` | 403 | บัญชีถูกอายัด |
| `InsufficientBalanceException` | 422 | ยอดเงินไม่พอ |
| `MethodArgumentNotValidException` | 400 | Validation error |
| `AccessDeniedException` | 403 | ไม่มีสิทธิ์เข้าถึง |
| `IllegalArgumentException` | 400 | ข้อมูลไม่ถูกต้อง |
| `Exception` (อื่นๆ) | 500 | Internal server error |

## Testing

```bash
# รัน unit tests ทั้งหมด
./mvnw test

# รัน test เฉพาะ class
./mvnw test -Dtest=TransactionServiceTest

# รัน test พร้อม coverage
./mvnw test jacoco:report
```

Test configuration ใช้:
- H2 in-memory database (แทน PostgreSQL)
- Kafka และ Redis auto-configuration ถูก exclude
- Mockito สำหรับ unit tests
- jqwik สำหรับ property-based testing

## Project Structure

```
banking-backend/
├── docker-compose.yml          # Full stack: app + postgres + redis + kafka
├── Dockerfile                  # Multi-stage build (JDK 17 Alpine)
├── pom.xml                     # Maven dependencies
├── run.sh                      # Quick start script
├── .env.example                # Environment variable template
└── src/
    ├── main/
    │   ├── java/com/bank/
    │   │   ├── BankingApplication.java       # Entry point (@EnableAsync)
    │   │   ├── config/
    │   │   │   ├── DataInitializer.java      # สร้าง admin user ตอนเริ่มต้น
    │   │   │   ├── JwtAuthenticationFilter.java  # JWT filter
    │   │   │   ├── JwtConfig.java            # AuthManager, PasswordEncoder, UserDetailsService
    │   │   │   ├── KafkaConfig.java          # Kafka topics
    │   │   │   ├── RateLimiterFilter.java    # Redis-backed rate limiter
    │   │   │   ├── RedisConfig.java          # Redis template
    │   │   │   ├── SecurityConfig.java       # Spring Security filter chain
    │   │   │   └── SwaggerConfig.java        # OpenAPI 3.0 config
    │   │   ├── controller/
    │   │   │   ├── AuthController.java       # Register, Login, OTP, Refresh
    │   │   │   ├── AccountController.java    # Account CRUD + Deposit
    │   │   │   └── TransactionController.java # Transfer, History, Reverse
    │   │   ├── dto/                          # Request/Response DTOs
    │   │   ├── exception/                    # Custom exceptions + GlobalExceptionHandler
    │   │   ├── model/                        # JPA Entities (User, Account, Transaction)
    │   │   ├── repository/                   # Spring Data JPA Repositories
    │   │   ├── service/                      # Business logic
    │   │   │   ├── AccountService.java       # Account operations
    │   │   │   ├── AuthService.java          # Authentication logic
    │   │   │   ├── AuditService.java         # Async Kafka audit logging
    │   │   │   ├── OtpService.java           # OTP generation/validation (Redis)
    │   │   │   └── TransactionService.java   # Transfer + Reversal logic
    │   │   └── util/
    │   │       ├── AuditLogger.java          # Audit logging facade
    │   │       └── JwtUtil.java              # JWT token utilities
    │   └── resources/
    │       ├── application.yml               # Dev configuration
    │       └── application-prod.yml          # Production configuration
    └── test/
        ├── java/com/bank/
        │   ├── config/
        │   │   └── RateLimiterFilterTest.java
        │   ├── controller/
        │   │   └── AccountControllerTest.java
        │   └── service/
        │       ├── AccountServiceTest.java
        │       └── TransactionServiceTest.java
        └── resources/
            └── application.yml               # Test configuration (H2)
```

## Docker

### Build & Run

```bash
# Build image
docker build -t banking-backend .

# Run with docker-compose
docker-compose up -d

# Stop
docker-compose down

# Stop + ลบ volumes (reset data)
docker-compose down -v
```

### Docker Features
- Multi-stage build (build stage + runtime stage)
- ใช้ Eclipse Temurin JDK 17 Alpine (image เล็ก)
- รันด้วย non-root user (`appuser`)
- JVM tuning: `UseContainerSupport`, `MaxRAMPercentage=75%`
- Health check ผ่าน Spring Actuator (`/actuator/health`)
- Production profile (`spring.profiles.active=prod`)

## Production Deployment

### Checklist
- [ ] เปลี่ยน `JWT_SECRET` เป็นค่าที่ปลอดภัย (อย่างน้อย 256-bit)
- [ ] เปลี่ยน `DB_PASSWORD` เป็นรหัสผ่านที่แข็งแรง
- [ ] ตั้ง `REDIS_PASSWORD`
- [ ] เปลี่ยนรหัสผ่าน admin user
- [ ] ตั้งค่า Kafka replication factor > 1
- [ ] เปิด HTTPS (TLS)
- [ ] ตั้งค่า `ddl-auto: none` (ใช้ migration tool เช่น Flyway)
- [ ] จำกัด Actuator endpoints

### Production Config Highlights
- Connection pool: HikariCP (max 20, min idle 5)
- Actuator: เปิดเฉพาะ `health`, `info`, `metrics`
- Health details: แสดงเฉพาะ authorized users
- Hibernate DDL: `none` (ไม่ auto-create tables)

## License

Internal use only.
