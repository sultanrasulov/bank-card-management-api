# Bank Card Management API — Design

Status: **approved**, at the end of phase 0. Later changes follow the rule below.

A section marked *reviewed* is frozen: it changes only together with a row in the decision log (§15) that is marked *Changed* and says what changed and why. The rule applies to what the repository already holds; the history before it is in git.

| Section | State |
|---|---|
| 1. Goal and scope | **written, reviewed** |
| 2. Domain model | **written, reviewed** |
| 3. Architecture | **written, reviewed** |
| 4. HTTP API | **written, reviewed** |
| 5. Security | **written, reviewed** |
| 6. Persistence | **written, reviewed** |
| 7. Configuration and logging | **written, reviewed** |
| 8. API documentation | **written, reviewed** |
| 9. Build, run, CI | **written, reviewed** |
| 10. Testing strategy | **written, reviewed** |
| 11. Delivery phases | **written, reviewed** |
| 12. Requirements traceability | **written, reviewed** |
| 13. Revisit triggers | **written, reviewed** |
| 14. Approaches | **written, reviewed** |
| 15. Decision log | **written, reviewed** |

## 1. Goal and scope

A REST backend for managing bank cards: admins issue and manage cards and users, cardholders view their cards and move money between them. It is a hiring assignment; the assignment and its starter repository are the only sources of requirements.

### 1.1 Requirements

Each requirement of the assignment has a stable number. A requirement the assignment states twice has one number. Section 12 traces every number to its evidence.

**Cards**

| # | Requirement |
|---|---|
| R1 | A card has a number, a cardholder, an expiry date, a status and a balance |
| R2 | The status is one of: active, blocked, expired |
| R3 | The card number is stored encrypted and shown only as a mask: `**** **** **** 1234` |

**Access**

| # | Requirement |
|---|---|
| R4 | Authentication with Spring Security and JWT |
| R5 | Two roles, `ADMIN` and `USER`, with role-based access |

**Admin**

| # | Requirement |
|---|---|
| R6 | Creates, blocks, activates and deletes cards |
| R7 | Manages users |
| R8 | Sees all cards |

**User**

| # | Requirement |
|---|---|
| R9 | Views their own cards, with search and pagination |
| R10 | Requests a block of their card |
| R11 | Transfers money between their own cards |
| R12 | Views the balance |

**API**

| # | Requirement |
|---|---|
| R13 | CRUD for cards |
| R14 | Filtering and pagination |
| R15 | Validation and error messages |

**Security**

| # | Requirement |
|---|---|
| R16 | Data encryption |

**Persistence**

| # | Requirement |
|---|---|
| R17 | PostgreSQL or MySQL |
| R18 | Liquibase migrations in `src/main/resources/db/migration` |

**Documentation**

| # | Requirement |
|---|---|
| R19 | Swagger UI and an OpenAPI specification in `docs/openapi.yaml` |
| R20 | A `README.md` with instructions to run the service |

**Delivery**

| # | Requirement |
|---|---|
| R21 | Docker Compose for the development environment |
| R22 | Unit tests of the key business logic |
| R23 | Java 17 or later, Spring Boot, Spring Data JPA, Docker |
| R24 | Code lives in the starter's directories; the starter's temporary `README_*.md` files are deleted |
| R25 | The project is submitted as a public git repository |

### 1.2 How the assignment is read

Where the assignment leaves a choice, the design reads it so:

| Requirement | Reading | Decision or section |
|---|---|---|
| R2 "expired" | Derived from the expiry date, never stored | #16 |
| R5 "role-based access" | Two roles without hierarchy: an admin manages, a user holds cards; neither uses the other's endpoints | #44 |
| R6 "creates" | An admin issues a card to a cardholder whose role is `USER`, with an initial balance | #14, #18, #44 |
| R6 "deletes" | The card is closed: it disappears for everyone, its transfers stay | #19 |
| R7 "manages users" | Register, change role and password, suspend, reactivate | #9, #11 |
| R8 "all cards" | Every open card of every cardholder, with filters and pages; a closed card is shown to no one | #19 |
| R9 "search" | Filters by status and by the last four digits, sorting, pages | #54 |
| R10 "requests a block" | A block request an admin approves or rejects | #21 |
| R11 "own cards" | Both cards held by the caller, both active | #23 |
| R12 "the balance" | The balance of one of the caller's cards | §4 |
| R13 "CRUD" | Create: issue. Read: one card and the lists of R8 and R9. Update: block and activate. Delete: close. The number, cardholder, expiry date and balance are never edited; the balance moves only through transfers | #14, #18, #19, #23 |
| R14 "filtering and pagination" | Every list is paged with a bounded page size; each list's filters are set in §4 | §4 |
| R16 "data encryption" | The card number is encrypted at rest and found through a keyed hash; passwords are stored as one-way hashes, not encrypted; TLS belongs to a deployment (§1.4) | #14, #27, §5 |
| R17 "PostgreSQL or MySQL" | PostgreSQL | #53 |

### 1.3 Success criteria

- From a clean clone, `docker compose up --build`, with the development-only values of `.env.example`, starts PostgreSQL and the service, applies the migrations and serves Swagger UI (§7); the README's walkthrough runs as written, and CI runs it (§9).
- Every requirement of §1.1 has evidence (§12), and CI is green on `main`.
- Each grading criterion of the assignment has evidence a reviewer can verify:

| Graded on | Evidence |
|---|---|
| Fit to the requirements | Tests tagged with requirement numbers, and a test that fails when a requirement has neither a tagged test nor named evidence elsewhere (§12) |
| Clean architecture | ArchUnit rules in the build (§3, §10) |
| Security | §5; CodeQL on GitHub, FindSecBugs in the build and an image scan in CI (§9) |
| Error handling | One problem+json format for every error, tested per error (§4) |
| Test coverage | JaCoCo thresholds in the build (§10) |
| OOP and levels of abstraction | The domain model (§2), unit-tested on real objects |

### 1.4 Out of scope

Things a reader of the assignment might expect and will not find:

- self-registration of users (#9);
- refresh tokens and sign-out (#25);
- top-ups, withdrawals, several currencies (#18, §2.9);
- card reissue, and payout of a balance left on an expired card (#20);
- a check of passwords against a list of common or compromised ones, and passwords above 72 bytes in UTF-8 (#171);
- a production deployment, TLS included: Docker Compose serves development, as the assignment asks.

## 2. Domain model

### 2.1 Ubiquitous language

One term per concept, used the same way in code, tests, the API and documents. Framework vocabulary (`enabled`, `principal`, `authority`, `createdAt`, `entity`) stays inside the adapters; the domain speaks the language of banking.

| Term | Meaning |
|---|---|
| **User** | An account: username, role and status |
| **Role** | `ADMIN`, a bank employee, or `USER`, a customer |
| **User status** | `ACTIVE` or `SUSPENDED` |
| **Register** | An admin creates a user |
| **Suspend / Reactivate** | An admin takes a user's access away and gives it back |
| **Cardholder** | The user a card is issued to |
| **Card number** (aka **PAN**) | 16 digits with a valid Luhn check digit. Never leaves the system in full |
| **Masked number** | `**** **** **** 1234`, the only form of a card number in the API |
| **Last four** | The last four digits of the card number; the mask and the search use them |
| **Expiry date** | A month and a year. The card is valid through the last day of that month |
| **Card state** | What is stored: `ACTIVE` or `BLOCKED` |
| **Card status** | What is shown: `ACTIVE`, `BLOCKED` or `EXPIRED`, derived from the card state, the expiry date and the business date |
| **Balance** | The money on the card, never negative |
| **Issue** | An admin issues a card to a cardholder with an initial balance |
| **Block / Activate** | An admin moves a card from `ACTIVE` to `BLOCKED` and back |
| **Close** | An admin closes a card. A closed card no longer exists for anyone; transfers that name it stay in the history |
| **Transfer** / **Execute** | An executed movement of money between two cards of the same cardholder |
| **Idempotency key** | A UUID the client chooses for one card issue or one transfer; repeating the request with the same key returns the same card or transfer instead of creating another |
| **Block request** / **Submit** | A cardholder's request to block one of their cards |
| **Decision** | The outcome of a block request: **approve**, **reject** or **cancel** |
| **Business date** | "Today" in the bank's time zone |

Where the domain renames the assignment's words, so a reader of the assignment finds them in the code:

| The assignment says | The domain says |
|---|---|
| owner | cardholder |
| creates a card | issues a card |
| deletes a card | closes a card |
| requests blocking | submits a block request |
| manages users | registers, suspends and reactivates users; changes their role and password |

`version` is not a domain term. It is a technical field for optimistic locking (§2.8).

### 2.2 Value objects

Every value object is an immutable `record` that validates itself in its constructor and never accepts `null`.

**Identifiers**: one type per aggregate, so an identifier of one kind cannot be passed where another is expected.

| Type | Rules |
|---|---|
| `UserId`, `CardId`, `TransferId`, `CardBlockRequestId` | Wrap a `UUID`; reject `null` and the nil UUID (shared helper `Ids`); implement `Serializable`, as JPA requires of a primary key class. The application service creates them (UUID version 7); the domain never generates an identifier. They map as basic types of Hibernate (§2.8, #152) |

**Values**

| Type | Holds | Rules and behavior |
|---|---|---|
| `Money` | `BigDecimal`, scale 2 | `parse(String)` accepts only the text form `PATTERN`, `^\d{1,17}(\.\d{1,2})?$`, and then the rules below, so the API's validation and its documented pattern come from this type. Not negative and at most `99 999 999 999 999 999.99`, the largest value `NUMERIC(19,2)` holds, so an oversized amount is a 400, never a database error; at most two fraction digits, never rounded (`10.005` is invalid); `plus` and `minus`, whose result outside that range is a defect (#148), since `Card` checks the balance limit and the funds before it adds or subtracts; `isZero`, `isPositive`, comparison. The currency is implied (RUB) |
| `CardNumber` | 16 digits | Format and Luhn check digit; `generate(bin, random)` draws the digits after the bank's prefix and appends the check digit, so the Luhn rule lives in this one type; `lastFour()`, `masked()`. `toString()` returns the mask, so a card number cannot reach a log by accident. A number out of rule is a defect (#148): no client sends one, and one comes only from the generator or a decryption |
| `ExpiryDate` | `YearMonth` | `isExpiredOn(LocalDate)`; `defaultFor(issueDate)` is the issue month plus four years |
| `Username` | string | Normalized to lower case with `Locale.ROOT` (a locale-sensitive conversion turns `I` into a dotless `ı` under a Turkish locale), then 3 to 50 characters from `[a-z0-9._-]`. `Admin` and `admin` are the same user; the login normalizes through the same type |
| `IdempotencyKey` | `UUID` | Rejects `null` and the nil UUID. Chosen by the client; unique among cards, and unique per cardholder among transfers |
| `Password` | string | A password as a person types it, before hashing. Normalized to NFKC, then at least 15 characters, counted as Unicode code points, and at most 72 bytes in UTF-8; a string that is not well-formed UTF-16, such as one with a lone surrogate, is refused (`password.invalid`, §4.1, #171). `toString()` hides the value. It never reaches the database: the encoder turns it into a `PasswordHash` (#159) |
| `PasswordHash` | string | Not blank; a blank one is a defect (#148), since only the security adapter's encoder makes one. `toString()` hides the value. The domain never hashes or compares passwords; the encoder that `security` assembles does, called by the services through Spring Security's `PasswordEncoder` interface and by the login (#159) |

**Event times**: one type per business event, so one moment cannot be assigned to another.

| Type | Event |
|---|---|
| `sealed interface EventTime` | The common contract: `Instant value()`, `isBefore(EventTime)`. The list of permitted types is closed |
| `RegisteredAt`, `PasswordChangedAt`, `IssuedAt`, `ClosedAt`, `ExecutedAt`, `RequestedAt`, `DecidedAt` | A user registered, a password set, a card issued, a card closed, a transfer executed, a block request submitted, a block request decided |

**Composite**

| Type | Holds | Why |
|---|---|---|
| `Decision` | `outcome` (`APPROVED`, `REJECTED` or `CANCELLED`), `decidedBy: UserId`, `decidedAt: DecidedAt` | A decision exists whole or not at all, so a request cannot be "approved" without a decider or a time |

**Enumerations**: `Role`, `UserStatus`, `CardState`, `CardStatus` (derived), `Outcome`, `BlockRequestStatus` (derived).

### 2.3 Aggregates

Four aggregates and one domain service, `FundsTransfer`. Aggregates refer to each other only by typed identifier, never by object reference.

An aggregate whose rules decide whether another aggregate may come into being creates it (aggregate as factory): a user issues their card, a card submits its block request. The created aggregate's own factory is package-private in `entity`, so the application service cannot skip the owner's checks, and no domain method relies on "the service has checked".

Creating changes the owner even though none of its fields does: its rules allowed the new aggregate. Optimistic locking only checks rows that are written, so an owner that is merely read would let a concurrent change slip past (write skew under PostgreSQL's default `READ COMMITTED`):

- admin A promotes user X after checking X holds no open card, while admin B issues X a card because X is still a `USER`; neither transaction writes the other's row, both commit, and an admin holds a card;
- a cardholder submits a block request on an active card while an admin closes that card and cancels the requests it can see; a pending request is left on a closed card;
- an admin suspends X while another issues X a card; a suspended user receives a card.

So the application service loads the owner with `LockModeType.OPTIMISTIC_FORCE_INCREMENT`: `User` for `issueCard`, `Card` for `requestBlock`. The owner's version grows at commit, the concurrent change meets a stale version, and one of the two transactions gets 409 instead of a broken invariant. It is one `@Lock` on a repository method and needs no lock ordering. A race test for each case is part of phases 4 and 6.

#### User

| Field | Type | Notes |
|---|---|---|
| `id` | `UserId` | |
| `username` | `Username` | Unique; never changes after registration |
| `passwordHash` | `PasswordHash` | |
| `role` | `Role` | |
| `status` | `UserStatus` | |
| `registeredAt` | `RegisteredAt` | |
| `passwordChangedAt` | `PasswordChangedAt` | When the password was last set: at registration, then at every change. Revocation follows the hash, not this moment (§5.2, #180) |
| `version` | `Long` | Technical (§2.8) |

| Method | Requires | Otherwise |
|---|---|---|
| `register(id, username, passwordHash, role, now)` | valid value objects; sets `registeredAt` and `passwordChangedAt` from `now` | invalid |
| `issueCard(cardId, idempotencyKey, number, expiryDate?, initialBalance, now, today)` returns `Card` | role is `USER`; status is `ACTIVE` | conflict (`CardholderNotCustomer`, `CardholderNotActive`) |
| `changeRole(role)` | — sets the value; the same role again changes nothing | — |
| `changePassword(passwordHash, now)` | `now` not before `passwordChangedAt`; sets the value and `passwordChangedAt` | defect |
| `suspend()` | status is `ACTIVE` | conflict |
| `reactivate()` | status is `SUSPENDED` | conflict |

`changeRole` and `changePassword` set a value; they are not lifecycle transitions. Setting the role a user already has is allowed and changes nothing, matching HTTP `PUT`. The strict rule of #22, where an action invalid in the current state is a conflict, applies to lifecycle actions: `block`, `activate`, `suspend`, `reactivate`, `close` and the decisions on a block request.

Rules that span users, checked by the application service because they need the repository. The role rules below fire only when the role actually changes; setting `ADMIN` on an admin neither checks for the last admin nor takes its lock.

- An admin cannot suspend or demote themselves, nor set their own password through the admin's endpoint: every user changes their own password only by giving the current one (§4.2).
- The last `ACTIVE` admin cannot be suspended or demoted. The service locks the admins' rows (`FOR UPDATE`) while it checks, so two admins cannot demote each other at the same moment.
- A user who holds an open card cannot be promoted to `ADMIN` (conflict, `UserHoldsCards`). Demotion to `USER` has no condition.

Roles have no hierarchy: an `ADMIN` is a bank employee, not a customer with extra rights. Only a `USER` holds cards and uses the cardholder's endpoints; an admin can issue no card to themselves or to another admin, which also separates duties, since an admin sets the initial balance. Together with the promotion rule, "only customers hold cards" holds at all times, not only at issue.

Suspending a user does not touch their cards; an admin can still manage them.

#### Card

| Field | Type | Notes |
|---|---|---|
| `id` | `CardId` | |
| `cardholderId` | `UserId` | |
| `idempotencyKey` | `IdempotencyKey` | The key of the request that issued the card |
| `number` | `CardNumber` | Encrypted at rest (§5) |
| `lastFour` | string | Copied from the number at issue, for the mask and the search |
| `expiryDate` | `ExpiryDate` | |
| `state` | `CardState` | |
| `initialBalance` | `Money` | The balance at issue; never changes. With no top-ups (#18), the initial balances are the only source of money, so all balances always add up to all initial balances |
| `balance` | `Money` | |
| `issuedAt` | `IssuedAt` | |
| `closedAt` | `ClosedAt`, nullable | Set when the card is closed |
| `version` | `Long` | Technical (§2.8) |

| Method | Requires | Otherwise |
|---|---|---|
| `issue(id, cardholderId, idempotencyKey, number, expiryDate?, initialBalance, now, today)`, package-private, called only by `User.issueCard` | expiry date not in the past; `ExpiryDate.defaultFor(today)` when none is given; initial balance not negative | invalid |
| `status(today)` | — returns `EXPIRED` once the expiry date has passed, otherwise the state. `EXPIRED` wins over `BLOCKED` | — |
| `block(today)` | status is `ACTIVE` | conflict (`CardNotActive`) |
| `activate(today)` | status is `BLOCKED` | conflict (`CardNotBlocked`) |
| `requireDebitable(amount, today)` | status is `ACTIVE`; amount positive and not above the balance | invalid (`NonPositiveTransferAmount`); conflict (`CardNotActive`, `InsufficientFunds`) |
| `requireCreditable(amount, today)` | status is `ACTIVE`; amount positive; the new balance within the `Money` maximum | invalid (`NonPositiveTransferAmount`); conflict (`CardNotActive`, `BalanceLimitExceeded`) |
| `debit(amount, today)` | runs `requireDebitable` first, then changes the balance | as `requireDebitable` |
| `credit(amount, today)` | runs `requireCreditable` first, then changes the balance | as `requireCreditable` |
| `requestBlock(blockRequestId, requester, now, today)` returns `CardBlockRequest` | the requester holds the card; status is `ACTIVE` | not found (`CardNotFound`) for another user's card; conflict (`CardNotActive`) |
| `close(now)` | not closed; balance is zero; `now` not before `issuedAt`. Any status | conflict (`CardHasBalance`); defect for a closed card or a `now` before `issuedAt` |
| `sameIssue(cardholderId, initialBalance, expiryDate?)` | — true when the cardholder and the initial balance are equal and the expiry date is absent or equal: the request repeats the one that issued the card | — |
| `isHeldBy(UserId)` | — | — |

- Card numbers are unique. Persistence enforces it with a keyed hash of the number under a unique index (§6); the domain does not know the mechanism.
- A card number comes from `CardNumber.generate(bin, random)`. The source of randomness is passed in, like time: the domain owns neither the clock nor the random generator. Its type is `java.util.random.RandomGenerator`: production injects a `SecureRandom` bean (which implements it), tests pass `new SplittableRandom(42)`. A `SecureRandom` would not make tests repeatable: the Linux default, `NativePRNG`, only adds a seed to its entropy instead of replaying from it. The bank's prefix (BIN) comes from configuration.
- The application service first looks up the card with the request's idempotency key, whoever holds it: the caller is an admin, not the cardholder, so the key is unique among all cards. A repeat (`sameIssue`) returns the stored card and issues nothing; a different request under the same key, another cardholder included, is a conflict (`IdempotencyKeyReused`). Two repeats in flight at once both pass the look-up; one commits, and the other ends in a stale-version or unique-key conflict (the forced version increment of #47 happens at commit, after the insert), both answered as `request.concurrent_modification`; repeating it returns the stored card. The unique index on `idempotency_key` is the last guard (§6).
- The application service checks the keyed hash with `existsByNumberHash` and draws again, up to a fixed number of attempts. It cannot retry after a unique-index violation instead: the failed statement marks the transaction rollback-only. The unique index stays as the guard against a race, answered with 409.

#### Transfer

| Field | Type |
|---|---|
| `id` | `TransferId` |
| `cardholderId` | `UserId` |
| `idempotencyKey` | `IdempotencyKey` |
| `fromCardId` | `CardId` |
| `toCardId` | `CardId` |
| `amount` | `Money` |
| `executedAt` | `ExecutedAt` |

- A record of a fact: created only by its package-private factory `Transfer.record(id, cardholderId, idempotencyKey, fromCardId, toCardId, amount, now)`, which only `FundsTransfer` calls, and never changed afterwards.
- Invariants: the two cards differ (otherwise invalid, `SameCardTransfer`, checked by `Transfer.requireDifferentCards`); the amount is positive (otherwise invalid, `NonPositiveTransferAmount`, checked by `Transfer.requirePositive`).
- One idempotency key gives one transfer per cardholder: a unique index on `(cardholder_id, idempotency_key)` (§6). `Transfer.sameRequest(fromCardId, toCardId, amount)` tells a repeat of the request from a different request under the same key.
- Only executed transfers are recorded; failed attempts are not.

#### Domain service: FundsTransfer

Moving money changes two `Card` aggregates and belongs to neither, nor to the `Transfer` that records it; it is the textbook domain service (Evans, *Domain-Driven Design*, the funds transfer example). `FundsTransfer` is a stateless class in `entity`, with no Spring and no repository:

```java
public static Transfer execute(TransferId id, UserId cardholder, IdempotencyKey key,
                               Card from, Card to, Money amount,
                               Instant now, LocalDate today)
```

It checks everything first and changes state only when nothing can fail any more, so the operation is atomic in memory, not only through a database rollback. "Check, then change" holds inside a domain operation, here and in each aggregate method; where the application service coordinates several aggregates, as in approving a block request, the transaction gives atomicity (§2.7):

1. `Transfer.requireDifferentCards(from, to)` and `Transfer.requirePositive(amount)`;
2. both cards held by `cardholder`, otherwise not found (`CardNotFound`);
3. `from.requireDebitable(amount, today)` and `to.requireCreditable(amount, today)`;
4. only now `from.debit(amount, today)`, then `to.credit(amount, today)`; neither can fail after step 3;
5. returns `Transfer.record(…)`, whose invariants step 1 has already checked.

`debit` and `credit` run the same checks themselves, so a direct call is still guarded; the checks live in one place.

Every rule of money is therefore covered by plain unit tests on real `Card` objects, with no mocks. Two tests pin the atomicity: a unit test where the credit is refused and neither balance in memory has changed, and an integration test where the credit is refused and neither balance in the database has changed, with no `Transfer` row.

The application service keeps only the technical work:

1. rejects a transfer from a card to itself with `Transfer.requireDifferentCards`, before anything is loaded; checked later, a debit and a credit of one card could fail first with a misleading error such as insufficient funds;
2. loads and locks both cards in one query that already filters by holder and excludes closed cards, so another user's rows are never locked:

   ```sql
   SELECT … FROM cards
   WHERE id IN (:from, :to) AND cardholder_id = :holder AND closed_at IS NULL
   ORDER BY id
   FOR UPDATE
   ```

   The SQL is schematic: Hibernate renders `PESSIMISTIC_WRITE` on PostgreSQL as `FOR NO KEY UPDATE` (§6.4). PostgreSQL locks the rows in the order it returns them, so `ORDER BY id` keeps two opposite transfers from deadlocking. Fewer than two rows is "not found";
3. looks up a transfer of this cardholder with this idempotency key, before step 2 and again after it: a repeat of the same request (`Transfer.sameRequest`) returns the stored transfer and changes nothing; a different request under the same key is a conflict (`IdempotencyKeyReused`). The first look-up answers a repeat even after a card has been closed; the second sees a duplicate committed while this request waited for the locks, because the same request names the same cards and so waits on the same rows;
4. calls `FundsTransfer.execute`, whose ownership check stays as the second line of defense; both lines answer "not found";
5. saves the `Transfer`.

A transfer changes two aggregates in one transaction. That breaks the "one aggregate per transaction" guideline on purpose: money needs strong consistency, and both cards belong to the same cardholder.

#### CardBlockRequest

| Field | Type | Notes |
|---|---|---|
| `id` | `CardBlockRequestId` | |
| `cardId` | `CardId` | |
| `requestedBy` | `UserId` | |
| `requestedAt` | `RequestedAt` | |
| `decision` | `Decision`, nullable | `null` while the request is pending |
| `version` | `Long` | Technical (§2.8) |

| Method | Requires | Otherwise |
|---|---|---|
| `submit(id, cardId, requestedBy, now)`, package-private, called only by `Card.requestBlock` | — the card has checked its holder and status | — |
| `status()` | — returns `PENDING` without a decision, otherwise the decision's outcome | — |
| `approve(adminId, now)` | pending; `now` not before `requestedAt` | conflict (`BlockRequestAlreadyDecided`); defect for a `now` before `requestedAt` |
| `reject(adminId, now)` | pending; `now` not before `requestedAt` | conflict (`BlockRequestAlreadyDecided`); defect for a `now` before `requestedAt` |
| `cancel(adminId, now)` | pending; `now` not before `requestedAt` | conflict (`BlockRequestAlreadyDecided`); defect for a `now` before `requestedAt` |

- One pending request per card. This rule needs the repository, so the application service checks it before `requestBlock`, and a partial unique index on pending requests guards against a race (§6).
- `approve`, `reject` and `cancel` record the decision through one private method, `decide(outcome, adminId, now)`.
- To approve, the application service calls `card.block(today)` first and `request.approve(adminId, now)` second, in one transaction. The card itself then refuses a card that is no longer `ACTIVE`: a request whose card has expired or been blocked meanwhile cannot be approved (409, `CardNotActive`), and the admin can only reject it.
- Approval coordinates two aggregates, so its atomicity comes from the transaction, the application service being its boundary, not from "check, then change". An integration test pins it: when the second step is refused, the first step's change is not in the database. A unit test cannot show this, because the database provides it, not the domain.
- When an admin blocks a card directly, its pending request is approved; when an admin closes a card, its pending request is cancelled. Both happen in the same transaction as the card change, in the application service; there are no domain events.

### 2.4 Lifecycles

```
Card        issue
              │
              ▼        block
           ACTIVE ─────────────► BLOCKED
              ▲                     │
              └──────activate───────┘

           expiry date passed (from any state)   ──► EXPIRED   derived, final
           balance zero       (from any status)  ──► closed    no longer exists

User       ACTIVE ──suspend──► SUSPENDED ──reactivate──► ACTIVE

Block      PENDING ──decide──► APPROVED | REJECTED | CANCELLED   all final
request
```

### 2.5 Protecting state

Two threats, each closed by its own layers:

| Threat | Example | Closed by |
|---|---|---|
| **Mix-up**: a value lands in a field or parameter meant for another | `submit(cardId, userId, …)` with the arguments swapped; `this.closedAt = this.issuedAt` | Distinct types for identifiers and event times: the code does not compile |
| **Overwrite**: a field fixed at creation changes later | a second method assigns `issuedAt`; an `UPDATE` rewrites `cardholder_id` | One writer per write-once field; state checks on that writer; `updatable = false` in the mapping; database constraints |

| Rule | How it holds |
|---|---|
| A write-once field has exactly one writer | ArchUnit, on bytecode: every field of type `*Id`, `IdempotencyKey`, `EventTime`, `CardNumber`, `ExpiryDate` or `Username`, and `lastFour` and `initialBalance`, has no second writer: at most one method or constructor of its class writes it, the private constructor its factory calls or its event method. A field initializer counts as a write in every constructor. That the one writer exists is shown by NullAway for a field set at creation and by the unit test of its event method for one set later. `passwordChangedAt` is the one exception: `register` sets it and every `changePassword` sets it again (#80) |
| An event time is made only by its event | ArchUnit: `new IssuedAt(…)` is called or referenced (`IssuedAt::new`) only in `Card.issue`, `new ClosedAt(…)` only in `Card.close`, `new PasswordChangedAt(…)` only in `User.register` and `User.changePassword`, and so on for every `EventTime`; converters and tests are exempt |
| A mutable field changes only through the aggregate's behavior | No setters; ArchUnit: fields in `entity` are written only by methods of their own class |
| The domain stays plain Java | ArchUnit: classes in `entity`, `FundsTransfer` included, depend on no Spring type; `jakarta.persistence` and `org.hibernate.annotations` are allowed |
| The single writer cannot run twice | State checks: deciding a decided request is a conflict; closing a closed card is a defect (#148), since no query returns a closed card (§6.4) |
| A refused operation leaves nothing half-done | `FundsTransfer` checks everything before the first change (§2.3); every domain error is unchecked and rolls the whole use case back (§2.7); a unit test and an integration test pin a refused credit |
| A field fixed at creation never reaches an `UPDATE` | `@Column(updatable = false)` on `id`, `username`, `registeredAt`, `cardholderId`, `number`, `lastFour`, `expiryDate`, `initialBalance`, `issuedAt`, `idempotencyKey`, `executedAt`, `cardId`, `requestedBy`, `requestedAt`. Forbidden on `closedAt` and `decision`: they are written by an `UPDATE` after creation |
| Invalid combinations cannot be represented | `Decision` exists whole or not at all; `EXPIRED` cannot be stored |
| `version` is never written by code | Only Hibernate writes it, through reflection; ArchUnit: zero writers |
| Mapping to DTOs loses nothing silently | A mapper written by hand builds each response record through its canonical constructor, so a component left unset does not compile (#165) |
| Last line of defense | Database constraints repeat the invariants (§6), for example `balance >= 0`, `closed_at >= issued_at`, `decided_at >= requested_at` |

Every event time maps through one abstract converter, so each concrete converter is three lines:

```java
public abstract class EventTimeConverter<T extends EventTime> implements AttributeConverter<T, Instant> {
    private final Function<Instant, T> wrap;

    protected EventTimeConverter(Function<Instant, T> wrap) { this.wrap = wrap; }

    @Override public Instant convertToDatabaseColumn(T time) { return time == null ? null : time.value(); }
    @Override public T convertToEntityAttribute(Instant value) { return value == null ? null : wrap.apply(value); }
}

@Converter(autoApply = true)
public final class IssuedAtConverter extends EventTimeConverter<IssuedAt> {
    public IssuedAtConverter() { super(IssuedAt::new); }
}
```

Hibernate must resolve `T` through the subclass; the first integration test of phase 2 checks it (§2.8). A typed identifier maps as a basic type of its own instead, the mapping §2.8 settles (#152).

The limit, stated honestly: types stop an accident, not a deliberate unwrap. `new ClosedAt(issuedAt.value())` compiles. The constructor rule above confines it to the one writer, and a unit test per event method pins the writer itself: `close(now)` sets `closedAt` to exactly `now` and changes no other field.

Two values of one type side by side are a signal. References to different things get different types. A pair that forms one concept becomes one value object with an order invariant, for example a future date-range filter is `DateRange(from, to)` with `from ≤ to`, never two loose dates. Moments of different events come from one `now` per method.

### 2.6 Time

| Rule | How it holds |
|---|---|
| One source of "now" | A `Clock` bean that ticks in microseconds, because PostgreSQL `timestamptz` keeps microseconds and a nanosecond `Instant` would not survive a round trip |
| Nothing bypasses the clock | ArchUnit forbids `Instant.now()`, `LocalDate.now()`, `LocalDateTime.now()`, `ZonedDateTime.now()`, `OffsetDateTime.now()` and `System.currentTimeMillis()` outside the clock configuration |
| One moment per method | ArchUnit: a domain method takes at most one `Instant`; it wraps it in the right `EventTime` itself |
| The domain never reads the clock | The application service reads the clock once per use case, `now = clock.instant()`, and derives `today = LocalDate.ofInstant(now, zone)` from that same instant. Two separate reads could fall on either side of midnight, so `now` and `today` would name different days. An identifier the use case creates takes its time from that same `now` (#160) |
| Business date | `today` in the bank's time zone, `Europe/Moscow` by default, configurable |
| Storage | `timestamptz` in UTC; no `DEFAULT now()` in the database, no `@CreationTimestamp`, no `@CreatedDate` |

### 2.7 Errors

A domain error is one exception, the final class `DomainException`, which carries a value of the enumeration of domain codes. Each value holds a stable machine-readable `code`, for example `card.insufficient_funds`, and its category; the names below are those values (`CardNotActive` is `CARD_NOT_ACTIVE`). The exception's one constructor takes only that value: its message is the code, so it can quote no input, and it wraps no cause. Section 4 maps categories to HTTP statuses and problem+json (#148).

`DomainException` extends `RuntimeException`. Spring rolls a transaction back on unchecked exceptions only, so any domain error undoes the whole use case; a checked one could commit a half-done transfer. Two rules keep it so:

- ArchUnit: no class in `entity` declares or throws a checked exception, and every exception in `entity` extends `DomainException`;
- an application service never catches an exception inside `@Transactional`; errors travel to the HTTP boundary (§4), which maps them. Catching goes wrong in one of two ways:
  - **a domain error** from an entity method is a plain Java call that passes no Spring proxy, so nothing marks the transaction. Caught, the transaction commits, and dirty checking writes everything changed before the error: a silent partial write. In an approval, `card.block()` has run when `request.approve()` fails, and the card would be blocked with no decision on the request;
  - **a JPA error** at flush (a broken constraint, a stale version) marks the transaction for rollback, as JPA requires, and so does an exception that crosses a nested `@Transactional` proxy. Caught, the commit fails with `UnexpectedRollbackException`, and the real error is lost.

  ArchUnit enforces it: classes in `service` contain no try/catch block at all (`JavaCodeUnit.getTryCatchBlocks()`). Services need none: a card number is drawn again after an `exists` check, races are caught by the database, and errors are translated at the HTTP boundary. The rule reads the exception table of the bytecode, so `try`-with-resources and `finally` count as well; a hit on code with no visible `catch` comes from one of them.

  A unique violation in a race (a duplicate username, a second pending block request, a repeated card-number hash, a reused idempotency key) therefore reaches the HTTP boundary as a database error, which translates it by constraint name (§4, §6).

| Category | When | Errors |
|---|---|---|
| **Invalid** | The input is wrong whatever the state | `Money`, `Username`, `Password` or an identifier out of rule; an expiry date in the past; `SameCardTransfer`; `NonPositiveTransferAmount`; `WrongCurrentPassword` |
| **Not found** | The object does not exist, is closed, **or belongs to someone else** | `CardNotFound`, `UserNotFound`, `TransferNotFound`, `BlockRequestNotFound` |
| **Conflict** | The action is impossible in the current state | `CardNotActive`, `CardNotBlocked`, `InsufficientFunds`, `BalanceLimitExceeded`, `CardHasBalance`, `CardholderNotActive`, `CardholderNotCustomer`, `UserHoldsCards`, `DuplicateUsername`, `InvalidUserStatusTransition`, `LastActiveAdmin`, `SelfModification`, `PendingBlockRequestExists`, `BlockRequestAlreadyDecided`, `IdempotencyKeyReused` |

A concurrent change that meets a stale version (§2.3, §2.8) is also a conflict: the request lost a race and may be retried.

A broken time invariant (a close before the issue, a decision before the request) is a defect in the program, not a user error, and so is every error no client can cause (#148): a `CardNumber` out of rule, closing a closed card, a result of `Money.plus` or `Money.minus` outside its range, a blank `PasswordHash`. A defect is an `IllegalStateException` or an `IllegalArgumentException`, which the API reports as 500.

### 2.8 Technical fields

| Aggregate | Field | Why |
|---|---|---|
| Every aggregate | `version: Long` | Optimistic locking (`@Version`): a concurrent change fails instead of silently overwriting another, and an owner can be force-incremented (§2.3). The wrapper type matters: identifiers are assigned before saving, so Spring Data tells a new aggregate by its `null` version and calls `persist`; a primitive `long` would make it fall back to the identifier and `merge`, with an extra `SELECT` |
| `Transfer` | `@Immutable` (`org.hibernate.annotations`) | A transfer is insert-only; Hibernate never issues an `UPDATE` for it. Its version only marks it new |

One rule covers all four aggregates, and the domain needs no Spring Data type to be persisted.

A conflicting version reaches the client as 409 (§4).

Typed identifiers are the main technical bet of this model, so the **first integration test of phase 2** proves, on Hibernate 7 against PostgreSQL, that all of these work together; a point whose classes arrive in a later phase is proved by the first test of that phase (#147):

- one type in both roles: `UserId` is the identifier of `User` and a reference in `Card.cardholderId`;
- references to other aggregates (`cardholderId: UserId`), and event times through `EventTimeConverter` subclasses;
- derived queries (`findByCardholderId(UserId)`) and `Specification` filters on these fields;
- sorting and paging by `id`;
- `JpaRepository<Card, CardId>`;
- `persist` without an extra `SELECT` through the `null` version, and `OPTIMISTIC_FORCE_INCREMENT` on a read-only owner;
- typed identifiers and the `UUID` of the DTOs, with the first mapper, written by hand (phase 3, #165);
- `@Version` together with `@Immutable` on `Transfer`, with its first mapping (phase 5).

The first point is the risky one. A type annotated `@Embeddable` is embedded wherever it appears, and an auto-applied converter never reaches an embeddable, so "`@EmbeddedId` in `User`, converter in `Card`" cannot both hold. The test tries the mappings in this order and keeps the first that passes every point:

| # | Mapping | Trade-off |
|---|---|---|
| a | The identifier is a basic type everywhere: `@Id` with a converter or a registered Hibernate `JavaType`, and the same converter on references | One mapping for both roles. Both are Hibernate extensions (JPA forbids converters on `@Id`); whether Hibernate 7 accepts them is what the test finds out |
| b | The identifier is embeddable everywhere: `@EmbeddedId` in its aggregate, `@Embedded` with `@AttributeOverride(name = "value", column = @Column(name = "cardholder_id"))` on references | Guaranteed by the JPA specification; only the references are wordier |
| c | Plain `UUID` in the entities (§13) | The last resort |

**Outcome (#152).** Mapping (a) holds, through a registered `JavaType`. Hibernate 7 takes no attribute converter on `@Id`: an auto-applied one is not applied there, and the identifier falls back to a serialized value (`Schema validation: wrong column type encountered in column [id] in table [cards]; found [uuid (Types#OTHER)], but expecting [bytea (Types#VARBINARY)]`); an explicit `@Convert` is refused (`'AttributeConverter' not allowed for attribute 'id' annotated '@jakarta.persistence.Id'`). One `JavaType` per typed identifier, `UserId`, `CardId` and `IdempotencyKey`, stores it as `uuid` and makes it a basic type wherever it appears, as an aggregate's identifier or as a reference. The types live in `repository` and reach Hibernate through the Java service loader (`META-INF/services/org.hibernate.boot.model.TypeContributor`), so `entity` names no Hibernate type and no converter of its own for an identifier.

### 2.9 Not modeled

- **Account.** In a real bank the balance belongs to an account and the card is linked to it. The assignment puts the balance on the card, and the model follows it.
- Several currencies, top-ups and withdrawals, fees and limits, transfers to other people's cards, card reissue.
- A user withdrawing their own block request; a log of failed transfers; automatic locking of a user after failed logins (`LOCKED`); renaming a user.
- Domain events; `ETag` and `If-Match` for HTTP clients.

## 3. Architecture

One Maven module, one deployable service. The code lives in the starter's packages under `com.example.bankcards` (R24), and each package plays one role. Dependencies point toward the domain model in `entity`, which depends on nothing else in the application. A Java package enforces none of this by itself, so ArchUnit checks every rule of this section in the build (§3.4).

### 3.1 Packages

| Package | Role | Holds | May depend on (application packages; libraries where restricted) |
|---|---|---|---|
| `entity` | Domain model | The four aggregates, the value objects, the domain service `FundsTransfer`, the domain error (`DomainException` and the enumeration of domain codes with their categories, §2.7), and the converters that need nothing but the type they convert (`EventTimeConverter` and its subclasses, and the converters of `Money`, `ExpiryDate`, `Username` and `PasswordHash`) | No application package. Libraries: the JDK, `jakarta.persistence`, `org.hibernate.annotations`, `org.jspecify.annotations` |
| `service` | Application services | One class per area: users, cards, a cardholder's cards, transfers, block requests. Each public method is one use case and one transaction: it reads the clock, loads and locks through repositories, calls the domain and saves. Also the read models that need the business date (`CardView`) and the settings records the services need (`CardIssuingSettings`). Passwords are hashed and matched through Spring Security's `PasswordEncoder` interface (#159) | `entity`, `repository`, `util` |
| `repository` | Persistence adapter | Spring Data repositories, their locking queries, the Hibernate types of the typed identifiers (§2.8), and the converter that encrypts the card number, which needs a key | `entity`, `util` |
| `controller` | HTTP adapter | REST controllers. A controller validates the request, turns its `UUID`s and amounts into typed identifiers and value objects, calls one service method, or at login the login component of `security` (#168), and maps the result to a response. At `PUT /me/password` it first reserves the attempt with the throttle of `security`, after validation (#168) | `service`, `dto`, `entity`, `security` |
| `dto` | API contract | Request and response records with Bean Validation and OpenAPI annotations, the constraint annotations that build a value object (`@ValidMoney`) with their validators, and the mappers, written by hand, from the domain to the records (#165) | `entity`, `service` (for `CardView`) |
| `security` | Security adapter | The filter chain and its URL rules, issuing and decoding tokens, loading the user's role and status on every request (#12), the factory of the password encoder, which `config` calls with the configured cost (#159), the login with its read of the user by username (#168), the attempt throttle (§5.6), the current user that controllers receive, the settings record of tokens (`TokenSettings`), and the filters of the HTTP boundary that run before the chain: the request context with its line per request (#90) and the request size (#92), registered by `config` | `entity`, `repository` |
| `exception` | Error boundary | The `@RestControllerAdvice` that turns every error into problem+json (§4), the `ErrorController` that renders the container's `/error` in the same format, and the constraint translator (#52). The starter describes this package as the global handler and custom exceptions; this system's custom exceptions are domain errors and live with the model, so this package holds the handling | `entity`; the PostgreSQL driver in the translator only |
| `util` | Technical helpers | Cryptography without business rules: the AES-GCM cipher and the keyed hash (HMAC-SHA256) of card numbers; the generator of UUID version 7, which takes the use case's `now` and draws its random bits from a `SecureRandom` (#160). Plain Java objects built from a key or a random source | No application package. Libraries: the JDK, `org.jspecify.annotations` |
| `config` | Composition root | The configuration properties with their startup checks (#56); `@Bean` methods that build what the other packages need from them, including the `FilterRegistrationBean`s that place the filters of `security` before Spring Security's chain (order below `SecurityProperties.DEFAULT_FILTER_ORDER`, each for the dispatcher types where it acts: the request context for `REQUEST` and `ERROR`, the request size for `REQUEST`, #142); beans of JDK and library types (`Clock`, `RandomGenerator`, the OpenAPI description); the bootstrap of the first admin (#10), which calls `UserService` so the domain's rules and one transaction apply | Every package |

Names follow the role, and an acronym is written as a word (`Dto`, `Jwt`, `UserId`), as the Google Java Style Guide defines camel case. Classes in `dto` are named `<Action>Request` (`TransferRequest`), `<Resource>Response` (`CardResponse`, `PageResponse<T>`), `<Resource>Mapper`, or `Valid<Value>` with its `Valid<Value>Validator`; the package already says they transfer data, so no `Dto` suffix repeats it.

The root package holds only the application class. No package depends on `config` or on `controller`: the composition root wires the others, and the HTTP adapter is the outermost layer.

**Configuration reaches the code as constructor arguments.** Only `config` reads properties: it binds them with `@ConfigurationProperties`, validates them at startup, and passes each consumer what it needs in a `@Bean` method. A consumer declares its needs as a plain record of its own, such as `CardIssuingSettings(bin, maxNumberAttempts)` in `service` or `TokenSettings(ttl)` in `security`, or receives a ready object: a key never travels as a string, so `security` receives a `JwtEncoder` and `repository` a cipher. Every property and every check of #56 therefore lives in one place, `entity` and `service` hold no key, and `util` has no Spring to read one from.

The converter that encrypts the card number is a Spring bean in `repository`, because Hibernate creates converters through Spring and can inject the cipher; how the keyed hash reaches its column is settled in §6.

**Plain Java source.** Value objects and DTOs are records, aggregates are written by hand under the rules of §2.5, and a constructor or a logger is one line. Annotation processors only add new files, such as Spring Boot's configuration metadata, and never change a class that is in the source, so every line of a class is in the source that ArchUnit, JaCoCo, Error Prone and a reviewer read (§9).

### 3.2 A request through the layers

A transfer between two of the cardholder's cards:

1. `security` checks the token and loads the user's role and status; a suspended user goes no further (§5).
2. The controller validates the request body, turns it into `CardId`s and `Money` with the current user's `UserId`, and calls `TransferService.transfer(holder, from, to, amount)`.
3. The service, in one transaction, reads `now` and `today` from the clock, rejects a same-card transfer, locks both cards through the repository (§2.3), calls `FundsTransfer.execute` and saves the `Transfer`.
4. The controller maps the returned `Transfer` to its response through a mapper in `dto`.
5. A domain error or a database error leaves the service unhandled; `exception` turns it into problem+json with its `code`.

### 3.3 Boundaries

- **The transaction boundary is a public service method.** `@Transactional` appears only in `service`, read use cases are `readOnly`, and `spring.jpa.open-in-view` is `false`, so no query runs outside a service, except two reads of the security adapter: the current user by id (#12), one primary-key lookup through the inherited `findById` in Spring Data's own read-only transaction; and the user by username at login (#168), a query method declared on the repository, which gets no transaction of its own and runs as one `SELECT`. Aggregates refer to each other by identifier only (§2.3), so a returned aggregate has no lazy association to fail outside the transaction.
- **A service speaks the domain's language.** Its parameters are typed identifiers, value objects and the current user's id; it returns an aggregate, a read model, a Spring Data `Page` of either, or nothing. Request and response types and HTTP types stay in `controller` and `dto`.
- **Whatever depends on the business date is computed in the service.** A card's status needs `today` (§2.6), which comes from the one clock read of the use case (#38), so card reads return `CardView(Card card, CardStatus status)`, the status derived inside the transaction. Transfers, users and block requests depend on no date and are returned as they are.
- **Controllers never see a repository**, and no domain type appears in a controller's method signature, generic type arguments included: a controller returns only response records, so a new field on an aggregate cannot reach the API by accident.
- **Services do not call each other.** A use case that touches several aggregates, such as approving a block request, uses their repositories within its own transaction, so there is never a nested transactional proxy (§2.7), and no cycle between services can form.
- **Every error leaves through one advice.** 401 and 403 are raised in the filter chain, before Spring MVC, so the advice never sees them on its own. The `AuthenticationEntryPoint`, the `AccessDeniedHandler` and the `RequestRejectedHandler` of the firewall hand the exception to Spring MVC's `HandlerExceptionResolver`, and the advice in `exception` formats it like every other error, keeping `WWW-Authenticate: Bearer` on a 401 (RFC 6750). `security` depends on a Spring MVC type for it, not on `exception`. A fault outside Spring MVC, such as an exception in a filter or a `sendError`, goes to the container's `/error`: the filter chain permits the `ERROR` dispatch (`dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`), so a request without a token keeps its real status instead of turning into 401, and an `ErrorController` in `exception` renders `/error` as problem+json, taking the status from `RequestDispatcher.ERROR_STATUS_CODE` and never showing the exception's message. An integration test with a failing test filter pins it (§10).
- **Mapping is written by hand and strict.** A mapper in `dto` builds each response record through its canonical constructor, so a component left unset does not compile (§2.5, #165); it holds no logic beyond calling the domain's own methods, such as `masked()`.

### 3.4 Rules the build checks

ArchUnit checks every rule below on the production classes, in one test class in the test root package, run with the unit tests. The rules of §2 are listed here as well, so this table is the full set.

| Area | Rule | Source |
|---|---|---|
| Packages | Every class lies in the root package or in one of the starter's nine packages; the root package holds only the application class | R24 |
| Packages | The packages depend on each other only as the last column of §3.1 allows | §3.1 |
| Packages | No cycle between packages | §3.1 |
| Packages | `entity` depends only on the JDK, `jakarta.persistence`, `org.hibernate.annotations` and `org.jspecify.annotations`; `util` only on the JDK and `org.jspecify.annotations` | §2.5, §3.1 |
| Packages | Only the constraint translator in `exception` depends on `org.postgresql` | #52 |
| Packages | `entity` and `service` depend on no HTTP type (`jakarta.servlet`, `org.springframework.web`, `org.springframework.http`) | §3.3 |
| Configuration | `@Value` and `@ConfigurationProperties` appear only in `config` | §3.1 |
| Boundaries | No type from `entity` appears in a public method signature of a controller, generic type arguments included | §3.3 |
| Boundaries | No `@Service` class depends on another `@Service` class | §3.3 |
| Transactions | `@Transactional` appears only on classes and methods in `service` | §3.3 |
| Errors | Classes in `service` contain no try/catch block | §2.7 |
| Errors | No class in `entity` declares or throws a checked exception; every exception in `entity` extends `DomainException` | §2.7 |
| State | A write-once field has exactly one writer; each `EventTime` is constructed only by its event method; fields in `entity` are written only by their own class; `version` has no writer | §2.5 |
| Time | Outside `config`: no `now()` of `java.time`, no `Clock.systemUTC()`, `Clock.systemDefaultZone()` or `Clock.system(…)`, no `System.currentTimeMillis()`, no `ZoneId.systemDefault()` or `TimeZone.getDefault()`, and no `java.util.Date` or `java.util.Calendar`, which read the default zone unseen; a domain method takes at most one `Instant` | §2.6, §7.1 |
| Conventions | Classes annotated `@RestController` live in `controller` and end in `Controller`, except the class in `exception` that implements Spring Boot's `ErrorController` (§3.3); `@Service` classes live in `service` and end in `Service`; Spring Data repositories live in `repository` and end in `Repository`; public classes in `dto` end in `Request`, `Response` or `Mapper`, or are a `@Valid…` constraint annotation with its `…Validator` | §3.1 |
| Conventions | No field injection, no `System.out` or `System.err`, no `java.util.logging`, no `throw` of `Exception`, `RuntimeException` or `Throwable` themselves (ArchUnit's general coding rules) | Common practice |

## 4. HTTP API

`docs/openapi.yaml` describes every request and response field by field (§8). This section holds the decisions that shape it.

### 4.1 Conventions

| Topic | Rule |
|---|---|
| Base path | `/api/v1`, with three areas: `/auth` is public, `/me` is the caller, whatever the role, `/admin` is the bank employee (role `ADMIN`). Within `/me`, the cardholder's resources (`/me/cards`, `/me/transfers`, `/me/block-requests`) need the role `USER`; `/me/password` needs only a valid token. Access is decided by the path (§5), so a new endpoint takes its rule from where it lives |
| Media types | Requests and successful responses are `application/json`; errors are `application/problem+json` (RFC 9457) |
| Names | JSON properties in camelCase; enumerations as the upper-case names of §2 (`ACTIVE`, `EXPIRED`); identifiers as UUID strings |
| Money | A decimal string: `"1500.00"`. A request gives it in the pattern `Money.PATTERN`, `^\d{1,17}(\.\d{1,2})?$` (`"1500"`, `"1500.5"`), the 17 integer digits being what `NUMERIC(19,2)` holds; a JSON number is rejected, so an amount has exactly one form. A response always gives two fraction digits. The currency is RUB (§2.2). A string reaches every client exactly, with no binary floating point on the way |
| Dates and times | An expiry date is `"2030-11"`; an instant is ISO 8601 in UTC with `Z` |
| Absent values | In a resource, `null`, never an omitted property: a pending block request has `"decidedAt": null`. A problem+json document carries an extension member only when it applies, as RFC 9457 describes: `errors` appears only with `request.invalid` (§4.4) |
| Unknown properties | Rejected with 400, so a misspelled `"ammount"` is an error, not a silently dropped field |
| Request size | A body is at most 16 KB, many times the largest request of §4.2; a larger one is 413 `request.too_large`. A filter checks `Content-Length` at once and wraps the input stream, so a chunked body stops at the limit and is never read whole; a filter that reads the body before Spring MVC, such as Spring's form filter for a `PUT`, meets the same limit, answered 413 by the size filter itself. The container's own parsers, which read past that stream, are bounded too: multipart parsing is off, since the API takes no upload, and Tomcat parses a posted form of at most 16 KB (#142). Jackson's `StreamReadConstraints` are set explicitly: strings of at most 1 KB, nesting of at most 10 levels. Tests send an oversized body both ways and a deeply nested one |
| JSON settings | Every behavior of this table is set explicitly in the Jackson configuration, never left to a default: unknown properties fail, absent values are written as `null`, instants are written as ISO 8601 text, a scalar is never coerced into another type (a number into a string field fails), a property name given twice fails, content after the JSON value fails, and an enum name matches only in its exact case (#162). Each has its own test |
| Passwords | Normalized to NFKC, then at least 15 characters, counted as Unicode code points, and at most 72 bytes in UTF-8; a string that is not well-formed UTF-16, such as one with a lone surrogate, is refused. The value object `Password` checks it (§2.2) at registration, at setting a password, at login and at changing one's own password, for both fields (`request.invalid`, field code `password.invalid`, #171); 72 bytes are 72 Latin or 36 Cyrillic letters. BCrypt hashes only the first 72 bytes: Spring Security 7 refuses to hash a longer password, which would be a 500, and when checking one compares only its first 72 bytes, so a stored 72-byte password followed by anything would sign in. Java's UTF-8 encoder, which BCrypt uses, turns a lone surrogate into `?`, so two different passwords would share one hash. The first admin's `ADMIN_PASSWORD` is checked by the same rule at startup (§7) |
| Validation | A rule of a value lives once, in its value object. A request field is checked by an annotation that builds the value (`@ValidMoney` calls `Money.parse`, `@ValidUsername` builds a `Username`), and the OpenAPI pattern reads the same constant (`@Schema(pattern = Money.PATTERN)`). Every broken field is reported at once, each with the code of its rule (§4.4) |
| Repeated requests | Every `POST` that creates or moves money requires `Idempotency-Key`: issuing a card and executing a transfer. Every other `POST` is safe to repeat by itself: a second registration is `user.duplicate_username`, a second block request `block_request.pending_exists`, a repeated transition 409, a second close 404 |
| Setting a value | `PUT` on the value's sub-resource, idempotent: setting the current role again changes nothing (#51) |
| A lifecycle transition | `POST` to an action sub-path such as `/block`, strict: a transition invalid in the current state is 409 (#22) |
| Closing a card | `DELETE`: the card no longer exists afterwards, so a second `DELETE` is 404 (#19) |
| Success statuses | 200 for a read or an action that returns the resource; 201 with `Location` and the resource for a creation; 204 for closing a card and setting a password |
| Created resources | Each has a `GET` by id, which its `Location` names |

### 4.2 Endpoints

All paths are under `/api/v1`.

| Method and path | Does | Success | Requirements |
|---|---|---|---|
| `POST /auth/login` | Issues an access token for a username and a password | 200 | R4 |
| `GET /me/cards` | The caller's open cards, filtered and paged (§4.3) | 200 | R9, R14 |
| `GET /me/cards/{cardId}` | One of the caller's cards, with its balance | 200 | R9, R12 |
| `POST /me/transfers` | Moves money between two of the caller's cards; requires the header `Idempotency-Key` | 201 | R11 |
| `GET /me/transfers/{transferId}` | One of the caller's transfers | 200 | R11 |
| `POST /me/cards/{cardId}/block-requests` | Submits a block request for one of the caller's cards | 201 | R10 |
| `GET /me/block-requests/{blockRequestId}` | One of the caller's block requests, with its decision | 200 | R10 |
| `PUT /me/password` | Changes the caller's own password, given the current one; every token issued before stops working, the caller's included | 204 | R4 |
| `POST /admin/users` | Registers a user | 201 | R7 |
| `GET /admin/users` | Users, filtered and paged | 200 | R7, R14 |
| `GET /admin/users/{userId}` | One user | 200 | R7 |
| `PUT /admin/users/{userId}/role` | Sets the role | 200 | R7 |
| `PUT /admin/users/{userId}/password` | Sets another user's password; the caller's own id is `user.self_modification` | 204 | R7 |
| `POST /admin/users/{userId}/suspend` | Suspends the user | 200 | R7 |
| `POST /admin/users/{userId}/reactivate` | Reactivates the user | 200 | R7 |
| `POST /admin/cards` | Issues a card to a cardholder with an initial balance and an optional expiry date; requires the header `Idempotency-Key` | 201 | R6, R13 |
| `GET /admin/cards` | Every open card, filtered and paged | 200 | R8, R13, R14 |
| `GET /admin/cards/{cardId}` | One card | 200 | R8, R13 |
| `POST /admin/cards/{cardId}/block` | Blocks the card and approves its pending block request (§2.3) | 200 | R6, R13 |
| `POST /admin/cards/{cardId}/activate` | Activates the card | 200 | R6, R13 |
| `DELETE /admin/cards/{cardId}` | Closes the card and cancels its pending block request | 204 | R6, R13 |
| `GET /admin/block-requests` | Block requests, filtered and paged | 200 | R10, R14 |
| `GET /admin/block-requests/{blockRequestId}` | One block request | 200 | R10 |
| `POST /admin/block-requests/{blockRequestId}/approve` | Approves the request and blocks its card | 200 | R10 |
| `POST /admin/block-requests/{blockRequestId}/reject` | Rejects the request | 200 | R10 |

Request bodies:

| Request | Properties |
|---|---|
| Login | `username`, `password` |
| Register a user | `username`, `password`, `role` |
| Set a role | `role` |
| Set a password | `password` |
| Change one's own password | `currentPassword`, `newPassword` |
| Issue a card | `cardholderId`, `initialBalance`, `expiryDate` (optional); header `Idempotency-Key` |
| Transfer | `fromCardId`, `toCardId`, `amount`; header `Idempotency-Key` |

Submitting a block request has no body: the path names the card.

Resources:

| Resource | Properties |
|---|---|
| Token | `accessToken`, `tokenType` (`"Bearer"`), `expiresIn` (seconds) |
| Card | `id`, `cardholderId`, `maskedNumber`, `expiryDate`, `status`, `initialBalance`, `balance`, `issuedAt` |
| User | `id`, `username`, `role`, `status`, `registeredAt` |
| Transfer | `id`, `fromCardId`, `toCardId`, `amount`, `executedAt` |
| Block request, in `/me` | `id`, `cardId`, `requestedAt`, `status`, `decidedAt` |
| Block request, in `/admin` | `id`, `cardId`, `requestedBy`, `requestedAt`, `status`, `decidedBy`, `decidedAt` |

A cardholder sees no employee's identifier: the requester is the cardholder, and the decider stays internal.

- The balance is a property of the card, so every card response shows it, and `GET /me/cards/{cardId}` is how a cardholder views the balance of one card (R12).
- `status` of a card is the derived `CardStatus` of §2.2, computed from the business date of the request (§3.3).
- **Money is created or moved once per idempotency key.** `POST /admin/cards` and `POST /me/transfers` require `Idempotency-Key`, a UUID the client chooses per request and reuses only to repeat it; without the header the request is 400 (`request.invalid`, naming the header). A repeat with the same key and the same body answers as the first time, 201 with the stored card or transfer, and creates or moves no money; the same key with a different body is 409 (`request.idempotency_key_reused`). A client that lost the response repeats the request unchanged. The mechanism is in §2.3.

### 4.3 Lists

- **Paging:** `page` from 0 to 21 474 836, `size` from 1 to 100, default 20. A value out of range is 400, naming the parameter; it is never clamped silently. The upper bound of `page` keeps a page's offset, `page` × `size`, within the 32-bit integer JPA takes (#179).
- **Sorting:** `sort=property,asc|desc`, repeatable, from the list's allowed properties only; any other property is 400. Every sort ends with `id`, so a page boundary is stable when sort keys tie.
- **Response:** a record of its own, `{ "content": [...], "page": { "number", "size", "totalElements", "totalPages" } }`, so the JSON does not depend on the classes of Spring Data.

| List | Filters | Sort by (default first) |
|---|---|---|
| `GET /me/cards` | `status`, `lastFour` (four digits) | `issuedAt` descending, `expiryDate`, `balance` |
| `GET /admin/cards` | `cardholderId`, `status`, `lastFour` | `issuedAt` descending, `expiryDate`, `balance` |
| `GET /admin/users` | `role`, `status`, `username` (prefix, normalized as `Username`) | `username` ascending, `registeredAt` |
| `GET /admin/block-requests` | `status`, `cardId` | `requestedAt` descending |

The `username` filter escapes `\`, `%` and `_` and passes the escape character (`cb.like(path, pattern, '\\')`): `_` is allowed in a username and is a wildcard in `LIKE`, so `a_b` must not find `axb`; a test pins it.

The `status` filter of cards uses the derived status: `EXPIRED` means the expiry date has passed on the request's business date, and `ACTIVE` and `BLOCKED` exclude expired cards; §6 gives the predicates.

### 4.4 Errors

Every error, from a controller, the filter chain or the container (§3.3), is one problem+json document:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "The card does not have enough money for this transfer",
  "instance": "/api/v1/me/transfers",
  "code": "card.insufficient_funds",
  "requestId": "6f1c2a9e-5b7d-4c1e-9a3f-2d8e7b6c5a41"
}
```

- `code` is the contract: stable, machine-readable, listed below. `detail` is for people and may change. Neither carries a stack trace, SQL, a class name or a card number; a 500 carries a generic `detail`, and the log holds the cause (§7).
- `type` is `about:blank`: the status and `code` identify the problem, so the service needs no problem pages to host.
- `requestId` repeats the response's `X-Request-Id` (#90), so an error read on its own, copied into a ticket or kept by a client that logs bodies, still leads to its log lines; for a 500, whose `detail` is generic, it is the only link to the cause. `instance` stays the request path.
- A validation error has the code `request.invalid` and adds `errors`, which no other error carries, one entry per broken field, parameter or header, each with the code of the broken rule: `"errors": [{ "field": "amount", "code": "money.invalid", "detail": "must be a decimal with at most two fraction digits" }]`. The table marks these codes "field". A field's code comes from the name of the constraint it breaks, through one mapping in `exception`, such as `NotNull` to `field.required` and `ValidPassword` to `password.invalid`; a test checks that every constraint used in `dto` has a code (#164).
- The categories of §2.7 map to statuses: invalid → 400, not found → 404, conflict → 409.
- A response rendered by the `ErrorController` for `/error` (§3.3) keeps its status and takes its code from it: every 5xx is `internal`; a 4xx takes the code that answers that status by default, 400 `request.malformed`, 401 `auth.unauthenticated`, 403 `auth.forbidden`, 404 `request.not_found`, 405 `request.method_not_allowed`, 406 `request.not_acceptable`, 413 `request.too_large`, 415 `request.unsupported_media_type`, 429 `auth.too_many_attempts`; any other status keeps its value with the code `internal`. The advice answers by the same defaults an exception that carries only its status, such as Spring's own and the throttle's (#169).

| Code | Status | When | Phase |
|---|---|---|---|
| `request.malformed` | 400 | The body is not JSON, a value has the wrong type (a JSON number for an amount included), or a property is unknown; or the firewall rejects the URL, such as one with an encoded line break (`%0a`); each case has its own test | 1 |
| `request.invalid` | 400 | A field, a parameter or a header breaks its rule or is missing; `errors` names each one | 3 |
| `request.not_found` | 404 | No endpoint has this path | 3 |
| `request.method_not_allowed` | 405 | The path exists, the method does not | 3 |
| `request.not_acceptable` | 406 | The client accepts no JSON | 3 |
| `request.unsupported_media_type` | 415 | The body is not `application/json` | 3 |
| `request.too_large` | 413 | A request body above 16 KB, by its `Content-Length` or, for a chunked body, at the byte that crosses the limit | 1 |
| `request.concurrent_modification` | 409 | Another request changed the same aggregate first (§2.8), or `uq_cards_idempotency_key` in a race of two issues with one key, or a lock not granted within `lock_timeout` or a deadlock (§6.4); all reach the handler as Spring's `ConcurrencyFailureException`; the request may be retried, and a repeated issue then returns the stored card | 3 |
| `auth.invalid_credentials` | 401 | Login with an unknown username, a wrong password or a suspended user: one answer for all three, with `WWW-Authenticate: Bearer` (#157) | 3 |
| `auth.unauthenticated` | 401 | No token, an invalid or expired token, a token issued for a password the user no longer has (#80, #180), or the token's user is suspended (#12); the answer carries `WWW-Authenticate: Bearer`, with `error="invalid_token"` when a token was presented (#157) | 1 |
| `auth.forbidden` | 403 | The caller's role has no access to the path | 3 |
| `auth.wrong_current_password` | 400 | `WrongCurrentPassword`: `PUT /me/password` with a current password that does not match. The token is valid and one field is wrong, so the answer is not a 401, which would tell the client its session is lost | 3 |
| `auth.too_many_attempts` | 429 | Too many failed logins for one username from one address or from one address in all, or too many attempts to change one's own password by one user from one address (#81, #170); `Retry-After` gives the seconds to wait | 3 |
| `transfer.same_card` | 400 | `SameCardTransfer` | 5 |
| `transfer.non_positive_amount` | 400 | `NonPositiveTransferAmount`: an amount of zero | 5 |
| `card.expiry_date_in_past` | 400 | An expiry date before the current month at issue | 4 |
| `money.invalid` | 400, field | An amount not in `Money.PATTERN`: negative, too large, with more than two fraction digits or in another notation | 4 |
| `username.invalid` | 400, field | A username that breaks the rules of `Username` | 3 |
| `identifier.invalid` | 400, field | The nil UUID as an identifier in the body or the path, or as `Idempotency-Key`; a string that is no UUID at all is `request.malformed` | 3 |
| `password.invalid` | 400, field | A password outside the rule of `Password`: fewer than 15 characters after NFKC normalization, more than 72 bytes in UTF-8, or not well-formed UTF-16 (§4.1, #171) | 3 |
| `field.required` | 400, field | A required field, parameter or header is missing or `null` | 3 |
| `field.out_of_range` | 400, field | `page` or `size` out of range, or a `sort` property not allowed for the list | 3 |
| `card.not_found` | 404 | `CardNotFound`: absent, closed, or another cardholder's (#24) | 4 |
| `user.not_found` | 404 | `UserNotFound` | 3 |
| `transfer.not_found` | 404 | `TransferNotFound`: absent or another cardholder's | 5 |
| `block_request.not_found` | 404 | `BlockRequestNotFound`: absent or another cardholder's | 6 |
| `card.not_active` | 409 | `CardNotActive` | 4 |
| `card.not_blocked` | 409 | `CardNotBlocked` | 4 |
| `card.insufficient_funds` | 409 | `InsufficientFunds` | 5 |
| `card.balance_limit_exceeded` | 409 | `BalanceLimitExceeded` | 5 |
| `card.has_balance` | 409 | `CardHasBalance` | 4 |
| `card.number_conflict` | 409 | Two issues drew the same card number at once: `uq_card_number_hashes_number_hash`; the request may be retried | 4 |
| `user.cardholder_not_active` | 409 | `CardholderNotActive` | 4 |
| `user.cardholder_not_customer` | 409 | `CardholderNotCustomer` | 4 |
| `user.holds_cards` | 409 | `UserHoldsCards` | 3 |
| `user.duplicate_username` | 409 | `DuplicateUsername`, or `uq_users_username` in a race | 3 |
| `user.invalid_status_transition` | 409 | `InvalidUserStatusTransition` | 3 |
| `user.last_active_admin` | 409 | `LastActiveAdmin` | 3 |
| `user.self_modification` | 409 | `SelfModification` | 3 |
| `block_request.pending_exists` | 409 | `PendingBlockRequestExists`, or `uq_card_block_requests_pending` in a race | 6 |
| `block_request.already_decided` | 409 | `BlockRequestAlreadyDecided` | 6 |
| `request.idempotency_key_reused` | 409 | `IdempotencyKeyReused`: the key was used for a different card issue or transfer; or `uq_transfers_idempotency_key` in a race | 4 |
| `internal` | 500 | A defect: a broken time invariant (§2.7), an unknown constraint name, anything unexpected | 1 |

**Unique violations.** One translator class in `exception` finds the constraint or index name for a `DataIntegrityViolationException`: it walks the cause chain to the driver's `PSQLException` and reads `getServerErrorMessage().getConstraint()`, the `n` field of the PostgreSQL error protocol, which is structured and independent of the server's language. Hibernate's `ConstraintViolationException.getConstraintName()` is only the fallback: Hibernate 6.6 and 7.4 parse it out of the message text with the English template `constraint "…"`, so a server with `lc_messages` in Russian yields `null`, and a race on a username would answer 500 instead of 409. The five names in the table above are the whole mapping; an unknown or missing name is a defect, answered 500 and logged.

**Phase** is the phase of §11.2 whose tests first provoke the code. **The table is checked.** Every code, field codes included, has an integration test that provokes it, written in that phase, and expects its status and `code`, tagged R15. One test reads this table and compares it with the codes the code base defines, as §12 does for requirements: every code the code base defines has a row, and every row of a delivered phase (§11.2) has a code in the code base, so a new error cannot ship without a row here and the check grows with the phases.

## 5. Security

What is protected: money, which moves only between a cardholder's own cards, and card numbers, which leave the system only masked (R3). Three kinds of caller reach the API: anyone, for login and the documentation; a cardholder, role `USER`; and a bank employee, role `ADMIN` (R5).

### 5.1 Authentication

- **Login** (`POST /auth/login`, R4) authenticates through Spring Security's `DaoAuthenticationProvider`. For an unknown username it checks the password against a dummy hash, so the response time does not reveal which usernames exist. The user's status is checked after the password, in the provider's post-authentication checks, so the status is read only for a caller who knows the password: the default pre-authentication checks refuse before it, and leave the timing equal only through the provider's own setting `alwaysPerformAdditionalChecksOnUser` (#174). Every failure is the one 401 of #71, and the throttle of §5.6 runs before the password is checked.
- **Passwords** are hashed with BCrypt behind Spring Security's `DelegatingPasswordEncoder`, so a stored hash carries its algorithm (`{bcrypt}…`) and a later algorithm is a new prefix, not a migration. The cost factor is 12, set in configuration; tests set 4 to stay fast. The encoder is assembled by hand, by a factory in `security` that `config` calls with the configured cost (#159), `new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(cost)))`, because `PasswordEncoderFactories.createDelegatingPasswordEncoder()` fixes the cost at 10; the provider builds its dummy hash with the same encoder, so the timing stays equal. A password follows the rule of `Password`: at least 15 characters and at most 72 bytes in UTF-8, since BCrypt reads only 72 (§4.1, #171).
- **Who knows a password.** A user changes their own password with the current one (#79). A password an admin sets, at registration or by a reset, is known to that admin until the user changes it.
- **The first admin** is created at startup from `ADMIN_USERNAME` and `ADMIN_PASSWORD` when no user has that username (#10), through `UserService` (§3.1).

### 5.2 Tokens

| Property | Choice |
|---|---|
| Algorithm and key | HS256 with a 256-bit key: the service both issues and verifies its tokens, so the key never leaves it. The decoder is built with `NimbusJwtDecoder.withSecretKey`, which accepts HS256 only, so a token signed otherwise, or with `alg: none`, is refused |
| Claims | `iss` (`bank-card-management-api`), `sub` (the user's id), `iat`, `exp`, `pfp` (the fingerprint of the password the token was issued for, #180); header `typ: JWT`. No role and no username: both are read from the database on every request (#12) |
| Password fingerprint | The first 16 bytes of HMAC-SHA256 over the stored password hash, in base64url without padding: 22 characters, 128 bits. Its key is derived from the signing key, HMAC-SHA256 of the label `password-fingerprint` under it, so no key serves two purposes as it is and no fourth secret is needed. Without the key the fingerprint tells nothing of the hash (#180) |
| Lifetime | 30 minutes, the default and the upper bound (#25, #173), from `TokenSettings` |
| Validation | The signature; `typ`; `iss` (`JwtIssuerValidator`); `iat` present, the decoder's claim converter keeping a missing `iat` missing (#172); `pfp` present (#180); `exp` present and after the current time of the shared `Clock`, with no clock skew, since the process that issues a token also checks it: a token is refused from its `exp` on (#172). Then the adapter loads the user by `sub`: a missing or suspended user, or a token whose `pfp` is not the fingerprint of the user's current hash, compared in constant time, is refused (#180). Every refusal is 401 `auth.unauthenticated` |
| Transport | The `Authorization: Bearer` header only, never a cookie or a query parameter. A browser therefore never attaches a token by itself, so cross-site request forgery has nothing to forge: CSRF protection is off and sessions are `STATELESS` |
| Revocation | Setting a password ends every token issued for the one before, at once and to the moment, since each hash has its own salt and so does every new one, the same password set again included (#80, #180); suspending a user ends their tokens at once (#12). A token issued before a suspension works again after a reactivation, until it expires, at most 30 minutes later; on a suspected theft the admin resets the password, which ends it (#167) |
| Challenge | Every 401 carries `WWW-Authenticate: Bearer` (RFC 9110 §15.5.2), a failed login included; a presented token that is refused adds `error="invalid_token"` (RFC 6750 §3.1), with no `error_description`, so the answer does not say why; the audit log records the reason (#157) |

### 5.3 Authorization

The role is checked by path, in the filter chain, and nowhere else. The first matching rule applies:

| Path | Access |
|---|---|
| The `ERROR` dispatch | Permitted, so a fault keeps its status (#63) |
| `POST /api/v1/auth/login` | Anyone |
| `GET` `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs`, `/v3/api-docs/**`, `/v3/api-docs.yaml` | Anyone (§8). Each path is listed: `/swagger-ui/**` does not match `/swagger-ui.html`, nor `/v3/api-docs/**` match `/v3/api-docs.yaml`, since each is one path segment of another name |
| `GET /actuator/health` | Anyone, for the Compose health check (§9); no other actuator endpoint is exposed |
| `/api/v1/me/password` | A valid token, any role |
| `/api/v1/me/**` | Role `USER` |
| `/api/v1/admin/**` | Role `ADMIN` |
| Anything else | Denied |

- **A token is read only where one is needed.** On the public paths above the `Authorization` header is not read, so a stale token sent along never answers 401 on login, health or the documentation (#158).
- **Ownership is checked by the query.** A service reads a cardholder's card, transfer or block request with the caller's id in the `WHERE` clause (#48), so another user's resource does not exist for the caller and answers 404 (#24). Method-security annotations are not used: the path decides the role, the query decides the owner, each in one place.
- **Authorities.** The adapter maps the stored `Role` to a `ROLE_` authority and the stored `UserStatus` to Spring Security's `enabled` (#28).
- **One test walks the whole table.** A parameterized integration test takes every endpoint from Spring MVC's handler mappings, calls it with no token, a `USER` token and an `ADMIN` token, and expects 401, 403 or no authorization error as the table above gives for its path; a second one calls every `/me` endpoint that takes an id with another cardholder's id and expects 404. A new endpoint is covered the day it appears. The documentation paths are served by springdoc, not by a controller, so they are not in the handler mappings: a separate test calls each of them without a token and expects 200.

### 5.4 Card numbers

| Concern | Choice |
|---|---|
| Encryption at rest (R3, R16) | AES-256-GCM with a fresh random 96-bit nonce for every encryption, stored in one `bytea`: a key-version byte, the nonce, the ciphertext with its tag. The key-version byte is passed to GCM as associated data, so the tag covers the whole stored value, and any change to it, the version byte included, fails on decryption, and the fresh nonce makes one number encrypt differently every time, so ciphertexts reveal no equality |
| Lookup | HMAC-SHA256 of the 16 digits with a second key under the unique index `uq_card_number_hashes_number_hash`, for the uniqueness check and the race guard of §2.3. Equality is the only question ever asked of a card number |
| Keys | Two keys of 32 bytes. The hash key is as secret as the encryption key: with the BIN configured and the last four digits in clear, six digits are unknown, and the Luhn check digit among the last four leaves about a hundred thousand candidates per card, which the hash key and a copy of the table would test in well under a second. Two keys keep each to one purpose |
| In clear | The last four digits, for the mask and the search (#54); the mask shows nothing more |
| In memory | The full number exists only as a `CardNumber`, whose `toString()` is the mask, and is decrypted only when a card is loaded; it reaches no response, no log and no error |
| Classes | The cipher and the keyed hash are plain Java in `util`; the converter that encrypts is a Spring bean in `repository` (§3.1); §6 shows how the hash reaches its column |

Tests read the `cards` row directly and find no 16-digit number in it, decrypt a ciphertext with a changed byte and expect a failure, and capture the log of a whole card flow and find no number in it.

The key-version byte lets the service read rows written under an earlier key; rotating a key is in §13.

### 5.5 Secrets

- Five secrets: the token signing key, the card encryption key, the card hash key, the database password and `ADMIN_PASSWORD`. Each comes from the environment, is checked for its format at startup, and is refused outside the `dev` profile when it still holds a `dev-only-…` value (#56, §7).
- Each of the service's own secrets is bound as a type whose `toString()` hides the value, so neither a log line nor a dump of the configuration shows it. The database password is bound by Spring Boot's own datasource properties; the check of #56 covers it as well, and the actuator exposes only health, so no endpoint shows it.

### 5.6 Attempt throttling

Attempts are throttled in memory (#81).

- **Login** counts failures per normalized username and client address, and per client address across all usernames. The client address is the socket's remote address, since forwarded headers are not trusted. An IPv6 client address is keyed by its /64 prefix, since one client usually holds the whole prefix; an IPv4-mapped address counts as its IPv4 address, keyed in full.
- The three failures of #71 count alike, so the limit reveals nothing more than the 401 does, and the check runs before BCrypt, so a refused attempt costs the server almost nothing.
- **`PUT /me/password`** counts every attempt per user and client address, since a success revokes the token anyway (#80), and a thief holding a token cannot use up the owner's attempts from another address.
- **Limits.** Five per username and address, or fifty per address, within fifteen minutes answer 429 `auth.too_many_attempts` with `Retry-After`; a successful login resets its pair's count.
- **An attempt is reserved when it starts**, before the password is checked, in one atomic step per key, so parallel attempts cannot pass a limit together; when one key refuses, the other key's reservation is given back. At login a success resets its pair and gives back its reservation on the address, so the address counts failures; at `PUT /me/password` every attempt stays counted (#170). An attempt that ends in a fault of the service, such as a database that does not answer, gives both its reservations back: it checked no password, so it is no failure (#177).
- The throttle slows guessing, including one password tried against many usernames, without locking an account: no key is the username alone, so no one can lock a user out from another address.
- The throttle lives in `security` (`AttemptThrottle`), next to the login's authentication; its memory is bounded, its time comes from the shared `Clock`, and it serves one instance (§13).

### 5.7 Headers and browsers

- Spring Security's default headers stay on: `Cache-Control: no-cache, no-store, max-age=0, must-revalidate`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Strict-Transport-Security` on requests that arrive over TLS. The service adds `Content-Security-Policy: frame-ancestors 'none'` and `Referrer-Policy: no-referrer`; the policy restricts only framing, so Swagger UI keeps its scripts.
- CORS is not configured, so a page from another origin cannot call the API from a browser; Swagger UI is served from the service's own origin.
- An error body never carries a stack trace, SQL or a class name (§4.4), and Spring Boot's error attributes include none of them.

### 5.8 Threats and answers

The OWASP API Security Top 10 (2023), mapped to this design:

| Risk | Answer |
|---|---|
| API1 Broken object level authorization | Ownership in every query; another user's object is 404 (§5.3, #24, #48) |
| API2 Broken authentication | BCrypt, throttled attempts, one answer in body and timing, short tokens revoked by a password change or a suspension (§5.1, §5.2, §5.6) |
| API3 Broken object property level authorization | Responses are records written for the API (§3.3); unknown request properties are rejected, so no field can be set that the request does not define (#67) |
| API4 Unrestricted resource consumption | Request bodies of at most 16 KB (413 `request.too_large`) with Jackson's read constraints on string length and nesting; pages of at most 100 (#68); throttled login and password changes (#81) |
| API5 Broken function level authorization | Roles by path, denied by default, checked by one test over every endpoint (§5.3) |
| API6 Unrestricted access to sensitive business flows | Money is created or moved once per idempotency key (#75) |
| API7 Server-side request forgery | The service makes no outbound request |
| API8 Security misconfiguration | Explicit headers, development secrets refused outside `dev`, only health exposed, CodeQL, FindSecBugs and an image scan in CI (§5.5, §5.7, §9) |
| API9 Improper inventory management | One versioned API, described by `docs/openapi.yaml` (§8) |
| API10 Unsafe consumption of APIs | The service consumes no other API |

The API list has no entry for logging; the OWASP Top 10 (2021) has, as A09 Security Logging and Monitoring Failures. Security events go to an audit log that never holds a password, a token or a card number (§7).

## 6. Persistence

PostgreSQL (#53), reached through Spring Data JPA and Hibernate; Liquibase owns the schema (R18), and Hibernate only checks it (`spring.jpa.hibernate.ddl-auto=validate`), so the application starts only when its mapping and the migrated schema agree.

### 6.1 Conventions

| Topic | Rule |
|---|---|
| Names | Tables in plural snake_case, set on every entity by `@Table(name = "cards")` and so on, since Spring Boot's default naming strategy would give the singular `card`; columns in snake_case, as that strategy maps the fields |
| Constraint and index names | Always explicit, never generated: `pk_<table>`, `fk_<table>_<column>`, `uq_<table>_<columns>`, `ck_<table>_<rule>`, `ix_<table>_<columns>`. The unique names are part of the API contract (§4.4). A `NOT NULL` is a property of its column, not a named constraint: PostgreSQL records it in `pg_constraint` (`contype = 'n'`) under a name it generates, such as `cards_balance_not_null` (#151) |
| Identifiers | `uuid`, assigned by the service (UUID version 7, #26) |
| Times | `timestamptz`, written from the shared `Clock` (§2.6); no column has a default |
| Money | `numeric(19,2)` |
| Enumerations | `varchar` holding the enum's name (`@Enumerated(EnumType.STRING)`), with a `CHECK` listing the allowed names |
| Invariants | Each invariant of §2 that one row can show is repeated as a `CHECK`, the last line of defense (§2.5) |
| Foreign keys | Every foreign key has an index, since PostgreSQL creates none for it; no row is ever deleted, so no foreign key cascades |

### 6.2 Tables

**`users`**

| Column | Type | Constraints |
|---|---|---|
| `id` | `uuid` | `pk_users` |
| `username` | `varchar(50)` | not null; `uq_users_username`; `ck_users_username` (`^[a-z0-9._-]{3,50}$`) |
| `password_hash` | `text` | not null; `text` holds any later algorithm's longer hash, such as Argon2's, under its new prefix (#86) |
| `role` | `varchar(16)` | not null; `ck_users_role` |
| `status` | `varchar(16)` | not null; `ck_users_status` |
| `registered_at` | `timestamptz` | not null |
| `password_changed_at` | `timestamptz` | not null; `ck_users_password_changed_at` (`password_changed_at >= registered_at`) |
| `version` | `bigint` | not null |

**`cards`**

| Column | Type | Constraints |
|---|---|---|
| `id` | `uuid` | `pk_cards` |
| `cardholder_id` | `uuid` | not null; `fk_cards_cardholder_id` → `users`; `ix_cards_cardholder_id` |
| `idempotency_key` | `uuid` | not null; `uq_cards_idempotency_key` |
| `number_ciphertext` | `bytea` | not null; the stored value of §5.4; `ck_cards_number_ciphertext_length` (`octet_length(number_ciphertext) = 45`: one version byte, a 12-byte nonce, 16 bytes of ciphertext, a 16-byte tag) |
| `last_four` | `char(4)` | not null; `ck_cards_last_four` (`^[0-9]{4}$`); `ix_cards_last_four` |
| `expiry_date` | `date` | not null; the first day of the expiry month; `ck_cards_expiry_date` (`extract(day from expiry_date) = 1`) |
| `state` | `varchar(16)` | not null; `ck_cards_state` |
| `initial_balance` | `numeric(19,2)` | not null; `ck_cards_initial_balance` (`>= 0`) |
| `balance` | `numeric(19,2)` | not null; `ck_cards_balance` (`>= 0`) |
| `issued_at` | `timestamptz` | not null |
| `closed_at` | `timestamptz` | `ck_cards_closed_at` (`closed_at >= issued_at`); `ck_cards_closed_empty` (`closed_at is null or balance = 0`) |
| `version` | `bigint` | not null |

**`card_number_hashes`**, the lookup of §6.3

| Column | Type | Constraints |
|---|---|---|
| `card_id` | `uuid` | `pk_card_number_hashes`; `fk_card_number_hashes_card_id` → `cards` |
| `number_hash` | `bytea` | not null; `uq_card_number_hashes_number_hash`; `ck_card_number_hashes_length` (`octet_length(number_hash) = 32`) |

**`transfers`**

| Column | Type | Constraints |
|---|---|---|
| `id` | `uuid` | `pk_transfers` |
| `cardholder_id` | `uuid` | not null; `fk_transfers_cardholder_id` → `users` |
| `idempotency_key` | `uuid` | not null; `uq_transfers_idempotency_key` on `(cardholder_id, idempotency_key)`, which also serves the cardholder's look-ups |
| `from_card_id` | `uuid` | not null; `fk_transfers_from_card_id` → `cards`; `ix_transfers_from_card_id` |
| `to_card_id` | `uuid` | not null; `fk_transfers_to_card_id` → `cards`; `ix_transfers_to_card_id`; `ck_transfers_different_cards` (`from_card_id <> to_card_id`) |
| `amount` | `numeric(19,2)` | not null; `ck_transfers_amount` (`> 0`) |
| `executed_at` | `timestamptz` | not null |
| `version` | `bigint` | not null |

**`card_block_requests`**

| Column | Type | Constraints |
|---|---|---|
| `id` | `uuid` | `pk_card_block_requests` |
| `card_id` | `uuid` | not null; `fk_card_block_requests_card_id` → `cards`; `ix_card_block_requests_card_id` |
| `requested_by` | `uuid` | not null; `fk_card_block_requests_requested_by` → `users`; `ix_card_block_requests_requested_by` |
| `requested_at` | `timestamptz` | not null |
| `decision_outcome` | `varchar(16)` | `ck_card_block_requests_outcome` |
| `decided_by` | `uuid` | `fk_card_block_requests_decided_by` → `users`; `ix_card_block_requests_decided_by` |
| `decided_at` | `timestamptz` | `ck_card_block_requests_decided_at` (`decided_at >= requested_at`) |
| `version` | `bigint` | not null |

- `ck_card_block_requests_decision` makes the decision whole or absent: the three decision columns are all null or all set, as the `Decision` value object is (§2.2). Hibernate maps `Decision` as an embeddable, which it reads as `null` when all its columns are null.
- `uq_card_block_requests_pending` is a partial unique index on `card_id` where `decision_outcome is null`: one pending request per card (§2.3).

### 6.3 The card number's lookup hash

The keyed hash of §5.4 lives in its own table, `card_number_hashes`, one row per card, written by the service in the transaction that issues the card:

1. the service draws a number, computes its hash with the `util` hash and asks `existsByNumberHash`, drawing again while it exists (§2.3);
2. it saves the card with `saveAndFlush`, so the card's row exists for the foreign key; the explicit flush makes the order certain instead of leaving it to Hibernate's flush rules for native statements;
3. it inserts the card's hash row; a race that drew the same number meets `uq_card_number_hashes_number_hash`, answered 409 `card.number_conflict` (§4.4).

The hash is a lookup structure for one question, "is this number taken", not a property of the card, so the `Card` aggregate and its mapping do not carry it, as §2.3 requires, and no Hibernate extension is needed to write two columns from one field. Both statements are native queries on `CardRepository`, `existsByNumberHash` and an `@Modifying` insert, with no entity for the table. The service is the one path that issues a card, and an integration test checks that every card has its hash row.

### 6.4 Queries

- **Derived status.** With `month` the first day of the business date's month (§2.6): `EXPIRED` is `expiry_date < :month`; `ACTIVE` is `state = 'ACTIVE' and expiry_date >= :month`; `BLOCKED` is `state = 'BLOCKED' and expiry_date >= :month`. A card is valid through the last day of its expiry month, and storing that month's first day turns "expired" into one comparison.
- **Open cards only.** Every card query adds `closed_at is null`, so a closed card exists for no one (#19).
- **Ownership.** Every cardholder query has `cardholder_id = :caller` in its `WHERE` clause (§5.3).
- **Filters** are Spring Data `Specification`s; the username prefix escapes its wildcards (§4.3).
- **Locks.** A transfer locks its two cards ordered by id (#48); the last-admin rule locks the admins' rows (§2.3); an owner that creates another aggregate is loaded with `OPTIMISTIC_FORCE_INCREMENT` (#47). Everything else relies on `@Version` under PostgreSQL's default `READ COMMITTED`. Hibernate 7.4 renders `PESSIMISTIC_WRITE` on PostgreSQL as `FOR NO KEY UPDATE`: two transfers on one card still exclude each other, and inserting a `transfers` row does not wait on its cards' locks for the foreign-key check.
- **Bounded waits.** The application's connections set `lock_timeout=5s` and `idle_in_transaction_session_timeout=30s` through the driver's `options` property, set apart from the URL (§7.1). The first bounds how long a request waits for a row lock; the second makes PostgreSQL end a session that stays idle inside a transaction, so a stuck transaction cannot hold its locks for long. A lock not granted in time (SQLSTATE `55P03`) and a deadlock (`40P01`) reach Spring as `PessimisticLockingFailureException` or its subclass `CannotAcquireLockException`: Hibernate 7.4 chooses between them by the transaction's rollback mark and the lock's timeout, not by the SQLSTATE alone; a stale version arrives as `OptimisticLockingFailureException`. One handler on their common parent, `ConcurrencyFailureException`, answers all of them with 409 `request.concurrent_modification`, which may be retried (§4.4). One test holds a row lock from a second connection, with `lock_timeout` lowered to 200 ms, and expects the 409; another has two transactions lock two rows in opposite order and expects the 409 for the one PostgreSQL chooses as the deadlock's victim.

### 6.5 Mapping

- Event times map through the converters of §2.5; typed identifiers, as identifiers and as references, are basic types registered with Hibernate (§2.8, #152).
- `Money` maps to `numeric(19,2)` and `ExpiryDate` to the first day of its month, each through a converter in `entity`; `CardNumber` maps to `number_ciphertext` through the encrypting converter in `repository` (§3.1).

### 6.6 Migrations

- **Layout.** YAML in `src/main/resources/db/migration` (R18): a master changelog, `db.changelog-master.yaml`, includes one file per change in order, named `NNNN-<what>.yaml` (`0001-create-users.yaml`).
- **One changeset per change**, with an id equal to the file name and one author. An applied changeset never changes, since Liquibase checks its checksum; a correction is a new changeset.
- **Every changeset has a rollback.** Liquibase derives it for `createTable`, `createIndex` and `addForeignKeyConstraint`; each `sql` change carries an explicit `rollback` block (`DROP CONSTRAINT`, `DROP INDEX`).
- **Explicit names.** Every table, constraint and index is created with the name of §6.2. `CHECK` constraints and the partial unique index are written as `sql` changes inside the YAML changesets, so each keeps its explicit name and its exact PostgreSQL form.
- **Startup.** Liquibase migrates when the service starts, before Hibernate validates the mapping. Its usage analytics are off (`spring.liquibase.analytics-enabled: false`), so a start makes no call outside the service.
- **Tests.** Integration tests run the same changelog on PostgreSQL in Testcontainers. One test runs Liquibase's `updateTestingRollback` command on an empty database, which applies the changelog, rolls it back and applies it again, so a rollback that does not work fails the build before it is needed; one test checks every constraint name of §4.4 against `pg_constraint` and `pg_indexes` (§10).

## 7. Configuration and logging

### 7.1 Configuration

- **Sources.** `application.yml` holds every setting that is not a secret, with its default. Secrets come only from the environment and have no default anywhere in the code or in `application.yml`; a missing one stops the start.
- **Namespace.** The service's own settings live under `bank.*`, bound by `@ConfigurationProperties` records in `config` only (§3.1) and validated with `@Validated` at startup, so a wrong value stops the start instead of failing on the first request.
- **Profiles.** Without a profile the service applies every production rule. The `dev` profile, which Compose sets (`SPRING_PROFILES_ACTIVE=dev`), changes two things only: it accepts the `dev-only-…` secrets of `.env.example`, and it writes plain-text logs (§7.2). Tests run without a profile and generate their own keys, so the guard holds in tests as it does in a deployment.

| Variable | Setting | Secret | Rule |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` | | The JDBC URL of PostgreSQL |
| `SPRING_DATASOURCE_USERNAME` | `spring.datasource.username` | | |
| `SPRING_DATASOURCE_PASSWORD` | `spring.datasource.password` | yes | Not blank |
| `BANK_TOKEN_SIGNING_KEY` | `bank.token.signing-key` | yes | A key, as below, whose bytes differ from both card keys' (§5.2, #166) |
| `BANK_CARD_ENCRYPTION_KEY` | `bank.card.encryption-key` | yes | A key, as below (§5.4) |
| `BANK_CARD_HASH_KEY` | `bank.card.hash-key` | yes | A key, as below, whose bytes differ from the encryption key's and the token signing key's (§5.4, #166) |
| `ADMIN_USERNAME` | `bank.admin.username` | | A valid `Username` (§2.2) |
| `ADMIN_PASSWORD` | `bank.admin.password` | yes | The rule of `Password` (§4.1, #171), so a bootstrap cannot fail on the first hash; a refusal names the setting, never its value |
| `BANK_CARD_BIN` | `bank.card.bin` | | Six digits |

`application.yml` maps `bank.admin.username` and `bank.admin.password` to `${ADMIN_USERNAME}` and `${ADMIN_PASSWORD}`, with no default, so a missing one still stops the start; the short names are those of #10, and every other variable binds by Spring Boot's relaxed binding.

Settings with defaults in `application.yml`, each overridable the same way: `bank.token.ttl` (30 minutes, the default and the upper bound, #25, #173), `bank.time-zone` (`Europe/Moscow`, §2.6), `bank.card.max-number-attempts`, `bank.password.bcrypt-cost` (12, #86), and the throttle's limits and window (#81).

- **Keys.** A key is 32 bytes in base64url without padding, 43 characters, in its one canonical spelling: encoding its decoded bytes gives back the same text. Java's decoder accepts padding and ignores the two spare bits of the last character, so without this rule one key could be written several ways. Keys are compared as bytes. `openssl rand -base64 32 | tr '+/' '-_' | tr -d '='` generates one (#150).
- **Development secrets.** `docker compose up --build` works from a clean clone without any setup step, because Compose reads the committed `.env.example`, which holds a development-only value for every secret of the table except the database password; that one is the default of a variable in `docker-compose.yml`, shared by PostgreSQL and the service (§9.3). An optional `.env` overrides them all. The optional `.env` is an `env_file` entry with `required: false`, which needs Docker Compose 2.24 or later; the README states that version. The values look like what they are (`dev-only-…`). The secret scanner flags none of them; a value it flags that is no secret, such as a test fixture, is allowed by its fingerprint in `.gitleaksignore`, never by a general exclusion.
- **The guard.** Outside the `dev` profile a check in `config` refuses to start when any secret of the table still holds a `dev-only-…` value, so a deployment cannot run on the published keys (#56).
- **Secrets in memory** are bound as a type that hides its value (§5.5).
- **Database sessions.** `lock_timeout` and `idle_in_transaction_session_timeout` (§6.4) are passed to the driver through `spring.datasource.hikari.data-source-properties.options`, not through the URL, so a deployment that sets its own `SPRING_DATASOURCE_URL` keeps them. The same properties set `logServerErrorDetail=false` (§7.2).
- **Time.** The `Clock` bean is UTC, and the business time zone comes from `bank.time-zone`; the JVM's default zone affects nothing, and ArchUnit bans every call that would read it, `ZoneId.systemDefault()`, `TimeZone.getDefault()`, `java.util.Date` and `java.util.Calendar` included (§3.4). The image also sets `TZ=UTC` (§9).

### 7.2 Logging

- **Output.** Standard output only, no files. Without a profile every line is JSON in Spring Boot's built-in structured format, Elastic Common Schema (`logging.structured.format.console: ecs`), with standard field names and each MDC value as a field of its own, so a log collector reads fields rather than parses text; the `dev` profile writes plain text for a reader at a terminal.
- **Context.** Every line carries the request id, the client address and, once the token is checked, the caller's id from the MDC (§7.3), under their Elastic Common Schema names `http.request.id`, `client.address` and `user.id`, so they nest with the fields Spring Boot writes. An audit event's own fields are key-values: the JSON format writes each as a field, and the `dev` pattern prints them. An event never sets a key the MDC already holds; a login event, written before any authentication, sets the account's `user.id` itself (#163).
- **One line per request.** The first filter writes, when the response is complete, the method, the path without its query, the status and the duration; a health check's line is written at `DEBUG`, since Compose asks every five seconds.
- **Levels.** A 4xx is an expected answer, logged at `DEBUG` with its `code`; a 500 is logged at `ERROR` with its stack trace and request id, the only place its cause appears (§4.4). The root level is `INFO`.
- **No request value is quoted.** A parser's message quotes the value it could not read (Jackson's `Cannot deserialize … from String "…"`), and that value may be a password typed into the wrong field. So a 4xx logs its `code`, never the exception's message; a response's `detail` is written from the `code`, never from an exception; and no Bean Validation message uses `${validatedValue}`. A test sends a password in the `amount` field and finds it neither in the response nor in the log.
- **Never logged:** passwords, tokens, the `Authorization` header, card numbers, keys, request and response bodies. SQL and bind-parameter logging is enabled in no profile, since bind values include password hashes and ciphertexts. Value objects guard the rest by their `toString()`: `CardNumber` shows the mask, `PasswordHash` and the secret type hide their value.
- **A database error is logged once, by the error boundary.** The driver runs with `logServerErrorDetail=false`, so no exception message holds PostgreSQL's detail, `Key (…)=(…)` or, for a `CHECK`, `Failing row contains (…)` with every column of the row; Hibernate's `SqlExceptionHelper` is silenced (`logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper: OFF`), since it would log each SQL error again with that detail. The driver still parses the error's structured fields, so the translator of #52 reads the constraint name as before, and Hibernate's own message shows the statement with `?` placeholders, not values. A test provokes a unique violation through the API and a `CHECK` violation by a direct insert, and finds neither a username nor a row value in the log.
- PostgreSQL's own log, which records an error with its detail and statement, is the database's and outside this design: the composed stack holds only development data, and a deployment sets it in its PostgreSQL configuration (§1.4).
- **A test** captures the log of a whole flow, from login to a transfer, and finds no password, token or card number in it (§5.4).

### 7.3 Audit and request context

- **Audit log.** Security events are written by one logger, `audit`: successful, failed and throttled logins (`login.throttled`, with the key that refused, `pair` for a username from one address or `address` for an address across usernames, #178), and throttled changes of one's own password; the registration of a user, the first admin's included; a user's own password change and an admin's reset; a change of role, a suspension and a reactivation; the issue, block, activation and close of a card; the decisions on block requests; an access denied by the path rules (`access.denied`, with the path, the caller's role and id); a refused token (`token.refused`, with its reason, `invalid`, `expired`, `revoked`, `suspended` or `unknown_user`, and never the token). Expired tokens are routine, about one per user every 30 minutes, and are recorded all the same, as the OWASP Logging Cheat Sheet counts authentication and authorization failures among the events to record. Each entry names its event (`card.issued`, `user.suspended`) and holds the acting user's id, the object's id and the client address, and never a password, a token or a card number. A failed login with an unknown username is recorded as an unknown user, without the username, since people sometimes type a password into that field (OWASP Logging Cheat Sheet). A use case's events are written after its commit, so a change that a rollback undid is never recorded (#163). A test captures the log of each event and checks both what it holds and what it never holds (#89).
- **Request context.** Two filters fill SLF4J's MDC, so a service writes an audit event without any HTTP type (§3.4) and the log layout adds the context to every line. The first runs before Spring Security's filter chain: it creates a request id, puts it and the client address into the MDC, and returns it as `X-Request-Id`; an incoming `X-Request-Id` is ignored, as forwarded headers are (§5.6). The second runs in the chain after the token is checked and adds the caller's id; a login has none yet, so a failed login is recorded with its address and request id. Each filter clears its keys in `finally`. The first also runs on the `ERROR` dispatch (`shouldNotFilterErrorDispatch` returns `false`) and takes the id kept as a request attribute, since the container renders `/error` after the first pass has cleared the MDC; a test makes a filter fail and finds the same `X-Request-Id` in the response and in the log line (#90).
- The audit log records the full client address; the /64 prefix keys only the throttle. Every error body also carries the request id as `requestId` (#91).

### 7.4 Operations

- **Health.** Only `/actuator/health` is exposed, without details (`show-details: never`), for the Compose health check (§9); its status includes the database.
- **Shutdown.** Graceful, Spring Boot 4.1's default: the service stops taking requests on `SIGTERM` and finishes those in flight within `spring.lifecycle.timeout-per-shutdown-phase`, 20 seconds. Compose gives the container `stop_grace_period: 30s`, more than the 20-second shutdown phase, so Docker never kills a service that is still finishing its requests; Docker's default is 10 seconds, after which it sends `SIGKILL` and the exit code is 137. The image's `ENTRYPOINT` is in exec form, so `SIGTERM` reaches the JVM itself rather than a shell. The exit code after a clean `SIGTERM` is 143, which the smoke job expects (§9).

## 8. API documentation

The assignment asks for Swagger UI and an OpenAPI specification in `docs/openapi.yaml` (R19). springdoc-openapi generates the specification from the controllers and the request and response records, so the code is its one source; `docs/openapi.yaml` is the generated document, committed, and a test keeps it equal to what the service serves.

### 8.1 What is served

| Path | Content |
|---|---|
| `/swagger-ui.html` | Swagger UI, which redirects to `/swagger-ui/index.html` |
| `/v3/api-docs` | The specification as JSON |
| `/v3/api-docs.yaml` | The specification as YAML, the form committed as `docs/openapi.yaml` |

- All three are public (§5.3) and served in every profile: the specification is the public contract of the API and holds nothing the API does not already answer.
- The specification is OpenAPI 3.1 (`springdoc.api-docs.version: openapi_3_1`).
- Swagger UI is served from the service's own origin, so its "Authorize" button and its requests work without CORS (§5.7): a reader logs in through `POST /auth/login`, pastes the token, and calls any endpoint their role allows.

### 8.2 What the specification states

- **Every operation** has a tag by area (`auth`, `me`, `admin`), a summary, and the requirement numbers of §4.2 in its description, so a reviewer can go from an endpoint to its requirement.
- **Security.** One scheme, `bearerAuth` (HTTP bearer, JWT), applies to every operation except login.
- **Values.** An amount is a string with the pattern `Money.PATTERN` (#77); identifiers are UUIDs; an expiry date has the pattern `YYYY-MM`. A value set fixed by the assignment or the model is a closed `enum`: the card status (R2), the role (R5), the block request's status and outcome. `UserStatus` lists its names as `x-extensible-enum` instead, since §13 foresees a third state and a generated client must accept it when it comes. The schemas come from the records and their annotations, so they cannot disagree with the validation. Every property of a response is `required`, since the service writes every property, `null` included; one that may be `null` lists `"null"` among its types. An `OpenApiCustomizer` marks them by one rule, so a response added later is described the same way (#176).
- **Headers.** `Idempotency-Key` is a required header of the two operations that create or move money (#75); every response documents `X-Request-Id` (#90); a 401 documents `WWW-Authenticate` (RFC 9110 §11.6.1, #157, #176); a 429 documents `Retry-After` (#81).
- **Errors.** One `Problem` schema describes the problem+json document of §4.4, with `code`, `requestId` and `errors`. The `code` property is a string that lists every code of §4.4 as `x-extensible-enum`, not `enum`: the list grows, and a generated client must not fail on a code it does not know yet. The list comes from the same catalog that the test of §4.4 checks, so the specification cannot name a code the service does not have. An `OperationCustomizer` adds the error responses to every operation by one rule, all pointing to `Problem`, so no controller repeats them:

  | Response | Added to |
  |---|---|
  | 400 | Every operation: even a `GET` by id has a path, and a nil UUID there is `identifier.invalid` |
  | 401 | Every operation: a missing or refused token, and at login the one answer to wrong credentials (#71, #175) |
  | 403 | Every operation under `/me/**` except `/me/password`, and under `/admin/**` |
  | 404 | Every operation with an id in its path or its body: issuing a card names a cardholder, a transfer names two cards |
  | 409 | Every operation that writes (`POST`, `PUT`, `DELETE`) except login, since `request.concurrent_modification` can answer any write; login writes only to the throttle's memory |
  | 413 | Every operation with a body |
  | 429 | Login and `PUT /me/password` |
  | 500 | Every operation |

  405, 406 and 415 follow from HTTP itself and are not listed per operation.

  springdoc renders a Java enum as a closed `enum` by itself, so an `OpenApiCustomizer` in `config` moves the names of `UserStatus` into `x-extensible-enum` and drops its `enum`, and sets the `x-extensible-enum` of `Problem.code` from the catalog; the comparison of §8.3 shows any closed `enum` that slips back in.
- **Examples.** The login, the issue of a card and the transfer carry an example request and response, with values like those of the README's walkthrough (§9).

### 8.3 Keeping `docs/openapi.yaml` in step

- **The output is deterministic.** Keys are sorted (`springdoc.writer-with-order-by-keys: true`), and the specification names one server, `/`, instead of the host and port of the request, so two runs on any machine produce the same text.
- **A test compares.** An integration test, tagged R19, fetches `/v3/api-docs.yaml` and compares it with `docs/openapi.yaml`. On a difference it writes the generated text to `target/openapi.yaml` and fails with the command that updates the file.
- **Line endings.** `.gitattributes` keeps `docs/openapi.yaml`, like every text file, in LF on every checkout, so the comparison holds on Windows too (§9); the test also normalizes line endings before it compares.
- **`make openapi`** runs that test in its writing mode and replaces `docs/openapi.yaml`, so a change of the API and of its committed specification arrive in one commit, and a reviewer sees the contract change in the diff.
- A second test, also tagged R19, opens `/swagger-ui.html` without a token and expects Swagger UI (§5.3).

## 9. Build, run, CI

### 9.1 Build

One Maven module, built with the Maven Wrapper (`./mvnw`, which pins the Maven version), so a reviewer needs only a JDK 21, or only Docker (§9.2).

- **Parent and platform.** `spring-boot-starter-parent` 4.1.x manages the versions of Spring, Hibernate, Jackson, Liquibase, Testcontainers and JUnit; `java.version` is 21, so the compiler runs with `--release 21`. A version that the parent does not manage is a property in `pom.xml`, never a literal inside a dependency.
- **Dependencies.** The Spring Boot starters for web MVC, validation, security with the OAuth2 resource server, data JPA, Liquibase and actuator; springdoc-openapi for web MVC (§8); JSpecify; the PostgreSQL driver in `compile` scope, because the constraint translator of §4.4 reads `PSQLException`. For tests: the Spring Boot test starters with Spring Security's test support, Testcontainers for PostgreSQL, ArchUnit's core artifact `com.tngtech.archunit:archunit`, and `junit-platform-launcher` for the traceability test (§12). The ArchUnit rules run from plain JUnit Jupiter tests (`new ClassFileImporter().importPackages(…)`, then `rule.check(classes)`), since the `archunit-junit5` engine is built for JUnit Platform 1.x and Spring Boot 4.1 brings JUnit 6.
- **Annotation processors**, declared in the compiler plugin's `annotationProcessorPaths`: `spring-boot-configuration-processor`, which only adds new files (#62). Error Prone and NullAway sit on the same `annotationProcessorPaths` as javac plugins, not processors: they add no file (#62); the compiler runs with `-XDcompilePolicy=simple` and `--should-stop=ifError=FLOW`, as Error Prone requires.
- **Compiler checks.** Error Prone runs as a compiler plugin with NullAway in JSpecify mode on the packages marked `@NullMarked`, so a possible `null` dereference fails the compilation; `.mvn/jvm.config` holds the `--add-exports` and `--add-opens` flags Error Prone needs on JDK 21. javac warnings fail the build too (`-Xlint:all,-processing -Werror`). On JDK 21 that includes `this-escape`, which warns when a constructor of a class that is not `final`, such as every JPA entity, calls a method a subclass could override; so a constructor calls only private, final or static methods, and `-Xlint:all` stays whole.
- **Formatting.** Spotless with google-java-format checks every Java file in `verify`; `make fmt` applies it.
- **Security analysis.** SpotBugs with the FindSecBugs plugin runs in `verify`, limited to the `SECURITY` category, so it reports injection, weak cryptography and similar defects without the style findings that the other checks already cover; a finding fails the build. It runs at a fixed level, `effort` `Max` and `threshold` `Medium`, and `spotbugs-exclude.xml` names each suppressed pattern with its reason, so a suppression is reviewed like code. From the start it suppresses `SPRING_ENDPOINT`, a hint to an auditor that marks every controller method as an entry point, and `CRLF_INJECTION_LOGS`: the values logged are ids, addresses, codes and the request path, and `StrictHttpFirewall` rejects a path with an encoded line break (`%0a`, `%0d`) before anything logs it, so no logged value can split a line, in the `dev` profile's plain text as in the JSON of every other.
- **Tests.** Surefire runs the unit tests, `*Test`; Failsafe runs the integration tests, `*IT`, against PostgreSQL in Testcontainers; both exclude the tag `smoke` (§9.4). JaCoCo merges the coverage of both and enforces the thresholds of §10.
- **The jar.** `spring-boot-maven-plugin` repackages the application; `project.build.outputTimestamp` is set, so the same commit gives the same jar.

**Maven Enforcer**, in `validate`, so a wrong environment fails before anything compiles:

| Rule | Holds |
|---|---|
| `requireJavaVersion` | JDK 21 or later (R23) |
| `requireMavenVersion` | The wrapper's Maven or later |
| `requirePluginVersions` | Every plugin has a version, so the build does not change with Maven's defaults |
| `requireReleaseDeps` | No snapshot dependency |
| `banDuplicatePomDependencyVersions` | A dependency is declared once |
| `requireUpperBoundDeps` | Every library resolves to the highest version any path asks for, so no library runs below a version some caller was built against (#137) |
| `bannedDependencies` | No `org.projectlombok:lombok`, so annotation processors only add files (#62); no `junit:junit` and no `org.junit.vintage`, so every test is JUnit Jupiter. `commons-logging` is not banned: Spring Framework 7 depends on it directly |

### 9.2 Container image

The `Dockerfile` builds the service in two stages:

1. **Build**, on `eclipse-temurin:21-jdk-alpine`: copies the wrapper and `pom.xml` first and resolves dependencies, then the sources, and runs `./mvnw -B package -Dmaven.test.skip=true`, with a BuildKit cache mount on `~/.m2`, so a change of code does not download the dependencies again. The tests run in CI, not in the image build, and are not even compiled there. The jar is extracted into its layers (`java -Djarmode=tools -jar app.jar extract --layers --launcher`), so a rebuild after a code change replaces only the application layer.
2. **Run**, on `eclipse-temurin:21-jre-alpine`, upgraded with Alpine's packages at build time, so a fix Alpine has published reaches the image before the base image is rebuilt with it (#145): the layers, `TZ=UTC` (§7.1), the user `65532:65532`, never root, and an exec-form `ENTRYPOINT` on Spring Boot's launcher, so `SIGTERM` reaches the JVM (§7.4). The JVM sizes its heap from the container's memory limit (`-XX:MaxRAMPercentage=75`).

- Both base images are pinned by digest next to their full version tag, so every build starts from the same base image, a reader sees the exact version, and an update is a visible change (§9.6).
- `.dockerignore` is a list of what is allowed: `*`, then `!mvnw`, `!.mvn/`, `!pom.xml` and `!src/main/`. Only what it names enters the build context, so a new local file, a `.env`, a key or an IDE folder never reaches an image layer.
- The image carries OCI labels for its source repository and revision.

### 9.3 Compose

`docker-compose.yml`, the starter's file (R21), runs the development stack:

| Service | Definition |
|---|---|
| `postgres` | PostgreSQL 18 on Alpine, named by its full version tag and pinned by digest: the newest PostgreSQL major with a year of minor releases. It receives only `POSTGRES_DB`, `POSTGRES_USER` and `POSTGRES_PASSWORD`, through its own `environment`, never the service's secrets. A named volume holds the data; health is `pg_isready` |
| `app` | Built from the `Dockerfile`; starts after `postgres` is healthy (`depends_on` with `condition: service_healthy`); health is `wget -q -O- http://localhost:8080/actuator/health`, BusyBox `wget` being in the Alpine image; `stop_grace_period: 30s` (§7.4) |

- **Environment.** The service reads `.env.example` and then the optional `.env` (`required: false`, §7.1), with `SPRING_DATASOURCE_URL` pointing at `postgres`. The database password is defined once, as a YAML anchor that both services use:

  ```yaml
  x-db-password: &db-password ${POSTGRES_PASSWORD:-dev-only-database-password}
  services:
    postgres:
      environment:
        POSTGRES_PASSWORD: *db-password
    app:
      environment:
        SPRING_DATASOURCE_PASSWORD: *db-password
  ```

  A clean clone gets the default; Compose reads `.env` for interpolation by itself, so a `POSTGRES_PASSWORD` set there changes both services at once. PostgreSQL thus sees no secret of the service, and the two passwords cannot differ.
- **Health checks** of both services run every 5 seconds with a 3-second timeout, 30 retries and a 60-second start period, so `--wait` returns a few seconds after the stack is ready and a slow start in CI is not marked unhealthy.
- **Ports** are published on `127.0.0.1` only, `${APP_PORT:-8080}` for the service and `${DB_PORT:-5432}` for PostgreSQL, so a reader whose port is taken sets another in the shell or in `.env`, the only places Compose interpolates from; so a development stack is not reachable from the network and an IDE can still run the service against the composed database.
- **Hardening.** The service's container runs with `read_only: true`, a `tmpfs` on `/tmp`, `cap_drop: [ALL]` and `security_opt: [no-new-privileges:true]`.
- **One image version.** The integration tests take their PostgreSQL image from `docker-compose.yml`: a test support class reads the `postgres` service's image with SnakeYAML, which Spring Boot already brings, and hands it to Testcontainers. The image is written in one place, so a Dependabot update of its digest is tested on that very image at once.
- `docker compose up --build --wait` returns once both services are healthy, which the README, the smoke job and `make run` use.

### 9.4 Commands

The `Makefile` names every command a contributor or CI runs, so both run the same thing:

| Target | Runs |
|---|---|
| `make verify` | `./mvnw verify`: formatting, compilation with Error Prone and NullAway, unit and integration tests, ArchUnit, coverage thresholds |
| `make fmt` | Spotless apply |
| `make run` | `docker compose up --build --wait`, after checking that Docker Compose is 2.24 or later and saying so plainly if it is not |
| `make down` | `docker compose down -v`, which also deletes the database volume |
| `make smoke` | Starts the stack as a Compose project of its own, runs the README's walkthrough, then the tests tagged `smoke` against it, and checks the exit code of a graceful stop; it removes only its own stack (#146) |
| `make requirement R=<n>` | The tests of one requirement (§12) |
| `make openapi` | Regenerates `docs/openapi.yaml` (§8.3) |
| `make mutation` | PIT on `entity`, a report without a threshold (§10.4) |

The README gives the raw command next to each target it mentions, so a reader without `make` loses nothing.

### 9.5 README and repository files

- The README's walkthrough is executable. Each of its steps is an `sh` block marked `<!-- walkthrough -->`; the smoke job extracts those blocks in order and runs them with `set -euo pipefail` against the composed stack. A step that expects success runs `curl --fail-with-body`, so an error stops the run; a step that shows a refusal (401, 403, not found) prints the answer, and the smoke test asserts it. A token or id passes from step to step through a shell variable filled by `jq`. CI therefore runs the very commands a reader runs, so the README cannot drift from the service.
- The walkthrough issues two cards and makes one transfer between them, each request with its own fixed UUID as `Idempotency-Key`, and repeats the transfer unchanged to show the same transfer returned and the balance unchanged; it needs no tool beyond the prerequisites.
- The walkthrough expects a fresh stack, and the README says so: "The walkthrough expects a fresh stack; `docker compose down -v` resets it." A second run on the same database stops where it registers its user, since that username already exists; CI starts a new stack every time.
- The README lists its prerequisites: Docker with Compose 2.24 or later, curl 7.76 or later (the first with `--fail-with-body`) and `jq`.
- The smoke job also runs the black-box smoke test (§12), which follows the same steps and asserts what the walkthrough only prints: the masked number, 401, 403, and "not found" for another user's card.
- The smoke test carries the tag `smoke`, and the ordinary build excludes that tag (`excludedGroups`), so `./mvnw verify` needs no running stack. `make smoke` starts the composed stack, runs the walkthrough and then the tests tagged `smoke`; the smoke job runs the same target.
- `.gitattributes` holds `* text=auto eol=lf` and `*.cmd text eol=crlf`: every text file is checked out with LF on every system, so `mvnw` runs inside the Docker build and `docs/openapi.yaml` compares equal (§8.3) after a clone on Windows, and only `mvnw.cmd` keeps the CRLF that Windows needs.

### 9.6 CI and quality gates

**One workflow**, `.github/workflows/ci.yml`, runs on every push to `main` and on every pull request:

- `permissions: contents: read` for the whole workflow; no job writes to the repository.
- `concurrency` per branch, cancelling a superseded run everywhere except on `main`, so every commit of `main` is checked.
- Every action is pinned to a full commit SHA with its version in a comment, so a moved tag cannot change what runs; Dependabot updates the pins.
- Every job runs on `ubuntu-26.04`, has `timeout-minutes`, and checks out with `persist-credentials: false`.
- `lint`, `test` and `smoke` set up the JDK with `actions/setup-java` and `cache: maven`, so a run downloads only what changed; `smoke` needs it for the smoke tests, which are JUnit tests (#144).
- actionlint and gitleaks run from their images, each named by its full version tag and its digest: Dependabot does not update an image in a workflow, so these two are updated by hand (#144).

| Job | Runs |
|---|---|
| `lint` | `./mvnw -B -ntp spotless:check test-compile`: formatting, the Enforcer, which the `validate` phase runs, and a compilation with Error Prone and NullAway; `git ls-files --eol`, which must show every text file stored with LF; hadolint on the `Dockerfile`; actionlint and zizmor on the workflow; gitleaks over the whole history (`fetch-depth: 0`) |
| `test` | `./mvnw -B -ntp verify`: unit and integration tests on Testcontainers, ArchUnit, Liquibase's `updateTestingRollback`, the specification comparison, the traceability test, SpotBugs with FindSecBugs and the JaCoCo thresholds. Test reports are uploaded when the job fails |
| `smoke` | `make smoke`: the composed stack, the README's walkthrough, the tests tagged `smoke`, and a stop that must end with exit code 143 (§7.4). Trivy scans the built image and fails on a `HIGH` or `CRITICAL` vulnerability that has a fix (`--ignore-unfixed`), since one without a fix cannot be cured by the build. On failure the job prints the logs of both containers; it always ends with `docker compose down -v` |
| `dependency-review` | On pull requests only: `actions/dependency-review-action` with `fail-on-severity: high`, the threshold of the image scan, so a pull request that brings a dependency with a known `HIGH` or `CRITICAL` vulnerability does not pass; it needs no more than `contents: read`

**Repository settings**, outside the YAML:

- A ruleset on `main`: changes arrive through a pull request; `lint`, `test`, `smoke` and `dependency-review` must pass; no force push and no deletion; merge commits only, so each phase's history stays readable (§11).
- CodeQL in its default setup, which GitHub runs and updates; a CodeQL workflow of our own is therefore not added, since the two cannot run side by side.
- Secret scanning with push protection, and Dependabot alerts.
- Automatic dependency submission, so the dependency graph, and with it Dependabot alerts and the dependency review, covers the transitive Maven dependencies, not only those `pom.xml` declares.

**Dependabot**, `.github/dependabot.yml`, weekly:

- Ecosystems: `maven`, `docker` (the `Dockerfile`), `docker-compose`, `github-actions` and `pre-commit`.
- Minor and patch updates of one ecosystem come as one grouped pull request; a major update comes alone. Every commit message starts with `chore(deps)`, as Conventional Commits require.
- Major versions of `postgres` are ignored: a new major is a decision of §9.3 with a migration of the data, not an update. Minor versions of the Spring Boot parent are ignored too: moving to the next Boot minor is a decision of §9.1 (#144). So are major versions of `eclipse-temurin`: another Java major moves the base images and the release the build compiles for together, a decision of §9.1 (#149).
- springdoc stays out of the Maven group and arrives in a pull request of its own: its releases do not follow Boot's minor lines, and one built on a newer Boot minor waits for that Boot update (#144).
- Every ecosystem proposes a release only once it is seven days old (`cooldown`), so a release withdrawn soon after its publication, as a compromised one is, never reaches a pull request; security updates do not wait (#144).

**pre-commit**, `.pre-commit-config.yaml`, runs locally what CI would refuse:

- the basic checks: trailing whitespace, end of file, YAML syntax, merge-conflict markers, private keys, no commit to `main`;
- gitleaks and hadolint;
- `conventional-pre-commit` on the `commit-msg` stage, so a message follows Conventional Commits before it exists;
- `./mvnw spotless:check`.

## 10. Testing strategy

Each kind of test proves what the others cannot: the domain's rules on real objects, the service's decisions in isolation, the HTTP contract on a slice, and everything the database, the transaction and the filter chain provide on the running application.

### 10.1 Levels

| Level | Where | Tools | Proves |
|---|---|---|---|
| Domain unit tests (R22) | `entity`, `*Test` | JUnit Jupiter and AssertJ; no Spring, no mocks; a fixed `Clock` and a seeded `SplittableRandom` (#41) | Every rule of §2 on real aggregates and value objects: each method's checks and each error, money arithmetic, the derived statuses, the atomicity of `FundsTransfer` in memory |
| Service unit tests | `service`, `*Test` | Mockito for repositories | The decisions a service makes itself: drawing a card number again, the idempotency branches, the self-modification and last-admin rules, the order of steps in an approval. A test asserts an outcome, never only that a mock was called |
| Controller slice tests | `controller`, `*Test` | `@WebMvcTest` with MockMvc, the security configuration imported, services mocked | The HTTP contract of each endpoint: status, body and headers, validation and its field codes, every JSON setting of §4.1, the mapping of each error category to problem+json |
| Unit tests of adapters | `security`, `exception`, `util`, `config` | JUnit Jupiter | The cipher and the keyed hash, the throttle's keys and windows, the constraint translator with a Russian `ServerErrorMessage` (#52), the startup checks of #56 |
| Integration tests | each package, `*IT` | `@SpringBootTest` on a random port, Testcontainers PostgreSQL, a real HTTP client | Everything a mock would fake: persistence and migrations, constraints, locks and races, transactions, the filter chain, the audit log, the served specification |
| Architecture tests | test root | ArchUnit (§3.4) | The package, dependency, transaction, error and time rules |
| Smoke test | test root, tag `smoke` | A black-box HTTP client against the composed stack (§9.4) | The image, Compose and the README's walkthrough work together |

The starter's test directories, `controller` and `service`, hold the slice and the service tests; every other package has its own test package beside it, and shared support lives in the test root, as the starter's notes describe.

### 10.2 Integration test infrastructure

- **One database per run.** A single PostgreSQL container, started once for the whole run and bound through `@ServiceConnection`, with its image read from `docker-compose.yml` (§9.3); Liquibase migrates it as in production.
- **One application context.** Every integration test uses one composed annotation, `@IntegrationTest`, so Spring caches a single context and the run starts the application once. No integration test uses `@MockitoBean` or its own properties, since either would start a second context with a second connection pool: the test clock, the race gate and the throttle below are real beans of the one context. The context sets `lock_timeout` to one second through the same Hikari property as production (§7.1), so the lock tests finish quickly; the waiting session is the application's, not the test's, so only the application's setting can shorten the wait. The test PostgreSQL runs with `deadlock_timeout=100ms` (`-c deadlock_timeout=100ms` on the container's command), well under the one-second `lock_timeout`, so the deadlock test always meets PostgreSQL's deadlock detection first; the test finds `deadlock detected` in the PostgreSQL container's log (`getLogs()`), so it proves a deadlock and not just any 409, while the service's log holds only the code (§7.2). The startup checks of #56 and the key formats are tested with `ApplicationContextRunner` on the configuration classes alone, without the application.
- **Clean state.** After each test, a JUnit extension truncates every table except Liquibase's own and runs the bootstrap of the first admin again, so every test starts as the real service starts: one admin, nothing else; a test creates the other users it needs through its builders. The same extension resets the throttle and the test clock, since both live outside the database: every test comes from `127.0.0.1`, and failed logins across the run would otherwise exceed the per-address limit halfway through. Tests are not `@Transactional`: a test that rolled back its own transaction would hide the commits, locks and conflicts that §2, §4 and §6 depend on.
- **Controlled time.** The context's `Clock` is a mutable test clock, so a test moves time to expire a card, a token or a throttle window without waiting; no test sleeps.
- **Concurrency.** A barrier on the client side aligns only the start of two requests: inside the server the first may commit before the second reads, and the second would then meet an ordinary domain refusal while the guard under test never runs. So a race on write skew holds both transactions between their read and their write with a race gate, a test `BeanPostProcessor` of the one context that wraps the owner's repository in a Spring AOP proxy (`ProxyFactory` with a `MethodInterceptor`, no AspectJ), inactive until a race test arms it and then holding each transaction on a `CountDownLatch` after it reads the owner; both read before either writes, and the test expects the conflict the guard gives, `request.concurrent_modification` for the three cases of #47 and `block_request.pending_exists` for two block requests, not just any refusal. Production code holds no hook for it.
- **The money invariant.** After every integration test the same extension checks that the balances of all cards add up to their initial balances (§2.3), so any test that moved money wrongly fails, whatever it asserted itself.
- **Keys.** Tests generate their own keys and never use the values of `.env.example` (§7.1).

### 10.3 Tests the design calls for

Gathered from the sections that decided them, so none is lost in phase planning:

| Area | Tests | Section |
|---|---|---|
| Domain | Every method's rules and errors; a refused credit leaves both balances unchanged in memory; an event method sets its time to exactly `now` and changes no other field | §2.3, §2.5 |
| Mapping | The first test of phase 2: typed identifiers in both roles, converters, queries, paging, `persist` without an extra `SELECT`, forced increments; the first mapper, written by hand (phase 3, #165), and `@Immutable` with `@Version` with the first `Transfer` (phase 5), #147 | §2.8 |
| Atomicity | A refused credit and a refused approval leave nothing in the database, and no `Transfer` row | §2.3 |
| Races | Promotion against issue, suspension against issue, close against a block request, two pending block requests, each held by the race gate and expecting its own conflict; two admins demoting each other, held after authorization and before the admins' rows are locked, one succeeding and the other getting `user.last_active_admin`; two issues and two transfers under one idempotency key | §2.3, §4.2, §10.2 |
| Locks | A lock wait beyond `lock_timeout` and a deadlock both answer 409 | §6.4 |
| Constraints | Each mapped constraint provokes its code; every name of §4.4 exists in `pg_constraint` or `pg_indexes`; the translator maps a Russian-locale error; an unknown name answers 500 | §4.4, §6 |
| Migrations | `updateTestingRollback` on an empty database | §6.6 |
| Errors | Every code of §4.4, field codes included, provoked once; the table of codes equals the catalog in both directions; a fault in a filter keeps its status, its format and its request id | §3.3, §4.4, §7.3 |
| Requests | Each JSON setting; an oversized body by `Content-Length` and chunked; deep nesting; a password in a wrong field reaches neither the response nor the log; the username filter's escaped wildcards | §4.1, §4.3, §7.2 |
| Security | Every endpoint as nobody, `USER` and `ADMIN`; another cardholder's ids answer 404; the documentation paths answer 200 without a token; tokens refused for `alg: none`, a wrong key, expiry, a missing `iat`, a password changed after `iat`, a suspended user; passwords at 72 and 73 bytes; the throttle by pair, by address and by IPv6 prefix | §5 |
| Card numbers | No 16-digit number in a `cards` row; a changed ciphertext byte fails decryption; every card has its hash row | §5.4, §6.3 |
| Logs | No password, token or card number in the log of a whole flow; each audit event with its fields; one request id in a response and its log lines | §7.2, §7.3 |
| Documentation | The served specification equals `docs/openapi.yaml`; Swagger UI opens without a token | §8.3 |
| Traceability | Every requirement has its evidence | §12 |

### 10.4 Coverage

JaCoCo merges the unit and the integration tests and fails `verify` below these thresholds:

| Scope | Lines | Branches |
|---|---|---|
| `entity` | 95% | 95% |
| `service` | 90% | 85% |
| The whole code | 80% | 70% |

These are three JaCoCo `check` rules: one per package for `entity` and `service`, one for the bundle. The application class is excluded; nothing else is, and mappers, written by hand, are counted (#165). The bar is highest where the graded rules live and the tests are cheapest, and lower for adapters, whose remaining branches are mostly startup failures.

**Mutation testing** reports, without a threshold, how many changes to `entity` the tests notice: PIT runs on that package alone through `make mutation`, outside `verify`. Coverage says the code ran; mutation testing says the tests would see it change. The PIT plugin for JUnit was last built against JUnit Platform 1.x and takes the launcher from the project; it runs on JUnit 6 with the one the traceability test already needs (#155).

### 10.5 Conventions

- A test's name states the behavior it proves, such as `transferFailsWhenTheBalanceIsInsufficient`; its body reads given, when, then.
- AssertJ for every assertion. Mockito appears only in service and slice tests.
- Test data comes from small builders in the test root (`aCard().blocked().build()`), so a test names only what matters to it.
- No test sleeps, no test retries, and a flaky test is a defect to fix, never to rerun.

## 11. Delivery phases

The design is complete before any code; the code arrives in phases, each a vertical slice that ends green and mergeable.

### 11.1 How a phase runs

- **One branch per phase**, named by its kind and content (`feature/cards`), cut from `main`.
- **The plan comes first.** The phase's first commit is its plan, `docs/superpowers/plans/<phase>.md`: the tasks in order, each with the tests that prove it and the requirements it serves.
- **Test first.** Each behavior starts with a failing test that carries its requirement's tag (§12); the production code follows.
- **ArchUnit rules arrive with their classes.** An ArchUnit rule whose classes do not exist yet fails by default (`failOnEmptyShould`), so each rule of §3.4 arrives with the phase that brings the classes it checks; no rule is switched off with `allowEmptyShould` to pass early. The rule of package dependencies (§3.4) is the one that applies from phase 1: it treats a package without classes as an optional layer (`withOptionalLayers(true)`), so it checks every class that exists and fails on none that does not, which is not `allowEmptyShould`.
- **Small commits** in Conventional Commits, each one building and passing on its own.
- **The design stays true.** A decision that changes in a phase changes here in the same pull request, with a row in the decision log marked *Changed* for a reviewed section.
- **What a phase adds to the API** reaches `docs/openapi.yaml` (`make openapi`, §8.3) and, where a reader would use it, the README's walkthrough (§9.5).
- **A phase ends** in a pull request that passes all four CI jobs (§9.6) and is merged with a merge commit, so `main` shows one merge per phase and each phase's commits stay readable beneath it.

### 11.2 Phases

| # | Branch | Delivers | Requirements | State |
|---|---|---|---|---|
| 0 | `docs/design` | This document and `CLAUDE.md` | — | delivered |
| 1 | `feature/walking-skeleton` | The build with every gate of §9.1; the `Dockerfile`, Compose, the `Makefile`, the CI workflow, Dependabot and pre-commit; an empty Liquibase changelog; `/actuator/health`; the filter chain with the public paths of §5.3 and everything else denied, 401 and 403 already as problem+json (#63), and Spring Boot's generated user switched off (`UserDetailsServiceAutoConfiguration` excluded), so no generated password is logged (§7.2); the error boundary with problem+json for the framework's errors and the `ErrorController`; the request context and logging of §7; configuration binding with its startup checks; the ArchUnit rules that already apply; the traceability test, the specification comparison and Swagger UI; a README that starts the stack and the smoke job that runs it | R15 (first codes), R17, R18, R19, R20, R21, R23, R24 | delivered |
| 2 | `feature/domain-model` | `User` and `Card` with their value objects, event times and errors; their mapping, the card number's cipher and keyed hash, and the migrations of `users`, `cards` and `card_number_hashes`; the domain's unit tests | R1, R2, R3, R16 (card number), R22 | delivered |
| 3 | `feature/auth-and-users` | Login, tokens and their checks, the roles and the paths `/me` and `/admin`, the bootstrap of the first admin, the throttle, the audit log; user management under `/admin/users` and the own password under `/me/password` | R4, R5, R7, R16 (passwords) | planned |
| 4 | `feature/cards` | Issuing with its idempotency key, the admin's lists and actions, the cardholder's cards with search and pages, closing | R6, R8, R9, R12, R13, R14 | planned |
| 5 | `feature/transfers` | `Transfer` and `FundsTransfer`, its migration, `POST /me/transfers` with its idempotency key and the receipt by id | R11 | planned |
| 6 | `feature/block-requests` | `CardBlockRequest`, its migration, submitting, the admin's lists and decisions, the effects of blocking and closing a card on a pending request | R10 | planned |
| 7 | `chore/final-review` | The final README; a review of the whole design against the code | — | planned |

R15 grows in every phase with that phase's codes: each code of §4.4 arrives with the phase that first answers it, together with its test. A phase's pull request sets its row to `delivered`, and the traceability test of §12 requires evidence only for the requirements of delivered phases.

R25 holds from the first push: the repository is public (§12).

**Why this order.** The skeleton comes first, so every later phase lands on a pipeline that already checks everything. The domain and its mapping come before any endpoint, because typed identifiers are the riskiest technical bet (§2.8) and its fallback (§13) changes entities, not controllers. Authentication comes before cards, since every card endpoint needs a role. Transfers need cards, and block requests need both cards and the admin's actions, so they come last. Each aggregate arrives with the phase that first uses it.

### 11.3 Checks the design schedules

| Phase | Check | Section |
|---|---|---|
| 1 | Whether `dependencyConvergence` is quiet under the parent, or `requireUpperBoundDeps` takes its place | §9.1 |
| 1 | The first FindSecBugs findings and the suppressions they need, each with its reason | §9.1 |
| 2 | The first integration test: the typed-identifier mapping, tried in the order (a), (b), (c) | §2.8 |
| 2 | Whether PIT runs on JUnit 6 | §10.4 |
| 3 | The first mapper between typed identifiers and `UUID`, written by hand (#147, #165) | §2.8 |
| 3 | Two admins demoting each other at once: both held by the race gate after authorization, before the admins' rows are locked; one succeeds, the other gets `user.last_active_admin` | §2.3, §10.3 |
| 4 | The races of promotion and suspension against issue, and of two issues under one key | §2.3, §10.2 |
| 5 | The atomicity of a refused credit in the database, and two transfers under one key | §2.3, §4.2 |
| 5 | The lock timeout and the deadlock, once a transfer first locks rows | §6.4, §10.3 |
| 5 | The first mapping of `Transfer`: `@Version` together with `@Immutable` (#147) | §2.8 |
| 6 | The races of close against a block request and of two pending block requests | §2.3, §10.2 |
| 7 | Every rule of §3.4 is in the build, since a rule left out by its phase fails nothing | §3.4, §11.1 |

## 12. Requirements traceability

Every requirement of §1.1 has evidence: a test that carries its number, or a named piece of evidence outside tests. The build checks that the two together cover every delivered requirement, so fit to the assignment is a test result, not a claim.

- A test that proves a requirement carries JUnit's `@Tag` with its number, for example `@Tag("R11")`. `make requirement R=R11` runs everything that proves R11; it stands for `./mvnw clean verify -Dgroups=R11 -Djacoco.skip=true`, because many requirements are proved by integration tests that only `verify` runs, and the coverage thresholds of §10 would fail on a subset of the tests.
- `make requirement` fails when no test ran, and its message points to `make smoke`: a requirement proved only by the smoke test, such as R21, has no test in the ordinary build, and a mistyped number must not pass with zero tests either. After the run it sums `tests` minus `skipped` over `target/surefire-reports/*.xml` and `target/failsafe-reports/*.xml`; a zero sum fails it. The sum covers both plugins, because a requirement proved only by integration tests runs no unit test; `clean` keeps the reports of an earlier run out of it; and a disabled test proves nothing, so it does not count. `failsafe-summary.xml` has no `tests` attribute and adds nothing.
- One test reads the numbers of §1.1 and the table of requirements proved outside tests below, both from this document, so the list lives in one place. The test reads which phases of §11.2 are delivered and requires evidence only for their requirements; a phase's pull request marks its row, so the check grows with the code and covers every requirement once phase 7 is merged. A requirement listed in several phases, such as R15 or R16, is required once the first of them is delivered; a requirement listed in no phase, R25, is required from the start. It finds the tests through the JUnit Platform launcher (`LauncherFactory.create().discover(…)` over `com.example.bankcards`) and reads `TestIdentifier.getTags()`, the tags `-Dgroups` filters on. The check and `make requirement` therefore see the same tags, including two tags on one element, which compile into the `@Tags` container, tags inherited from a class, and tags inside a composed annotation. The launcher API comes from `junit-platform-launcher` in `test` scope. The test fails when:
  - a requirement of a delivered phase, or of no phase, has no tagged test and no row below;
  - a tag names a number that §1.1 does not have, such as a typo;
  - a row of the table below names a number that §1.1 does not have;
  - a number has both a tagged test and a row below, so the row goes once a test exists;
  - it finds no requirement row or no phase row at all, or a phase whose state is neither `planned` nor `delivered`, so a broken table cannot pass silently or switch the check off.
- R21 and R24 are proved by tests: the smoke test, which runs against the composed stack, carries `R21` and `smoke` (§9.4, §9.5); an ArchUnit rule that every package lies in the starter's set, and a file test that the tree holds no `README_*.md`, carry `R24`. The starter's files are not imported: its `README_*.md` notes, which the assignment asks to delete, never enter the repository, so the file test holds from phase 1, and its packages appear as code arrives in them.

Requirements proved outside tests:

| Requirement | Evidence |
|---|---|
| R20 | CI runs the README's walkthrough against the composed stack (§9.5) |
| R23 | `pom.xml` (the Spring Boot parent, the Spring Data JPA starter, `release` 21 and the Enforcer's `requireJavaVersion`), the `Dockerfile` and the Compose file (§9.1–§9.3) |
| R25 | The repository is public on GitHub |

No table of requirements and tests is kept by hand.

## 13. Revisit triggers

Conditions under which a decision is revisited, and what changes then. None of them holds for the assignment; each is written down so that the change, when it comes, is already understood.

- **Typed identifiers stop mapping** (a Hibernate release refuses the basic types of #152, and mapping (b) of §2.8 fails too): entities store plain `UUID`, and their accessors and domain method signatures convert at the entity boundary, so services keep the typed identifiers. The repositories become `JpaRepository<Card, UUID>`, since the identifier parameter must equal the entity's identifier type; typed identifiers survive there only in default methods that unwrap them. The mix-up protection of `requestBlock(…)` and `FundsTransfer.execute(…)` stays, because it lives in the signatures.
- **PIT stops running on the project's JUnit** (it runs on JUnit 6, §10.4): mutation testing waits for a PIT JUnit plugin built for that platform, and `make mutation` is removed until then.
- **PostgreSQL runs outside the composed stack:** its own log records an error with its `DETAIL`, which quotes row values (§7.2); the deployment sets `log_error_verbosity = terse` and keeps `log_parameter_max_length_on_error` at its default, 0.
- **More than one instance:** the throttle of #81 moves to a gateway or a shared store.
- **A key must be rotated:** the card encryption key gets a new version byte and the old key stays readable until a migration re-encrypts every row; a new token signing key ends every token at once, which costs one login per user within 30 minutes.
- **A new card hash key:** it changes every hash, so one migration decrypts each number and writes its new hash, while the unique index guards the result.
- **Another service verifies the tokens:** the signing moves to an asymmetric algorithm, so verifiers hold only a public key.
- **Many users behind one NAT:** they share the per-address budget of #81; a deployment that serves such networks raises it or moves the throttle to a gateway.
- **Lists grow large:** composite indexes for the default sorts, such as `(cardholder_id, issued_at desc, id)` where `closed_at is null`; until then the foreign-key indexes serve the lists.
- **Passwords need a list or more length** (#171): a local list of common and compromised passwords is read at every setting of a password, with no outbound request; passwords above 72 bytes, such as the 64 Cyrillic characters NIST recommends, need a pre-hash before BCrypt, or Argon2id, which brings BouncyCastle.
- **A third user state appears**, such as locking after failed logins: `UserStatus` gains a value; nothing else changes, and generated clients accept it, since the specification lists the user status as `x-extensible-enum` (§8.2).

## 14. Approaches

What the assignment fixes, and what is chosen within it.

| The assignment fixes | Chosen within it | Why |
|---|---|---|
| Java 17 or later | Java 21 | #2 |
| Spring Boot | Spring Boot 4.1.x | #3 |
| Spring Security with JWT; roles `ADMIN` and `USER` | Spring Security OAuth2 Resource Server; roles without hierarchy, only a `USER` holds cards | #5, #44 |
| Spring Data JPA | JPA annotations on the domain entities | #4, #7 |
| PostgreSQL or MySQL | PostgreSQL | #53 |
| Liquibase, migrations in `src/main/resources/db/migration` | YAML changelogs in that directory, as the starter's README asks, each with a rollback tested in the build | #97 |
| Swagger UI and OpenAPI in `docs/openapi.yaml` | Generated by springdoc from the code; the committed file is checked against what the service serves | #104 |
| Docker Compose for development | The starter's `docker-compose.yml` runs PostgreSQL and the service, built from a two-stage `Dockerfile` | #110, #111 |
| Unit tests of the key business logic | Domain rules unit-tested on real objects, without mocks | #119 |
| The starter's packages and directories | Kept, each package given a DDD role | #6, §3 |
| Card number encrypted and masked | Generated with a Luhn check digit, encrypted at rest, shown only masked | #14, #85 |
| Data encryption | Card numbers encrypted with AES-256-GCM and found through a keyed hash; passwords stored as BCrypt hashes, which are one-way rather than encrypted (§1.2) | #85, #86 |
| Validation and error messages | problem+json with a stable `code`; each value's rule lives in its value object, and each field error carries its rule's code | #66, #77 |
| Filtering and pagination | Filters per list, pages of at most 100, sorting by allowed properties only | #54, #68 |
| A README with run instructions | An executable walkthrough that CI runs | #57 |
| A public git repository | GitHub, with CI and a ruleset on `main` | #115, #116 |

## 15. Decision log

Each decision records why. A change to a decision the repository already holds updates its row, marked *Changed*, with what changed and why.

| # | Area | Decision | Why |
|---|---|---|---|
| 1 | Language | English everywhere in the repository, README included | One language for code, documents and history |
| 2 | Platform | Java 21 (LTS) | The mainstream LTS: records, sealed types, pattern matching for `switch`, virtual threads; every library supports it |
| 3 | Framework | Spring Boot 4.1.x | The current line, and the one springdoc 3.2, the OpenAPI library, is built on |
| 4 | Persistence | Spring Data JPA | Required by the assignment |
| 5 | JWT | Spring Security OAuth2 Resource Server (Nimbus) | Spring Security's own JWT support: it signs and verifies tokens with the Jackson 3 of Boot 4 and adds no library of its own |
| 6 | Packages | The starter's layered packages, each given a DDD role; ArchUnit enforces the dependency rules | The assignment requires its directories; reshaping them would cost points |
| 7 | DDD style | Pragmatic: JPA annotations on the domain entities | One model carries both the rules and the mapping; the domain still depends on no Spring type (§2.5) |
| 8 | Language of the domain | Banking terms (`cardholder`, `close`, `suspend`); framework terms only in adapters | Ubiquitous language comes from the domain, not from libraries |
| 9 | Registration | Only admins register users | The assignment gives user management to the admin; fewer attack surfaces |
| 10 | First admin | Created at startup from `ADMIN_USERNAME` and `ADMIN_PASSWORD` when absent | No credentials in the repository or in migrations |
| 11 | User management | Register, change role, change password, suspend, reactivate; a suspended user loses access at once | Deleting a user would break history; suspension is reversible |
| 12 | Authorities | Role and status are read from the database on every request; the token carries only the user id | A demotion or suspension applies at once, not after the token expires |
| 13 | Last admin | No one can suspend or demote themselves or the last active admin | Otherwise the system can end up without an admin, and the startup bootstrap would not help: the user exists, only suspended |
| 14 | Card number | Generated by the server with a Luhn check digit; encrypted at rest; shown only masked | Required by the assignment: encryption and masking |
| 15 | Expiry | Month and year, valid to the end of the month; default four years after issue | This is how real cards work |
| 16 | Expired status | Derived from the expiry date and the business date, never stored; wins over `BLOCKED`; final | A status cannot go stale, and nothing has to run on a schedule |
| 17 | Money | One currency (RUB), `BigDecimal` with scale 2, `NUMERIC(19,2)`, never negative | Exact decimal arithmetic; the database constraint guards against a code defect |
| 18 | Funding | Only an initial balance at issue; no top-up | The assignment has no top-up, and transfers need nothing more |
| 19 | Card deletion | A soft delete called "close", only at a zero balance, otherwise conflict | Transfers refer to the card, and money must not vanish |
| 20 | Funds on an expired card | Frozen; recorded as a known limitation | Payout and reissue are outside the assignment |
| 21 | Block request | The cardholder submits, an admin approves or rejects; one pending request per card; only for an `ACTIVE` card; a direct block approves it and a close cancels it, in the same transaction | The assignment: the user "requests", the admin "blocks"; a request must not hang on a dead card |
| 22 | Transitions | Strict: an action invalid in the current state is a conflict, never a silent no-op | Clear rules that tests can pin down |
| 23 | Transfer | Own cards only; both `ACTIVE`; positive amount not above the balance; never to the same card; both rows locked in id order | The assignment: transfers "between own cards"; consistency of money |
| 24 | Foreign card | Answered as "not found" | Does not reveal that the card exists |
| 25 | Tokens | Access token only, 30 minutes | Refresh tokens are outside the assignment; a short lifetime limits a leak |
| 26 | Identifiers | UUID, one typed record per aggregate; plain `UUID` only in DTOs; generated by the service as UUID v7 | An identifier in a URL cannot be guessed; types stop mix-ups; v7 keeps indexes compact |
| 27 | Passwords | `PasswordHash` value object; the domain never hashes | A raw password cannot be stored by mistake, and the hash never reaches a log |
| 28 | User status | `UserStatus` enum (`ACTIVE`, `SUSPENDED`) | The bank's terms; the security adapter maps `ACTIVE` to Spring Security's `enabled` |
| 29 | Event times | One type per business event under a sealed `EventTime`; each write-once field has one writer, checked by ArchUnit | Moments cannot be assigned to each other or overwritten |
| 30 | Block decision | A `Decision` value object holding the outcome, the decider and the time | A decision exists whole or not at all |
| 31 | Clock | A single microsecond-tick `Clock`; `now()` calls are forbidden elsewhere; business time zone `Europe/Moscow` | Testable time, and timestamps survive a PostgreSQL round trip |
| 32 | Version | `Long version` on every aggregate; `@Immutable` on `Transfer` | Optimistic locking; Spring Data persists a new aggregate without an extra `SELECT`; one rule covers all four aggregates and keeps Spring Data types out of the domain |
| 33 | Aggregate as factory | `User.issueCard` creates a `Card`; `Card.requestBlock` creates a `CardBlockRequest`; the created aggregates' factories are package-private | The owner's rules (an active customer as cardholder; one's own active card) live where they cannot be skipped and are unit-tested without mocks |
| 34 | Approval order | The service blocks the card first, then approves the request | The card itself refuses a card that is no longer active, so an expired card's request cannot be approved |
| 35 | Write-once in the mapping | `@Column(updatable = false)` on every field fixed at creation; ArchUnit confines each `EventTime` constructor to its event method | A defect cannot turn into an `UPDATE`, and a deliberate unwrap is confined to the one writer |
| 36 | Converters | One abstract `EventTimeConverter` (and one for identifier references); three lines per concrete type | Typed fields stay cheap to map |
| 37 | Typed identifiers verified first | The first integration test of phase 2 checks the whole typed-identifier mapping; the fallback is written down in §13 | It is the riskiest technical bet of the model; a known fallback keeps it from blocking the phase |
| 38 | `today` | Derived from the same instant as `now`, never read separately | Two reads around midnight would name different days |
| 39 | Money bounds | `Money` rejects amounts above `NUMERIC(19,2)`; a credit beyond it is `BalanceLimitExceeded` | An oversized amount is a 400 or 409, never a database 500 |
| 40 | Same-card transfer | `SameCardTransfer`, invalid, checked before any card is loaded | The request is wrong whatever the state, and a late check would surface a misleading error |
| 41 | Card number generation | `CardNumber.generate(bin, random)` in the domain, from an injected `RandomGenerator` (`SecureRandom` in production, a seeded `SplittableRandom` in tests) and a configured BIN; the service checks the keyed hash before inserting and draws again up to a fixed number of attempts; the unique index answers a race with 409 | The Luhn rule lives in one type; a seeded generator makes tests repeatable, which production's `SecureRandom` (`NativePRNG` on Linux) cannot, as it only adds a seed to its entropy; retrying after a unique violation is impossible inside the same transaction |
| 42 | Username | Normalized to lower case with `Locale.ROOT` by the value object | `Admin` and `admin` cannot coexist, and the Turkish-locale `ı` cannot break it |
| 43 | Funds transfer | A stateless domain service `FundsTransfer` in `entity` checks ownership and distinct cards, debits, credits and records the `Transfer`; the application service only locks, loads and saves | Evans' own example of a domain service; the rules of money are unit-tested on real cards without mocks, and `Transfer` stays a record of a fact that changes nothing |
| 44 | Cardholders | Only a `USER` holds cards (`CardholderNotCustomer` otherwise); roles have no hierarchy, and an admin does not use the cardholder's endpoints | Separation of duties: an admin sets the initial balance, so an admin must not issue a card to themselves |
| 45 | Promotion | A user holding an open card cannot be promoted to `ADMIN` (`UserHoldsCards`); demotion is free | "Only customers hold cards" must hold at all times, not only at issue |
| 46 | Identifier mapping | The first phase 2 test tries, in order: (a) a basic type everywhere through a converter or `JavaType`, (b) embeddable everywhere with `@AttributeOverride` on references, (c) plain `UUID` in entities; identifier records are `Serializable` | One `@Embeddable` type cannot also take a converter, so the identifier and the reference need one shared mapping; (b) is guaranteed by JPA and keeps (c) a distant last resort |
| 47 | Write skew | An aggregate that creates another is loaded with `OPTIMISTIC_FORCE_INCREMENT` (`User` for `issueCard`, `Card` for `requestBlock`) | Optimistic locking checks only written rows; without the increment, promotion and issue, suspension and issue, or close and block request could both commit and break #44, #45 or #21 |
| 48 | Transfer locking | Both cards are locked in one query filtered by holder and open state, ordered by id; the domain check stays as a second line | Another user's rows are never locked by a forged id, and the id order still prevents deadlock |
| 49 | Check, then change | Inside a domain operation (`FundsTransfer`, each aggregate method) every check runs before the first change; where the application service coordinates several aggregates, the transaction gives atomicity (#50). | A refused credit after a done debit would leave the operation half-applied in memory and depend on the rollback alone |
| 50 | Domain errors | Unchecked: every one extends `DomainException extends RuntimeException`; no exception is caught inside `@Transactional`; ArchUnit enforces all three, the last as "no try/catch block in `service`". | Spring rolls back only on unchecked exceptions. A caught domain error commits whatever changed before it; a caught JPA error, or one that crossed a nested transactional proxy, turns the real error into `UnexpectedRollbackException` |
| 51 | Setting versus transition | `changeRole` and `changePassword` set a value and accept the current value again; the role rules fire only on a real change. Strict transitions (#22) cover lifecycle actions | Matches HTTP `PUT`; a value set twice is not an invalid state |
| 52 | Constraint names | Read from the PostgreSQL error's structured constraint field (`PSQLException.getServerErrorMessage().getConstraint()`), Hibernate's parsed name only as a fallback; one translator class owns the driver dependency | Hibernate 6.6 and 7.4 parse English message text, so a Russian-locale server would turn a 409 into a 500 |
| 53 | Database | PostgreSQL | The assignment allows PostgreSQL or MySQL. The design relies on what PostgreSQL has: a partial unique index for the one pending block request per card, `timestamptz`, the constraint name as a structured field of the error protocol (#52), and rows locked in the order of `ORDER BY … FOR UPDATE` (#48) |
| 54 | Card search | A cardholder's cards filter by status and by the last four digits, sort by an allow-listed set of fields and come in pages of bounded size | The assignment asks for search with pagination; the last four digits are the part of the number stored in clear, so they are what can be searched |
| 55 | Traceability | *Changed* (§11.2, §12): evidence is required only for the requirements of delivered phases, read from the State column of §11.2. Tests carry JUnit `@Tag("R<n>")` for the requirement they prove; one test finds the tests through the JUnit Platform launcher, reads §1.1 and the outside-tests table of §12 from this document, and fails when a requirement has neither a tagged test nor a row there, when a tag or a row names no requirement, or when a requirement has both; `make requirement R=<n>` runs one requirement's tests and fails when none ran | Fit to the requirements is checked by the build against the same tags `-Dgroups` selects, the list of evidence lives in one place, and a reviewer can run the tests of one requirement |
| 56 | Development secrets | Compose runs the `dev` profile on the committed `dev-only-…` values; outside `dev` the service refuses them, and every key's format is validated at startup | A clean clone starts with no setup step, and the published keys can never run a deployment |
| 57 | Executable README | CI extracts the README's marked walkthrough blocks and runs them against the composed stack | The README a reviewer follows is the one CI has just run |
| 58 | Domain errors | Live in `entity` with the model; `exception` holds the error boundary: the problem+json handler and the constraint translator | A domain error is part of the domain's language and is thrown by the model; turning it into HTTP is the adapter's job |
| 59 | Service contract | Services take typed identifiers and value objects and return aggregates, read models or pages of them; card reads return `CardView` with the status derived from the use case's `today`; requests, responses and HTTP types stay in `controller` and `dto`; no domain type appears in a controller signature | Use cases stay independent of the transport, the status uses the one clock read of the use case (#38), and nothing reaches the API except a response record written for it |
| 60 | Transaction boundary | `@Transactional` only in `service`, `readOnly` for reads; `spring.jpa.open-in-view=false`; no `@Service` class depends on another; the only read outside a service is the security adapter's lookup of the current user | Every use case runs in one transaction; no nested transactional proxy can turn an error into `UnexpectedRollbackException` (#50) |
| 61 | Composition | `config` is the composition root and nothing depends on it; only `config` reads properties (`@Value`, `@ConfigurationProperties`) and passes consumers their own settings records or ready objects such as the cipher and the `JwtEncoder`; `util` is plain Java; the card-number converter is a Spring bean in `repository`; the first admin is created through `UserService` | Every property and its check live in one place, keys never travel as strings, and the domain and services never hold a secret |
| 62 | Plain Java source | Records for value objects and DTOs; aggregates written by hand; annotation processors only add new files and never change an existing class, and the build's banned-dependency list keeps it so (§9) | Aggregates expose only intention-revealing methods, and every line of a class is visible to ArchUnit, JaCoCo, Error Prone and a reviewer |
| 63 | Errors outside Spring MVC | The entry point, the access-denied handler and the firewall's rejected-request handler delegate to Spring MVC's `HandlerExceptionResolver`; the filter chain permits the `ERROR` dispatch, and an `ErrorController` in `exception` renders `/error` as problem+json | 401, 403, a rejected request and a fault in a filter reach the client in the same problem+json as every other error and with their real status, and `security` does not depend on `exception` |
| 64 | URL scheme | `/api/v1`, with `/auth` public, `/me` the caller whatever the role, its cardholder resources needing `USER`, and `/admin` the bank employee; access is decided by the path | Roles have no hierarchy (#44), so each role's resources have their own area, the caller's own account is one place for both roles, and a new endpoint takes its access rule from where it lives |
| 65 | HTTP methods | A value that is set is a `PUT` and idempotent; a lifecycle transition is a `POST` to an action sub-path and strict; closing a card is a `DELETE` | The methods carry the domain's distinction between setters and transitions (#22, #51) |
| 66 | Error format | problem+json (RFC 9457) with `type` `about:blank` and a stable `code`; validation errors list every field with the code of its rule; one checked table of codes | Clients branch on a code that never changes; a test keeps the table and the code base in step |
| 67 | JSON values | Money as a decimal string; expiry as `YYYY-MM`; instants in UTC; absent values as `null`; unknown properties rejected | Amounts stay exact in every client, and a typo in a request is an error |
| 68 | Lists | `page`, `size` up to 100 and allow-listed `sort` with `id` as the last key; out-of-range values are 400; `LIKE` patterns escape their wildcards; a page record of its own | Pages are bounded and stable, and the JSON does not depend on Spring Data's classes |
| 69 | Created resources | 201 with `Location` and the resource; each has a `GET` by id | A client can find what it created, including a transfer as a receipt |
| 70 | Balance | A property of every card response; `GET /me/cards/{cardId}` shows one card's balance | The balance belongs to the card (§2.9), so it needs no endpoint of its own |
| 71 | Login errors | One 401, `auth.invalid_credentials`, for an unknown user, a wrong password and a suspended user; an unknown user is checked against a dummy hash, and the status only after the password (§5) | Neither the answer nor its timing reveals which usernames exist or which accounts are suspended |
| 72 | Transfer receipts | *Changed* §2.7: `TransferNotFound` joins the not-found errors, for `GET /me/transfers/{transferId}` | A transfer is looked up by id (#69), and another cardholder's transfer must answer as absent, like a card (#24) |
| 73 | Passwords | 8 to 72 bytes in UTF-8, at registration, password change, login and for `ADMIN_PASSWORD` | BCrypt reads only 72 bytes: a longer password cannot be hashed (a 500) and would match on its first 72 bytes at login |
| 74 | Zero amount | *Changed* §2.3, §2.7: `NonPositiveTransferAmount`, invalid, is the error of `Transfer.requirePositive`, `requireDebitable` and `requireCreditable` for an amount that is not positive | Zero is a valid `Money`, since a balance may be zero, so a transfer of zero needs its own error and code |
| 75 | Idempotent money requests | *Changed* §2.1, §2.2, §2.3, §2.5, §2.7: issuing a card and executing a transfer require `Idempotency-Key`; `Card` and `Transfer` store the key, a card's key unique among all cards and a transfer's unique per cardholder, and `Card` stores its `initialBalance`; a repeat of the same request returns the stored card or transfer, a different request under the same key is `IdempotencyKeyReused`; a transfer looks the key up before and after locking its cards | These two requests create or move money, and every other `POST` is safe to repeat by itself; the created aggregate is the stored result, the initial balance a card keeps tells a repeat from a different issue, and a card's key is global because the admin who sends it is not the cardholder |
| 76 | JSON settings | Every JSON behavior of §4.1 is configured explicitly and has its own test | The defaults of Spring Boot and Jackson 3 differ, and the API's contract must not depend on either |
| 77 | One rule per value | *Changed* §2.2: `Money.parse(String)` and `Money.PATTERN`; request fields are validated by annotations that build the value object, and each field error carries the rule's code | A rule checked twice drifts and makes one of its codes unreachable; this way every code can be provoked and tested |
| 78 | Names | *Changed* §3.1, §3.4: an acronym is written as a word (`Dto`, `Jwt`); classes in `dto` are `<Action>Request`, `<Resource>Response`, `<Resource>Mapper` or a `Valid<Value>` constraint with its validator, checked by ArchUnit with MapStruct's generated `…MapperImpl` exempt | The Google Java Style Guide's camel case, as Spring writes `JwtDecoder`; a name by role says where a class goes, and the package already says it carries data |
| 79 | Own password | *Changed* §2.3: every user, admin or cardholder, changes their own password with `PUT /me/password`, giving the current one; a wrong current password is 400 `auth.wrong_current_password`; the admin's endpoint refuses the caller's own id (`user.self_modification`); `/me` is the caller whatever the role, and its cardholder resources need `USER` | The user takes the password out of the admin's knowledge; a stolen token alone cannot replace any password, an admin's included; the token stays valid, so a 401 would mislead the client |
| 80 | Token revocation | *Changed* §2.2, §2.3, §2.5: `User.passwordChangedAt`, a `PasswordChangedAt` event time set by `register` and `changePassword(passwordHash, now)`; the security adapter refuses a token issued before it, compared at whole seconds | A password changed after a suspected theft also ends the stolen token, at the cost of one comparison on a user the adapter reads anyway (#12); an admin's reset works the same way |
| 81 | Attempt throttling | In memory, with no new dependency: login failures per username and client address and per client address, own-password attempts per user and client address; five per pair and fifty per address in fifteen minutes answer 429 `auth.too_many_attempts` with `Retry-After` | A password cannot be guessed at the speed of the server, one password cannot be sprayed across many usernames, no one can lock a victim out or use up an owner's attempts, and the limit reveals no more than the 401 of #71 |
| 82 | Token signing | HS256 with a 256-bit key; the decoder accepts HS256 only; claims `iss`, `sub`, `iat`, `exp`; 30 minutes | The service issues and verifies its own tokens, so the key never leaves it, and a token with another algorithm or `alg: none` is refused |
| 83 | Token checks | Issuer, type and expiry with zero clock skew on the shared `Clock`; `iat` required; the user loaded by `sub` must exist, be active and have set their password before `iat`; bearer header only, sessions `STATELESS`, CSRF protection off | The process that issues a token checks it, so no skew is needed, and tests control time; a token in a header is never sent by a browser on its own, so there is nothing to forge across sites |
| 84 | Authorization | Roles by path in the filter chain, denied by default; ownership by the caller's id in every query; one test calls every endpoint as nobody, `USER` and `ADMIN` | Each concern is decided in one place, and a forgotten rule fails a test instead of opening an endpoint |
| 85 | Card number protection | AES-256-GCM with a random nonce and a key-version byte passed as associated data; HMAC-SHA256 with a separate key for the unique lookup; only the last four digits in clear | Tampering fails decryption, equal numbers look different at rest, each key, equally secret, serves one purpose, and a key can be rotated |
| 86 | Password hashing | BCrypt, cost 12, behind `DelegatingPasswordEncoder` | Each hash names its algorithm, so a stronger one can follow without a migration; tests lower the cost to stay fast |
| 87 | Secrets in memory | Bound as a type whose `toString()` hides the value; the actuator exposes only health | A secret cannot reach a log or a configuration dump by accident |
| 88 | Headers and CORS | Spring Security's defaults, plus `frame-ancestors 'none'` and `no-referrer`; no CORS configuration | The API is never framed and leaks no referrer, and no other origin can call it from a browser |
| 89 | Audit log | *Changed* (§7.3): access denials (`access.denied`) and refused tokens (`token.refused`, with the reason) are recorded too. One `audit` logger records failed and throttled logins, password and role changes, suspensions, card lifecycle actions and block-request decisions, with actor, object and client address, never a password, a token, a card number or an unknown username | Security events can be traced to a person and an address, as OWASP Top 10 (2021) A09 and the OWASP Logging Cheat Sheet expect, authorization failures included, without the log becoming a store of secrets |
| 90 | Request context | A filter before Spring Security creates a request id and puts it and the client address into the MDC, also on the `ERROR` dispatch; a filter after the token check adds the caller's id; every response carries `X-Request-Id` | Services log audit events without HTTP types, every line of one request shares its id, the error page's lines included, and a client can quote the id |
| 91 | Request id in errors | *Changed* §2.3, §4.2, §4.4: every problem+json carries `requestId`, the value of `X-Request-Id`, and `instance` stays the request path; the block request's path variable and parameter become `blockRequestId` | An error read without its headers still leads to its log lines, a 500 says nothing else, and no response uses one name for two things |
| 92 | Request size | *Changed* §4.1, §4.4: a request body above 16 KB is 413 `request.too_large`; Jackson's read constraints bound string length and nesting depth | The largest request is well under 1 KB, so a bigger body is never legitimate, and the server reads no more than it needs |
| 93 | Schema names | Plural snake_case tables; explicit names for every constraint and index: `pk_`, `fk_`, `uq_`, `ck_`, `ix_` followed by the table and the columns or rule | A name says what broke, the unique names stay a stable contract (§4.4), and no generated name differs between databases |
| 94 | Card number lookup | *Changed* §4.4, §5.4: the keyed hash lives in `card_number_hashes`, one row per card, written by the service in the issuing transaction; its unique index is `uq_card_number_hashes_number_hash` | The hash answers one lookup question and is no property of the card, so `Card` stays as §2 defines it and no Hibernate extension writes two columns from one field |
| 95 | Expiry in the database | The first day of the expiry month, as `date`, with a `CHECK` on the day | "Expired" becomes one comparison with the first day of the current month |
| 96 | Column types | `uuid`, `timestamptz`, `numeric(19,2)`, enumerations as `varchar` with a `CHECK`; every one-row invariant repeated as a `CHECK`; every foreign key indexed and none cascading | The database refuses what the domain refuses, and no delete exists to cascade |
| 97 | Migrations | Liquibase YAML, one changeset per file under a master changelog; every changeset has a rollback, and one integration test runs Liquibase's `updateTestingRollback`; `CHECK`s and the partial index as `sql` changes with explicit names; Hibernate `validate` at startup | The schema has one owner and one history, the application starts only on a schema that matches its mapping, and a broken rollback fails the build, not a deployment |
| 98 | Bounded waits | *Changed* §4.4: connections set `lock_timeout=5s` and `idle_in_transaction_session_timeout=30s`; a lock timeout, a deadlock and a stale version are handled through their common parent `ConcurrencyFailureException` and answer 409 `request.concurrent_modification` | A request never waits without end on a row lock, a stuck transaction cannot hold its locks, and none of these cases becomes a 500, whichever subclass a given Hibernate version raises |
| 99 | Configuration | Non-secret settings with defaults in `application.yml`; secrets only from the environment, without defaults; the service's settings under `bank.*`, bound and validated in `config`; no profile means production rules, `dev` only accepts the development secrets and writes plain logs | A deployment cannot start on a forgotten or published secret, and a reader finds every setting and its default in one file |
| 100 | Logging | Standard output; Spring Boot's structured JSON outside `dev`; request id, client address and user id on every line; one line per request; 4xx at `DEBUG`, 500 at `ERROR` with its cause; no SQL or bind logging in any profile | A collector reads fields, a 500 is found by its request id, and the log never holds what the database protects |
| 101 | Database session settings | `lock_timeout` and `idle_in_transaction_session_timeout` passed through Hikari's data-source properties, apart from the URL | A deployment's own JDBC URL cannot drop the bounds of #98 |
| 102 | Default time zone | *Changed* §3.4: outside `config`, ArchUnit also bans `ZoneId.systemDefault()`, `TimeZone.getDefault()`, `java.util.Date` and `java.util.Calendar`; the image sets `TZ=UTC` | No code can depend on the host's zone, as §7.1 promises, and the image does not depend on the host either |
| 103 | Shutdown and logs | Compose `stop_grace_period: 30s` over a 20-second shutdown phase, `ENTRYPOINT` in exec form; JSON logs in Elastic Common Schema; a 4xx logs its code, never an exception's message, and no `detail` quotes a request value | A clean stop is never cut by `SIGKILL`; log fields have standard names; a password typed into the wrong field never reaches a log or a response |
| 104 | API documentation | springdoc generates the OpenAPI 3.1 specification from the code; `docs/openapi.yaml` is the committed YAML, compared with the served one by a test and replaced by `make openapi` | The code is the one source, the assignment's file exists and never drifts, and a contract change shows in the diff |
| 105 | Deterministic specification | Sorted keys and the one server `/` | The same code gives the same file on every machine, so the comparison is exact |
| 106 | Documented errors | One `Problem` schema; an `OperationCustomizer` adds the error responses by one rule; the `code` property lists the catalog of §4.4 as `x-extensible-enum`, and so does `UserStatus` | Every operation documents its errors without repeating them, the codes in the specification are the codes in the service, and a new code or user state breaks no generated client |
| 107 | Swagger UI | Public and served in every profile, from the service's own origin | The assignment asks for it, the specification reveals nothing the API does not answer, and its requests need no CORS |
| 108 | Line endings | `.gitattributes`: `* text=auto eol=lf`, `*.cmd text eol=crlf` | A clone on Windows builds and passes the specification test like any other, and `mvnw` runs in the Docker build |
| 109 | Build | Maven Wrapper; the Spring Boot parent manages versions, other versions are properties; Error Prone with NullAway in JSpecify mode and `-Xlint:all -Werror`, constructors calling no overridable method; Spotless with google-java-format; SpotBugs with FindSecBugs on `SECURITY` at a fixed threshold, each suppression named with its reason; Surefire for `*Test`, Failsafe for `*IT`; ArchUnit's core artifact run from Jupiter tests; reproducible jar; Enforcer bans Lombok and JUnit 4, requires JDK 21 and one version per library | Defects that a compiler or an analyzer can find fail the build, and the build gives the same result on any machine |
| 110 | Image | Two stages on Temurin 21 Alpine images pinned by digest; tests neither run nor compile in the image; layered jar; non-root user `65532`; exec-form `ENTRYPOINT`; `TZ=UTC`; `.dockerignore` as an allow-list | A small image that rebuilds only what changed, runs as no root, stops cleanly and holds only what it names |
| 111 | Compose | The starter's `docker-compose.yml`; PostgreSQL 18 pinned by digest, the image the integration tests read from the file, given only its own variables; one database password for both services through a YAML anchor; explicit health-check timings and `--wait`; ports on `127.0.0.1`; a read-only service container without capabilities | The stack starts in order with one command, tests run on the database the stack runs, updated with it, each container holds only its own secrets, and nothing of it is reachable from the network |
| 112 | Commands | A `Makefile` names every command, and CI runs its targets | A contributor and CI run the same commands, and the README shows the raw ones |
| 113 | Security analysis | *Changed* §1.3, §5.8: SpotBugs with FindSecBugs, limited to the `SECURITY` category, runs in `verify` and joins the evidence for security | Source-level security defects fail the build, beside CodeQL on GitHub and the image scan |
| 114 | Database password in Compose | *Changed* §7.1: the development database password is the default of `POSTGRES_PASSWORD` in `docker-compose.yml`, shared through a YAML anchor, not a value of `.env.example` | PostgreSQL receives none of the service's secrets, and the two sides of one password cannot differ |
| 115 | CI | One workflow with read-only permissions, actions pinned by SHA, per-branch cancellation except on `main`; jobs `lint`, `test` and `smoke`, and `dependency-review` on pull requests; Maven cache; Trivy and the dependency review fail on `HIGH` and `CRITICAL` findings | Every gate a reviewer could ask for runs on every pull request with the least rights, and a moved tag cannot change it |
| 116 | Repository settings | A ruleset on `main` requiring the four jobs and merge commits; CodeQL default setup; secret scanning with push protection; Dependabot alerts with automatic dependency submission | Nothing reaches `main` unchecked, and GitHub's own scanners watch the code, the history and every transitive dependency |
| 117 | Dependency updates | Dependabot weekly for Maven, Docker, Compose, Actions and pre-commit; minor and patch grouped per ecosystem, majors alone, `chore(deps)`; PostgreSQL majors ignored | Updates arrive small and reviewable, in the commit convention of the repository, and a database major stays a decision |
| 118 | pre-commit | The basic checks, gitleaks, hadolint, `conventional-pre-commit` and `spotless:check` | A contributor meets CI's refusals before the commit, not after the push |
| 119 | Test levels | Domain unit tests without mocks; service unit tests with mocked repositories for the service's own decisions; controller slices with MockMvc; integration tests on Testcontainers for everything a mock would fake; ArchUnit; a black-box smoke test | Each level proves what the others cannot, and the starter's `service` and `controller` test directories hold what their notes describe |
| 120 | Integration tests | One PostgreSQL container and one application context per run, with no `@MockitoBean` and no per-test properties; tables truncated and the first admin bootstrapped again after each test, the throttle and the clock reset, never a rolled-back test transaction; races on write skew held between read and write by a race gate, a test `BeanPostProcessor` proxy on the repository, and expecting their own conflict; startup checks on `ApplicationContextRunner`; the test PostgreSQL detects deadlocks after 100 ms | Tests stay fast and independent while commits, locks and conflicts stay real, and a race test proves the guard it names |
| 121 | Money invariant in tests | After every integration test, the balances of all cards add up to their initial balances | Any defect that creates or loses money fails some test, even one that did not look for it |
| 122 | Coverage | JaCoCo over unit and integration tests: 95% of lines and branches in `entity`, 90% and 85% in `service`, 80% and 70% for the whole code; only the application class and generated mappers excluded | The bar is highest where the graded rules live, and no code is excluded to make a number |
| 123 | Mutation testing | PIT on `entity` as a report through `make mutation`, outside `verify`; its support of JUnit 6 is checked in phase 2 | It shows whether the domain's tests would notice a changed rule, which coverage cannot; a report costs no build time and no flaky gate |
| 124 | Database errors in logs | *Changed* §7.1, §7.2: the driver runs with `logServerErrorDetail=false`; Hibernate's `SqlExceptionHelper` logs nothing; the error boundary is the one place that logs a database error | PostgreSQL's details quote row values, a unique key or, for a `CHECK`, the whole failing row with its password hash and ciphertext, and none of them may reach a log |
| 125 | Phases | Seven phases after this one: the walking skeleton, the domain with its mapping, authentication and users, cards, transfers, block requests, a final review; each aggregate arrives with the phase that first uses it | Every phase lands on a pipeline that checks everything, the riskiest bet is tested before any endpoint depends on it, and each phase builds only on what is merged |
| 126 | Phase workflow | A branch per phase; its plan as the first commit; tests first with their requirement tags; Conventional Commits; the design updated in the same pull request; merged with a merge commit after all CI jobs pass; the pull request marks its phase `delivered` in §11.2 | Each phase is reviewable on its own, the design never trails the code, and `main` shows one merge per phase |
| 127 | Filters before the security chain | *Changed* §3.1: the request-context and request-size filters live in `security` with the other filters of the HTTP boundary; `config` registers them through `FilterRegistrationBean` before Spring Security's chain, for the `REQUEST` and `ERROR` dispatches | Every class has a package the dependency rules can check, and the filters that must see every request, error pages included, run before anything can refuse it |
| 128 | Starter files | *Changed* §11.2, §11.3, §12: the starter's files are not imported; its `README_*.md` notes never enter the repository, R24 and its file test move to phase 1, and phase 7 deletes nothing | The repository is read once complete, and files that would exist only to be deleted show a reader nothing |
| 129 | Error codes by phase | *Changed* §4.4: a Phase column names the phase that first provokes each code; every code the code base defines has a row, and every row of a delivered phase has a code | The check is green from phase 1 and grows with the phases, as traceability does (#55) |
| 130 | Firewall rejections | *Changed* §4.4: a URL the firewall rejects answers 400 `request.malformed` | Without a code, the rejected request would reach the advice as an unknown error and answer 500 |
| 131 | Codes of `/error` | *Changed* §4.4: a response rendered for `/error` keeps its status; a 5xx is `internal`, a 4xx takes the default code of its status, any other status keeps its value with `internal` | Every error outside Spring MVC still has a code, and its status stays the real one (#63) |
| 132 | The error controller and the naming rule | *Changed* §3.4: the class in `exception` that implements Spring Boot's `ErrorController` is exempt from "`@RestController` lives in `controller`" | The error page belongs to the error boundary (§3.1), and the rule stays strict for every other controller |
| 133 | Optional layers | *Changed* §11.1: the package-dependency rule treats a package without classes as an optional layer | It applies from phase 1 to every class that exists, while an empty package fails nothing; no rule passes by being empty |
| 134 | Reviewer environment | *Changed* §9.3, §9.4, §9.6: host ports from `APP_PORT` and `DB_PORT` with defaults 8080 and 5432; `make run` checks the Compose version first; `lint` checks that every text file is stored with LF | A taken port, an old Compose or a CRLF checkout each gives a reader a plain message or a red check instead of a puzzle |
| 135 | Problem extension members | *Changed* §4.1, §4.4: a problem+json document carries an extension member only when it applies; `errors` appears only with `request.invalid` | RFC 9457 defines extensions as optional members, and a client never meets `"errors": null` on a 401 |
| 136 | Traceability states | *Changed* §12: the traceability test also fails on a phase whose state is neither `planned` nor `delivered` | Each phase's pull request writes its state by hand, and a misspelt state would switch the check off for that phase |
| 137 | Dependency versions | *Changed* §9.1: the Enforcer runs `requireUpperBoundDeps` in place of `dependencyConvergence`, the check §11.3 scheduled for phase 1 | liquibase-core's own dependencies disagree on two versions; pinning them would freeze versions the project does not choose, while the upper bound still refuses a library resolved below what a caller needs |
| 138 | File extensions | A YAML file the project names uses `.yaml`; a name that the starter, a tool or GitHub fixes keeps its form (`application.yml` and `docker-compose.yml` from the starter, `.pre-commit-config.yaml`, `.github/…/*.yml`) | `.yaml` is the extension the YAML project recommends, one rule for the project's own files leaves no choice per file, and a reviewer finds the starter's files where the starter put them |
| 139 | Image tags | *Changed* §9.2, §9.3: every image is named by its full version tag next to its digest (`<image>:<version>-alpine@sha256:…`), without the Alpine release in the tag | The digest makes a build repeatable, since a tag of an official image is rebuilt in place; the full version shows a reader what runs; and an Alpine rebuild arrives as a new digest of the same tag, which Dependabot proposes |
| 140 | Liquibase analytics | *Changed* §6.6: Liquibase's usage analytics are off, in the service and in the rollback test | Otherwise every start asks Liquibase's server whether to send usage data, waits up to 1.5 seconds for the answer, and leaves that decision to the server |
| 141 | Log fields and levels | *Changed* §7.2: the request context goes into the MDC under its Elastic Common Schema names, `http.request.id`, `client.address` and `user.id`; a health check's line is written at `DEBUG` | A collector finds the request, the client and the user where ECS puts them, merged with the fields Spring Boot writes; and a health check every five seconds would otherwise put 720 lines an hour into the log a reader scans |
| 142 | Readers of a request body | *Changed* §3.1, §4.1: multipart parsing is off; Tomcat's form limit is 16 KB; a body cut in a filter before Spring MVC is answered 413 by the size filter; the size filter is registered for the `REQUEST` dispatch only, narrowing #127 | The API takes only JSON, so no other parser needs to read a body; the container parses multipart and forms through its own stream, past the size filter, and a cut outside Spring MVC would otherwise reach the container as a 500. An error dispatch reads no body, and a once-per-request filter skips it |
| 143 | Walkthrough refusals | *Changed* §9.5: a walkthrough step that expects success runs curl with `--fail-with-body`; a step that shows a refusal prints the answer, and the smoke test asserts its status and code | `--fail-with-body` turns every 4xx into a failed step, so a step that shows a 401 cannot use it; the walkthrough shows what a reader sees, the smoke test checks it |
| 144 | Updates that stay decisions | *Changed* §9.6, for #117: Dependabot ignores minor updates of the Spring Boot parent, as it ignores PostgreSQL majors, and leaves springdoc out of the Maven group; every ecosystem waits seven days before it proposes a release; `smoke` sets up the JDK too; actionlint and gitleaks run from images pinned by tag and digest and updated by hand. The reason of #3 is corrected: 4.1 was the current line when the design was written and is the line of the springdoc release the build pins; 4.2 is released, and moving to it is a decision of its own | A grouped minor update would carry the parent to a new Boot minor with everything else; a springdoc patch release has moved to a newer Boot minor, so no update type keeps it on the parent's line; a compromised release is usually withdrawn within days, and a week's wait keeps it out of the pull requests; the smoke tests run on the JDK; and Dependabot reads no image in a workflow |
| 145 | Fixes of the runtime image | *Changed* §9.2, narrowing #139: the runtime stage runs `apk upgrade` on its pinned base image, so the image carries every package fix Alpine has published when it is built | The image scan fails on a vulnerability that has a fix, and Alpine publishes its fixes days or weeks before the base image is rebuilt with them; the base image stays pinned, so its updates still arrive through Dependabot, and only the operating system's packages follow the day of the build |
| 146 | The smoke stack | *Changed* §9.4: `make smoke` runs as the Compose project `bank-card-management-api-smoke`, and the image scan reads the image by that name | Compose names a stack after its directory, so the smoke run shared the stack of `make run` and a database started for the IDE: it recreated their containers, and its closing `docker compose down -v` deleted their data. A project of its own removes only what it started, and a port another stack holds stops it at its start |
| 147 | What the first mapping test proves | *Changed* §2.8, §10.3, §11.3: the first integration test of phase 2 proves the points of §2.8 whose classes exist in phase 2; MapStruct between typed identifiers and `UUID` is proved by the first mapper, in phase 3, and `@Version` together with `@Immutable` by the first mapping of `Transfer`, in phase 5 | Phase 2 holds no DTO and no `Transfer`. A mapper or an immutable entity written only for the test would prove a stand-in instead of the real class, and the entity would need a table, whose migration would ship to production |
| 148 | Domain errors and defects | *Changed* §2.2, §2.5, §2.7, §3.1, for #50: a domain error is one final `DomainException` that carries a value of the enumeration of domain codes, which holds the code and the category; the names of §2.7 are its values, and its one constructor takes only that value. An error no client can cause is a defect, `IllegalArgumentException` or `IllegalStateException`, answered 500: a `CardNumber` out of rule, closing a closed card, a result of `Money.plus` above the maximum or of `Money.minus` below zero, a blank `PasswordHash` | No caller catches a domain error by its type, since a service holds no try/catch (§2.7), and the boundary maps it by its code, so a class per error would differ only in its constant; one enumeration lets an exhaustive `switch` map every code, and a constructor without a message cannot quote an input. No client sends a card number or a password hash or reaches a closed card, and `Card` refuses a balance above the limit or below zero before `Money` adds or subtracts; a client's code for any of them would document an answer the API never gives |
| 149 | Java's major version | *Changed* §9.6, for #144: Dependabot ignores major versions of `eclipse-temurin`, as it ignores PostgreSQL majors and the Spring Boot parent's minors | The base images and the release the build compiles for move together, and Java 21 is the LTS release of #2. Dependabot proposed a non-LTS major for the base images alone, which the test of the `Dockerfile` refuses, so such a pull request can only fail and be closed by hand |
| 150 | Key format | *Changed* §7.1, for #56: a key is 32 bytes in base64url without padding, 43 characters, in its one canonical spelling, and the two card keys differ as bytes; the secret scanner flags no development value and runs without an allowlist | Java's base64url decoder accepts padding and ignores the spare bits of the last character, so one key could pass in several spellings and two equal keys as different text; one spelling and a comparison of bytes leave neither open. A missing key is reported once, by name, and skips the comparison. gitleaks, run as CI runs it, flags neither card key nor the database password |
| 151 | `NOT NULL` | *Changed* §6.1, for #93: a `NOT NULL` is a property of its column, and PostgreSQL names its catalog entry itself; the schema test leaves those entries out by their kind | PostgreSQL 18 records every `NOT NULL` in `pg_constraint` under a generated name, such as `cards_balance_not_null`. No error the service answers is read by such a name, so naming each would only lengthen every changeset |
| 152 | Typed-identifier mapping | *Changed* §2.2, §2.5, §2.8, §3.1, §6.5, for #147: mapping (a) of §2.8, through one Hibernate `JavaType` per typed identifier (`UserId`, `CardId`, `IdempotencyKey`), stored as `uuid`, kept in `repository` and contributed through the Java service loader; event times keep their converters | The first mapping test found that Hibernate 7 applies no converter to `@Id`, auto-applied or explicit (the exact errors are in §2.8), while a registered basic type serves both roles, so one type maps the same as an identifier and as a reference with no JPA extension in `entity`. The service loader is Hibernate's own way to contribute types; its property-based alternatives are deprecated for removal |
| 153 | The single-writer rule | *Changed* §2.5: ArchUnit checks that a write-once field has no second writer, the private constructor its factory calls or its event method; NullAway and the event method's unit test show that the writer exists; `passwordChangedAt` is exempt; the factory itself makes each event time and hands it to the constructor; a constructor reference counts as a call | The rule's first version named the factory as the writer, though a factory writes through its constructor, and counted `passwordChangedAt`, which #80 made rewritable. A count of at most one lets a rule hold before the event that sets a field later, such as `close` for `closedAt`, is written, so the domain's code is born under it. A constructor reference such as `IssuedAt::new` hands the constructor to whoever holds it, so the event-time rule counts it as a call |
| 154 | A password change never moves back | *Changed* §2.3, for #80: `changePassword` refuses a `now` before the current `passwordChangedAt` as a defect | `passwordChangedAt` is the moment from which tokens are refused; a clock that steps back would move it back and accept again the tokens the last change revoked. It is never before `registeredAt`, so the check covers registration too. A clock stepping back is a fault of the environment, not of a client, so it is a defect with no code of its own. The other time-order checks of §2.3, `close` and the three decisions, are marked defect the same way (§2.7, #148) |
| 155 | The checks of phase 2 | *Changed* §10.4, §13, for #123 and #147: PIT runs on JUnit 6, taking the launcher from the project; the typed identifiers map by mapping (a) of §2.8 (#152). The two revisit triggers of §13 now name the change that would bring them back | Both checks §11.3 scheduled for phase 2 passed: `make mutation` runs on the domain's tests, and the first integration test maps every typed identifier. A trigger that names a check already passed would never fire, so each now names what would undo the result |
| 156 | Secret scanner exceptions | *Changed* §7.1, for #150: a flagged value that is no secret is allowed by its fingerprint in `.gitleaksignore`, the first being a test fixture's UUID named as an idempotency key | gitleaks's generic rule reads any quoted value assigned to a name with `key`, `token` or `secret` as a secret, a UUID too, and it scans the whole history, so a later rename cannot remove the finding. A fingerprint names one commit, file, rule and line, so every other finding, the same value elsewhere included, still fails the build |
| 157 | 401 challenges | *Changed* §4.4, §5.2, for #63: every 401 carries `WWW-Authenticate: Bearer`, a failed login included; a presented token that is refused adds `error="invalid_token"`, with no `error_description` | RFC 9110 §15.5.2 requires a challenge on every 401, and RFC 6750 §3.1 asks a resource server to name `invalid_token` when a presented token fails; a description would tell the caller why its token failed, which only the audit log records |
| 158 | Public paths and tokens | *Changed* §5.3: on the public paths the `Authorization` header is not read; the resolver of the bearer token reads the same matchers as the path table | Spring Security authenticates a presented bearer token on every path, the permitted ones included, so a client that keeps an expired token in its header would get 401 on login itself, the one request that gives it a new token |
| 159 | Passwords as a value | *Changed* §2.2, §2.7, §3.1, §4.4, §5.1, for #73: the value object `Password`, whose `toString()` hides the value, carries the password rule; `password.invalid` and `auth.wrong_current_password` (`WrongCurrentPassword`) are domain codes; services hash and match through Spring Security's `PasswordEncoder` interface, and a factory in `security`, which `config` calls with the configured cost, assembles the encoder | The rule applies at registration, at a reset, at login, at the own change and to `ADMIN_PASSWORD` in `config`, so it lives once, in a value object, as every rule of a value does (§4.1), and a typed password cannot reach a log through its `toString()`. Registration and the own change hash and compare inside their transaction, and `service` may not depend on `security`, so it uses the library's interface |
| 160 | Identifier generator | *Changed* §2.6, §3.1, for #26: the generator of UUID version 7 is a plain class in `util`; it takes the use case's `now` and draws its random bits from a `SecureRandom` | JDK 21 has no UUID version 7, and a generator of a few lines needs no dependency. Taking `now` keeps one clock read per use case (§2.6); a `SecureRandom` keeps the random bits unguessable, as #26 requires of an identifier in a URL. Hibernate's own generator reads the system time past the `Clock` |
| 161 | Codes of phase 3 | *Changed* §4.4, for #129: `user.holds_cards` and `request.concurrent_modification` are first provoked in phase 3 | Phase 3 brings the change of role, which carries the promotion rule, and the changes to users, where two admins changing one user meet a stale version; without the two codes the first would ship without its rule and the second would answer 500 |
| 162 | Strict JSON reading | *Changed* §4.1, for #76: reading JSON also refuses a property name given twice, content after the JSON value, and an enum name in another case | A body whose duplicate `password` one parser reads first and another last means two things; a value followed by more text is not one JSON document; a case-insensitive enum gives one value several spellings. Each is answered `request.malformed` |
| 163 | Audit events | *Changed* §7.2, §7.3, for #89: successful logins and the registration of users are recorded; a use case's events are written after its commit; every field of an event is a key-value, which the JSON format writes as a field and the `dev` pattern prints; an event never sets a key the MDC holds, and a login event sets the account's `user.id` itself | The OWASP Logging Cheat Sheet counts successful logins and the creation of users among the events to record. An event written before the commit would record a change that a rollback undid. The MDC is empty before authentication, and one name written twice makes a JSON line that a collector refuses or reads either way |
| 164 | Field codes | *Changed* §4.4: a field error takes its code from the name of the broken constraint, through one mapping in `exception`; a test checks that every constraint used in `dto` has a code | The mapping to HTTP lives only in `exception`, the constraint annotations carry no code, and a constraint added without one fails a test instead of answering 500 |
| 165 | Mappers | *Changed* §2.5, §2.8, §3.1, §3.3, §3.4, §9.1, §10.3, §10.4, §11.3, for #78 and #147: mappers are written by hand in `dto`; MapStruct is not used | MapStruct reads properties only through `getX()` accessors and record components, while the aggregates expose `id()`: a prototype on MapStruct 1.6.3 fails with `Unmapped target properties: "id, name"`, and with explicit sources with `Type "User" has no properties`. Teaching it other accessors needs its naming SPI built as a separate artifact for the processor path. A response record's canonical constructor gives the guarantee `unmappedTargetPolicy = ERROR` gave: a component left unset does not compile |
| 166 | Distinct keys | *Changed* §7.1, for #150: the token signing key and the two card keys differ pairwise, as bytes | One key serves one purpose; a signing key equal to a card key would let the leak of one open both |
| 167 | Tokens after a reactivation | *Changed* §5.2, for #12: a token issued before a suspension works again after a reactivation, until it expires | The status is read on every request, so a suspension refuses the user's tokens at once; refusing them after a reactivation too would need a time of its own on the user, with a column and a migration, for a window of at most 30 minutes that a password reset already closes (#80) |
| 168 | Login outside a service | *Changed* §3.1, §3.3, for #12: login lives in `security`; its controller calls the login component, which reads the user by username through a query method declared on the repository, one `SELECT` without a transaction; the own password change keeps its one service call, after its controller reserves the attempt with the throttle | Login authenticates through Spring Security's provider, which belongs to `security`, and `service` may not depend on `security`; `@Transactional` stays in `service`, and a query method declared on a repository gets no transaction of its own. A reservation made after validation lets an invalid body cost no attempt |
| 169 | Status defaults | *Changed* §4.4: 406 `request.not_acceptable`, 415 `request.unsupported_media_type` and 429 `auth.too_many_attempts` join the codes that answer a status by default, shared by the advice and the `ErrorController` | Each of these statuses has exactly one code, so the status names it. The throttle refuses with Spring's `ErrorResponseException`, which carries the status and `Retry-After`, so `exception` needs no type from `security` |
| 170 | Throttle reservation | *Changed* §4.4, §5.6, for #81: an attempt is reserved when it starts, before the password is checked, in one atomic step per key; at login a success resets its pair and gives back its reservation on the address; at the own password change every attempt stays counted | Counting a failure after the check lets parallel attempts pass the limit before any of them is counted, each running BCrypt; a reservation bounds them. Giving back a success keeps the address counting failures, as #81 decided |
| 171 | Password rule | *Changed* §1.4, §2.2, §4.1, §4.4, §5.1, §7.1, §13, for #73 and #159: a password is normalized to NFKC, then holds at least 15 characters, counted as code points, and at most 72 bytes in UTF-8; a string that is not well-formed UTF-16 is refused. A check against a list of common or compromised passwords, and passwords above 72 bytes, are left out (§1.4, §13) | NIST SP 800-63B-4 requires 15 characters for a password used as a single factor, counts code points and recommends NFKC, so a password typed with composed or decomposed letters is one password. Java's UTF-8 encoder, which Spring Security's BCrypt uses, turns a lone surrogate into `?`, so two different passwords would share one hash. 72 bytes remain BCrypt's limit (#86): a password in Cyrillic holds at most 36 characters, fewer than the 64 NIST recommends. The assignment asks for neither a list nor longer passwords; a local list would need no outbound request, while an online check such as Have I Been Pwned would, which §5.8 rules out |
| 172 | Token time checks | *Changed* §5.2, for #82: the decoder keeps a missing `iat` missing; a token is refused from its `exp` on; only a token past its `exp` is audited as `expired`, any other failed time check as `invalid` | Spring Security's default claim converter fills a missing `iat` with `exp` minus one second, so a check for its presence passes on any token, and a token without `iat` would escape revocation (#80). RFC 7519 §4.1.4 requires the current time to be before `exp`, while `JwtTimestampValidator` accepts a token at its `exp`. The service never writes `nbf`, so a token whose `nbf` lies ahead is none it issued |
| 173 | Token lifetime bound | *Changed* §5.2, §7.1, for #25: `bank.token.ttl` lies between 1 second and 30 minutes; the default is the bound | Every window argued from the lifetime, the reactivation of #167, a key rotation (§13), the routine expiries of §7.3, assumes at most 30 minutes; a configuration may shorten a token's life, never lengthen it past what #25 decided |
| 174 | Status after the password | *Changed* §5.1, for #71: the status is read in the post-authentication checks because they run only after a right password; the timing is not the reason | Spring Security checks the password even when a pre-authentication check refuses (`alwaysPerformAdditionalChecksOnUser`, on by default), so a refusal before the password is not faster. The status still stays behind the password, so the design does not rest on that default |
| 175 | 401 at login | *Changed* §8.2, for #106: login documents its 401, `auth.invalid_credentials`, like every other operation | A client generated from the specification handles a failed login only if the specification lists its status |
| 176 | Response contract | *Changed* §8.2, for #106: every property of a response is required, and one that may be null lists "null" among its types; a 401 documents `WWW-Authenticate` | A generated client reads a property the service always writes as present, not as optional; RFC 9110 §11.6.1 requires the challenge on every 401, and the specification states what the service sends |
| 177 | Faults spend no attempt | *Changed* §5.6, for #170: a login that ends in a fault of the service gives both its reservations back | The throttle counts guesses, and a fault checks no password; a user who retries through an outage would otherwise find their address refused for a window after it ends |
| 178 | Throttled login reason | *Changed* §7.3, for #163: `login.throttled` names the key that refused, `pair` or `address` | The log tells a guess at one account from a sweep of many usernames from one address, as `token.refused` tells its reasons apart |
| 179 | Page bound | *Changed* §4.3, for #68: `page` is at most 21 474 836 | JPA takes a page's offset, `page` × `size`, as a 32-bit integer, so a larger page answered 500; one bound for every size can be stated in the specification, which a bound on the product could not |
| 180 | Exact revocation | *Changed* §2.3, §4.4, §5.2, for #80, #154 and #172: a token carries `pfp`, a fingerprint of the password hash it was issued for, under a key derived from the signing key; the adapter compares it with the fingerprint of the current hash in constant time, and a token without it is invalid. `iat` no longer takes part in revocation; `passwordChangedAt` stays the moment of the last change and still never moves back | Comparing `iat` with the moment of the change counted whole seconds, so a token issued in the second of a change, before it, outlived the change, on the most common path too: a user logs in with the password an admin set and changes it at once. The hash changes at every setting of a password, so a fingerprint of it ends every earlier token exactly, reads no clock, needs no column and costs one HMAC on a user the adapter reads anyway (#12). Django's session auth hash and Spring Security's remember-me signature tie a credential to the password the same way. A rehash on login, such as a raised BCrypt cost applied as users log in, would end every earlier token at each login; adding one is a decision of its own |
