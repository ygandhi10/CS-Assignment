# AI Usage & Engineering Verification Log

## 1. Overview & Governance Approach

This repository was developed using a human-directed, gated AI-assisted workflow split across two tools:

- **Gemini:** Requirements triage, architectural tradeoff framing, and gated prompt design prior to authoring design or code artifacts.
- **Antigravity:** Synthesizing `DESIGN.md` from sanitized requirements, scaffolding the Maven project and Java 21 implementation, fixing review findings, authoring and running automated tests, and writing `README.md` and this log.

All outputs were gated by explicit human stop points: design synthesis before specification authoring, specification approval before code generation, code review before test creation, and test/hygiene review before committing.

### How `DESIGN.md` Was Produced
`DESIGN.md` was authored iteratively from a sanitized plain-text excerpt of the feature requirements under direct human guidance. Architectural options and failure modes (`D1`–`D7`) were reviewed explicitly, human overrides were folded in, and the resulting document was audited line-by-line against the specification (including restoring fair locking, right-sizing offering capacity for reviewer ergonomics, documenting limitations/risks, and making `MockMvc` slice tests required) before being locked as `Final (ready for implementation)` as the single source of truth prior to code generation.

---

## 2. Summary Table

| # | Engineering Activity | Tool | Disposition | Files / Decisions Informed | Verification Method |
| :---: | :--- | :--- | :--- | :--- | :--- |
| 1 | Requirements triage, tradeoff framing & gated prompt design | Gemini | Accepted | Problem scope, explicit non-goals, gated workflow prompts | Human review |
| 2 | Draft problem statement, behavioral checklist & `D1`–`D7` tradeoff analysis | Antigravity | Revised via human decisions | Locked `D1:A`, `D2` (refined), `D3:A+C2`, `D4` (`LinkedHashSet`), `D5:A`, `D6` (HTTP adapter), `D7:A` | Human review at stop gate |
| 3 | Author `DESIGN.md` (v1) | Antigravity | Revised after audit | `DESIGN.md` | Human line-by-line audit |
| 4 | Spec audit fixes (fair lock, capacity `2`, §8 risks, required `MockMvc`, final status) | Antigravity | Accepted | `DESIGN.md` (§2, §6, §7, §8, §9) | Re-read & section cross-reference check (`grep`) |
| 5 | Maven scaffolding & pure core + thin Spring adapter (15 Java files) | Antigravity | Accepted (toolchain substituted with approval) | `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, `src/main/resources/application.properties`, `EnrollmentApplication.java`, `domain/*`, `repository/*`, `service/*`, `web/*` | `./mvnw -B test-compile` → `BUILD SUCCESS` (15 source files, release 21) |
| 6 | Controller code-review fix (`@RequestBody(required = false)`) | Antigravity | Accepted | `src/main/java/com/enrollment/web/OfferingController.java` | `./mvnw -B test-compile` → `BUILD SUCCESS` (`1.136 s`) |
| 7 | JUnit 5 unit, concurrency, `MockMvc`, and integration test suite | Antigravity | Revised after test failure | `OfferingEnrollmentServiceTest.java`, `OfferingEnrollmentConcurrencyTest.java`, `OfferingControllerTest.java`, `EnrollmentApplicationIntegrationTest.java` | `./mvnw -B test` (35/36 → fixed empty-set assertion → 36/36 `BUILD SUCCESS`) |
| 8 | Add concurrent duplicate-enroll tests (open seat & full offering) | Antigravity | Accepted | `src/test/java/com/enrollment/service/OfferingEnrollmentConcurrencyTest.java` | `./mvnw -B test` → `38/38` `BUILD SUCCESS` (`3.918 s`) |
| 9 | Reviewer-friendly `README.md` & workspace hygiene cleanup | Antigravity | Revised after hygiene scan | `README.md`, `AI_USAGE.md` | Workspace `grep` hygiene scan |

---

## 3. Detailed Chronological Record

### Milestone 1 — Requirements Framing & Gated Design Analysis
- Using Gemini, requirements were triaged into a sanitized plain-text specification with bounded scope and explicit non-goals, and prompts were structured with explicit stop gates.
- Antigravity produced a 1-paragraph problem statement, behavioral checklist, non-goals, and architectural tradeoff matrix (`D1`–`D7`) without creating any files or code.

### Milestone 2 — Design Decisions Locked & Initial `DESIGN.md`
Human decisions locked before drafting:
- **D1 (`A`):** Gate eligibility at enrollment/waitlist join and re-check at promotion using **Skip-and-Retain**.
- **D2 (refined `A`):** Model `Learner(learnerId, completedCourses)`, `LearnerRepository`, and a pure non-blocking `PrerequisiteEvaluator`. Pre-seed 10 sample learners (`L-101`–`L-110`: 7 eligible, 3 ineligible) for the runnable HTTP runtime, explicitly documented as an intentional fallback tradeoff rather than a baseline requirement.
- **D3 (`A` + `C2`):** Java 21 `sealed interface` outcomes (`EnrollResult`, `DropResult`) supporting drops from both active enrollment and the waitlist.
- **D4 (refined `A`):** `LinkedHashSet<String>` for **both** `enrolled` and `waitlist` for deterministic snapshot ordering.
- **D5 (`A`):** Single fair `ReentrantLock(true)` guarding the offering aggregate.
- **D6 (override):** Keep `domain`, `repository`, and `service` pure (zero Spring annotations) and expose three endpoints via a thin Spring Boot Web adapter with exhaustive `switch` mapping to HTTP `200`, `400`, `404`, `409`, and `422`.
- **D7 (`A`):** Reject `null`/blank learner IDs, trim surrounding whitespace, preserve case sensitivity.

### Milestone 3 — Human Audit Catches on `DESIGN.md`
During line-by-line review of the initial `DESIGN.md`, the following issues were caught and fixed:
1. **Dropped lock fairness (§6 & §7):** Initial draft wrote `new ReentrantLock()` instead of `new ReentrantLock(true)`. Restored fair locking and documented starvation prevention under contention.
2. **Oversized seed capacity (Header & §2):** Initial draft used capacity `5`. Right-sized `CS-301-FALL` capacity back to `2` so reviewers hit the waitlist on the 3rd `curl` call (`L-103`).
3. **Missing limitations section & test matrix numbering:** Added **Section 8: Limitations & Follow-Up Risks** and renumbered **Planned Automated Test Matrix** to **Section 9**.
4. **Finalization fixes:** Changed `MockMvc` slice tests in §9 from optional to required (with isolated state per test) and updated header status to `Final (ready for implementation)`.
5. **Deferred commit:** A requested Git commit of `DESIGN.md` was not executed because no `.git` repository existed in the workspace; `git init` was not run unprompted.

### Milestone 4 — Maven Scaffolding & Implementation (Stop-Gated Before Tests)
Created `pom.xml` (Spring Boot `3.4.5`, Java `21`, `spring-boot-starter-web`, `spring-boot-starter-test`), Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`), `src/main/resources/application.properties`, and 15 Java source files:
- Entrypoint: `src/main/java/com/enrollment/EnrollmentApplication.java`
- `domain/`: `CourseOfferingConfig.java`, `DropResult.java`, `EnrollResult.java`, `Learner.java`, `OfferingSnapshot.java`
- `repository/`: `LearnerRepository.java`, `InMemoryLearnerRepository.java`
- `service/`: `OfferingEnrollmentService.java`, `PrerequisiteEvaluator.java`
- `web/`: `ActionResponses.java`, `LearnerActionRequest.java`, `OfferingConfig.java`, `OfferingController.java`, `OfferingExceptionHandler.java`

*Toolchain note:* The host default JVM was JDK 8 without Maven, and system Homebrew required full Xcode to build `openjdk@21` from source on that configuration. With user approval, a prebuilt OpenJDK 21 distribution and Apache Maven 3.9.9 were installed in user space (outside the repository), `./mvnw` was generated via `mvn wrapper:wrapper`, and `./mvnw -B test-compile` succeeded (`BUILD SUCCESS`, 15 source files compiled with release `21`, zero test sources yet).

### Milestone 5 — Code Review Catch: Dead `request == null` Guard
- **Finding:** `OfferingController` checked `request == null` while using default `@RequestBody` (`required = true`), making the null branch unreachable for missing request bodies.
- **Fix:** Updated both `enroll` and `drop` in `src/main/java/com/enrollment/web/OfferingController.java` to `@RequestBody(required = false)` so missing body, JSON `null`, empty `{}`, and malformed JSON (handled by `OfferingExceptionHandler`) all return `400 Bad Request` with `outcome: "INVALID_REQUEST"`.
- **Verification:** Re-ran `./mvnw -B test-compile` → `BUILD SUCCESS` (`1.136 s`).

### Milestone 6 — Initial Automated Test Suite & Assertion Fix
Created four JUnit 5 test classes aligned with `DESIGN.md` §9:
- `src/test/java/com/enrollment/service/OfferingEnrollmentServiceTest.java` (19 tests)
- `src/test/java/com/enrollment/service/OfferingEnrollmentConcurrencyTest.java` (initially 2 tests)
- `src/test/java/com/enrollment/web/OfferingControllerTest.java` (`@WebMvcTest` + `@MockitoBean`, 14 tests)
- `src/test/java/com/enrollment/web/EnrollmentApplicationIntegrationTest.java` (`@SpringBootTest` + `@AutoConfigureMockMvc`, 1 test)

- **Catch during first run:** 35/36 tests passed; 1 failure in `OfferingEnrollmentConcurrencyTest.assertInvariants` because AssertJ's `doesNotContainAnyElementsOf(waitlistSet)` throws `IllegalArgumentException` when concurrent drops drain `waitlistSet` to empty.
- **Fix:** Replaced with `Collections.disjoint(enrolledSet, waitlistSet)` (test-only change; no production code modified).
- **Verification:** Re-ran `./mvnw -B test` → `Tests run: 36, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `3.725 s`).

### Milestone 7 — Review Catch: Missing Concurrent Duplicate-Enroll Tests
- **Finding:** Concurrency coverage did not test 12 threads simultaneously enrolling the **same** eligible learner.
- **Fix:** Added two tests to `OfferingEnrollmentConcurrencyTest.java` using `CountDownLatch` start barriers:
  - `concurrentDuplicateEnrollWhenSeatOpenProducesOneEnrolledAndElevenAlreadyEnrolled` (`1` `Enrolled`, `11` `AlreadyEnrolled`, `enrolledCount == 1`)
  - `concurrentDuplicateEnrollWhenFullProducesOneWaitlistedAndElevenAlreadyWaitlisted` (`1` `Waitlisted(position=1)`, `11` `AlreadyWaitlisted(position=1)`, `waitlist.size() == 1`)
- **Verification (latest `./mvnw -B test` Surefire results):**

| Test Class | Tests run | Failures | Errors | Skipped | Time |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.enrollment.service.OfferingEnrollmentServiceTest` | 19 | 0 | 0 | 0 | 0.033 s |
| `com.enrollment.service.OfferingEnrollmentConcurrencyTest` | 4 | 0 | 0 | 0 | 0.054 s |
| `com.enrollment.web.OfferingControllerTest` | 14 | 0 | 0 | 0 | 0.337 s |
| `com.enrollment.web.EnrollmentApplicationIntegrationTest` | 1 | 0 | 0 | 0 | 1.553 s |
| **Total** | **38** | **0** | **0** | **0** | **3.918 s** |

### Milestone 8 — `README.md`, Hygiene Audit & Unverified Paths
- Created `README.md` with overview/links, prerequisites, build/run commands, API quick reference & seeded learner table, and a 15-step `curl` walkthrough (no Docker, cloud deployment, or CI sections).
- **Hygiene catch:** A workspace scan flagged a machine-specific JDK path in `README.md`; replaced it with the portable placeholder `export JAVA_HOME=/path/to/jdk-21` before finalizing this log.
- **Unverified manually:** The agent did **not** start the live server with `./mvnw spring-boot:run` or execute the manual `curl` walkthrough against port `8080`. HTTP endpoint behavior, status-code mapping, JSON shapes, and the seeded runtime offering wiring were verified programmatically via `MockMvc` (`OfferingControllerTest` and `EnrollmentApplicationIntegrationTest`).
