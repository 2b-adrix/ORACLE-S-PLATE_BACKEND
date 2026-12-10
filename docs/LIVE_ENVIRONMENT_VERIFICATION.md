# THE ORACLE'S PLATE — Live Render & Supabase Verification Report

**Date:** 2026-12-10  
**Backend Integration Branch:** `integration/production-readiness` (`1fc30d9`)  
**Live Render Deployed Branch (Observed):** `origin/main` (`35e186e`)  
**Live Render URL Probed:** `https://oracle-s-plate-backend.onrender.com`  

---

## 1. Infrastructure Status Matrix

| Component | Status | Evidence & Notes |
|---|---|---|
| Live Render Web Service (`https://oracle-s-plate-backend.onrender.com`) | `MISCONFIGURED` | Reachable over HTTPS (`CN=onrender.com`, Google Trust Services `2026-11-20`..`2027-02-18`), returning `200 OK` on `/actuator/health`, `/api/v1/cities/active`, `/api/v1/restaurants`, `/api/menu`. Currently running **`origin/main` (`35e186e`)** on the **Free plan** (`90.8s–110.7s+` cold starts). |
| Supabase PostgreSQL Connection on Live Render | `MISCONFIGURED` | `city-chittorgarh` `createdAt` reset from `2026-12-09T21:27:20.194935Z` to `2026-12-09T21:51:40.812623Z` across a ~15m spin-down, proving `origin/main` fell back to `jdbc:h2:mem:devdb` (`SPRING_DATASOURCE_URL` not wired to Supabase PostgreSQL on the live Render instance). |
| Security & Auth Lifecycle (`V8`, `PublicPagesController`, `ProductionConfigValidator`, `RateLimitInterceptor`) | `NOT DEPLOYED` | `/legal/privacy-policy`, `/account-deletion`, and `/api/v1/payments/config` return `401 Unauthorized` on live Render because `integration/production-readiness` (`1fc30d9`) is not deployed there yet. |
| Supabase Storage (`menu-media`), Razorpay, FCM, SMTP | `NOT VERIFIED` | Code implemented on `integration/production-readiness`; cannot be verified live until `integration/production-readiness` is deployed to a staging Render service with isolated Supabase DB/Storage and service env vars. |
| Custom Domain (`api.oraclesplate.com`) | `MISCONFIGURED` | DNS lookup fails (`DNS name does not exist`). |

---

## 2. Read-Only Live Probe Evidence

Saved in [`docs/evidence/live-staging/render-readonly-probe.txt`](file:///C:/Users/vadit/OneDrive/Desktop/ORACLE-S_PLATE_BACKEND/docs/evidence/live-staging/render-readonly-probe.txt).

- **Session 1 (`2026-12-09T21:27Z`):**
  - `GET /actuator/health` -> `200 OK` (`92,142 ms` cold start, `680 ms` warm)
  - `GET /api/v1/cities/active` -> `200 OK` (`1,332 ms`), `city-chittorgarh` `createdAt=2026-12-09T21:27:20.194935Z`
  - `GET /api/v1/restaurants` -> `200 OK` (`772 ms`), `[]`
  - `GET /api/menu` -> `200 OK` (`602 ms`), `[]`
  - `GET /legal/privacy-policy` -> `401 Unauthorized`
- **Session 2 (`2026-12-09T21:51Z`, post spin-down):**
  - `GET /actuator/health` -> Timeout (`>110,696 ms` during cold boot)
  - `GET /api/v1/cities/active` -> `200 OK` (`90,830 ms`), `city-chittorgarh` `createdAt=2026-12-09T21:51:40.812623Z`
  - `GET /api/v1/payments/config`, `GET /legal/privacy-policy`, `GET /account-deletion` -> `401 Unauthorized`

---

## 3. Required Render & Supabase Actions Before Live E2E

1. Create or switch a **staging** Render Web Service (`plan: starter` recommended) to deploy branch **`integration/production-readiness`** (`1fc30d9`).
2. Wire Render env vars per [`render.yaml`](file:///C:/Users/vadit/OneDrive/Desktop/ORACLE-S_PLATE_BACKEND/render.yaml):
   - `SPRING_PROFILES_ACTIVE=prod`
   - `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` pointing to an **isolated staging Supabase PostgreSQL** database (never run E2E test writes against production).
   - `JWT_SECRET` (new rotated 32+ byte secret)
   - `CORS_ALLOWED_ORIGINS` (explicit HTTPS origins; `*` is rejected by `ProductionConfigValidator`)
   - `APP_MEDIA_PROVIDER=supabase`, `APP_MEDIA_SUPABASE_URL`, `APP_MEDIA_SUPABASE_SERVICE_ROLE_KEY`, `APP_MEDIA_SUPABASE_BUCKET=menu-media`
3. Confirm the `menu-media` bucket exists in the staging Supabase Storage project, then re-run read-only health/legal checks followed by live staging E2E verification.
