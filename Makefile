.PHONY: verify fmt openapi mutation requirement run down check-compose smoke

# Formatting, compilation with Error Prone and NullAway, unit and integration tests, ArchUnit,
# SpotBugs with FindSecBugs, coverage thresholds.
verify:
	./mvnw verify

fmt:
	./mvnw spotless:apply

# The whole stack, as a reviewer runs it; returns once both services are healthy.
run: check-compose
	REVISION=$$(git rev-parse HEAD 2>/dev/null || echo unknown) docker compose up --build --wait

# Stops the stack and deletes the database volume.
down:
	docker compose down -v

# What CI's smoke job runs: the composed stack, the README's walkthrough, the tests tagged smoke,
# and a graceful stop, whose exit code must be 143. On a failure it prints the logs of both
# services; it always ends with the stack and its data removed. A run that finds no smoke test
# fails.
# A Compose project of its own: the run never reuses, nor removes, the stack of make run. It
# starts by removing what an interrupted run of its own left, since the walkthrough registers a
# user and expects an empty database.
smoke: export COMPOSE_PROJECT_NAME = bank-card-management-api-smoke
smoke: check-compose
	@trap 'status=$$?; if [ $$status -ne 0 ]; then docker compose logs --no-color; fi; docker compose down -v; exit $$status' EXIT; \
	set -eu; \
	docker compose down -v; \
	REVISION=$$(git rev-parse HEAD 2>/dev/null || echo unknown) docker compose up --build --wait; \
	./scripts/walkthrough.sh README.md; \
	./mvnw -B test -Dgroups=smoke -Dtest.excludedGroups= -DfailIfNoTests=true -Djacoco.skip=true; \
	docker compose stop app; \
	code=$$(docker inspect --format '{{.State.ExitCode}}' "$$(docker compose ps --all --quiet app)"); \
	if [ "$$code" -ne 143 ]; then echo "The service stopped with exit code $$code, not 143" >&2; exit 1; fi; \
	echo "Smoke run passed: the service stopped gracefully with exit code 143."

# The optional .env of docker-compose.yml needs Compose 2.24 or later. COMPOSE_VERSION may be set
# to check another version.
COMPOSE_VERSION ?= $(shell docker compose version --short 2>/dev/null)
check-compose:
	@version='$(patsubst v%,%,$(COMPOSE_VERSION))'; \
	major=$${version%%.*}; rest=$${version#*.}; minor=$${rest%%.*}; \
	case "$$major.$$minor" in *[!0-9.]*|.*|*.) major=0; minor=0 ;; esac; \
	if [ "$$major" -lt 2 ] || { [ "$$major" -eq 2 ] && [ "$$minor" -lt 24 ]; }; then \
		echo "Docker Compose 2.24 or later is required; found '$${version:-none}'. Update Docker or Docker Compose." >&2; \
		exit 1; \
	fi

# Replaces docs/openapi.yaml with the specification the service serves, so a change of the API and
# of its committed specification arrive in one commit.
openapi:
	./mvnw verify -Dit.test=OpenApiIT -Dopenapi.write=true -Dtest=none \
		-Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true -Dspotbugs.skip=true

# Mutation testing of the domain: PIT changes the classes of entity and runs their unit tests. A
# report without a threshold, in target/pit-reports/index.html; verify never runs it.
mutation:
	./mvnw -B test-compile pitest:mutationCoverage

# Every test tagged with one requirement, for example: make requirement R=R11. The coverage
# thresholds would fail on a subset of the tests, so they are skipped. A run of zero tests fails:
# a disabled test proves nothing, and a mistyped number must not pass.
requirement:
	@if [ -z "$(R)" ]; then echo "Usage: make requirement R=<number>, for example R=R11" >&2; exit 2; fi
	./mvnw clean verify -Dgroups=$(R) -Djacoco.skip=true
	@ran=$$(cat target/surefire-reports/*.xml target/failsafe-reports/*.xml 2>/dev/null \
		| grep '<testsuite ' \
		| awk 'match($$0, / tests="[0-9]+"/) { t = substr($$0, RSTART + 8, RLENGTH - 9) } \
		       match($$0, / skipped="[0-9]+"/) { s = substr($$0, RSTART + 10, RLENGTH - 11) } \
		       { n += t - s; t = 0; s = 0 } END { print n + 0 }'); \
	if [ "$$ran" -eq 0 ]; then \
		echo "No test of $(R) ran. A requirement proved only against the composed stack, such as R21, runs with make smoke; otherwise check the number." >&2; \
		exit 1; \
	fi; \
	echo "$$ran tests of $(R) ran."
