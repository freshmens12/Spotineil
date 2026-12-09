package com.spotineil.core.data.repository

import com.spotineil.core.data.db.AutoDownloadRuleDao
import com.spotineil.core.data.db.AutoDownloadRuleEntity
import com.spotineil.core.model.AutoDownloadRule
import com.spotineil.core.model.AutoDownloadSource
import com.spotineil.core.model.DownloadFormat
import com.spotineil.core.network.auth.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * "Keep downloaded": which playlists (and Liked Songs) should download new songs by themselves.
 * The rules live here; [com.spotineil.core.player.download.AutoDownloader] acts on them.
 */
@Singleton
class AutoDownloadRepository @Inject constructor(
    private val dao: AutoDownloadRuleDao,
    private val clock: Clock,
) {
    val rules: Flow<List<AutoDownloadRule>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    fun isOn(id: String): Flow<Boolean> = rules.map { list -> list.any { it.id == id && it.enabled } }

    suspend fun enabledRules(): List<AutoDownloadRule> = dao.getEnabled().map { it.toModel() }

    /** Turn "keep downloaded" on for Liked Songs or a playlist. */
    suspend fun turnOn(source: AutoDownloadSource, name: String, format: DownloadFormat? = null) =
        dao.upsert(
            AutoDownloadRuleEntity(
                id = source.id,
                name = name,
                type = source.typeName,
                enabled = true,
                lastSyncMs = 0,
                downloadFormat = format?.name,
                wifiOnly = true,
            )
        )

    suspend fun turnOff(id: String) = dao.delete(id)

    suspend fun markSynced(id: String) = dao.updateLastSync(id, clock.now())
}

private fun AutoDownloadRuleEntity.toModel() = AutoDownloadRule(
    id = id,
    name = name,
    isLikedSongs = type == AutoDownloadSource.LIKED_TYPE,
    enabled = enabled,
    lastSyncMs = lastSyncMs,
    format = downloadFormat?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() },
)
