# Admin Interface — Deep Reference Guide
## Recruiter Screening Portal

**Covers:** `admin-login.html` · `admin-submissions.html` · `admin-submission-detail.html`  
**And:** `AdminController.java` · `SubmissionService.java` · `StripeCheckoutService.java` · `StripeWebhookService.java` · `EmailService` implementations · `TransactionalEmailEventListener.java`  
**Last updated:** 2026-05-10

---

## TABLE OF CONTENTS

1. [How to Access the Admin Area](#1-how-to-access-the-admin-area)
2. [Login Page — admin-login.html](#2-login-page--admin-loginhtml)
3. [Submissions List — admin-submissions.html](#3-submissions-list--admin-submissionshtml)
4. [Submission Detail — admin-submission-detail.html](#4-submission-detail--admin-submission-detailhtml)
   - [Left Column: Submission Data](#left-column-submission-data)
   - [Right Column: Action Panel](#right-column-action-panel)
5. [Every Action Explained — End to End](#5-every-action-explained--end-to-end)
6. [The Payment Flow — How It Works Now](#6-the-payment-flow--how-it-works-now)
7. [The Email System — How It Works Now](#7-the-email-system--how-it-works-now)
8. [The Status System Explained](#8-the-status-system-explained)
9. [The Deadline Calculation](#9-the-deadline-calculation)
10. [File Downloads Explained](#10-file-downloads-explained)
11. [The Report Upload Flow](#11-the-report-upload-flow)
12. [How AdminController Talks to SubmissionService](#12-how-admincontroller-talks-to-submissionservice)
13. [Security — How Admin Routes Are Protected](#13-security--how-admin-routes-are-protected)
14. [Complete Admin Workflow — Step by Step](#14-complete-admin-workflow--step-by-step)
15. [What Each Status Means in Practice](#15-what-each-status-means-in-practice)
16. [The Submission Entity — Payment Fields](#16-the-submission-entity--payment-fields)
17. [Known Gaps and Issues](#17-known-gaps-and-issues)

---

## 1. HOW TO ACCESS THE ADMIN AREA

The admin area lives at `/admin/submissions`. Any unauthenticated request to any `/admin/**` URL is automatically redirected to `/admin/login` by Spring Security before the controller is ever reached.

**Entry points:**

| URL | Behaviour |
|-----|-----------|
| `/admin` | Immediately redirects to `/admin/submissions` |
| `/admin/submissions` | If not logged in → redirected to `/admin/login` |
| `/admin/login` | The login form — publicly accessible |

**Default credentials (local development only):**

| Field | Value |
|-------|-------|
| Username | `admin` |
| Password | `change-me` |

Set `PORTAL_ADMIN_USERNAME` and `PORTAL_ADMIN_PASSWORD` as environment variables in any real deployment. Never use the defaults with real client data.

---

## 2. LOGIN PAGE — admin-login.html

**Route:** `GET /admin/login`  
**Controller:** `AdminController.login()` → returns `"admin-login"`

A centred card with username input (autofocused), password input, and a Sign in button. The form POSTs to `/admin/login` — this is a Spring Security processing URL, not an `AdminController` method.

**On success:** redirected to `/admin/submissions`.  
**On failure:** redirected to `/admin/login?error`. The `th:if="${param.error}"` condition renders an "Invalid credentials." alert. The page does not reveal whether the username or password was wrong.

Passwords are BCrypt-hashed at startup from `PortalProperties`. The `InMemoryUserDetailsManager` holds one admin account in memory — there is no users table.

**Logout:** Every admin page has a Logout button in the header that POSTs to `/admin/logout`. Spring Security clears the session and redirects to `/`.

---

## 3. SUBMISSIONS LIST — admin-submissions.html

**Route:** `GET /admin/submissions`  
**Controller:** `AdminController.submissions()`

```java
model.addAttribute("submissions", submissionService.findAll());
```

`findAll()` returns all submissions sorted newest first (`Sort.Direction.DESC` on `createdAt`). No pagination — all records are loaded in one query.

**Table columns:**

| Column | Data |
|--------|------|
| Reference | e.g., `SUB-20260508-GPQJJF` |
| Company | Client company name |
| Vacancy | Job title |
| Package | e.g., `Standard Screen` |
| Client email | Contact email address |
| Status | Bootstrap badge — e.g., `SUBMITTED` |
| Created | Formatted timestamp |
| — | "Details" button → `/admin/submissions/{id}` |

Payment status is not shown in the list — only submission status. You must click through to the detail page to see payment state or take any action.

---

## 4. SUBMISSION DETAIL — admin-submission-detail.html

**Route:** `GET /admin/submissions/{id}`  
**Controller:** `AdminController.detail()`

```java
Submission submission = submissionService.require(id);
Duration deadlineWindow = submission.getPackageType() == PackageType.CUSTOM
        ? Duration.ofHours(1)
        : Duration.ofHours(24);
model.addAttribute("submission", submission);
model.addAttribute("submissionDeadline", submission.getCreatedAt().plus(deadlineWindow));
model.addAttribute("files", submissionService.files(id));
model.addAttribute("incomingFiles", submissionService.files(id, FileCategory.CV));
model.addAttribute("reportFiles", submissionService.files(id, FileCategory.GENERATED_REPORT));
model.addAttribute("statuses", SubmissionStatus.values());
model.addAttribute("paymentStatuses", PaymentStatus.values());
model.addAttribute("emailEnabled", emailService.isEnabled());
model.addAttribute("emailMode", emailService.deliveryMode());
```

Eight model attributes are loaded before render. `emailEnabled` and `emailMode` are new — they drive the Email delivery status card in the right column.

The page uses a two-column Bootstrap grid: `col-lg-8` (data) / `col-lg-4` (actions). On mobile they stack vertically.

---

### LEFT COLUMN: Submission Data

#### Card 1: Submission Metadata

A Bootstrap definition list showing all key fields:

| Field | What to check |
|-------|---------------|
| Company | Who the client is |
| Contact | Name + email side by side |
| Vacancy | The job title being screened |
| Industry | Helps calibrate screening criteria |
| Package | Determines shortlist depth and delivery SLA |
| Shortlist size | Exact number of candidates to shortlist — do not exceed |
| Consent accepted | Should always be `Yes` |
| Time/Date of submission | When the clock started |
| Deadline | Auto-calculated — CUSTOM = +1 h, all others = +24 h |
| Report link | The `/reports/{token}` URL — opens in a new tab |

The report link opens in `target="_blank"`, letting you verify what the client will see without leaving the admin page.

---

#### Card 2: Job Description

```html
<pre th:text="${submission.jobDescriptionText} ?: 'Uploaded as file only.'"></pre>
```

Shows the pasted JD text, or `"Uploaded as file only."` if the client uploaded a file. The `<pre>` tag preserves whitespace and line breaks. `pre { white-space: pre-wrap }` prevents horizontal overflow.

---

#### Card 3: Notes

Same pattern as the JD card. The Elvis operator (`?:`) falls back to `"No additional notes."` if the field is null. For Custom package submissions, this card typically contains volume, urgency, and specialist requirements.

---

#### Card 4: Uploaded Files

A table of all uploaded files across all categories, plus a **Download CV ZIP** button at the top right.

| Column | Example | Notes |
|--------|---------|-------|
| Category | `CV` / `JOB_DESCRIPTION` / `GENERATED_REPORT` | What type of file |
| Original filename | `john-smith-cv.pdf` | Name the client gave it |
| File size | `142.3 KB` | `fileSize / 1024.0` formatted to 1 decimal |
| Download | [Download] | Individual file download |

The **Download CV ZIP** button hits `GET /admin/submissions/{id}/incoming.zip`, which streams only `FileCategory.CV` files as a ZIP named `{reference}-incoming.zip`.

---

### RIGHT COLUMN: Action Panel

The right column now has **five** cards.

---

#### Action Card 1: Status

Shows two badges — the current `submission.status` (grey) and `submission.paymentStatus` (blue).

A green success alert (`th:if="${paymentMessage}"`) appears here after "Admin override: mark paid manually" is clicked.

Six action forms are stacked vertically:

| Button | Style | POST endpoint |
|--------|-------|---------------|
| Mark as reviewing | `btn-outline-primary` | `/admin/submissions/{id}/status` with `status=REVIEWING` |
| Mark as processing | `btn-outline-primary` | `/admin/submissions/{id}/status` with `status=PROCESSING` |
| Mark reports ready | `btn-outline-primary` | `/admin/submissions/{id}/status` with `status=REPORTS_READY` |
| Mark payment pending | `btn-outline-primary` | `/admin/submissions/{id}/status` with `status=PAYMENT_PENDING` |
| Admin override: mark paid manually | **`btn-outline-danger`** | `/admin/submissions/{id}/mark-paid` |
| Send report ready email | `btn-outline-secondary` | `/admin/submissions/{id}/send-report-ready` |

**Important change:** "Mark paid manually" is now styled **danger red** and relabelled to make clear it is an administrative override for exceptional cases. Normal payment is now handled automatically by Stripe Checkout initiated from the client's reports page — the admin no longer needs to click this button for standard orders.

---

#### Action Card 2: Email Delivery *(new)*

```html
<div class="card p-4 mb-4">
    <h2 class="h5">Email delivery</h2>
    <p class="form-text mb-2">Mode: <span th:text="${emailMode}">Logging</span></p>
    <div class="alert alert-success py-2" th:if="${emailMessage}" th:text="${emailMessage}"></div>
    <div class="alert alert-warning py-2" th:if="${emailWarning}" th:text="${emailWarning}"></div>
    <p class="alert alert-warning py-2" th:if="${emailEnabled == false}">
        Email is disabled. Copy the report link and notify the client manually.
    </p>
</div>
```

This card permanently displays the current email delivery mode (`Logging` in development, `SMTP` in production). It also shows flash messages after the "Send report ready email" button is clicked:

- **Green alert** (`emailMessage`): "Reports ready email queued for delivery." — shown when `emailService.isEnabled()` is true
- **Yellow alert** (`emailWarning`): "Email is disabled. Copy the report link and notify the client manually." — shown when email is disabled

The persistent yellow alert (not a flash, always rendered) appears whenever `emailEnabled == false`, serving as a reminder that notifications will not reach the client automatically.

---

#### Action Card 3: Manual Payment Fallback *(repurposed)*

Previously called "Stripe payment link". Now labelled **"Manual payment fallback"** with updated helper text:

> "Normal payment now uses automatic Stripe Checkout from the client report page. Use this only for legacy links or exceptional manual handling."

The input and "Save legacy link" button still exist and function identically — they save a Stripe Payment Link URL to `submission.stripePaymentLink`. However, this is now a fallback mechanism only, not the primary payment path.

The primary payment path is the automated Stripe Checkout described in Section 6.

---

#### Action Card 4: Upload Generated Report

```html
<input class="form-control mb-2" type="file" name="reportFile" accept=".pdf,.csv" required>
<button class="btn btn-primary w-100">Upload report</button>
```

The `required` attribute is new — browsers will not submit the form without a file selected. The server also validates:

```java
if (reportFile == null || reportFile.isEmpty()) {
    redirectAttributes.addFlashAttribute("reportUploadError",
        "Choose a PDF or CSV report file before uploading.");
    return "redirect:/admin/submissions/" + id;
}
```

Two flash alerts appear above the file input:
- **Red alert** (`reportUploadError`): shown when the upload is attempted with no file
- **Green alert** (`reportUploadSuccess`): "Report uploaded successfully." — shown after a successful upload

Upload one file at a time. Each upload adds one `UploadedFile` record with `fileCategory = GENERATED_REPORT`. Repeat for all reports (up to 10).

---

## 5. EVERY ACTION EXPLAINED — END TO END

### Mark as Reviewing

**POST** → `/admin/submissions/{id}/status` with `status=REVIEWING`  
**Service:** `submissionService.updateStatus(id, REVIEWING)`  
**Changes:** `submission.status = REVIEWING`. No payment change. No email.  
**When:** When you open the submission and begin reviewing.

---

### Mark as Processing

**POST** → `/admin/submissions/{id}/status` with `status=PROCESSING`  
**Service:** `submissionService.updateStatus(id, PROCESSING)`  
**Changes:** `submission.status = PROCESSING`. No payment change. No email.  
**When:** When you have downloaded the files and started the external screening.

---

### Mark Reports Ready

**POST** → `/admin/submissions/{id}/status` with `status=REPORTS_READY`  
**Service:** `submissionService.updateStatus(id, REPORTS_READY)`  
**Changes:** `submission.status = REPORTS_READY`. If `paymentStatus == NOT_REQUIRED_YET`, also advances `paymentStatus = PAYMENT_PENDING`. No email.  
**When:** Use this to manually advance the status without uploading a file. Normally the status advances automatically when you upload a report.

---

### Mark Payment Pending

**POST** → `/admin/submissions/{id}/status` with `status=PAYMENT_PENDING`  
**Service:** `submissionService.updateStatus(id, PAYMENT_PENDING)`  
**Changes:** `submission.status = PAYMENT_PENDING` **and** `submission.paymentStatus = PAYMENT_PENDING`.  
**When:** Rarely needed — uploading a report advances payment status automatically.

---

### Admin Override: Mark Paid Manually *(danger button)*

**POST** → `/admin/submissions/{id}/mark-paid`  
**Controller:**
```java
submissionService.markPaid(id);
redirectAttributes.addFlashAttribute("paymentMessage", "Submission marked paid manually.");
```
**Service:**
```java
@Transactional
public void markPaid(Long id) {
    Submission submission = require(id);
    if (submission.getPaymentStatus() == PaymentStatus.PAID) { return; }
    submission.setPaymentStatus(PaymentStatus.PAID);
    submission.setStatus(SubmissionStatus.COMPLETED);
    submission.setPaidAt(Instant.now());
    eventPublisher.publishEvent(new PaymentConfirmedEvent(submission.getId()));
}
```
**Changes:** `paymentStatus = PAID`, `status = COMPLETED`, `paidAt = now()`. Publishes `PaymentConfirmedEvent` → after commit, `TransactionalEmailEventListener.onPaymentConfirmed()` fires → `emailService.sendPaymentConfirmedToClient()` sends a "payment confirmed, reports available" email.  
**Flash message:** Green "Submission marked paid manually." appears in the status card.  
**When:** Exceptional use only — waiving payment, confirming payment made outside Stripe, resolving a webhook failure. In normal operation Stripe's webhook calls `markPaidFromStripe()` automatically.

---

### Send Report Ready Email

**POST** → `/admin/submissions/{id}/send-report-ready`  
**Controller:**
```java
submissionService.sendReportsReady(id);
if (emailService.isEnabled()) {
    redirectAttributes.addFlashAttribute("emailMessage", "Reports ready email queued for delivery.");
} else {
    redirectAttributes.addFlashAttribute("emailWarning",
        "Email is disabled. Copy the report link and notify the client manually.");
}
```
**Service:**
```java
@Transactional
public void sendReportsReady(Long id) {
    require(id);
    eventPublisher.publishEvent(new ReportsReadyEvent(id));
}
```
After commit, `TransactionalEmailEventListener.onReportsReady()` fires → `emailService.sendReportsReadyToClient()`.

**In production (`SmtpEmailService`):** Sends an email with subject "Your screening reports are ready - {reference}" containing the `/reports/{token}` URL and a prompt to pay.  
**In development (`LoggingEmailService`):** Logs at INFO with a masked token (`sD9k...e8`).  
**Flash message:** Green if email enabled; yellow warning if disabled.

---

### Save Legacy Payment Link

**POST** → `/admin/submissions/{id}/payment-link`  
**Service:** `submissionService.updatePaymentLink(id, trim(stripePaymentLink))`  
**Changes:** `submission.stripePaymentLink` updated. No status change.  
**When:** Only for exceptional cases or testing. Normal payment uses the automated Stripe Checkout.

---

### Upload Report

**POST** → `/admin/submissions/{id}/reports` (multipart)  
**Controller:**
```java
if (reportFile == null || reportFile.isEmpty()) {
    redirectAttributes.addFlashAttribute("reportUploadError", "Choose a PDF or CSV...");
    return "redirect:/admin/submissions/" + id;
}
submissionService.uploadReport(id, reportFile);
redirectAttributes.addFlashAttribute("reportUploadSuccess", "Report uploaded successfully.");
```
**Service:**
```java
@Transactional
public void uploadReport(Long id, MultipartFile report) throws IOException {
    Submission submission = require(id);
    saveFile(submission, report, FileCategory.GENERATED_REPORT);
    submission.setStatus(SubmissionStatus.REPORTS_READY);
    if (submission.getPaymentStatus() == PaymentStatus.NOT_REQUIRED_YET) {
        submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
    }
}
```
**Changes:** New `UploadedFile` row with `fileCategory = GENERATED_REPORT`. `status = REPORTS_READY`. `paymentStatus = PAYMENT_PENDING` if was `NOT_REQUIRED_YET`.  
**Flash message:** Green "Report uploaded successfully." or red error if no file selected.

---

### Individual File Download

**GET** → `/admin/files/{fileId}/download`  
Loads the file from filesystem via `fileStorageService.loadAsResource()`. Streams as `application/octet-stream` attachment with RFC 5987 filename encoding.

---

### Download CV ZIP

**GET** → `/admin/submissions/{id}/incoming.zip`  
Streams all `FileCategory.CV` files as a ZIP named `{reference}-incoming.zip`. Uses `ZipOutputStream` writing directly to the HTTP response — no full-buffer in memory. Each ZIP entry uses the original client-provided filename.

---

## 6. THE PAYMENT FLOW — HOW IT WORKS NOW

Payment is now **fully automated** via Stripe Checkout. The admin's role in payment is reduced to uploading reports and optionally sending the report-ready email. The client pays themselves, and Stripe notifies the portal automatically.

### How It Works End to End

```
Admin uploads reports
        │
        ▼
Submission status → REPORTS_READY
Payment status   → PAYMENT_PENDING

Admin clicks "Send report ready email"
        │
        ▼
TransactionalEmailEventListener (AFTER_COMMIT)
        │
        ▼
SmtpEmailService.sendReportsReadyToClient()
Sends email to client:
  Subject: "Your screening reports are ready - {reference}"
  Body: includes /reports/{token} URL + prompt to pay

Client opens /reports/{token}
        │
        ▼
ReportAccessController.reportAccess()
  - amountPence calculated from StripeProperties by package type
  - hasReports checked (must be true for Pay button to show)
  - Template shows: "Amount due: GBP 99.00" + "Pay securely with Stripe" button

Client clicks "Pay securely with Stripe"
        │
        ▼
POST /reports/{accessToken}/checkout
        │
        ▼
ReportAccessController.checkout()
        │
        ▼
StripeCheckoutService.createCheckoutSession(submission)
  - Guards: must be PAYMENT_PENDING, must have reports, Stripe key must be configured
  - Builds SessionCreateParams:
      mode = PAYMENT
      paymentMethodType = CARD
      customerEmail = submission.contactEmail
      clientReferenceId = submission.reference
      successUrl = /reports/{token}?payment=success
      cancelUrl  = /reports/{token}?payment=cancelled
      metadata:
        submissionId        = submission.id
        submissionReference = submission.reference
        accessToken         = submission.accessToken
        packageType         = submission.packageType.name()
      lineItem:
        productName = "{PackageDisplayName} - {vacancyTitle}"
        currency    = gbp
        amount      = package price in pence
  - Session created with idempotency key "checkout-{reference}"
  - submissionService.recordCheckoutSession() saves stripeCheckoutSessionId + checkoutCreatedAt
        │
        ▼
Redirect to Stripe-hosted payment page (session.url())

Client pays on Stripe (card details, 3DS if required)

Stripe webhooks POST /webhooks/stripe
  Header: Stripe-Signature: t=...,v1=...
        │
        ▼
StripeWebhookController.stripeWebhook()
  - Passes payload + signature to StripeWebhookService.handleWebhook()
  - SignatureVerificationException → returns 400 Bad Request
  - Success → returns 200 OK
        │
        ▼
StripeWebhookService.handleWebhook()
  - Verifies HMAC signature using STRIPE_WEBHOOK_SECRET
  - Ignores all events except "checkout.session.completed"
  - Deserialises Session object
  - Calls handleCheckoutCompleted(session)
        │
        ▼
StripeWebhookService.handleCheckoutCompleted()
  Guards (log.warn + return if violated):
    - session.paymentStatus must be "paid"
    - metadata.submissionId must be present and parseable
    - submission must exist
    - metadata.submissionReference must match submission.reference
    - submission.paymentStatus must NOT already be PAID (idempotency)
        │
        ▼
SubmissionService.markPaidFromStripe(
    submissionId,
    session.getId(),           → stripeCheckoutSessionId
    session.getPaymentIntent(),→ stripePaymentIntentId
    session.getAmountTotal(),  → amountPaidPence
    session.getCurrency()      → currency
)
  - Sets paymentStatus = PAID
  - Sets status = COMPLETED
  - Sets paidAt = now()
  - Saves all Stripe payment fields
  - Publishes PaymentConfirmedEvent
        │
        ▼
TransactionalEmailEventListener.onPaymentConfirmed() (AFTER_COMMIT)
        │
        ▼
SmtpEmailService.sendPaymentConfirmedToClient()
  Subject: "Payment confirmed - your screening reports are available"
  Body: includes /reports/{token} download link

Client returns to /reports/{token}?payment=success
  (they were redirected here by Stripe after paying)
  - If webhook already processed: paymentStatus = PAID → downloads shown immediately
  - If webhook not yet processed (race): alert shown:
      "Payment received. We are confirming it with Stripe.
       Refresh this page in a moment if downloads do not appear immediately."
```

### Price Configuration

Prices are set in `application.yml` and can be overridden per environment:

```yaml
stripe:
  prices:
    quick-amount-pence:    ${STRIPE_QUICK_AMOUNT_PENCE:4900}     # £49.00
    standard-amount-pence: ${STRIPE_STANDARD_AMOUNT_PENCE:9900}  # £99.00
    premium-amount-pence:  ${STRIPE_PREMIUM_AMOUNT_PENCE:24900}  # £249.00
    custom-amount-pence:   ${STRIPE_CUSTOM_AMOUNT_PENCE:39900}   # £399.00
```

`StripeProperties.amountFor(packageType)` returns the correct amount for the given package using a switch expression.

### Required Environment Variables for Stripe

| Variable | Purpose |
|----------|---------|
| `STRIPE_SECRET_KEY` | Authenticates API calls to Stripe (e.g., `sk_live_...`) |
| `STRIPE_WEBHOOK_SECRET` | Verifies webhook HMAC signatures (e.g., `whsec_...`) |
| `PUBLIC_BASE_URL` | Used to build `successUrl` and `cancelUrl` (e.g., `https://yourportal.com`) |

If `STRIPE_SECRET_KEY` is empty, `StripeCheckoutService.createCheckoutSession()` throws `CheckoutNotAvailableException("Stripe checkout is not configured yet.")` — the client sees this as a friendly error on their reports page.

### Idempotency

The checkout session is created with idempotency key `"checkout-{reference}"`. If the same Stripe call is retried (network failure, double-click), Stripe returns the same session instead of creating a duplicate charge.

The webhook handler is also idempotent — if it fires twice for the same session, the second call exits early because `submission.paymentStatus == PAID` is already true.

---

## 7. THE EMAIL SYSTEM — HOW IT WORKS NOW

### Architecture: Event-Driven Emails

Emails no longer fire inside `SubmissionService` method calls. Instead, `SubmissionService` publishes Spring application events, and `TransactionalEmailEventListener` listens and sends emails **after the database transaction commits**. This ensures emails are never sent if the transaction rolls back.

```
SubmissionService.create()
    │  publishes SubmissionCreatedEvent
    │
SubmissionService.markPaid() / markPaidFromStripe()
    │  publishes PaymentConfirmedEvent
    │
SubmissionService.sendReportsReady()
    │  publishes ReportsReadyEvent
    │
    ↓ (DB transaction commits)
    ↓
TransactionalEmailEventListener (@TransactionalEventListener AFTER_COMMIT)
    ├── onSubmissionCreated() → sendSubmissionReceivedToAdmin()
    │                        → sendSubmissionConfirmationToClient()
    ├── onReportsReady()     → sendReportsReadyToClient()
    └── onPaymentConfirmed() → sendPaymentConfirmedToClient()
```

### The Four Emails

| Email | Trigger | Recipient | Subject |
|-------|---------|-----------|---------|
| Admin notification | New submission created | `PORTAL_ADMIN_EMAIL` | "New screening submission - {reference}" |
| Client confirmation | New submission created | Client contact email | "We received your screening request - {reference}" |
| Reports ready | Admin clicks "Send report ready email" | Client contact email | "Your screening reports are ready - {reference}" |
| Payment confirmed | Payment marked paid (manual or webhook) | Client contact email | "Payment confirmed - your screening reports are available" |

### Two Implementations

**`LoggingEmailService`** — active on all profiles except `prod` (`@Profile("!prod")`):
- Logs what would be sent at INFO level
- The access token is **masked** in log output: `sD9k...e8` (first 4 + last 4 chars). This was a security fix — the full token was previously logged.
- `isEnabled()` returns `true` (default), `deliveryMode()` returns `"Logging"`

**`SmtpEmailService`** — active only on `prod` profile (`@Profile("prod")`):
- Sends real MIME emails via `JavaMailSender`
- Subject lines and bodies are hardcoded text templates (no HTML — plain text only currently)
- Respects `PORTAL_EMAIL_ENABLED` flag — if `false`, logs a WARN and skips silently
- `PORTAL_ADMIN_EMAIL` is required for admin notifications — if blank, logs a WARN and skips
- `PORTAL_EMAIL_REPLY_TO` is optional — set a reply-to address if you want clients to reply to a different address than the sender
- Email failures are caught and logged as ERROR — they do not crash the request

### Admin Notification Body (SmtpEmailService)

```
New screening submission received.

Reference:   SUB-20260508-GPQJJF
Company:     Acme Healthcare Ltd
Contact:     Sarah Johnson
Contact email: sarah@acmehealthcare.com
Vacancy:     Senior Java Developer
Package:     Standard Screen
Shortlist size: 5
Industry:    Technology
Created:     2026-05-10 14:30

Admin link:
https://yourportal.com/admin/submissions/42
```

### Client Confirmation Body

```
Hello Sarah,

Your screening request has been received.

Reference: SUB-20260508-GPQJJF
Vacancy:   Senior Java Developer
Package:   Standard Screen

We will review the vacancy and candidate files, then notify you when the reports are ready.
Expected review window: Within 24 hours.

Thank you,
Recruiter Screening
```

### Reports Ready Body

```
Your screening reports are ready.

Vacancy:   Senior Java Developer
Reference: SUB-20260508-GPQJJF

Open the secure link below to complete payment and access your reports:
https://yourportal.com/reports/sD9kXmE3qRvLpW7nJyCzA4fBoUhT1Ig2vMxKe8

Reports are human-reviewed decision-support outputs for your hiring process.
```

### Payment Confirmed Body

```
Payment confirmed.

You can now download your screening reports using the secure link below:
https://yourportal.com/reports/sD9kXmE3qRvLpW7nJyCzA4fBoUhT1Ig2vMxKe8

Thank you,
Recruiter Screening
```

### Required Environment Variables for Email

| Variable | Purpose | Required? |
|----------|---------|-----------|
| `PORTAL_EMAIL_ENABLED` | Set `true` to send real emails | Yes (false = no emails) |
| `PORTAL_EMAIL_FROM` | Sender address (e.g., `no-reply@yourportal.com`) | Yes |
| `PORTAL_EMAIL_FROM_NAME` | Sender display name (e.g., `Recruiter Screening`) | Yes |
| `PORTAL_ADMIN_EMAIL` | Where admin notifications go | Yes (if blank, skipped) |
| `PORTAL_EMAIL_REPLY_TO` | Reply-to address | Optional |
| `MAIL_HOST` | SMTP host (default: `smtp.resend.com`) | Yes |
| `MAIL_PORT` | SMTP port (default: `587`) | Yes |
| `MAIL_USERNAME` | SMTP username (default: `resend`) | Yes |
| `MAIL_PASSWORD` | SMTP password / API key | Yes |

---

## 8. THE STATUS SYSTEM EXPLAINED

### SubmissionStatus — The Workflow Status

```
SUBMITTED
    │ Admin opens and starts reviewing
    ▼
REVIEWING
    │ Admin downloads CVs, starts external screening
    ▼
PROCESSING
    │ Admin uploads generated report (automatic transition)
    ▼
REPORTS_READY
    │ Stripe webhook fires after client pays (automatic transition)
    ▼
COMPLETED
    │ (optional) Admin archives
    ▼
ARCHIVED
```

`PAYMENT_PENDING` is also a valid status that can be set explicitly, but normal workflow jumps from `REPORTS_READY` directly to `COMPLETED` via the webhook.

### PaymentStatus — The Payment Lifecycle

```
NOT_REQUIRED_YET
    │ Admin uploads a report (automatic)
    ▼
PAYMENT_PENDING       ← client can initiate Stripe Checkout from reports page
    │ Stripe webhook fires after payment (automatic)
    │ OR admin clicks "Admin override: mark paid manually"
    ▼
PAID                  ← downloads unlocked
```

### Side-Effects Table

| Action | SubmissionStatus | PaymentStatus | Email fired |
|--------|-----------------|---------------|-------------|
| Client submits form | → `SUBMITTED` | → `NOT_REQUIRED_YET` | Admin notification + Client confirmation |
| Admin marks REVIEWING | → `REVIEWING` | — | None |
| Admin marks PROCESSING | → `PROCESSING` | — | None |
| Admin uploads report (first time) | → `REPORTS_READY` | → `PAYMENT_PENDING` | None |
| Admin clicks "Send report ready email" | — | — | Reports ready email to client |
| Stripe webhook fires (payment complete) | → `COMPLETED` | → `PAID` | Payment confirmed email to client |
| Admin clicks "Admin override: mark paid manually" | → `COMPLETED` | → `PAID` | Payment confirmed email to client |

---

## 9. THE DEADLINE CALCULATION

```java
Duration deadlineWindow = submission.getPackageType() == PackageType.CUSTOM
        ? Duration.ofHours(1)
        : Duration.ofHours(24);
model.addAttribute("submissionDeadline",
        submission.getCreatedAt().plus(deadlineWindow));
```

| Package | Deadline window | Example |
|---------|----------------|---------|
| QUICK | +24 hours | Submitted 14:30 → Deadline 14:30 next day |
| STANDARD | +24 hours | Submitted 14:30 → Deadline 14:30 next day |
| PREMIUM | +24 hours | Submitted 14:30 → Deadline 14:30 next day |
| CUSTOM | +1 hour | Submitted 14:30 → Deadline 15:30 same day |

The deadline is purely informational — the system does not send reminders or highlight overdue submissions in red. This is an improvement opportunity.

---

## 10. FILE DOWNLOADS EXPLAINED

### Individual File Download

`GET /admin/files/{fileId}/download`

Fetches `UploadedFile` from DB, resolves the filesystem path via `storagePath`, streams as `application/octet-stream`. Uses RFC 5987 `filename*=UTF-8''...` header encoding so non-ASCII filenames (e.g., candidate names with accents) download correctly.

### ZIP Download

`GET /admin/submissions/{id}/incoming.zip`

Queries only `FileCategory.CV` files. Streams them into a `ZipOutputStream` writing directly to the HTTP response — never fully buffered in memory. Each entry is named using the original client filename. The ZIP is named `{reference}-incoming.zip`.

**Known issue:** If two CVs share the same original filename (e.g., both `cv.pdf`), the ZIP has duplicate entry names. Most unzip tools silently overwrite the first with the second. Fix: prefix entries with an index counter.

---

## 11. THE REPORT UPLOAD FLOW

```
POST /admin/submissions/{id}/reports
  │
  ▼ AdminController checks file is not empty
  │  (empty → flash error, redirect back)
  │
  ▼ SubmissionService.uploadReport()          [transaction begins]
  │
  ├─► FileStorageService.store(submission, report, GENERATED_REPORT)
  │       Validates, generates UUID filename, creates folder
  │       uploads/{reference}/reports/{uuid}.pdf
  │       Path-traversal guard applied
  │       Returns UploadedFile entity
  │
  ├─► uploadedFileRepository.save(uploadedFile)
  │       INSERT into portal_uploaded_files
  │
  ├─► submission.status = REPORTS_READY
  │
  └─► if paymentStatus == NOT_REQUIRED_YET:
          submission.paymentStatus = PAYMENT_PENDING
                                                   [transaction commits]
  │
  ▼ Flash attribute "reportUploadSuccess" added
  ▼ redirect:/admin/submissions/{id}
```

File operations are not transactional — if the DB insert fails after the file is written, the file remains on disk (orphaned). There is no automatic cleanup.

---

## 12. HOW ADMINCONTROLLER TALKS TO SUBMISSIONSERVICE

```
AdminController
│
├── submissions()          → submissionService.findAll()
├── detail()               → submissionService.require(id)
│                          → submissionService.files(id) × 3
│                          → emailService.isEnabled()
│                          → emailService.deliveryMode()
├── updateStatus()         → submissionService.updateStatus(id, status)
├── updatePaymentLink()    → submissionService.updatePaymentLink(id, link)
├── markPaid()             → submissionService.markPaid(id)
├── uploadReport()         → submissionService.uploadReport(id, file)
├── sendReportReady()      → submissionService.sendReportsReady(id)
│                          → emailService.isEnabled() (for flash message)
├── downloadIncomingZip()  → submissionService.require(id)
│                          → submissionService.files(id, CV)
│                          → fileStorageService.resolve(file)
└── downloadFile()         → uploadedFileRepository.findById(fileId) [direct]
                           → fileStorageService.loadAsResource(file)
```

`AdminController` now injects `EmailService` to check `isEnabled()` and `deliveryMode()` for the detail page and the "Send report ready email" flash message. This is read-only — the actual email is published via the event system in `SubmissionService`.

**Redirect-after-POST:** Every POST handler ends with `return "redirect:/admin/submissions/" + id`, preventing duplicate actions on browser refresh.

**Flash attributes (`RedirectAttributes`):** Used by `markPaid()`, `uploadReport()`, and `sendReportReady()` to pass one-time messages through the redirect. Flash attributes live in the session for exactly one request then are cleared — they cannot persist across multiple page loads.

---

## 13. SECURITY — HOW ADMIN ROUTES ARE PROTECTED

```java
.authorizeHttpRequests(auth -> auth
    .requestMatchers(
        "/", "/pricing", "/submit",
        "/submission/success/**",
        "/reports/**",
        "/webhooks/stripe",          // NEW — Stripe needs to POST here without a session
        "/example-*.html",
        "/admin/login"
    ).permitAll()
    .requestMatchers("/admin/**").hasRole("ADMIN")
    .anyRequest().denyAll()
)
.csrf(csrf -> csrf.ignoringRequestMatchers("/webhooks/stripe"))  // NEW
```

**`/webhooks/stripe`** is now a public route. Stripe's servers POST here without a browser session or CSRF token. CSRF protection is explicitly disabled for this path. Security is provided instead by HMAC signature verification in `StripeWebhookService` using `STRIPE_WEBHOOK_SECRET`.

**`/reports/**`** is public — clients access these routes with no login. Security on these routes is provided by the 43-character cryptographically-random access token embedded in the URL. Additionally:
- Report downloads (`/reports/{token}/files/{fileId}`) require `paymentStatus == PAID`
- File ownership is verified (`findByIdAndSubmissionIdAndFileCategory`) preventing cross-submission access
- Invalid access tokens now return **404** (fixed from the previous 500 — `requireSubmissionByToken()` now catches `NoSuchElementException` and throws `ResponseStatusException(NOT_FOUND, ...)`)

---

## 14. COMPLETE ADMIN WORKFLOW — STEP BY STEP

### Step 1: New Submission Arrives

You receive an email at `PORTAL_ADMIN_EMAIL`:
> Subject: "New screening submission - SUB-20260510-ABCDEF"

The body includes company, contact, vacancy, package, created time, and a direct admin link.

If email is not yet configured, check `/admin/submissions` regularly for new rows at the top with status `SUBMITTED`.

---

### Step 2: Open and Review

Click "Details". Read everything:
- **Vacancy** and **Industry** — core screening context
- **Package** and **Shortlist size** — governs output depth
- **Deadline** — CUSTOM = 1 hour, all others = 24 hours
- **Job description** and **Notes** — your screening inputs
- **Uploaded files** — confirm CVs are present

---

### Step 3: Mark as Reviewing

Click **Mark as reviewing**. Status becomes `REVIEWING`.

---

### Step 4: Download Files

Click **Download CV ZIP**. If a JD file was uploaded (visible in the files table as `JOB_DESCRIPTION`), click its Download button too. If the JD was pasted as text, copy it from the Job description card.

---

### Step 5: Run External Screening

Open your screening tool with the JD and CVs. Run the analysis. Produce 1–10 PDF report files (summary report + per-candidate reports ± ranking CSV).

---

### Step 6: Mark as Processing (optional)

Click **Mark as processing** if screening takes time and you want status to reflect the current state.

---

### Step 7: Upload Reports

Return to the submission detail page. For each report file:
1. Click the file input in the **Upload generated report** card
2. Select the PDF
3. Click **Upload report**
4. Wait for the green "Report uploaded successfully." confirmation and page reload
5. Repeat for each report

After the first upload, status becomes `REPORTS_READY` and payment status becomes `PAYMENT_PENDING`. The client can now initiate payment from their reports page.

---

### Step 8: Notify the Client

Click **Send report ready email**.

- **With email enabled (production):** `SmtpEmailService` sends the client an email with the reports link and payment prompt. Green flash message confirms delivery.
- **With email disabled (development):** Yellow flash message reminds you to notify manually. Copy the **Report link** from the metadata card and email the client directly.

---

### Step 9: Stripe Handles Payment Automatically

The client opens their reports link. They see the amount due and a "Pay securely with Stripe" button. They click it, are redirected to Stripe Checkout, complete payment. Stripe fires a webhook to `/webhooks/stripe`. The portal verifies the signature, looks up the submission by `submissionId` metadata, marks it paid, records payment details, and sends the client a payment-confirmed email. The client's page shows download buttons.

**You do not need to do anything during this step.** Monitor your Stripe dashboard to confirm payments are landing.

---

### Step 10: Verify (Optional)

Open the **Report link** from the detail page in a new tab. Confirm you see "Payment confirmed. Download your reports below." with working download buttons.

---

### Step 11: Admin Override (Exceptional Cases Only)

If a client paid outside Stripe, the webhook failed, or you are waiving payment, click **Admin override: mark paid manually** (the red button). This sets `PAID` + `COMPLETED` and sends the payment-confirmed email.

---

## 15. WHAT EACH STATUS MEANS IN PRACTICE

### Submission Status

| Status | Meaning | Admin action needed |
|--------|---------|---------------------|
| `SUBMITTED` | New, not yet reviewed | Open and start reviewing |
| `REVIEWING` | Being looked at | Download files |
| `PROCESSING` | External screening running | Complete and upload reports |
| `REPORTS_READY` | Reports uploaded | Send report-ready email |
| `PAYMENT_PENDING` | Explicitly flagged | Usually set automatically |
| `COMPLETED` | Paid, reports available | Nothing — done |
| `ARCHIVED` | No further action | Nothing |

### Payment Status

| Status | Meaning | Client impact |
|--------|---------|---------------|
| `NOT_REQUIRED_YET` | Reports not uploaded | No payment prompt |
| `PAYMENT_PENDING` | Reports ready, awaiting payment | "Pay securely with Stripe" button shown |
| `PAID` | Payment confirmed | Download buttons shown |

---

## 16. THE SUBMISSION ENTITY — PAYMENT FIELDS

The `Submission` entity now carries a full payment audit trail:

| Field | Type | Set by | Contains |
|-------|------|--------|---------|
| `stripePaymentLink` | String | Admin (legacy fallback) | Manual Stripe Payment Link URL |
| `stripeCheckoutSessionId` | String | `recordCheckoutSession()` / `markPaidFromStripe()` | Stripe Checkout Session ID (e.g., `cs_live_...`) |
| `stripePaymentIntentId` | String | `markPaidFromStripe()` | Stripe Payment Intent ID (e.g., `pi_...`) |
| `amountPaidPence` | Long | `markPaidFromStripe()` | Amount paid in pence (e.g., `9900` = £99.00) |
| `currency` | String | `markPaidFromStripe()` | Currency code (e.g., `gbp`) |
| `paidAt` | Instant | `markPaid()` / `markPaidFromStripe()` | Timestamp of payment confirmation |
| `checkoutCreatedAt` | Instant | `recordCheckoutSession()` | Timestamp of checkout session creation |

These fields are stored on the DB row but are not currently surfaced in the admin UI. They are available for reporting, audit, or customer support purposes by querying the database directly.

---

## 17. KNOWN GAPS AND ISSUES

### No "Archive" button in the UI

`ARCHIVED` exists in the enum but there is no archive button on the detail page. Setting it requires extending the status buttons.

### No confirmation dialog on the "Mark paid manually" button

The danger-styled button fires immediately. A JavaScript `confirm()` prompt would prevent accidental clicks.

### Status buttons always visible regardless of current state

All buttons are always shown. You can move a `COMPLETED` submission back to `REVIEWING`. The service layer accepts any transition. A future improvement would conditionally show only contextually appropriate buttons.

### No pagination on the submissions list

`findAll()` returns all submissions. As volume grows this query will slow. Add Spring Data JPA pagination.

### ZIP has duplicate filename risk

If two CVs were uploaded with identical original filenames, the ZIP has duplicate entries. Prefix with an index counter to fix.

### Webhook requires STRIPE_WEBHOOK_SECRET to be configured

If `STRIPE_WEBHOOK_SECRET` is empty, every webhook call is rejected with 400. The guard is defensive but it means a misconfigured deployment silently fails to process payments via webhook — the admin would need to manually mark submissions paid.

### Email failures are silent to the admin

If SMTP delivery fails, an ERROR is logged but the admin sees no indication on the UI that the notification failed. An email delivery status field on the submission would help track this.

### Report files visible to admin but not filterable in UI

The admin files table shows all categories mixed together. For submissions with many reports, it can be hard to distinguish. A category filter or section separator would help.
