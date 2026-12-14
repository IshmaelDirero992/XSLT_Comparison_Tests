#!/usr/bin/env bash
# ---------------------------------------------------------------------------
#  XSLT golden-file framework - macOS / Linux / Git Bash runner
#    ./run.sh                          L1: self-tests + all stylesheets vs golden
#    ./run.sh l1 ShipmentStatusSample  one flow only
#    ./run.sh l2 "" sit                L2 on OCP using config/sit.properties
# ---------------------------------------------------------------------------
set -u
cd "$(dirname "$0")"
LEVEL="${1:-l1}"; FLOW="${2:-}"; ENVNAME="${3:-}"

command -v java >/dev/null || { echo "[ERROR] Java not found. Install JDK 25 or later."; exit 1; }
command -v mvn  >/dev/null || { echo "[ERROR] Maven not found. Install Maven 3.8+."; exit 1; }

ARGS=(-B test "-Dsuite=testng-${LEVEL}.xml")
[ -n "$FLOW" ] && ARGS+=("-Dflow=$FLOW")
[ -n "$ENVNAME" ] && ARGS+=("-Denv=$ENVNAME")

echo "Running: mvn ${ARGS[*]}"
mvn "${ARGS[@]}"; RC=$?
echo
echo "Summary report: $(pwd)/target/xslt-results/summary.html"
exit $RC
