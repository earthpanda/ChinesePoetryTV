package com.chinesepoetry.tv.data

data class SearchCursor(val titleOffset: Int = 0, val bodyOffset: Int = 0,
                        val titleDone: Boolean = false, val bodyDone: Boolean = false)
data class SearchHit(val work: WorkSummary, val bodyMatch: Boolean)
data class SearchPage(val hits: List<SearchHit>, val cursor: SearchCursor) {
    val hasMore: Boolean get() = !cursor.titleDone || !cursor.bodyDone
}
