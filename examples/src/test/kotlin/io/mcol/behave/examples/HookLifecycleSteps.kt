/**
 * Comprehensive hook lifecycle steps demonstrating:
 * - Before/After hook execution order
 * - Context sharing between hooks and steps
 * - Hook state isolation between scenarios
 * - Tagged hooks with selective execution
 */
package io.mcol.behave.examples

import io.mcol.behave.annotations.StepsMixin

/**
 * Shared hook lifecycle steps for testing hook behavior across modules.
 */
@StepsMixin
interface SharedHookLifecycleSteps {
    val hookState: HookExecutionState

    suspend fun aBeforeHookIsExecuted() {
        hookState.beforeCount++
        hookState.executionOrder.add("Before")
    }

    suspend fun aGivenStepIsExecuted() {
        hookState.executionOrder.add("Given")
    }

    suspend fun aWhenStepIsExecuted() {
        hookState.executionOrder.add("When")
    }

    suspend fun aThenStepIsExecuted() {
        hookState.executionOrder.add("Then")
    }

    suspend fun anAfterHookIsExecuted() {
        hookState.afterCount++
        hookState.executionOrder.add("After")
    }

    suspend fun aBeforeAllHookIsExecutedOnce() {
        hookState.beforeAllCount++
    }

    suspend fun anAfterAllHookIsExecutedOnce() {
        hookState.afterAllCount++
    }

    suspend fun theBeforeHookShouldHaveRunOnce() {
        require(hookState.beforeCount == 1) {
            "Expected Before hook to run once but ran ${hookState.beforeCount} times"
        }
    }

    suspend fun theAfterHookShouldHaveRunOnce() {
        require(hookState.afterCount == 1) {
            "Expected After hook to run once but ran ${hookState.afterCount} times"
        }
    }

    suspend fun theExecutionOrderShouldBe(vararg expectedOrder: String) {
        val expected = expectedOrder.toList()
        require(hookState.executionOrder == expected) {
            "Expected execution order $expected but got ${hookState.executionOrder}"
        }
    }

    suspend fun theBeforeAllHookShouldHaveRunOnceTotal() {
        require(hookState.beforeAllCount <= 1) {
            "Expected BeforeAll hook to run at most once but ran ${hookState.beforeAllCount} times"
        }
    }

    suspend fun theAfterAllHookShouldHaveRunOnceTotal() {
        require(hookState.afterAllCount <= 1) {
            "Expected AfterAll hook to run at most once but ran ${hookState.afterAllCount} times"
        }
    }
}

/**
 * Hook execution state for tracking hook behavior across scenarios.
 */
data class HookExecutionState(
    var beforeCount: Int = 0,
    var afterCount: Int = 0,
    var beforeAllCount: Int = 0,
    var afterAllCount: Int = 0,
    val executionOrder: MutableList<String> = mutableListOf(),
) {
    fun reset() {
        beforeCount = 0
        afterCount = 0
        executionOrder.clear()
    }
}

/**
 * Shared context isolation steps for testing scenario-level isolation.
 */
@StepsMixin
interface SharedContextIsolationSteps {
    val contextManager: ContextManager

    suspend fun iInitializeContextInScenarioA() {
        contextManager.setScenarioId("A")
        contextManager.setValue("initialized", true)
    }

    suspend fun iInitializeContextInScenarioB() {
        contextManager.setScenarioId("B")
        contextManager.setValue("initialized", true)
    }

    suspend fun iModifyContextInScenarioA() {
        contextManager.setValue("modified", "scenario-a")
    }

    suspend fun iModifyContextInScenarioB() {
        contextManager.setValue("modified", "scenario-b")
    }

    suspend fun theContextForScenarioAShouldBeIsolated() {
        require(contextManager.getScenarioId() == "A") {
            "Expected scenario A context but got ${contextManager.getScenarioId()}"
        }
    }

    suspend fun theContextForScenarioBShouldBeIsolated() {
        require(contextManager.getScenarioId() == "B") {
            "Expected scenario B context but got ${contextManager.getScenarioId()}"
        }
    }

    suspend fun theModifiedValueInScenarioAShouldBe(expected: String) {
        val value = contextManager.getValue("modified")
        require(value == expected) {
            "Expected modified value '$expected' in scenario A but got '$value'"
        }
    }

    suspend fun theModifiedValueInScenarioBShouldBe(expected: String) {
        val value = contextManager.getValue("modified")
        require(value == expected) {
            "Expected modified value '$expected' in scenario B but got '$value'"
        }
    }
}

/**
 * Context manager for tracking scenario-level state isolation.
 */
data class ContextManager(
    private val contexts: MutableMap<String, MutableMap<String, Any?>> = mutableMapOf(),
    private var currentScenarioId: String = "",
) {
    fun setScenarioId(id: String) {
        currentScenarioId = id
        contexts.putIfAbsent(id, mutableMapOf())
    }

    fun getScenarioId() = currentScenarioId

    fun setValue(key: String, value: Any?) {
        contexts[currentScenarioId]?.set(key, value)
    }

    fun getValue(key: String): Any? = contexts[currentScenarioId]?.get(key)

    fun clearScenario(id: String) {
        contexts.remove(id)
    }
}
