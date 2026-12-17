package com.sap.codelab.utils.coroutines

import kotlinx.coroutines.*

/**
 * Provides factory methods for local coroutine scopes.
 */
internal object ScopeProvider {

    /**
     * Creates a new coroutine scope for any local context such as: activities, fragments, views, components etc.
     * Make sure you handle cancellation properly!
     *
     * @param dispatcher    - dispatcher used to run the coroutines. If there is no dispatcher provided the Main (UI) dispatcher is used by default.
     */
    fun newScope(dispatcher: CoroutineDispatcher = Dispatchers.Main): CoroutineScope {
        return CoroutineScope(dispatcher)
    }

    /**
     * Cancel a coroutine scope => Cancel all running jobs created from the given scope.
     * Call cancel whenever the jobs don't have to run anymore, e.g: when the activity gets destroyed, when a fragment is detached, when a component stops
     * running etc.
     *
     * @param scope - the scope to cancel.
     */
    fun cancel(scope: CoroutineScope?) {
        scope?.cancel()
    }
}