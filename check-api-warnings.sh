#!/usr/bin/env bash

# kotlin-behave Public API Warning Checker
# Counts explicit-API warnings per module and tracks progress toward T3-T6
# Usage: bash check-api-warnings.sh [module] [--verbose] [--fix-summary]

set -e

MODULES=("annotations" "gherkin" "core" "kotest" "ksp" "gradle-plugin")
TARGET_MODULE=${1:-}
VERBOSE=${VERBOSE:-0}
FIX_SUMMARY=0

# Color codes
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m'

log_info() { echo -e "${BLUE}ℹ${NC} $1"; }
log_pass() { echo -e "${GREEN}✓${NC} $1"; }
log_warn() { echo -e "${YELLOW}⚠${NC} $1"; }
log_fail() { echo -e "${RED}✗${NC} $1"; }

# Parse args
for arg in "$@"; do
    [[ "$arg" == "--verbose" ]] && VERBOSE=1
    [[ "$arg" == "--fix-summary" ]] && FIX_SUMMARY=1
done

echo "kotlin-behave Public API Warning Checker"
echo "=========================================="
echo ""

# If module specified, check only that one
if [[ -n "$TARGET_MODULE" && "$TARGET_MODULE" != "--"* ]]; then
    if [[ ! " ${MODULES[@]} " =~ " ${TARGET_MODULE} " ]]; then
        log_fail "Unknown module: $TARGET_MODULE"
        echo "Available: ${MODULES[@]}"
        exit 1
    fi
    MODULES=("$TARGET_MODULE")
fi

# Collect warnings
declare -A MODULE_WARNINGS
declare -A MODULE_STATUS
TOTAL_WARNINGS=0
COMPLETED_MODULES=0

for module in "${MODULES[@]}"; do
    echo "Checking $module..."

    # Run gradle build for this module, capture warnings
    OUTPUT=$(./gradlew ":${module}:compileKotlin" -q 2>&1 || true)

    # Count "warning:" lines (Kotlin explicit API format)
    WARNINGS=$(echo "$OUTPUT" | grep -c "warning:" || echo 0)
    MODULE_WARNINGS[$module]=$WARNINGS
    TOTAL_WARNINGS=$((TOTAL_WARNINGS + WARNINGS))

    # Determine status (0 warnings = complete)
    if [ "$WARNINGS" -eq 0 ]; then
        MODULE_STATUS[$module]="✓ DONE"
        COMPLETED_MODULES=$((COMPLETED_MODULES + 1))
    else
        MODULE_STATUS[$module]="⏳ ${WARNINGS} warnings"
    fi

    if [[ $VERBOSE -eq 1 ]]; then
        echo "  $(echo "$OUTPUT" | grep "warning:" | head -5)"
    fi
done

echo ""
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "MODULE STATUS"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo ""

for module in "${MODULES[@]}"; do
    status="${MODULE_STATUS[$module]}"
    warnings="${MODULE_WARNINGS[$module]}"

    if [ "$warnings" -eq 0 ]; then
        echo -e "${GREEN}✓${NC} $module ........................... DONE"
    else
        echo -e "${YELLOW}⏳${NC} $module ........................... ${warnings} warnings"
    fi
done

echo ""
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "SUMMARY"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo ""
echo "Modules checked: ${#MODULES[@]}"
echo "Modules complete: ${COMPLETED_MODULES}/${#MODULES[@]}"
echo -e "Total warnings: ${TOTAL_WARNINGS}"
echo ""

if [ "$TOTAL_WARNINGS" -eq 0 ]; then
    echo -e "${GREEN}✓ All warnings fixed! Ready for T5 (flip to STRICT mode).${NC}"
    exit 0
else
    REMAINING=$((${#MODULES[@]} - COMPLETED_MODULES))
    echo -e "${YELLOW}⚠ ${REMAINING} module(s) need work (${TOTAL_WARNINGS} warnings total)${NC}"
    echo ""
    echo "Next steps:"
    echo "  1. Run: ./gradlew :module:compileKotlin to see warnings"
    echo "  2. Mark declarations as 'public' or 'internal' per PUBLIC_API_PLAN.md"
    echo "  3. Re-run: bash check-api-warnings.sh"
    exit 1
fi
