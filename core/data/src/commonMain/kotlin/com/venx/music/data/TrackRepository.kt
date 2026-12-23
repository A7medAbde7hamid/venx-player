package com.venx.music.data

import com.venx.music.model.TrackId
import kotlinx.coroutines.flow.Flow

/** Contract only at P0 (FINAL_ARCHITECTURE.md 5.1). Implementation is P2. */
interface TrackRepository {
    fun observeIds(): Flow<List<TrackId>>
}
