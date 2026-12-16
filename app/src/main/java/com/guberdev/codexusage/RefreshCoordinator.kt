package com.guberdev.codexusage

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.TileService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

sealed class RefreshResult {
    data class Success(val snapshot: UsageSnapshot, val delta: Int?) : RefreshResult()
    data class Error(val message: String) : RefreshResult()
}

object RefreshCoordinator {
    private val executor = Executors.newSingleThreadExecutor()
    private val refreshing = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun refresh(context: Context, callback: ((RefreshResult) -> Unit)? = null) {
        val appContext = context.applicationContext
        if (!refreshing.compareAndSet(false, true)) {
            callback?.let { mainHandler.post { it(RefreshResult.Error(context.getString(R.string.refresh_busy))) } }
            return
        }
        executor.execute {
            UsageFeed.values().forEach { FeedStore(appContext, it).refresh() }
            FeedWidgetProvider.updateAll(appContext)
            val result = runCatching { refreshBlocking(appContext) }
                .getOrElse { RefreshResult.Error(friendlyMessage(appContext, it)) }
            refreshing.set(false)
            requestTileUpdate(appContext)
            CodexUsageWidgetProvider.updateAll(appContext, refreshFailed = result is RefreshResult.Error)
            callback?.let { mainHandler.post { it(result) } }
        }
    }

    private fun refreshBlocking(context: Context): RefreshResult {
        val tokenStore = SecureTokenStore(context)
        val originalTokens = tokenStore.load()
            ?: return RefreshResult.Error(context.getString(R.string.sign_in))
        val authClient = CodexAuthClient()
        var tokens = authClient.ensureFresh(originalTokens)
        if (tokens != originalTokens) tokenStore.save(tokens)

        val snapshot = try {
            CodexUsageApi().fetch(tokens)
        } catch (error: HttpStatusException) {
            if (error.statusCode != 401) throw error
            tokens = authClient.refresh(tokens)
            tokenStore.save(tokens)
            CodexUsageApi().fetch(tokens)
        }

        val delta = UsageStore(context).save(snapshot, RefreshPolicy.NOTIFY_CHANGE_PERCENT)
        NotificationHelper.showMonitor(context, snapshot)
        if (delta != null) NotificationHelper.notifyChange(context, snapshot, delta)
        UsageBackupJobService.schedule(context)
        return RefreshResult.Success(snapshot, delta)
    }

    private fun requestTileUpdate(context: Context) {
        TileService.requestListeningState(
            context,
            ComponentName(context, CodexUsageTileService::class.java),
        )
    }

    private fun friendlyMessage(context: Context, error: Throwable): String = when (error) {
        is HttpStatusException -> when (error.statusCode) {
            401, 403 -> context.getString(R.string.session_expired)
            429 -> context.getString(R.string.too_many)
            else -> context.getString(R.string.http_failure, error.statusCode)
        }
        is java.net.SocketTimeoutException -> "Codex Usage timed out"
        is java.io.IOException -> context.getString(R.string.connection_error)
        else -> context.getString(R.string.refresh_error)
    }
}
