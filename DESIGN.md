# Technical Design Specification: Single-Offering Enrollment Service

- **Status:** Implemented
- **Runtime / Stack:** Java 21, Maven, Spring Boot Web (thin HTTP adapter only)
- **Offering Scope:** `CS-301-FALL` (capacity `2`, prerequisites `CS-101`, `CS-201`)

---

## 1. Overview, Problem Statement & Service Boundary

### Problem Statement
This specification defines a minimal, in-memory Java 21 (Maven) enrollment slice for a single course offering supporting three core operations: enrolling a learner, dropping a learner (from either active enrollment or the waitlist), and promoting waitlisted learners in FIFO order when seats open. The core `domain`, `repository`, and `service` layers are pure and framework-agnostic, enforcing strict seat capacity, prerequisite eligibility, and uniqueness invariants—preventing duplicate enrollments or waitlist entries, gating both enrollment and promotion against a documented Skip-and-Retain eligibility policy, and returning typed, non-corrupting outcomes for duplicate or invalid requests. A thin Spring Boot Web adapter wraps the service to expose three HTTP endpoints (`POST /api/offering/enroll`, `POST /api/offering/drop`, `GET /api/offering`) using exhaustive pattern matching to map sealed outcomes to HTTP status codes. All state transitions remain atomic and consistent under sequential and concurrent access, verified through automated unit and focused concurrency tests, without introducing external persistence, UI, identity, catalog, billing, or configurable policy infrastructure.

### Service Boundary

```mermaid
flowchart LR
    Client["HTTP Client / curl"] --> Controller["Thin Spring Boot Controller\n(POST /enroll, POST /drop, GET /)"]
    Tests["JUnit 5 Unit & Concurrency Tests"] --> Service
    Controller --> Service["OfferingEnrollmentService\n(Pure Java 21 + ReentrantLock)"]
    Service --> Repo["LearnerRepository\n(InMemoryLearnerRepository)"]
    Service --> Eval["PrerequisiteEvaluator\n(pure, non-blocking)"]
    Service --> State["Offering State\nLinkedHashSet enrolled & waitlist"]
```

- **Pure core (zero Spring annotations):** `domain`, `repository`, and `service` packages depend only on the JDK.
- **Thin HTTP adapter:** A single controller and minimal `@Configuration` wiring class expose the three endpoints and translate request/response JSON and HTTP status codes. No business rules, locking, or queue logic live in the controller.

### Behavioral Requirements
- Enforces a single offering (`CS-301-FALL`) with a fixed positive capacity and an in-memory store.
- A learner may hold at most one active enrollment; enrollment succeeds when `enrolledCount < capacity` and prerequisites are satisfied.
- When full, an eligible learner joins the FIFO waitlist once; duplicate enrollment requests (whether already enrolled or already waitlisted) never create duplicate records or alter queue position.
- Dropping an enrolled learner frees a seat and immediately promotes the earliest *currently eligible* waitlisted learner; dropping a waitlisted learner removes them from the queue without triggering promotion.
- Ineligible learners are rejected at enrollment time and skipped in place (retained) if eligibility lapses before promotion; ineligible learners are never enrolled or promoted.
- Invalid inputs, unknown learners, and repeated/invalid drops return clear, deterministic outcomes without corrupting enrollment, capacity, or waitlist state.
- Automated tests cover available capacity, full capacity, duplicate enroll requests, FIFO promotion, prerequisite failure (at join and at promotion), enrolled/waitlist/repeated/invalid drops, and a focused concurrency test.

### Explicit Non-Goals (Out of Scope)
- Frontend or web UI
- Course catalog or multi-offering management
- Payments, billing, or financial holds
- Identity, authentication, or authorization integrations
- Multi-term registration, schedules, or conflict checks
- Deployment artifacts, containers, or cloud infrastructure
- Database or durable/external persistence
- Learner management / CRUD HTTP endpoints
- Configurable policy engine or generic rules DSL

---

## 2. Domain Model, Data Structures & Pre-Seeded Learner Design

### Domain Types (`domain` package — pure Java 21)

| Type | Shape | Notes |
| :--- | :--- | :--- |
| `Learner` | `record Learner(String learnerId, Set<String> completedCourses)` | Immutable; defensively copies `completedCourses` with `Set.copyOf(...)`. |
| `CourseOfferingConfig` | `record CourseOfferingConfig(String offeringId, int capacity, Set<String> requiredPrerequisites)` | Validates non-blank `offeringId`, `capacity > 0`, and defensively copies `requiredPrerequisites`. |
| `OfferingSnapshot` | `record OfferingSnapshot(String offeringId, int capacity, int enrolledCount, int availableSeats, Set<String> requiredPrerequisites, List<String> enrolledLearnerIds, List<String> waitlistLearnerIds)` | Read-only snapshot copied under lock; preserves deterministic insertion/FIFO order via `List.copyOf(...)`. |
| `EnrollResult` | `sealed interface` | Exhaustive business outcomes for `enroll(...)` (see §3). |
| `DropResult` | `sealed interface` | Exhaustive business outcomes for `drop(...)` (see §3). |

### Repository & Evaluation Ports (`repository` / `service` packages)

- **`LearnerRepository`:**
  - `Optional<Learner> findById(String learnerId)` — read-only lookup; must be fast, in-memory, and non-blocking because it is invoked inside the aggregate lock.
- **`InMemoryLearnerRepository`:**
  - Backed by a `ConcurrentHashMap<String, Learner>` (or immutable map for the runtime seed; mutable helper methods reserved for unit tests to simulate eligibility changes between waitlist join and promotion).
- **`PrerequisiteEvaluator`:**
  - Pure, stateless, non-blocking check:
    - `isEligible(Learner learner, Set<String> requiredPrerequisites)` → `learner.completedCourses().containsAll(requiredPrerequisites)`
    - `missingPrerequisites(Learner learner, Set<String> requiredPrerequisites)` → immutable set difference used to populate `PrerequisiteNotMet` responses.

### In-Memory Offering State Data Structures
Both active sets inside `OfferingEnrollmentService` use `LinkedHashSet<String>`:

| Structure | Purpose | Complexity |
| :--- | :--- | :--- |
| `LinkedHashSet<String> enrolled` | Enrolled learner IDs in deterministic enrollment order. | `O(1)` contains / add / remove; deterministic snapshot order. |
| `LinkedHashSet<String> waitlist` | Waitlisted learner IDs in strict FIFO arrival order. | `O(1)` contains / add / remove (including waitlist drops); `O(n)` position lookup and promotion scan. |

Using `LinkedHashSet` for **both** sets avoids `ArrayDeque` re-enqueue bugs during skip-and-retain scans (polling and re-adding to the tail would break FIFO) and guarantees reproducible snapshot output across runs and tests.

### Input Normalization & Validation
Before any repository lookup or state mutation, `learnerId` is validated:
- `null` or blank (after `.trim()`) → rejected as `InvalidRequest` with zero state mutation.
- Leading/trailing whitespace is trimmed before lookup and storage (`" L-101 "` → `"L-101"`).
- Comparison is **case-sensitive** (`"L-101"` ≠ `"l-101"`).

### Pre-Seeded Runtime Learners (`CS-301-FALL`)
For the runnable HTTP prototype, the Spring `@Configuration` seeds `InMemoryLearnerRepository` with 10 learners for offering `CS-301-FALL` (capacity `2`, required prerequisites `CS-101`, `CS-201`):

| Learner ID | Completed Courses | Eligible? | Missing Prerequisites |
| :--- | :--- | :---: | :--- |
| `L-101` | `CS-101`, `CS-201` | Yes | — |
| `L-102` | `CS-101`, `CS-201`, `CS-205` | Yes | — |
| `L-103` | `CS-101`, `CS-201` | Yes | — |
| `L-104` | `CS-101`, `CS-201`, `MATH-201` | Yes | — |
| `L-105` | `CS-101`, `CS-201` | Yes | — |
| `L-106` | `CS-101`, `CS-201` | Yes | — |
| `L-107` | `CS-101`, `CS-201`, `CS-202` | Yes | — |
| `L-108` | `CS-101` | No | `CS-201` |
| `L-109` | `CS-201` | No | `CS-101` |
| `L-110` | *(none)* | No | `CS-101`, `CS-201` |

*Seed mix rationale:* With capacity `2`, enrolling `L-101` and `L-102` fills the offering so a reviewer reaches the waitlist on the 3rd `curl` call (`L-103`), while leaving four additional eligible learners (`L-104`–`L-107`) to exercise deeper FIFO promotion, waitlist drops, and duplicate requests. The 3 ineligible learners (`L-108`–`L-110`) cover missing second, missing first, and missing both prerequisites.

> **Design Rationale — Why Pre-Seeding Is an Intentional Fallback Tradeoff**
> Pre-seeded learner records are **not** a baseline product requirement; they are a deliberate prototype tradeoff for the runnable HTTP runtime. Without pre-seeding, the service would have to either (a) add out-of-scope learner CRUD/transcript endpoints or (b) trust client-supplied prerequisite flags/course lists in `POST /api/offering/enroll` (which breaks server-side authority and prevents re-evaluating eligibility during promotion). Pre-seeding keeps prerequisite evaluation authoritative and immediately testable via `curl` while staying inside the single-offering scope. Automated unit and concurrency tests do **not** rely on the runtime seed; each test constructs a fresh, isolated `InMemoryLearnerRepository`.

---

## 3. Service Contract & Thin HTTP API Mapping

### Pure Service Interface (`OfferingEnrollmentService`)
- `EnrollResult enroll(String rawLearnerId)`
- `DropResult drop(String rawLearnerId)`
- `OfferingSnapshot snapshot()`

### Sealed Result Contracts

#### `EnrollResult`
- `record Enrolled(String learnerId, int enrolledCount, int capacity)`
- `record Waitlisted(String learnerId, int position)` — 1-based FIFO position
- `record AlreadyEnrolled(String learnerId)`
- `record AlreadyWaitlisted(String learnerId, int position)` — 1-based FIFO position
- `record PrerequisiteNotMet(String learnerId, Set<String> missingPrerequisites)`
- `record LearnerNotFound(String learnerId)`
- `record InvalidRequest(String reason)`

#### `DropResult`
- `record DroppedFromCourse(String learnerId, Optional<String> promotedLearnerId)`
- `record DroppedFromWaitlist(String learnerId)`
- `record NotActive(String learnerId)` — known learner who is neither enrolled nor waitlisted (covers repeated drops)
- `record LearnerNotFound(String learnerId)`
- `record InvalidRequest(String reason)`

### Thin HTTP Endpoints & Exhaustive Status Mapping

The Spring controller accepts JSON body `record LearnerActionRequest(String learnerId)` for both `POST` endpoints and maps every sealed subtype via an exhaustive Java 21 `switch` expression (no `default` branch, so adding a new outcome fails compilation).

| Endpoint | Service Outcome | HTTP Status | Response Notes |
| :--- | :--- | :---: | :--- |
| `POST /api/offering/enroll` | `EnrollResult.Enrolled` | `200 OK` | `outcome: "ENROLLED"`, `learnerId`, `enrolledCount`, `capacity` |
| `POST /api/offering/enroll` | `EnrollResult.Waitlisted` | `200 OK` | `outcome: "WAITLISTED"`, `learnerId`, `waitlistPosition` |
| `POST /api/offering/enroll` | `EnrollResult.InvalidRequest` | `400 Bad Request` | `outcome: "INVALID_REQUEST"`, `message` |
| `POST /api/offering/enroll` | `EnrollResult.LearnerNotFound` | `404 Not Found` | `outcome: "LEARNER_NOT_FOUND"`, `learnerId` |
| `POST /api/offering/enroll` | `EnrollResult.AlreadyEnrolled` | `409 Conflict` | `outcome: "ALREADY_ENROLLED"`, `learnerId` |
| `POST /api/offering/enroll` | `EnrollResult.AlreadyWaitlisted` | `409 Conflict` | `outcome: "ALREADY_WAITLISTED"`, `learnerId`, `waitlistPosition` |
| `POST /api/offering/enroll` | `EnrollResult.PrerequisiteNotMet` | `422 Unprocessable Entity` | `outcome: "PREREQUISITE_NOT_MET"`, `learnerId`, `missingPrerequisites` |
| `POST /api/offering/drop` | `DropResult.DroppedFromCourse` | `200 OK` | `outcome: "DROPPED_FROM_COURSE"`, `learnerId`, `promotedLearnerId` (nullable) |
| `POST /api/offering/drop` | `DropResult.DroppedFromWaitlist` | `200 OK` | `outcome: "DROPPED_FROM_WAITLIST"`, `learnerId` |
| `POST /api/offering/drop` | `DropResult.InvalidRequest` | `400 Bad Request` | `outcome: "INVALID_REQUEST"`, `message` |
| `POST /api/offering/drop` | `DropResult.LearnerNotFound` | `404 Not Found` | `outcome: "LEARNER_NOT_FOUND"`, `learnerId` |
| `POST /api/offering/drop` | `DropResult.NotActive` | `409 Conflict` | `outcome: "NOT_ACTIVE"`, `learnerId` |
| `GET /api/offering` | `OfferingSnapshot` | `200 OK` | Full offering snapshot (`offeringId`, `capacity`, `enrolledCount`, `availableSeats`, `requiredPrerequisites`, `enrolledLearnerIds`, `waitlistLearnerIds`) |

*HTTP boundary notes:*
- `404` vs `409` on `drop`: `LearnerNotFound` (`404`) signals the learner ID does not exist in the repository; `NotActive` (`409`) signals a known learner with no active enrollment or waitlist entry (such as a repeated drop).
- Malformed or unreadable JSON payloads (e.g., invalid syntax) are mapped to `400 Bad Request` at the controller advice boundary using the same error shape (`outcome: "INVALID_REQUEST"`).

---

## 4. Formal Enrollment & Capacity Invariants

Let `C` be the offering capacity (`C > 0`), `E` be `enrolled`, `W` be `waitlist`, and `P(id)` be `true` iff `LearnerRepository.findById(id)` returns a `Learner` satisfying `PrerequisiteEvaluator.isEligible(learner, requiredPrerequisites)`.

Every completed operation (`enroll`, `drop`, or initial state) MUST uphold all seven invariants:

1. **Capacity bound:** `0 <= |E| <= C`.
2. **Disjointness:** `E ∩ W = ∅` (no learner is simultaneously enrolled and waitlisted).
3. **Uniqueness & normalization:** Every `id ∈ E ∪ W` is non-null, non-blank, trimmed, and appears at most once.
4. **Admission eligibility:** A learner is added to `E` (directly or via promotion) or to `W` **only** if `P(id)` is `true` at the moment of transition. Ineligible learners are never enrolled or promoted.
5. **Skip-and-Retain at promotion:** Dropping an enrolled learner promotes the earliest currently eligible waitlisted learner; waitlisted learners whose eligibility lapsed are skipped in place and stay in `W` at their original FIFO position rather than being evicted. Promotion is triggered by a drop only.
6. **Strict FIFO ordering:** Elements of `W` remain ordered by ascending initial waitlist-acceptance sequence. Duplicate enroll requests never reposition a learner; skipping an ineligible learner during promotion never moves them to the tail; removing any learner preserves the relative order of all remaining entries.
7. **Deterministic snapshot consistency:** `snapshot()` returns a point-in-time view under the lock where `enrolledCount == enrolledLearnerIds.size()` and `availableSeats == C - enrolledCount`.

---

## 5. Prerequisite & Waitlist Promotion Policy

**Policy: Gate at Join + Re-check at Promotion (Skip-and-Retain)**

### Enrollment Evaluation Order (`enroll(rawLearnerId)`)
1. Normalize and validate `rawLearnerId`; if null/blank → `InvalidRequest`.
2. Check active sets first (prevents spurious re-checks and guarantees idempotency):
   - If `id ∈ E` → `AlreadyEnrolled` (no mutation).
   - If `id ∈ W` → `AlreadyWaitlisted(position)` (no mutation, position preserved).
3. Look up `id` in `LearnerRepository`:
   - If absent → `LearnerNotFound` (no mutation).
4. Evaluate prerequisites via `PrerequisiteEvaluator`:
   - If ineligible → `PrerequisiteNotMet(missingPrerequisites)` (no mutation; never waitlisted).
5. Seat assignment:
   - If `|E| < C` → add `id` to `E`, return `Enrolled`.
   - Else (`|E| == C`) → append `id` to `W`, return `Waitlisted(position)`.

### Drop & Promotion Evaluation Order (`drop(rawLearnerId)`)
1. Normalize and validate `rawLearnerId`; if null/blank → `InvalidRequest`.
2. Check active sets **before** repository lookup (ensures an enrolled/waitlisted learner can always be dropped even if their repository record were later removed):
   - If `id ∈ W` → remove `id` from `W`, **do not** run promotion, return `DroppedFromWaitlist(id)`.
   - If `id ∈ E` → remove `id` from `E`, run FIFO promotion scan (step 3), return `DroppedFromCourse(id, promotedLearnerId)`.
3. Neither set contains `id`:
   - If `LearnerRepository.findById(id)` is empty → `LearnerNotFound(id)`.
   - Else → `NotActive(id)` (covers repeated drops and never-enrolled learners).

### FIFO Promotion Scan (invoked inside the same lock immediately after an enrolled drop)
1. Iterate `W` in insertion (FIFO) order.
2. For each candidate `w ∈ W`:
   - Look up `w` in `LearnerRepository` and evaluate `PrerequisiteEvaluator.isEligible(...)`.
   - If missing or ineligible: **skip in place** (leave `w` in `W` at its existing position) and continue to the next candidate.
   - If eligible: remove `w` from `W`, add `w` to `E`, return `Optional.of(w)` and stop (at most one seat was opened).
3. If no eligible candidate exists in `W`, return `Optional.empty()`; the freed seat remains open (`|E| < C`).

*Consistency note:* Existing enrolled learners are **not** retroactively removed if their prerequisite state later changes. Waitlisted learners who were skipped keep their FIFO position; they remain in `W` until they either drop or become eligible when a future seat opens.

---

## 6. Concurrency & Persistence Approach

### Concurrency Control
- **Mechanism:** One `private final ReentrantLock lock = new ReentrantLock(true);` inside `OfferingEnrollmentService` guards **all** reads (`snapshot()`) and mutations (`enroll()`, `drop()`). Fair locking grants acquisition to the longest-waiting thread (approximately FIFO order), preventing thread starvation under contention (e.g., ensuring a queued `drop()` or `enroll()` is not indefinitely barged past by a burst of competing threads).
- **Critical section scope:** Capacity check, duplicate check, repository lookup, prerequisite evaluation, enrollment/waitlist update, and FIFO promotion execute atomically inside `lock.lock()` / `try { ... } finally { lock.unlock(); }`.
- **Why not concurrent collections without a lock?** `ConcurrentHashMap` / `ConcurrentLinkedQueue` cannot make compound invariants atomic across two sets and a capacity counter, exposing TOCTOU races (over-enrollment past `C`, dual `E ∩ W` membership, and lost promotions when `drop()` races with `enroll()`).
- **Java 21 consideration:** Using `ReentrantLock` avoids monitor pinning concerns if ever invoked from virtual threads.
- **Locking contract:** `LearnerRepository.findById` and `PrerequisiteEvaluator.isEligible` MUST remain fast, pure, and non-blocking because they run under the lock.
- **Snapshot isolation:** `snapshot()` acquires the lock and copies both sets into immutable lists before releasing, so callers never observe half-applied promotions or encounter `ConcurrentModificationException`.

### Persistence Approach
- Strictly **in-memory** (`LinkedHashSet` inside `OfferingEnrollmentService` + `InMemoryLearnerRepository`).
- No database, filesystem persistence, or transactional outbox; state resets on process restart.
- Re-evaluating state on restart starts fresh with empty `enrolled` / `waitlist` sets and the 10 seeded learners.

---

## 7. Key Assumptions & Tradeoffs

| Decision / Assumption | Rationale & Tradeoff |
| :--- | :--- |
| **Skip-and-Retain on lapsed eligibility** | Preserves fairness/queue slot if eligibility changes temporarily. *Tradeoff:* Permanently ineligible waitlisted learners stay in `W` until explicitly dropped, making promotion scan `O(k)` over skipped head entries. |
| **No automatic re-promotion on eligibility restoration** | The prototype exposes no transcript-update event hook; eligibility is re-evaluated on the next `drop()`-triggered promotion. *Tradeoff:* If a seat is already open (`|E| < C`) and a previously skipped learner later regains eligibility, they are not auto-promoted without a trigger, and a new eligible enrollee may take that open seat before the next drop. The assessment does not state that eligibility changes after joining the waitlist, so this is a documented limitation of the chosen assumption rather than a specified requirement. *(Worth flagging if future scope adds transcript mutation events.)*|
| **Pre-seeded runtime learners** | Authoritative prerequisite checking via `curl` without adding learner CRUD endpoints or trusting client payloads. *Tradeoff:* Hardcoded sample cohort for the HTTP runtime; unit tests always construct isolated repositories. |
| **Unified `drop()` for enrolled & waitlisted** | Lets callers withdraw from either state cleanly through one endpoint while returning distinct sealed outcomes (`DroppedFromCourse` vs. `DroppedFromWaitlist`). *Tradeoff:* Clients must inspect `outcome` (not just HTTP `200`) to know whether a seat opened. |
| **`LinkedHashSet` for both active sets** | Deterministic snapshot ordering and `O(1)` removal for waitlist drops without corrupting FIFO order. *Tradeoff:* Slight memory overhead over `HashSet`/`ArrayDeque` and `O(n)` numeric waitlist position lookup—negligible for a single-offering prototype. |
| **Coarse single fair `ReentrantLock(true)`** | Trivial, provably atomic invariants with zero lock-ordering risk and starvation resistance under contention. *Tradeoff:* Slightly lower peak throughput than a non-fair lock and serializes all operations on the single offering (ideal for this scope; would require per-offering sharding or database constraints in a multi-offering production service). |
| **Case-sensitive, trimmed learner IDs** | Eliminates accidental whitespace duplicates (`" L-101 "` vs. `"L-101"`) without assuming ID casing rules. *Tradeoff:* `"l-101"` is treated as distinct from `"L-101"`. |
| **Pure core + thin Spring adapter** | Keeps domain/service unit tests fast and framework-free while satisfying runnable HTTP testing via `curl`. *Tradeoff:* Slight mapping boilerplate (DTOs + exhaustive `switch`) in the controller layer. |

---

## 8. Limitations & Follow-Up Risks

- **Volatile in-memory state:** All enrollments, waitlist order, and learner records live in heap memory; a restart resets the offering to empty with the 10 seeded learners, and there is no audit log or crash recovery.
- **Single-JVM, single-offering concurrency:** `ReentrantLock(true)` only serializes threads inside one process for `CS-301-FALL`. Horizontal scaling or multi-offering support would require per-offering isolation backed by database transactions/constraints (e.g., row locks or optimistic locking).
- **No event-driven re-promotion:** Eligibility is re-checked only during an enrolled `drop()`. A waitlisted learner skipped for lapsed eligibility who later regains eligibility will not be auto-promoted into an already-open seat until another enrolled drop occurs, and a new eligible enrollee may take that seat in the meantime. This scenario requires eligibility to change after waitlist join, which the assessment does not specify; it is unreachable with the seeded runtime learners, whose eligibility is fixed.
- **No retroactive enrollment revocation:** Enrolled learners whose prerequisite records are later revoked remain seated until they drop.
- **Unbounded waitlist & linear scans:** There is no waitlist cap, and both 1-based position lookup and skip-and-retain promotion scans are `O(n)` over `waitlist`. Fine for a small prototype, though long queues with many permanently ineligible entries would warrant indexing or a TTL/expiry policy.
- **Lock-held repository lookup risk:** Calling `LearnerRepository.findById(...)` inside `ReentrantLock(true)` is safe only for fast in-memory lookups. Replacing it with a network or database repository without redesigning the critical section would stall all concurrent callers and risk timeouts.
- **Prototype API gaps (no auth or idempotency keys):** Because authentication is out of scope, any caller can enroll or drop any learner ID. Deduplication is state-based rather than request-key-based, so a network retry of a successful `drop` returns `409 Conflict` (`NotActive`) instead of replaying the original `200 OK` result.

---

## 9. Automated Test Matrix (Implemented)

When implementing this design, automated tests (JUnit 5) will cover:
1. **Available capacity:** Eligible learner enrolls directly; `enrolledCount` increments and snapshot reflects order.
2. **Full capacity:** Once `|E| == C`, additional eligible learners enter `waitlist` in exact FIFO order with accurate 1-based positions.
3. **Duplicate enroll requests:** Re-enrolling an enrolled learner returns `AlreadyEnrolled`; re-enrolling a waitlisted learner returns `AlreadyWaitlisted` without creating duplicates or changing position.
4. **FIFO promotion:** Dropping an enrolled learner promotes the earliest eligible waitlisted learner and keeps remaining queue order intact.
5. **Prerequisite failure:** Ineligible learner is rejected with `PrerequisiteNotMet` and missing prerequisite IDs (never enrolled or waitlisted).
6. **Skip-and-Retain at promotion:** When a waitlisted learner's prerequisites are removed in the test repository before a drop, that learner is skipped in place, remains in `waitlist` at their original position, and the next eligible learner is promoted.
7. **Waitlist, repeated & invalid drops:** Dropping a waitlisted learner removes them without promoting; dropping an already-dropped/non-active known learner returns `NotActive`; dropping an unknown learner returns `LearnerNotFound`; null/blank IDs return `InvalidRequest` with unchanged state.
8. **Focused concurrency test:** Multiple threads concurrently invoking `enroll` and `drop` against a shared `OfferingEnrollmentService` assert that invariants 1–3 (`0 <= |E| <= C`, `E ∩ W = ∅`, no duplicates) and total-state consistency hold after completion.
9. **Thin HTTP slice tests (`MockMvc`):** Verification of exhaustive status-code mapping (`200`, `400`, `404`, `409`, `422`) and JSON shapes for all three endpoints; each test uses isolated service state so tests remain order-independent.
