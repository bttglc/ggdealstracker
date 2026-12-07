package io.github.bttglc.ggdealstracker.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.bttglc.ggdealstracker.data.DealFetcher
import io.github.bttglc.ggdealstracker.data.DealStore
import io.github.bttglc.ggdealstracker.data.Settings
import io.github.bttglc.ggdealstracker.data.Snapshot
import io.github.bttglc.ggdealstracker.data.UserFacingException
import io.github.bttglc.ggdealstracker.widget.DealsWidget
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.isConfigured) return Result.success()

        val store = DealStore.get(applicationContext)
        store.refreshing.value = true
        DealsWidget().updateAll(applicationContext)
        try {
            store.save(DealFetcher.fetch(settings.apiKey, settings.steamId, store.snapshot.value))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when (e) {
                is UserFacingException -> e.message
                is IOException -> "No connection to ${e.message ?: "server"}"
                else -> e.message ?: e.javaClass.simpleName
            }
            store.save((store.snapshot.value ?: Snapshot.EMPTY).copy(error = message))
        } finally {
            withContext(NonCancellable) {
                store.refreshing.value = false
                DealsWidget().updateAll(applicationContext)
            }
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "periodic-refresh"
        private const val NOW = "refresh-now"

        private val network = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** gg.deals updates its prices once an hour; every 2 hours keeps well under its rate limit. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<RefreshWorker>(2, TimeUnit.HOURS)
                .setConstraints(network)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** [replace] cancels a running refresh, for when the settings just changed. */
        fun refreshNow(context: Context, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(network)
                .build()
            val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, policy, request)
        }
    }
}
