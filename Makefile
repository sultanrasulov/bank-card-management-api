.PHONY: verify fmt openapi requirement

# Formatting, compilation with Error Prone and NullAway, unit and integration tests, ArchUnit,
# SpotBugs with FindSecBugs, coverage thresholds.
verify:
	./mvnw verify

fmt:
	./mvnw spotless:apply

# Replaces docs/openapi.yaml with the specification the service serves, so a change of the API and
# of its committed specification arrive in one commit.
openapi:
	./mvnw verify -Dit.test=OpenApiIT -Dopenapi.write=true -Dtest=none \
		-Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true -Dspotbugs.skip=true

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
