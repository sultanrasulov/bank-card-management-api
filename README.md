# Bank Card Management API

A REST backend for bank cards: an admin issues and manages cards and users, a cardholder views their cards, transfers money between them and asks to block one.

The service is built in phases (`docs/design.md`, §11). This phase is the walking skeleton: the build, the image and the composed stack, health, the API documentation, and a security chain that refuses every other path. The business endpoints arrive with the next phases.

## Prerequisites

- Docker with Docker Compose 2.24 or later (`docker compose version`).
- curl 7.76 or later, the first with `--fail-with-body`, and `jq`, for the walkthrough below.
- To build and test outside Docker: JDK 21. The Maven Wrapper brings Maven.

## Run

```sh
docker compose up --build --wait
```

or `make run`, which first checks the version of Docker Compose. The command returns once PostgreSQL and the service are healthy. The first run builds the image and pulls the base images, which takes a few minutes.

The service listens on `http://localhost:8080`, PostgreSQL on `localhost:5432`, both on the loopback interface only. When a port is taken, choose another in the shell or in a `.env` file next to `docker-compose.yml`, the only places Compose reads them from:

```sh
APP_PORT=18080 DB_PORT=15432 docker compose up --build --wait
```

The walkthrough below and `make smoke` read `APP_PORT` from the shell only, so set it there when you change it.

The stack runs with the development values of `.env.example`. A `.env` file overrides any of them and is never committed.

## Walkthrough

The walkthrough expects a fresh stack; `docker compose down -v` resets it. Every step below is run by CI against the composed stack, exactly as written.

Where the service listens:

<!-- walkthrough -->
```sh
BASE_URL="http://localhost:${APP_PORT:-8080}"
```

Health, as Compose checks it:

<!-- walkthrough -->
```sh
curl --fail-with-body --silent --show-error "$BASE_URL/actuator/health" | jq .
```

```json
{
  "status": "UP"
}
```

The API documentation: open `http://localhost:8080/swagger-ui.html` in a browser, or read the specification, the same as [`docs/openapi.yaml`](docs/openapi.yaml):

<!-- walkthrough -->
```sh
curl --fail-with-body --silent --show-error "$BASE_URL/v3/api-docs" | jq '.openapi, .info.title'
```

Every other path needs a token, so without one the service answers 401 with an [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem document. Its `requestId` repeats the `X-Request-Id` header and leads to the request's lines in the log:

<!-- walkthrough -->
```sh
curl --silent --show-error --include --write-out '\n' "$BASE_URL/api/v1/me/cards"
```

The answer, without its security and caching headers:

```http
HTTP/1.1 401
X-Request-Id: 6f1c2a9e-5b7d-4c1e-9a3f-2d8e7b6c5a41
WWW-Authenticate: Bearer
Content-Type: application/problem+json

{"type":"about:blank","title":"Unauthorized","status":401,"detail":"A valid access token is required","instance":"/api/v1/me/cards","code":"auth.unauthenticated","requestId":"6f1c2a9e-5b7d-4c1e-9a3f-2d8e7b6c5a41"}
```

## Stop and reset

```sh
docker compose down -v
```

or `make down`. It stops the stack and deletes the database volume, so the next start begins with an empty database. `docker compose down`, without `-v`, keeps the data.

## Develop

| Command | Runs |
|---|---|
| `make verify` (`./mvnw verify`) | Formatting, compilation with Error Prone and NullAway, unit and integration tests, ArchUnit, SpotBugs with FindSecBugs, coverage thresholds. The integration tests need Docker |
| `./mvnw test` | The unit tests only, without Docker |
| `make fmt` (`./mvnw spotless:apply`) | Formats the code |
| `make openapi` | Regenerates `docs/openapi.yaml` from the running code |
| `make mutation` | Mutation testing of the domain with PIT: a report in `target/pit-reports/index.html`, without a threshold |
| `make requirement R=R15` | Every test of one requirement |
| `make smoke` | The composed stack, the walkthrough above, the smoke tests and a graceful stop, in a Compose project of its own; it ends by removing that stack and its data, and leaves the stack of `make run` alone. While another stack holds the ports, give it others: `APP_PORT=18080 DB_PORT=15432 make smoke` |

To run the service from an IDE against the composed database, start PostgreSQL alone and give the service the development values of `.env.example`, the profile and the password:

```sh
docker compose up --wait postgres
(set -a; . ./.env.example; SPRING_PROFILES_ACTIVE=dev SPRING_DATASOURCE_PASSWORD=dev-only-database-password ./mvnw spring-boot:run)
```

The default database URL names `localhost:5432`. With another `DB_PORT`, set `SPRING_DATASOURCE_URL` too, for example `jdbc:postgresql://localhost:15432/bank`.

The design, with every decision and its reason, is [`docs/design.md`](docs/design.md).

## License

[MIT](LICENSE)
