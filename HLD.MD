# High-Level Architecture & Design Review
## Recruiter Screening Portal — Complete Technical Reference

**Version:** 2.0  
**Date:** 2026-05-11  
**Author:** Architecture Review — Principal Engineering Perspective  
**Audience:** Product Owner / Developer / Architect / Future Maintainer

---

## TABLE OF CONTENTS

1. [Executive Summary](#1-executive-summary)
2. [High-Level Architecture (HLD)](#2-high-level-architecture-hld)
3. [User Journeys](#3-user-journeys)
4. [Project Structure Review](#4-project-structure-review)
5. [Controller Analysis](#5-controller-analysis)
6. [Service Layer Analysis](#6-service-layer-analysis)
7. [Entity + Database Model Review](#7-entity--database-model-review)
8. [File Storage Architecture](#8-file-storage-architecture)
9. [Security Review](#9-security-review)
10. [Thymeleaf + UI Analysis](#10-thymeleaf--ui-analysis)
11. [Payment Flow Review](#11-payment-flow-review)
12. [Email Flow Review](#12-email-flow-review)
13. [Configuration + Properties Review](#13-configuration--properties-review)
14. [Deployment + Operations Review](#14-deployment--operations-review)
15. [Code Quality Review](#15-code-quality-review)
16. [Future Evolution Roadmap](#16-future-evolution-roadmap)
17. [Alignment Review](#17-alignment-review)
18. [Final Recommendations](#18-final-recommendations)
19. [Admin Login & Features](#19-admin-login--features)
20. [Simplified Mental Model](#20-simplified-mental-model)

---

## 1. EXECUTIVE SUMMARY

### What This Application Does

The Recruiter Screening Portal is a **client-facing intake system** for a recruiter-as-a-service business. Clients (recruiters, hiring managers, agencies) visit the portal, submit a vacancy with candidate CVs and a job description, and wait for a human-reviewed, AI-assisted shortlist report to be delivered back to them.

The application does **not** run any AI screening itself. It is a **managed intake and delivery portal** — the screening work happens outside the system (using separate tooling), and the admin uploads the finished reports back through the portal's admin interface.

### Who Uses It

| User | Role | Access |
|------|------|--------|
| **Client (recruiter/hiring manager)** | Submits vacancy + CVs, pays for reports, downloads reports | Public portal — no login required |
| **Admin (the service operator)** | Reviews submissions, uploads reports, manages payment, controls status workflow | Protected admin area — requires login |

### The Two Systems: Portal vs. Engine

This is a critical distinction.

| | Public Portal (This App) | Private Engine (Separate) |
|---|---|---|
| **What it is** | Client-facing intake and delivery web app | The AI-assisted screening tool run by the operator |
| **Who sees it** | Clients via the internet | Only the operator, locally |
| **What it handles** | Submission intake, file uploads, status workflow, payment gating, report delivery | Actual CV analysis, candidate scoring, report generation |
| **How they connect** | Admin downloads CVs from portal, runs engine, uploads reports back to portal | Not directly integrated — manual hand-off |
| **Deployment** | Public internet (Railway, Render, etc.) | Local machine or private environment |

Think of it like a **post office and a factory**: the portal is the post office window (clients drop off and collect), and the engine is the factory floor (where the actual work happens). They are intentionally separate, keeping the public-facing system simple and the processing tools private.

### Major Workflows

1. **Client submission:** client fills out the form, uploads CVs + JD, presses submit.
2. **Admin review:** admin sees the new submission, downloads files, runs screening externally.
3. **Report upload:** admin uploads the finished report files back into the portal.
4. **Payment:** client pays through Stripe Checkout from the report access page.
5. **Report delivery:** Stripe webhook marks the submission paid; client's access link now allows report downloads.

### The Problem It Solves

Manual CV screening is slow, inconsistent, and biased. This portal allows a recruiter (or service operator) to receive structured candidate batches from clients, process them with AI assistance, and return professional screening reports — all through a clean self-service interface rather than email chains.

---

## 2. HIGH-LEVEL ARCHITECTURE (HLD)

### System Overview

```
┌─────────────────────────────────────────────────────────────────────────┐
│                         PUBLIC INTERNET                                  │
│                                                                          │
│  ┌──────────────────┐        ┌─────────────────────────────────────┐   │
│  │   Client Browser │        │    Admin Browser (Operator)          │   │
│  │  (Recruiter /    │        │    (Protected /admin/* routes)       │   │
│  │  Hiring Manager) │        └──────────────┬──────────────────────┘   │
│  └────────┬─────────┘                       │                           │
│           │                                 │                           │
└───────────┼─────────────────────────────────┼───────────────────────────┘
            │                                 │
            ▼                                 ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                    SPRING BOOT APPLICATION                               │
│                    (recruiter-portal, port 8080)                         │
│                                                                          │
│  ┌──────────────────────────────────────────────────────────────────┐   │
│  │                    SPRING SECURITY FILTER CHAIN                   │   │
│  │   Public: /, /pricing, /submit, /reports/**, /submission/**      │   │
│  │   Protected: /admin/** (ROLE_ADMIN via form login)               │   │
│  └──────────────────────────────────────────────────────────────────┘   │
│                                                                          │
│  ┌──────────────────┐  ┌────────────────────┐  ┌───────────────────┐   │
│  │  HomeController  │  │  AdminController   │  │ReportAccessCtrl   │   │
│  │  /               │  │  /admin/**         │  │/reports/**        │   │
│  │  /submit         │  │                    │  │                   │   │
│  │  /pricing        │  │                    │  │                   │   │
│  └────────┬─────────┘  └─────────┬──────────┘  └─────────┬─────────┘   │
│           │                      │                        │              │
│           └──────────────┬───────┘────────────────────────┘              │
│                          ▼                                               │
│  ┌────────────────────────────────────────────────────────────────────┐  │
│  │                     SubmissionService                               │  │
│  │  create() / findAll() / updateStatus() / markPaid() / files() /   │  │
│  │  uploadReport() / sendReportsReady()                               │  │
│  └──────────┬────────────────────────┬──────────────────────┬─────────┘  │
│             │                        │                      │            │
│             ▼                        ▼                      ▼            │
│  ┌──────────────────┐   ┌───────────────────────┐  ┌───────────────┐   │
│  │ SubmissionRepo   │   │  FileStorageService   │  │ EmailService  │   │
│  │ UploadedFileRepo │   │  (LocalFileStorage    │  │ Logging/SMTP │   │
│  │  (JPA / H2 / PG) │   │   ServiceImpl)        │  │ by profile)  │   │
│  └──────────┬───────┘   └──────────┬────────────┘  └───────────────┘   │
│             │                      │                                    │
└─────────────┼──────────────────────┼────────────────────────────────────┘
              │                      │
              ▼                      ▼
   ┌──────────────────┐   ┌──────────────────────┐
   │  H2 / PostgreSQL │   │  Local Filesystem     │
   │  Database        │   │  ./uploads/           │
   │  (Two tables)    │   │  {ref}/incoming/      │
   │                  │   │  {ref}/reports/       │
   └──────────────────┘   └──────────────────────┘
```

### Frontend Architecture

The frontend is **server-side rendered HTML** using **Thymeleaf** templates. There is no JavaScript framework (no React, Vue, Angular). Bootstrap 5.3 is loaded from a CDN for layout and styling.

A small amount of vanilla JavaScript exists in `submit.html` to:
- Dynamically update the shortlist size options when the user changes the package type
- Show/hide the job description paste vs. file upload panels
- Show a client-side warning if the CV file count exceeds the server limit

This is the right approach for an MVP: zero build toolchain, no npm, no bundler. The page loads fast and is fully functional with JavaScript disabled (except for the dynamic package UI enhancements).

### Backend Architecture

The application follows a classic **Spring MVC layered architecture**:

```
Browser Request
     │
     ▼
Spring Security Filter (authentication + route protection)
     │
     ▼
Controller Layer (HomeController / AdminController / ReportAccessController)
│  - HTTP request/response binding
│  - Form validation orchestration
│  - Template rendering
     │
     ▼
Service Layer (SubmissionService)
│  - Business logic
│  - Orchestration of repositories + file storage + email
│  - Transaction boundaries
     │
     ├──────────────────────────────────────┐
     ▼                                      ▼
Repository Layer                     FileStorageService
(Spring Data JPA)                    (LocalFileStorageService)
     │                                      │
     ▼                                      ▼
Database (H2 / PostgreSQL)           Local Filesystem (uploads/)
```

### Database Architecture

Two tables exist:

- `portal_submissions` — the core record for each client submission
- `portal_uploaded_files` — every file (CV, JD, or report) attached to a submission

The database/email setup is configured with multiple profiles:
- **Default / mailtrap:** H2 in-memory (wiped on restart) plus real SMTP through Mailtrap for production-like local testing
- **persistent-h2:** H2 file-based (survives restarts) — for extended local testing
- **prod:** PostgreSQL — for real deployments

### Security Architecture

```
Public Routes                   Protected Routes
─────────────────────           ────────────────────────────
/                               /admin/**
/pricing                           │
/submit                            └── Spring Security Form Login
/submission/success/**                  └── InMemoryUserDetailsManager
/reports/**                              (single admin user, BCrypt encoded)
/example-*.html
/admin/login
```

The `/reports/{accessToken}` route is public by URL, but access-controlled by the 43-character cryptographically-random token embedded in the URL. This is a **capability-based access model** — possession of the token is equivalent to permission.

Report downloads additionally require `paymentStatus == PAID`, enforced in `ReportAccessController`.

### File Storage Architecture

```
./uploads/                        (storage root, configurable)
  └── SUB-20260508-GPQJJF/        (submission reference as folder)
        ├── incoming/             (client-uploaded CVs and JDs)
        │     ├── 3c7b9e71-....pdf   (UUID-renamed original file)
        │     └── cab2501a-....docx
        └── reports/              (admin-uploaded generated reports)
              └── report-shortlist.pdf
```

UUID renaming prevents filename collision and path traversal attacks. The original filename is preserved in the database. The `storagePath` column stores a relative path from the storage root (e.g., `SUB-20260508-GPQJJF/incoming/uuid.pdf`).

---

## 3. USER JOURNEYS

### A. Client Submission Journey

The client visits the portal, selects a screening package, fills in vacancy details, uploads candidate files, and submits.

```
Client Browser                 HomeController              SubmissionService
     │                              │                           │
     │  GET /                       │                           │
     │──────────────────────────────>                           │
     │  200 OK (index.html)         │                           │
     │<──────────────────────────────                           │
     │                              │                           │
     │  GET /submit                 │                           │
     │──────────────────────────────>                           │
     │  200 OK (submit.html         │                           │
     │  + empty SubmissionForm)     │                           │
     │<──────────────────────────────                           │
     │                              │                           │
     │  POST /submit                │                           │
     │  (multipart form data)       │                           │
     │──────────────────────────────>                           │
     │                              │  Bean Validation          │
     │                              │  @Valid on SubmissionForm │
     │                              │──────────────────────────>│ create(form)
     │                              │                           │
     │                              │                           │ generateReference()
     │                              │                           │ generateToken()
     │                              │                           │ save Submission
     │                              │                           │ store JD file
     │                              │                           │ store CV files (loop)
     │                              │                           │ emailService.sendAdmin()
     │                              │                           │ emailService.sendClient()
     │                              │<──────────────────────────│ return Submission
     │                              │                           │
     │  302 redirect                │                           │
     │  /submission/success/SUB-... │                           │
     │<──────────────────────────────                           │
     │                              │                           │
     │  GET /submission/success/... │                           │
     │──────────────────────────────>                           │
     │  200 OK (submission-success  │                           │
     │  .html with reference)       │                           │
     │<──────────────────────────────                           │
```

**State after submission:**
- `Submission.status = SUBMITTED`
- `Submission.paymentStatus = NOT_REQUIRED_YET`
- Files saved to `uploads/{reference}/incoming/`
- `UploadedFile` records saved in DB

**Pages visited:** `/` → `/pricing` (optional) → `/submit` → `/submission/success/{reference}`

**Validation layers:**
1. HTML5 `required` attributes (client-side, bypassable)
2. Bean Validation annotations on `SubmissionForm` (`@NotNull`, `@NotBlank`, `@Email`)
3. Custom `@AssertTrue` on `isJobDescriptionProvided()` — ensures text OR file
4. Manual `validateUploads()` in `HomeController` — file type and count checks

**What could go wrong:**
- Validation failure → form re-shown with error messages, no files saved
- IOException during file storage → exception propagates up (currently unhandled — will show Spring's default error page)
- Missing CV file → rejected with "Upload at least one CV file"

---

### B. Admin Review Journey

```
Admin Browser              AdminController          SubmissionService
     │                          │                        │
     │  GET /admin/submissions  │                        │
     │──────────────────────────>                        │
     │                          │  findAll()             │
     │                          │────────────────────────>
     │                          │<────────────────────────
     │  200 OK (submissions     │                        │
     │  table with all records) │                        │
     │<──────────────────────────                        │
     │                          │                        │
     │  GET /admin/submissions/{id}  │                   │
     │──────────────────────────────>                    │
     │                          │  require(id)           │
     │                          │  files(id, CV)         │
     │                          │  files(id, REPORT)     │
     │                          │────────────────────────>
     │  200 OK (detail page     │<────────────────────────
     │  with files, status ctrl │                        │
     │  payment, report upload) │                        │
     │<──────────────────────────                        │
     │                          │                        │
     │  Admin clicks "Download ZIP"                      │
     │  GET /admin/submissions/{id}/incoming.zip         │
     │──────────────────────────>                        │
     │                          │  streams ZIP to browser│
     │<──────────────────────────                        │
```

**What the admin sees on the detail page:**
- All submission metadata (company, contact, vacancy, package, notes)
- JD text (or note that it was uploaded as a file)
- List of all uploaded files with individual download links
- ZIP download button for all CVs
- State-aware action buttons: Start review, Start screening, Send report ready email, Admin override mark paid
- Manual payment fallback panel for exceptional legacy/offline payment handling
- Report upload form, enabled only after screening has started
- Client's report access link (for sharing or reference)

---

### C. Report Generation Journey

This happens **outside** the portal (the private engine), but the admin's half-journey within the portal is:

```
Admin:
1. Downloads CVs via /admin/submissions/{id}/incoming.zip
2. Runs external AI screening tool with CVs + JD
3. Generates report documents (PDFs, etc.)
4. Returns to portal admin
5. POST /admin/submissions/{id}/reports  (uploads report file)
   → SubmissionService.uploadReport()
   → saves UploadedFile with category = GENERATED_REPORT
   → sets submission.status = REPORTS_READY
   → sets paymentStatus = PAYMENT_PENDING (if not already paid)
6. Optionally uploads multiple report files (each call adds one)
7. POST /admin/submissions/{id}/send-report-ready
   → triggers emailService.sendReportsReadyToClient()
   → email contains the /reports/{accessToken} URL
```

**State transitions during this journey:**
```
SUBMITTED → REVIEWING → PROCESSING → REPORTS_READY
                                           │
                              paymentStatus changes to PAYMENT_PENDING
```

The admin detail page makes these transitions state-aware. Invalid actions stay visible but disabled, and the backend rejects stale or out-of-order POSTs. Uploading the first generated report replaces the older separate "mark reports ready" and "mark payment pending" actions.

---

### D. Payment Journey

The payment flow is automated through Stripe Checkout and a signed Stripe webhook. The success URL never unlocks reports by itself.

```
Admin Side:
1. Uploads generated reports
2. Sends "report ready" email, which directs client to /reports/{token}

Client Side:
3. Client opens /reports/{accessToken}
4. Sees "Payment required before downloads are available"
5. Clicks "Pay securely with Stripe"
6. Portal creates a Stripe Checkout Session and redirects to Stripe
7. Client pays on Stripe's hosted checkout page

Stripe/Webhook Side:
8. Stripe sends checkout.session.completed to /webhooks/stripe
9. Portal verifies Stripe-Signature and metadata
10. SubmissionService.markPaidFromStripe()
    → sets paymentStatus = PAID
    → sets status = COMPLETED
    → records Stripe session/payment details
11. Client can now download reports
```

The manual admin payment override remains as a fallback for bank transfer, goodwill access, testing, or webhook failure. It is enabled only after reports are uploaded and payment is pending.

---

### E. Report Download Journey

```
Client Browser              ReportAccessController         FileStorageService
     │                             │                            │
     │  GET /reports/{token}       │                            │
     │─────────────────────────────>                            │
     │                             │  requireByToken(token)     │
     │                             │  finds Submission by token │
     │                             │  files(id, GENERATED_REPORT)
     │  200 OK (reports-access     │                            │
     │  .html)                     │                            │
     │  IF paid: shows download    │                            │
     │    buttons for each report  │                            │
     │  IF not paid: shows payment │                            │
     │    message + Stripe link    │                            │
     │<─────────────────────────────                            │
     │                             │                            │
     │  (after payment marked PAID by Stripe webhook or override)│
     │                             │                            │
     │  GET /reports/{token}/files/{fileId}                     │
     │─────────────────────────────>                            │
     │                             │  requireByToken(token)     │
     │                             │  checks paymentStatus==PAID│
     │                             │  verifies fileId belongs   │
     │                             │  to this submission        │
     │                             │────────────────────────────>
     │                             │  loadAsResource(file)      │
     │                             │<────────────────────────────
     │  200 OK (binary PDF stream) │                            │
     │<─────────────────────────────                            │
```

**Security checks on download:**
1. Token must exist in DB (`requireByToken` throws 404 if not)
2. Payment status must be `PAID` (throws 403 FORBIDDEN if not)
3. File must belong to this submission AND be category GENERATED_REPORT (throws 403 if not)

This three-layer check prevents:
- Guessing file IDs across submissions
- Downloading before paying
- Accessing admin-uploaded CVs via the client report URL

---

### F. Failure / Error Journeys

**Invalid form submission:**
- Bean Validation fails → `BindingResult.hasErrors()` → returns `"submit"` view with `submissionForm` model attribute
- Thymeleaf renders `th:errors` fields inline below each input

**File not found on disk:**
- `LocalFileStorageService.loadAsResource()` throws `IllegalArgumentException("File is not readable.")`
- No global exception handler in the application → Spring Boot's default error page (/error)
- **Risk:** client sees a generic 500 error with no context

**Invalid access token:**
- `submissionRepository.findByAccessToken(token).orElseThrow()` → throws `NoSuchElementException`
- Spring Boot maps this to a 500 error (not a 404) — **this is a bug / UX issue**

**Download of wrong file:**
- `findByIdAndSubmissionIdAndFileCategory` returns empty → `ResponseStatusException(FORBIDDEN)` → 403 page

---

## 4. PROJECT STRUCTURE REVIEW

```
com.recruiter
├── RecruiterApplication.java          ← Spring Boot entry point
└── portal
    ├── config
    │   └── PortalProperties.java      ← Typed config (@ConfigurationProperties)
    ├── controller
    │   ├── HomeController.java        ← Public-facing form + pages
    │   ├── AdminController.java       ← Protected admin panel
    │   └── ReportAccessController.java ← Client report access/download
    ├── dto
    │   └── SubmissionForm.java        ← Form binding + validation
    ├── entity
    │   ├── Submission.java            ← Core domain entity
    │   └── UploadedFile.java          ← File record entity
    ├── enums
    │   ├── FileCategory.java
    │   ├── PackageType.java
    │   ├── PaymentStatus.java
    │   └── SubmissionStatus.java
    ├── repository
    │   ├── SubmissionRepository.java
    │   └── UploadedFileRepository.java
    ├── security
    │   └── SecurityConfig.java
    └── service
        ├── EmailService.java          ← Interface
        ├── LoggingEmailService.java   ← Non-SMTP logging implementation
        ├── SmtpEmailService.java      ← SMTP transactional email implementation
        ├── StripeCheckoutService.java ← Stripe Checkout session creation
        ├── StripeWebhookService.java  ← Stripe webhook verification/handling
        ├── FileStorageService.java    ← Interface
        ├── LocalFileStorageService.java ← Local filesystem implementation
        └── SubmissionService.java     ← Core business logic
```

### Package Boundary Assessment

**`config`** — Clean. A single typed properties class. This is the correct Spring Boot idiom (`@ConfigurationProperties`) rather than scattering `@Value` annotations everywhere. Enables type safety, IDE completion, and testability.

**`controller`** — Clean separation of concerns. `HomeController` handles public-facing pages only. `AdminController` handles the protected admin interface. `ReportAccessController` handles the client-facing report delivery. Each controller has a clear reason to exist and a clear set of routes.

**`dto`** — One DTO class that binds the submission form. This is correct — it decouples the form structure from the entity, allowing validation annotations on the form that would be inappropriate on the database entity.

**`entity`** — Two entities with a clear 1:many relationship. Well-structured, minimal coupling.

**`enums`** — Four enums that serve as the vocabulary of the domain. Well-placed. `PackageType` does something slightly unusual: it carries display metadata (name, price, capacity, description) which allows Thymeleaf templates to render package cards directly from the enum, avoiding hardcoded HTML. This is a good pattern.

**`repository`** — Two Spring Data JPA repositories. Clean custom query methods — well-named and expressive.

**`security`** — Single class, clean. Spring Security 6 style (lambda DSL, no `WebSecurityConfigurerAdapter` inheritance).

**`service`** — Two service interfaces with their implementations. `SubmissionService` is the orchestrator. `FileStorageService` is abstracted behind an interface. `EmailService` is abstracted behind an interface. This is a good design that allows swapping implementations.

**Overall:** The package structure is clean, coherent, and well-bounded. The layer boundaries are respected — controllers do not touch repositories directly (except `AdminController`, which accesses `UploadedFileRepository` — a minor boundary violation discussed in Section 15).

---

## 5. CONTROLLER ANALYSIS

### HomeController

**Purpose:** Serves all public-facing pages and handles the client submission form.

**Location:** `src/main/java/com/recruiter/portal/controller/HomeController.java`

| Method | HTTP | URL | Description |
|--------|------|-----|-------------|
| `home()` | GET | `/` | Returns the home/landing page |
| `pricing()` | GET | `/pricing` | Returns the pricing page |
| `exampleScreeningReport()` | GET | `/example-screening-report.html` | Returns sample screening report template |
| `exampleCandidateReport()` | GET | `/example-candidate-report-joe-bloggs.html` | Returns sample candidate report template |
| `submit(Model)` | GET | `/submit` | Shows the empty submission form |
| `submit(form, binding, model)` | POST | `/submit` | Processes the submitted form |
| `success(reference, model)` | GET | `/submission/success/{reference}` | Shows the confirmation page |

**`@ModelAttribute` methods** — Two methods annotated with `@ModelAttribute` populate the model for every request handled by this controller:
- `packageTypes()` — injects all `PackageType` enum values, used by Thymeleaf to render the package selection cards
- `maxSeparateCvFiles()` — injects the configured limit from `PortalProperties`, used in the form help text

This is the correct idiom. Rather than adding these to the model manually in each handler, they are declared once at controller scope.

**Submit POST flow:**
```java
validateUploads(submissionForm, bindingResult);  // custom file validation
if (bindingResult.hasErrors()) {
    return "submit";   // re-render form with errors
}
Submission submission = submissionService.create(submissionForm);  // delegate
return "redirect:/submission/success/" + submission.getReference();
```

The **Post-Redirect-Get** pattern is used correctly here. After a successful POST, the user is redirected to a GET URL. This prevents form re-submission on browser refresh.

**`validateUploads()` — The custom validation logic:**

This private method handles validations that Bean Validation cannot express cleanly (because they involve the content/extension of uploaded files, not simple field constraints):

1. Shortlist size must be valid for the chosen package type
2. JD file must be PDF/DOC/DOCX if provided
3. At least one non-empty CV file must be present
4. Separate CV file count must not exceed `maxSeparateCvFiles`
5. Each CV file must be PDF/DOC/DOCX/ZIP

**`allowedShortlistSizes()`** — a switch expression mapping each `PackageType` to its valid shortlist sizes:
- QUICK → [3]
- STANDARD → [3, 5]
- PREMIUM → [5, 7, 10]
- CUSTOM → [5, 10]

**Security note:** The controller accepts `MultipartFile` uploads. File type validation is based on file extension only (not MIME type detection or content inspection). See Section 9 for the implications.

---

### AdminController

**Purpose:** Provides the complete admin interface for managing submissions, files, payment, and reports.

**Location:** `src/main/java/com/recruiter/portal/controller/AdminController.java`

**Security:** All routes under `/admin/**` require `ROLE_ADMIN` (enforced by Spring Security, not by the controller itself).

| Method | HTTP | URL | Description |
|--------|------|-----|-------------|
| `login()` | GET | `/admin/login` | Shows the login form |
| `adminHome()` | GET | `/admin` | Redirects to submissions list |
| `submissions()` | GET | `/admin/submissions` | Lists all submissions |
| `detail()` | GET | `/admin/submissions/{id}` | Shows full submission detail |
| `updateStatus()` | POST | `/admin/submissions/{id}/status` | Advances allowed workflow states only |
| `updatePaymentLink()` | POST | `/admin/submissions/{id}/payment-link` | Saves legacy/manual Stripe payment link fallback |
| `markPaid()` | POST | `/admin/submissions/{id}/mark-paid` | Admin payment override after reports are ready |
| `uploadReport()` | POST | `/admin/submissions/{id}/reports` | Uploads a generated report and advances to reports ready/payment pending |
| `sendReportReady()` | POST | `/admin/submissions/{id}/send-report-ready` | Triggers report-ready email when reports are ready |
| `downloadFile()` | GET | `/admin/files/{fileId}/download` | Downloads any file by ID |
| `downloadIncomingZip()` | GET | `/admin/submissions/{id}/incoming.zip` | Streams all CVs as ZIP |

**Detail page model attributes:**
- `submission` — the full Submission entity
- `files` — all files (all categories)
- `incomingFiles` — CV files only
- `reportFiles` — generated report files only
- `hasIncomingFiles` / `hasGeneratedReports` — used to enable or disable file/action controls
- `canStartReview`, `canStartProcessing`, `canUploadReport`, `canNotifyClient`, `canManualPaymentFallback` — state-aware button flags
- `emailEnabled` / `emailMode` — current email delivery state shown to the operator

**ZIP streaming — `downloadIncomingZip()`:**
```java
try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())) {
    for (UploadedFile file : files) {
        zip.putNextEntry(new ZipEntry(file.getOriginalFilename()));
        Files.copy(fileStorageService.resolve(file), zip);
        zip.closeEntry();
    }
}
```
This streams the ZIP directly to the HTTP response without buffering all files in memory first. The ZIP entry uses the **original filename** (not the UUID-renamed stored filename), so the downloaded ZIP presents readable filenames to the admin.

**Boundary concern:** `AdminController` directly injects `UploadedFileRepository`. Ideally this should go through `SubmissionService`. Currently `downloadFile()` queries `UploadedFileRepository` directly without verifying the file belongs to any submission in particular — any admin can download any file by ID. This is acceptable (admin is fully trusted) but slightly bypasses the service boundary.

**`fileResponse()` private helper:**
```java
String filename = URLEncoder.encode(uploadedFile.getOriginalFilename(), UTF_8).replace("+", "%20");
return ResponseEntity.ok()
    .contentType(MediaType.APPLICATION_OCTET_STREAM)
    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
    .body(resource);
```
Uses RFC 5987 `filename*=UTF-8''...` encoding for non-ASCII filenames. This is correct and handles international characters in candidate names.

---

### ReportAccessController

**Purpose:** Provides the client-facing report access and download endpoints, gated by access token and payment status.

**Location:** `src/main/java/com/recruiter/portal/controller/ReportAccessController.java`

| Method | HTTP | URL | Description |
|--------|------|-----|-------------|
| `reportAccess()` | GET | `/reports/{accessToken}` | Shows report access page |
| `checkout()` | POST | `/reports/{accessToken}/checkout` | Creates Stripe Checkout session, redirects to Stripe |
| `downloadReport()` | GET | `/reports/{accessToken}/files/{fileId}` | Downloads a specific report file |

**`reportAccess()` — The reports landing page:**
- Looks up submission by token via `requireSubmissionByToken()` — now returns **404** on invalid token (previously was 500)
- Accepts optional `?payment=success` and `?payment=cancelled` query params set by Stripe on redirect
- Calculates and formats the amount due from `StripeCheckoutService.amountFor()` and `currency()`
- Checks `hasGeneratedReports()` — the "Pay" button only appears when reports exist
- Renders `reports-access.html` with payment state, amount, and report files

**`checkout()` — The Stripe Checkout initiator:**
- Validates access token; returns early if already PAID
- Calls `stripeCheckoutService.createCheckoutSession(submission)` — creates a Stripe-hosted payment page
- On `CheckoutNotAvailableException` (not ready, no Stripe key): flash error, redirect back
- On `StripeException` (network/API error): flash "try again" error, redirect back
- On success: `redirect:` to `session.url()` — the client is sent to Stripe's hosted checkout

**`downloadReport()` — Three-layer security guard:**
```java
// 1. Token valid → 404 if not
Submission submission = requireSubmissionByToken(accessToken);
// 2. Payment confirmed → 403 if not
if (submission.getPaymentStatus() != PaymentStatus.PAID) { throw 403 }
// 3. File belongs to this submission AND is a report → 403 if not
UploadedFile file = uploadedFileRepository
    .findByIdAndSubmissionIdAndFileCategory(fileId, submission.getId(), GENERATED_REPORT)
    .orElseThrow(() -> 403);
```

---

## 6. SERVICE LAYER ANALYSIS

### SubmissionService

**Location:** `src/main/java/com/recruiter/portal/service/SubmissionService.java`

**Responsibilities:**
- Creating new submissions (orchestrating all sub-operations in a transaction)
- Querying submissions and their files
- Updating status and payment state
- Uploading and storing reports
- Triggering email notifications

**Dependencies:**
```
SubmissionService
├── SubmissionRepository
├── UploadedFileRepository
├── FileStorageService
└── ApplicationEventPublisher
```

**`create()` — The main orchestration method:**

```java
@Transactional
public Submission create(SubmissionForm form) throws IOException {
    // 1. Build Submission entity
    // 2. Generate unique reference (SUB-YYYYMMDD-XXXXXX)
    // 3. Generate access token (32-byte SecureRandom, base64url)
    // 4. Save submission to DB
    // 5. Save JD file if present
    // 6. Save each CV file
    // 7. Publish SubmissionCreatedEvent
    // return saved Submission
}
```

**Transaction boundary:** The `@Transactional` annotation wraps the entire `create()` method. This means: if file saving fails after the DB record is saved, the transaction rolls back and the `Submission` record is not persisted. However, **any files already written to the filesystem before the failure will not be cleaned up** — the filesystem operations are not part of the JPA transaction. This is a known limitation of file-system + database transactions; see Section 15 for a recommended improvement.

**`generateReference()`:**
```java
String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
String reference;
do {
    reference = "SUB-" + date + "-" + randomAlphaNum(6);
} while (submissionRepository.existsByReference(reference));
return reference;
```
Generates `SUB-20260508-GPQJJF`. The collision loop is safe at this scale. If two requests arrive simultaneously and generate the same reference, one will retry. At very high volume, this loop could execute many times — but for an MVP this is perfectly fine.

**`generateToken()`:**
```java
byte[] bytes = new byte[32];
SECURE_RANDOM.nextBytes(bytes);
return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
```
43-character URL-safe base64 string derived from 32 bytes of `SecureRandom`. This is cryptographically strong. The probability of guessing a valid token is approximately 1 in 2^256 — effectively impossible.

**`updateStatus()` — Guarded status transitions:**
```java
validateStatusTransition(submission, status);
submission.setStatus(status);
```
Only the intended operator transitions are accepted through this route: `SUBMITTED -> REVIEWING` and `REVIEWING -> PROCESSING`. `REPORTS_READY`, `PAYMENT_PENDING`, and `COMPLETED` are no longer manually forced through the status endpoint; they happen through report upload or payment confirmation.

**`markPaid()`:**
```java
submission.setPaymentStatus(PaymentStatus.PAID);
submission.setStatus(SubmissionStatus.COMPLETED);
```
Both statuses advance together atomically within `@Transactional`. This path is guarded so it is available only after generated reports exist and payment is pending.

**`uploadReport()`:**
```java
@Transactional
public void uploadReport(Long id, MultipartFile report) throws IOException {
    Submission submission = require(id);
    saveFile(submission, report, FileCategory.GENERATED_REPORT);
    submission.setStatus(SubmissionStatus.REPORTS_READY);
    if (submission.getPaymentStatus() == NOT_REQUIRED_YET) {
        submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
    }
}
```
Uploading a report automatically advances both statuses. An admin can upload multiple reports — each upload adds a new `UploadedFile` record. The submission remains in `REPORTS_READY` status on subsequent uploads.

**Is `SubmissionService` too large?** It is moderately sized at ~164 lines but handles a single cohesive bounded context (the submission lifecycle). It does not yet need splitting. If the report generation or payment verification logic grows (e.g., adding Stripe webhooks, report expiry), those could extract into a `ReportService` and `PaymentService`.

---

### FileStorageService / LocalFileStorageService

**Interface:** `src/main/java/com/recruiter/portal/service/FileStorageService.java`

```java
public interface FileStorageService {
    UploadedFile store(Submission submission, MultipartFile file, FileCategory category) throws IOException;
    Resource loadAsResource(UploadedFile uploadedFile);
    Path resolve(UploadedFile uploadedFile);
}
```

**Why an interface?** Because the current local filesystem implementation is not suitable for production at scale. The interface allows a future `S3FileStorageService` to be swapped in without changing any calling code. This is a **dependency inversion** pattern — the service layer depends on the abstraction, not the concrete implementation.

**Implementation:** `LocalFileStorageService`

**`store()` path construction:**
```java
Path folder = root
    .resolve(submission.getReference())          // SUB-20260508-GPQJJF
    .resolve(category == GENERATED_REPORT        // reports/ or incoming/
        ? "reports" : "incoming")
    .normalize();
```

**Path traversal protection:**
```java
Path target = folder.resolve(stored).normalize();
if (!target.startsWith(root)) {
    throw new IOException("Invalid storage path.");
}
```
This guard ensures the computed path is inside the storage root, preventing path traversal attacks where a malicious filename like `../../etc/passwd` could escape the uploads directory.

**`storagePath` in DB:** Stores the **relative** path from root (e.g., `SUB-20260508-GPQJJF/incoming/uuid.pdf`), not the absolute path. This means the app can be moved to a different filesystem path without re-writing all stored paths. This is correct design.

---

### EmailService / LoggingEmailService / SmtpEmailService

**Interface:** `src/main/java/com/recruiter/portal/service/EmailService.java`

```java
public interface EmailService {
    void sendSubmissionReceivedToAdmin(Submission submission);
    void sendSubmissionConfirmationToClient(Submission submission);
    void sendReportsReadyToClient(Submission submission);
    void sendPaymentConfirmedToClient(Submission submission);

    default boolean isEnabled() { return true; }
    default String deliveryMode() { return "email"; }
}
```

**`LoggingEmailService`:** logs email events for non-SMTP profiles and masks report access tokens.

**`SmtpEmailService`:** sends real plain-text transactional email through Spring Mail. It is active for the `prod`, `smtp`, and `mailtrap` profiles and respects the `recruiter.portal.email.enabled` flag.

Email delivery is event-driven through `TransactionalEmailEventListener`, so emails are sent only after the database transaction commits.

---

## 7. ENTITY + DATABASE MODEL REVIEW

### Entity: `Submission`

**Table:** `portal_submissions`

| Field | Type | Constraints | Purpose |
|-------|------|-------------|---------|
| `id` | Long | PK, IDENTITY | Surrogate primary key |
| `reference` | String(40) | NOT NULL, UNIQUE | Human-readable ID like `SUB-20260508-GPQJJF` |
| `companyName` | String | NOT NULL | Client company name |
| `contactName` | String | nullable | Contact person |
| `contactEmail` | String | NOT NULL | For email notifications |
| `vacancyTitle` | String | NOT NULL | The job role being hired for |
| `industry` | String | nullable | Role category |
| `packageType` | Enum (String) | NOT NULL | Selected service package |
| `jobDescriptionText` | String(20000) | nullable | Pasted JD text |
| `shortlistSize` | Integer | NOT NULL | Requested shortlist depth |
| `additionalNotes` | String(5000) | nullable | Client notes |
| `consentAccepted` | boolean | NOT NULL | GDPR-style consent flag |
| `status` | Enum (String) | NOT NULL | Current workflow state |
| `paymentStatus` | Enum (String) | NOT NULL | Payment lifecycle state |
| `stripePaymentLink` | String | nullable | Legacy/manual Stripe URL fallback |
| `stripeCheckoutSessionId` | String | nullable | Stripe Checkout Session ID |
| `stripePaymentIntentId` | String | nullable | Stripe PaymentIntent ID |
| `paidAt` | Instant | nullable | Payment confirmation timestamp |
| `amountPaidPence` | Long | nullable | Amount confirmed by Stripe webhook |
| `currency` | String | nullable | Currency confirmed by Stripe webhook |
| `checkoutCreatedAt` | Instant | nullable | Checkout session creation timestamp |
| `accessToken` | String(128) | NOT NULL, UNIQUE | Secure report access token |
| `createdAt` | Instant | NOT NULL | Auto-set on `@PrePersist` |
| `updatedAt` | Instant | NOT NULL | Auto-updated on `@PreUpdate` |

**`@PrePersist` / `@PreUpdate`:** JPA lifecycle callbacks that auto-manage timestamps. Clean and standard.

**Why `contactName` is nullable but `contactEmail` is not:** Email is essential for notifications; name is for human readability.

**`accessToken` is 128-character length column**, though the generated token is 43 characters. This future-proofs the column if the generation algorithm changes.

---

### Entity: `UploadedFile`

**Table:** `portal_uploaded_files`

| Field | Type | Constraints | Purpose |
|-------|------|-------------|---------|
| `id` | Long | PK, IDENTITY | Surrogate key |
| `submission` | FK → Submission | NOT NULL, LAZY | Parent submission |
| `originalFilename` | String | NOT NULL | The name the user uploaded |
| `storedFilename` | String | NOT NULL | UUID-renamed filename on disk |
| `contentType` | String | nullable | Browser-reported MIME type |
| `fileSize` | long | NOT NULL | Bytes |
| `fileCategory` | Enum (String) | NOT NULL | CV, JOB_DESCRIPTION, or GENERATED_REPORT |
| `storagePath` | String(1000) | NOT NULL | Relative path from storage root |
| `createdAt` | Instant | NOT NULL | Auto-set on `@PrePersist` |

**Why is `UploadedFile` separate from `Submission`?** Several good reasons:
1. A submission has **many** files — it's a 1:many relationship
2. Files have their own lifecycle — uploaded individually, deleted independently
3. File metadata (size, content type, path, category) doesn't belong in the submission row
4. It enables the `findBySubmissionIdAndFileCategory` query pattern cleanly
5. It enables separate report files from CV files without complex nullable columns on `Submission`

This is correct normalisation.

---

### ER Diagram

```
portal_submissions
─────────────────────────────────
PK  id              BIGINT
    reference       VARCHAR(40)  UNIQUE
    companyName     VARCHAR
    contactName     VARCHAR
    contactEmail    VARCHAR
    vacancyTitle    VARCHAR
    industry        VARCHAR
    packageType     VARCHAR      (QUICK|STANDARD|PREMIUM|CUSTOM)
    jobDescriptionText VARCHAR(20000)
    shortlistSize   INT
    additionalNotes VARCHAR(5000)
    consentAccepted BOOLEAN
    status          VARCHAR      (SUBMITTED|REVIEWING|PROCESSING|
                                  REPORTS_READY|PAYMENT_PENDING|
                                  COMPLETED|ARCHIVED)
    paymentStatus   VARCHAR      (NOT_REQUIRED_YET|PAYMENT_PENDING|PAID)
    stripePaymentLink VARCHAR
    stripeCheckoutSessionId VARCHAR
    stripePaymentIntentId VARCHAR
    paidAt         TIMESTAMP
    amountPaidPence BIGINT
    currency       VARCHAR
    checkoutCreatedAt TIMESTAMP
    accessToken     VARCHAR(128) UNIQUE
    createdAt       TIMESTAMP
    updatedAt       TIMESTAMP
         │
         │ 1
         │
         │ *
portal_uploaded_files
─────────────────────────────────
PK  id              BIGINT
FK  submission_id   BIGINT       → portal_submissions.id
    originalFilename VARCHAR
    storedFilename  VARCHAR
    contentType     VARCHAR
    fileSize        BIGINT
    fileCategory    VARCHAR      (CV|JOB_DESCRIPTION|GENERATED_REPORT)
    storagePath     VARCHAR(1000)
    createdAt       TIMESTAMP
```

---

### Enum: `SubmissionStatus`

```
SUBMITTED     → Client submitted, admin has not acted yet
REVIEWING     → Admin is looking at the submission
PROCESSING    → Admin is running the screening process externally
REPORTS_READY → Reports have been uploaded; payment is pending
PAYMENT_PENDING → Legacy workflow state; payment has been requested
COMPLETED     → Stripe webhook or admin override confirmed payment
ARCHIVED      → No further action needed (manual archival)
```

**Typical state flow:**
```
SUBMITTED → REVIEWING → PROCESSING → REPORTS_READY → COMPLETED
                                          ↑
                               Auto-set when report uploaded
```

**`ARCHIVED`** is defined but there is no UI button or public service action to set it. Consider adding an explicit Archive button later.

---

### Enum: `PaymentStatus`

```
NOT_REQUIRED_YET  → Default state (before reports are ready)
PAYMENT_PENDING   → Reports ready; client needs to pay
PAID              → Stripe webhook or admin override confirmed payment; reports unlocked
```

These two enums (`SubmissionStatus` and `PaymentStatus`) are kept separate because they evolve independently. A submission's payment status doesn't always perfectly track its workflow status. Having two statuses gives the admin more granular control.

---

### Indexes That Should Exist (Currently Missing)

The current schema relies on `ddl-auto: update` to create columns, but does not define explicit indexes. For production, add:

```sql
CREATE INDEX idx_submissions_access_token ON portal_submissions(access_token);
CREATE INDEX idx_submissions_reference ON portal_submissions(reference);
CREATE INDEX idx_uploaded_files_submission_id ON portal_uploaded_files(submission_id);
CREATE INDEX idx_uploaded_files_sub_category ON portal_uploaded_files(submission_id, file_category);
```

The `UNIQUE` constraints on `reference` and `accessToken` create implicit indexes, but the others need explicit creation, especially `submission_id` on `portal_uploaded_files` which is the most frequently queried FK.

---

## 8. FILE STORAGE ARCHITECTURE

### Folder Structure

```
./uploads/                     ← storage root (configured via recruiter.portal.storage-root)
  ├── SUB-20260508-GPQJJF/
  │   ├── incoming/            ← client-uploaded CV and JD files
  │   │   ├── 3c7b9e71-2cc0-47f8-928f-39e8734c2981.pdf   (original: john-smith-cv.pdf)
  │   │   ├── cab2501a-015c-46f9-b6b8-b799f421ede5.docx  (original: senior-dev-jd.docx)
  │   │   └── ...
  │   └── reports/             ← admin-uploaded generated reports
  │       ├── shortlist-report.pdf
  │       └── candidate-joe-bloggs.pdf
  └── SUB-20260507-XYZABC/
      └── ...
```

**Why UUID-renamed filenames?** Several reasons:
1. Prevents filename collision (two users uploading `cv.pdf`)
2. Prevents path traversal via malicious filenames
3. Original filename is safely stored in the DB and shown to users
4. The UUID bears no relationship to the original file's content, giving no information to an attacker who somehow gained filesystem access

**Why the `incoming` / `reports` subfolder split?** Allows easy bulk operations (e.g., ZIP all incoming, delete all reports). It also maps directly to `FileCategory` in the code:

```java
Path folder = root.resolve(submission.getReference())
    .resolve(category == GENERATED_REPORT ? "reports" : "incoming")
    .normalize();
```

Note: both `CV` and `JOB_DESCRIPTION` files go to `incoming/`. A future improvement would separate `jd/` from `cvs/` within incoming.

---

### S3 Migration Path

When moving to S3, create a new implementation:

```java
@Service
@Profile("s3")  // or use @Primary + @ConditionalOnProperty
public class S3FileStorageService implements FileStorageService {

    private final S3Client s3Client;
    private final String bucketName;

    @Override
    public UploadedFile store(Submission submission, MultipartFile file, FileCategory category)
            throws IOException {
        String key = submission.getReference() + "/"
            + (category == GENERATED_REPORT ? "reports" : "incoming")
            + "/" + UUID.randomUUID() + "." + extension(file);
        s3Client.putObject(PutObjectRequest.builder().bucket(bucketName).key(key).build(),
            RequestBody.fromInputStream(file.getInputStream(), file.getSize()));
        // build and return UploadedFile entity with storagePath = key
    }

    @Override
    public Resource loadAsResource(UploadedFile uploadedFile) {
        // generate pre-signed URL or return S3 input stream as Resource
    }
}
```

The `storagePath` column becomes the S3 object key. No other application code changes are required because everything talks to the `FileStorageService` interface.

---

### Upload Lifecycle

```
1. Client submits form → HomeController.submit()
   → SubmissionService.create() → FileStorageService.store()
   → File written to uploads/{ref}/incoming/{uuid}.ext
   → UploadedFile record saved to DB

2. Admin uploads report → AdminController.uploadReport()
   → SubmissionService.uploadReport() → FileStorageService.store()
   → File written to uploads/{ref}/reports/{uuid}.ext
   → UploadedFile record saved to DB

3. Admin downloads file → FileStorageService.loadAsResource()
   → UrlResource from stored path → streamed to browser

4. Admin downloads ZIP → FileStorageService.resolve()
   → Path objects fed into ZipOutputStream → streamed to browser

5. Client downloads report → FileStorageService.loadAsResource()
   → Same as admin download but with payment gate check first
```

---

### Scalability Concerns

**Current approach (local filesystem) works well for:**
- Single-instance deployments on a VPS, Railway, Render
- Low-to-moderate submission volume
- Development and staging environments

**Breaks when:**
- Multiple application instances are running (each instance has its own filesystem — files uploaded to instance A are not accessible on instance B)
- The deployment platform restarts containers and does not mount persistent volumes (Railway and Render use ephemeral filesystems by default)
- Files are large and numerous (disk space exhaustion)
- You need CDN distribution of report files

**Solution:** Mount a persistent volume (Railway: volume mounts; Render: disk add-on) OR migrate to S3/R2. For now, **you must configure a persistent volume** for any deployment where data must survive restarts.

---

## 9. SECURITY REVIEW

### Spring Security Configuration

```java
.authorizeHttpRequests(auth -> auth
    .requestMatchers(
        "/", "/pricing", "/submit",
        "/submission/success/**",
        "/reports/**",
        "/webhooks/stripe",          // public — Stripe posts here without a session
        "/example-*.html",
        "/admin/login"
    ).permitAll()
    .requestMatchers("/admin/**").hasRole("ADMIN")
    .anyRequest().denyAll()          // safe-by-default
)
.csrf(csrf -> csrf.ignoringRequestMatchers("/webhooks/stripe"))
```

The `anyRequest().denyAll()` is the correct choice over `anyRequest().authenticated()`. Any route not explicitly listed is inaccessible — a safe-by-default posture.

**`/webhooks/stripe`** is now a public route because Stripe's servers POST here without a browser session or CSRF token. CSRF protection is explicitly disabled for this URL only. Security is provided instead by HMAC signature verification in `StripeWebhookService` — a request with an invalid or missing `Stripe-Signature` header is rejected with 400 Bad Request.

### CSRF

Spring Security 6 enables CSRF by default. Admin forms use `th:action="@{...}"` which Thymeleaf automatically injects the CSRF token into. GET requests (report downloads, file downloads) are safe from CSRF by definition. The one CSRF exemption is `/webhooks/stripe` — intentional and secured by Stripe's HMAC signing instead.

### Authentication

```java
new InMemoryUserDetailsManager(
    User.withUsername(properties.getAdmin().getUsername())
        .password(passwordEncoder.encode(properties.getAdmin().getPassword()))
        .roles("ADMIN")
        .build()
)
```

**Single admin user, in-memory.** The password is BCrypt-encoded at startup. The raw password is configured via environment variable `PORTAL_ADMIN_PASSWORD`.

**Risks:**
- Single shared admin account — no audit trail of which admin took which action
- `InMemoryUserDetailsManager` means there is no database of users — cannot add users at runtime
- Password is read at startup — changing it requires an app restart
- Default password in `application.yml` is `change-me` — **must be overridden in all environments**

### Report Access Token Security

The access token is 32 bytes from `SecureRandom`, base64url-encoded to 43 characters. This provides approximately 256 bits of entropy — equivalent to a UUID but much stronger. The probability of brute-forcing a token is negligible.

**However:** The token **never expires**. Once a client has the `/reports/{token}` URL, they can access it forever (even after the submission is archived). This is still an open gap — see Section 18.

### File Upload Risks

**Extension-only validation:** The current validation checks only the file extension:
```java
private boolean hasExtension(MultipartFile file, Set<String> allowed) {
    String filename = file.getOriginalFilename();
    // ... extracts extension ...
    return allowed.contains(ext.toLowerCase(Locale.ROOT));
}
```

This means:
- An attacker can rename `malware.exe` to `malware.pdf` and upload it
- The browser-reported content type is also unreliable and is not checked
- ZIP files are accepted for CVs — a ZIP could contain anything

**Mitigations in place:**
- Files are stored on the filesystem with UUID names and not served back to the client as executed code
- Files are downloaded as `application/octet-stream` (attachment), not rendered by the browser
- Admin downloads the files to their own machine — they must exercise caution when opening ZIPs

**Recommended improvements for production:**
1. Use Apache Tika to detect actual content type from file bytes
2. Scan uploads with ClamAV (or AWS Malware Protection for S3)
3. Consider adding a ZIP bomb check (check uncompressed size ratio before accepting)

### Download Security

The report download URL structure:
```
/reports/{43-char-token}/files/{numeric-id}
```

The numeric ID (`fileId`) alone would be guessable (1, 2, 3...). But the endpoint requires **both** the token AND the file ID to match the same submission AND the file to be `GENERATED_REPORT` category. This combination makes the download URL effectively unforgeable.

### HTTPS

The application does not configure HTTPS directly. In a production deployment (Railway, Render), HTTPS termination happens at the platform's load balancer/proxy before reaching the Spring Boot app. This is standard and correct. **Ensure the platform is configured to redirect HTTP → HTTPS.**

### What Is Dangerous / Should Improve

| Risk | Severity | Status |
|------|----------|--------|
| Access tokens never expire | Medium | **Open** — add expiry timestamp |
| File content not validated (extension only) | Medium | **Open** — add Apache Tika |
| Access token logged at full in logs | Medium | **Fixed** — `LoggingEmailService` now masks token (`sD9k...e8`) |
| `NoSuchElementException` on invalid token returns 500 | Low | **Fixed** — `requireSubmissionByToken()` now throws `ResponseStatusException(NOT_FOUND)` |
| Default password `change-me` in YAML | High | **Open** — enforce non-default via startup check |
| No account lockout on admin login | Low | **Open** — add Spring Security brute-force protection |
| ZIP content not inspected | Medium | **Open** — add ZIP bomb check + malware scan |
| No HTTPS enforcement in app | Low | **Open** — handle at platform level |
| Stripe webhook secret not configured → all webhooks rejected | High | **Operational** — must set `STRIPE_WEBHOOK_SECRET` in production |

---

## 10. THYMELEAF + UI ANALYSIS

### Template Inventory

| Template | Route | Type |
|----------|-------|------|
| `index.html` | `/` | Public — landing page |
| `pricing.html` | `/pricing` | Public — pricing page |
| `submit.html` | `/submit` | Public — submission form |
| `submission-success.html` | `/submission/success/{ref}` | Public — confirmation |
| `admin-login.html` | `/admin/login` | Admin — login form |
| `admin-submissions.html` | `/admin/submissions` | Admin — submissions list |
| `admin-submission-detail.html` | `/admin/submissions/{id}` | Admin — detail + actions |
| `reports-access.html` | `/reports/{token}` | Client — report page |
| `example-screening-report.html` | `/example-screening-report.html` | Public — sample report |
| `example-candidate-report-joe-bloggs.html` | `/example-candidate-report-joe-bloggs.html` | Public — sample candidate report |

### Template Architecture

There are **no Thymeleaf layout fragments** (no `th:layout:decorate`, no `th:replace` for headers/footers). Each template is self-contained. This means:
- The navigation and footer markup is duplicated across templates
- Changing the brand name or nav links requires touching multiple files

For an MVP this is acceptable — it avoids setting up Thymeleaf Layout Dialect. For future maintainability, extracting a layout fragment would be worthwhile.

### Form Binding

The submission form uses the standard Thymeleaf form binding pattern:

```html
<form th:action="@{/submit}" th:object="${submissionForm}" method="post" enctype="multipart/form-data">
    <input th:field="*{companyName}">
    <div class="text-danger small" th:errors="*{companyName}"></div>
</form>
```

`th:object="${submissionForm}"` — binds the form to the Spring model attribute  
`th:field="*{fieldName}"` — generates `id`, `name`, and `value` attributes bound to the form object  
`th:errors="*{fieldName}"` — renders validation error messages for the field  

On validation failure, `HomeController` returns the `"submit"` view with the original `submissionForm` in the model, so all previously entered values are preserved and errors are shown inline.

### Package Selection Cards

The package selection is a clever use of CSS + hidden radio inputs to create clickable cards:

```html
<div th:each="pkg : ${packageTypes}">
    <label class="d-block position-relative h-100">
        <input class="form-check-input hidden-radio" type="radio" th:field="*{packageType}" th:value="${pkg}">
        <span class="package-card d-block">
            <strong th:text="${pkg.displayName}">...</strong>
            <span th:text="${pkg.price}">...</span>
        </span>
    </label>
</div>
```

The radio input is `position: absolute; opacity: 0` (hidden), the label wraps both the radio and the visible card. Clicking the card activates the radio. The CSS selector `.form-check-input:checked + .package-card` adds a blue border and "Selected" badge to the active card.

### JavaScript Behavior

`submit.html` contains a significant block of vanilla JavaScript (~180 lines) that:

1. **Updates shortlist dropdown** when a package is selected — repopulates `<option>` elements to match the allowed shortlist sizes for the chosen package
2. **Switches JD input method** between paste and upload when the segmented control is clicked
3. **Shows CV file limit warning** if the user selects too many separate files

The JS uses a `packageConfig` object that mirrors the server-side `allowedShortlistSizes()` logic in `HomeController`. **This is a duplication** — the rules exist in two places (Java and JavaScript). If the shortlist rules change, both must be updated. This is a maintenance risk, not a security risk (the server always validates too).

### Bootstrap Usage

Bootstrap 5.3 is loaded from CDN (jsDelivr). No Bootstrap JavaScript components are used (no modals, dropdowns, etc. — just the CSS utility classes and grid). This means Bootstrap JS is not loaded, keeping the page lightweight.

**CDN dependency risk:** If jsDelivr is unavailable, the pages will load without styles. For production, consider self-hosting Bootstrap or using a reliable multi-region CDN.

---

## 11. PAYMENT FLOW REVIEW

### Current Flow (Fully Automated Stripe Checkout)

Payment is no longer manual. The portal creates Stripe Checkout sessions programmatically and receives payment confirmation via Stripe webhooks. The admin does not interact with Stripe during a standard order.

```
ADMIN                                   CLIENT / STRIPE
──────────────────────────────────────  ──────────────────────────────────────────
Admin uploads reports
  → status:        REPORTS_READY
  → paymentStatus: PAYMENT_PENDING

Admin clicks "Send report ready email"
  → SmtpEmailService sends client email
    with /reports/{token} link
                                        Client opens /reports/{token}
                                        Page shows:
                                          "Amount due: GBP 99.00"
                                          [Pay securely with Stripe]

                                        Client clicks [Pay securely with Stripe]
                                        POST /reports/{token}/checkout
                                          → StripeCheckoutService.createCheckoutSession()
                                             builds SessionCreateParams:
                                               mode = PAYMENT
                                               customerEmail = contactEmail
                                               clientReferenceId = reference
                                               successUrl = /reports/{token}?payment=success
                                               cancelUrl  = /reports/{token}?payment=cancelled
                                               metadata: submissionId, reference, token, packageType
                                               lineItem: "{Package} - {vacancyTitle}", amount, gbp
                                             idempotency key = "checkout-{reference}"
                                          → recordCheckoutSession() saves session ID + timestamp
                                          → redirect to session.url() (Stripe hosted page)

                                        Client enters card on Stripe's page, pays

                                        Stripe POSTs to /webhooks/stripe
                                        Header: Stripe-Signature: t=...,v1=...
                                          → StripeWebhookController receives payload
                                          → StripeWebhookService.handleWebhook()
                                               verifies HMAC with STRIPE_WEBHOOK_SECRET
                                               ignores events != "checkout.session.completed"
                                               extracts submissionId from metadata
                                               verifies submissionReference matches
                                               checks not already PAID (idempotency guard)
                                          → submissionService.markPaidFromStripe()
                                               paymentStatus = PAID
                                               status       = COMPLETED
                                               stripeCheckoutSessionId = session.getId()
                                               stripePaymentIntentId   = session.getPaymentIntent()
                                               amountPaidPence         = session.getAmountTotal()
                                               currency                = session.getCurrency()
                                               paidAt                  = Instant.now()
                                          → publishes PaymentConfirmedEvent
                                          → TransactionalEmailEventListener (AFTER_COMMIT)
                                               → SmtpEmailService.sendPaymentConfirmedToClient()
                                        Stripe returns 200 OK response

                                        Client redirected to /reports/{token}?payment=success
                                          If webhook processed:  download buttons shown
                                          If webhook pending:    "Payment received. Refresh in a moment."

Admin has no further action.
```

### New Classes

| Class | Package | Responsibility |
|-------|---------|---------------|
| `StripeCheckoutService` | `service` | Creates Stripe Checkout Sessions; calculates amounts |
| `StripeSessionClient` | `service` | Interface over `Session.create()` for testability |
| `StripeJavaSessionClient` | `service` | Real implementation — calls Stripe Java SDK |
| `StripeWebhookController` | `controller` | `POST /webhooks/stripe` — receives Stripe events |
| `StripeWebhookService` | `service` | Verifies HMAC signature, parses event, delegates to SubmissionService |
| `StripeProperties` | `config` | Typed config: secret key, webhook secret, currency, prices |
| `AppProperties` | `config` | Holds `publicBaseUrl` for building Stripe success/cancel URLs |
| `CheckoutNotAvailableException` | `service` | Runtime exception when checkout cannot be started |

### Price Configuration

```yaml
stripe:
  secret-key:      ${STRIPE_SECRET_KEY:}
  webhook-secret:  ${STRIPE_WEBHOOK_SECRET:}
  currency:        gbp
  prices:
    quick-amount-pence:    ${STRIPE_QUICK_AMOUNT_PENCE:4900}     # £49.00
    standard-amount-pence: ${STRIPE_STANDARD_AMOUNT_PENCE:9900}  # £99.00
    premium-amount-pence:  ${STRIPE_PREMIUM_AMOUNT_PENCE:24900}  # £249.00
    custom-amount-pence:   ${STRIPE_CUSTOM_AMOUNT_PENCE:39900}   # £399.00
```

Prices can be overridden per deployment without touching code.

### Checkout Guards

`StripeCheckoutService.createCheckoutSession()` enforces these pre-conditions:

| Condition | Exception message |
|-----------|-------------------|
| `paymentStatus == PAID` | "Payment is already confirmed for this submission." |
| `paymentStatus != PAYMENT_PENDING` | "Payment is not available until reports are ready." |
| No `GENERATED_REPORT` files exist | "Reports must be uploaded before payment can be started." |
| Stripe secret key is blank or still a placeholder | "Stripe checkout is not configured yet. Add your Stripe test secret key in application.yml." |

`CheckoutNotAvailableException` is caught in `ReportAccessController.checkout()` and shown as a friendly error on the client's reports page.

### Idempotency

The Stripe session is created with idempotency key `"checkout-{reference}"`. Duplicate requests return the same session rather than creating duplicate charges. The webhook handler is also idempotent — a duplicate event exits early because `paymentStatus == PAID` is already true.

### Security: CSRF Exemption for Webhook

```java
.csrf(csrf -> csrf.ignoringRequestMatchers("/webhooks/stripe"))
```

Stripe cannot send a CSRF token. CSRF protection is explicitly disabled for this one URL. Security is instead provided by HMAC signature verification — Stripe signs the payload with `STRIPE_WEBHOOK_SECRET`, and `Webhook.constructEvent()` verifies it. A `SignatureVerificationException` returns 400 and the event is discarded.

### Payment Audit Trail on Submission Entity

Six new columns on `portal_submissions`:

| Column | Set by | Contains |
|--------|--------|---------|
| `stripe_checkout_session_id` | `recordCheckoutSession()` / `markPaidFromStripe()` | `cs_live_...` |
| `stripe_payment_intent_id` | `markPaidFromStripe()` | `pi_...` |
| `amount_paid_pence` | `markPaidFromStripe()` | e.g., `9900` |
| `currency` | `markPaidFromStripe()` | e.g., `gbp` |
| `paid_at` | `markPaid()` / `markPaidFromStripe()` | Timestamp of confirmation |
| `checkout_created_at` | `recordCheckoutSession()` | Timestamp of session creation |

### Manual Override (Admin Fallback)

The **"Admin override: mark paid manually"** button (danger red) remains for exceptional cases: bank transfer, webhook failure, waiving payment. It calls `markPaid()` which also publishes `PaymentConfirmedEvent` → sends the client a payment-confirmed email.

---

## 12. EMAIL FLOW REVIEW

### Architecture: Event-Driven, Post-Commit

Emails are now delivered after the database transaction commits, not during it. `SubmissionService` publishes Spring application events; `TransactionalEmailEventListener` listens with `@TransactionalEventListener(phase = AFTER_COMMIT)` and calls the `EmailService`. This ensures emails are never sent for transactions that roll back.

```
SubmissionService.create()          → publishes SubmissionCreatedEvent
SubmissionService.markPaid()        → publishes PaymentConfirmedEvent
SubmissionService.markPaidFromStripe() → publishes PaymentConfirmedEvent
SubmissionService.sendReportsReady()   → publishes ReportsReadyEvent
                    │
              (DB commits)
                    │
TransactionalEmailEventListener
  onSubmissionCreated()  → sendSubmissionReceivedToAdmin()
                         → sendSubmissionConfirmationToClient()
  onReportsReady()       → sendReportsReadyToClient()
  onPaymentConfirmed()   → sendPaymentConfirmedToClient()
```

### The Four Emails

| Email | Event | Recipient | Subject |
|-------|-------|-----------|---------|
| Admin notification | `SubmissionCreatedEvent` | `PORTAL_ADMIN_EMAIL` | "New screening submission - {ref}" |
| Client confirmation | `SubmissionCreatedEvent` | Contact email | "We received your screening request - {ref}" |
| Reports ready | `ReportsReadyEvent` | Contact email | "Your screening reports are ready - {ref}" |
| Payment confirmed | `PaymentConfirmedEvent` | Contact email | "Payment confirmed - your screening reports are available" |

### Two Implementations (Profile-Controlled)

**`LoggingEmailService`** — `@Profile("!prod & !smtp & !mailtrap")`:
- Active in development/test-style profiles unless a real SMTP profile is selected
- Logs at INFO; never sends real emails
- Access tokens are **masked** in log output: `sD9k...e8` (first 4 + last 4 chars) — security fix from previous version
- `isEnabled()` returns `true`; `deliveryMode()` returns `"Logging"`

**`SmtpEmailService`** — `@Profile({"prod", "smtp", "mailtrap"})`:
- Sends real MIME emails via `JavaMailSender` (Spring Mail)
- Respects `PORTAL_EMAIL_ENABLED` flag — if `false`, logs WARN and skips silently
- Admin notifications skip silently if `PORTAL_ADMIN_EMAIL` is blank (logs WARN)
- Optional `PORTAL_EMAIL_REPLY_TO` address configures reply-to header
- Email failures caught and logged as ERROR — do not crash the request
- `isEnabled()` reads `portalProperties.getEmail().isEnabled()`; `deliveryMode()` returns `"SMTP"`
- Uses Java text blocks for readable email body templates

### Email Body Structure (SmtpEmailService)

**Admin notification** — contains full submission details + direct admin link:
`{PUBLIC_BASE_URL}/admin/submissions/{id}`

**Client confirmation** — personalised greeting, reference, vacancy, package, expected review window (derives "Within 24 hours" / "Same-day where available" / "Priority delivery where agreed" from package type).

**Reports ready** — contains `/reports/{accessToken}` URL and prompt to pay via Stripe.

**Payment confirmed** — contains `/reports/{accessToken}` URL so the client can download immediately.

### EmailService Interface

```java
public interface EmailService {
    void sendSubmissionReceivedToAdmin(Submission submission);
    void sendSubmissionConfirmationToClient(Submission submission);
    void sendReportsReadyToClient(Submission submission);
    void sendPaymentConfirmedToClient(Submission submission);  // new

    default boolean isEnabled() { return true; }       // new
    default String deliveryMode() { return "email"; }  // new
}
```

The `isEnabled()` and `deliveryMode()` defaults allow `AdminController` to surface email status in the UI without needing to know which implementation is active.

### Required Environment Variables for Email

| Variable | Default | Purpose |
|----------|---------|---------|
| `PORTAL_EMAIL_ENABLED` | `false` | Must be `true` to send real emails |
| `PORTAL_EMAIL_FROM` | `no-reply@example.com` | Sender address |
| `PORTAL_EMAIL_FROM_NAME` | `Recruiter Screening` | Sender display name |
| `PORTAL_ADMIN_EMAIL` | _(blank)_ | Admin notification recipient |
| `PORTAL_EMAIL_REPLY_TO` | _(blank)_ | Optional reply-to address |
| `MAIL_HOST` | `smtp.resend.com` | SMTP server hostname |
| `MAIL_PORT` | `587` | SMTP port |
| `MAIL_USERNAME` | `resend` | SMTP username |
| `MAIL_PASSWORD` | _(blank)_ | SMTP password / API key |

The current local configuration activates the `mailtrap` profile by default in `application.yml`, so local runs can exercise real SMTP delivery through Mailtrap. Production should use `prod` with production SMTP settings and secrets outside source control.

---

## 13. CONFIGURATION + PROPERTIES REVIEW

### application.yml — Annotated

```yaml
spring:
  profiles:
    active: mailtrap
  datasource:
    url: jdbc:h2:mem:recruiter-portal-dev;MODE=PostgreSQL;...
    # ↑ In-memory H2, wiped on restart. PostgreSQL MODE for compatibility.
  jpa:
    hibernate:
      ddl-auto: update   # Auto-creates/updates tables. NEVER use in prod.
    open-in-view: false  # Best practice: do not keep session open for view rendering
  servlet:
    multipart:
      max-file-size: 50MB          # Per-file limit
      max-request-size: 110MB      # Total request limit
  mail:
    host: ${MAIL_HOST:smtp.resend.com}     # SMTP provider host
    port: ${MAIL_PORT:587}
    username: ${MAIL_USERNAME:resend}
    password: ${MAIL_PASSWORD:}            # MUST set in production
    properties:
      mail.smtp.auth: true
      mail.smtp.starttls.enable: true

server:
  tomcat:
    max-part-count: ${PORTAL_MAX_MULTIPART_PARTS:75}

app:
  public-base-url: ${PUBLIC_BASE_URL:http://localhost:8080}  # Used in Stripe success/cancel URLs

stripe:
  secret-key:     ${STRIPE_SECRET_KEY:}        
  webhook-secret: ${STRIPE_WEBHOOK_SECRET:}    # Stripe webhook signing secret (whsec_...)
  currency: gbp
  prices:
    quick-amount-pence:    ${STRIPE_QUICK_AMOUNT_PENCE:4900}     # £49.00
    standard-amount-pence: ${STRIPE_STANDARD_AMOUNT_PENCE:9900}  # £99.00
    premium-amount-pence:  ${STRIPE_PREMIUM_AMOUNT_PENCE:24900}  # £249.00
    custom-amount-pence:   ${STRIPE_CUSTOM_AMOUNT_PENCE:39900}   # £399.00

recruiter:
  portal:
    public-base-url: ${PUBLIC_BASE_URL:http://localhost:8080}  # Used in email body links
    storage-root: uploads           # Relative to working directory
    jd-analysis-enabled: false      # Feature flag — future use
    max-separate-cv-files: ${PORTAL_MAX_SEPARATE_CV_FILES:50}
    email:
      enabled:      ${PORTAL_EMAIL_ENABLED:false}          # MUST be true to send real emails
      from-address: ${PORTAL_EMAIL_FROM:no-reply@example.com}
      from-name:    ${PORTAL_EMAIL_FROM_NAME:Recruiter Screening}
      admin-address: ${PORTAL_ADMIN_EMAIL:}                # Recipient of admin notifications
      reply-to:     ${PORTAL_EMAIL_REPLY_TO:}              # Optional reply-to header
    admin:
      username: ${PORTAL_ADMIN_USERNAME:admin}    # MUST override in production
      password: ${PORTAL_ADMIN_PASSWORD:change-me} # MUST override in production
```

### Multi-Profile Configuration

Profile blocks use Spring Boot's document-level profile activation.

**`mailtrap` profile:**
```yaml
spring:
  config:
    activate:
      on-profile: mailtrap
  mail:
    host: sandbox.smtp.mailtrap.io
    port: 2525

recruiter:
  portal:
    email:
      enabled: true
```
This profile keeps the local H2 database but uses `SmtpEmailService` for real email delivery through Mailtrap. It is currently the default active profile for local production-like testing.

**`persistent-h2` profile:**
```yaml
spring:
  config:
    activate:
      on-profile: persistent-h2
  datasource:
    url: jdbc:h2:file:./data/recruiter-portal;MODE=PostgreSQL;...
```
Uses a file-based H2 database. Survives restarts. Good for extended local development without setting up PostgreSQL.

**`prod` profile:**
```yaml
spring:
  config:
    activate:
      on-profile: prod
  datasource:
    url: ${DATABASE_URL}
    driver-class-name: org.postgresql.Driver
    username: ${DATABASE_USERNAME}
    password: ${DATABASE_PASSWORD}
  jpa:
    hibernate:
      ddl-auto: validate    # ← Safe for production
```
`ddl-auto: validate` verifies the schema matches the entities but makes no changes. Schema must be managed via migration scripts (Flyway/Liquibase) in production. Currently there are no migration scripts — see Section 18.

### Environment Variables — Complete Reference

| Variable | Security | Purpose |
|----------|----------|---------|
| `PORTAL_ADMIN_USERNAME` | Medium | Admin login username |
| `PORTAL_ADMIN_PASSWORD` | **High — never commit** | Admin login password |
| `DATABASE_URL` | **High — never commit** | PostgreSQL connection string |
| `DATABASE_USERNAME` | High | DB username |
| `DATABASE_PASSWORD` | **High — never commit** | DB password |
| `PUBLIC_BASE_URL` | Low | Base URL for Stripe success/cancel URLs and email links (e.g., `https://yourportal.com`) |
| `STRIPE_SECRET_KEY` | **High — never commit** | Stripe API secret key (`live_...` or `test_...`) |
| `STRIPE_WEBHOOK_SECRET` | **High — never commit** | Stripe webhook signing secret (`whsec_...`) |
| `STRIPE_QUICK_AMOUNT_PENCE` | Low | Price override for Quick Screen (default: 4900 = £49) |
| `STRIPE_STANDARD_AMOUNT_PENCE` | Low | Price override for Standard Screen (default: 9900 = £99) |
| `STRIPE_PREMIUM_AMOUNT_PENCE` | Low | Price override for Premium Campaign (default: 24900 = £249) |
| `STRIPE_CUSTOM_AMOUNT_PENCE` | Low | Price override for Custom Screening (default: 39900 = £399) |
| `PORTAL_EMAIL_ENABLED` | Low | Set `true` to send real emails (default: `false`) |
| `PORTAL_EMAIL_FROM` | Low | Sender address for all emails |
| `PORTAL_EMAIL_FROM_NAME` | Low | Sender display name |
| `PORTAL_ADMIN_EMAIL` | Low | Recipient for admin new-submission notifications |
| `PORTAL_EMAIL_REPLY_TO` | Low | Optional reply-to address |
| `MAIL_HOST` | Low | SMTP host (default: `smtp.resend.com`) |
| `MAIL_PORT` | Low | SMTP port (default: `587`) |
| `MAIL_USERNAME` | Low | SMTP username (default: `resend`) |
| `MAIL_PASSWORD` | **High — never commit** | SMTP password / API key |
| `PORTAL_MAX_MULTIPART_PARTS` | Low | Max multipart parts per upload (default: `75`) |
| `PORTAL_MAX_SEPARATE_CV_FILES` | Low | Max separate CV files (default: `50`) |

### What Should NEVER Be Committed For Production

- Admin credentials (`PORTAL_ADMIN_PASSWORD`)
- Database credentials (`DATABASE_URL`, `DATABASE_PASSWORD`)
- Stripe keys (`STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`)
- SMTP password (`MAIL_PASSWORD`)

Most production-facing settings use `${ENV_VAR:default}` syntax. The local `mailtrap` profile currently contains local testing credentials by project choice; production secrets should still be supplied outside source control and rotated if exposed.

---

## 14. DEPLOYMENT + OPERATIONS REVIEW

### Local Development

```bash
# Fast: in-memory H2, wiped on restart
./mvnw spring-boot:run
# Current default profile is mailtrap, so this also uses real SMTP via Mailtrap.

# Persistent local: H2 file-based, data survives restarts
SPRING_PROFILES_ACTIVE=persistent-h2 ./mvnw spring-boot:run

# Access at http://localhost:8080
# Admin panel at http://localhost:8080/admin/submissions
# Admin credentials: admin / change-me (from application.yml defaults)
```

### Production Deployment (Railway or Render)

**Option 1: Railway**
1. Connect GitHub repository
2. Railway auto-detects Spring Boot (via `pom.xml`)
3. Set environment variables: `SPRING_PROFILES_ACTIVE=prod`, `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `PORTAL_ADMIN_USERNAME`, `PORTAL_ADMIN_PASSWORD`
4. Add PostgreSQL add-on (Railway provides one)
5. **Add a persistent volume** mounted at `/app/uploads` (or set `RECRUITER_PORTAL_STORAGE_ROOT` to the volume mount path)
6. Set `SERVER_PORT` if needed (Railway uses 8080 by default)

**Option 2: Render**
1. Create Web Service from GitHub
2. Build command: `./mvnw package -DskipTests`
3. Start command: `java -jar target/recruiter-portal-*.jar`
4. Environment variables as above
5. Add PostgreSQL database (Render provides one)
6. Add Disk add-on for file persistence (mount at `/uploads`)

**Option 3: Docker**
```dockerfile
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/recruiter-portal-*.jar app.jar
VOLUME /app/uploads
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```
```bash
docker build -t recruiter-portal .
docker run -p 8080:8080 \
  -v /host/uploads:/app/uploads \
  -e SPRING_PROFILES_ACTIVE=prod \
  -e DATABASE_URL=jdbc:postgresql://db:5432/portal \
  -e DATABASE_USERNAME=portal \
  -e DATABASE_PASSWORD=secret \
  -e PORTAL_ADMIN_USERNAME=admin \
  -e PORTAL_ADMIN_PASSWORD=strongpassword \
  recruiter-portal
```

### Critical Production Requirements

1. **Persistent volume for uploads** — without this, files are lost on every restart
2. **PostgreSQL database** — H2 in-memory is not suitable for production
3. **HTTPS** — provided by platform, but must redirect HTTP → HTTPS
4. **Admin password** — must not be `change-me`
5. **`ddl-auto: validate`** — do not use `update` or `create` in production
6. **Schema migrations** — need Flyway or Liquibase scripts to manage schema changes

### Backup Concerns

**Database:** Most hosted PostgreSQL providers (Railway, Render, Supabase, Neon) provide automatic daily backups. Verify this is enabled and test restoration.

**Files:** The `uploads/` directory is not backed up by default. For production:
- Use S3 (inherently replicated, versioned)
- Or set up scheduled rsync to a separate storage location
- Or use platform backup solutions

**File + DB consistency:** If the database is restored from a backup but the filesystem isn't (or vice versa), DB records will point to files that don't exist (or files will exist with no DB records). Keep backups in sync.

---

## 15. CODE QUALITY REVIEW

### Strengths

**1. Clean architecture with proper layering.** The controller → service → repository + storage hierarchy is well-respected. Business logic lives in the service layer, not in controllers.

**2. Proper use of interfaces for extensible services.** `FileStorageService` and `EmailService` are interfaces. This is correct — it makes the system easy to extend without modifying the core logic.

**3. Typed configuration (`PortalProperties`).** Using `@ConfigurationProperties` instead of scattering `@Value` annotations is the right approach. It enables validation, IDE autocompletion, and testability.

**4. Cryptographically secure token generation.** `SecureRandom` with 32 bytes for the access token is strong and correct.

**5. Post-Redirect-Get on form submission.** Prevents duplicate submissions on browser refresh.

**6. Path traversal protection.** The `!target.startsWith(root)` check in `LocalFileStorageService` prevents directory escape.

**7. Explicit `anyRequest().denyAll()`.** Safer than `.authenticated()` — unknown routes are blocked.

**8. `open-in-view: false`.** Avoids the lazy-loading Hibernate anti-pattern that can cause N+1 queries in views.

**9. Relative `storagePath` in DB.** Moving the storage root does not require DB migration.

**10. Feature flag (`jd-analysis-enabled`).** Future-proofing without complexity today.

### Weaknesses & Technical Debt

**1. No global exception handler (`@ControllerAdvice`).**  
`NoSuchElementException` on an invalid token is now caught in `requireSubmissionByToken()` and returns 404 — that specific case is fixed. However, `IOException` from file operations is still unhandled and will surface as a Spring generic 500. A `GlobalExceptionHandler` with `@ExceptionHandler` methods would provide proper error pages for all edge cases.

**2. File operations not atomic with the database transaction.**  
In `SubmissionService.create()`, if a file write fails halfway through saving multiple CVs, the already-written files are orphaned on disk. The DB transaction rolls back but the filesystem doesn't. A compensating cleanup mechanism is needed.

**3. Validation logic duplicated between Java and JavaScript.**  
`allowedShortlistSizes()` in `HomeController` and `packageConfig.shortlistOptions` in `submit.html` must be kept in sync manually. Consider rendering the allowed sizes from the server (e.g., `th:data-allowed-sizes` attributes) and reading them in JS.

**4. `AdminController` directly uses `UploadedFileRepository`.**  
A minor boundary violation. The file lookup in `downloadFile()` should go through `SubmissionService`. Low priority but technically impure.

**5. No database migration tooling (Flyway / Liquibase).**  
`ddl-auto: update` works in development but is dangerous in production (can drop columns, miss complex migrations). Before production deployment, migration scripts are needed.

**6. No pagination on admin submissions list.**  
`findAll()` with `Sort` returns all submissions in one query. At 1,000+ submissions, this becomes slow. The admin table should be paginated.

**7. `Submission.contactName` is nullable but there is no null-safety in templates.**  
Templates show `th:text="${submission.contactName}"` directly — if null, shows empty string (safe in Thymeleaf). But the model could add a defensive display utility.

**8. No audit logging.**  
No record of who changed a status, when, or why. Critical for a service business.

**9. Access tokens never expire.**  
A client from 2 years ago could still access their reports using the original link. No expiry logic exists.

**10. No healthcheck endpoint.**  
Platforms like Railway and Render use healthcheck endpoints to know when the app is ready. Spring Boot Actuator (`/actuator/health`) would solve this in minutes.

**11. Admin ZIP download uses original filenames.**  
If two CVs were uploaded with the same original filename (e.g., `CV.pdf` from two candidates), the ZIP will have duplicate entry names, and the second will overwrite the first. Add a counter suffix or use the UUID-named stored file.

---

## 16. FUTURE EVOLUTION ROADMAP

### Phase 1: Managed Portal (Current)

**What it is:** The admin handles intake, external screening, and report upload. Payment and email delivery are automated once reports are ready.

**Architecture:** Monolith, single instance, local storage.

**Capabilities (now implemented):**
- Client submission form with validation
- Admin dashboard with state-aware workflow controls
- Automated Stripe Checkout payment + webhook confirmation
- Real SMTP email (`SmtpEmailService`) active on `prod`, `smtp`, and `mailtrap` profiles
- Event-driven email architecture (post-commit via `TransactionalEmailEventListener`)
- Admin-uploaded reports
- Token-gated report download (payment-gated)
- Full payment audit trail on `Submission` entity

**Still needed before commercial launch:**
- PostgreSQL on a real host
- Persistent volume for file storage
- `PORTAL_ADMIN_PASSWORD` changed from default
- Flyway migrations (schema management)
- HTTPS (platform-level)
- Error pages for remaining unhandled failures (IOException, etc.)

---

### Phase 2: Hardening the Managed Portal

**Key changes:**

| Area | Change |
|------|--------|
| **Payment** | Add refunds/admin reconciliation views if needed |
| **Email** | Add sent timestamps and optional resend/audit history |
| **Reports** | Token-expiry added to access links |
| **Admin** | Email notification to admin on new submission |
| **Storage** | S3/R2 instead of local filesystem |
| **Security** | Expiring signed S3 URLs for report downloads |

**Architecture additions:**
```
+ S3FileStorageService
+ HTML email templates
+ AccessToken expiry timestamp in Submission entity
+ Spring Boot Actuator for healthchecks
+ Flyway for schema migrations
```

---

### Phase 3: Self-Service Platform

**Key changes:**

| Area | Change |
|------|--------|
| **Processing** | Admin uploads + processes replaced by async job queue |
| **AI screening** | Integrated AI engine (Spring AI / LangChain4j) |
| **Users** | Multiple admin users with role-based access |
| **Submissions** | Pagination, search, filtering, export |
| **Database** | Add index tuning, connection pooling (HikariCP already included) |
| **API** | REST API alongside the web interface |
| **Observability** | Structured logging, metrics, distributed tracing |

**Architecture additions:**
```
+ Spring Security with JPA-backed UserDetailsService
+ Redis (for session management at scale)
+ RabbitMQ or SQS (async screening job queue)
+ Spring AI + OpenAI/Anthropic SDK for CV analysis
+ Spring Batch for bulk processing
+ Prometheus + Grafana for metrics
+ Separate screening-worker service
```

```
Portal (intake + delivery)     Screening Worker
         │                           │
         │  job → queue → job        │
         └──────────────────────────>│
                                     │  reads CVs
                                     │  runs AI analysis
                                     │  generates reports
                                     │  uploads reports to S3
                                     │  calls portal API: mark reports ready
                                     └──────────────────────────>
```

---

### Phase 4: Multi-Tenant SaaS Platform

**Key changes:**

| Area | Change |
|------|--------|
| **Multi-tenancy** | Each recruiter/agency has their own account |
| **Billing** | Per-use or subscription billing, Stripe subscriptions |
| **Isolation** | Tenant-scoped data, isolated file storage paths |
| **Branding** | White-label capability |
| **Scale** | Kubernetes or ECS, autoscaling |
| **AI** | Custom model fine-tuning per industry vertical |

**Architecture additions:**
```
+ Tenant entity + TenantContext (thread-local)
+ Row-level security in PostgreSQL
+ Custom domain support
+ Stripe Customer + Subscription management
+ CDN for static assets
+ Read replicas for reporting queries
+ Async processing with dead-letter queues
+ Feature flags (LaunchDarkly or self-hosted)
```

---

## 17. ALIGNMENT REVIEW

### What Aligns Well

**The intake form is well-designed.** It captures everything needed to screen candidates — package type, company, JD (text or file), CVs, shortlist size, industry, consent. The dynamic JS enhancements (shortlist options changing per package) make it feel polished without over-engineering.

**The admin workflow matches the operational reality.** Downloading CVs, running screening externally, uploading reports, notifying the client, and relying on Stripe webhook payment confirmation are the exact actions a solo operator needs. The action panel is state-aware, so invalid workflow actions are disabled and the next action is visually primary.

**The two-entity database model is correct.** Keeping `UploadedFile` separate from `Submission` was the right call. The system needs to track multiple files per submission with per-file metadata.

**Service interfaces are future-ready.** `FileStorageService` and `EmailService` as interfaces means S3 and real email can be swapped in without architectural changes.

**Access token design is strong.** Capability-based access to reports is the right pattern. No separate login for clients, no magic links that expire too quickly.

**The `denyAll()` security posture is correct.** Routes not explicitly listed are blocked.

**Spring Boot 4 / Java 21.** Using the current versions is the right call — virtual threads (via `server.tomcat.threads.virtual.enabled=true`), modern API, long support lifecycle.

---

### What Deviates or Could Be Improved

**Invalid token now returns 404.** `requireSubmissionByToken()` now catches `NoSuchElementException` and throws `ResponseStatusException(NOT_FOUND)` — this was fixed. The UX is still Spring's default error page rather than a branded one, but the HTTP status is correct.

**Email is now real.** `SmtpEmailService` is implemented and active on the `prod`, `smtp`, and `mailtrap` profiles. The event-driven architecture (`TransactionalEmailEventListener`) ensures emails fire after DB commits, not during them. The four emails (admin notification, client confirmation, reports ready, payment confirmed) are all implemented with proper body text.

**No persistent storage configured by default.** The README describes this, but it's easy to deploy to Railway/Render and lose all data on restart. A startup warning (logged at WARN) if using in-memory H2 in a non-local environment would help.

**The admin submissions list loads all records.** For now fine. As submissions accumulate over months, this will become slow and eventually break (out-of-memory). Pagination should be added before significant volume.

**Stripe payment is automated.** Checkout Sessions and webhook confirmation are implemented. The remaining risk is operational configuration: `stripe.secret-key` and `stripe.webhook-secret` must be real values for the active profile/environment.

**No example of what reports should look like in the admin.** The example report templates (`example-screening-report.html`, `example-candidate-report-joe-bloggs.html`) are on the public site to show clients. But the admin has no template for generating consistent reports. The "generate reports externally" step is entirely undocumented.

**Duplicate validation logic.** The JS in `submit.html` replicates the server-side shortlist size rules. This is a maintenance burden.

---

### Complexity Assessment

The application is **appropriately simple for an MVP**. The code is readable, the architecture is clean, and the scope is well-controlled. There is no over-engineering. The key remaining shortcuts are local file storage, single-admin authentication, and no migration tool.

The main risk is not complexity — it's operational readiness: persistent storage, production database migrations, production secrets, and webhook/email configuration.

---

## 18. FINAL RECOMMENDATIONS

### Immediate Fixes (Before First Real Client)

| Priority | Fix | Status | Effort |
|----------|-----|--------|--------|
| **Critical** | Configure persistent volume for uploads in deployment | **Open** | 1 hour |
| **Critical** | Set strong `PORTAL_ADMIN_PASSWORD` in all environments | **Open** | 15 min |
| **Critical** | Switch to PostgreSQL for production | **Open** | 1 hour |
| **Critical** | Set `STRIPE_SECRET_KEY` and `STRIPE_WEBHOOK_SECRET` in production | **Open** | 15 min |
| **Critical** | Set `PORTAL_EMAIL_ENABLED=true` and configure SMTP in production | **Open** | 30 min |
| **High** | Add `@ControllerAdvice` for remaining unhandled exceptions (IOException → 500) | **Open** | 2 hours |
| **Done** | Real SMTP email (`SmtpEmailService`) | **Implemented** | — |
| **Done** | Stripe Checkout + webhook payment automation | **Implemented** | — |
| **Done** | 404 on invalid access token | **Implemented** | — |
| **Done** | Access token masked in logs | **Implemented** | — |

### Medium-Term Improvements (Within First Month)

| Priority | Improvement | Effort |
|----------|-------------|--------|
| **High** | Add Flyway migrations for schema management | 3–4 hours |
| **High** | Add Spring Boot Actuator (healthcheck endpoint) | 30 min |
| **Medium** | Paginate admin submissions list | 2 hours |
| **Medium** | Add token expiry (timestamp on Submission, check in ReportAccessController) | 2 hours |
| **Medium** | Extract layout fragment in Thymeleaf (header/footer) | 2 hours |
| **Medium** | Add file content type validation via Apache Tika | 3–4 hours |
| **Medium** | Branded error pages (404, 403, 500) | 2 hours |

### What NOT to Change Yet

- The clean layered architecture — it is correct and does not need restructuring
- The service interfaces — they are already correctly abstracted
- The enum-driven package type system — it is well-designed
- The access token generation — it is cryptographically sound
- The file storage path structure — it is correct and S3-compatible

### What to Delay

- S3 migration — only needed when moving to multi-instance deployment or needing file durability guarantees
- Multi-user admin — only needed when the team grows
- AI integration in the portal — the external-engine model is fine for MVP
- Queue-based processing — only needed when volume justifies it

### Highest Risk Areas

1. **Ephemeral file storage** — files lost on every restart in a default platform deployment without a persistent volume
2. **No schema migration tooling** — deploying a schema change in production is dangerous with `ddl-auto: update`
3. **Stripe secrets not configured** — if `STRIPE_WEBHOOK_SECRET` is blank, all webhooks are rejected → manual override required for every payment
4. **Email disabled by default** — `PORTAL_EMAIL_ENABLED` defaults to `false`; must be explicitly enabled with SMTP credentials

### Highest Value Improvements

1. Persistent file storage (volume mount or S3) → data survives deployments
2. Flyway migrations → schema changes are safe and repeatable in production
3. Paginated admin list → keeps the admin panel fast as submissions grow
4. Branded error pages → failures look handled rather than broken

### Easiest Wins

1. Spring Boot Actuator (add dependency, 30 minutes)
2. WARN on startup if using in-memory H2 in a non-dev profile
3. ZIP duplicate filename fix (add index prefix to entry names)
4. Confirmation dialog on "Admin override: mark paid manually" button

---

## 19. ADMIN LOGIN & FEATURES

### How to Login

1. Navigate to **`/admin/login`** (or click to any `/admin/**` route — you will be redirected to the login page)
2. Enter the admin credentials:
   - **Username:** `admin` (or the value of `PORTAL_ADMIN_USERNAME`)
   - **Password:** `change-me` (or the value of `PORTAL_ADMIN_PASSWORD`)
3. Click "Sign in"
4. On success, you are redirected to `/admin/submissions`

To log out, click the **Logout** button in the top-right of any admin page. This POSTs to `/admin/logout` and redirects to `/`.

**In production:** Set `PORTAL_ADMIN_USERNAME` and `PORTAL_ADMIN_PASSWORD` environment variables. The defaults `admin` / `change-me` are **not safe for production**.

---

### Admin Features by Page

#### `/admin/submissions` — Submissions List

Shows a table of all submissions ordered by newest first. Columns:
- Reference (e.g., `SUB-20260508-GPQJJF`)
- Company name
- Vacancy title
- Package type
- Client email
- Status badge
- Created date
- "Details" button → navigates to the detail page

---

#### `/admin/submissions/{id}` — Submission Detail

The main admin workspace. Divided into two columns:

**Left column (submission data):**
- Full metadata: company, contact, vacancy, industry, package, shortlist size, consent
- Report access link (the `/reports/{token}` URL the client uses)
- Job description text (or "Uploaded as file only")
- Additional notes
- File table with download links for each file
- "Download CV ZIP" button — downloads all CV files as a single ZIP

**Right column (actions):**

**Status panel:**
- Current status and payment status badges
- State-aware action buttons: Start review, Start screening, Send report ready email, Admin override mark paid
- Invalid actions are visible but disabled; the current next step is the primary button
- Uploading the first generated report replaces separate "mark reports ready" and "mark payment pending" actions

**Manual payment fallback panel:**
- Legacy/manual Stripe payment link input
- Save button — enabled only when reports exist and payment is pending
- Normal client payment uses automatic Stripe Checkout from `/reports/{token}`

**Upload generated report panel:**
- File upload input (accepts PDF, CSV)
- Upload button — enabled after screening starts; saves the file as `GENERATED_REPORT`, sets status to `REPORTS_READY`, and sets payment status to `PAYMENT_PENDING`
- Multiple reports can be uploaded (one per upload action)
- Uploaded reports appear in the client's report download page (after payment)

---

### Admin Workflow Summary

```
1. New submission arrives → appears in /admin/submissions with status SUBMITTED
2. Admin clicks Details → reviews company, vacancy, notes
3. Admin clicks "Start review" → status → REVIEWING
4. Admin clicks "Download CV ZIP" → downloads all candidate CVs
5. Admin opens their external screening tool, runs analysis
6. Admin generates report documents (PDFs)
7. Admin returns to portal detail page
8. Admin clicks "Start screening" → status → PROCESSING
9. Admin uploads report files via "Upload generated report"
   → status auto-advances to REPORTS_READY
   → paymentStatus auto-advances to PAYMENT_PENDING
10. Admin clicks "Send report ready email"
    → sends notification to client when SMTP is active
11. Client opens the access link, clicks "Pay securely with Stripe", and pays via Stripe Checkout
12. Stripe webhook marks paymentStatus → PAID and status → COMPLETED
13. Client refreshes their reports page → downloads are now enabled
```

---

## 20. SIMPLIFIED MENTAL MODEL

### The System in One Paragraph

The Recruiter Screening Portal is a **post office** for hiring work. Recruiters (clients) walk up to the counter, hand over a job description and a stack of CVs, and get a ticket (reference number). Behind the scenes, the operator picks up those files, runs a screening process on their own machine, and produces professional reports. They then upload those reports back to the portal and hand the client a tracking URL. When the client pays, the reports are unlocked and downloadable. The portal itself is just the counter, the filing cabinet, and the delivery slot — the actual work happens elsewhere.

---

### The Most Important Concepts to Understand First

1. **The portal is intake + delivery only** — it does not screen candidates
2. **`Submission` + `UploadedFile`** — two entities, one orchestration point (`SubmissionService`)
3. **Status flow** — `SUBMITTED → REVIEWING → PROCESSING → REPORTS_READY → COMPLETED`
4. **Access token** — the only way clients access their reports; cryptographically unforgeable
5. **`FileStorageService` interface** — the abstraction that enables S3 migration without changing business logic
6. **Automated Stripe payment** — client pays on Stripe Checkout; webhook fires and marks paid automatically

---

### The Most Important Risks

1. **Production email/Stripe secrets must be correct** — misconfigured SMTP or webhook secrets break notifications/payment unlocks
2. **Files are ephemeral** — deploy to Railway/Render without a persistent volume and lose all uploaded files on restart
3. **No schema migration tooling** — upgrading the schema in production is risky without Flyway
4. **Access tokens never expire** — old clients can still access reports indefinitely (open gap)
5. **Stripe webhook misconfiguration** — if `stripe.webhook-secret` is wrong/blank, all payment webhooks are rejected
6. **Single admin account, no audit trail** — no record of who did what

---

### The Most Important Future Architectural Decisions

1. **When to add payment/admin reconciliation views** — useful once payment volume grows
2. **When to migrate to S3** — required for multi-instance deployment or guaranteed file durability
3. **When to add multi-admin support** — requires replacing `InMemoryUserDetailsManager` with a JPA-backed `UserDetailsService`
4. **When to integrate the AI engine** — whether to keep it external (current model) or embed it as a Spring service with a job queue
5. **When to add proper schema migrations** — should happen before the first production deployment where you expect schema to evolve

---

*Document updated through codebase analysis. All code references are accurate as of the codebase state on 2026-05-11 on branch `feat/redefine-packages`.*
