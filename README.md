
# Payment Gateway Challenge Solution (Ravi Solat v0.0.1) 

## How to run

**Start the bank simulator:**
```bash
docker-compose up
```

**Start the gateway (runs on port 8090):**
```bash
./gradlew bootRun
```

**Run tests:**
```bash
./gradlew test
```

**Swagger UI:**
```
http://localhost:8090/swagger-ui/index.html
```

---

## API Endpoints

### Process a payment
```
POST /api/payments
Content-Type: application/json

{
  "cardNumber": "2222405343248877",
  "expiryMonth": 3,
  "expiryYear": 2030,
  "currency": "GBP",
  "amount": 1050,
  "cvv": "123"
}
```

### Retrieve a payment
```
GET /api/payments/{id}
```

---

## Design decisions

**Validation in two layers** — `@Valid` annotations on `PostPaymentRequest` handle field-level rules (format, length, numeric). The expiry month+year *combination* check lives in the service layer as `@Valid` cannot perform cross-field date arithmetic.

**`RestTemplate` over `WebClient`** — kept consistent with the provided `ApplicationConfiguration` starter. For a production service I would use `WebClient` with reactive error handling.

**`ConcurrentHashMap` in repository** — changed from the starter's `HashMap` to ensure thread safety under concurrent requests, without introducing a real database dependency.

**Card number masking** — only the last 4 digits of the card number are stored and returned. The full card number is sent to the bank simulator but never persisted, in line with PCI-DSS compliance requirements.

**Bank 503 handling** — when the simulator returns a `503` (card ending in 0), the gateway catches `HttpServerErrorException` and surfaces a meaningful `EventProcessingException`. This prevents raw 500 errors reaching the merchant.

---

## Assumptions

- Supported currencies are **GBP, USD, EUR** — the brief says validate against no more than 3 currency codes.
- Amounts are represented in minor units (e.g. £10.50 = `1050`).
- Payment storage is in-memory only as per the brief — data does not survive a service restart.
- The `Rejected` status is returned with HTTP `400` for any request that fails validation before reaching the bank.
- No authentication or rate limiting has been implemented as it is out of scope for this exercise.

---

## What I would add with more time

- **Idempotency key** on `POST /payments` to safely handle duplicate requests
- **Database persistence** (PostgreSQL) with a proper schema for audit trail
- **Spring Retry / Resilience4j** circuit breaker on the bank simulator call
- **Distributed tracing** with Micrometer and OpenTelemetry
- **Rate limiting** per merchant via API Gateway or a token bucket filter
- **Full card number encryption** at rest if persistence were added