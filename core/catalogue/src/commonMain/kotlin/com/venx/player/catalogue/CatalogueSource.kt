package com.venx.player.catalogue

import com.venx.player.model.SourceId
import com.venx.player.model.VenxResult

/** INV-9: every source ships a control query, or it is not a source. */
interface CatalogueSource {
    val id: SourceId
    fun controlQuery(): String
    suspend fun health(): VenxResult<Unit>
}
