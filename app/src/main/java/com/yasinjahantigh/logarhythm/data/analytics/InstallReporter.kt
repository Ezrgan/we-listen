package com.yasinjahantigh.logarhythm.data.analytics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * We Listen! is fully offline. This class keeps the upstream API surface for existing
 * call sites, but every delivery path is a no-op: no install pings, crash uploads,
 * feedback requests or weekly statistics ever leave the device.
 */
@Singleton
class InstallReporter @Inject constructor(
    @param:ApplicationContext context: Context
) {

    enum class DeliveryResult {
        DELIVERED,
        RETRY,
        REJECTED_PERMANENT
    }

    val hitEndpoint: String = ""
    val statsEndpoint: String = ""
    val crashEndpoint: String = ""
    val reportEndpoint: String = ""
    val feedbackEndpoint: String = ""
    val weeklyStatsEndpoint: String = ""

    val isConfigured: Boolean = false

    private val _totalInstalls = MutableStateFlow<Long?>(null)
    val totalInstalls: StateFlow<Long?> = _totalInstalls.asStateFlow()

    private val appContext = context.applicationContext

    fun getOrCreateInstallId(): String {
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_INSTALL_ID, null) ?: "welisten-local".also {
            prefs.edit().putString(KEY_INSTALL_ID, it).apply()
        }
    }

    fun reportOnce() = Unit

    suspend fun fetchTotalInstalls(): Long? = null

    suspend fun sendCrashReport(payload: JSONObject): DeliveryResult =
        DeliveryResult.REJECTED_PERMANENT

    suspend fun sendUserReport(
        category: String,
        description: String,
        contact: String?,
        recentLogs: String,
        deviceSnapshot: String = ""
    ): Result<Unit> = Result.failure(IllegalStateException("Telemetry disabled"))

    suspend fun sendSuggestion(
        category: String,
        text: String,
        contact: String?
    ): Result<Unit> = Result.failure(IllegalStateException("Telemetry disabled"))

    suspend fun sendWeeklyStats(
        week: String,
        totalPlays: Int,
        totalMinutes: Long,
        topTracks: List<Triple<String, String, Int>>
    ): Boolean = true

    private companion object {
        const val PREFS = "install_stats"
        const val KEY_INSTALL_ID = "install_id"
    }
}
