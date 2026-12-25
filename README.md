# Course Enrollment Service

## 1. Overview & Documentation Links

A minimal, in-memory **Java 21 (Maven)** backend service implementing single-offering enrollment, dropping (from active enrollment or the waitlist), and FIFO waitlist promotion with strict prerequisite gating.

- **Pure core (zero Spring imports):** `domain`, `repository`, and `service` packages enforce all seat-capacity, disjointness, uniqueness, and **Skip-and-Retain** waitlist invariants under a single fair `ReentrantLock(true)`.
- **Thin HTTP adapter:** Spring Boot Web exposes three endpoints (`POST /api/offering/enroll`, `POST /api/offering/drop`, `GET /api/offering`) using exhaustive Java 21 `switch` expressions on sealed result records.
- **Scope:** Single offering (`CS-301-FALL`, capacity `2`, prerequisites `CS-101`, `CS-201`), in-memory state only. No UI, database, catalog, payments, auth, or configurable policy engine.

### Key Links
- [DESIGN.md](DESIGN.md) — Approved technical design specification, formal invariants, Skip-and-Retain policy, concurrency model, and limitations.
- [OfferingEnrollmentService.java](src/main/java/com/enrollment/service/OfferingEnrollmentService.java) — Core enrollment, drop, and FIFO promotion logic.
- [OfferingController.java](src/main/java/com/enrollment/web/OfferingController.java) — Thin HTTP adapter with exhaustive sealed-result mapping.
- [OfferingConfig.java](src/main/java/com/enrollment/web/OfferingConfig.java) — Runtime offering configuration and seeded sample learners.

---

## 2. Prerequisites

- **Java 21** (OpenJDK 21 LTS)
- **Maven Wrapper (`./mvnw`)** — included in the repository (no global Maven installation required)
- `curl` — optional, for running the walkthrough below

> **Environment note:** Verify `java -version` reports `21`. If your system default is an older JDK, export `JAVA_HOME` to your JDK 21 installation before running `./mvnw`:
> ```bash
> export JAVA_HOME=/path/to/jdk-21
> ```

---

## 3. Build & Run Commands

Compile main and test sources:
```bash
./mvnw -B test-compile
```

Run the full automated test suite (38 tests: unit, concurrency, `MockMvc` slice, and seeded runtime integration):
```bash
./mvnw -B test
```

Start the HTTP server (listens on `http://localhost:8080` by default):
```bash
./mvnw spring-boot:run
```

*State is strictly in-memory and resets on every server restart.*

---

## 4. API Quick Reference & Seeded Learners

### Endpoints

| Method & Path | Request Body | Outcome | HTTP Status | Key Response Fields |
| :--- | :--- | :--- | :---: | :--- |
| `GET /api/offering` | *(none)* | Snapshot | `200 OK` | `offeringId`, `capacity`, `enrolledCount`, `availableSeats`, `requiredPrerequisites`, `enrolledLearnerIds`, `waitlistLearnerIds` |
| `POST /api/offering/enroll` | `{"learnerId":"L-101"}` | `ENROLLED` | `200 OK` | `outcome`, `learnerId`, `enrolledCount`, `capacity` |
| `POST /api/offering/enroll` | `{"learnerId":"L-103"}` | `WAITLISTED` | `200 OK` | `outcome`, `learnerId`, `waitlistPosition` |
| `POST /api/offering/enroll` | missing / `{}` / blank / malformed JSON | `INVALID_REQUEST` | `400 Bad Request` | `outcome`, `message` |
| `POST /api/offering/enroll` | unknown ID | `LEARNER_NOT_FOUND` | `404 Not Found` | `outcome`, `learnerId` |
| `POST /api/offering/enroll` | already enrolled | `ALREADY_ENROLLED` | `409 Conflict` | `outcome`, `learnerId` |
| `POST /api/offering/enroll` | already waitlisted | `ALREADY_WAITLISTED` | `409 Conflict` | `outcome`, `learnerId`, `waitlistPosition` |
| `POST /api/offering/enroll` | missing prerequisites | `PREREQUISITE_NOT_MET` | `422 Unprocessable Entity` | `outcome`, `learnerId`, `missingPrerequisites` |
| `POST /api/offering/drop` | `{"learnerId":"L-101"}` | `DROPPED_FROM_COURSE` | `200 OK` | `outcome`, `learnerId`, `promotedLearnerId` (`null` if none) |
| `POST /api/offering/drop` | `{"learnerId":"L-104"}` | `DROPPED_FROM_WAITLIST` | `200 OK` | `outcome`, `learnerId` |
| `POST /api/offering/drop` | missing / `{}` / blank / malformed JSON | `INVALID_REQUEST` | `400 Bad Request` | `outcome`, `message` |
| `POST /api/offering/drop` | unknown ID | `LEARNER_NOT_FOUND` | `404 Not Found` | `outcome`, `learnerId` |
| `POST /api/offering/drop` | known ID, not active / repeated drop | `NOT_ACTIVE` | `409 Conflict` | `outcome`, `learnerId` |

*Learner IDs are trimmed and case-sensitive (`" L-101 "` → `"L-101"`, `"l-101"` ≠ `"L-101"`).*

### Pre-Seeded Runtime Learners (`CS-301-FALL`, capacity `2`, prerequisites `CS-101`, `CS-201`)

Pre-seeding is an intentional prototype fallback so prerequisite evaluation stays server-authoritative and testable via `curl` without adding out-of-scope learner CRUD endpoints (see [DESIGN.md §2](DESIGN.md#pre-seeded-runtime-learners-cs-301-fall)). Automated unit and concurrency tests create fresh isolated repositories.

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

---

## 5. Copy-Pasteable `curl` Walkthrough

Run these commands sequentially against a freshly started server (`./mvnw spring-boot:run`). Each step shows the expected HTTP status and outcome.

```bash
# 1. Initial snapshot -> 200 OK (enrolledCount: 0, availableSeats: 2)
curl -i http://localhost:8080/api/offering

# 2. Fill seat 1 of 2 -> 200 OK (ENROLLED, enrolledCount: 1)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-101"}'

# 3. Fill seat 2 of 2 -> 200 OK (ENROLLED, enrolledCount: 2)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-102"}'

# 4. Offering full; join FIFO waitlist -> 200 OK (WAITLISTED, waitlistPosition: 1)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-103"}'

# 5. Join FIFO waitlist behind L-103 -> 200 OK (WAITLISTED, waitlistPosition: 2)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-104"}'

# 6. Duplicate enroll (already enrolled) -> 409 Conflict (ALREADY_ENROLLED)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-101"}'

# 7. Duplicate enroll (already waitlisted) -> 409 Conflict (ALREADY_WAITLISTED, waitlistPosition: 1)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-103"}'

# 8. Missing prerequisite -> 422 Unprocessable Entity (PREREQUISITE_NOT_MET, ["CS-201"])
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-108"}'

# 9. Unknown learner -> 404 Not Found (LEARNER_NOT_FOUND)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-999"}'

# 10. Invalid / empty / malformed requests -> 400 Bad Request (INVALID_REQUEST)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{}'

curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{malformed'

# 11. Drop waitlisted learner (no promotion) -> 200 OK (DROPPED_FROM_WAITLIST)
curl -i -X POST http://localhost:8080/api/offering/drop \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-104"}'

# 12. Enroll L-105 onto waitlist -> 200 OK (WAITLISTED, waitlistPosition: 2)
curl -i -X POST http://localhost:8080/api/offering/enroll \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-105"}'

# 13. Drop enrolled learner; promotes L-103 -> 200 OK (DROPPED_FROM_COURSE, promotedLearnerId: "L-103")
curl -i -X POST http://localhost:8080/api/offering/drop \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-101"}'

# 14. Repeated drop -> 409 Conflict (NOT_ACTIVE)
curl -i -X POST http://localhost:8080/api/offering/drop \
  -H "Content-Type: application/json" \
  -d '{"learnerId":"L-101"}'

# 15. Final snapshot -> 200 OK (enrolled: ["L-102","L-103"], waitlist: ["L-105"])
curl -i http://localhost:8080/api/offering
```
