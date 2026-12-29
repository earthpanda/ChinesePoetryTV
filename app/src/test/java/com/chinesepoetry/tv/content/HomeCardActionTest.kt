package com.chinesepoetry.tv.content

import org.junit.Assert.*
import org.junit.Test

class HomeCardActionTest {
    @Test fun workActionKeepsTheExactWorkId() {
        val id="82e103452dde4d6c6ead"
        assertEquals(HomeCardAction.Work(id),HomeCardAction.parse("work:$id"))
        for (bad in listOf(id.uppercase(), id.dropLast(1), id+"0", "０"+id.drop(1)))
            assertNull(HomeCardAction.parse("work:$bad"))
    }
    @Test fun unknownAndMalformedActionsDoNotNavigate() {
        for(value in listOf(null,"","work:","work:../poem","work:82e103452dde4d6c6ead?next=other","https://example.invalid","chain:previous"))
            assertNull(value,HomeCardAction.parse(value))
    }
    @Test fun flyingAcceptsOneChineseKeywordAndChainStartsMixed() {
        assertEquals(HomeCardAction.Flying("花"),HomeCardAction.parse("flying:花"))
        assertEquals(HomeCardAction.Flying("𠀀"),HomeCardAction.parse("flying:𠀀"))
        assertEquals(HomeCardAction.Chain,HomeCardAction.parse("chain:mixed"))
        for(value in listOf("flying:","flying:花月","flying:a","flying:花/山","flying:🌸","flying:あ",
            "flying:\uD840","flying:\uDC00","flying:𠀀月","flying:花\n"))
            assertNull(HomeCardAction.parse(value))
    }
}
