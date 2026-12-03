# Phase 2: Domain Model — Implementation Plan

> **Execution:** one task at a time, in order. Each task is reviewed and committed by the author before the next one starts (CLAUDE.md, Workflow). Checkboxes (`- [ ]`) mark the "Done when" results.

- **Status:** approved. It becomes historical when phase 2 merges. From then on the code and `docs/design.md` are the source of truth.
- **Spec:** `docs/design.md`.
- **Branch:** `feature/domain-model`.
- **First commit:** `docs(plan): add the domain model plan`. A decision goes into the design before any code depends on it, so this commit also carries the design changes the plan relies on, each a row marked *Changed*:
  - #147: the first integration test of phase 2 proves the points of §2.8 whose classes exist; MapStruct between typed identifiers and `UUID` is proved by the first mapper (phase 3), `@Version` together with `@Immutable` by the first mapping of `Transfer` (phase 5) (§2.8, §10.3, §11.3);
  - #148: a domain error is one final `DomainException` carrying a value of the enumeration of domain codes, with the code and the category; an error no client can cause is a defect, answered 500 (§2.2, §2.5, §2.7, §3.1).

## What this plan is

This plan records intent:
- what each task must achieve;
- which rules apply, as references to the design rather than copies;
- what each task hands to the next one;
- when each task is done;
- the pitfalls already verified, and those still to verify.

It contains no file contents, code, test code or version numbers. Those live only in the files themselves, and they are reviewed there, task by task.

## Goal

`User` and `Card`, unit-tested on real objects and persisted on PostgreSQL through typed identifiers; the card number encrypted at rest and found through its keyed hash (design §11.2). No endpoint, and no HTTP code of §4.4 is first provoked in this phase.

Requirements delivered: R1, R2, R3, R16 (card number), R22.

## Global rules

- **Order: the riskiest bet first.** Value objects, then the cipher and the keys, then the migrations, then the aggregates in their creation form with the first integration test (§2.8), then the state rules, then the lifecycle. Typed identifiers are the main technical bet of the model, and their fallback (§13) changes the entities' fields, not finished behavior. The schema is the same whichever mapping wins (`uuid` columns), so the migrations do not depend on the outcome.
- **TDD:** every behavior in "Done when" is covered by a test that was seen to fail before the code existed; a test that proves a requirement carries its tag (design §12). A rule of the build is shown by a deliberate, uncommitted violation that fails it with a message naming it.
- **Commits:** one commit per task, in Conventional Commits with a scope, in English; each one passes `make verify`. The agent proposes the message; the author commits.
- **Versions:** a new plugin takes its latest stable release, checked against the rest; its version is a property in `pom.xml`. Each exact version lives in one file only (CLAUDE.md); this plan names none.
- **Dependencies:** this phase adds only PIT's Maven plugin and its JUnit plugin (§10.4). MapStruct arrives in phase 3 with the first mapper.
- **Settings:** only the two card keys arrive (Task 5). `bank.card.bin`, `bank.card.max-number-attempts` and the `RandomGenerator` bean arrive in phase 4 with the service that issues a card; the generator of UUID version 7 in phase 3 with the first service that creates an aggregate.
- **Scope of the aggregates:** `User` and `Card` with every method of §2.3, except `Card.requestBlock`, which arrives with `CardBlockRequest` in phase 6. The event times of this phase are `RegisteredAt`, `PasswordChangedAt`, `IssuedAt` and `ClosedAt`; the sealed `EventTime` permits the others as phases 5 and 6 bring them.
- **Errors (#148):**
  - `DomainException` is final, and its one constructor takes only a value of the enumeration of domain codes: no message text, no cause. Its message is the code; tests assert `code()`;
  - the category lives only in the enumeration;
  - a code arrives with the first method that throws it, and may exist before the phase of its row in §4.4 (#129);
  - `ErrorCatalogTest` reads the enumeration beside `ErrorCode`: every domain code has a row in §4.4, and the row's status matches the category (invalid 400, not found 404, conflict 409);
  - an error no client can cause is a defect, `IllegalArgumentException` or `IllegalStateException`; `null` passed to a value object is a `NullPointerException`; no message of any of them quotes a card number or a key;
  - the HTTP mapping of domain codes arrives in phase 3, in `exception`, as an exhaustive `switch` over the enumeration.
- **Transactions:** `@Transactional` appears only in `service`. A forced version increment and a `@Modifying` query run in the caller's transaction, since a query method declared on a repository gets no transaction of its own; integration tests drive repositories inside `TransactionTemplate`, which commits, never `@Transactional` on a test (§10.2).
- **One context:** the statement recorder and the keys of the integration tests come from the test configuration of the one context, never from a test's own properties (§10.2).
- **ArchUnit:** each rule of §3.4 arrives with the classes it checks, never through `allowEmptyShould`.
- **Coverage:** the threshold of `entity`, 95% of lines and branches, applies from its first class.

## Review focus

These failure modes are implied by the spec but not named in it. Each is covered by the task in brackets.

1. `Money` with another scale: `10`, `10.0` and `10.00` are one value with scale 2; `10.005` is refused, never rounded; the maximum plus `0.01` is `card.balance_limit_exceeded` in `credit` and a defect in `plus` (Tasks 2 and 11).
2. An aggregate loaded and committed without a change sends no `UPDATE` and keeps its version, although every encryption of the card number gives another ciphertext (Task 7).
3. A damaged ciphertext, any of its 45 bytes changed, truncated or read with another key, fails with one defined exception, never with garbage digits or an index error (Task 4).
4. The expiry boundary: the last day of the expiry month is still valid, the next day is `EXPIRED`, and `EXPIRED` wins over `BLOCKED` (Tasks 2 and 11).
5. One key written two ways is refused; a malformed key does not break the report of the others; no refusal shows a key's text (Task 5).

Also covered: an instant round-trips the database to the microsecond (Task 7); `close` before `issuedAt` is a defect (Task 11); `Username` lowers its case with `Locale.ROOT` under any default locale (Task 2); a generated number passes the Luhn check for every seed tried (Task 2); the money invariant holds on an empty database (Task 6).

---

### Task 1: Java's major version stays a decision
Commit: `ci(repo): leave Java's major version to the design`

**Goal:** Dependabot no longer proposes a new Java major, as it proposed one in pull request #3; the Java version stays a decision of the design (§9.1, R23).

**Scope:** `.github/dependabot.yml`, the `docker` ecosystem: an `ignore` of `eclipse-temurin` for `version-update:semver-major`, as PostgreSQL majors are ignored; design §9.6; row #149, *Changed* §9.6.

**Done when:**
- [ ] actionlint and zizmor, the auditor persona included, pass on the repository.
- [ ] `dependabot.yml` is valid against its SchemaStore schema; `pre-commit run --all-files` passes.

---

### Task 2: Value objects, event times and errors
Commit: `feat(entity): add the value objects, event times and errors`

**Goal:** every value of §2.2 that `User` and `Card` hold exists, validates itself and is unit-tested.

**Scope:** in `entity`, with its `package-info.java` marked `@NullMarked`:
- `Ids`, `UserId`, `CardId`, `IdempotencyKey`;
- `Money`, `CardNumber` (`generate(bin, RandomGenerator)`, the Luhn check digit, the mask), `ExpiryDate`, `Username`, `PasswordHash`;
- the sealed `EventTime` with `RegisteredAt`, `PasswordChangedAt`, `IssuedAt`, `ClosedAt`;
- `DomainException` and the enumeration of domain codes, with the codes the value objects throw: `money.invalid`, `username.invalid`, `identifier.invalid`;
- `ErrorCatalogTest` reads the enumeration;
- the ArchUnit rules that `entity` now gives something to check: its libraries (the JDK, `jakarta.persistence`, `org.hibernate.annotations`, JSpecify); no checked exception, and every exception extends `DomainException`; no HTTP type.

**Rules:** design §2.2, §2.6, §2.7, §3.4, #148; each code's text as §4.4 gives it.

**Provides:** the value types every later task uses; the enumeration of domain codes, to which each later error adds its value.

**Done when (R22):**
- [ ] `Money`: `parse` accepts only `PATTERN`; `10`, `10.0` and `10.00` are equal with scale 2; `10.005`, a negative amount, an exponent, a comma and surrounding spaces are refused with `money.invalid`; the maximum is accepted; `plus` above it and `minus` below zero are defects.
- [ ] `CardNumber`: over a thousand seeds of `SplittableRandom`, `generate` gives 16 digits that start with the BIN and pass the Luhn check; a wrong check digit is a defect whose message holds no digit; `masked()` and `toString()` give `**** **** **** 1234` (R3).
- [ ] `ExpiryDate`: `isExpiredOn` is false on the last day of the month and true on the next; `defaultFor` gives the issue month plus four years, from the 31st of a month too.
- [ ] `Username`: `Admin` and `admin` are one value; under a Turkish default locale, restored in `finally`, upper-case `I` still lowers to `i`; 2 and 51 characters and a character outside `[a-z0-9._-]` are refused with `username.invalid`.
- [ ] Identifiers and `IdempotencyKey` refuse the nil UUID with `identifier.invalid`; every value object refuses `null`; a blank `PasswordHash` is a defect, and its `toString()` shows no part of the hash.
- [ ] The catalog test fails on a domain code without a row in §4.4, and on a row whose status does not match the category.
- [ ] A Spring import in `entity` and a checked exception in `entity` each fail the build with a message that names them.

**Known pitfalls (verified):**
- A record compares a `BigDecimal` with `equals`, which counts the scale: `Money` brings every value to scale 2 in its constructor, after refusing more than two fraction digits, so nothing is rounded.
- A record's generated `toString()` would print the card number: `CardNumber` overrides it.
- `toLowerCase()` without a locale turns `I` into a dotless `ı` under a Turkish locale: `Username` uses `Locale.ROOT` (§2.2).
- `-Xlint:all -Werror` includes `serial`: `DomainException` declares `serialVersionUID`; its one field, an enumeration value, is serializable.

---

### Task 3: Mutation testing of the domain
Commit: `chore(build): add mutation testing of the domain`

**Goal:** the check §11.3 schedules for phase 2: whether PIT runs on JUnit 6.

**Scope:** PIT's Maven plugin with its JUnit plugin, on the classes and the unit tests of `entity` only, outside `verify`; the target `make mutation`.

**Rules:** design §10.4: a report, no threshold.

**Done when:**
- [ ] `make mutation` runs the domain's unit tests and writes a report with a mutation score; the score goes into the pull request's description as the baseline; `make verify` does not run PIT.
- [ ] If PIT does not run on JUnit 6: no plugin is added; the commit becomes `docs(design): wait for PIT on JUnit 6`, and a row marked *Changed* removes `make mutation` from §9.4, §10.4 and CLAUDE.md, since the trigger of §13 has fired.

**Known pitfalls:**
- The latest release of PIT's JUnit plugin predates JUnit 6 (verified); whether it runs is what this task finds out. It takes the JUnit Platform launcher from the project, which already has it in `test` scope for the traceability test (§12).

---

### Task 4: The card number's cipher and keyed hash
Commit: `feat(util): add the card number cipher and hash`

**Goal:** the cryptography of §5.4 as plain Java, tested on its own.

**Scope:** in `util`:
- the AES-256-GCM cipher: the key-version byte as associated data, a 96-bit nonce from the cipher's own `SecureRandom`, 45 bytes in all;
- the HMAC-SHA256 hash;
- both work on the number's digits, since `util` knows no `entity` type; both are built from a key of 32 bytes;
- one unchecked exception of `util` for a value that fails decryption;
- the ArchUnit rule that `util` depends only on the JDK and JSpecify.

**Rules:** design §5.4.

**Provides:** the cipher and the hash, which `config` builds from the keys (Task 5) and `repository` uses (Tasks 7 and 8).

**Done when (R3, R16):**
- [ ] A number encrypts to 45 bytes and decrypts back; two encryptions of one number differ.
- [ ] Each of the 45 bytes changed in turn, a truncated value, an empty value, an unknown version byte and another key all fail with the one exception, whose message holds no digit.
- [ ] The hash gives 32 bytes, the same for one number and key, and differs under another key.
- [ ] A key that is not 32 bytes is refused when the cipher or the hash is built.

**Known pitfalls (verified):**
- `Cipher` and `Mac` are not thread-safe, while the beans built from them are singletons: one instance per call.
- `AEADBadTagException` is checked; the cipher wraps it in its own unchecked exception.

---

### Task 5: The card keys
Commit: `feat(config): bind the card keys`

**Goal:** the service starts only with two valid, different card keys, and builds the cipher and the hash from them.

**Scope:**
- the record `bank.card`, nested in `BankProperties`: an empty `@DefaultValue` and `@Valid` on its parameter, `@NotNull` on each key, so the binder creates it even when no property is set and the refusal names both keys;
- `bank.card.encryption-key` and `bank.card.hash-key` as `Secret`s;
- Bean Validation:
  - the format: the canonical base64url form of 32 bytes, without padding; `null` passes it, so a missing key is reported once, by `@NotNull`;
  - the keys differ as bytes; a missing or malformed key skips this check instead of failing it;
- the `@Bean` methods in `config` that build the cipher and the hash;
- `.env.example`: two different `dev-only-…` keys, each valid by itself, and a comment with the command that generates a key, `openssl rand -base64 32 | tr '+/' '-_' | tr -d '='`;
- the keys of the integration tests, generated once per run by an `ApplicationContextInitializer` on `@IntegrationTest` (§10.2);
- design §7.1, a row marked *Changed* for #56: a key is 32 bytes in canonical base64url without padding, and the two keys differ as bytes.

**Rules:** design §5.5, §7.1, #56; the guard of phase 1 covers both keys as they are.

**Takes over** the line for phase 2 of the walking skeleton's "Carried to later phases".

**Done when:**
- [ ] Tests on `ApplicationContextRunner`: a missing key, 31 or 33 bytes, padding, the standard alphabet's `+` or `/`, and a non-canonical last character each stop the start, with a message naming the expected form (32 bytes, base64url without padding, 43 characters); two keys that decode to equal bytes stop it, even written differently.
- [ ] Without `bank.card` at all, the refusal names both keys, one message each; with the first key malformed and the second valid, it names the first, and the validation throws nothing.
- [ ] Two invalid `bank.*` settings, both card keys, stop the start once with both named. A wrong `bank.time-zone` is a conversion failure, which the binder reports on its own: the one-failure report covers the constraints of Bean Validation.
- [ ] No refusal shows a key's text: where a value is printed, the `Value:` line included, it is `Secret[hidden]` or nothing.
- [ ] A `dev-only-…` key is refused outside the `dev` profile and accepted in it.
- [ ] `make run` starts the stack with the values of `.env.example`; gitleaks passes in pre-commit and over the history.

**Known pitfalls:**
- The binder stops at the first value it cannot convert, so a key binds as any text and Bean Validation checks its format (verified in phase 1).
- Java's base64url decoder ignores the two spare bits of the 43rd character and accepts padding (verified): a key is canonical when encoding its decoded bytes without padding gives the same text. The last character of a canonical key is one of `A E I M Q U Y c g k o s w 0 4 8` (verified over the alphabet), and the `openssl` command above gives 43 canonical characters (verified).
- gitleaks may flag a high-entropy value in `.env.example` (to verify): an allowlist entry as narrow as §7.1 requires goes into the same commit, or the history scan of CI fails.
- What Spring Boot's report of a failed start prints for a `Secret` (to verify): the test above pins it.

---

### Task 6: The tables
Commit: `feat(db): create the users, cards and card number hashes tables`

**Goal:** the schema of §6.2 for this phase's three tables, every invariant a row can show held by a named constraint.

**Scope:**
- the changesets `0001-create-users.yaml`, `0002-create-cards.yaml` and `0003-create-card-number-hashes.yaml`, included by the master changelog; every `CHECK` an `sql` change with its explicit `rollback`;
- the reset extension truncates every table except Liquibase's own, and checks the money invariant of §10.2 after each integration test, each sum through `coalesce(sum(…), 0)`;
- design §6.1, a row marked *Changed*: a `NOT NULL` is a property of its column, and PostgreSQL names its catalog entry itself.

**Rules:** design §6.1, §6.2, §6.6.

**Provides:** the tables Task 7 maps; the truncation and the money invariant, which every later integration test runs under.

**Done when:**
- [ ] Liquibase's `updateTestingRollback` passes (R18).
- [ ] Every constraint and index name of §6.2 for the three tables, read from the design, exists in `pg_constraint` or `pg_indexes`; the tables of later phases are left out by an explicit list, which shrinks phase by phase.
- [ ] Every constraint and index of the schema is named in §6.2, except Liquibase's own and `contype = 'n'`.
- [ ] A row that breaks each `CHECK`, inserted by plain SQL, is refused by that constraint's name.
- [ ] The money invariant passes on an empty database, and fails when the balances do not add up to the initial balances.

**Known pitfalls (verified):**
- PostgreSQL 18 stores every `NOT NULL` in `pg_constraint` (`contype = 'n'`) under a generated name, such as `cards_balance_not_null`.
- `sum` over no rows is `NULL`, not zero.

---

### Task 7: Users and cards in the database
Commit: `feat(repository): map users and cards`

**Goal:** the first integration test of phase 2 (§2.8, #147) settles the typed-identifier mapping, and `User` and `Card` are persisted in their creation form.

**Scope:**
- `Role`, `UserStatus` and `CardState`, which the creation form holds;
- `User.register`, and `User.issueCard`, which creates the card through its package-private `Card.issue`, with their checks and the codes `user.cardholder_not_customer`, `user.cardholder_not_active`, `card.expiry_date_in_past`;
- the JPA mapping of both aggregates: tables, `@Version` as `Long`, `@Column(updatable = false)` on the fields §2.5 lists, enumerations as strings;
- the converters in `entity` (identifiers, `EventTimeConverter` and its four subclasses, `Money`, `ExpiryDate`, `Username`, `IdempotencyKey`, `PasswordHash`), and the converter in `repository` that encrypts the card number, applied automatically, which Hibernate gets from Spring with the cipher of Task 4;
- `UserRepository` and `CardRepository` (`JpaRepository<Card, CardId>`, `Specification`s);
- in the test root: the builders `aUser()` and `aCard()`, and a statement recorder, one thread-safe `StatementInspector` of the one context, installed through a `HibernatePropertiesCustomizer` and cleared by the reset extension;
- the ArchUnit rule on repository names;
- the outcome, mapping (a), (b) or (c), in a row marked *Changed* §2.8, §6.5, and §13 when it is (c), with Hibernate's exact error for each mapping refused.

**Rules:** design §2.3, §2.5, §2.8, §3.1, §6.5; mappings tried in the order (a), (b), (c).

**Provides:** the mapped aggregates and their repositories; the builders and the statement recorder.

**Done when:**
- [ ] The test proves every point of §2.8 that #147 leaves to phase 2: `UserId` as the identifier of `User` and as `Card.cardholderId`; event times through the subclasses of `EventTimeConverter`; `findByCardholderId(UserId)`; a `Specification` on `cardholderId` and `state`; sorting and paging by `id`; `JpaRepository<Card, CardId>`.
- [ ] `persist` sends no `SELECT` before the `INSERT`.
- [ ] A user and a card loaded and committed without a change send no `UPDATE`, although every encryption gives another ciphertext.
- [ ] `OPTIMISTIC_FORCE_INCREMENT` on a user only read, inside `TransactionTemplate`, raises its version by exactly one at commit.
- [ ] An instant with microseconds round-trips unchanged.
- [ ] The `cards` row holds no run of 16 digits, and its ciphertext is 45 bytes (R3, R16).
- [ ] `issueCard` refuses an admin and a suspended user; `issue` refuses an expiry date in the past and takes the default when none is given (R1, R22).

**Known pitfalls (to verify):**
- JPA forbids a converter on `@Id`; mapping (a) relies on Hibernate accepting one, which is what the test finds out.
- Hibernate must resolve the type argument of `EventTimeConverter` through each subclass, or the converter is not applied automatically.
- `Card` cannot name the encrypting converter, since `entity` may not depend on `repository`: it applies itself automatically, and Hibernate creates it through the bean container Spring Boot configures, so the cipher is injected.
- NullAway reports the non-null fields that the protected no-argument constructor JPA requires leaves unset. The fix at the cause is `-XepOpt:NullAway:ExternalInitAnnotations=jakarta.persistence.Entity`, not a suppression in every entity.
- `ddl-auto=validate` may refuse `char(4)` for a `String` field (`last_four`); the fix is in the mapping, `@JdbcTypeCode(java.sql.Types.CHAR)`, a JDK constant that the rule on `entity`'s libraries allows.

**Known pitfalls (verified):**
- A query method declared on a repository gets no transaction of its own (Spring Data JPA reference, Transactionality).
- A JPA entity is never `final`, and `-Xlint:all` includes `this-escape`: a constructor calls only private, final or static methods.

---

### Task 8: The card number's keyed hash
Commit: `feat(repository): find card numbers by their keyed hash`

**Goal:** the lookup of §6.3, ready for the service of phase 4.

**Scope:** on `CardRepository`, the native `existsByNumberHash` and the `@Modifying` insert of a card's hash row, with no entity for the table; the integration test calls them inside `TransactionTemplate`.

**Rules:** design §6.3.

**Done when (R16):**
- [ ] A hash written for a card is found by `existsByNumberHash`, and an unknown one is not.
- [ ] A second card with the same hash is refused by `uq_card_number_hashes_number_hash`; a hash row without its card by `fk_card_number_hashes_card_id`.

---

### Task 9: The state rules of the domain
Commit: `test(entity): check the state rules of the domain`

**Goal:** the rules of §2.5 and §2.6 that only the bytecode can show hold before the lifecycle is written, so that code is born under them.

**Scope:** the ArchUnit rules of §3.4, area "State", and the rule that a domain method takes at most one `Instant`.

**Rules:** design §2.5, §2.6, §3.4: converters and tests are exempt from the rule on event-time constructors.

**Done when:**
- [ ] The rules pass on the code.
- [ ] Each deliberate, uncommitted violation fails the build with a message that names it: a second writer of `issuedAt`, a field initializer as a second writer, a `new IssuedAt(…)` outside `Card.issue`, a field of `entity` written by another class, a write to `version`, a domain method with two `Instant` parameters.

**Known pitfalls (to verify):**
- A field initializer and the no-argument constructor are writers in the bytecode: a write-once field has no initializer, and the no-argument constructor assigns nothing.

---

### Task 10: The user's lifecycle
Commit: `feat(user): add the user's lifecycle`

**Goal:** every remaining method of `User` in §2.3, with its rules and code.

**Scope:** `changeRole`, `changePassword`, `suspend`, `reactivate`; the code `user.invalid_status_transition`; move `aSuspendedUserIsIssuedNoCard` from `MappingIT` to `UserTest`, made suspended through `suspend`.

**Rules:** design §2.3, §2.5: setting a value is not a lifecycle transition; an event method sets its time to exactly `now` and changes no other field.

**Done when (R22):**
- [ ] `changeRole` to the role the user has changes nothing.
- [ ] `changePassword` sets the hash and `passwordChangedAt` to exactly `now`, and nothing else; a `now` before the last `passwordChangedAt` is a defect.
- [ ] `suspend` of a suspended user and `reactivate` of an active one are refused with `user.invalid_status_transition`.
- [ ] The `UPDATE` after `suspend`, caught by the statement recorder, sets exactly `password_hash`, `role`, `status`, `password_changed_at` and `version`.

---

### Task 11: The card's lifecycle and money
Commit: `feat(card): add the card's lifecycle and money`

**Goal:** every remaining method of `Card` in §2.3, with its rules and codes.

**Scope:** `CardStatus`, `status(today)`, `block`, `activate`, `requireDebitable`, `requireCreditable`, `debit`, `credit`, `close`, `sameIssue`, `isHeldBy`; the codes `card.not_active`, `card.not_blocked`, `card.insufficient_funds`, `card.balance_limit_exceeded`, `card.has_balance`, `transfer.non_positive_amount`.

**Rules:** design §2.3, §2.4, §2.5, #148: check, then change; `requireCreditable` checks the limit through a method of `Money` that throws nothing, never through `plus`.

**Done when (R1, R2, R22):**
- [ ] `status` gives `EXPIRED` from the day after the expiry month, over `BLOCKED` too, and the state otherwise.
- [ ] `block` and `activate` refuse every status but the one they leave, an expired card included.
- [ ] A refused `debit` or `credit` leaves the balance as it was; a zero or negative amount, too little money and a balance above the maximum each give their code; a credit up to the exact maximum passes, one kopeck more is `card.balance_limit_exceeded`.
- [ ] `close` sets `closedAt` to exactly `now` and nothing else; a balance gives `card.has_balance`; a `now` before `issuedAt` and a second close are defects.
- [ ] `sameIssue` holds for the same cardholder and initial balance with the expiry date absent or equal, and fails otherwise.
- [ ] The `UPDATE` after `block`, caught by the statement recorder, sets exactly `state`, `balance`, `closed_at` and `version`.
- [ ] `entity` meets its coverage threshold.

---

### Task 12: Close the phase
Commit: `docs(design): mark the domain model delivered`

**Goal:** phase 2 is delivered, and the checks that follow the phases require its evidence.

**Scope:**
- design §11.2: phase 2 set to `delivered`; the traceability test now requires R1, R2, R3, R16 and R22;
- the checks of §11.3 for phase 2 recorded: the mapping in its row of Task 7, PIT by Task 3;
- CLAUDE.md: commands and gotchas confirmed in this phase;
- the ledger's carry-forward lines moved into "Carried to later phases" below;
- the pull request, merged with a merge commit once all CI jobs pass.

**Done when:**
- [ ] `make verify` and `make smoke` pass with phase 2 delivered.
- [ ] The pull request is green and merged with a merge commit. It is the first pull request under the ruleset of `main`, which has `require_extra_approval_for_unattributed_changes` on: whether it asks for an approval the author cannot give is checked, and the ruleset is changed only by the author.

---

## Carried to later phases

Found while planning or building phase 2 and owned by a later plan, which takes each line over.

**Phase 3**
- The HTTP mapping of the domain codes, an exhaustive `switch` over their enumeration in `exception`; `ErrorCatalogTest` then reads that mapping instead of its own `statusOf`.
- MapStruct between typed identifiers and `UUID`, proved by the first mapper (#147).
- The generator of UUID version 7, with the first service that creates an aggregate.

**Phase 4**
- `bank.card.bin`, `bank.card.max-number-attempts` and the `RandomGenerator` bean, with the service that issues a card.
- Every card has its hash row, tested through the service that issues it (§6.3).

**Phase 5**
- `@Version` together with `@Immutable` on `Transfer`, proved by its first mapping (#147).
