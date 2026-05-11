# Scaling Architecture — Decision Record
## Recruiter Screening Portal

**Scenario:** 1 million CV uploads per day  
**Date:** 2026-05-11  
**Status:** Decision record — not yet implemented  
**Audience:** Engineering leads, future architects, senior developers

---

## TABLE OF CONTENTS

1. [The Numbers That Drive Every Decision](#1-the-numbers-that-drive-every-decision)
2. [Current Architecture — What Breaks and Why](#2-current-architecture--what-breaks-and-why)
3. [Synchronous vs Asynchronous Processing](#3-synchronous-vs-asynchronous-processing)
4. [Queue-Based Architecture](#4-queue-based-architecture)
5. [GPU Workloads](#5-gpu-workloads)
6. [Rate Limiting](#6-rate-limiting)
7. [AI Token Cost Tracking](#7-ai-token-cost-tracking)
8. [Object Storage](#8-object-storage)
9. [Vector Databases](#9-vector-databases)
10. [Retry Mechanisms](#10-retry-mechanisms)
11. [Event Streaming](#11-event-streaming)
12. [Autoscaling](#12-autoscaling)
13. [Decision Summary Table](#13-decision-summary-table)
14. [Implementation Order](#14-implementation-order)
15. [What Does Not Change](#15-what-does-not-change)

---

## 1. THE NUMBERS THAT DRIVE EVERY DECISION

Every architectural decision below is grounded in these numbers. Before debating tools, understand the load.

| Metric | Calculation | Value |
|--------|------------|-------|
| CV uploads per day | given | 1,000,000 |
| CV uploads per second (peak at 2× average) | 1M ÷ 86,400 × 2 | ~23/sec |
| Average CV file size | industry estimate | ~200 KB |
| Total upload data per day | 1M × 200 KB | ~200 GB |
| Submissions per day (avg 20 CVs each) | 1M ÷ 20 | ~50,000 |
| Submissions per minute | 50,000 ÷ 1,440 | ~35/min |
| AI tokens per CV (screening + summary, est.) | prompt engineering estimate | ~8,000 tokens |
| Total AI tokens per day | 1M × 8,000 | ~8 billion tokens |
| AI cost per day at GPT-4o ($5/M input tokens) | 8B ÷ 1M × $5 | ~$40,000/day |
| AI cost per day at Claude Sonnet ($3/M input) | 8B ÷ 1M × $3 | ~$24,000/day |
| S3 egress cost (if 200 GB downloads/day) | 200 GB × $0.09 | ~$18/day (~$540/month) |
| PostgreSQL rows added per day | 50K submissions + 1M file records | ~1.05M rows/day |

**The two numbers that govern all other decisions:**

- **~23 uploads/second at peak** — this is the throughput the intake layer must absorb without blocking
- **~$40,000/day in AI costs** — this is the budget exposure that requires hard financial controls before AI is switched on

---

## 2. CURRENT ARCHITECTURE — WHAT BREAKS AND WHY

Understanding exactly where the current system fails at scale avoids over-engineering solutions to problems that do not exist yet.

### What the current system does

```
Client HTTP POST (with files)
         │
         ▼ (one Tomcat thread, held open)
HomeController.submit()
         │
         ▼
SubmissionService.create()  ← @Transactional — holds DB connection
  ├── save Submission row
  ├── write JD file to local disk        ← blocking I/O
  ├── write CV1 to local disk            ← blocking I/O
  ├── write CV2 to local disk            ← blocking I/O
  ├── ... (up to 50 files)
  ├── emailService.send (admin)          ← SMTP call in-thread
  └── emailService.send (client)         ← SMTP call in-thread
         │
         ▼
redirect to /submission/success/{reference}
```

### Failure modes at 1 million CVs/day

| Component | Current design | Failure at scale |
|-----------|---------------|-----------------|
| Tomcat thread pool | Default 200 threads | Each upload holds a thread for seconds. At 23 uploads/sec, threads exhaust immediately |
| Local filesystem | `./uploads/` on the server disk | 200 GB/day fills a typical 500 GB EBS volume in 2–3 days. No replication. Lost on container restart |
| `@Transactional create()` | Holds a DB connection for the entire upload | At 35 submissions/minute, connection pool exhausts before queue backs up |
| Email in HTTP thread | `SmtpEmailService` called synchronously (via event, but still blocks the same thread at high volume) | SMTP latency (100–500ms) multiplied by 50,000 submissions/day stacks up |
| Single JVM | Everything runs in one process | Cannot scale the AI processing layer independently of the web layer |
| No rate limiting | Any client can POST unlimited files | One misconfigured integration exhausts disk, threads, and AI budget simultaneously |
| No AI cost controls | No token tracking | A prompt bug at 1M CVs/day burns $40K before anyone notices |
| In-memory Spring events | `ApplicationEventPublisher` — lost on JVM crash | A crash between DB commit and email dispatch silently drops notifications |

### What does not break

- The `FileStorageService` interface — it was designed for this. Swapping `LocalFileStorageService` for `S3FileStorageService` requires no changes to business logic.
- The `Submission` + `UploadedFile` entity model — the schema is correct. It needs indexes and read replicas, not restructuring.
- Spring Security — stateless enough. The `InMemoryUserDetailsManager` is the only state that breaks under multiple instances.
- The access token design — cryptographically sound, no changes needed.
- Stripe Checkout + webhook — already idempotent, already automated.

---

## 3. SYNCHRONOUS VS ASYNCHRONOUS PROCESSING

### Decision

**Split every submission into two phases. Phase 1 (intake) stays synchronous and completes in under 200ms. Phase 2 (processing) is fully asynchronous.**

### The split

```
PHASE 1 — Synchronous (HTTP request thread)        Target: < 200ms
─────────────────────────────────────────────
Validate the form
Save Submission row to DB
Save UploadedFile metadata rows to DB
Publish "submission received" message to queue
Return reference number to client

PHASE 2 — Asynchronous (queue workers)            Target: < SLA (24h or 1h)
─────────────────────────────────────────────
Write file bytes to S3
Extract text from PDFs (OCR if needed)
Generate embeddings
Run AI screening per CV
Assemble shortlist report
Update submission status
Send confirmation email
```

### Why this split specifically

The client needs a reference number. They do not need the files to be processed. Those are different moments in time — the current code conflates them inside a single `@Transactional` method.

Phase 1 only touches the database. No file I/O, no external API calls, no SMTP. A DB write completes in 5–15ms. The Tomcat thread is freed immediately. At 35 submissions/minute, this is trivially fast.

Phase 2 can take minutes. It runs on workers that the web layer knows nothing about. The client's status page reflects progress as the worker updates the `Submission.status` field.

### What changes in the existing code

`SubmissionService.create()` currently does everything. After this split, Phase 1 ends with publishing to a queue. The file byte writing moves to a worker that consumes from that queue. The `HomeController` and the client experience are unchanged — they still get their reference immediately.

---

## 4. QUEUE-BASED ARCHITECTURE

### Decision

**Use AWS SQS as the primary queue. Do not use Kafka yet. Add Kafka when a second independent consumer service needs to read the same events, or when event replay becomes necessary.**

### Why SQS over Kafka for now

Kafka is the right tool for event streams — where multiple independent consumers need to read the same event, and where you need to replay past events. CV screening is a job: it runs once, produces a result, and is done. SQS with a dead-letter queue covers this cleanly. Kafka adds operational complexity (ZooKeeper or KRaft, topic management, offset tracking) that is not yet justified.

The trigger to add Kafka is clear: when a second service (billing, audit logging, a future talent pool service) needs to consume `PaymentConfirmedEvent` independently of the notification service. At that point, a single SQS queue forces you to fan out manually. Kafka eliminates that problem.

### Queue topology

```
submission-intake-queue
  Purpose: one message per new submission, triggers file upload to S3
  Consumer: file-upload-worker
  Visibility timeout: 120s
  DLQ: submission-intake-dlq (after 3 failures)

cv-screening-queue
  Purpose: one message per CV to be AI-screened
  Consumer: screening-worker (autoscaled)
  Visibility timeout: 300s (AI calls can be slow)
  DLQ: cv-screening-dlq (after 5 failures)

report-assembly-queue
  Purpose: fired when all CVs in a submission are screened
  Consumer: report-assembly-worker
  Visibility timeout: 180s
  DLQ: report-assembly-dlq (after 3 failures)

notification-queue
  Purpose: email sends, status webhooks
  Consumer: notification-worker
  Visibility timeout: 60s
  DLQ: notification-dlq (after 3 failures)
```

### Message payload (principle)

Messages carry only IDs, not data. Workers fetch the full entity from the database when they pick up the job. This keeps message sizes tiny, avoids serialisation complexity, and means retried jobs always work from the current DB state.

```
{ "submissionId": 42, "jobType": "SCREEN_CV", "fileId": 1091 }
```

### Idempotency requirement

Every worker must be idempotent. If a message is delivered twice (SQS guarantees at-least-once), processing it twice must produce the same outcome. For AI screening, check whether an `ai_job_log` record already exists for this `fileId` before calling the API. For file uploads, check S3 before writing.

---

## 5. GPU WORKLOADS

### Decision

**Do not self-host GPU infrastructure. Use managed LLM APIs (Anthropic, OpenAI) for all text reasoning and screening. Use managed embedding APIs for vector generation. Revisit self-hosting only if monthly API spend exceeds £120,000/month.**

### Why not self-host GPU

At 1M CVs/day the token cost is real — approximately £20,000–£30,000/day depending on model and pricing tier. But the operational cost of running GPU infrastructure is not just the hardware. It is:

- Engineers maintaining CUDA drivers, inference frameworks, and model versions
- GPU instance uptime costs even when idle (reserved instances or spot instance risk)
- Load balancing across GPU nodes
- Model version management and A/B testing infrastructure
- Custom batching logic to saturate GPU utilisation

Managed APIs handle all of this. The break-even point where self-hosting becomes cheaper is typically when you are running a single model at near-100% utilisation 24/7. At variable load with multiple model types, managed APIs win operationally until spend is very large.

### Where GPU workloads do appear

| Workload | Approach | Reasoning |
|----------|----------|-----------|
| CV text extraction (clean PDFs) | PDFBox / Tika on CPU workers | Fast, no GPU needed |
| CV text extraction (scanned PDFs, images) | AWS Textract (managed OCR) | Per-page pricing, no GPU to manage |
| LLM screening and scoring | Anthropic / OpenAI API | Managed, no infra |
| Embedding generation | Managed embedding API (ada-002, etc.) | ~$0.10/M tokens — very cheap |
| Re-ranking / small models | CPU workers | Small models run fast on CPU |

### Batching — the most important cost lever

Do not call the LLM once per CV. Batch 20–50 CVs from the same submission into a single prompt and ask the model to score all of them against the JD in one call. This is the primary cost reduction mechanism:

- Reduces the number of API calls from 1M to ~20,000–50,000/day
- The JD (often 1,000–3,000 tokens) is sent once per batch, not once per CV
- Models generally produce better relative rankings when they see multiple candidates together
- Estimated cost reduction: 60–70% compared to per-CV calls

This one decision alone could reduce daily AI spend from ~£30,000 to ~£9,000.

---

## 6. RATE LIMITING

### Decision

**Three independent layers: infrastructure (Cloudflare or API Gateway), application (Bucket4j), and queue-depth throttling per account tier. Never implement rate limiting inside a controller method.**

### Why three layers

Each layer protects a different resource:

- **Infrastructure layer** protects the server from being reached at all by abusive traffic
- **Application layer** protects the queue and database from being flooded by a single legitimate-but-misconfigured client
- **Queue throttling** protects the AI API budget from a single large submission overwhelming the worker pool

### Layer 1 — Infrastructure (Cloudflare Workers or AWS API Gateway)

- Global rate limit: 10 submissions per minute per IP address
- File upload rate limit: 100 file parts per minute per IP
- Configured at the edge — does not touch the JVM
- Blocks obvious abuse and DDoS before it incurs server cost

### Layer 2 — Application (Bucket4j or similar)

Applied once clients have authenticated company accounts (which the current system does not yet have, but will need at this scale):

| Package tier | Submission rate limit | Notes |
|-------------|----------------------|-------|
| Quick Screen | 5/hour | Focused batch service |
| Standard Screen | 20/hour | Active hiring team |
| Premium Campaign | 50/hour | High-volume campaigns |
| Custom Screening | Negotiated | Per contract |

This maps naturally to the existing `PackageType` enum. Rate limits become a property of the package, not a global constant.

### Layer 3 — Queue depth throttling

The `cv-screening-queue` consumer calls the LLM API. LLM providers impose their own rate limits (tokens per minute, requests per minute). Worker concurrency is set to match the API tier limit. If the queue depth grows beyond a configured threshold (e.g., 100,000 messages), new screening jobs are still enqueued but a `PROCESSING_DELAYED` status is set on the submission and the client is notified.

### What not to do

Do not add rate limiting logic inside `HomeController` or `SubmissionService`. Controller-level rate limiting does not protect downstream resources (the queue, the database, the AI API). Put it in a filter or at the infrastructure level.

---

## 7. AI TOKEN COST TRACKING

### Decision

**Track cost at the individual AI job level, not at the submission level. Store model name, token counts (input and output separately), and computed cost on every AI API call. Implement a hard circuit breaker that halts new AI job dispatch if rolling hourly spend exceeds the configured budget ceiling.**

### Why this is non-negotiable at this scale

A single misconfigured prompt template — for example, accidentally prepending the entire job description twice — doubles the token count. At 1M CVs/day, a bug discovered after 2 hours costs ~£3,000 before anyone notices. Cost tracking is a safety control, not an analytics nice-to-have.

### New table: `ai_job_log`

This is a new table added alongside the existing schema:

| Column | Type | Contains |
|--------|------|---------|
| `id` | bigint PK | — |
| `submission_id` | FK → `portal_submissions` | Parent submission |
| `uploaded_file_id` | FK → `portal_uploaded_files` | The CV being screened |
| `model_id` | varchar | e.g., `claude-sonnet-4-6`, `gpt-4o` |
| `input_tokens` | integer | Token count sent to the API |
| `output_tokens` | integer | Token count received from the API |
| `cost_usd` | numeric(10,6) | Computed at call time from model pricing |
| `package_type` | varchar | Package at time of call |
| `created_at` | timestamp | When the call completed |
| `job_status` | varchar | `SUCCESS`, `FAILED`, `RETRIED` |

This table is append-only. One row per API call, not per submission.

### Per-package cost budget

`PackageType` has pricing data (Quick = £49, Standard = £99, etc.). The AI cost per package should not exceed a fixed percentage of the package price. This is a configured ceiling per package type — if a single submission's accumulated AI cost exceeds the ceiling, no further AI calls are dispatched for it. The submission goes to a manual review queue instead.

| Package | Price | Max AI cost (e.g., 30%) | Max AI cost |
|---------|-------|-------------------------|-------------|
| Quick Screen | £49 | 30% | £14.70 |
| Standard Screen | £99 | 30% | £29.70 |
| Premium Campaign | £249 | 30% | £74.70 |
| Custom Screening | Agreed | Agreed per contract | — |

### The circuit breaker

A scheduled process (runs every 5 minutes) queries `ai_job_log` for total cost in the rolling 60-minute window. If spend exceeds 110% of the expected hourly budget, it sets a flag in a distributed config store (Redis or SSM Parameter Store). Workers check this flag before dispatching any new AI job. New jobs queue up rather than fire. An alert is sent to the ops team.

This is a hard stop, not a soft warning. The financial exposure at this scale justifies a system that halts itself rather than continues spending.

---

## 8. OBJECT STORAGE

### Decision

**Migrate to S3 (or Cloudflare R2). This is not optional — it is a prerequisite for autoscaling, multi-instance deployment, and data durability. Implement direct client-to-S3 uploads using pre-signed URLs. The `FileStorageService` interface in the existing code was built for exactly this migration.**

### Why local filesystem is already broken at this scale

| Problem | Consequence |
|---------|-------------|
| 200 GB/day of new files | A 500 GB disk fills in 2–3 days |
| Local disk is not shared | Two application instances cannot both read/write the same files |
| Container restarts erase local state | Railway and Render use ephemeral filesystems by default |
| No replication | Single disk failure loses all client data |
| No lifecycle management | Old files accumulate indefinitely |

### S3 vs Cloudflare R2

| Factor | S3 | R2 |
|--------|----|----|
| Egress cost | ~$0.09/GB (~£540/month at 200GB/day downloads) | Zero egress fees |
| Ecosystem (Lambda, Textract, Macie) | Full | Limited |
| Best choice if | Stack is on AWS | Traffic goes through Cloudflare anyway |

At 200 GB of uploads and comparable downloads per day, R2 saves ~£500–£1,000/month in egress alone. If the app is not already on AWS, R2 is the better default.

### Direct upload (critical architectural change)

In the current system, file bytes flow through the Spring Boot server:

```
Client → Spring Boot server → disk
```

At 200 GB/day through the application tier, this is the single biggest throughput bottleneck. The server becomes a byte-forwarding proxy, consuming bandwidth and memory for work that adds no business value.

With pre-signed URLs, file bytes go directly from the client browser to S3:

```
Client → POST /api/upload-intent → Spring Boot → pre-signed S3 URL
Client → PUT {pre-signed URL} → S3 directly
Client → POST /api/upload-complete → Spring Boot → record S3 key in DB
```

The Spring Boot server only handles two tiny JSON requests per file, not the file bytes themselves. This removes the upload bottleneck entirely.

### Lifecycle policies (configure on the S3 bucket, no application code)

| File type | Retention policy |
|-----------|-----------------|
| CVs (incoming) | Delete after 90 days (GDPR) |
| Job descriptions | Delete after 90 days |
| Generated reports | Delete after 12 months, or on explicit client deletion request |
| Logs and exports | Archive to S3 Glacier after 30 days, delete after 7 years |

### The migration path

The existing `FileStorageService` interface:

```java
public interface FileStorageService {
    UploadedFile store(Submission submission, MultipartFile file, FileCategory category);
    Resource loadAsResource(UploadedFile uploadedFile);
    Path resolve(UploadedFile uploadedFile);
}
```

Adding `S3FileStorageService implements FileStorageService` requires zero changes to `SubmissionService`, `AdminController`, or `ReportAccessController`. This was one of the strongest design decisions already in the codebase — the interface was built in anticipation of this exact migration.

The `storagePath` column in `portal_uploaded_files` becomes the S3 object key (e.g., `SUB-20260508-GPQJJF/incoming/uuid.pdf`). The path structure is already compatible.

---

## 9. VECTOR DATABASES

### Decision

**Start with pgvector (a PostgreSQL extension). Migrate to a dedicated vector database (Pinecone, Weaviate, or Qdrant) when query p99 latency exceeds 200ms or the vector index exceeds approximately 100 million entries.**

### The use case

Semantic search across the CV corpus enables features that are impossible with full-text search alone:

- **Talent pool reuse:** A client submits a new JD — the portal suggests strong-match candidates from previous submissions across all clients (with consent controls)
- **Duplicate detection:** The same candidate applying to two different client vacancies is identified before redundant screening work is done
- **First-pass ranking:** Before the expensive LLM call, use embedding similarity to filter the top 20% of CVs from a batch of 250. Only the top candidates get full AI screening. This directly reduces AI cost.
- **Semantic job matching:** "Find vacancies similar to this candidate's profile" — useful for a future candidate-facing product

### Why pgvector first

You already have PostgreSQL in the stack. `pgvector` is a PostgreSQL extension that stores and queries float32 vector arrays. It supports HNSW (Hierarchical Navigable Small World) indexes for approximate nearest-neighbour search, which is fast enough for most use cases.

| Factor | pgvector | Pinecone / Weaviate |
|--------|----------|---------------------|
| Infrastructure to add | PostgreSQL extension | New managed service |
| Cost | Included in DB hosting | Additional per-vector cost |
| Query latency at 10M vectors | 20–50ms | 5–15ms |
| Query latency at 100M vectors | Degrades without tuning | Stable |
| Operational complexity | Low | Medium |

At 1M CVs/day, the vector corpus grows by ~1M entries/day. After 100 days, pgvector will be under pressure. This gives enough time to evaluate and migrate to a dedicated vector DB without it being a crisis.

### What gets embedded

| Item | Embedding input | Dimensions |
|------|----------------|-----------|
| CV full text | Post-OCR extracted text, first 8,000 tokens | 1,536 (ada-002) |
| JD text | Full JD, first 4,000 tokens | 1,536 |

Embeddings are stored in a new `cv_embeddings` table with a foreign key to `portal_uploaded_files`. Structured metadata (industry, location, years of experience) is stored as regular PostgreSQL columns in the same table — these are used for pre-filtering before the vector similarity search.

### What does not get embedded

File bytes, submission metadata, status fields, or anything already queryable via SQL. Vector search is for semantic similarity. Structured queries (by date, package type, status, industry) continue to use PostgreSQL WHERE clauses.

---

## 10. RETRY MECHANISMS

### Decision

**All retries happen at the queue level with exponential backoff and a dead-letter queue. Workers do not implement retry loops. Circuit breakers wrap all external API calls. Email delivery failures do not crash jobs.**

### The current gap

The current system has no retry for:
- File writes (IOException → request fails, no retry)
- Email sends (SMTP failure → logged as ERROR, silently dropped)
- All AI calls (not yet in the portal)

A lost email confirmation or a failed file write at 50,000 submissions/day is not a rare edge case — it is a daily operational reality.

### Retry strategy by tier

| Operation | Max attempts | Backoff | Dead-letter? | Alert? |
|-----------|-------------|---------|--------------|--------|
| File upload to S3 | 3 | 1s, 2s, 4s | No — client re-uploads | No |
| PDF text extraction | 3 | 5s, 10s, 20s | Yes | No |
| AI screening job | 5 | 2s, 4s, 8s, 16s, 32s | Yes | Yes — if DLQ depth > 0 |
| Report assembly | 3 | 10s, 30s, 60s | Yes | Yes |
| Email delivery (SMTP) | 3 | 30s, 60s, 120s | Yes | Yes — if DLQ depth > 10 |
| Stripe webhook processing | Already handled by Stripe retry | n/a | n/a | n/a |

### At the queue level (SQS)

SQS handles retry by re-making a message visible after the visibility timeout expires. The worker does not need retry logic — it processes the message, and if it throws an exception, the message becomes visible again after the timeout. After `maxReceiveCount` failures, SQS moves the message to the configured dead-letter queue (DLQ).

Workers must be idempotent (see Section 4). If the same message is processed twice, the second processing must not create a duplicate charge, duplicate email, or duplicate AI call.

### Circuit breakers on external dependencies

The LLM API, Stripe, and SMTP can degrade or fail. A circuit breaker wraps each external call:

| State | Behaviour |
|-------|-----------|
| **Closed** (normal) | All calls go through |
| **Open** (degraded) | Calls fail fast without hitting the external API. Jobs stay in queue. |
| **Half-open** (recovering) | One test call is allowed through. If it succeeds, circuit closes. |

Opening conditions (example): 50% failure rate over a 30-second window, or 10 consecutive failures. These thresholds are configurable.

The circuit breaker prevents retry storms — a situation where hundreds of workers simultaneously hammer a degraded API, making the degradation worse. Jobs queue up safely while the external service recovers.

### Dead-letter queue handling

A DLQ is not a bin — it is an alert. When any DLQ has messages, an alarm fires immediately. Operations staff inspect the DLQ messages to determine whether to:

- **Replay:** The failure was transient. Redrive messages back to the source queue.
- **Discard:** The message was malformed or the submission was cancelled. Delete manually.
- **Fix and replay:** A code bug caused the failure. Deploy the fix, then replay.

DLQ messages are never automatically deleted or retried without human inspection.

---

## 11. EVENT STREAMING

### Decision

**Replace the in-memory Spring `ApplicationEventPublisher` with durable SQS messages immediately. Add Apache Kafka when a second independent consumer service needs the same events, or when event replay capability becomes necessary for operations.**

### The current gap

Spring's `ApplicationEventPublisher` fires events in-process. The `TransactionalEmailEventListener` handles them with `@TransactionalEventListener(phase = AFTER_COMMIT)` — this correctly waits for the DB commit. However, the event itself lives in memory. If the JVM crashes between the commit and the listener firing, the event is lost and the client never receives their notification email.

At 50,000 submissions/day, this is not a theoretical concern. It is a daily probability.

### The SQS bridge (immediate fix)

Replace `eventPublisher.publishEvent(new PaymentConfirmedEvent(...))` with publishing a message to `notification-queue` in SQS, inside the same `@Transactional` method (using SQS transactional outbox pattern, or simply accepting that publish-after-commit is durable enough). Messages survive JVM restarts. Workers deliver the email or retry up to the configured limit.

This is a targeted change to `SubmissionService` — the rest of the application is unaffected.

### When Kafka becomes necessary

Kafka is justified when any of these conditions are met:

| Condition | Why Kafka solves it |
|-----------|---------------------|
| A second service needs `PaymentConfirmedEvent` independently (e.g., billing service, audit service) | Kafka consumer groups — each service has its own offset, reads independently |
| A downstream service was offline for 2 hours and needs to catch up | Kafka retains events for a configured retention period. The service replays from its last committed offset |
| Event throughput exceeds ~10,000 events/second | Kafka is purpose-built for this throughput; SQS starts to show latency at this rate |
| You need guaranteed event ordering | Kafka partitions guarantee ordering within a partition; SQS does not guarantee ordering |

At 1M CVs/day with ~5–10 events per CV, peak event rate is ~60–115 events/second. SQS handles this comfortably. Kafka is not yet justified on throughput grounds alone.

### Kafka vs SQS: the key conceptual distinction

This distinction matters for future design decisions:

- **SQS is a job queue.** A message is consumed once, by one consumer, and deleted. It answers: "Who should do this work?"
- **Kafka is an event log.** An event is written once but can be read by many consumers, multiple times, in any order. It answers: "What happened, and what does each service need to know about it?"

CV screening jobs belong in SQS. Events describing what happened (submission received, payment confirmed, report ready) belong in Kafka — when the second consumer service appears.

---

## 12. AUTOSCALING

### Decision

**Split the application into two independently deployable and scalable services. Scale the web tier on HTTP request rate. Scale the worker tier on queue depth. Use a PostgreSQL read replica for all read-heavy queries. Move the `InMemoryUserDetailsManager` to a database-backed implementation before deploying multiple web instances.**

### The two services

```
recruiter-portal-web
  What it is: the current Spring Boot application, unchanged except for the
              async handoff and pre-signed URL changes
  Scales on:  HTTP request rate, p99 latency
  Instances:  2–8 (load balanced)
  State:      Stateless (no local disk, no in-memory session data)

recruiter-portal-worker
  What it is: a new Spring Boot application that consumes from the SQS queues
  Scales on:  Queue depth (not CPU)
  Instances:  1–N (autoscaled by queue depth signal)
  State:      Stateless (reads from DB and S3, writes to DB and S3)
```

### Why separate the web and worker tiers

These two services have completely different scaling profiles:

| Property | Web tier | Worker tier |
|----------|----------|-------------|
| What drives load | HTTP requests | Queue depth |
| Latency requirement | < 200ms | Minutes are acceptable |
| CPU profile | I/O bound (DB reads, JSON) | CPU bound (AI, OCR, embeddings) |
| Memory profile | Low (~512MB) | Higher (model libraries, PDF buffers) |
| Scale signal | Requests/second | Messages in queue |

Running them in the same JVM means scaling up for AI work also scales up HTTP handlers (wasting money), and scaling for HTTP load does not help a backed-up screening queue (wrong signal entirely).

### Autoscaling rules

**Web tier — scale on HTTP metrics:**
- Scale up: average response time > 500ms for 2 consecutive minutes
- Scale up: CPU > 70% for 3 consecutive minutes
- Scale down: response time < 200ms and CPU < 30% for 10 consecutive minutes
- Minimum instances: 2 (for availability)
- Maximum instances: 8

**Worker tier — scale on queue depth:**
- Scale up: `cv-screening-queue` depth > 5,000 messages
- Scale up aggressively: `cv-screening-queue` depth > 50,000 messages (add 5 instances at once)
- Scale down: queue depth < 100 messages for 10 consecutive minutes
- Minimum instances: 1
- Maximum instances: configured by AI API rate limit tier (e.g., if API allows 100 concurrent requests, cap at 20 workers × 5 concurrent calls each)

The queue depth signal is the correct one for workers. CPU could be at 5% with 100,000 messages waiting — CPU-based autoscaling would never add workers in this scenario. Queue depth always tells the truth.

### Database tier

A single PostgreSQL primary will not sustain 50,000 write transactions/day plus the submission list queries at scale:

| Query type | Routing |
|------------|---------|
| INSERT/UPDATE (new submissions, status changes, payment records) | Primary |
| SELECT for admin submissions list | Read replica |
| SELECT for reporting and cost tracking | Read replica |
| Vector similarity search (pgvector) | Read replica with vector extension |

Connection pooling via PgBouncer sits in front of both primary and replica. The current HikariCP pool is sufficient per-instance but does not share connections across instances — PgBouncer provides the shared pool that prevents connection count from growing linearly with instance count.

### The `InMemoryUserDetailsManager` problem

The current admin authentication uses Spring's `InMemoryUserDetailsManager`. This works with a single instance because the user is held in memory. With two or more web instances, a session established on instance A is not valid on instance B (unless you add sticky sessions or shared session storage).

Fix before deploying multiple instances:

1. Move admin user storage to a `portal_admin_users` table in PostgreSQL
2. Implement a `JpaUserDetailsService` backed by that table
3. Add Spring Session with a Redis or PostgreSQL session store so sessions are shared across instances

This is the only piece of in-memory state that breaks under horizontal scaling.

---

## 13. DECISION SUMMARY TABLE

| Topic | Decision | Key tool/approach | Trigger to revisit |
|-------|----------|-------------------|-------------------|
| Sync vs async | Intake sync (<200ms), all processing async | Phase split in `SubmissionService` | When async workers exist |
| Queue | SQS per queue type + DLQ | AWS SQS | Add Kafka when second consumer service appears |
| GPU | Managed LLM APIs only, no self-hosted GPU | Anthropic, OpenAI | Monthly API spend > £120K |
| Rate limiting | 3 layers: CDN → app → queue throttle | Cloudflare + Bucket4j | When per-company accounts exist |
| AI cost tracking | Per-job log table + hourly circuit breaker | `ai_job_log` table | Before AI is switched on — not after |
| Object storage | S3 or R2 + pre-signed direct uploads | `S3FileStorageService implements FileStorageService` | Now — prerequisite for everything else |
| Vector DB | pgvector (PostgreSQL extension) | PostgreSQL + HNSW index | Query p99 > 200ms or >100M vectors |
| Retry | SQS `maxReceiveCount` + DLQ + circuit breakers | Resilience4j | Before workers go to production |
| Event streaming | Durable SQS messages replace in-memory events | SQS outbox pattern | Add Kafka at second consumer service |
| Autoscaling | Split web/worker, scale worker on queue depth | Kubernetes HPA or ECS autoscaling | When single-instance breaks (now) |

---

## 14. IMPLEMENTATION ORDER

Not everything can be done at once. The order matters because some decisions are prerequisites for others.

### Phase 1 — Prerequisites (must be done before scaling)

These are blocking dependencies. Nothing else works correctly without them.

```
1. Object storage (S3/R2)
   └── Required by: autoscaling (shared files), direct upload, worker tier

2. Pre-signed direct upload
   └── Required by: removing file bytes from web tier

3. SQS queues + DLQ setup
   └── Required by: async processing, worker tier

4. Replace ApplicationEventPublisher with SQS messages
   └── Required by: event durability (emails no longer lost on crash)
```

### Phase 2 — Split and scale

```
5. Split application into web tier + worker tier
   └── Required by: independent autoscaling

6. Move InMemoryUserDetailsManager to JPA
   └── Required by: multiple web instances

7. Add PostgreSQL read replica + PgBouncer
   └── Required by: read-heavy queries at scale

8. Implement queue-depth autoscaling for workers
   └── Required by: handling variable screening load
```

### Phase 3 — AI and cost controls

```
9. AI token cost tracking (ai_job_log table + circuit breaker)
   └── MUST be in place before AI is switched on — not after

10. AI screening workers with batching
    └── Requires: queues, cost tracking, object storage

11. Rate limiting (Cloudflare + application layer)
    └── Requires: per-company account system (future auth work)
```

### Phase 4 — Advanced capabilities

```
12. pgvector + CV embeddings pipeline
    └── Requires: text extraction workers, stable schema

13. Circuit breakers on all external dependencies
    └── Requires: worker tier deployed and observable

14. Kafka (when second consumer service is needed)
    └── Do not add before the trigger condition is met
```

---

## 15. WHAT DOES NOT CHANGE

Scaling does not mean rewriting everything. These parts of the current system are correct and require no architectural changes, only deployment changes:

| Component | Why it does not change |
|-----------|----------------------|
| `FileStorageService` interface | Already abstracted — just add `S3FileStorageService` |
| `Submission` + `UploadedFile` entity model | Correct schema — add columns and indexes, not restructure |
| Access token design | Cryptographically sound, no changes |
| Stripe Checkout + webhook | Already automated and idempotent |
| `PackageType` enum with pricing | Becomes the config source for per-package AI budgets and rate limits |
| Spring Security route protection | `anyRequest().denyAll()` posture is correct |
| `ReportAccessController` download security | Three-layer guard is correct |
| Test structure | Unit test / integration test split is correct |
| `application.yml` profile separation | `default` / `persistent-h2` / `prod` is the right pattern |

The codebase was built with sensible abstractions. Scaling is mostly about what sits around and in front of it, not rewriting what is inside.

---

*For current system architecture, see `HLD.MD`. For admin workflows, see `admin.MD` and `admin-guide.MD`.*
