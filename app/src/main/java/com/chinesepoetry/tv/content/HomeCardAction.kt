package com.chinesepoetry.tv.content

import com.chinesepoetry.tv.data.hasExactlyHanCharacters

sealed class HomeCardAction {
    data class Work(val id: String): HomeCardAction()
    data class Flying(val keyword: String): HomeCardAction()
    data object Chain: HomeCardAction()

    companion object {
        const val EXTRA_ACTION="com.gentv.tv.home.ACTION_ID"

        fun parse(value: String?): HomeCardAction? {
            if (value == null) return null
            if (value == "chain:mixed") return Chain
            val argument = value.substringAfter(':', "")
            return when {
                value.startsWith("work:") && argument.length == 20 &&
                    argument.all { it in '0'..'9' || it in 'a'..'f' } -> Work(argument)
                value.startsWith("flying:") && argument.hasExactlyHanCharacters(1) -> Flying(argument)
                else -> null
            }
        }
    }
}
