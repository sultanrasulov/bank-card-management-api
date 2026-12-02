# Phase 1: Walking Skeleton — Implementation Plan

> **Execution:** one task at a time, in order. Each task is reviewed and committed by the author before the next one starts (CLAUDE.md, Workflow). Checkboxes (`- [ ]`) mark the "Done when" results.

- **Status:** approved. It becomes historical when phase 1 merges. From then on the code and `docs/design.md` are the source of truth.
- **Spec:** `docs/design.md`.
- **Branch:** `feature/walking-skeleton`.
- **First commit:** `docs(plan): add the walking skeleton plan`. A decision goes into the design before any code depends on it, so this commit also carries the design changes the plan relies on, each a row marked *Changed*:
  - #128: the starter's files are not imported; R24 and its file test move to phase 1 (§11.2, §11.3, §12);
  - #129: a Phase column in the table of error codes, and the check that grows with it (§4.4);
  - #130: a URL the firewall rejects answers `request.malformed` (§4.4);
  - #131: the code of a response rendered for `/error` follows its status (§4.4);
  - #132: the class implementing Spring Boot's `ErrorController` is exempt from the controller naming rule (§3.4);
  - #133: the package-dependency rule treats an empty package as an optional layer (§11.1);
  - #134: host ports from `APP_PORT` and `DB_PORT`, a Compose version check, an LF check in `lint` (§9.3, §9.4, §9.6);
  - #135: a problem+json document carries an extension member only when it applies (§4.1, §4.4).

## What this plan is

This plan records intent:
- what each task must achieve;
- which rules apply, as references to the design rather than copies;
- what each task hands to the next one;
- when each task is done;
- the pitfalls already found and verified.

It contains no file contents, code, test code or version numbers. Those live only in the files themselves, and they are reviewed there, task by task.

## Goal

A thin end-to-end path through every layer, with no business endpoint yet (design §11.2). From a clean clone, `docker compose up --build --wait` starts PostgreSQL and the service, and then:
- `/actuator/health` answers 200 and Swagger UI opens;
- every other path answers 401 as problem+json, with its `requestId`;
- all four CI jobs are green.

Requirements delivered: R15 (first codes), R17, R18, R19, R20, R21, R23, R24.

## Global rules

- **Order:** bottom up. Each layer is tested before the next one depends on it.
- **TDD:** every behavior in "Done when" is covered by a test that was seen to fail before the code existed, and a test that proves a requirement carries its tag (design §12). A configuration-only task is verified by the commands in its "Done when".
- **Commits:** one commit per task, in Conventional Commits with a scope, in English; each one passes `make verify` from Task 1 on. The agent proposes the message; the author commits.
- **Versions:** when a task adds a dependency, an image or an action, take the latest stable release and check that it works with the rest: springdoc with the Spring Boot minor, Error Prone and google-java-format with JDK 21. Each exact version lives in one file only (CLAUDE.md).
- **Dependencies:** only those the design lists, each added by the task that first uses it.
- **Settings:** each arrives with its consumer (CLAUDE.md, Conventions). In phase 1 these are the business time zone and the `Clock`, on which the startup checks and the test clock are built, and the database password and session settings.
- **ArchUnit:** a rule arrives with the classes it checks, never through `allowEmptyShould`; the package-dependency rule applies from Task 1 through optional layers (#133).
- **Error codes:** a code's provoking test arrives in the phase its row of design §4.4 names; the catalog may hold a code earlier, as the defaults of #131 do (#129).

## Review focus

These failure modes are implied by the spec but not named in it. Each is covered by the task in brackets.

1. A body of exactly 16 KB passes, one byte more is 413; a chunked body is cut at the limit, never read whole (Task 7).
2. A path with an encoded line break (`%0a`) answers 400 `request.malformed`, not 500, and its log line stays one line (Tasks 5 and 7).
3. When several settings are missing or wrong, the start fails once with a report of all of them, not one per attempt: every development value in one refusal, every invalid `bank.*` setting in one validation failure (Task 3).
4. An incoming `X-Request-Id`, even with a line break or 10 KB long, reaches neither the response nor the log (Task 5).
5. An error document holds no member whose value is `null`: a 401 or a 500 has no `"errors": null` (Task 6).

Also covered: a taken host port and an old Compose (Task 9), a CRLF checkout (Task 11), a slow first pull or build: Compose's `--wait` starts timing only once the containers run, and the health checks' start period and retries bound that wait, so no `--wait-timeout` is set (Tasks 9 and 10). A `SIGTERM` in the middle of a request cannot be held in phase 1, since no request of the image can be made to wait; the exit code of a clean stop is checked in Tasks 9 and 10, and the held request belongs to phase 5, whose transfers wait on row locks.

---

### Task 1: Build and its quality gates
Commit: `chore(build): scaffold the build with its quality gates`

**Goal:** an application that does nothing yet, built with every gate of design §9.1 from the first commit, while the code base is empty and the gates cost nothing.

**Scope:** the Maven Wrapper, `pom.xml`, `.mvn/jvm.config`, `spotbugs-exclude.xml`, `.gitignore`, `.gitattributes`, `.editorconfig`, the `Makefile` (`verify`, `fmt`), the application class in `com.example.bankcards`, a `package-info.java` with `@NullMarked` in every package that has classes, `ArchitectureTest` and the file test of R24 in the test root.

**Rules:**
- design §9.1 in full: the Spring Boot parent; the Enforcer rules of its table; Error Prone with NullAway in JSpecify mode on `@NullMarked` packages; `-Xlint:all,-processing -Werror`; Spotless with google-java-format; SpotBugs with FindSecBugs on `SECURITY` at the fixed level, with `spotbugs-exclude.xml` naming `SPRING_ENDPOINT` and `CRLF_INJECTION_LOGS` with their reasons; Surefire for `*Test` and Failsafe for `*IT`, both excluding the tag `smoke`; the three JaCoCo rules of §10.4; `project.build.outputTimestamp`;
- `.gitattributes` as design §9.5 gives it;
- the ArchUnit rules of §3.4 whose classes exist: every class in the root package or a starter package, the root holding only the application class (R24); the package dependencies of §3.1 with optional layers (#133); `@Value` and `@ConfigurationProperties` only in `config`; `@Transactional` only in `service`; the time rule; the general coding rules on standard streams, `java.util.logging` and generic exceptions. The rule against cycles checks slices of sub-packages, and the rule against field injection checks fields; the application class gives neither, so both arrive in Task 3 with the first classes of `config` (§11.1);
- the file test: the tree holds no `README_*.md` (R24, #128).

**Provides:** `make verify`, `make fmt`; `ArchitectureTest`, to which each later task adds the rules its classes bring; the property `test.excludedGroups`, which `make smoke` clears (Task 10).

**Done when:**
- [ ] `make verify` passes.
- [ ] Each deliberate, uncommitted violation fails the build with a message that names it: a Lombok dependency, `Instant.now()` outside `config`, a possible `null` dereference, `@Value` outside `config`, a javac warning.
- [ ] It is known whether `dependencyConvergence` passes quietly under the parent; if it does not, `requireUpperBoundDeps` takes its place and the design records it (§11.3).

**Known pitfalls (verified):**
- Spring Framework 7 depends on `commons-logging` directly: never ban it.
- ArchUnit is the core artifact `com.tngtech.archunit:archunit`, run from Jupiter tests; `archunit-junit5` is built for JUnit Platform 1.x.
- Error Prone and NullAway sit on `annotationProcessorPaths`, with `-XDcompilePolicy=simple` and `--should-stop=ifError=FLOW`.
- On JDK 21 both Error Prone and google-java-format, which Spotless runs in the build's JVM, need the `--add-exports` flags of `jdk.compiler` in `.mvn/jvm.config`.
- `-Xlint:all` includes `this-escape`: a constructor calls only private, final or static methods.

---

### Task 2: Requirements traceability
Commit: `test(build): add the requirements traceability test`

**Goal:** from now on, every requirement tag is checked the moment it appears.

**Scope:** `TraceabilityTest` in the test root; the `make requirement` target.

**Rules:**
- design §12 in full: the tests found through the JUnit Platform launcher, their tags from `TestIdentifier.getTags()`; §1.1, the State column of §11.2 and the table of evidence outside tests read from `docs/design.md`; all five conditions of failure;
- `make requirement R=<n>` runs `./mvnw clean verify -Dgroups=<n> -Djacoco.skip=true`, sums `tests` minus `skipped` over both report directories, and fails on zero with a pointer to `make smoke`.

**Provides:** the check every later tag is held to; `make requirement`.

**Done when:**
- [ ] The test is green: phase 0 is the only delivered phase, and R25 has its row outside tests.
- [ ] A tag with a number §1.1 lacks fails it, and so does a delivered phase whose requirement has no evidence.
- [ ] `make requirement R=R24` runs the tests of R24; `make requirement R=R99` fails with its pointer.

---

### Task 3: Configuration and time
Commit: `feat(config): bind settings and refuse development secrets`

**Goal:** the service starts only on valid settings, and never on a published development secret outside `dev`.

**Scope:** `application.yml` with its base settings: only health exposed, without details; graceful shutdown with a 20-second phase. In `config`: the `bank.time-zone` setting with its default; a `Clock` bean in UTC that ticks in microseconds; the type that hides a secret's value; the check that refuses a `dev-only-…` secret outside the `dev` profile.

**Rules:**
- design §7.1 and #56;
- the check is general: it covers every secret the table of §7.1 lists as it arrives, starting with the database password in Task 4;
- the ArchUnit rules against cycles between packages and against field injection, which the first classes of `config` give something to check (Task 1).

**Provides:** the `Clock` bean every later task reads time from; the secret type and the check, to which each later secret is added.

**Done when:**
- [ ] Tests on `ApplicationContextRunner`: a `dev-only-…` secret stops the start without a profile and passes in `dev`; an unknown time zone stops the start; several wrong settings are reported in one failure.
- [ ] The secret type's `toString()` shows no part of its value.
- [ ] A deliberate, uncommitted field injection fails the build with a message that names it.

**Known pitfalls (verified):**
- The binder stops at the first value it cannot convert, and each `@ConfigurationProperties` bean fails on its own; so `bank.*` binds into one root record, whose Bean Validation reports every violation in one failure, and a later setting joins it as a nested record with `@Valid`.
- The guard runs before any binding, so a development value is refused before an invalid setting is reported; each check reports all of its own findings at once.
- A record whose constructor is not public cannot be converted from a setting's text: `Secret` declares its canonical constructor `public`, and a test binds it.

---

### Task 4: PostgreSQL and Liquibase
Commit: `feat(db): connect PostgreSQL through Liquibase`

**Goal:** the service runs on PostgreSQL with a migrated, validated schema, and the integration tests run on the same database image as the stack.

**Scope:**
- the Spring Boot starters for data JPA and Liquibase, the PostgreSQL driver in `compile` scope, an empty master changelog in `src/main/resources/db/migration`;
- `docker-compose.yml` with the `postgres` service only: pinned by digest, `DB_PORT` (#134), its own variables, the YAML anchor of the database password, the health-check timings of §9.3;
- the driver's properties through Hikari: `lock_timeout`, `idle_in_transaction_session_timeout`, `logServerErrorDetail=false`; `SqlExceptionHelper` silenced; `open-in-view` off; `ddl-auto: validate`;
- the check of Task 3 covers the database password as it is; a test shows a `dev-only-…` database password refused outside `dev`;
- the test infrastructure: `@IntegrationTest`; one container per run, its image read from `docker-compose.yml`, started with `deadlock_timeout=100ms`; `lock_timeout` of one second in the test context; a mutable test clock; the extension that resets state after each test.

**Rules:** design §6.6, §7.1, §7.2, §9.3, §10.2.

**Provides:** `@IntegrationTest` and its single context; the test clock; the reset extension, to which later tasks add truncation, the bootstrap of the admin and the throttle.

**Done when:**
- [ ] An integration test finds the health of the database `UP` (R17).
- [ ] Liquibase's `updateTestingRollback` passes on an empty database (R18).
- [ ] The tests take their image from `docker-compose.yml`; it is written nowhere else.

**Known pitfalls (verified):**
- Liquibase migrates only with `spring-boot-starter-liquibase`; `liquibase-core` alone brings no auto-configuration.
- Testcontainers 2 renamed its modules: `testcontainers-postgresql`, `testcontainers-junit-jupiter`.
- Compose interpolates `${…}` from the shell and `.env`, never from an `env_file`.

---

### Task 5: Request context and its log line
Commit: `feat(api): add the request context and its log line`

**Goal:** every request has an id that ties its response, its error and its log lines together.

**Scope:** the request-context filter in `security`, registered by `config` through a `FilterRegistrationBean` before Spring Security's chain, for the `REQUEST` and `ERROR` dispatches; the MDC keys `http.request.id` and `client.address`; the `X-Request-Id` response header; one log line per request; Elastic Common Schema outside `dev`, plain text in `dev`.

**Rules:**
- design §7.2, §7.3, #90, #127. An incoming `X-Request-Id` is ignored. The log line holds the method, the path without its query, the status and the duration. On the `ERROR` dispatch the filter reuses the id kept as a request attribute;
- `@IntegrationTest` starts the service on a random port, and the tests call it through a real HTTP client (design §10.1): a path that the container or the firewall rejects behaves there as it does for a client.

**Provides:** the request id in the MDC and as a request attribute, which the error boundary of Task 6 reads.

**Done when:**
- [ ] Every response carries `X-Request-Id`, and the log holds one line for the request with its method, its path without the query, its status, its duration and that id.
- [ ] A hostile incoming `X-Request-Id` (a line break, 10 KB) appears in neither the response nor the log.
- [ ] A path with an encoded line break leaves one log line, not two.

---

### Task 6: Error boundary
Commit: `feat(api): add the problem+json error boundary`

**Goal:** every error, wherever it is raised, leaves as one problem+json document with a stable code and the request id.

**Scope:** the `@RestControllerAdvice` and the `ErrorController` in `exception`; the catalog of codes; the test that compares the catalog with the table of §4.4; the explicit Jackson settings for writing JSON (#76), since problem+json is the first JSON the service writes. The settings for reading JSON arrive in phase 3 with the first request body.

**Rules:**
- design §4.4: `type` `about:blank`, `title`, `status`, `detail`, `instance`, `code`, `requestId`;
- `detail` is written from the code, never from an exception's message (§7.2);
- a 4xx is logged at `DEBUG` with its code, a 500 at `ERROR` with its cause;
- the code of `/error` follows its status (#131);
- an extension member appears only when it applies (#135);
- the codes this phase provokes: `auth.unauthenticated`, `request.malformed`, `request.too_large`, `internal`; the catalog also holds the defaults of #131, whose tests arrive with their phases.

**Provides:** the catalog, which every later phase extends together with its rows in §4.4; the advice, to which the handlers of later codes are added.

**Done when:**
- [ ] A test filter that fails, part of the one test context, gives a 500 problem+json `internal` with one `requestId` in its body, its header and its log line, and without the exception's text (R15).
- [ ] A response rendered for `/error` with a 4xx status carries the code of that status: the test filter's `sendError(400)` gives `request.malformed`, a code of phase 1.
- [ ] No error document holds a member whose value is `null`.
- [ ] The catalog test is green: the rows of phase 1 match the codes the code base defines.

---

### Task 7: Security and request size
Commit: `feat(auth): deny by default and bound request bodies`

**Goal:** from the first image, everything but the public paths is denied, and no request body is read beyond its limit.

**Scope:** the filter chain in `security`; the entry point, the access-denied handler and the firewall's `RequestRejectedHandler`, all handing their exception to Spring MVC's `HandlerExceptionResolver`; the headers of §5.7; `UserDetailsServiceAutoConfiguration` excluded; the request-size filter in `security`, registered by `config` before the chain.

**Rules:**
- design §5.3: the public paths, `ERROR` dispatch permitted, everything else denied; sessions `STATELESS`, CSRF protection off (§5.2);
- a 401 keeps `WWW-Authenticate: Bearer` (#63);
- design §4.1 and #92: 16 KB, `Content-Length` checked at once, a chunked body cut by the wrapped stream.

**Done when (R15):**
- [ ] Without a token, a path outside the public ones answers 401 `auth.unauthenticated` with `WWW-Authenticate: Bearer`.
- [ ] A path with `%0a` answers 400 `request.malformed`.
- [ ] A `Content-Length` above 16 KB answers 413 `request.too_large`; exactly 16 KB passes.
- [ ] A unit test of the wrapped stream: a chunked body fails at 16 KB plus one byte.
- [ ] Health and the documentation paths are not refused: the check asserts only that none of them answers 401, since until Task 8 serves them a documentation path answers `request.not_found`, a code of phase 3. The response headers are those of §5.7.
- [ ] `/actuator/health` answers 200 without a token, and its body holds only `status`: no `components`, no `details`.
- [ ] The log holds no "Using generated security password".
- [ ] FindSecBugs's findings so far are fixed, or suppressed in `spotbugs-exclude.xml` with their reason (§11.3).

**Known pitfalls (verified):**
- Without a `JwtDecoder`, Spring Boot creates an in-memory user and logs its generated password.
- `/swagger-ui/**` does not match `/swagger-ui.html`, nor `/v3/api-docs/**` match `/v3/api-docs.yaml`: list each path.
- The advice answers every exception it has no handler for with 500 `internal`; `AuthenticationException`, `AccessDeniedException` and `RequestRejectedException` each get their own handler in `exception` (401 `auth.unauthenticated` with `WWW-Authenticate: Bearer`, 403 `auth.forbidden`, 400 `request.malformed`).
- Once every path but the public ones is denied, an anonymous request to an unknown path answers 401, not 404: the request-id test that expects a 404 error page changes, and the proof that an error page keeps the request's id passes to Task 6's test with a failing filter.

---

### Task 8: API documentation
Commit: `feat(api): publish the OpenAPI specification`

**Goal:** Swagger UI and `docs/openapi.yaml` from the first image, kept equal to what the service serves.

**Scope:** springdoc with the settings and customizers of design §8; the generated `docs/openapi.yaml`; the `make openapi` target.

**Rules:** design §8 in full: OpenAPI 3.1; sorted keys; the one server `/`; `bearerAuth`; the `Problem` schema, with `code` as `x-extensible-enum` from the catalog; line endings normalized before the comparison.

**Done when (R19):**
- [ ] The comparison test is green; on a difference it writes `target/openapi.yaml` and fails with the command that updates the file.
- [ ] The specification is OpenAPI 3.1, with the server `/`, `bearerAuth` and the `Problem` schema.
- [ ] Swagger UI opens without a token, and all five documentation paths answer 200.

**Known pitfalls (verified):**
- springdoc's versions do not follow Boot's minor lines, and a patch release can move to a newer Boot minor. Take the latest release whose parent POM names the Boot minor of `pom.xml`.

---

### Task 9: Image and stack
Commit: `chore(build): add the image and the composed stack`

**Goal:** the starter's Compose file runs the whole stack from a clean clone.

**Scope:**
- the `Dockerfile` and a `.dockerignore` that allows only what it names (§9.2);
- the `app` service in `docker-compose.yml`: `APP_PORT`, the health-check timings, `stop_grace_period`, the hardening of §9.3, the database password through the anchor;
- `.env.example`, present from this task although phase 1 has no secret of its own yet, since Compose requires the first `env_file` entry;
- `make run` with the Compose version check (#134), and `make down`.

**Done when:**
- [ ] `make run` brings the stack up from a clean clone, and `--wait` returns once both services are healthy.
- [ ] hadolint passes.
- [ ] The process runs as user `65532`.
- [ ] A Compose older than 2.24 gets a plain message.
- [ ] `docker compose stop app` ends the service with exit code 143.

**Known pitfalls (verified):**
- Docker sends `SIGKILL` 10 seconds after `SIGTERM` by default; `stop_grace_period: 30s` covers the 20-second shutdown phase.
- `ENTRYPOINT` in exec form, so `SIGTERM` reaches the JVM.
- Never create `compose.override.yaml`.
- Each base image is named by its full version tag next to its digest, without the Alpine release in the tag, as the database image is (#139): Dependabot keeps a tag's suffix, so an Alpine release in it would never move.

---

### Task 10: README and smoke run
Commit: `docs(readme): add the run guide and the smoke run`

**Goal:** a reader runs the service from the README, and CI runs the same commands.

**Scope:**
- `README.md` in English: the prerequisites of §9.5, the start, changing the host ports through the shell or `.env`, the walkthrough of phase 1 (health, Swagger UI, an example 401), stopping and resetting; the default database URL names `localhost:5432`, so a reader who changes `DB_PORT` and runs the service from an IDE sets `SPRING_DATASOURCE_URL` too;
- the script that extracts the walkthrough's `<!-- walkthrough -->` blocks and runs them with `set -euo pipefail`;
- the smoke test in the test root, tagged `smoke` and `R21`;
- the `make smoke` target.

**Rules:** design §9.4, §9.5.

**Done when:**
- [ ] `make smoke` starts the stack, runs the walkthrough and the smoke tests, stops the service with exit code 143, prints the logs on failure and ends with `docker compose down -v`.

**Known pitfalls (verified):**
- `excludedGroups` written in the plugin configuration is not overridden by `-DexcludedGroups=`: with `-Dgroups=smoke` no test runs and the build passes. The excluded tag therefore goes through the property `test.excludedGroups` (Task 1), which `make smoke` clears, and the smoke run sets `-DfailIfNoTests=true`, so a run that finds no smoke test fails.

---

### Task 11: CI and automation
Commit: `ci(repo): add the workflow, Dependabot and pre-commit`

**Goal:** every gate a reviewer could ask for runs on every pull request.

**Scope:** `.github/workflows/ci.yml` as design §9.6 gives it, with the LF check in `lint` (#134); `.github/dependabot.yml`; `.pre-commit-config.yaml`.

**Done when:**
- [ ] actionlint and zizmor pass on the workflow.
- [ ] `pre-commit run --all-files` passes.
- [ ] After the push, `lint`, `test` and `smoke` are green, and on the pull request `dependency-review` too.

**Known pitfalls (verified):**
- CodeQL's default setup and a CodeQL workflow cannot run side by side; the workflow has no CodeQL job.
- Spring Boot 4.2 is released, while the design builds on 4.1.x (§9.1): a grouped minor update of the Maven ecosystem would carry the parent to 4.2 with everything else. `dependabot.yml` ignores the parent's minor updates, as it ignores PostgreSQL majors, so moving to the next Boot minor stays one decision; a row marked *Changed* for #117 records it, and corrects the reason of #3, which calls 4.1 the current line and the one springdoc is built on.
- springdoc's versions do not follow Boot's minor lines: a springdoc patch release has moved to a newer Boot minor, so no update type in `ignore` keeps it on the parent's minor. springdoc is left out of the group (`exclude-patterns`) and arrives in a pull request of its own, which the CI jobs test and which waits when it is built on a newer Boot minor.

---

### Task 12: Close the phase
Commit: `docs(design): mark the walking skeleton delivered`

**Goal:** phase 1 is delivered, and the checks that follow the phases require its evidence.

**Scope:**
- design §11.2: phase 1 set to `delivered`; the traceability test now requires R15, R17 to R21, R23 and R24, and the catalog test the rows of phase 1;
- CLAUDE.md checked against the real commands, including the host ports;
- the pull request, merged with a merge commit once all CI jobs pass.

**The author's steps in GitHub:**
- CodeQL default setup;
- secret scanning with push protection;
- Dependabot alerts and automatic dependency submission;
- the ruleset on `main`, after the first CI run, since GitHub offers only checks that have already run as required ones.

**Done when:**
- [ ] `make verify` passes with phase 1 delivered.
- [ ] The pull request is green and merged with a merge commit.

---

## Carried to later phases

Found while building phase 1 and owned by a later plan, which takes each line over.

**Phase 2**
- Two invalid `bank.*` settings, the card keys among them, fail the start once with both named: the binder stops at the first conversion failure, so the report comes from Bean Validation and the guard (Task 3).

**Phase 3**
- The first endpoint that reads a body: a chunked body above 16 KB, sent end to end, answers 413 `request.too_large` (design §4.1, "both ways").
- Jackson's `StreamReadConstraints` (strings of 1 KB, nesting of 10) with the deep-nesting test (design §4.1); the settings for reading JSON arrive with the first body (Task 6).
- Login answers every `AuthenticationException` it raises, `BadCredentialsException` and the `DisabledException` of the post-authentication checks, with `auth.invalid_credentials`, one answer for the three failures of #71, tested together; the advice's own `AuthenticationException` handler would answer `auth.unauthenticated`. Whether that 401 carries a challenge is a design row: RFC 9110 §15.5.2 requires `WWW-Authenticate` on every 401.
- A design row decides whether a 401 for a presented but invalid token carries `WWW-Authenticate: Bearer error="invalid_token"` (RFC 6750 §3.1); today every 401 carries the bare challenge (#63).
- springdoc adds the advice's `@ExceptionHandler` responses to every operation unless `springdoc.override-with-generic-response` is off, while design §8.2 adds them by one rule in an `OperationCustomizer`.
- springdoc writes a response as `*/*` unless the controller declares what it produces or `springdoc.default-produces-media-type` is set; successes are `application/json`, errors `application/problem+json` (design §4.1).
- Login overrides the global `bearerAuth` requirement with an empty one (design §8.2), and `OpenApiIT` checks it.
- `make smoke` starts with `docker compose down -v`: the walkthrough registers a user, so a smoke stack left by an interrupted run would fail the next one, and `make smoke` removes the data at its end anyway.
- The README's run from an IDE also loads the secrets of `.env.example`.
