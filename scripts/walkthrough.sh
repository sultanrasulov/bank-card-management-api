#!/usr/bin/env bash
# Runs the README's walkthrough against a running stack: every `sh` block that follows a
# <!-- walkthrough --> line, in order, as one script, so a variable one step sets reaches the
# next. CI runs the very commands a reader runs, so the README cannot drift from the service.
set -euo pipefail

readme=${1:-README.md}

steps=$(awk '
  /^<!-- walkthrough -->$/ { if (marked || inside) { bad = NR }; marked = 1; next }
  marked && /^[[:space:]]*$/ { next }
  marked && /^```sh$/ { marked = 0; inside = 1; count++; printf "echo \"--- walkthrough step %d\"\n", count; next }
  marked { bad = NR; exit }
  inside && /^```$/ { inside = 0; next }
  inside { print }
  END {
    if (bad) { printf "A walkthrough marker is not followed by an sh block (line %d)\n", bad > "/dev/stderr"; exit 1 }
    if (marked || inside) { print "The README ends inside a walkthrough step" > "/dev/stderr"; exit 1 }
    if (!count) { print "The README has no walkthrough step" > "/dev/stderr"; exit 1 }
  }
' "$readme")

bash -euo pipefail -c "$steps"
