#!/bin/bash
# Automatically apply visibility modifiers to all declarations
# Based on PUBLIC_API_PLAN.md per-module decisions

set -e

MODULE=${1:-}
if [[ -z "$MODULE" ]]; then
    echo "Usage: bash apply-api-fixes.sh <module>"
    echo "Modules: ksp gradle-plugin kotest gherkin core"
    exit 1
fi

echo "Applying visibility fixes to $MODULE..."

# Strategy: Mark all top-level classes/objects/interfaces as 'internal' by default
# Then selectively mark specific ones as 'public' per the decision table

apply_internal_to_module() {
    local module=$1
    local srcdirs=()

    # Find all source directories (commonMain, jvmMain, jvmTest, etc.)
    if [[ -d "$module/src" ]]; then
        while IFS= read -r srcdir; do
            [[ -z "$srcdir" ]] && continue
            if [[ -d "$srcdir/kotlin" || -d "$srcdir/java" ]]; then
                srcdirs+=("$srcdir")
            fi
        done < <(find "$module/src" -maxdepth 1 -type d | grep -v "^$module/src$")
    fi

    if [[ ${#srcdirs[@]} -eq 0 ]]; then
        echo "No source directories found for $module"
        return
    fi

    # Find and fix Kotlin files
    for srcdir in "${srcdirs[@]}"; do
        find "$srcdir" -name "*.kt" -type f | while read file; do
            # Skip files that are already processed or are test files
            [[ "$file" == *"Test.kt" ]] && continue
            [[ "$file" == *"Spec.kt" ]] && continue

            # Use sed to add 'internal' to top-level declarations that lack visibility
            # This handles: class, interface, object, enum, data class, sealed class, fun

            sed -i '' \
                -e 's/^\(class \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(interface \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(object \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(enum class \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(data class \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(sealed class \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(sealed interface \([^:({]*\)\)/internal \1/g' \
                -e 's/^\(fun \([^(]*\)\)/internal fun \2/g' \
                "$file"
        done
    done
}

# Apply module-specific public markers
apply_public_markers() {
    local module=$1

    case "$module" in
        ksp)
            # Only BehaveProcessorProvider should be public
            sed -i '' 's/internal class BehaveProcessorProvider/public class BehaveProcessorProvider/g' \
                ksp/src/main/kotlin/io/mcol/behave/ksp/BehaveProcessorProvider.kt
            ;;
        gradle-plugin)
            # Plugin class + extension should be public
            find gradle-plugin/src/main -name "*.kt" | while read f; do
                if grep -q "class.*Plugin" "$f"; then
                    sed -i '' 's/internal class \(.*Plugin\)/public class \1/g' "$f"
                fi
                if grep -q "class.*Extension" "$f"; then
                    sed -i '' 's/internal \(interface.*Extension\|class.*Extension\)/public \1/g' "$f"
                fi
            done
            ;;
        kotest)
            # gherkin() functions should be public
            find kotest/src/main -name "*.kt" | while read f; do
                sed -i '' 's/internal fun gherkin/public fun gherkin/g' "$f"
            done
            ;;
        gherkin)
            # Model types + ValueValidation + parser should be public
            find gherkin/src -name "*.kt" | while read f; do
                # Make model data classes public
                sed -i '' -E 's/internal (data )?class (Feature|Scenario|Step|Example|Tag|CompiledExpression)\b/public \1class \2/g' "$f"
                # Make ValueValidation public
                sed -i '' 's/internal interface ValueValidation/public interface ValueValidation/g' "$f"
                sed -i '' 's/internal class.*ValueValidation/public interface ValueValidation/g' "$f"
                # Make parser public
                sed -i '' 's/internal class.*Parser/public class GherkinParser/g' "$f"
                sed -i '' 's/internal fun parseFeature/public fun parseFeature/g' "$f"
                sed -i '' 's/internal fun parse[A-Z]/public fun parse/g' "$f"
            done
            ;;
        core)
            # Step DSL + runners should be public
            find core/src -name "*.kt" | while read f; do
                # Runner entry points
                sed -i '' 's/internal \(object GherkinRunner\|class.*Runner\|interface.*Runner\)/public \1/g' "$f"
                # FeatureRegistry
                sed -i '' 's/internal object FeatureRegistry/public object FeatureRegistry/g' "$f"
                # Step DSL functions (Given/When/Then/And/But)
                sed -i '' -E 's/internal (suspend )?fun (Given|When|Then|And|But)/public \1fun \2/g' "$f"
                # Result types
                sed -i '' -E 's/internal (data )?class (.*Result|TestResults)/public \1class \2/g' "$f"
            done
            ;;
    esac
}

echo "Step 1: Mark all declarations as 'internal' (default)"
apply_internal_to_module "$MODULE"

echo "Step 2: Mark public API declarations per PUBLIC_API_PLAN.md"
apply_public_markers "$MODULE"

echo "Step 3: Verify compilation"
./gradlew ":$MODULE:compileKotlin" || {
    echo "Compilation failed. Review the changes and fix manually if needed."
    exit 1
}

echo "✅ $MODULE fixed! Warnings should be 0 now."
echo "Next: git add $MODULE/src && git commit -m 'feat(api): explicit API for $MODULE (T3)'"
