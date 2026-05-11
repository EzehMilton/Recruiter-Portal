# Production Readiness Guide
## Recruiter Screening Portal

**Purpose:** Everything required to take this application from a working local build to a live, production-grade deployment. Follow the sections in order — several steps have dependencies on earlier ones.

**Date:** 2026-05-11  
**Estimated total setup time:** 3–5 hours for a first deployment

---

## TABLE OF CONTENTS

1. [What "Production Ready" Means for This App](#1-what-production-ready-means-for-this-app)
2. [Prerequisites](#2-prerequisites)
3. [Step 1 — Database (PostgreSQL)](#3-step-1--database-postgresql)
4. [Step 2 — Database Schema](#4-step-2--database-schema)
5. [Step 3 — File Storage (Persistent Volume)](#5-step-3--file-storage-persistent-volume)
6. [Step 4 — Admin Credentials](#6-step-4--admin-credentials)
7. [Step 5 — Email Provider](#7-step-5--email-provider)
8. [Step 6 — Stripe Configuration](#8-step-6--stripe-configuration)
9. [Step 7 — Application URL](#9-step-7--application-url)
10. [Step 8 — Activate the Production Profile](#10-step-8--activate-the-production-profile)
11. [Step 9 — HTTPS](#11-step-9--https)
12. [Step 10 — Healthcheck Endpoint](#12-step-10--healthcheck-endpoint)
13. [Step 11 — Error Pages](#13-step-11--error-pages)
14. [Platform Deployment — Railway](#14-platform-deployment--railway)
15. [Platform Deployment — Render](#15-platform-deployment--render)
16. [All Environment Variables — Complete Reference](#16-all-environment-variables--complete-reference)
17. [Pre-Launch Verification Checklist](#17-pre-launch-verification-checklist)
18. [Go-Live](#18-go-live)
19. [Post-Launch Monitoring](#19-post-launch-monitoring)
20. [Known Gaps Accepted for Launch](#20-known-gaps-accepted-for-launch)
21. [Common Problems and Fixes](#21-common-problems-and-fixes)

---

## 1. WHAT "PRODUCTION READY" MEANS FOR THIS APP

Production ready for this application means:

| Requirement | Current state | Required state |
|-------------|--------------|----------------|
| Database | H2 in-memory (wiped on restart) | PostgreSQL with persistent data |
| Schema management | `ddl-auto: update` | Schema created via SQL script; `ddl-auto: validate` |
| File storage | Local disk (lost on container restart) | Persistent volume mounted at known path |
| Admin password | `change-me` (default) | Strong password set via environment variable |
| Email | `LoggingEmailService` (no real emails) | `SmtpEmailService` with real SMTP credentials |
| Stripe payment | Keys not configured (checkout fails gracefully) | Live Stripe keys + webhook endpoint registered |
| Public URL | `http://localhost:8080` | Real HTTPS domain (used in email links and Stripe redirect URLs) |
| Spring profile | `default` (H2, no email) | `prod` (PostgreSQL, SmtpEmailService active) |
| HTTPS | Not enforced | Platform-level TLS termination with HTTP redirect |

Everything else — the business logic, security model, Stripe checkout flow, email templates, admin UI — is production-quality code today.

---

## 2. PREREQUISITES

Before starting, you need accounts and access to the following services. All are free at small scale.

**Required:**
- [ ] A Git repository hosting your code (GitHub, GitLab)
- [ ] A deployment platform account: [Railway](https://railway.app) or [Render](https://render.com)
- [ ] A PostgreSQL host (Railway and Render both provide one — use theirs)
- [ ] A Stripe account at [stripe.com](https://stripe.com) — live mode activated
- [ ] A transactional email provider account — Resend ([resend.com](https://resend.com)) is recommended. Free tier: 3,000 emails/month

**Optional but recommended:**
- [ ] A custom domain for your portal (e.g., `screening.yourcompany.com`)
- [ ] A domain verified in Resend for sending from (e.g., `no-reply@yourcompany.com`)

**Local tools:**
- [ ] Java 21 installed
- [ ] Maven (`./mvnw` wrapper is included — no separate install needed)
- [ ] `psql` or a PostgreSQL GUI (DBeaver, TablePlus) — for schema verification

---

## 3. STEP 1 — DATABASE (POSTGRESQL)

### Why this must be done first

The `prod` Spring profile switches the datasource from H2 to PostgreSQL. The `SmtpEmailService` and the Stripe services only activate under the `prod` profile. Everything depends on the database being configured correctly.

### Create a PostgreSQL database

**On Railway:** Add a PostgreSQL plugin to your project. Railway provides the `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, and `DATABASE_PUBLIC_URL` variables automatically.

**On Render:** Create a PostgreSQL database service. Render provides a connection string under "Internal Database URL".

**External providers** (if not using Railway/Render's built-in):
- [Neon](https://neon.tech) — serverless PostgreSQL, generous free tier
- [Supabase](https://supabase.com) — PostgreSQL with extras, free tier available
- [Aiven](https://aiven.io) — managed PostgreSQL

### Connection details you need

Once created, note these four values:

```
DATABASE_URL      = jdbc:postgresql://{host}:{port}/{database}
DATABASE_USERNAME = {username}
DATABASE_PASSWORD = {password}
```

**Format the URL correctly for Spring Boot.** Railway provides a `postgresql://` URL. Spring Boot needs `jdbc:postgresql://`. Convert:

```
postgresql://user:pass@host:5432/dbname
→
jdbc:postgresql://host:5432/dbname
```

Set `DATABASE_USERNAME` and `DATABASE_PASSWORD` separately — do not embed them in the URL.

---

## 4. STEP 2 — DATABASE SCHEMA

### The gap

The `prod` profile sets `ddl-auto: validate`. This tells Hibernate to verify the schema matches the entities but make no changes. This is safe for production — Hibernate will never silently drop or alter columns.

However, **the application has no Flyway or Liquibase migrations**. The schema does not exist yet in your new PostgreSQL database. You must create it before the first deployment.

### Create the schema manually

Connect to your PostgreSQL database and run the following SQL. This matches the current entity definitions exactly.

```sql
-- Submissions table
CREATE TABLE portal_submissions (
    id                        BIGSERIAL PRIMARY KEY,
    reference                 VARCHAR(40)    NOT NULL,
    company_name              VARCHAR(255)   NOT NULL,
    contact_name              VARCHAR(255),
    contact_email             VARCHAR(255)   NOT NULL,
    vacancy_title             VARCHAR(255)   NOT NULL,
    industry                  VARCHAR(255),
    package_type              VARCHAR(50)    NOT NULL,
    job_description_text      VARCHAR(20000),
    shortlist_size            INTEGER        NOT NULL,
    additional_notes          VARCHAR(5000),
    consent_accepted          BOOLEAN        NOT NULL,
    status                    VARCHAR(50)    NOT NULL,
    payment_status            VARCHAR(50)    NOT NULL,
    stripe_payment_link       VARCHAR(500),
    stripe_checkout_session_id VARCHAR(500),
    stripe_payment_intent_id  VARCHAR(500),
    paid_at                   TIMESTAMP WITH TIME ZONE,
    amount_paid_pence         BIGINT,
    currency                  VARCHAR(10),
    checkout_created_at       TIMESTAMP WITH TIME ZONE,
    access_token              VARCHAR(128)   NOT NULL,
    created_at                TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at                TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_submissions_reference    UNIQUE (reference),
    CONSTRAINT uq_submissions_access_token UNIQUE (access_token)
);

-- Uploaded files table
CREATE TABLE portal_uploaded_files (
    id                BIGSERIAL PRIMARY KEY,
    submission_id     BIGINT         NOT NULL REFERENCES portal_submissions(id),
    original_filename VARCHAR(500)   NOT NULL,
    stored_filename   VARCHAR(500)   NOT NULL,
    content_type      VARCHAR(255),
    file_size         BIGINT         NOT NULL,
    file_category     VARCHAR(50)    NOT NULL,
    storage_path      VARCHAR(1000)  NOT NULL,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Indexes
CREATE INDEX idx_submissions_created_at
    ON portal_submissions (created_at DESC);

CREATE INDEX idx_uploaded_files_submission_id
    ON portal_uploaded_files (submission_id);

CREATE INDEX idx_uploaded_files_sub_category
    ON portal_uploaded_files (submission_id, file_category);
```

### Verify the schema

After running the SQL, verify the tables exist:

```sql
\dt portal_*
```

You should see `portal_submissions` and `portal_uploaded_files`.

### Add Flyway (recommended — do this before you have real data)

The manual schema approach works for the first deployment but becomes dangerous once you have live data and need to make schema changes. Add Flyway before onboarding real clients.

Add to `pom.xml`:
```xml
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-database-postgresql</artifactId>
</dependency>
```

Create `src/main/resources/db/migration/V1__initial_schema.sql` containing the SQL above.

Flyway runs migrations automatically on startup before Hibernate validates the schema. It tracks which migrations have run in a `flyway_schema_history` table. Future schema changes become `V2__add_something.sql`, `V3__rename_column.sql`, etc. — versioned, auditable, and safe to apply to production.

---

## 5. STEP 3 — FILE STORAGE (PERSISTENT VOLUME)

### The problem

The application writes uploaded files to `./uploads/` relative to the working directory. On Railway and Render, the container filesystem is **ephemeral** — it is wiped on every deployment, restart, or crash. Any files uploaded before the restart are permanently lost.

### Option A — Mount a Persistent Volume (simplest, works today)

Both Railway and Render support persistent disk volumes that survive container restarts.

**Railway:**
1. Go to your service → Settings → Volumes
2. Create a new volume
3. Mount path: `/app/uploads`
4. Set environment variable: `RECRUITER_PORTAL_STORAGE_ROOT=/app/uploads`

**Render:**
1. Go to your service → Disks
2. Add a disk
3. Mount path: `/app/uploads`
4. Set environment variable: `RECRUITER_PORTAL_STORAGE_ROOT=/app/uploads`

The environment variable `RECRUITER_PORTAL_STORAGE_ROOT` overrides `recruiter.portal.storage-root` in `application.yml`. Spring Boot maps `RECRUITER_PORTAL_STORAGE_ROOT` → `recruiter.portal.storage-root` automatically via relaxed binding.

**Verify it worked:** After deploying, upload a test file, restart the service, and confirm the file is still accessible.

### Option B — Migrate to S3 (recommended for anything beyond MVP)

See `scaling.MD` Section 8 for the full S3 migration plan. The `FileStorageService` interface is already in place — adding an `S3FileStorageService` requires no changes to any business logic.

For the immediate production launch, Option A (persistent volume) is sufficient and faster to set up.

### Volume sizing

At approximately 200 KB per CV and up to 50 CVs per submission, a submission with a full upload is ~10 MB. A 10 GB volume supports roughly 1,000 full submissions before you need to expand. Railway and Render both allow volume resizing without downtime.

---

## 6. STEP 4 — ADMIN CREDENTIALS

### Change the default password

The default admin username is `admin` and the default password is `change-me`. These are configured in `application.yml`:

```yaml
recruiter:
  portal:
    admin:
      username: ${PORTAL_ADMIN_USERNAME:admin}
      password: ${PORTAL_ADMIN_PASSWORD:change-me}
```

**You must set both environment variables before going live.**

```
PORTAL_ADMIN_USERNAME = your-chosen-username
PORTAL_ADMIN_PASSWORD = a-strong-random-password
```

### Choosing a strong password

A minimum of 20 characters, mixing upper, lower, numbers, and symbols. Use a password manager to generate one. Examples of acceptable formats:

```
k#9mLpQ2rXvN8wTjE6sY    (20 chars, mixed)
screener-portal-2026-XK7   (memorable but long)
```

### Store it securely

Set this as an environment variable on your deployment platform — never hardcode it in `application.yml` or commit it to version control. The default `change-me` in `application.yml` is only ever reached if the environment variable is not set.

### After going live

Test the login before sending the admin URL to anyone. Navigate to `/admin/login`, enter your credentials, confirm you reach `/admin/submissions`.

---

## 7. STEP 5 — EMAIL PROVIDER

### Why email is critical

Without email configured:
- The admin never receives new submission notifications
- Clients never receive confirmation that their submission arrived
- Clients never receive notification that their reports are ready (must be done manually)
- Clients never receive payment confirmation

All four of these emails are implemented in `SmtpEmailService` (active only on the `prod` profile). They fire automatically after the relevant events. You just need to configure the SMTP credentials.

### Recommended provider: Resend

[Resend](https://resend.com) is the recommended SMTP provider for this application because:
- Free tier: 3,000 emails/month, 100/day
- Simple setup — SMTP relay works with Spring Mail with no code changes
- Good deliverability out of the box
- Clean dashboard showing delivery status per email

### Setup steps

**1. Create a Resend account** at [resend.com](https://resend.com)

**2. Add and verify your sending domain**
- In Resend → Domains → Add Domain
- Enter your domain (e.g., `yourcompany.com`)
- Add the DNS records Resend provides to your domain registrar (SPF, DKIM, DMARC)
- Wait for verification (usually 5–30 minutes)
- Without domain verification, emails are sent from `onboarding@resend.dev` — clients will distrust them

**3. Generate an API key**
- In Resend → API Keys → Create API Key
- Name it something like `recruiter-portal-production`
- Copy the key immediately — it is only shown once

**4. Set the environment variables**

```
PORTAL_EMAIL_ENABLED    = true
PORTAL_EMAIL_FROM       = no-reply@yourcompany.com
PORTAL_EMAIL_FROM_NAME  = Recruiter Screening
PORTAL_ADMIN_EMAIL      = admin@yourcompany.com
PORTAL_EMAIL_REPLY_TO   = hello@yourcompany.com  (optional)
MAIL_HOST               = smtp.resend.com
MAIL_PORT               = 587
MAIL_USERNAME           = resend
MAIL_PASSWORD           = re_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx  (your API key)
```

**5. Test email delivery** (do this before go-live)
- Submit a test vacancy through the portal
- Check that both the admin notification and client confirmation arrive
- Check spam folders on first test

### Alternative providers

If Resend does not suit your needs:

| Provider | Free tier | Notes |
|----------|-----------|-------|
| Postmark | 100/month | Excellent deliverability, transactional-focused |
| SendGrid | 100/day | Widely used, good documentation |
| AWS SES | ~62,000/month (from EC2) | Very cheap at volume, more setup |
| Mailgun | 1,000/month (trial) | Good developer experience |

All use the same SMTP relay approach. Change only `MAIL_HOST`, `MAIL_USERNAME`, and `MAIL_PASSWORD`. No code changes needed.

---

## 8. STEP 6 — STRIPE CONFIGURATION

### Why Stripe configuration must be done before launch

Without `STRIPE_SECRET_KEY` configured, the Stripe Checkout button on the client's reports page shows:

> "Stripe checkout is not configured yet."

Clients see this after receiving their report-ready email. The application fails gracefully (no crash), but clients cannot pay. Configure Stripe before any real submissions are taken.

### Setup steps

**1. Activate your Stripe account for live mode**
- Log in to [dashboard.stripe.com](https://dashboard.stripe.com)
- Complete business verification if not already done
- Switch from Test mode to Live mode (toggle in top-left)

**2. Get your Secret Key**
- In Stripe → Developers → API Keys
- Copy the **Secret key** (starts with `sk_live_...`)
- Never use the publishable key (`pk_live_...`) — it is for frontend JavaScript only

**3. Register the webhook endpoint**
- In Stripe → Developers → Webhooks → Add Endpoint
- URL: `https://your-domain.com/webhooks/stripe`
- Events to listen for: `checkout.session.completed` (only this one is needed)
- Click "Add endpoint"
- Copy the **Signing secret** (starts with `whsec_...`)

**4. Set the environment variables**

```
STRIPE_SECRET_KEY      = sk_live_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
STRIPE_WEBHOOK_SECRET  = whsec_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
```

**5. Verify prices (optional overrides)**

The default prices in `application.yml` are:
- Quick Screen: £49.00 (`STRIPE_QUICK_AMOUNT_PENCE=4900`)
- Standard Screen: £99.00 (`STRIPE_STANDARD_AMOUNT_PENCE=9900`)
- Premium Campaign: £249.00 (`STRIPE_PREMIUM_AMOUNT_PENCE=24900`)
- Custom Screening: £399.00 (`STRIPE_CUSTOM_AMOUNT_PENCE=39900`)

If these match your pricing, no override is needed. To change a price without redeploying, set the relevant environment variable.

**6. Test the full payment flow before going live**

Use Stripe's Test mode first:
- Set `STRIPE_SECRET_KEY = sk_test_...`
- Set `STRIPE_WEBHOOK_SECRET = whsec_...` (from the test webhook you create)
- Use Stripe's test card `4242 4242 4242 4242` with any future expiry and any CVC
- Confirm the submission moves to `COMPLETED` and payment-confirmed email arrives
- Then switch to live keys

### Important: Stripe webhook and your domain

The webhook URL `https://your-domain.com/webhooks/stripe` must be reachable from the internet. Stripe's servers need to POST to it after every payment. Confirm the URL is correct and publicly accessible before going live. The endpoint is already implemented — see `StripeWebhookController`.

---

## 9. STEP 7 — APPLICATION URL

### Why this matters

`PUBLIC_BASE_URL` is used in two places in the application:

1. **`AppProperties`** — builds Stripe Checkout `successUrl` and `cancelUrl`:
   ```
   successUrl = {PUBLIC_BASE_URL}/reports/{token}?payment=success
   cancelUrl  = {PUBLIC_BASE_URL}/reports/{token}?payment=cancelled
   ```

2. **`PortalProperties.publicBaseUrl`** — builds email body links:
   ```
   Admin link: {PUBLIC_BASE_URL}/admin/submissions/{id}
   Reports link: {PUBLIC_BASE_URL}/reports/{token}
   ```

If `PUBLIC_BASE_URL` is wrong or still set to `http://localhost:8080`, clients will be redirected to localhost after paying, and email links will not work.

### Set the environment variable

```
PUBLIC_BASE_URL = https://your-domain.com
```

No trailing slash. Use the exact public URL including the protocol (`https://`).

**If you are using Railway or Render's auto-generated domain** before setting up a custom domain, use that:

```
PUBLIC_BASE_URL = https://recruiter-portal-production.up.railway.app
```

Update this environment variable when you move to a custom domain.

---

## 10. STEP 8 — ACTIVATE THE PRODUCTION PROFILE

### What the `prod` profile activates

Setting `SPRING_PROFILES_ACTIVE=prod` activates:
- PostgreSQL datasource (instead of H2)
- `ddl-auto: validate` (instead of `update`)
- `SmtpEmailService` (instead of `LoggingEmailService`)

All three changes happen from this single environment variable.

### Set the environment variable

```
SPRING_PROFILES_ACTIVE = prod
```

### What happens if you forget this

If you deploy without setting the profile:
- The application starts with H2 in-memory database
- All data is lost on every restart
- No real emails are sent
- The admin sees a working-looking app but nothing persists

This is the most common deployment mistake. Set it and verify it.

### Verification

After deployment, check the application logs. On startup you should see:

```
The following 1 profile is active: "prod"
```

And the datasource URL should show your PostgreSQL connection string, not `jdbc:h2:mem:...`.

---

## 11. STEP 9 — HTTPS

### The application does not configure HTTPS directly

Spring Boot serves HTTP on port 8080. HTTPS termination is handled by the deployment platform's load balancer or proxy — this is standard practice for hosted deployments.

**On Railway:** HTTPS is automatic. All Railway-provided domains (`*.up.railway.app`) have TLS. Custom domains automatically get a Let's Encrypt certificate when you point your DNS to Railway.

**On Render:** Same — HTTPS is automatic for Render-provided domains and custom domains.

### Force HTTPS redirect

Clients who type `http://` should be redirected to `https://`. This happens at the platform level:

**Railway:** HTTPS redirect is enabled by default. HTTP requests are automatically redirected to HTTPS.

**Render:** Under your service settings → HTTP/HTTPS Redirect — enable "Redirect HTTP to HTTPS".

### Verify

After deployment, try accessing `http://your-domain.com` in your browser. You should be automatically redirected to `https://your-domain.com`. Check the browser's address bar for the padlock icon.

---

## 12. STEP 10 — HEALTHCHECK ENDPOINT

### The problem

Railway and Render use healthcheck endpoints to know when your application is ready to receive traffic after a deployment. Without one, the platform uses a simple TCP connection check, which passes as soon as the JVM starts — before the application context is fully initialised. This can route traffic to a partially started instance.

### Add Spring Boot Actuator

Add to `pom.xml`:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

This exposes `/actuator/health` which returns:

```json
{ "status": "UP" }
```

It only returns `UP` once the full application context is ready — including the database connection. If the database is unreachable, it returns `DOWN`.

### Configure Actuator exposure

Add to `application.yml` under the `prod` profile (or globally):

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health
  endpoint:
    health:
      show-details: never
```

`show-details: never` ensures the health endpoint does not expose internal details (database URL, disk space paths) to unauthenticated callers.

### Allow the health endpoint in Spring Security

Add `/actuator/health` to the permitted routes in `SecurityConfig`:

```java
.requestMatchers(
    "/",
    "/pricing",
    "/submit",
    "/submission/success/**",
    "/reports/**",
    "/webhooks/stripe",
    "/actuator/health",         // add this
    "/example-screening-report.html",
    "/example-candidate-report-joe-bloggs.html",
    "/admin/login"
).permitAll()
```

### Configure the platform

**Railway:** Settings → Healthcheck Path → `/actuator/health`  
**Render:** Settings → Health Check Path → `/actuator/health`

---

## 13. STEP 11 — ERROR PAGES

### The current gap

When an unexpected error occurs (a file cannot be found, a database operation fails), Spring Boot serves its default "Whitelabel Error Page" — a plain white page with a stack trace or generic message. This looks broken and exposes internal information.

### Create basic error templates

Create the following files in `src/main/resources/templates/error/`:

**`404.html`** — shown when a page is not found:
```html
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <title>Page Not Found</title>
    <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
    <style>body{background:#f0f2f5}.top{background:#1e3a5f;color:#fff;padding:1.25rem 0}.card{border:0;border-radius:1rem;box-shadow:0 2px 16px rgba(0,0,0,.06)}</style>
</head>
<body>
<header class="top"><div class="container"><a class="text-white text-decoration-none fw-bold" href="/">Recruiter Screening</a></div></header>
<main class="container py-5">
    <div class="card p-5 mx-auto text-center" style="max-width:600px">
        <h1 class="h3 mb-3">Page not found</h1>
        <p class="text-secondary mb-4">The link you followed may have expired or the page may have moved.</p>
        <a class="btn btn-outline-primary" href="/">Return to home</a>
    </div>
</main>
</body>
</html>
```

**`403.html`** — shown when access is denied (e.g., report not yet paid for):
```html
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <title>Access Denied</title>
    <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
    <style>body{background:#f0f2f5}.top{background:#1e3a5f;color:#fff;padding:1.25rem 0}.card{border:0;border-radius:1rem;box-shadow:0 2px 16px rgba(0,0,0,.06)}</style>
</head>
<body>
<header class="top"><div class="container"><a class="text-white text-decoration-none fw-bold" href="/">Recruiter Screening</a></div></header>
<main class="container py-5">
    <div class="card p-5 mx-auto text-center" style="max-width:600px">
        <h1 class="h3 mb-3">Access denied</h1>
        <p class="text-secondary mb-4">You do not have permission to access this resource.</p>
        <a class="btn btn-outline-primary" href="/">Return to home</a>
    </div>
</main>
</body>
</html>
```

**`500.html`** — shown when an unexpected server error occurs:
```html
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <title>Something went wrong</title>
    <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
    <style>body{background:#f0f2f5}.top{background:#1e3a5f;color:#fff;padding:1.25rem 0}.card{border:0;border-radius:1rem;box-shadow:0 2px 16px rgba(0,0,0,.06)}</style>
</head>
<body>
<header class="top"><div class="container"><a class="text-white text-decoration-none fw-bold" href="/">Recruiter Screening</a></div></header>
<main class="container py-5">
    <div class="card p-5 mx-auto text-center" style="max-width:600px">
        <h1 class="h3 mb-3">Something went wrong</h1>
        <p class="text-secondary mb-4">An unexpected error occurred. Please try again in a moment.</p>
        <a class="btn btn-outline-primary" href="/">Return to home</a>
    </div>
</main>
</body>
</html>
```

Spring Boot's `BasicErrorController` automatically serves templates from `templates/error/` matching the HTTP status code. No controller code is needed.

---

## 14. PLATFORM DEPLOYMENT — RAILWAY

### One-time setup

**1. Install the Railway CLI (optional but helpful)**
```bash
brew install railway
railway login
```

**2. Connect your repository**
- New project → Deploy from GitHub repo
- Select your repository
- Railway auto-detects Spring Boot via `pom.xml`

**3. Set the build configuration**
Railway automatically runs `./mvnw package` and `java -jar target/recruiter-portal-*.jar`. No custom build command is needed.

**4. Add PostgreSQL**
- In your project → New → Database → Add PostgreSQL
- Railway automatically sets `DATABASE_URL`, `PGUSER`, `PGPASSWORD`, `PGDATABASE`, `PGHOST`, `PGPORT`
- You will still set `DATABASE_USERNAME` and `DATABASE_PASSWORD` as separate env vars

**5. Set all environment variables**

In your service settings → Variables, add every variable from Section 16. Pay attention to:
- `SPRING_PROFILES_ACTIVE = prod`
- `DATABASE_URL` — copy from the PostgreSQL service (convert `postgresql://` to `jdbc:postgresql://`)
- `DATABASE_USERNAME` — copy PGUSER value
- `DATABASE_PASSWORD` — copy PGPASSWORD value

**6. Add a persistent volume**
- Service settings → Volumes → Create Volume
- Mount path: `/app/uploads`
- Then add: `RECRUITER_PORTAL_STORAGE_ROOT = /app/uploads`

**7. Set healthcheck path**
- Service settings → Healthcheck path: `/actuator/health`

**8. Add a custom domain (optional)**
- Service settings → Domains → Add Custom Domain
- Point your DNS A record to Railway's IP
- Railway provisions a Let's Encrypt certificate automatically

**9. Deploy**
Railway deploys automatically on every push to your configured branch (usually `main`). The first deployment happens as soon as you connect the repository.

### Railway-specific notes

- Railway's default port is 8080 — matches Spring Boot's default, no `SERVER_PORT` needed
- Deployment logs are available in the service Deployments tab
- The PostgreSQL database is on a shared cluster by default. Upgrade to a dedicated database before high-traffic use
- Railway volumes are regional — they cannot be replicated. For critical data, set up automated backups

---

## 15. PLATFORM DEPLOYMENT — RENDER

### One-time setup

**1. Create a Web Service**
- New → Web Service → Connect your GitHub repository

**2. Set build and start commands**

| Setting | Value |
|---------|-------|
| Build command | `./mvnw package -DskipTests` |
| Start command | `java -jar target/recruiter-portal-0.0.1-SNAPSHOT.jar` |
| Environment | Java |

**3. Add PostgreSQL**
- New → PostgreSQL (in the same dashboard)
- Once created, copy the Internal Database URL from the database settings
- Convert from `postgresql://` to `jdbc:postgresql://`

**4. Set all environment variables**
In the service → Environment → Add all variables from Section 16.

**5. Add a persistent disk**
- Service settings → Disks → Add Disk
- Mount path: `/app/uploads`
- Size: 10 GB (adjust as needed)
- Then add: `RECRUITER_PORTAL_STORAGE_ROOT = /app/uploads`

**6. Set healthcheck path**
- Service settings → Health Check Path: `/actuator/health`

**7. Enable HTTP-to-HTTPS redirect**
- Service settings → Redirect HTTP to HTTPS → enabled

**8. Deploy**
Click "Create Web Service". Render deploys on every push to your configured branch.

### Render-specific notes

- Render's free tier spins down after 15 minutes of inactivity. Use the paid tier for production — spin-down is unacceptable for a client-facing service
- Render assigns a `*.onrender.com` domain automatically. Add a custom domain under service settings
- The Render disk is attached to a single service instance — if you ever need multiple instances, migrate to S3 first

---

## 16. ALL ENVIRONMENT VARIABLES — COMPLETE REFERENCE

This is the complete list of environment variables for a production deployment. Set all of these on your platform before the first deployment.

### Required (application will not function correctly without these)

| Variable | Example value | Notes |
|----------|---------------|-------|
| `SPRING_PROFILES_ACTIVE` | `prod` | Activates PostgreSQL and SmtpEmailService |
| `DATABASE_URL` | `jdbc:postgresql://host:5432/dbname` | Must start with `jdbc:postgresql://` |
| `DATABASE_USERNAME` | `portal_user` | |
| `DATABASE_PASSWORD` | `strong-random-password` | Never commit |
| `PORTAL_ADMIN_USERNAME` | `admin` | Change from default |
| `PORTAL_ADMIN_PASSWORD` | `k#9mLpQ2rXvN8wTjE6sY` | Strong password, never commit |
| `PUBLIC_BASE_URL` | `https://screening.yourcompany.com` | No trailing slash |
| `STRIPE_SECRET_KEY` | `sk_live_xxxxx` | Never commit |
| `STRIPE_WEBHOOK_SECRET` | `whsec_xxxxx` | Never commit |
| `PORTAL_EMAIL_ENABLED` | `true` | Must be `true` to send emails |
| `PORTAL_EMAIL_FROM` | `no-reply@yourcompany.com` | Must be verified in your email provider |
| `PORTAL_EMAIL_FROM_NAME` | `Recruiter Screening` | Display name in email client |
| `PORTAL_ADMIN_EMAIL` | `you@yourcompany.com` | Where admin notifications arrive |
| `MAIL_HOST` | `smtp.resend.com` | SMTP server |
| `MAIL_PORT` | `587` | SMTP port |
| `MAIL_USERNAME` | `resend` | SMTP username |
| `MAIL_PASSWORD` | `re_xxxxx` | Your SMTP API key. Never commit |
| `RECRUITER_PORTAL_STORAGE_ROOT` | `/app/uploads` | Must match your volume mount path |

### Optional (have sensible defaults)

| Variable | Default | Override when |
|----------|---------|---------------|
| `PORTAL_EMAIL_REPLY_TO` | _(blank)_ | You want replies to go to a different address than the sender |
| `MAIL_PORT` | `587` | Your SMTP provider uses a different port |
| `STRIPE_QUICK_AMOUNT_PENCE` | `4900` | Changing the Quick Screen price |
| `STRIPE_STANDARD_AMOUNT_PENCE` | `9900` | Changing the Standard Screen price |
| `STRIPE_PREMIUM_AMOUNT_PENCE` | `24900` | Changing the Premium Campaign price |
| `STRIPE_CUSTOM_AMOUNT_PENCE` | `39900` | Changing the Custom Screening base price |
| `PORTAL_MAX_SEPARATE_CV_FILES` | `50` | Allowing more or fewer separate CV uploads |
| `PORTAL_MAX_MULTIPART_PARTS` | `75` | Adjusting maximum file parts per request |

### Variables that must NEVER be in version control

```
DATABASE_PASSWORD
PORTAL_ADMIN_PASSWORD
STRIPE_SECRET_KEY
STRIPE_WEBHOOK_SECRET
MAIL_PASSWORD
```

Verify these are in `.gitignore` if you use a local `.env` file. Set them only as platform environment variables, never in `application.yml`.

---

## 17. PRE-LAUNCH VERIFICATION CHECKLIST

Work through this list top to bottom after your first deployment and before telling anyone the URL.

### Infrastructure

- [ ] Application starts without errors (check deployment logs)
- [ ] Logs show `The following 1 profile is active: "prod"`
- [ ] Logs do NOT show `jdbc:h2:mem:` in the datasource URL
- [ ] `/actuator/health` returns `{"status":"UP"}`
- [ ] `https://your-domain.com` loads the home page
- [ ] `http://your-domain.com` redirects to `https://`
- [ ] Browser shows padlock — no certificate errors

### Database

- [ ] Application connects to PostgreSQL on startup (no DataSource errors in logs)
- [ ] `portal_submissions` table exists (run `\dt portal_*` in psql)
- [ ] `portal_uploaded_files` table exists
- [ ] Indexes exist (run `\di portal_*` in psql)

### Admin access

- [ ] `/admin/login` loads correctly
- [ ] Can log in with the credentials set in `PORTAL_ADMIN_USERNAME` / `PORTAL_ADMIN_PASSWORD`
- [ ] Default credentials (`admin` / `change-me`) do NOT work (verify this explicitly)
- [ ] `/admin/submissions` loads (empty table is expected)
- [ ] Logout works and redirects to home page

### Client submission

- [ ] `/submit` loads the submission form
- [ ] Submit a test vacancy with 2–3 small PDF files
- [ ] Confirmation page shows the reference number (e.g., `SUB-20260511-XXXXXX`)
- [ ] Submission appears in `/admin/submissions`
- [ ] Clicking Details shows all the submitted data correctly
- [ ] "Download CV ZIP" downloads a ZIP containing the test CVs
- [ ] Files exist in the mounted volume at `/app/uploads/{reference}/incoming/`

### Email

- [ ] After submitting a test vacancy:
  - [ ] Admin notification email arrives at `PORTAL_ADMIN_EMAIL`
  - [ ] Client confirmation email arrives at the email address entered in the form
- [ ] Check spam folders if emails do not arrive
- [ ] Email "from" address shows your configured `PORTAL_EMAIL_FROM_NAME`
- [ ] Admin notification contains the correct admin link (`/admin/submissions/{id}`)
- [ ] Client confirmation contains the correct reference number

### Report upload and payment

- [ ] On the test submission, upload a small PDF as a report
- [ ] "Report uploaded successfully." green message appears
- [ ] File appears in the Uploaded files table with category `GENERATED_REPORT`
- [ ] Status shows `REPORTS_READY`, payment status shows `PAYMENT_PENDING`
- [ ] Click the Report link — the reports page loads with "Pay securely with Stripe" button
- [ ] Amount shown on the report page matches the package selected
- [ ] Click "Pay securely with Stripe" — Stripe checkout page loads
- [ ] Complete payment with Stripe test card `4242 4242 4242 4242`
- [ ] After paying, redirected back to the reports page
- [ ] Reports page shows download buttons (if webhook processes quickly) or "Refresh in a moment" message
- [ ] Payment-confirmed email arrives at the client email address
- [ ] Submission shows `COMPLETED` / `PAID` in the admin panel
- [ ] Stripe dashboard shows the test payment in Test mode

### Stripe webhook

- [ ] In Stripe dashboard → Webhooks, check the webhook endpoint shows recent deliveries
- [ ] The `checkout.session.completed` event shows a green delivery tick
- [ ] If there are failed deliveries, check the response body for error messages

### File persistence

- [ ] Restart the service from the platform dashboard
- [ ] After restart, confirm the test submission still appears in `/admin/submissions`
- [ ] Confirm the uploaded files are still downloadable
- [ ] If files disappear after restart, the volume is not mounted correctly — revisit Step 3

---

## 18. GO-LIVE

Once all items in the pre-launch checklist are ticked:

### Switch Stripe from Test to Live mode

1. Go to Stripe dashboard → toggle from Test to Live mode
2. Copy the **Live** Secret Key (`sk_live_...`)
3. Create a new webhook endpoint in Live mode (Stripe test and live mode have separate webhooks)
4. Copy the Live webhook signing secret (`whsec_...`)
5. Update environment variables:
   ```
   STRIPE_SECRET_KEY     = sk_live_xxxxx
   STRIPE_WEBHOOK_SECRET = whsec_xxxxx  (the live mode one)
   ```
6. Redeploy
7. Test the live payment flow with a real card or Stripe's "pay with test clock" feature

### Announce the portal URL

Share the portal URL with clients. The recommended pages to share:
- Home page (`/`) — shows pricing overview and submit button
- Pricing page (`/pricing`) — full package comparison
- Submit page (`/submit`) — direct link to the form

### Set up DNS (if not done)

If you are using a custom domain, ensure DNS propagation is complete before sharing the URL:
```bash
nslookup screening.yourcompany.com
```
Should resolve to your platform's IP address.

---

## 19. POST-LAUNCH MONITORING

### What to check daily

- **New submissions:** Check `/admin/submissions` for new rows. The admin notification email should alert you, but also check manually.
- **Stripe dashboard:** Confirm payments are landing in your balance. Check for disputed or failed payments.
- **Application logs:** Look for ERROR-level log lines. Common ones to watch:
  - `Transactional email failed:` — SMTP delivery failure
  - `Ignoring paid Stripe checkout session` — webhook received but could not match a submission
  - `Unable to deserialize Stripe checkout session event` — Stripe SDK version mismatch

### What to check weekly

- **Disk usage:** Check the volume usage on Railway/Render. If growing faster than expected, plan to upgrade or migrate to S3.
- **Database size:** Run `SELECT pg_size_pretty(pg_database_size('your_db_name'));` in psql.
- **Email deliverability:** Check your email provider's dashboard for bounce rates or spam complaints. Above 0.1% spam rate triggers deliverability problems.

### Basic alerting (recommended, not currently implemented)

Set up platform-level monitoring to alert you when:
- The application is down (healthcheck fails)
- Deployment fails
- Disk space exceeds 80%

Both Railway and Render have notification integrations (email, Slack) for service status. Enable them under project settings.

---

## 20. KNOWN GAPS ACCEPTED FOR LAUNCH

These are known issues that are acceptable at launch but should be addressed before significant volume:

| Gap | Risk | Recommended fix | Priority |
|-----|------|-----------------|----------|
| No Flyway migrations | Schema changes in future require manual SQL and careful coordination | Add Flyway before any schema change is needed | High — do immediately after launch |
| Local filesystem storage | Files lost if platform removes the volume, and cannot scale to multiple instances | Migrate to S3 (see `scaling.MD` Section 8) | Medium — before scaling |
| Access tokens never expire | A client with a link from a year ago can still access reports | Add expiry timestamp to `Submission`, check in `ReportAccessController` | Low — acceptable at small scale |
| No pagination on admin list | Slow once submissions exceed ~500 rows | Add Spring Data JPA `Pageable` to `findAll()` | Low — add at ~200 submissions |
| ZIP duplicate filename risk | Two CVs with the same original filename result in one being silently overwritten in the ZIP | Prefix entries with an index counter | Low — edge case |
| No branded error pages for 403/500 | Users see Spring default error page | Add `templates/error/403.html` and `500.html` (see Step 11) | Medium — do this sprint |
| Single admin account | No audit trail of admin actions | Add multi-user admin support | Low — fine for solo operator |
| File content not validated | Malicious files accepted if extension is renamed | Add Apache Tika content detection | Medium — before high volume |

---

## 21. COMMON PROBLEMS AND FIXES

### Application fails to start — `Schema-validation: missing table`

**Cause:** `SPRING_PROFILES_ACTIVE=prod` is set but the schema has not been created in PostgreSQL.  
**Fix:** Run the schema SQL from Step 2 against your PostgreSQL database, then redeploy.

---

### Application fails to start — `Could not connect to database`

**Cause:** `DATABASE_URL`, `DATABASE_USERNAME`, or `DATABASE_PASSWORD` is wrong, or the database is not yet provisioned.  
**Fix:** Verify the connection string format is `jdbc:postgresql://...` (not `postgresql://...`). Check that the database is running and accessible from the application's network.

---

### Emails not arriving

1. Check `PORTAL_EMAIL_ENABLED` is `true`
2. Check `SPRING_PROFILES_ACTIVE` is `prod` (only `SmtpEmailService` sends real emails)
3. Check application logs for `Transactional email failed:` with the error message
4. Check your email provider's dashboard for delivery status
5. Check spam folders
6. Verify the sending domain is verified in your email provider (unverified domains go to spam)

---

### Stripe checkout button shows "Stripe checkout is not configured yet"

**Cause:** `STRIPE_SECRET_KEY` is blank or not set.  
**Fix:** Set `STRIPE_SECRET_KEY` to your Stripe live (or test) secret key.

---

### Client pays but submission stays PAYMENT_PENDING

1. Check Stripe dashboard → Webhooks → look for failed delivery attempts on the `checkout.session.completed` event
2. Check application logs for `Ignoring paid Stripe checkout session` messages and read the reason
3. If the webhook URL is wrong: update the webhook endpoint URL in Stripe dashboard to match your live domain
4. If `STRIPE_WEBHOOK_SECRET` is wrong: the signature verification fails and the webhook is rejected. Copy the correct signing secret from Stripe's webhook settings
5. Manual fix: click "Admin override: mark paid manually" on the submission while investigating

---

### Files disappear after redeployment

**Cause:** The volume is not mounted correctly, or the application is writing to the wrong path.  
**Fix:**
1. Verify `RECRUITER_PORTAL_STORAGE_ROOT` is set to `/app/uploads` (or wherever the volume is mounted)
2. Verify the volume mount path on the platform matches that value
3. After the next test upload, check the platform's volume browser to confirm files appear in the volume

---

### Admin login fails with correct credentials

1. Verify `PORTAL_ADMIN_USERNAME` and `PORTAL_ADMIN_PASSWORD` are set as environment variables
2. Check for trailing spaces in the password value (some platforms add them)
3. The password is BCrypt-hashed at startup — if you change `PORTAL_ADMIN_PASSWORD`, you must redeploy for the new hash to take effect
4. Check application logs for any `UserDetailsService` errors on startup

---

### `ddl-auto: validate` error — `Schema-validation: wrong column type`

**Cause:** The running schema has a column type that does not match the entity definition. This can happen if you used a different `ddl-auto` setting previously and the schema drifted.  
**Fix:** Compare the existing schema against the SQL in Step 2. Alter the column type to match, or drop and recreate the table if it contains no real data.

---

*For current application architecture, see `HLD.MD`. For the admin workflow, see `admin.MD` and `admin-guide.MD`. For scaling beyond current architecture, see `scaling.MD`.*
