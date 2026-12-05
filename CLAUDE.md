# Bank Card Management API

## Overview
A REST backend for bank cards: admins issue and manage cards and users, cardholders view their cards, transfer money between them and ask to block one (a hiring assignment; the assignment and its starter repository are the only sources of requirements).
The approved design is `docs/design.md`. Read the relevant section before changing behavior. It is referenced, not imported, because of its size.
How to run, call and develop the service is in `README.md`; keep it true when a command, an endpoint or an output it shows changes. Its walkthrough is executed by CI (design §9.5).
Approach: Domain-Driven Design, kept pragmatic inside the starter's packages. See "Domain modeling".
Stack: Java 21, Spring Boot 4.1, PostgreSQL 18, Docker Compose. Each exact version lives in one file only: `pom.xml`, `.mvn/wrapper/maven-wrapper.properties` (Maven itself; the Enforcer's `requireMavenVersion` repeats it as a floor), the `Dockerfile`, `docker-compose.yml`, `.github/workflows/ci.yml` or `.pre-commit-config.yaml`. Never repeat a version anywhere else, including here and in plans. The one exception is gitleaks: a pre-commit hook, which Dependabot updates, and the image of CI's history scan, which it cannot; a bump of one updates the other by hand.
- HTTP: Spring Web MVC. JSON: the Jackson 3 of Spring Boot 4, every behavior configured explicitly (design §4.1).
- Security: Spring Security with the OAuth2 Resource Server (Nimbus) for JWT, HS256 (design §5.2).
- Persistence: Spring Data JPA on Hibernate 7, the PostgreSQL driver in `compile` scope; Liquibase YAML changelogs in `src/main/resources/db/migration`.
- Mapping: mappers written by hand in `dto`; each builds a response record through its canonical constructor, so a component left unset does not compile (design #165). No Lombok: the Enforcer bans it.
- Nullness: JSpecify annotations, checked by NullAway under Error Prone.
- API documentation: springdoc-openapi; `docs/openapi.yaml` is generated and committed (design §8).
- Tests: JUnit Jupiter 6, AssertJ, Mockito only in service and controller slice tests, Testcontainers for PostgreSQL, ArchUnit's core artifact.
- Logging: SLF4J with Spring Boot's structured logging, Elastic Common Schema outside the `dev` profile.

## Commands
- `docker compose up --build --wait` (or `make run`, which first checks for Compose 2.24): the full stack, as a reviewer runs it, on `localhost:8080` and `localhost:5432`. `APP_PORT` and `DB_PORT`, set in the shell or in `.env`, move the host ports; the walkthrough and `make smoke` read `APP_PORT` from the shell only. `make down` stops the stack and deletes the database volume.
- `make verify` (`./mvnw verify`): formatting, compilation with Error Prone and NullAway, unit and integration tests, ArchUnit, SpotBugs with FindSecBugs, coverage thresholds. Integration tests need Docker running.
- `./mvnw test`: unit tests only, without Docker.
- One test: `./mvnw test -Dtest='CardTest#closeFailsWhenTheBalanceIsNotZero'`; one integration test: `./mvnw verify -Dit.test='CardIssueIT' -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true`, since the coverage thresholds fail on a subset of the tests.
- `make requirement R=R11`: every test of one requirement (design §12).
- `make smoke`: the composed stack, the README's walkthrough, the tests tagged `smoke`, and a graceful stop with exit code 143, as a Compose project of its own; it starts and ends by removing that stack and its data, and never touches the stack of `make run`.
- `make fmt`: Spotless apply. `make openapi`: regenerates `docs/openapi.yaml`. `make mutation`: PIT on `entity`, a report.
- `pre-commit install --hook-type pre-commit --hook-type commit-msg` once per clone: every commit then runs `.pre-commit-config.yaml` (basic checks, gitleaks, hadolint, Conventional Commits, `spotless:check`).

## Architecture
The code lives in the starter's packages under `com.example.bankcards`; each package has one role (design §3.1):
- `entity`: the domain model. Aggregates, value objects, `FundsTransfer`, the domain error and its codes, converters that need nothing but their type. JDK, `jakarta.persistence`, `org.hibernate.annotations` and JSpecify only; no Spring; never reads the clock.
- `service`: application services, one public method per use case and per transaction. Takes typed identifiers and value objects, returns aggregates, read models (`CardView`) or pages of them. No HTTP types; no try/catch; no `@Service` calls another.
- `repository`: Spring Data repositories, locking queries, the native queries of `card_number_hashes`, the Hibernate types of the typed identifiers, the encrypting converter of the card number.
- `controller`: REST controllers. Validate, convert `UUID`s and amounts to domain types, call one service method (at login, the login component of `security`; at the own password change, after the throttle's reservation), map the result. Never a repository; no domain type in a signature.
- `dto`: request and response records, `Valid<Value>` constraints, mappers written by hand.
- `security`: the filter chain, tokens, the per-request load of the user, the login, the factory of the password encoder, the throttle, the request-context filter after authentication, and the request-context, access-log and request-size filters before the chain, registered by `config`.
- `exception`: the `@RestControllerAdvice`, the `ErrorController` for `/error`, the constraint translator (the only class that imports `org.postgresql`).
- `util`: the AES-GCM cipher, the HMAC hash and the UUID version 7 generator. JDK only.
- `config`: the composition root. Only here `@Value` and `@ConfigurationProperties`; nothing depends on `config`.

Dependencies point toward `entity`. No cycles. ArchUnit checks every rule of design §3.4; a rule arrives with the phase that brings its classes, and is never disabled with `allowEmptyShould` (design §11.1).

## Domain modeling
- Use the ubiquitous language of design §2.1 in code, tests and the API: cardholder, issue, close, suspend, block request, decision. The framework's words (`enabled`, `principal`, `authority`) stay in adapters.
- Four aggregates: `User`, `Card`, `Transfer`, `CardBlockRequest`; one domain service, `FundsTransfer`. Aggregates refer to each other by typed identifier only.
- An aggregate whose rules decide whether another may exist creates it: `User.issueCard`, `Card.requestBlock`. The created aggregate's factory is package-private.
- Every value object is a `record` that validates itself and never accepts `null`. One type per identifier and per event time (`IssuedAt`, `ClosedAt`, ...).
- A write-once field has exactly one writer. No setters. A constructor calls only private, final or static methods (`this-escape`, design §9.1).
- Check, then change: a domain operation runs every check before its first change.
- A domain error is the one final `DomainException`, a `RuntimeException`, built only from a value of the enumeration of domain codes, which holds the stable code and the category. An error no client can cause is a defect, `IllegalArgumentException` or `IllegalStateException` (design §2.7, §4.4).
- The application service reads the clock once per use case: `now = clock.instant()`, `today` derived from that same instant.

## Principles
- Simple over clever: no abstraction without a real second use.
- Make invalid states unrepresentable: value objects, sealed types, `Decision` whole or absent.
- Fail explicitly. Never swallow an exception; never catch inside `@Transactional`.
- Comments explain why, not what, and stand on their own. They never cite the design or this file. They may cite an external, immutable source, such as RFC 9457 or a library issue. Messages shown at runtime cite nothing.
- Fix an Error Prone, NullAway or SpotBugs finding at its cause. A suppression names its reason; a SpotBugs suppression goes into `spotbugs-exclude.xml` with its reason (design §9.1).

## Conventions
- Files: a YAML file the project names ends in `.yaml`; a name the starter, a tool or GitHub fixes keeps its form (`application.yml`, `docker-compose.yml`, `.github/…/*.yml`). An image is named by its full version tag and its digest.
- Names: an acronym is written as a word (`Dto`, `Jwt`, `UserId`). `dto` classes are `<Action>Request`, `<Resource>Response`, `<Resource>Mapper` or `Valid<Value>` with its validator.
- Errors: mapping to HTTP lives only in `exception`. A `detail` is written from the `code`, never from an exception's message (design §7.2).
- Logging: a database error and a 500 are logged once, at the error boundary; a 4xx logs its code at `DEBUG`. Audit events go to the `audit` logger (design §7.3). Never log a password, a token, a card number, a key or a body.
- Money: `Money`, `BigDecimal` with scale 2; a decimal string in the API, `numeric(19,2)` in the database.
- Time: only the `Clock` bean. ArchUnit bans every `now()`, `Clock.system…()`, the default zone, `Date` and `Calendar`.
- Configuration: a new setting goes into a `@ConfigurationProperties` record in `config` with its validation. A non-secret gets its default in `application.yml`; a secret gets no default there and a `dev-only-…` value in `.env.example` (the database password is the one exception, a default in `docker-compose.yml`), all in the same change (design §7.1, §9.3).

## API
- REST + JSON under `/api/v1`: `/auth` public, `/me` the caller, `/admin` the bank employee. Errors are RFC 9457 problem+json with a stable `code` and the `requestId`.
- A value that is set is a `PUT`; a lifecycle transition is a `POST` to an action sub-path; closing a card is a `DELETE` (design §4.1).
- Issuing a card and executing a transfer require `Idempotency-Key`.
- A new error code gets a row in design §4.4 and a test that provokes it in the same change; a test compares the table with the code base.
- An API change regenerates `docs/openapi.yaml` (`make openapi`) in the same commit.
- Don't change the public contract (paths, fields, status codes, codes) without updating the design first.

## Database
- Schema changes go only into new changesets. Never edit a changeset that has reached `main`; Liquibase checks its checksum.
- Every changeset has a rollback; an `sql` change carries an explicit `rollback` block. A test runs `updateTestingRollback`.
- Every constraint and index has an explicit name (`pk_`, `fk_`, `uq_`, `ck_`, `ix_`, design §6.1). A unique name is part of the API contract.
- Hibernate only validates the schema (`ddl-auto=validate`).

## Testing
- TDD: write the failing test first, then the code. A test proving a requirement carries `@Tag("R<n>")`.
- Domain: unit tests on real objects, no mocks, no Spring.
- Services: Mockito for repositories, only for the service's own decisions; assert outcomes, not calls.
- Controllers: `@WebMvcTest` slices with the security configuration imported.
- Integration tests (`*IT`): `@IntegrationTest`, one container and one context per run. No `@MockitoBean`, no per-test properties, no `@Transactional` on a test. Races on write skew go through the race gate (design §10.2).
- Every bug fix ships with a regression test that fails without the fix.
- Never delete, skip or weaken a failing test to make it pass. Fix the code or ask. No test sleeps or retries.

## Workflow
1. Unclear requirement → ask. Don't guess and build.
2. Follow the current phase's plan in `docs/superpowers/plans/`. Each phase starts with its plan as the first commit on its branch, and no code is written before the plan is approved. Propose any change outside the plan first.
3. Work in small steps, and run the single relevant test after each one.
4. Before saying "done", make sure `make verify` passes.
5. Summarize what changed and what is left.

- One branch per phase, named in design §11.2, from `main`. Each phase lands through one pull request, merged with a merge commit only when all CI jobs pass. Never squash. The pull request sets its phase to `delivered` in design §11.2.
- Commits follow Conventional Commits with a scope (`feat(card): …`), in English, like everything in the repository.
- An agent never commits or pushes. It proposes the commit message, in the convention above, and the author commits.
- A change to a decision updates `docs/design.md` and its decision log in the same commit; a reviewed section changes only with a row marked *Changed*.
- A change that adds a command or a convention updates this file in the same commit.

## Ask first / Don't
- Ask before:
  - adding a dependency the design does not list;
  - changing the API contract or a decision in the design;
  - editing CI, the `Dockerfile` or `docker-compose.yml` outside the plan.
- Don't commit `.env`, keys or credentials.
- Don't weaken an ArchUnit rule, an Enforcer rule or a coverage threshold to make a build pass.
- Don't refactor or reformat outside the task.

## Gotchas
- `spring-boot-starter-web` is deprecated in favor of `spring-boot-starter-webmvc`, and Liquibase runs only with `spring-boot-starter-liquibase`, which brings its auto-configuration; `liquibase-core` alone migrates nothing.
- Testcontainers 2 renamed its modules: `org.testcontainers:testcontainers-postgresql` and `testcontainers-junit-jupiter`.
- Testcontainers reads `name:tag@sha256:…` as a repository named `name:tag` and refuses it as a substitute for `name`; the test configuration drops the tag and keeps the digest.
- Jackson 3 moved databind to `tools.jackson.*`; its annotations stay in `com.fasterxml.jackson.annotation`.
- Jackson's `ALLOW_COERCION_OF_SCALARS` off still reads a JSON number or boolean into a `String` field, and a number into an enum as its position; a coercion config for `LogicalType.Textual` in `config` refuses the first, `EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS` the second (design §4.1).
- At `DEBUG`, Spring MVC's `HandlerMethod` and `ExceptionHandlerExceptionResolver` loggers write Jackson's message, which quotes the value it could not read (`Cannot coerce Integer value (987654321)`): a password sent as a number would reach the log. Never turn on `DEBUG` for `org.springframework.web` in a profile or a test.
- Jackson 3 sorts a class's properties alphabetically by default (record components keep their order); `application.yml` turns it off, and a test checks the order on a class, not a record.
- Spring 7's `ProblemDetail` leaves `type` out unless it is set; the error boundary sets `about:blank` itself.
- An exception that leaves a filter is logged again by Tomcat's `dispatcherServlet` logger, without the request id, and `ResponseEntityExceptionHandler` logs a rejected method at WARN; both are silenced, so an error is logged once, at the boundary.
- springdoc's versions do not follow Boot's minor lines: even a patch release can be built on a newer Boot minor. Before merging a springdoc update, read the Boot version its parent POM names; one built on a newer Boot minor waits for that Boot update.
- springdoc does not read JSpecify's `@Nullable`, a type-use annotation, on a response component: one that may be null gets a plain type and stays in `required`; `@Schema(types = {"string", "null"})` lists the null (design §8.2). On a component of a `@ParameterObject` it does read it, and lists `"null"` among a query parameter's types; `OpenApiConfiguration` removes it, since a query string carries no null.
- springdoc documents every `@RestController`, the `ErrorController` of `/error` too, as seven operations; that class carries `@Hidden`.
- springdoc logs a WARN at every start unless `springdoc.api-docs.enabled` and `springdoc.swagger-ui.enabled` are set explicitly; `application.yml` sets both, since the documentation is served in every profile (design §8.1).
- swagger-core's fluent setters (`description(…)`, `addProperty(…)`, …) return a raw `Schema`: a following call whose parameter is generic, such as `required(List<String>)`, `items(Schema<?>)` or `_enum(…)`, is an unchecked call, and assigning the result to a parameterized `Schema<…>` an unchecked conversion; `-Xlint:all -Werror` refuses both. Build schemas with the plain setters.
- ArchUnit bans `java.util.Date`: issue tokens through Spring Security's `JwtEncoder` and `JwtClaimsSet` (`Instant`), never Nimbus's own `JWTClaimsSet` (`Date`).
- `spring-boot-starter-oauth2-resource-server` is deprecated in Boot 4.1 in favor of `spring-boot-starter-security-oauth2-resource-server`, which brings the security starter.
- `NimbusJwtDecoder`'s default claim converter fills a missing `iat` with `exp` minus one second, so a check that `iat` is present passes on any token; `TokenCodecs` keeps a missing `iat` missing. `JwtTimestampValidator` accepts a token without `exp` or at its `exp`, and allows 60 seconds of skew, and `JwtTypeValidator.jwt()` accepts a token without `typ`; `setJwtValidator` replaces every default, so each check is listed.
- Spring Boot's structured formats merge the MDC and an event's key-values into one tree, and a name set by both fails the line with "Duplicate nested pairs": an event never sets a key the MDC holds.
- `archunit-junit5` is built for JUnit Platform 1.x; Spring Boot 4.1 brings JUnit 6. Use `com.tngtech.archunit:archunit` and call `rule.check(classes)` from Jupiter tests (design §9.1).
- An ArchUnit rule that finds no class fails (`failOnEmptyShould`). Add a rule with its first classes (design §11.1).
- Spring Framework 7 depends on `commons-logging` directly. Never ban it in the Enforcer.
- `-Xlint:all -Werror` on JDK 21 includes `this-escape` and `serial`: a JPA entity, never `final`, must not call an overridable method from a constructor, and every exception declares `serialVersionUID` and holds only fields of serializable types.
- PIT's JUnit plugin declares the JUnit Platform launcher `provided` and takes it from the project, so the launcher in `test` scope serves `make mutation` as well as the traceability test. Keep it even if the traceability test stops using it: without it only `make mutation` fails, which neither `verify` nor CI runs.
- Hibernate 7 applies no `AttributeConverter` to an `@Id`: an auto-applied one is skipped and the identifier falls back to a serialized `bytea`, and an explicit `@Convert` is refused. The typed identifiers are Hibernate `JavaType`s in `repository`, contributed through `META-INF/services/org.hibernate.boot.model.TypeContributor`; the `hibernate.type_contributors` property is deprecated for removal (design §2.8).
- A custom `JavaType`'s default `toString(T)` returns the value's own `toString()`, for a record `UserId[value=…]`; override it as the inverse of `fromString`.
- NullAway checks that every constructor sets the non-null fields; a JPA entity's no-argument constructor sets none, so `pom.xml` names `jakarta.persistence.Entity` in `ExternalInitAnnotations`.
- Under `ddl-auto=validate`, a `String` on a `char(n)` column needs `@JdbcTypeCode(Types.CHAR)`.
- `new BigDecimal(String)` reads any Unicode digit (`"١٠"` is 10), while a regex `\d` matches ASCII only: an amount from outside enters only through `Money.parse`, whose pattern is the guard.
- JaCoCo counts an enum's constants as lines of its static initializer: an enum no test loads pulls `entity` below its threshold, so an enum arrives with the first behavior that uses it.
- ArchUnit's `onlyBeCalled()` sees calls only, not a constructor or method reference such as `IssuedAt::new`; a rule over who makes a type reads `getAccessesToSelf()`. A field initializer compiles into every constructor, the JPA one included, so it counts as a writer.
- BCrypt reads 72 bytes: `encode` throws above them, and `matches` compares only the first 72. It turns a password into bytes with `String.getBytes(UTF_8)`, which writes a lone surrogate as `?`, so two different passwords would share one hash. Every password goes through `Password`, at login too: NFKC, at least 15 code points, at most 72 bytes in UTF-8, well-formed UTF-16 (design §4.1).
- `DaoAuthenticationProvider` refuses a disabled user in its pre-authentication checks, before the password, but by default still checks the password after that refusal (`alwaysPerformAdditionalChecksOnUser`), so only the answer differs. The status check belongs in the post-authentication checks (design §5.1).
- `PasswordEncoderFactories.createDelegatingPasswordEncoder()` fixes the BCrypt cost at 10; assemble `DelegatingPasswordEncoder` by hand (design §5.1).
- Without a `JwtDecoder`, Spring Boot creates an in-memory user and logs its generated password; exclude `UserDetailsServiceAutoConfiguration` (design §11.2).
- The `HttpSecurity` bean that Spring Security provides turns logout on: unless the chain disables it, `/logout` answers anyone with a redirect, by `POST` and, with CSRF protection off, by `GET`, `PUT` and `DELETE` too.
- Three readers of a request body run outside Spring MVC, where no advice answers a body over the limit: Spring's `FormContentFilter` reads a form sent by `PUT`, `PATCH` or `DELETE` before the security chain; Tomcat parses a multipart body through its own stream, past any wrapper, for every request that reaches `DispatcherServlet`, health included; and Tomcat parses a posted form the same way whenever something asks for a parameter, as `DispatcherServlet` does when it logs at `DEBUG`. The size filter answers the first itself; `application.yml` turns multipart off, since the API takes no upload, and sets Tomcat's form limit to 16 KB (design §4.1).
- Spring Boot 4 enables the liveness and readiness probes by default: the health body gains `groups`, and each group gets a path of its own. `application.yml` turns them off, so health shows only `status`.
- pgjdbc's root package `org.postgresql` carries a Checker Framework `@DefaultQualifier`, and the driver brings `checker-qual` only at runtime: main code that names a type of that package itself (`PGProperty`, `PGConnection`), or writes a fully qualified `org.postgresql…` name in an expression, makes javac warn "unknown enum constant …TypeUseLocation", which `-Werror` fails. The constraint translator imports only `org.postgresql.util` (`PSQLException`, `ServerErrorMessage`, `PSQLState`), which compiles cleanly.
- Hibernate parses constraint names from English message text. Read `PSQLException.getServerErrorMessage().getConstraint()` instead (design §4.4).
- Hibernate 7.4 reports a lock timeout or a deadlock as one of several subclasses depending on the transaction's state. Handle `ConcurrencyFailureException`, never one subclass (design §6.4).
- Hibernate renders `PESSIMISTIC_WRITE` on PostgreSQL as `FOR NO KEY UPDATE`.
- PgJDBC puts PostgreSQL's `DETAIL`, with row values, into exception messages unless `logServerErrorDetail=false`; Hibernate's `SqlExceptionHelper` logs them again (design §7.2).
- `/swagger-ui/**` does not match `/swagger-ui.html`, nor `/v3/api-docs/**` match `/v3/api-docs.yaml`. List each documentation path (design §5.3).
- On a detected cloud platform (Kubernetes, Cloud Foundry, …) Spring Boot trusts `X-Forwarded-For` unless `server.forward-headers-strategy` is set; it is `none` here, so the client address stays the socket's (design §5.6).
- Compose interpolates `${…}` from the shell and `.env`, never from an `env_file`; `env_file` with `required: false` needs Compose 2.24 (design §7.1, §9.3).
- Docker sends `SIGKILL` 10 seconds after `SIGTERM` by default; `stop_grace_period: 30s` covers the 20-second shutdown phase. A JVM stopped cleanly by `SIGTERM` exits with 143, not 0 (design §7.4).
- Never create `compose.override.yaml`: Compose merges it automatically and would change a reviewer's `docker compose up`.
- gitleaks's `generic-api-key` rule flags a quoted value of some length and entropy, a UUID too, assigned to a name with `key`, `token`, `secret`, `password`, `credential`, `auth` or `api`: name a test constant otherwise. A finding stays in the history CI scans; only its fingerprint in `.gitleaksignore` lifts it, never a general exclusion (design §7.1).
- gitleaks in Docker under a user other than the checkout's owner scans nothing and passes: git refuses the repository as dubious ownership. CI runs it with `--user "$(id -u):$(id -g)"`.
- Dependabot updates no image in a workflow (`docker run`, `docker://`); actionlint's and gitleaks's images in `ci.yml` are updated by hand (design §9.6).
- The actionlint release that `ci.yml` pins does not know the `ubuntu-26.04` label; `.github/actionlint.yaml` declares it until a release does.
- zizmor audits `.github/dependabot.yml` as well as the workflow: an ecosystem without a `cooldown` of at least seven days is a finding, and `lint` fails on it.
- `pre-commit autoupdate --freeze` takes the newest tag on a hook's default branch and misses a newer one cut on a side branch, as gitleaks's latest release is; pin such a tag's commit by hand.
- A local rebuild takes the runtime stage's `apk upgrade` layer from the cache, so a local image keeps the Alpine packages of its first build until the base image changes, while CI builds without a cache; rebuild with `docker compose build --no-cache app` before scanning an image locally.
- CodeQL's default setup and a CodeQL workflow cannot run side by side; this repository uses the default setup (design §9.6).
- In tests, PostgreSQL's `deadlock_timeout` must stay under the test `lock_timeout`, or the deadlock test meets a lock timeout instead (design §10.2).
