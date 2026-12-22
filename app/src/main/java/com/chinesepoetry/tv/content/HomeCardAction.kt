package com.chinesepoetry.tv.content

sealed class HomeCardAction {
    data class Work(val id: String): HomeCardAction()
    data class Flying(val keyword: String): HomeCardAction()
    data object Chain: HomeCardAction()

    companion object {
        const val EXTRA_ACTION="com.gentv.tv.home.ACTION_ID"
        private val workId=Regex("[0-9a-f]{20}")
        private val keyword=Regex("[\\p{IsHan}]")
        fun parse(value: String?): HomeCardAction? = when {
            value=="chain:mixed" -> Chain
            value?.startsWith("work:")==true && value.substringAfter(':').matches(workId) -> Work(value.substringAfter(':'))
            value?.startsWith("flying:")==true && value.substringAfter(':').matches(keyword) -> Flying(value.substringAfter(':'))
            else -> null
        }
    }
}
