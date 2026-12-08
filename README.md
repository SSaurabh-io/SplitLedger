# SplitLedger

**Live Demo:** https://split-ledger-psi.vercel.app  
**Backend Health:** https://splitledger-api-fg2x.onrender.com/api/v1/health

**Double-Entry Group Expense & Debt Settlement Engine** built with Java 21, Spring Boot 3.5, PostgreSQL 16, Flyway, and React/TypeScript.

## Key Engineering Highlights

- **Immutable Double-Entry Accounting (`long` Paise Math):** Stores all monetary amounts in integer paise with deterministic remainder distribution across **Equal**, **Exact**, and **Percentage** splits (`₹100 / 3 -> ₹33.34, ₹33.33, ₹33.33`) and enforces a zero-sum invariant (`SUM(credits) == SUM(debits)`).
- **Immutable Reversals (No Silent Deletes):** Voiding a transaction appends negated `REVERSAL` entries to preserve a tamper-evident audit trail.
- **Stripe-Style Idempotency & Optimistic Locking:** Every expense/settlement supports `Idempotency-Key` with `SHA-256` payload fingerprinting (replaying matching retries safely and rejecting mismatched payloads with `409 Conflict`), paired with JPA `@Version` optimistic locking on groups.
- **Min-Cash-Flow Debt Simplification (`PriorityQueue`):** Collapses multi-party group debts into the minimum number of transfers and generates pre-filled **UPI Deep Links** (`upi://pay?...`).
- **RBAC, Analytics & Audit Export:** Group `ADMIN`/`MEMBER` roles, live Zero-Sum Audit Proof, category spend breakdown, and 1-click CSV ledger export.

## Local Setup

~~~bash
docker compose up -d
cd backend && mvn test && mvn spring-boot:run
cd frontend && npm install && npm run dev
~~~
