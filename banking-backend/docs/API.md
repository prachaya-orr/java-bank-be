# Banking API Reference

เอกสาร API ฉบับเต็มสำหรับ Banking Backend  
Swagger UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)

---

## Authentication

Base URL: `/api/auth`  
ไม่ต้องใช้ JWT Token

### POST `/api/auth/register`

สมัครสมาชิกใหม่ (role = CUSTOMER)

**Request Body:**
```json
{
  "username": "john",
  "password": "secret123",
  "email": "john@example.com"
}
```

| Field | Type | Required | Validation |
|-------|------|----------|------------|
| username | string | ✅ | 3-50 ตัวอักษร, unique |
| password | string | ✅ | ขั้นต่ำ 6 ตัวอักษร |
| email | string | ❌ | ต้องเป็น email format, unique |

**Response 200:**
```json
{
  "message": "User registered successfully",
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "username": "john"
}
```

**Errors:**
- `400` — Username/email ซ้ำ หรือ validation error

---

### POST `/api/auth/login`

เข้าสู่ระบบ รับ JWT access token + refresh token

**Request Body:**
```json
{
  "username": "john",
  "password": "secret123"
}
```

**Response 200:**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 86400000
}
```

**Errors:**
- `401` — Invalid credentials
- `429` — Rate limit exceeded (5 req/min per IP)

---

### POST `/api/auth/send-otp`

ส่ง OTP 6 หลักไปยังเบอร์โทรศัพท์ (เก็บใน Redis, TTL 5 นาที)

**Request Body:**
```json
{
  "phoneNumber": "+66812345678"
}
```

**Response 200:**
```json
{
  "message": "OTP sent"
}
```

> 📝 ใน production ต้อง integrate กับ SMS gateway

---

### POST `/api/auth/verify-otp`

ยืนยัน OTP

**Request Body:**
```json
{
  "phoneNumber": "+66812345678",
  "otp": "123456"
}
```

**Response 200:**
```json
{
  "valid": true
}
```

---

### POST `/api/auth/refresh`

ต่ออายุ token ด้วย refresh token

**Request Body:**
```json
{
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

**Response 200:**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...(new)",
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9...(new)",
  "tokenType": "Bearer",
  "expiresIn": 86400000
}
```

**Errors:**
- `400` — Invalid refresh token

---

## Account Management

Base URL: `/api/account`  
🔒 ต้องใช้ JWT Token: `Authorization: Bearer <token>`

### GET `/api/account/my-accounts`

ดูบัญชีทั้งหมดของ user ที่ login อยู่

**Response 200:**
```json
[
  {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "accountNumber": "1234567890",
    "balance": 5000.0000,
    "accountType": "SAVINGS",
    "status": "ACTIVE",
    "createdAt": "2026-03-29T10:00:00"
  }
]
```

---

### GET `/api/account/{accountNumber}`

ดูรายละเอียดบัญชีตามเลขบัญชี

**Path Parameters:**
| Parameter | Type | Description |
|-----------|------|-------------|
| accountNumber | string | เลขบัญชี 10 หลัก |

**Response 200:** AccountResponse object

**Errors:**
- `404` — ไม่พบบัญชี

---

### POST `/api/account/create`

สร้างบัญชีใหม่

**Request Body:**
```json
{
  "accountType": "SAVINGS"
}
```

| Value | Description |
|-------|-------------|
| `SAVINGS` | บัญชีออมทรัพย์ |
| `CURRENT` | บัญชีกระแสรายวัน |
| `FIXED_DEPOSIT` | บัญชีฝากประจำ |

**Response 200:** AccountResponse object พร้อมเลขบัญชีที่สร้างใหม่

---

### POST `/api/account/{accountNumber}/deposit`

ฝากเงินเข้าบัญชี

**Request Body:**
```json
{
  "amount": 5000.00
}
```

| Field | Type | Required | Validation |
|-------|------|----------|------------|
| amount | BigDecimal | ✅ | ต้อง > 0.01 |

**Response 200:** AccountResponse object พร้อม balance ใหม่

**Errors:**
- `400` — จำนวนเงินไม่ถูกต้อง
- `403` — บัญชีถูกอายัด (FROZEN)
- `404` — ไม่พบบัญชี

---

## Transactions

Base URL: `/api/transaction`  
🔒 ต้องใช้ JWT Token: `Authorization: Bearer <token>`

### POST `/api/transaction/transfer`

โอนเงินระหว่างบัญชี

**Request Body:**
```json
{
  "fromAccountNumber": "1234567890",
  "toAccountNumber": "0987654321",
  "amount": 1000.00,
  "description": "ค่าอาหาร",
  "idempotencyKey": "txn-20260329-001"
}
```

| Field | Type | Required | Validation |
|-------|------|----------|------------|
| fromAccountNumber | string | ✅ | ต้องไม่ว่าง |
| toAccountNumber | string | ✅ | ต้องไม่ว่าง, ต้องไม่เหมือน from |
| amount | BigDecimal | ✅ | ต้อง > 0.01 |
| description | string | ❌ | หมายเหตุ |
| idempotencyKey | string | ✅ | ไม่เกิน 64 ตัวอักษร, unique per transfer |

**Response 200:**
```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "fromAccountNumber": "1234567890",
  "toAccountNumber": "0987654321",
  "amount": 1000.00,
  "type": "TRANSFER",
  "status": "COMPLETED",
  "description": "ค่าอาหาร",
  "referenceNumber": "A1B2C3D4E5F6G7H8",
  "createdAt": "2026-03-29T10:30:00"
}
```

**Idempotency Behavior:**
- ส่ง `idempotencyKey` เดิมซ้ำ → ได้ transaction เดิมกลับมา (ไม่โอนซ้ำ)
- ถ้า transaction เดิม FAILED → ลบแล้วทำใหม่

**Errors:**
- `400` — โอนไปบัญชีเดียวกัน, validation error
- `403` — บัญชีต้นทาง/ปลายทางถูกอายัด
- `404` — ไม่พบบัญชี
- `422` — ยอดเงินไม่เพียงพอ
- `429` — Rate limit exceeded (10 req/min per IP)

---

### GET `/api/transaction/history/{accountNumber}`

ดูประวัติธุรกรรมของบัญชี (paginated)

**Path Parameters:**
| Parameter | Type | Description |
|-----------|------|-------------|
| accountNumber | string | เลขบัญชี |

**Query Parameters:**
| Parameter | Default | Description |
|-----------|---------|-------------|
| page | 0 | หน้าที่ (เริ่มจาก 0) |
| size | 20 | จำนวนรายการต่อหน้า |
| sort | createdAt,desc | เรียงตามฟิลด์ |

**Response 200:** Page\<TransactionResponse\>

**Access Control:**
- CUSTOMER: ดูได้เฉพาะบัญชีตัวเอง
- ADMIN: ดูได้ทุกบัญชี

**Errors:**
- `403` — ไม่ใช่เจ้าของบัญชี (CUSTOMER)

---

### GET `/api/transaction/{transactionId}`

ดูรายละเอียดธุรกรรมตาม ID

**Response 200:** TransactionResponse object

**Errors:**
- `400` — ไม่พบธุรกรรม

---

### POST `/api/transaction/reverse/{transactionId}`

ย้อนธุรกรรม (ADMIN เท่านั้น)

**Path Parameters:**
| Parameter | Type | Description |
|-----------|------|-------------|
| transactionId | UUID | ID ของธุรกรรมที่ต้องการย้อน |

**Response 200:** TransactionResponse ของ reversal transaction ใหม่

**Business Rules:**
- ย้อนได้เฉพาะ transaction ที่ COMPLETED
- ตรวจสอบว่าบัญชีปลายทางมี balance เพียงพอ
- สร้าง reversal transaction ใหม่เป็นหลักฐาน
- Transaction เดิมเปลี่ยนสถานะเป็น REVERSED

**Errors:**
- `400` — ไม่พบธุรกรรม, ย้อนแล้ว, หรือยังไม่ completed
- `403` — ไม่ใช่ ADMIN
- `422` — ยอดเงินในบัญชีปลายทางไม่พอสำหรับย้อน
