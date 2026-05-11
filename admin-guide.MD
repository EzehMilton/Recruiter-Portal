# Admin User Guide
## Recruiter Screening Portal — Fulfilling a Screening Request

This guide walks you through everything you need to do from the moment a new screening request arrives, to the moment the client can download their finished reports.

---

## CONTENTS

1. [Logging In](#1-logging-in)
2. [You've Been Notified — What to Do First](#2-youve-been-notified--what-to-do-first)
3. [Opening and Reviewing the Submission](#3-opening-and-reviewing-the-submission)
4. [Downloading the Client's Files](#4-downloading-the-clients-files)
5. [Running the Screening](#5-running-the-screening)
6. [Uploading the Generated Reports](#6-uploading-the-generated-reports)
7. [Notifying the Client](#7-notifying-the-client)
8. [Payment — What Happens Automatically](#8-payment--what-happens-automatically)
9. [Verifying the Client Can Download](#9-verifying-the-client-can-download)
10. [The Manual Payment Override](#10-the-manual-payment-override)
11. [Status Reference — What Each Status Means](#11-status-reference--what-each-status-means)
12. [The Email Delivery Card — What It Tells You](#12-the-email-delivery-card--what-it-tells-you)
13. [Tips, Warnings, and Common Situations](#13-tips-warnings-and-common-situations)

---

## 1. LOGGING IN

Open your browser and go to:

```
http://localhost:8080/admin/login
```

Replace `localhost:8080` with your live domain if deployed (e.g., `https://yourportal.com/admin/login`).

Enter your admin username and password, then click **Sign in**.

> **Default credentials for local development only:**  
> Username: `admin`  
> Password: `change-me`  
>
> In any live environment these must be changed via environment variables (`PORTAL_ADMIN_USERNAME` and `PORTAL_ADMIN_PASSWORD`). Never use the defaults with real client data.

After signing in you land on the **Submissions** list — a table showing every submission, newest at the top.

To **log out** at any time, click the **Logout** button in the top-right corner of any admin page.

---

## 2. YOU'VE BEEN NOTIFIED — WHAT TO DO FIRST

When a client submits a vacancy through the portal, the system automatically sends you a notification email (when email is configured in production). It arrives at the admin email address configured on your deployment.

**The notification email looks like this:**

> **Subject:** New screening submission - SUB-20260510-ABCDEF
>
> New screening submission received.
>
> Reference: SUB-20260510-ABCDEF  
> Company: Acme Healthcare Ltd  
> Contact: Sarah Johnson  
> Contact email: sarah@acmehealthcare.com  
> Vacancy: Senior Java Developer  
> Package: Standard Screen  
> Shortlist size: 5  
> Industry: Technology  
> Created: 2026-05-10 14:30
>
> Admin link:  
> https://yourportal.com/admin/submissions/42

Click the admin link to go directly to the submission. Or go to `/admin/submissions` and click **Details** on the new row at the top.

> **If email is not yet configured** (during development or early setup), check `/admin/submissions` regularly. New submissions appear at the top with status `SUBMITTED`.

**Delivery windows by package — know your deadline:**

| Package | You must deliver reports by |
|---------|-----------------------------|
| Quick Screen | 24 hours after submission |
| Standard Screen | 24 hours after submission |
| Premium Campaign | 24 hours after submission (same-day where possible) |
| Custom Screening | 1 hour after submission (where agreed) |

The exact deadline timestamp is shown on the submission detail page — you do not need to calculate it yourself.

---

## 3. OPENING AND REVIEWING THE SUBMISSION

Click **Details** on the submission row to open the detail page.

Before doing any work, read the entire page. Here is what to look for and why it matters:

---

### Submission Metadata (top-left card)

| Field | What to check |
|-------|---------------|
| **Company** | Who the client is |
| **Contact** | The person who submitted — their name and email |
| **Vacancy** | The exact job title you are screening for |
| **Industry** | Helps calibrate the screening approach |
| **Package** | Determines the shortlist depth — read carefully |
| **Shortlist size** | The exact number of candidates the client requested. Do not exceed this |
| **Consent accepted** | Should always say **Yes** — confirms GDPR consent to process the CVs |
| **Time/Date of submission** | When the request arrived |
| **Deadline** | When reports are due — calculated automatically |
| **Report link** | The URL the client uses to access reports — do not share until reports are uploaded |

---

### Job Description (second card on the left)

This shows either:
- The full job description text the client pasted in, or
- The message **"Uploaded as file only."** — which means the client uploaded a JD document. You will find it in the files table below (category `JOB_DESCRIPTION`).

Read the entire job description. This is your primary input for the screening.

---

### Notes (third card on the left)

Optional extra information from the client — specific skills, certifications, salary context, urgency, or shift patterns. For **Custom** package submissions, the client will have described their CV volume, specialist requirements, and agreed delivery time here.

---

### Uploaded Files (bottom-left card)

A table of every file the client uploaded. You will see:
- `CV` — the candidate files to be screened
- `JOB_DESCRIPTION` — if the client uploaded a JD document rather than pasting it

Confirm CVs are present and that the count looks reasonable for the package selected. If something is missing, contact the client before proceeding.

---

### Start Review

Once you have read everything, click **Start review** in the status panel on the right.

This changes the status to `REVIEWING` — useful for tracking where each submission is when you have several in flight. The client does not see this.

The admin action panel is state-aware. Buttons that are not valid for the current stage remain visible but disabled, so the next valid action is the most obvious one.

---

## 4. DOWNLOADING THE CLIENT'S FILES

You need two things for screening:
1. The candidate CVs
2. The job description

---

### Downloading All CVs at Once

At the top-right of the **Uploaded files** card, click **Download CV ZIP**.

Your browser downloads a ZIP named `{reference}-incoming.zip`, for example:
```
SUB-20260510-ABCDEF-incoming.zip
```

Open it. It contains all the candidate CV files with their original filenames — exactly as the client uploaded them.

> **If the client uploaded a single ZIP of their own** (which they can do for large batches), that ZIP will be inside the downloaded ZIP. Extract the inner ZIP to find the individual CVs.

---

### Downloading the Job Description (if uploaded as a file)

If the files table contains a row with category **JOB_DESCRIPTION**, click the **Download** button on that row.

If the JD was pasted as text, copy it from the Job description card on the left.

---

### Start Screening

Once you have the files and are starting the screening, click **Start screening**. This updates the status to `PROCESSING`.

---

## 5. RUNNING THE SCREENING

Open your external screening system with the downloaded files.

What you need:
- The job description (text or file)
- The CV files (from the ZIP)
- The **Shortlist size** and **Package type** from the submission metadata

Run the screening according to your standard process. The portal handles intake and delivery only — it does not perform screening.

When complete, you will have **at least one and up to ten PDF report files**:
- A **screening summary report** — ranked shortlist overview with recommended next steps
- **Per-candidate reports** — one per shortlisted candidate, with role-fit analysis and interview questions
- Optionally a **ranking CSV**

> **Name your files clearly before uploading.** The original filename is what the client sees on their download page. Good examples:
> - `SUB-20260510-ABCDEF-screening-summary.pdf`
> - `SUB-20260510-ABCDEF-candidate-1-jane-smith.pdf`
> - `SUB-20260510-ABCDEF-candidate-2-john-doe.pdf`

---

## 6. UPLOADING THE GENERATED REPORTS

Return to the submission detail page. The **Upload generated report** card is at the bottom of the right column.

The upload control is enabled only after the submission has reached `PROCESSING`. This prevents reports being uploaded before the review/screening workflow has started.

### Uploading One Report

1. Click **Choose File** (the file input)
2. Select your first report PDF
3. Click **Upload report**
4. Wait for the green **"Report uploaded successfully."** confirmation
5. The page reloads and the file appears in the uploaded files table with category `GENERATED_REPORT`

After the first upload, the submission status automatically becomes `REPORTS_READY` and payment status becomes `PAYMENT_PENDING`. The client's reports page now shows the payment prompt.

There are no separate **Mark reports ready** or **Mark payment pending** buttons in the normal workflow. Uploading the first generated report performs both state changes automatically.

### Uploading Multiple Reports (up to 10)

Upload one file at a time — repeat the process for each report:

1. Click **Choose File** → select the next PDF → **Upload report** → wait for green confirmation
2. Repeat until all reports are uploaded

> **If you see a red error message:** "Choose a PDF or CSV report file before uploading." — you clicked the button without selecting a file first. Pick a file and try again.

### Checking the Uploads

After all uploads, scroll to the **Uploaded files** table and confirm:
- All your report files appear with category `GENERATED_REPORT`
- The filenames look correct
- The file sizes look right (a near-zero file size suggests something went wrong — re-upload)

---

## 7. NOTIFYING THE CLIENT

Once all reports are uploaded, notify the client their reports are ready.

Click **Send report ready email** in the status panel.

### What happens next depends on your deployment:

**With SMTP email configured:**  
The system sends the client an email automatically:
> **Subject:** Your screening reports are ready - SUB-20260510-ABCDEF  
>
> Your screening reports are ready.
>
> Vacancy: Senior Java Developer  
> Reference: SUB-20260510-ABCDEF
>
> Open the secure link below to complete payment and access your reports:  
> https://yourportal.com/reports/sD9kXmE3...

A green **"Reports ready email queued for delivery."** message appears on the page confirming it was sent.

**Without email configured (development or unconfigured):**  
A yellow warning appears: *"Email is disabled. Copy the report link and notify the client manually."*

In this case, copy the **Report link** from the metadata card at the top left and send it to the client's email address manually. A template message:

> Hi [Contact Name],
>
> Your screening reports for [Vacancy Title] are ready.
>
> Access them here: [paste report link]
>
> Payment is required before you can download the files. You will see a secure Stripe payment button on the page.
>
> Thank you for using our screening service.

---

## 8. PAYMENT — WHAT HAPPENS AUTOMATICALLY

**You do not need to do anything for payment in normal operation.** The entire payment flow is automated.

Here is what the client experiences, and what the system does behind the scenes:

---

### What the Client Sees

The client opens their report link (e.g., `https://yourportal.com/reports/sD9kX...`).

They see:
- Their vacancy title and package name
- The amount due (e.g., **GBP 99.00** for Standard Screen)
- A **"Pay securely with Stripe"** button

They click the button. The portal creates a Stripe Checkout session and redirects them to Stripe's secure, hosted payment page — pre-filled with their email address and labelled with their vacancy title.

They enter their card details and complete payment on Stripe.

---

### What Happens After Payment

Stripe sends an automatic notification to the portal (called a webhook). The portal:

1. Verifies the notification is genuinely from Stripe (cryptographic signature check)
2. Looks up the submission using the reference stored in the payment metadata
3. Marks the submission as **PAID** and **COMPLETED**
4. Records the Stripe session ID, payment intent ID, amount paid, currency, and timestamp
5. Sends the client a confirmation email:

> **Subject:** Payment confirmed - your screening reports are available  
>
> Payment confirmed.
>
> You can now download your screening reports using the secure link below:  
> https://yourportal.com/reports/sD9kX...

The client is redirected back to their reports page, where download buttons now appear for each report you uploaded.

---

### The Client's View After Payment

```
Payment confirmed. Download your reports below.

[SUB-20260510-ABCDEF-screening-summary.pdf]
[SUB-20260510-ABCDEF-candidate-1-jane-smith.pdf]
[SUB-20260510-ABCDEF-candidate-2-john-doe.pdf]
```

Each button downloads one report file.

---

### The Race Condition (Rare)

Occasionally Stripe's redirect back to the portal arrives slightly before the webhook. In this case the client sees:

> "Payment received. We are confirming it with Stripe. Refresh this page in a moment if downloads do not appear immediately."

They just need to refresh. The webhook typically arrives within seconds.

---

### Confirming Payment in Your Stripe Dashboard

Although the portal handles payment automatically, keep an eye on your Stripe dashboard to:
- Confirm money is landing in your account
- Match payments to submission references (stored in the Stripe session metadata)
- Spot any failed or disputed payments

---

## 9. VERIFYING THE CLIENT CAN DOWNLOAD

After the webhook has processed (or after you manually mark paid), do a quick check:

1. Find the **Report link** in the submission metadata card
2. Click it — it opens in a new tab
3. You should see **"Payment confirmed. Download your reports below."**
4. Each report you uploaded should appear as a download button
5. Click one to confirm it downloads correctly

If the submission shows status `COMPLETED` and payment status `PAID` but the client still sees the payment prompt, check that reports were actually uploaded — the payment button only appears when the system has reports to unlock.

---

## 10. THE MANUAL PAYMENT OVERRIDE

The red **"Admin override: mark paid manually"** button is for exceptional situations only. In normal operation, Stripe handles payment automatically and you will never need this button.

The button is enabled only after generated reports have been uploaded and payment status is `PAYMENT_PENDING`.

**Use it when:**
- A client paid you by bank transfer, invoice, or another method outside Stripe
- The Stripe webhook failed and the client has paid but the portal has not updated
- You are testing the system or granting complimentary access

**What it does:**
- Sets payment status to `PAID` and submission status to `COMPLETED`
- Records the current timestamp as the payment time
- Sends the client a payment-confirmed email (if email is configured)
- Shows a green **"Submission marked paid manually."** confirmation in the status card

**What it does NOT do:**
- It does not create a Stripe charge
- It does not verify any money was received
- It cannot be undone from the UI (you would need to update the database directly)

> **This button is intentionally styled in red** as a warning — use it deliberately and only when you are certain payment has been received by other means.

---

## 11. STATUS REFERENCE — WHAT EACH STATUS MEANS

### Submission Status

The submission status (grey badge) shows where the submission is in the workflow.

| Status | Meaning | Your next action |
|--------|---------|-----------------|
| `SUBMITTED` | Just arrived | Open and review it |
| `REVIEWING` | You're reading it | Download the files |
| `PROCESSING` | Screening is running | Complete and upload reports |
| `REPORTS_READY` | Reports uploaded | Send the report-ready email |
| `PAYMENT_PENDING` | Awaiting payment | Usually set automatically — no action needed |
| `COMPLETED` | Paid, reports available | Done |
| `ARCHIVED` | No further action | Done |

### Payment Status

The payment status (blue badge) controls whether the client can download their reports.

| Status | Meaning | Client impact |
|--------|---------|---------------|
| `NOT_REQUIRED_YET` | Reports not yet uploaded | No payment prompt shown |
| `PAYMENT_PENDING` | Reports ready, awaiting payment | "Pay securely with Stripe" shown |
| `PAID` | Payment confirmed | Download buttons appear |

> **The client cannot download their reports until payment status is `PAID`.** This is set automatically by the Stripe webhook after the client pays, or manually by the override button.

### How Statuses Change Automatically

| When you do this | Status also changes |
|------------------|--------------------|
| Upload first report file | Status → `REPORTS_READY` |
| Upload first report file | Payment status → `PAYMENT_PENDING` |
| Stripe webhook fires (client paid) | Status → `COMPLETED` |
| Stripe webhook fires (client paid) | Payment status → `PAID` |
| Click "Admin override: mark paid manually" | Status → `COMPLETED`, Payment status → `PAID` |

---

## 12. THE EMAIL DELIVERY CARD — WHAT IT TELLS YOU

The **Email delivery** card in the right column (below the status buttons) shows you the current email setup at a glance.

**Mode: Logging** — you are running in development. No real emails are sent. You must notify clients manually.

**Mode: SMTP** — the app is using a real email provider, such as Mailtrap locally or production SMTP in production. Emails are delivered automatically.

After clicking **Send report ready email**, the card also shows a flash message:

- **Green:** "Reports ready email queued for delivery." — the email was triggered successfully.
- **Yellow:** "Email is disabled. Copy the report link and notify the client manually." — email is turned off. Notify the client yourself.

The card also shows a persistent yellow warning if email is disabled, so you always know notifications won't be automatic without having to try first.

---

## 13. TIPS, WARNINGS, AND COMMON SITUATIONS

---

### The Client Cannot Download After Paying

Check the submission detail page:

1. Is **payment status** set to `PAID`? If still showing `PAYMENT_PENDING`, the webhook may not have arrived yet. Wait 30 seconds and refresh. If it still has not updated, use the **Admin override: mark paid manually** button.

2. Are **report files uploaded**? Check the files table for rows with category `GENERATED_REPORT`. If there are none, the upload may have failed — try uploading again.

3. Is there a **Stripe configuration error**? Check your application logs for errors from `StripeWebhookService`.

---

### The Client Paid But the Portal Still Shows PAYMENT_PENDING

This usually means the Stripe webhook has not arrived yet (normal, takes a few seconds) or was not delivered (webhook endpoint misconfigured). Options:

- **Wait and refresh:** Usually resolves within seconds.
- **Check Stripe dashboard → Webhooks:** Look for failed delivery attempts and retry them.
- **Use "Admin override: mark paid manually":** If the payment is confirmed in your Stripe dashboard and the webhook cannot be retried.

---

### Uploading Multiple Reports

Upload one at a time — select a file, click **Upload report**, wait for the green confirmation, then upload the next. Each adds a separate download button on the client's page. There is no limit on the number of reports per submission.

---

### You Need to Replace an Uploaded Report

There is no delete function in the portal. Options:
- Upload a corrected version alongside the old one — name it clearly (e.g., `...v2.pdf`) so the client knows which to use.
- For a full replacement, the old file will remain visible. Contact the client to clarify which file to download.

---

### A Custom Package Submission Arrives

Custom submissions have a **1-hour deadline** shown on the detail page. Read the Notes card carefully — the client will have described their specific requirements, urgency, and CV volume. Prioritise these immediately.

---

### The Client Has Not Received Their Notification Email

1. Check the **Email delivery** card on the submission detail page — is mode `SMTP` or `Logging`?
2. If `Logging`: email is disabled. Notify the client manually using the report link.
3. If `SMTP`: check your application logs for SMTP errors. Also check your spam settings and verify the from-address domain has SPF/DKIM records configured.
4. You can click **Send report ready email** again — it triggers the email again without changing any submission data.

---

### You Want to Waive Payment for a Client

Click **Admin override: mark paid manually**. This unlocks the downloads without any Stripe transaction. Use this for goodwill gestures, internal tests, or cases where payment was handled elsewhere.

---

### Keeping Track of Multiple Submissions

The submissions list at `/admin/submissions` shows everything sorted newest first. Status badges give a quick overview. A submission at `SUBMITTED` or `REVIEWING` needs attention. A submission at `COMPLETED` is done. Check this page at the start of each working day to identify anything overdue.

---

## QUICK REFERENCE — FULL WORKFLOW SUMMARY

```
1.  Receive admin notification email (or check /admin/submissions)

2.  Click Details on the new submission
    → Read: vacancy, package, shortlist size, deadline, JD, notes, files
    → Click: Start review

3.  Download the files
    → Click: Download CV ZIP
    → Download JD file if uploaded separately
    → Click: Start screening

4.  Run the external screening
    → Use your screening tool with the JD and CVs
    → Produce 1–10 PDF reports (summary + per-candidate + optional CSV)
    → Name files clearly before uploading

5.  Upload the reports (one at a time)
    → Choose File → Upload report → wait for green confirmation
    → Repeat for each report file
    → Confirm all appear in the Uploaded files table as GENERATED_REPORT

6.  Notify the client
    → Click: Send report ready email
    → If email is enabled: done — the email goes automatically
    → If email is disabled: copy the Report link, email the client manually

7.  Stripe handles payment automatically
    → Client opens link → clicks "Pay securely with Stripe"
    → Client pays on Stripe's hosted checkout page
    → Stripe webhook fires → portal marks PAID → COMPLETED
    → Client receives payment confirmation email
    → Client downloads their reports

8.  Verify (optional)
    → Click the Report link → confirm download buttons appear

9.  Override only when needed
    → Use "Admin override: mark paid manually" only for exceptional cases
      (bank transfer, webhook failure, waiving payment)
```

---

*For full technical detail on how the system works, see `HLD.MD` and `admin.MD`.*
