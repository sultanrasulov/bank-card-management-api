# Phase 3: Auth and Users — Implementation Plan

> **Execution:** one task at a time, in order. Each task is reviewed and committed by the author before the next one starts (CLAUDE.md, Workflow). Checkboxes (`- [ ]`) mark the "Done when" results.

- **Status:** approved. It becomes historical when phase 3 merges. From then on the code and `docs/design.md` are the source of truth.
- **Spec:** `docs/design.md`.
- **Branch:** `feature/auth-and-users`.
- **First commit:** `docs(plan): add the auth and users plan`. A decision goes into the design before any code depends on it. This commit therefore carries:
  - the plan;
  - the design rows below, each marked *Changed* with its sections;
  - the matching lines of `CLAUDE.md`:
    - the Mapping line of the stack;
    - the `controller`, `dto`, `security` and `util` lines of the architecture;
    - the gotcha on BCrypt's 72 bytes;
    - the removal of the gotcha on MapStruct's `@Generated`.

  The design rows:
  - **#157, challenges.** Every 401 carries `WWW-Authenticate: Bearer`, the failed login included (RFC 9110 §15.5.2). A presented token that is refused adds `error="invalid_token"`, with no `error_description` (RFC 6750 §3.1). Sections §4.4, §5.2.
  - **#158, public paths.** On the public paths of §5.3 the `Authorization` header is not read, so a stale token never answers 401 on login, health or the documentation. Section §5.3.
  - **#159, passwords as a value.**
    - A new value object `Password`, whose `toString()` hides the value.
    - `password.invalid` and `auth.wrong_current_password` become domain codes.
    - Services hash and match through Spring Security's `PasswordEncoder` interface.
    - The encoder is assembled by a factory in `security`, which `config` calls with the configured cost.
    - Sections §2.2, §2.7, §3.1, §4.4, §5.1.
  - **#160, identifiers.** The UUID version 7 generator lives in `util`. It takes the use case's `now` and draws its random bits from a `SecureRandom` (RFC 9562 §5.7). Sections §2.6, §3.1.
  - **#161, code phases.** `user.holds_cards` and `request.concurrent_modification` move from phase 4 to phase 3. Section §4.4.
  - **#162, strict JSON.** Reading JSON refuses duplicate property names, trailing tokens, and enum names in another case. Section §4.1.
  - **#163, audit.**
    - `login.succeeded` and `user.registered` join the audited events.
    - A use case's events are written after its commit.
    - Every field of an event is a key-value, which the JSON format writes as a field and the `dev` format prints.
    - An event never sets a key the MDC already holds. A login event, written before any authentication, sets the account's `user.id` itself.
    - Sections §7.2, §7.3.
  - **#164, field codes.** A field error takes its code from the name of the broken constraint, through one mapping in `exception`. A test checks that every constraint used in `dto` has a code. Section §4.4.
  - **#165, mapping.**
    - Mappers are written by hand in `dto`, and MapStruct is dropped.
    - The reason: MapStruct reads properties only through `getX()` and record components, while the aggregates expose `id()`. A prototype on MapStruct 1.6.3 fails with `Unmapped target properties: "id, name"`, and with explicit sources it fails with `Type "User" has no properties`.
    - A response record's canonical constructor gives the guarantee that `unmappedTargetPolicy = ERROR` gave.
    - Sections §2.5, §2.8, §3.1, §3.3, §3.4, §9.1, §10.3, §10.4, §11.3; rows #78 and #147.
  - **#166, keys.** The token signing key and the two card keys differ pairwise, as bytes. Section §7.1.
  - **#167, reactivation.** A token issued before a suspension works again after a reactivation, until it expires (at most 30 minutes). On a suspected theft the admin resets the password (#80). Section §5.2.
  - **#168, login and its throttle outside a service.**
    - Login lives in `security`. Its controller calls the login component, not a service, and that component reads the user by username.
    - A query method declared on a repository gets no transaction of its own, and `@Transactional` stays in `service`, so this read is one `SELECT` without a transaction.
    - The own password change keeps its one service call. Its controller first reserves the attempt through `AttemptThrottle`, after validation, so an invalid body costs no attempt. The service cannot reserve it, since `service` does not depend on `security`.
    - The per-request load reads by id through the inherited `findById`, in Spring Data's own read-only transaction.
    - Sections §3.1, §3.3.
  - **#169, status defaults.** 406 `request.not_acceptable`, 415 `request.unsupported_media_type` and 429 `auth.too_many_attempts` join the default codes of a status. The advice and the `ErrorController` share these defaults, and each of these statuses has exactly one code. Section §4.4.
  - **#170, throttle reservation.**
    - An attempt is counted when it starts, before the password is checked, in one atomic step per key, so parallel attempts cannot pass a limit together.
    - At login, a success resets its pair and gives back its reservation on the address.
    - At the own password change, every attempt stays counted.
    - Sections §4.4, §5.6.
  - **#171, password rule.**
    - A password is normalized to NFKC.
    - After normalization it holds at least 15 characters, counted as Unicode code points, and at most 72 bytes in UTF-8.
    - A string that is not well-formed UTF-16, such as one with a lone surrogate, is refused.
    - The reasons:
      - NIST SP 800-63B-4 requires 15 characters for a password used as a single factor, counts code points, and recommends NFKC;
      - Java's UTF-8 encoder, which Spring Security's BCrypt uses, turns a lone surrogate into `?`, so two different passwords would share one hash;
      - 72 bytes remain BCrypt's limit (#86).
    - Left out, each written into §1.4 with a trigger in §13:
      - comparing passwords with a list of common or compromised ones: the assignment does not ask for it. A local list would need no outbound request; an online check such as Have I Been Pwned would, which §5.8 rules out;
      - allowing the 64 characters NIST recommends: a password in Cyrillic holds at most 36 characters, since BCrypt reads 72 bytes. Lifting the limit needs a pre-hash before BCrypt, or Argon2id, which brings BouncyCastle.
    - Sections §1.4, §2.2, §4.1, §4.4, §5.1, §7.1, §13; rows #73 and #159.

## What this plan is

This plan records intent:
- what each task must achieve;
- which rules apply, as references to the design rather than copies;
- what each task hands to the next one;
- when each task is done;
- the pitfalls already verified, and those still to verify.

It contains no file contents, code, test code or version numbers. Those live only in the files themselves, and they are reviewed there, task by task.

## Goal

- A caller logs in and holds a short-lived token.
- On every request the token is checked against the user's current role, status and password time, and the caller reaches only the paths of their role.
- An admin registers, lists and changes users, and every user changes their own password.
- Attempts are throttled, and every security event is audited.

Requirements delivered: R4, R5, R7, R16 (passwords). R15 grows with the codes of phase 3.

## Global rules

- **Order: the riskiest bet first.**
  1. Tokens and the path rules.
  2. Login.
  3. The strict reading of bodies.
  4. The specification's rules.
  5. The throttle.
  6. The first service with the first admin endpoints.
  7. The list.
  8. The changes to users.
  9. The own password.
  10. The walkthrough.
  11. Closing the phase.

  Errors and settings arrive with the endpoint that first raises or reads them, never ahead of it.
- **TDD:** every behavior in "Done when" is covered by a test that was seen to fail first, and a test that proves a requirement carries its tag. A test that would pass without the feature it names proves nothing: when HTTP cannot tell the feature's answer from another refusal, the test goes one level down. A rule of the build is shown by a deliberate, uncommitted violation that fails it with a message naming it.
- **Commits:** one per task, in Conventional Commits with a scope; each passes `make verify`. An API change regenerates `docs/openapi.yaml` in the same commit. The agent proposes the message; the author commits.
- **Dependencies:**
  - `spring-boot-starter-security-oauth2-resource-server`; the old name, `spring-boot-starter-oauth2-resource-server`, is deprecated in Boot 4.1 (verified);
  - `spring-boot-starter-webmvc-test` and `spring-boot-starter-security-test`, in `test` scope; `spring-boot-starter-test` brings neither (verified);
  - §9.1 lists all three; nothing else is added.
- **Settings arrive with their consumers.** Each goes into a `@ConfigurationProperties` record of `config` with its validation. In the same commit it gets a default in `application.yml` or, for a secret, a `dev-only-…` value in `.env.example`:
  - `bank.token.signing-key` and `bank.token.ttl` (Task 1);
  - `bank.password.bcrypt-cost` (Task 2);
  - `bank.throttle.*` (Task 5);
  - `bank.admin.*` (Task 6).

  `docker-compose.yml` does not change: its `env_file` passes every variable of `.env.example` (verified).
- **Time:** a use case reads the clock once. That one `now` serves the token's `iat`, the event times, the throttle's window and the identifier.
- **Errors:**
  - the detail of a domain code comes from one exhaustive `switch` in `exception`, so a new code without a detail does not compile; its status comes from its category;
  - `ErrorCatalogTest` reads that mapping and drops its own `statusOf`;
  - every code of phase 3 is provoked once by an integration test tagged R15;
  - the chain never raises `BadCredentialsException`: that type belongs to login alone and is answered `auth.invalid_credentials`.
- **Audit:**
  - one `audit` logger, with these SLF4J key-values:
    - `event.action`;
    - `user.id`: the actor, from the MDC; a login event sets the account's `user.id` itself, since it runs before authentication;
    - `user.target.id`;
    - `client.address`;
    - `event.reason`, for a refused token;
  - an event never sets a key the MDC already holds;
  - the events:
    - logins: `login.succeeded`, `login.failed`, `login.throttled`;
    - passwords: `password.changed`, `password.change_throttled`, `password.reset`;
    - users: `user.registered`, `user.role_changed`, `user.suspended`, `user.reactivated`;
    - the chain: `access.denied`, `token.refused`;
  - a service writes its events after its commit, through a transaction synchronization, with no try/catch;
  - no event holds a password, a token, or a username that matches no user.
- **Lists:** `page`, `size` and `sort` are bound and checked by the controller, never by Spring Data's `Pageable` resolver, which clamps values silently. Every sort ends with `id`.
- **Races:** every race test holds both requests in the race gate (§10.2); no test sleeps.
- **ArchUnit:** each rule of §3.4 arrives with the classes it checks, never through `allowEmptyShould`.
- **Coverage:** the `service` threshold (90% of lines, 85% of branches) applies from the first service. Mappers are ordinary classes and are counted.

## Taken over from earlier phases

| Line | Task |
|---|---|
| A 401 for a presented but invalid token carries `error="invalid_token"` (#157) | 1 |
| Login answers every `AuthenticationException` it raises with `auth.invalid_credentials`, with the challenge (#157) | 2 |
| A chunked body above 16 KB answers 413 end to end | 3 |
| Jackson's `StreamReadConstraints` with the deep-nesting test | 3 |
| springdoc: `override-with-generic-response` off, `default-produces-media-type` set | 4 |
| Login overrides `bearerAuth` with an empty requirement, checked by `OpenApiIT` | 4 |
| The HTTP mapping of domain codes; `ErrorCatalogTest` reads it | 2 (details), 6 (thrown errors) |
| The first mapper between typed identifiers and `UUID` (#147, now #165) | 6 |
| The generator of UUID version 7, with the first service that creates an aggregate | 6 |
| `make smoke` starts with `docker compose down -v` | 10 |
| The README's IDE run loads every secret of `.env.example` | 10 |

## Review focus

These failure modes are implied by the spec but not named in it. Each is covered by the tasks named at its end.

1. **Revocation to the moment (#180).** Revocation follows the password hash, not the clock:
   - a token issued at the very moment of a password change, before it, is refused;
   - a token issued after the change is accepted;
   - the caller's own token is refused after their own change;
   - a token without `pfp` is refused as invalid.

   Tasks 1, 8, 9, 11.
2. **A password is characters in, bytes out (#171).**
   - 14 characters are refused and 15 pass, in Latin and in Cyrillic.
   - 72 bytes pass and 73 are refused (36 and 37 Cyrillic letters).
   - A lone surrogate is refused.
   - `é` composed and decomposed log in alike.
   - This holds at registration, a reset, login, the own change and `ADMIN_PASSWORD`.

   Tasks 2, 6, 8, 9.
3. **One person, one throttle budget.**
   - `Admin` and `admin` are one pair.
   - Two IPv6 addresses in one /64 share their budget.
   - `::ffff:192.0.2.1` counts as `192.0.2.1`.
   - Twenty parallel wrong attempts check no more than five passwords.
   - An invalid body costs no attempt.
   - `Retry-After` rounds up and is never 0.

   Tasks 5, 9.
4. **Admin rules on a change that changes nothing.**
   - Setting `ADMIN` on an admin, oneself included, is 200, with no lock and no last-admin check.
   - Demoting a suspended admin is 200.
   - `user.last_active_admin` is reachable only through the race of two admins, since the caller is always a second active admin.

   Task 8.
5. **No request value echoed.**
   - A password typed into `role`, into `username` or into an unknown property reaches neither the response nor the log.
   - A unique violation reaches the log without the username, and a `CHECK` violation without the row's values.
   - The username prefix `a_b` does not find `axb`.

   Tasks 3, 6, 7.

Also covered:
- a stale token on login and on health is ignored (Tasks 1, 2);
- a token whose `sub` is no UUID, or is the nil UUID, is refused as `invalid` (Task 1);
- two equal keys, whatever their spelling, stop the start (Task 1);
- the first admin exists before the service takes its first request (Task 6).

---

### Task 1: Tokens and the path rules
Commit: `feat(security): check tokens and roles on every request`

**Goal:** a token is issued and verified as §5.2 sets, the user is read on every request (#12), and each path admits only its role (§5.3). This is the riskiest part of the phase, so it comes first.

**Scope:**
- **Dependency:** `spring-boot-starter-security-oauth2-resource-server`, with a gotcha in `CLAUDE.md` on its deprecated old name.
- **Settings:**
  - the record `bank.token`, nested in `BankProperties` with `@Valid @DefaultValue` as `card` is, so a missing key is named;
  - `signing-key`, a `Secret` with `@ValidKey`;
  - `ttl`, 30 minutes, between 1 second and 30 minutes (#173);
  - `@DistinctKeys` moves to `BankProperties` and compares the three keys (#166);
  - `BANK_TOKEN_SIGNING_KEY` in `.env.example`;
  - `TestKeys` draws the third key;
  - `TokenSettings(ttl)` in `security`.
- **Encoder and decoder:** `config` builds the `JwtEncoder` and the `JwtDecoder` from the key through factories in `security`. The validators therefore live in `security`, and the key never travels as a string.
  - The decoder is `NimbusJwtDecoder.withSecretKey`, which accepts HS256 only.
  - The validators: `typ`; `iss`; `exp` with zero skew on the shared `Clock`, a token refused from its `exp` on; `iat` present, a missing `iat` kept missing by the claim converter (#172).
- **Token issuer:** the claims `iss`, `sub`, `iat` and `exp`, with the header `typ: JWT`, issued through `JwtEncoder` and `JwtClaimsSet`.
- **Per-request load:** the converter loads the user by `sub` through `findById` into `CurrentUser(UserId, Role)`, with its `ROLE_` authority. It refuses with `InvalidBearerTokenException`:
  - a missing user;
  - a suspended user;
  - an `iat` before `passwordChangedAt` truncated to the second.
- **The path table of §5.3.** A `BearerTokenResolver` ignores the header on the public paths (#158) and reads the same matchers as the table.
- **The MDC filter**, after the bearer-token filter and before authorization: it adds `user.id`, so `access.denied` carries the caller.
- **Audit:**
  - `token.refused` with its reason: `invalid`, `expired`, `revoked`, `suspended` or `unknown_user`;
  - `access.denied`;
  - the `dev` pattern prints the key-values (#163).
- **In `exception`:** the challenges of #157.
- **Build:** the JaCoCo exclusion of `…MapperImpl` is removed, so the build matches §10.4.
- **For tests:** a helper that issues a token for a user at a given instant; users come from the builders.

**Rules:** design §5.2, §5.3, §7.2, §7.3, #12, #28, #80, #89, #157, #158, #163, #166, #172, #173.

**Provides:** `CurrentUser`, the token issuer, the helper for test tokens.

**Done when (R4, R5, R15):**
- [ ] Each of these tokens answers 401 `auth.unauthenticated` with `Bearer error="invalid_token"` and is audited with its reason:
  - `alg: none`;
  - another algorithm;
  - a wrong key;
  - a wrong `typ`;
  - a wrong `iss`;
  - a token expired by one second on the test clock;
  - no `iat`;
  - a `sub` that is no UUID or is the nil UUID;
  - an unknown user;
  - a suspended user;
  - the cases of Review focus 1.
- [ ] Without a token the 401 carries the bare `Bearer`.
- [ ] An expired token sent to health or to the documentation is ignored, and they answer 200.
- [ ] A `USER` token on `/api/v1/admin/x` answers 403 `auth.forbidden` and is audited as `access.denied` with the path, the role and the id.
- [ ] An `ADMIN` token on the same path reaches Spring MVC and answers 404 `request.not_found`.
- [ ] A role changed in the database applies to the next request made with the same token.
- [ ] A missing signing key, a malformed one, and one equal to a card key each stop the start, named once. With two of them wrong, both are named. No message shows a key.
- [ ] Every log line after authentication carries `user.id`, and the MDC is empty after the request.
- [ ] The fields of an audit event appear as JSON fields without a profile, and in the text of a `dev` line. No JSON line holds a name twice.

**Known pitfalls:**
- **Verified:**
  - issue tokens through `JwtEncoder` and `JwtClaimsSet`, never through Nimbus's `JWTClaimsSet`, which uses `Date`;
  - keep `UserDetailsServiceAutoConfiguration` excluded.
- **To verify:**
  - `JwtTimestampValidator` allows 60 seconds of skew by default;
  - `setJwtValidator` replaces the default validators entirely, so every check is listed;
  - whether `typ` is checked by Spring Security's type validator or by Nimbus's type verifier;
  - the reason of a refusal comes from which validator refused, never from a library's message text;
  - an exception from the converter leaves `JwtAuthenticationProvider` as it is and reaches the failure handler;
  - `BearerTokenAuthenticationFilter` reads the header on `permitAll` paths too;
  - whether Spring Boot's ECS format writes SLF4J key-values, what it writes for a name held by both the MDC and the key-values, and where `%kvp` fits in the `dev` pattern without copying Boot's default pattern.

---

### Task 2: Login
Commit: `feat(auth): log in with a username and a password`

**Goal:** `POST /auth/login` issues a token (R4). An unknown username, a wrong password and a suspended user get one answer, alike in body, headers and timing (#71).

**Scope:**
- **In `entity`:** `Password` and `password.invalid` (#159, #171).
- **Settings:** `bank.password.bcrypt-cost`, default 12, valid from 4 to 31, set to 4 in the test context. `config` calls the factory of `security`, which assembles the `DelegatingPasswordEncoder` by hand.
- **In `security`, the login component:**
  - a `DaoAuthenticationProvider` that is not a bean, built once;
  - its lookup by username, the read outside a service that #168 allows;
  - no pre-authentication checks, and the user's status in the post-authentication checks;
  - every failure turned into `BadCredentialsException`;
  - the audit events `login.succeeded` and `login.failed`. Each sets the account's `user.id` itself; `login.failed` sets it only when the username matches a user.
- **The endpoint:**
  - `AuthController`, which calls the login component, not a service (#168);
  - `LoginRequest`, `TokenResponse`;
  - `@ValidUsername` and `@ValidPassword` with their validators.
- **In `exception`:**
  - `request.invalid` with `errors`;
  - the field codes by constraint name (#164);
  - the `switch` of domain-code details;
  - the answer to `BadCredentialsException`.
- **ArchUnit:**
  - no `entity` type in a controller's public signature;
  - the naming rule of `dto`, with no exemption for `…MapperImpl`;
  - a test that every constraint used in `dto` has a field code.
- **The test starters,** for the first `@WebMvcTest` slice with the security configuration imported.
- **For tests:** the builders give users a hash from the context's encoder.
- **`docs/openapi.yaml`** regenerated.

**Rules:** design §4.1, §4.2, §4.4, §5.1, #71, #79, #86, #159, #163, #164, #168, #171.

**Done when (R4, R15, R16):**
- [ ] `Password` holds Review focus 2, and its `toString()` shows none of the password.
- [ ] A valid login answers 200 with `tokenType` `Bearer` and `expiresIn` 1800, and the token passes the chain on the next request. `Admin` logs in as `admin`.
- [ ] An unknown username, a wrong password, and a suspended user with the right password answer the same 401 `auth.invalid_credentials` with `Bearer`.
- [ ] A unit test with a counting encoder shows that each of these three cases runs exactly one password check, against the dummy hash for an unknown user.
- [ ] `login.succeeded` and `login.failed` for a known user carry its `user.id`; `login.failed` for an unknown username carries no id and no username.
- [ ] An expired token in the header of a login is ignored.
- [ ] Each of these answers 400 `request.invalid` naming the field, and no value appears in the response:
  - a password of 14 characters → `password.invalid`;
  - a username of 2 characters → `username.invalid`;
  - a missing field → `field.required`;
  - a `null` field → `field.required`, and only that code.
- [ ] A unit test shows that the encoder built with the default settings writes hashes that start with `{bcrypt}$2a$12$`.
- [ ] An `entity` type in a controller's signature, and a `dto` class named outside the rule, each fail the build with a message naming them.

**Known pitfalls:**
- **Verified:**
  - the provider's default checks refuse a disabled user before the password;
  - `PasswordEncoderFactories` fixes the cost at 10;
  - BCrypt reads only 72 bytes;
  - Spring Security's BCrypt turns a password into bytes with `String.getBytes(UTF_8)`, which turns a lone surrogate into `?`.
- **To verify:**
  - a `UserDetailsService` or `AuthenticationProvider` bean would join the global `AuthenticationManager`;
  - a custom validator answers `true` for `null`, so a missing field reports only `field.required`.

---

### Task 3: Reading a request body
Commit: `feat(api): read request bodies strictly`

**Goal:** every reading behavior of §4.1 and #162 is set explicitly and has a test that fails without it.

**Scope:**
- **The Jackson read settings:**
  - unknown properties fail;
  - no scalar coercion;
  - duplicate property names fail;
  - trailing tokens fail;
  - enum names are case-sensitive;
  - `StreamReadConstraints` with strings of at most 1 KB and nesting of at most 10.
- **The status defaults of #169** for 406 and 415.

**Rules:** design §4.1, §4.4, §7.2, #76, #92, #162, #169.

**Done when (R15):**
- [ ] On the login body, each of these answers 400 `request.malformed`, and none of their values reaches the response or the log:
  - an unknown property;
  - a number for `username`;
  - a duplicate `password`;
  - a trailing `}{`;
  - a `password` of 1025 characters.
- [ ] Without its setting, each of these cases would answer 200, 401 or `request.invalid` instead.
- [ ] Nesting is tested on the configured `JsonMapper`, since over HTTP a type mismatch answers the same 400 first: 10 levels are read, and 11 fail with `StreamConstraintsException`.
- [ ] A body above 16 KB, sent chunked without a `Content-Length`, answers 413 `request.too_large`.
- [ ] `Content-Type: text/plain` answers 415 `request.unsupported_media_type`.
- [ ] `Accept: text/plain` answers 406 `request.not_acceptable`.
- [ ] The `ErrorController` renders 406 and 415 with these codes.

**Known pitfalls:**
- **To verify:**
  - whether Spring MVC writes a problem body to a client that accepts no JSON;
  - whether Jackson refuses exactly the 1025th character, since it checks string length by buffer segments;
  - how Boot 4 lets `StreamReadConstraints` reach its own `JsonMapper`;
  - Jackson 3's defaults, which are set explicitly whatever they are.

---

### Task 4: The specification's rules
Commit: `docs(api): describe errors, security and headers in the specification`

**Goal:** §8.2 holds for every operation, those of later tasks included, so later tasks only regenerate `docs/openapi.yaml`.

**Scope:**
- the `OperationCustomizer` with the error responses of §8.2;
- `X-Request-Id` on every response;
- `Retry-After` on 429;
- each operation's tag, summary and requirement numbers;
- login's empty security requirement and its example;
- `Problem.code` and `UserStatus` as `x-extensible-enum`;
- `Problem` describes `errors`, whose `code` lists the field codes; `Problem.code` lists only the codes a problem itself carries;
- the two springdoc settings.

**Rules:** design §8.1, §8.2, §8.3.

**Done when (R19):**
- [ ] `OpenApiIT` checks login's error responses and its empty `security`.
- [ ] `docs/openapi.yaml` is regenerated, with no closed `enum` on `code` or on `UserStatus`.

**Known pitfalls:**
- **Verified:** the swagger-core setters that return a raw `Schema` (see CLAUDE.md).

---

### Task 5: The throttle
Commit: `feat(security): throttle failed logins`

**Goal:** guessing is slowed without locking anyone out (#81, #170).

**Scope:**
- **Settings:**
  - `bank.throttle.pair-limit` (5);
  - `bank.throttle.address-limit` (50);
  - `bank.throttle.window` (15 minutes);
  - `bank.throttle.max-entries`;
  - `ThrottleSettings` in `security`.
- **`AttemptThrottle`:**
  - a sliding window per key on the shared `Clock`;
  - the keys: the normalized username with the address, and the address alone;
  - an IPv6 address is keyed by its /64 prefix, and an IPv4-mapped one as its IPv4 address;
  - an attempt is reserved atomically per key before the password is checked; when one key refuses, the other key's reservation is given back;
  - memory is bounded by `max-entries`: expired keys go first, then the oldest.
- **The refusal:** Spring's `ErrorResponseException` with 429 and `Retry-After`, mapped by the status default of #169 to `auth.too_many_attempts`.
- **Login:**
  - the throttle runs before BCrypt;
  - a success resets its pair and gives back its reservation on the address;
  - a refusal is audited as `login.throttled`.
- **`ResetExtension`** resets the throttle.

**Rules:** design §5.6, §13, #81, #169, #170.

**Done when (R4, R15):**
- [ ] The 6th failure of a pair, and the 51st of an address across usernames, answer 429 `auth.too_many_attempts` with `Retry-After` in whole seconds. For these attempts no password is checked.
- [ ] A success resets only its pair and does not count against its address.
- [ ] Moving the test clock past the window frees the key.
- [ ] Twenty threads released together by a barrier make no more than five reservations on one pair.
- [ ] Review focus 3 holds.
- [ ] Past `max-entries` the store never grows.
- [ ] The `ErrorController` renders 429 with its code.

**Known pitfalls:**
- **To verify:** the advice keeps the `Retry-After` header of `ErrorResponseException`.
- **Accepted:** a full store evicts its oldest live keys and forgets their counts. A flood that large is the case §13 sends to a gateway.

---

### Task 6: The first service: registering a user and the first admin
Commit: `feat(user): register users and create the first admin`

**Goal:** `POST /admin/users` and `GET /admin/users/{userId}` (R7), and the first admin at startup (#10).

**Scope:**
- **`util`:** the UUID version 7 generator (#160); `config` builds its bean with a `SecureRandom`.
- **`UserService`:** registration and the read by id. Each use case reads the clock once, and registration writes `user.registered` after its commit.
- **Settings:**
  - `bank.admin.username` and `bank.admin.password`, validated as `Username` and as `Password`;
  - the password bound as a `Secret`;
  - `ADMIN_USERNAME` and `ADMIN_PASSWORD` in `.env.example`;
  - `TestKeys` draws the admin's password, and tests read it from there.
- **The bootstrap in `config`:**
  - it registers the admin only when no user has that username;
  - it runs as a `SmartInitializingSingleton`: after every bean and Liquibase, and before the web server takes requests;
  - `ResetExtension` runs it again after every truncate.
- **The endpoints:**
  - `UserResponse`;
  - `UserMapper` written by hand (#165);
  - `@ValidIdentifier` on the path;
  - 201 with `Location`.
- **In `exception`:**
  - the answer to `DomainException`;
  - the constraint translator with `uq_users_username`.
- **The race gate (§10.2).**
- **The authorization walk of §5.3:** every endpoint is taken from the handler mappings and called with no token, a `USER` token and an `ADMIN` token. Endpoints of later phases join it by themselves.
- **ArchUnit:** the rules of `service`: the naming rule, no `@Service` depending on another, no try/catch.
- **Build:** the `service` coverage threshold.

**Rules:** design §2.6, §3.1, §3.3, §4.4, §5.1, §5.3, §7.2, #10, #26, #52, #160, #163, #165, #171.

**Done when (R5, R7, R15, R16):**
- [ ] The generator:
  - its identifiers have version 7 and variant `10`;
  - their first 48 bits are `now` in milliseconds;
  - two identifiers in one millisecond differ;
  - one from a later millisecond sorts later.
- [ ] Registration answers 201 with `Location`, and the response has no password field. The `users` row holds a `{bcrypt}` hash, never the password.
- [ ] A duplicate username answers 409 `user.duplicate_username` in two cases:
  - the ordinary case;
  - two registrations held by the race gate after their check, where the database's `uq_users_username` answers.
- [ ] §7.2: the log of that race holds neither the username nor a row value, and the log of a `CHECK` violation made by a direct insert holds no row value.
- [ ] Reading a user:
  - an unknown id → 404 `user.not_found`;
  - the nil UUID → `identifier.invalid`, naming `userId`;
  - a string that is no UUID → `request.malformed`.
- [ ] The translator maps a server error in Russian by its constraint name; an unknown name answers 500 `internal`.
- [ ] The first admin:
  - a fresh start creates one active `ADMIN`;
  - a second start creates none;
  - an existing user of that name, whatever its role or status, is left as it is;
  - an `ADMIN_PASSWORD` that breaks #171 stops the start, and the message names the setting but not its value.
- [ ] The walk gives 401, 403 or no authorization error for each endpoint, as §5.3 says. A deliberate violation, an endpoint without a rule, fails it.
- [ ] A try/catch in a service, and a service that depends on another, each fail the build with a message naming them.
- [ ] `ErrorCatalogTest` reads the mapping of `exception`.

**Known pitfalls:**
- **To verify:**
  - no existing test or builder uses the test admin's name;
  - an event written after the commit still finds the request in the MDC;
  - Spring Boot starts the connector after `SmartInitializingSingleton`, while an `ApplicationRunner` runs after the server is already up.

---

### Task 7: The list of users
Commit: `feat(user): list users with filters and pages`

**Goal:** `GET /admin/users` as §4.3 sets (R7, R14). The paging and its response serve the lists of phase 4.

**Scope:**
- `PageResponse<T>`;
- `page` from 0, `size` from 1 to 100;
- `@ValidSort` with the list's properties, `username` ascending by default and `registeredAt`; `id` is appended to every sort;
- the filters `role`, `status` and `username` (a prefix), as `Specification`s in `repository`;
- the prefix rule in `Username`:
  - 1 to 50 characters of its alphabet;
  - lower-cased under `Locale.ROOT`;
  - `\`, `%` and `_` escaped, with the escape character passed to `LIKE`.

**Rules:** design §4.3, §6.4, #68.

**Done when (R7, R14, R15):**
- [ ] The default and the explicit sorts order as asked, and pages stay stable when sort keys tie.
- [ ] Each of these answers `field.out_of_range` naming the parameter: `sort=passwordHash`, `sort=username,sideways`, `size=101`, `size=0`, `page=-1`.
- [ ] The filters:
  - each filter narrows the list;
  - `a_b` finds `a_b` and not `axb`;
  - `A` finds `admin`;
  - `ä` answers `username.invalid`.

**Known pitfalls:**
- **Verified:** springdoc names the schema of `PageResponse<UserResponse>` `PageResponseUserResponse`. The test of nullable response properties in `OpenApiIT` resolves a schema to its record by name and fails with `ClassNotFoundException` until it maps a generic schema to its raw record. The page's metadata is a record of its own whose name ends in `Response`: only then does it get `required`, and the ArchUnit rule on the public classes of `dto` asks that name anyway.

---

### Task 8: Changing users
Commit: `feat(user): change a user's role, password and status`

**Goal:** `PUT …/role`, `PUT …/password`, `POST …/suspend` and `POST …/reactivate` under the rules of §2.3 (R7).

**Scope:**
- **The use cases,** each with the caller's id where a rule reads it: a role, a reset and a suspension.
- **The order of the checks:**
  1. load the target; an absent one is `user.not_found`;
  2. a role equal to the current one returns the user unchanged and checks nothing further;
  3. the caller's own id → `user.self_modification`, for a demotion, a suspension and a reset;
  4. when the change takes away an active admin: lock the active admins' rows (`PESSIMISTIC_WRITE`, ordered by id), and refuse with `user.last_active_admin` when the locked rows hold no active admin other than the target;
  5. for a promotion: check for an open card (`user.holds_cards`);
  6. call the domain.
- **In `exception`:** `ConcurrencyFailureException` → `request.concurrent_modification` (#161).
- **Audit:** `user.role_changed` with the new role, `password.reset`, `user.suspended`, `user.reactivated`.

**Rules:** design §2.3, §5.2, §6.4, #22, #51, #79, #80, #161, #167.

**Done when (R7, R15):**
- [ ] Each action answers as §4.2 sets.
- [ ] Suspending a suspended user, and reactivating an active one, answer `user.invalid_status_transition`.
- [ ] The caller's own id answers `user.self_modification` for a suspension, a demotion and a reset.
- [ ] Promoting a user who holds an open card (inserted through the repository) answers `user.holds_cards`.
- [ ] Review focus 4 holds, and the statement recorder shows no locking query on a role that does not change.
- [ ] Tokens around a change:
  - after a reset, the user's earlier tokens answer 401;
  - after a suspension they answer 401 at once;
  - after a reactivation an unexpired one works again (#167).
- [ ] Races (§11.3):
  - two admins demoting each other, held by the race gate after the load and before the lock: one gets 200, the other `user.last_active_admin`;
  - two suspensions of one user, held after the load: one gets 200, the other 409 `request.concurrent_modification`.
- [ ] Each event holds its actor, its target and its address; the reset event holds no password.

**Known pitfalls:**
- **To verify:** the locking query does not refresh an entity already in the persistence context, while PostgreSQL re-checks the `WHERE` of the rows it locks. The decision is therefore read from the rows the query returns, never from the target's fields loaded before the lock.

---

### Task 9: The own password
Commit: `feat(auth): change one's own password`

**Goal:** `PUT /me/password` for any role (#79).

**Scope:**
- the use case for one's own password;
- `auth.wrong_current_password` as a domain code (#159);
- the throttle per user and address (#170). The controller reserves the attempt through `AttemptThrottle` after validation, then makes its one service call (#168). Every reserved attempt stays counted, a success included;
- the audit events `password.changed` and `password.change_throttled`.

**Rules:** design §4.1, §4.2, §5.2, §5.6, #79, #80, #81, #159, #168, #170, #171.

**Done when (R4, R15, R16):**
- [ ] A change answers 204. Afterwards the caller's token and every earlier one answer 401, and a new login works.
- [ ] A wrong current password answers 400 `auth.wrong_current_password` and changes nothing.
- [ ] The 6th attempt answers 429, and a body refused by validation costs no attempt.
- [ ] Both fields are checked against `password.invalid`.
- [ ] An admin changes their own password through this endpoint.
- [ ] `GET /me/password` answers 405 `request.method_not_allowed`.

---

### Task 10: The walkthrough
Commit: `docs(readme): walk through login and user management`

**Scope:**
- **The README's walkthrough:**
  1. log in as the admin;
  2. register a cardholder;
  3. the cardholder logs in;
  4. the cardholder gets 403 on `/admin/users`;
  5. the cardholder changes their own password;
  6. the old token answers 401 and the new password logs in.
- **`SmokeTest`** asserts what the walkthrough only prints.
- **`make smoke`** begins with `docker compose down -v`.
- **The IDE command** with the new variables.
- **A log test** of the flow so far finds no password and no token.

**Rules:** design §7.2, §9.4, §9.5.

**Done when (R20, R21):**
- [ ] `APP_PORT=18080 DB_PORT=15432 make smoke` passes.
- [ ] The IDE command, run by hand, starts the service, and the admin logs in.

---

### Task 11: Exact revocation
Commit: `feat(security): revoke tokens by the password they were issued for`

**Goal:** a password change or reset ends every earlier token to the moment, with no window of a second (#180).

**Scope:**
- `PasswordFingerprint` in `security`: HMAC-SHA256 of the password hash under a key derived from the signing key, cut to 16 bytes, compared in constant time;
- `TokenIssuer` writes `pfp`; the decoder requires it; `CurrentUserConverter` compares it with the fingerprint of the current hash instead of comparing `iat` with `passwordChangedAt`;
- the tests of Review focus 1 without moving the clock; the walkthrough's step 6 back to the old token.

**Rules:** design §5.2, #80, #154, #172, #180.

**Done when (R4, R16):**
- [ ] A known answer, computed outside the JDK, pins the derived key and the cut.
- [ ] A token issued at the moment of a change answers 401 and is audited as `revoked`; one issued after it is accepted.
- [ ] A token without `pfp` is refused as `invalid`, one with another fingerprint as `revoked`.
- [ ] The walkthrough shows the old token's 401, and `make smoke` passes.

---

### Task 12: Close the phase
Commit: `docs(design): mark auth and users delivered`

**Scope:**
- design §11.2: phase 3 set to `delivered`;
- the outcomes of the §11.3 checks: the mapping by #165, and the race of two admins;
- `CLAUDE.md`: the gotchas confirmed in this phase;
- "Carried to later phases" below;
- the pull request "Phase 3: auth and users".

**Done when:**
- [ ] `make verify` and `make smoke` pass, and the traceability test requires R4, R5, R7 and R16.
- [ ] gitleaks passes in pre-commit and, with CI's image, over the whole history.
- [ ] The pull request is green on all CI jobs and is merged with a merge commit.

---

## Carried to later phases

Found while planning or building phase 3 and owned by a later plan, which takes each line over.

**Phase 4**
- In the walk, another cardholder's id in a `/me` path answers 404. Phase 3 has no `/me` endpoint that takes an id, and JUnit refuses an empty `@MethodSource`.
- The race of a promotion against an issue.

**Phase 5**
- The log test of a whole flow from login to a transfer (§7.2), which extends Task 10's test.
