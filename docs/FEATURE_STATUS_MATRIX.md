# ORACLE'S PLATE BACKEND — Feature Status Matrix (Integration & Production Readiness)

**Date:** 2026-12-10  
**Backend Branch:** `integration/production-readiness` (merged `origin/main` + `origin/security/p0-remediation`)  
**Android Branch:** `integration/production-readiness` (merged `origin/main` + `origin/security/p0-remediation`)  
**Status Legend (Strict):** `VERIFIED` | `PARTIALLY IMPLEMENTED` | `UI ONLY` | `MOCK` | `BROKEN` | `NOT VERIFIED` | `MISSING`

---

## 1. Security, Database & Build Verification

| Component | Status | Evidence & Notes |
|---|---|---|
| Maven Full Build & Test Suite (`.\mvnw.cmd clean package`) | `VERIFIED` | 42/42 tests passed (`0` failures/errors/skipped), executable jar built (`target/ORACLE-S_PLATE_BACKEND-0.0.1-SNAPSHOT.jar`). |
| PostgreSQL 16 + Flyway Migrations (`V1`–`V8`) | `VERIFIED` | Booted cleanly against empty `postgres:16-alpine` (`FLYWAY_BASELINE_ON_MIGRATE=false`), creating all 37 tables and serving Android E2E apps. |
| Production Startup Config Validator (`ProductionConfigValidator`) | `VERIFIED` | 5/5 unit tests (`ProductionConfigValidatorTest`) + real PG 16 `prod`-profile boot verified fail-fast on missing `JWT_SECRET` and `{"status":"UP"}` when valid env vars supplied. |
| Auth, Refresh Tokens, Account Lifecycle & Rate Limiting | `VERIFIED` | `Phase6AuthLifecycleIntegrationTest` + live 4-app Android E2E login/registration/admin-approval (`users`, `user_roles`, `delivery_profiles`, `restaurants`). |
| Exposed Secrets in Git History | `PARTIALLY IMPLEMENTED` | `HEAD` is clean (removed JWT fallback in `bd496d6`), but historical commits (`5cd158f`, `cf61112`, `35e186e`) contain prior DB/JWT secrets requiring rotation. |

## 2. Core Commerce, Dispatch, Finance & Real-Time

| Component | Status | Evidence & Notes |
|---|---|---|
| Restaurant Onboarding, Menu (`food_items`), Buyer Discovery | `VERIFIED` | Verified via `Phase2*` tests + real Seller/Admin/Buyer UI E2E (`Spice Oracle Bistro`, `Paneer Tikka Masala`). |
| COD Checkout, Idempotency & Order State Machine | `VERIFIED` | Verified via `OP-222726-FDE172` (`AWAITING_SELLER` → `DELIVERED`), 7 `order_status_history` rows, hashed `delivery_otp_hash`, 5 `financial_ledger` rows totaling ₹319.00. |
| Delivery Partner Dispatch (`5km`, `SELECT FOR UPDATE` / Optimistic Lock) & OTP Handoff | `VERIFIED` | Verified via live Delivery app (`OFFER #1` in `delivery_assignments`, OTP `112515` verified, COD ₹319.00 `CAPTURED`). |
| Transactional Outbox (`outbox_events`) & STOMP/Polling Tracking | `VERIFIED` | 8/8 domain events (`ORDER_PLACED`..`ORDER_DELIVERED`) `PUBLISHED` with `retry_count=0` during live E2E. |
| Razorpay Payments / Webhooks / Route / RazorpayX Payouts | `PARTIALLY IMPLEMENTED` | Implemented & covered by `Phase5PaymentsAndFinanceIntegrationTest`; disabled safely when keys are omitted (`Razorpay: OFF`, `Route: OFF`, `RazorpayX: OFF`); live Razorpay keys not tested. |
| Firebase FCM Push (`FcmPushService`) & `NotificationV1Controller` | `PARTIALLY IMPLEMENTED` | Controller exposes `pushDeliveryConfigured`; requires `FIREBASE_SERVICE_ACCOUNT_JSON` + per-flavor Android `google-services.json` clients for live push delivery. |
| Supabase Storage Media Provider | `PARTIALLY IMPLEMENTED` | `local` media mode verified in E2E; `supabase` bucket (`menu-media`) configured in `render.yaml` pending live Render env vars. |
| SMTP Email Dispatch (Verification & Password Reset) | `PARTIALLY IMPLEMENTED` | Token persistence/verification tested in `Phase6AuthLifecycleIntegrationTest`; live SMTP delivery skipped when `APP_MAIL_ENABLED=false`. |
| Legal & Account Deletion HTML Pages (`/legal/*`, `/account-deletion`) | `VERIFIED` | Implemented in `PublicPagesController` and verified in integration tests. |
| Render Cloud Live Health & Custom Domain | `NOT VERIFIED` | `https://oracle-s-plate-backend.onrender.com/actuator/health` timed out (20s); `https://api.oraclesplate.com/actuator/health` unresolved DNS at verification time. |
