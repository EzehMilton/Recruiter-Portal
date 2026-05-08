# Recruiter Portal MVP

## How to run locally

```bash
./mvnw spring-boot:run
```

Open `http://localhost:8080`.

The default local database is in-memory H2. To keep data across restarts:

```bash
SPRING_PROFILES_ACTIVE=persistent-h2 ./mvnw spring-boot:run
```

## Configuration

Set these in `src/main/resources/application.yml`, environment variables, or an external config file:

```yaml
recruiter:
  portal:
    storage-root: uploads
    jd-analysis-enabled: false
    admin:
      username: ${PORTAL_ADMIN_USERNAME:admin}
      password: ${PORTAL_ADMIN_PASSWORD:change-me}
```

Set `PORTAL_ADMIN_USERNAME` and `PORTAL_ADMIN_PASSWORD` before using the admin pages outside local development.

File storage is local for the MVP:

- Incoming files: `uploads/{submissionReference}/incoming/`
- Generated reports: `uploads/{submissionReference}/reports/`

## Main routes

- `/` - public home page
- `/pricing` - public pricing page
- `/submit` - public vacancy submission form
- `/submission/success/{reference}` - public submission confirmation
- `/admin/login` - admin login
- `/admin/submissions` - admin submission list
- `/admin/submissions/{id}` - admin submission detail, status changes, payment link, report upload
- `/admin/files/{fileId}/download` - admin file download
- `/admin/submissions/{id}/incoming.zip` - admin ZIP download for incoming CV files
- `/reports/{accessToken}` - client report access page
- `/reports/{accessToken}/files/{fileId}` - client report download, only when payment is marked `PAID`

## Assumptions

- This portal does not run candidate screening and does not expose screening controls.
- Finished reports are generated outside this portal and uploaded by an admin.
- Payment is manual. Admin stores a Stripe Payment Link and marks the submission paid after confirmation.
- Client report downloads are blocked until `paymentStatus = PAID`.
- Email delivery is currently logging only; `EmailService` is ready for a real provider implementation later.
- The `recruiter.portal.jd-analysis-enabled` flag is present for future job-description analysis toggling, but the client portal currently performs intake only.

## Verification

Use this to run the test suite:

```bash
./mvnw test
```
