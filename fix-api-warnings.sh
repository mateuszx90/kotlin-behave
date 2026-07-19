#!/usr/bin/env bash

# Systematic API marking helper
# Identifies declarations that likely need 'public' or 'internal' marking per module

MODULE=${1:-}
if [[ -z "$MODULE" ]]; then
    echo "Usage: bash fix-api-warnings.sh <module> [--apply-internal]"
    echo "Modules: ksp, gradle-plugin, kotest, gherkin, core"
    exit 1
fi

SRC="$MODULE/src/main/kotlin"
if [[ ! -d "$SRC" ]]; then
    echo "Error: source directory not found: $SRC"
    exit 1
fi

echo "Analyzing $MODULE for API exposure..."
echo ""

# Functions/classes to check (lines without visibility modifier)
echo "Top-level declarations (likely need 'public' or 'internal'):"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"

find "$SRC" -name "*.kt" -type f | while read file; do
    # Find lines with top-level declarations (not indented, not in a class)
    grep -n "^\(fun\|class\|interface\|object\|enum\|data class\|sealed\)" "$file" | while read line; do
        linenum=$(echo "$line" | cut -d: -f1)
        content=$(echo "$line" | cut -d: -f2-)

        # Check if already has visibility modifier
        if echo "$content" | grep -qE "^\s*(public|private|internal|protected)\s"; then
            continue  # Already marked
        fi

        # Show undecorated declaration
        relpath=${file#$SRC/}
        echo "$relpath:$linenum: $content"
    done
done | head -50

echo ""
echo "Decision rules per $MODULE:"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"

case "$MODULE" in
    ksp)
        echo "Mark PUBLIC:"
        echo "  - SymbolProcessorProvider implementation (service-loaded entry point)"
        echo "  - Any types referenced by generated code"
        echo ""
        echo "Mark INTERNAL:"
        echo "  - BehaveProcessor (implementation detail)"
        echo "  - Code generators, validators, helpers"
        echo "  - Private data classes, utilities"
        ;;
    gradle-plugin)
        echo "Mark PUBLIC:"
        echo "  - KotlinBehavePlugin class"
        echo "  - DSL extension/configuration classes"
        echo ""
        echo "Mark INTERNAL:"
        echo "  - Task implementations"
        echo "  - Helper functions, internal utilities"
        ;;
    kotest)
        echo "Mark PUBLIC:"
        echo "  - gherkin(...) integration functions"
        echo "  - Hook/runner interfaces consumers might implement"
        echo ""
        echo "Mark INTERNAL:"
        echo "  - Adapter glue, test wiring"
        echo "  - Framework integration helpers"
        ;;
    gherkin)
        echo "Mark PUBLIC:"
        echo "  - Feature, Scenario, Step, Tag, Example (model types)"
        echo "  - ValueValidation (used by KSP-generated code at runtime)"
        echo "  - GherkinParser, parse() function (entry points)"
        echo ""
        echo "Mark INTERNAL:"
        echo "  - Tokenizer internals"
        echo "  - Parser state machines"
        echo "  - Helper builders, formatters"
        ;;
    core)
        echo "Mark PUBLIC:"
        echo "  - Step DSL: Given, When, Then, And, But functions"
        echo "  - GherkinRunner, FeatureRegistry"
        echo "  - run(), runAll() entry points"
        echo ""
        echo "Mark INTERNAL:"
        echo "  - Step builders, internal state"
        echo "  - Formatter, reporter implementations"
        echo "  - Helper utilities, private methods"
        ;;
esac

echo ""
echo "See PUBLIC_API_PROGRESS.md for full decision table."
