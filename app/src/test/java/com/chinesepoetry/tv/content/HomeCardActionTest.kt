package com.chinesepoetry.tv.content

import org.junit.Assert.*
import org.junit.Test

class HomeCardActionTest {
    @Test fun workActionKeepsTheExactWorkId() {
        val id="82e103452dde4d6c6ead"
        assertEquals(HomeCardAction.Work(id),HomeCardAction.parse("work:$id"))
    }
    @Test fun unknownAndMalformedActionsDoNotNavigate() {
        for(value in listOf(null,"","work:","work:../poem","work:82e103452dde4d6c6ead?next=other","https://example.invalid","chain:previous"))
            assertNull(value,HomeCardAction.parse(value))
    }
    @Test fun flyingAcceptsOneChineseKeywordAndChainStartsMixed() {
        assertEquals(HomeCardAction.Flying("花"),HomeCardAction.parse("flying:花"))
        assertEquals(HomeCardAction.Chain,HomeCardAction.parse("chain:mixed"))
        for(value in listOf("flying:","flying:花月","flying:a","flying:花/山")) assertNull(HomeCardAction.parse(value))
    }
}
