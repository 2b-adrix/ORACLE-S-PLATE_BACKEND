# Production Backend & PostgreSQL Runbook

## 1. Hosting & Database Selection
- **Compute Host:** **Render** (`render.yaml`, Singapore region alongside Supabase Sydney/Singapore) is already configured in the repository.
  - **Important:** Switch `plan: free` to `plan: starter` (or higher) before launch because Render Free instances sleep after 15 minutes of inactivity, dropping WebSocket connections and delaying Razorpay webhooks.
  - Custom domain recommendation: Map a verified HTTPS custom domain (e.g., `api.<your-domain>`) in Render and update Android `ORACLE_API_BASE_URL_RELEASE` before building Play Store `.aab` bundles.
- **Database:** **Supabase Managed PostgreSQL** (`ap-southeast-2` / Sydney). Use a separate **Staging Supabase project** (never run QA/E2E against Production DB).

## 2. Pre-Deployment PostgreSQL Validation
Run real PostgreSQL Flyway + Hibernate validation using Docker or a staging Supabase database:

```bash
docker compose up -d postgres

SPRING_PROFILES_ACTIVE=prod \
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/oracles_plate_staging \
SPRING_DATASOURCE_USERNAME=postgres \
SPRING_DATASOURCE_PASSWORD=postgres_local_dev \
JWT_SECRET=<32+-byte-random-secret> \
APP_MEDIA_PROVIDER=supabase \
APP_MEDIA_SUPABASE_URL=https://example.supabase.co \
APP_MEDIA_SUPABASE_SERVICE_ROLE_KEY=dummy-for-boot-validation \
./mvnw spring-boot:run
```

## 3. Database Backup & Retention Policy
- **Managed Automated Backups:** Enable Supabase daily automated backups (upgrade to PITR / Point-in-Time Recovery for production financial ledger integrity).
- **Pre-Migration Snapshot (`pg_dump`):**
  ```bash
  pg_dump "$SUPABASE_DIRECT_DB_URL" --format=custom --no-owner --no-acl -f "backup_$(date +%Y%m%d_%H%M%S).dump"
  ```
- **Restore Procedure:**
  1. Put backend service in maintenance mode (scale instances to 0 or disable public ingress).
  2. Restore into a fresh target database or verified recovery branch first:
     ```bash
     pg_restore --clean --if-exists --no-owner --no-acl -d "$TARGET_DB_URL" backup_YYYYMMDD_HHMMSS.dump
     ```
  3. Verify `flyway_schema_history`, `orders`, `payments`, and `financial_ledger` row counts before switching DNS/datasource URL.
- **Migration Rollback Strategy (Forward-Fix Only):**
  - Never edit or delete an already-applied Flyway migration (`V1`..`Vn`). Ship a **new forward-fix migration** (`V{n+1}__...sql`) or restore from the pre-migration `pg_dump` backup.
