# SplitLedger — Double-Entry Group Expense & UPI Debt Settlement Engine

**Live App / Installable PWA:** [https://split-ledger-psi.vercel.app](https://split-ledger-psi.vercel.app) *(1-click **Try Live Demo (Goa Trip)** · Installable on Android, iOS & Desktop)*

SplitLedger is a bank-grade group expense ledger and debt-simplification engine built with integer paise double-entry accounting, minimum-cash-flow settlement optimization, Stripe-style idempotency, real-time Server-Sent Events (SSE) sync, and instant NPCI UPI QR / deep-link settlement.

## Architecture

~~~mermaid
flowchart LR
    U["React 19 + TypeScript PWA<br/>Vercel Same-Origin Proxy"] -->|REST + Idempotency-Key| API["Spring Boot 3.5 / Java 21<br/>Render Singapore"]
    API -->|SSE Live Sync| U
    API --> CALC["Integer Paise Engine<br/>EQUAL · EXACT · PERCENTAGE"]
    API --> DEBT["Min-Cash-Flow Simplifier<br/>Max/Min PriorityQueue Heap"]
    API --> IDEM["Idempotency + SHA-256<br/>JPA @Version Optimistic Lock"]
    API --> DB[("PostgreSQL 16 + Flyway<br/>Neon Singapore · ~2 ms RTT")]
    U --> UPI["NPCI upi://pay Deep Link<br/>+ Scannable QR Modal"]
~~~

## Key Engineering Highlights
- **Exact Integer Paise Double-Entry Ledger:** Stores all amounts in integer `long` paise (zero floating-point drift) with a live zero-sum `AuditProof` invariant (`SUM(credits) == SUM(debits)`).
- **Min-Cash-Flow Debt Simplification:** Reduces group settlements using greedy max-creditor / max-debtor `PriorityQueue` heaps (`DebtSimplifier`).
- **Concurrency & Idempotency:** Enforces Stripe-style `Idempotency-Key` + `SHA-256` payload fingerprinting, JPA `@Version` optimistic locking, RBAC (`ADMIN`/`MEMBER`), and immutable `REVERSAL` transactions.
- **Real-Time Multi-Device Sync (SSE):** Post-commit `HandlerInterceptor` broadcasts `ledger-update` events over `SseEmitter` streams so balances and UPI settlement amounts refresh instantly across all group members' devices.
- **Installable Mobile PWA + UPI Settlement:** Generates scannable UPI QR codes and `upi://pay?...` deep links with strict NPCI Indian bank-handle validation (`UpiValidator`), packaged as a Play-Store-ready 1-tap installable PWA.
- **Co-Located Low-Latency Deployment:** Render Singapore backend co-located with Neon `ap-southeast-1` (~2 ms DB latency) + 7-day persistent HTTP-only session cookies + 1-click isolated **Try Live Demo**.

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.5.7, Spring Security (Session + CSRF), Spring Data JPA, PostgreSQL 16, Flyway, JUnit 5 (`6/6` passing unit tests)
- **Frontend:** React 19, TypeScript, Vite 6, PWA (Service Worker + Web Manifest), `qrcode`, Day/Night Fintech UI, CSV export
- **Deployment:** Vercel (frontend + proxy), Render Singapore (Docker backend), Neon Singapore (PostgreSQL)
