/**
 * Retry and flaky test handling steps demonstrating:
 * - Automatic retry mechanisms for transient failures
 * - Failure tracking and attempt counting
 * - State recovery between attempts
 * - Flaky test detection and handling
 */
package io.mcol.behave.examples

import io.mcol.behave.annotations.StepsMixin

/**
 * Shared retry pattern steps for handling flaky tests across modules.
 */
@StepsMixin
interface SharedRetryPatternSteps {
    val retryState: RetryState

    suspend fun aFlakyOperationThatFailsIntentionally() {
        retryState.attempt++
        if (retryState.attempt < retryState.failureThreshold) {
            throw TransientFailureException("Flaky operation failed on attempt ${retryState.attempt}")
        }
        retryState.lastSuccess = retryState.attempt
    }

    suspend fun anOperationThatMayTimeout() {
        retryState.attempt++
        if (retryState.shouldTimeout) {
            throw TimeoutException("Operation timed out on attempt ${retryState.attempt}")
        }
    }

    suspend fun anOperationThatHasTransientError() {
        retryState.attempt++
        if (!retryState.hasSucceeded) {
            retryState.failureCount++
            throw TransientFailureException("Transient error on attempt ${retryState.attempt}")
        }
    }

    suspend fun iResetTheRetryState() {
        retryState.reset()
    }

    suspend fun iConfigureTheOperationToFailTimes(times: Int) {
        retryState.failureThreshold = times + 1
    }

    suspend fun iConfigureTheOperationToTimeout() {
        retryState.shouldTimeout = true
    }

    suspend fun iConfigureTheOperationToSucceedOnAttempt(attemptNumber: Int) {
        retryState.failureThreshold = attemptNumber
        retryState.hasSucceeded = true
    }

    suspend fun iExecuteTheOperationWithRetries() {
        retryState.retryCount = 0
        var lastException: Exception? = null
        repeat(3) {
            retryState.retryCount++
            try {
                aFlakyOperationThatFailsIntentionally()
                return@repeat
            } catch (e: TransientFailureException) {
                lastException = e
            }
        }
        if (lastException != null) throw lastException!!
    }

    suspend fun theOperationShouldHaveSucceeded() {
        require(retryState.lastSuccess > 0) {
            "Operation did not succeed after retries"
        }
    }

    suspend fun theOperationShouldHaveFailed() {
        require(retryState.failureCount > 0) {
            "Operation did not fail as expected"
        }
    }

    suspend fun theOperationShouldHaveBeenAttempted(times: Int) {
        require(retryState.attempt == times) {
            "Expected $times attempts but got ${retryState.attempt}"
        }
    }

    suspend fun theOperationShouldHaveBeenRetriedTimes(times: Int) {
        require(retryState.retryCount == times) {
            "Expected $times retries but got ${retryState.retryCount}"
        }
    }

    suspend fun theFailureCountShouldBe(expected: Int) {
        require(retryState.failureCount == expected) {
            "Expected $expected failures but got ${retryState.failureCount}"
        }
    }
}

/**
 * Retry state tracking for flaky test scenarios.
 */
data class RetryState(
    var attempt: Int = 0,
    var retryCount: Int = 0,
    var failureCount: Int = 0,
    var lastSuccess: Int = 0,
    var failureThreshold: Int = 1,
    var shouldTimeout: Boolean = false,
    var hasSucceeded: Boolean = false,
) {
    fun reset() {
        attempt = 0
        retryCount = 0
        failureCount = 0
        lastSuccess = 0
        failureThreshold = 1
        shouldTimeout = false
        hasSucceeded = false
    }
}

/**
 * Exception types for demonstrating retry behavior.
 */
class TransientFailureException(message: String) : Exception(message)
class TimeoutException(message: String) : Exception(message)
