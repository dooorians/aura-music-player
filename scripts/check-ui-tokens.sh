#!/usr/bin/env bash
# Counts the raw design values written straight into the UI (durations, radii, colours, font sizes) and fails when there
# are more than the recorded baseline: new code names its values in ui/theme instead of writing them in place.
# Usage: scripts/check-ui-tokens.sh            compares with scripts/ui-tokens.baseline
#        scripts/check-ui-tokens.sh --record   writes the baseline from the code as it is
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
UI="$ROOT/app/src/main/java/com/ikko/aura"
BASELINE="$ROOT/scripts/ui-tokens.baseline"

count() {
    grep -rEo --include='*.kt' "$1" "$UI/ui" "$UI/MainLayout.kt" | grep -v "/ui/theme/" | wc -l | tr -d ' '
}

report() {
    echo "tween $(count 'tween\([0-9_]+')"
    echo "radius $(count 'RoundedCornerShape\([0-9.]+\.dp\)')"
    echo "colour $(count 'Color\(0x[0-9A-Fa-f]+\)')"
    echo "fontSize $(count 'fontSize ?= ?[0-9.]+\.sp')"
}

if [ "${1:-}" = "--record" ]; then
    report > "$BASELINE"
    cat "$BASELINE"
    exit 0
fi

status=0
while read -r name now; do
    was="$(grep "^$name " "$BASELINE" | cut -d' ' -f2)"
    if [ "$now" -gt "$was" ]; then
        echo "FAIL $name: $now raw values, the baseline allows $was. Name the new one in ui/theme."
        status=1
    else
        echo "ok   $name: $now (baseline $was)"
    fi
done < <(report)
exit $status
