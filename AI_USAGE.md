# AI Usage & Engineering Verification Log

## 1. Overview & Governance Approach

This repository was developed using a human-directed, gated AI-assisted workflow split across two tools:

- **Gemini:** Requirements triage, architectural tradeoff framing, and gated prompt design prior to authoring design or code artifacts.
- **Antigravity:** Synthesizing `DESIGN.md` from sanitized requirements, scaffolding the Maven project and Java 21 implementation, fixing review findings, authoring and running automated tests, and writing `README.md` and this log.

All outputs were gated by explicit human stop points: design synthesis before specification authoring, specification approval before code generation, code review before test creation, and test/hygiene review before committing.

### How `DESIGN.md` Was Produced
`DESIGN.md` was authored iteratively from a sanitized plain-text excerpt of the feature requirements under direct human guidance. Architectural options and failure modes (`D1`–`D7`) were reviewed explicitly, human overrides were folded in, and the resulting document was audited line-by-line against the specification (including restoring fair locking, right-sizing offering capacity for reviewer ergonomics, documenting limitations/risks, and making `MockMvc` slice tests required) before being locked as `Final (ready for implementation)` as the single source of truth prior to code generation.

### Privacy & Hygiene Note
No raw PDFs, secrets, credentials, tokens, or local machine paths are included anywhere in this log or in the quoted prompts below.

---

## 2. Summary Table

| # | Engineering Activity | Tool | Disposition (Accepted / Edited / Rejected) | Files / Decisions Informed | Verification Method |
| :---: | :--- | :--- | :--- | :--- | :--- |
| 1 | Requirements triage, tradeoff framing & gated prompt design | Gemini | **Accepted** (architecture/workflow); **Edited** (pre-seed fallback framing); **Rejected** (client-supplied prereqs, learner CRUD) | Bounded scope, non-goals, stop-gated prompts | Human cross-check against specification |
| 2 | Problem statement, behavioral checklist & `D1`–`D7` tradeoffs | Antigravity | **Accepted** (`D1:A`, `D3:A`, `D5:A`, `D7:A`); **Edited** (`D2`, `D4`); **Rejected** (`D3:C1`, `D6:A`) | Locked `D1`–`D7` design decisions | Human review at stop gate |
| 3 | Initial `DESIGN.md` draft (v1) | Antigravity | **Accepted** (core contracts & seed table); **Rejected / Flagged** (non-fair lock, capacity `5`, missing §8, optional `MockMvc`) | `DESIGN.md` (v1) | Human line-by-line audit |
| 4 | `DESIGN.md` audit fixes, Limitations (§8) & finalization | Antigravity | **Accepted** (all fixes & final status); **Deferred** (Git commit — no `.git` repo) | `DESIGN.md` (Header, §2, §6, §7, §8, §9) | Re-read & section cross-reference check (`grep`) |
| 5 | Maven scaffolding & implementation (15 Java files) | Antigravity | **Accepted** (structure, pure core, toolchain substitution, thin web adapter); **Edited** (flagged dead `request == null` guard) | `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, `application.properties`, `EnrollmentApplication.java`, `domain/*`, `repository/*`, `service/*`, `web/*` | `./mvnw -B test-compile` → `BUILD SUCCESS` (15 files, release 21) |
| 6 | Controller code-review fix (`@RequestBody(required = false)`) | Antigravity | **Accepted** | `src/main/java/com/enrollment/web/OfferingController.java` | `./mvnw -B test-compile` → `BUILD SUCCESS` (`1.136 s`) |
| 7 | JUnit 5 unit, concurrency, `MockMvc` & integration test suite | Antigravity | **Edited** (fixed empty-set AssertJ failure; flagged missing concurrent duplicate-enroll tests) | `OfferingEnrollmentServiceTest.java`, `OfferingEnrollmentConcurrencyTest.java`, `OfferingControllerTest.java`, `EnrollmentApplicationIntegrationTest.java` | `./mvnw -B test` → `35/36` → fixed → `36/36` `BUILD SUCCESS` (`3.725 s`) |
| 8 | Concurrent duplicate-enroll tests (open seat & full offering) | Antigravity | **Accepted** | `src/test/java/com/enrollment/service/OfferingEnrollmentConcurrencyTest.java` | `./mvnw -B test` → `38/38` `BUILD SUCCESS` (`3.918 s`) |
| 9 | `README.md` walkthrough & workspace hygiene audit | Antigravity | **Accepted** (structure, API table, `curl` walkthrough); **Rejected / Replaced** (local JDK path in `README.md`) | `README.md`, `AI_USAGE.md` | Workspace `grep` hygiene scan; live `curl` walkthrough executed in Entry 10 |
| 10 | Live server startup & `curl` walkthrough verification | Antigravity | **Accepted** (verified live HTTP behavior; no code changes required) | Running app on `localhost:8080` (`OfferingController`, `OfferingConfig`, `OfferingExceptionHandler`) | `./mvnw -B spring-boot:run` + 17 live `curl` checks (`200`/`400`/`404`/`409`/`422`) |

---

## 3. Detailed Chronological Record

### Entry 1 — Requirements Triage, Tradeoff Framing & Gated Prompt Design (Gemini)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  Asked Gemini to triage fallback requirements and non-goals from the sanitized specification, evaluate service/HTTP vs. CLI and concurrency tradeoffs, challenge whether pre-seeded learners were required by the specification, and structure stop-gated prompts for Antigravity.

  </details>
- **AI Response / Summary**
  Defined a bounded single-offering scope with explicit non-goals, contrasted pre-seeded in-memory learners against client-supplied prerequisite payloads and learner CRUD endpoints, and recommended a pure Java 21 core with a thin HTTP adapter and focused concurrency tests.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** Pure Java 21 core + thin HTTP adapter direction and stop-gated workflow.
  - **Edited:** Filtered out unnecessary logistical clarification questions and approved pre-seeded learners strictly as a documented runtime fallback tradeoff (not used in unit tests).
  - **Rejected:** Client-supplied prerequisite payloads and out-of-scope learner CRUD APIs.
- **How Resulting Work Was Verified**
  Human cross-check against the specification; sanitized plain-text excerpt used to start Antigravity (Entry 2).

---

### Entry 2 — Problem Statement, Behavioral Checklist & `D1`–`D7` Tradeoffs (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  Act as a Staff Java Engineer helping me produce a concise technical design specification (`DESIGN.md`) for a bounded backend feature in Java 21 (Maven). Do NOT write code or create files yet.

  ### Sanitized Requirements
  - Feature: Implement enrollment, dropping, and FIFO waitlist promotion for one course offering using a minimal service or CLI prototype with an in-memory store.
  - Core Rules & Acceptance Criteria:
    1. A learner may enroll only once. Enrollment succeeds when capacity remains and the learner satisfies the stated prerequisite rule.
    2. When full, an eligible learner joins the waitlist once; duplicate enrollment requests must not create duplicate records.
    3. Dropping an enrolled learner opens a seat and promotes the earliest eligible waitlisted learner according to a documented eligibility policy.
    4. State the prerequisite and waitlist assumptions—specifically whether an ineligible learner is skipped or remains waiting—and apply that policy consistently; ineligible learners are never enrolled or promoted.
    5. Invalid requests and duplicate drops return clear results without corrupting enrollment, capacity, or waitlist state.
    6. Automated tests must cover available capacity, full capacity, duplicate requests, FIFO promotion, prerequisite failure, invalid or repeated drops, and a focused concurrency test where practical.
  - Scope Boundaries:
    - Implement only one offering's enrollment, drop, and waitlist-promotion slice.
    - Do NOT add a frontend, course catalog, payments, identity integrations, multi-term registration, deployment, a new database, or a configurable policy engine.

  ### Task
  Based strictly on the specification above, produce two things and STOP for my review:
  1. Synthesized Problem Statement & Behavioral Checklist: A crisp, 1-paragraph problem statement suitable for Section 1 of `DESIGN.md`, plus a bulleted checklist of every behavioral requirement and non-goal we must satisfy.
  2. Architectural Tradeoff Analysis: Concise options, pros, and failure modes for decisions so I can lock them before you write `DESIGN.md`
  ```

  </details>
- **AI Response / Summary**
  Returned a 1-paragraph problem statement, behavioral checklist, explicit non-goals, and a 7-decision tradeoff matrix (`D1` waitlist eligibility policy, `D2` prerequisite boundary, `D3` result contract & drop semantics, `D4` in-memory collections, `D5` concurrency strategy, `D6` runtime entrypoint shape, `D7` input validation & normalization) without writing any files or code.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** `D1:A` (gate at join + skip-and-retain on promotion), `D3:A` (Java 21 `sealed interface` results), `D5:A` (single fair `ReentrantLock(true)`), `D7:A` (trim whitespace, reject null/blank, case-sensitive equality).
  - **Edited:** `D2` refined from a bare `Predicate<String>` to `Learner(learnerId, completedCourses)`, `LearnerRepository`, and pure `PrerequisiteEvaluator` plus 10 pre-seeded runtime learners; `D4` refined to `LinkedHashSet<String>` for **both** `enrolled` and `waitlist`.
  - **Rejected:** `D3:C1` (enrolled-only drops) in favor of `C2` supporting waitlist drops via distinct sealed outcomes; `D6:A` (service/library-only entrypoint) in favor of wrapping the pure service in a thin 3-endpoint Spring Boot Web adapter.
- **How Resulting Work Was Verified**
  Human review at the stop gate before authorizing `DESIGN.md` drafting; zero files or code created during this step.

---

### Entry 3 — Initial `DESIGN.md` Draft (v1) (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  problem statement and non-goals look accurate.
  Before you draft `DESIGN.md`, following are my decisions
  1. D1 — Accept A
  2. D2 — Refine A
     - Instead of a bare `Predicate<String>`, model `Learner(learnerId, completedCourses)` looked up via a `LearnerRepository` interface, evaluated by a pure, non-blocking `PrerequisiteEvaluator` (`completedCourses.containsAll(requiredPrerequisites)`).
     - For the runnable HTTP runtime, pre-seed an in-memory `InMemoryLearnerRepository` with 10 sample learners (`L-101` through `L-110`: 7 eligible, 3 ineligible) for offering `CS-301-FALL` (capacity `5`, prerequisites `CS-101`, `CS-201`). Unit tests will instantiate fresh isolated repositories.
     - Important: Explicitly document in `DESIGN.md` why pre-seeding is an intentional fallback tradeoff (keeps the API authoritative and testable via `curl` without adding out-of-scope learner CRUD endpoints or trusting client-supplied prerequisite payloads) rather than a baseline requirement.
  3. D3 — Accept A, Override C1 -> C2 (Support Waitlist Drops)
  4. D4 — Refine A (`LinkedHashSet` for Both Sets)
     - Use `LinkedHashSet<String>` for both `enrolled` and `waitlist` so snapshot output is deterministic across runs and tests.
  5. D5 — Accept A
  6. D6 — Override A
     - Keep `domain`, `repository`, and `service` pure, framework-agnostic (zero Spring annotations).
     - Wrap the service in a thin Spring Boot Web adapter exposing only three endpoints: `POST /api/offering/enroll`, `POST /api/offering/drop`, and `GET /api/offering`. The controller will use exhaustive `switch` expressions on the sealed results to map directly to HTTP status codes (`200`, `400`, `404`, `409`, `422`).
     - Update the Problem Statement in 1 lightly to reflect this pure-service + thin-HTTP boundary while preserving all non-goals.
  7. D7 — Accept A

  ### Task
  Create `DESIGN.md` in the repository root covering these sections concisely and proportionately to a single-offering slice:
  1. Overview, Problem Statement & Service Boundary (including explicit Non-Goals)
  2. Domain Model, Data Structures & Pre-Seeded Learner Design (with the 10-learner seed table and rationale)
  3. Service Contract (`sealed interface` outcomes) & Thin HTTP API Mapping (`200`/`400`/`404`/`409`/`422`)
  4. Formal Enrollment & Capacity Invariants (ensure the work-conserving invariant reflects Skip-and-Retain: when seats are open, no *currently eligible* learner remains waitlisted)
  5. Prerequisite & Waitlist Promotion Policy
  6. Concurrency & Persistence Approach
  7. Key Assumptions & Tradeoffs
  ```

  </details>
- **AI Response / Summary**
  Created `DESIGN.md` (v1) in the repository root with all 7 requested sections plus a Section 8 test matrix, including the `EnrollResult`/`DropResult` sealed contracts, active-set-before-repository drop order, `404` (`LearnerNotFound`) vs. `409` (`NotActive`) mapping, Skip-and-Retain formal invariant, and the 10-learner seed table (`L-101`–`L-110`).
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** Sealed result types, active-set-before-repository drop order, `409` duplicate/not-active mapping, and the 10-learner seed table covering all three prerequisite-failure cases.
  - **Rejected / Flagged for Audit:** Draft silently reverted to non-fair `new ReentrantLock()`, carried capacity `5` (slow for manual `curl` review), omitted a dedicated Limitations & Follow-Up Risks section, and marked `MockMvc` slice tests as optional.
- **How Resulting Work Was Verified**
  Human line-by-line audit of `DESIGN.md` (v1) identifying the four items fixed in Entry 4.

---

### Entry 4 — `DESIGN.md` Audit Fixes, Limitations (§8) & Finalization (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  **Follow-up prompt A (audit fixes):**
  ```text
  address below review items:
  1. Restore fair locking (Section 6): You dropped fairness in `new ReentrantLock()`. Update Section 6 to `new ReentrantLock(true)` as locked in D5, and note why fair ordering prevents thread starvation under contention.
  2. Right-size startup seed data for reviewer ergonomics:
     - Bring offering `CS-301-FALL` capacity back to `2` (instead of `5`) so a reviewer reaches the waitlist on the 3rd `curl` call rather than the 6th.
  ```

  **Follow-up prompt B (limitations section):**
  ```text
  Now add a Section 8: Limitations & Follow-Up Risks (Keep it concise and grounded) to `DESIGN.md` and renumber `Planned Automated Test Matrix` to Section 9.
  ```

  **Follow-up prompt C (finalization):**
  ```text
  Apply below quick final fixes to `DESIGN.md` and commit it as our approved spec:
  1. Make HTTP slice tests required: Change Item 9 from `(optional MockMvc)` to required (`MockMvc`), and note that each test uses isolated service state so tests remain order-independent.
  2. Finalize status: Change the header `Status` from `Draft (decisions locked)` to `Final (ready for implementation)`.
  ```

  </details>
- **AI Response / Summary**
  Restored `new ReentrantLock(true)` with starvation-prevention rationale (§6 & §7), updated `CS-301-FALL` capacity from `5` to `2` and adjusted seed mix rationale (Header & §2), added Section 8 (`Limitations & Follow-Up Risks`), renumbered Section 9 (`Planned Automated Test Matrix`), upgraded `MockMvc` slice tests to required with per-test isolation, and set status to `Final (ready for implementation)`. Reported that no `.git` repository existed so no commit was made.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** Fair locking restoration, capacity `2`, §8 Limitations & Follow-Up Risks, §9 required `MockMvc` tests, and `Final` header status.
  - **Deferred:** Git commit of `DESIGN.md` (workspace had no `.git` directory; agent did not run `git init` unprompted).
- **How Resulting Work Was Verified**
  Re-read modified sections and ran `grep -n "Section [0-9]\|§[0-9]" DESIGN.md` to verify no stale section cross-references remained.

---

### Entry 5 — Maven Scaffolding & Implementation (15 Java Files) (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  Now act as a Senior Backend Engineer. Treat `DESIGN.md` as the single source of truth. If you deviate from any locked constraint or introduce an unrequested assumption, list every deviation explicitly at the top of your response.
  Verification & Stop Gate
  1. Run `./mvnw test-compile` and confirm `BUILD SUCCESS`. List created files and **STOP** for my code review before writing tests.
  ```

  *(During execution, when asked how to resolve missing JDK 21 and Maven, approved installing OpenJDK 21 and Maven to generate `./mvnw` and run `./mvnw test-compile`.)*

  </details>
- **AI Response / Summary**
  Scaffolded `pom.xml` (Spring Boot `3.4.5`, Java `21`, `spring-boot-starter-web`, `spring-boot-starter-test`), Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`), `src/main/resources/application.properties`, and 15 Java source files:
  - Entrypoint: `src/main/java/com/enrollment/EnrollmentApplication.java`
  - `domain/`: `CourseOfferingConfig.java`, `DropResult.java`, `EnrollResult.java`, `Learner.java`, `OfferingSnapshot.java`
  - `repository/`: `LearnerRepository.java`, `InMemoryLearnerRepository.java`
  - `service/`: `OfferingEnrollmentService.java`, `PrerequisiteEvaluator.java`
  - `web/`: `ActionResponses.java`, `LearnerActionRequest.java`, `OfferingConfig.java`, `OfferingController.java`, `OfferingExceptionHandler.java`

  Host default JDK was 8 without Maven, and system Homebrew required full Xcode to build `openjdk@21` from source; installed a prebuilt OpenJDK 21 distribution and Apache Maven 3.9.9 in user space (outside the repo), generated `./mvnw`, and stopped before creating any tests.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** Minimal `pom.xml` dependencies, pure framework-free core packages, fair `ReentrantLock(true)`, user-space JDK 21 + Maven toolchain substitution, and keeping the 6 Spring Web adapter files (`EnrollmentApplication` + `web/*`) after review.
  - **Edited:** Flagged unreachable `request == null` guard in `OfferingController` (caused by default `@RequestBody(required = true)`) for fix in Entry 6.
- **How Resulting Work Was Verified**
  `./mvnw -B test-compile` → `Compiling 15 source files with javac [debug parameters release 21] to target/classes`, `No sources to compile` for tests, **`BUILD SUCCESS`** (`30.944 s`).

---

### Entry 6 — Controller Code-Review Fix (`@RequestBody(required = false)`) (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  Code Review fix
  Remove the dead `request == null` check or explicitly use `@RequestBody(required = false)`—just ensure missing body, empty `{}`, and malformed JSON all return `400 Bad Request` with `outcome: "INVALID_REQUEST"`
  ```

  </details>
- **AI Response / Summary**
  Updated both `enroll` and `drop` handlers in `src/main/java/com/enrollment/web/OfferingController.java` to `@RequestBody(required = false)` so missing body and JSON `null` flow through the live `request == null` branch to `OfferingEnrollmentService`, empty `{}` passes `null` `learnerId`, and malformed JSON hits `OfferingExceptionHandler` — all returning `400 Bad Request` with `outcome: "INVALID_REQUEST"`.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** `@RequestBody(required = false)` change in `OfferingController.java`.
- **How Resulting Work Was Verified**
  `./mvnw -B test-compile` → **`BUILD SUCCESS`** (`1.136 s`).

---

### Entry 7 — JUnit 5 Unit, Concurrency, `MockMvc` & Integration Test Suite (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  Go ahead with Junit test Suit per design.md
  Verification & Stop Gate
  Run `./mvnw -B test` and report exact test counts per class (`Tests run`, `Failures`, `Errors`, `Skipped`). STOP after tests pass so I can review.
  ```

  </details>
- **AI Response / Summary**
  Created 4 JUnit 5 test classes:
  - `src/test/java/com/enrollment/service/OfferingEnrollmentServiceTest.java` (19 tests)
  - `src/test/java/com/enrollment/service/OfferingEnrollmentConcurrencyTest.java` (initially 2 tests)
  - `src/test/java/com/enrollment/web/OfferingControllerTest.java` (`@WebMvcTest` + `@MockitoBean`, 14 tests)
  - `src/test/java/com/enrollment/web/EnrollmentApplicationIntegrationTest.java` (`@SpringBootTest` + `@AutoConfigureMockMvc`, 1 test)

  First `./mvnw -B test` run finished `35/36` (1 failure): AssertJ's `doesNotContainAnyElementsOf(waitlistSet)` threw `IllegalArgumentException` whenever concurrent drops temporarily drained `waitlistSet` to empty. Replaced with `Collections.disjoint(enrolledSet, waitlistSet)` (test-only fix; zero production code changes).
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** All 4 test classes covering `DESIGN.md` §9 requirements and isolated test state.
  - **Edited:** Fixed empty-set assertion in `OfferingEnrollmentConcurrencyTest.assertInvariants`; subsequent review flagged missing concurrent duplicate-enroll race tests (addressed in Entry 8).
- **How Resulting Work Was Verified**
  Re-ran `./mvnw -B test` → `Tests run: 36, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `3.725 s`).

---

### Entry 8 — Concurrent Duplicate-Enroll Tests (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  In OfferingEnrollmentConcurrencyTest
  Add the missing concurrent duplicate-enroll test - Fire 12 concurrent threads calling `enroll` for the same eligible learner (a) when a seat is open -> assert exactly 1 `Enrolled`, 11 `AlreadyEnrolled`, `enrolledCount == 1`, and (b) when the offering is already full -> assert exactly 1 `Waitlisted(pos=1)`, 11 `AlreadyWaitlisted(pos=1)`, `waitlist.size() == 1`.
  ```

  </details>
- **AI Response / Summary**
  Added two `CountDownLatch`-synchronized tests to `src/test/java/com/enrollment/service/OfferingEnrollmentConcurrencyTest.java`:
  - `concurrentDuplicateEnrollWhenSeatOpenProducesOneEnrolledAndElevenAlreadyEnrolled`
  - `concurrentDuplicateEnrollWhenFullProducesOneWaitlistedAndElevenAlreadyWaitlisted`
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** Both 12-thread concurrent duplicate-enroll tests added as requested.
- **How Resulting Work Was Verified**
  Latest `./mvnw -B test` Surefire report results (`BUILD SUCCESS`, `3.918 s`):

  | Test Class | Tests run | Failures | Errors | Skipped | Time |
  | :--- | :---: | :---: | :---: | :---: | :---: |
  | `com.enrollment.service.OfferingEnrollmentServiceTest` | 19 | 0 | 0 | 0 | 0.033 s |
  | `com.enrollment.service.OfferingEnrollmentConcurrencyTest` | 4 | 0 | 0 | 0 | 0.054 s |
  | `com.enrollment.web.OfferingControllerTest` | 14 | 0 | 0 | 0 | 0.337 s |
  | `com.enrollment.web.EnrollmentApplicationIntegrationTest` | 1 | 0 | 0 | 0 | 1.553 s |
  | **Total** | **38** | **0** | **0** | **0** | **3.918 s** |

---

### Entry 9 — `README.md` Walkthrough & Workspace Hygiene Audit (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  **`README.md` prompt:**
  ```text
  Create a crisp, reviewer-friendly `README.md` in the repository root aligned strictly with `DESIGN.md` and the current codebase. Do NOT add Docker, cloud deployment, CI pipelines, or unrelated infrastructure sections.

  ### Required Sections in `README.md`
  1. Overview & Documentation Links
  2. Prerequisites
  3. Build & Run Commands
  4. API Quick Reference & Seeded Learners
  5. Copy-Pasteable `curl` Walkthrough
  ```

  **`AI_USAGE.md` & hygiene prompt:**
  ```text
  Create `AI_USAGE.md` in the repository root documenting our end-to-end AI-assisted engineering workflow with verification evidence.
  [Grounding & hygiene rules: exact file names and Surefire counts; strip all sensitive or local-only details; run workspace hygiene search across tracked files and stop for final review before committing.]
  ```

  </details>
- **AI Response / Summary**
  Created `README.md` with all 5 required sections (overview/links, prerequisites, build/run commands, API quick reference & 10-learner seed table, and a 15-step sequential `curl` walkthrough with zero Docker/cloud/CI sections). Ran a workspace hygiene `grep` scan that flagged a machine-specific JDK path in `README.md`; replaced it with `export JAVA_HOME=/path/to/jdk-21` and re-ran the scan to confirm 0 matches across all authored files.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** `README.md` structure, API reference table, seeded learner table, and 15-step `curl` walkthrough; `AI_USAGE.md` structure.
  - **Rejected / Replaced:** Machine-specific local JDK path/vendor string in `README.md` replaced with portable `export JAVA_HOME=/path/to/jdk-21`.
- **How Resulting Work Was Verified**
  - Workspace `grep` hygiene scan across authored files returned `0` matches for local paths, JDK vendor path tokens, credentials, and raw metadata.
  - Live `./mvnw spring-boot:run` and `curl` execution against port `8080` were **not** executed during this documentation pass (HTTP endpoints, status codes, JSON shapes, and runtime seed wiring were verified programmatically via `MockMvc` in `OfferingControllerTest` and `EnrollmentApplicationIntegrationTest`; live `curl` walkthrough completed in Entry 10).

---

### Entry 10 — Live Server Startup & `curl` Walkthrough Verification (Antigravity)

- **Prompt Used**
  <details><summary>Prompt Used</summary>

  ```text
  run the project and execute all the step mention in read me file
  ```

  </details>
- **AI Response / Summary**
  Verified port `8080` was free, started `./mvnw -B spring-boot:run` (`Tomcat started on port 8080` in `0.775 s`), and ran the full 15-step `curl` walkthrough from `README.md` plus a missing-body check (17 total HTTP requests). Left the server running on `http://localhost:8080` for interactive review.
- **Disposition (`Accepted` / `Edited` / `Rejected`)**
  - **Accepted:** All 17 live HTTP responses matched `DESIGN.md` and `README.md` verbatim; zero code or configuration changes required.
- **How Resulting Work Was Verified**
  Observed exact HTTP status codes and JSON payloads against `http://localhost:8080`:
  - `GET /api/offering` (initial) → `200` (`enrolledCount: 0`, `availableSeats: 2`)
  - `POST /api/offering/enroll` `L-101`, `L-102` → `200` `ENROLLED` (`1/2`, `2/2`)
  - `POST /api/offering/enroll` `L-103`, `L-104` → `200` `WAITLISTED` (`waitlistPosition: 1`, `2`)
  - `POST /api/offering/enroll` duplicate `L-101` → `409` `ALREADY_ENROLLED`; duplicate `L-103` → `409` `ALREADY_WAITLISTED` (`waitlistPosition: 1`)
  - `POST /api/offering/enroll` ineligible `L-108` → `422` `PREREQUISITE_NOT_MET` (`["CS-201"]`)
  - `POST /api/offering/enroll` unknown `L-999` → `404` `LEARNER_NOT_FOUND`
  - `POST /api/offering/enroll` `{}`, `{malformed`, and missing body → `400` `INVALID_REQUEST`
  - `POST /api/offering/drop` waitlisted `L-104` → `200` `DROPPED_FROM_WAITLIST`
  - `POST /api/offering/enroll` `L-105` → `200` `WAITLISTED` (`waitlistPosition: 2`)
  - `POST /api/offering/drop` enrolled `L-101` → `200` `DROPPED_FROM_COURSE` (`promotedLearnerId: "L-103"`)
  - `POST /api/offering/drop` repeated `L-101` → `409` `NOT_ACTIVE`
  - `GET /api/offering` (final) → `200` (`enrolledLearnerIds: ["L-102","L-103"]`, `waitlistLearnerIds: ["L-105"]`, `availableSeats: 0`)
