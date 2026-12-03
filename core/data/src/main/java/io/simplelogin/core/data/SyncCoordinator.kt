package io.simplelogin.core.data

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncCoordinator @Inject constructor(
    private val connectivityObserver: NetworkStatus
) {
    fun refreshTriggers(): Flow<Unit> = merge(
        connectivityObserver.observe()
            .distinctUntilChanged()
            .drop(1)
            .filter { it }
            .map { Unit },
        foregroundEvents()
    )

    private fun foregroundEvents(): Flow<Unit> = callbackFlow {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) trySend(Unit)
        }
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        lifecycle.addObserver(observer)
        awaitClose { lifecycle.removeObserver(observer) }
    }
}
