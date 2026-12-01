.PHONY: verify fmt

# Formatting, compilation with Error Prone and NullAway, unit and integration tests, ArchUnit,
# SpotBugs with FindSecBugs, coverage thresholds.
verify:
	./mvnw verify

fmt:
	./mvnw spotless:apply
