package com.makapp.android.core.data

import com.makapp.android.core.model.SocialDashboardState
import com.makapp.android.core.model.SyncResult
import kotlinx.coroutines.flow.Flow

interface SocialRepository {
    fun observeDashboard(): Flow<SocialDashboardState>
    suspend fun refreshAll(force: Boolean = false): SyncResult
    suspend fun getWidgetSnapshot(): SocialDashboardState
}
