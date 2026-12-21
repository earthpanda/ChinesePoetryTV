package com.chinesepoetry.tv.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryPagerTest {
    private class Fixture(scope: TestScope,loader: suspend (List<String>)->List<CardRow> = { ids -> ids.map { CardRow(it,it,"verse") } }) {
        val active=MutableStateFlow("favorites")
        val favorites=MutableStateFlow<List<String>?>(List(55) { "f$it" })
        val recent=MutableStateFlow<List<String>?>(List(30) { "r$it" })
        val calls=mutableListOf<List<String>>()
        val pager=LibraryPager(scope.backgroundScope,active,favorites,recent) { ids ->
            calls.add(ids.toList()); loader(ids)
        }
        val ids get()=pager.state.value.rows.map { it.id }
    }

    @Test fun firstPagesReadTwentyAndSwitchingReusesCache()=runTest {
        val f=Fixture(this)
        runCurrent()
        assertEquals(List(20) { "f$it" },f.ids)
        assertTrue(f.pager.state.value.hasMore)
        assertEquals(listOf(20,20),f.calls.map { it.size })
        val favorite=f.pager.state.value
        f.active.value="recent"; runCurrent()
        assertEquals(List(20) { "r$it" },f.ids)
        f.active.value="favorites"; runCurrent()
        assertSame(favorite,f.pager.state.value)
        f.favorites.value=f.favorites.value!!.toList(); runCurrent()
        assertEquals(2,f.calls.size)
    }

    @Test fun repeatedLoadsAreCoalescedAndPaneRequestsStayIndependent()=runTest {
        val f=Fixture(this) { ids ->
            if(ids.first().endsWith("20")) delay(50)
            ids.map { CardRow(it,it,"") }
        }
        runCurrent()
        repeat(3) { f.pager.loadMore() }; runCurrent()
        assertEquals(1,f.calls.count { it.first()=="f20" })
        f.active.value="recent"; runCurrent()
        f.pager.loadMore(); runCurrent()
        advanceTimeBy(51); runCurrent()
        assertEquals(List(30) { "r$it" },f.ids)
        assertFalse(f.pager.state.value.hasMore)
        f.active.value="favorites"; runCurrent()
        assertEquals(List(40) { "f$it" },f.ids)
        f.pager.loadMore(); runCurrent()
        assertEquals(List(55) { "f$it" },f.ids)
        assertFalse(f.pager.state.value.hasMore)
    }

    @Test fun sourceChangeCancelsOldPageAndCannotAppendStaleIds()=runTest {
        val f=Fixture(this) { ids ->
            if(ids.first()=="f20") delay(1000)
            ids.map { CardRow(it,it,"") }
        }
        runCurrent()
        f.pager.loadMore(); runCurrent()
        val changed=listOf("new")+f.favorites.value!!.drop(1)
        f.favorites.value=changed; runCurrent()
        advanceTimeBy(1001); runCurrent()
        assertEquals(changed.take(20),f.ids)
        assertFalse(f.pager.state.value.loadingMore)
        assertTrue(f.pager.isCurrent())
        f.pager.loadMore(); runCurrent()
        advanceTimeBy(1001); runCurrent()
        assertEquals(changed.take(40),f.ids)
        assertEquals(f.ids.size,f.ids.distinct().size)
    }

    @Test fun removalRefillsLoadedWindowAndKeepsSourceOrder()=runTest {
        val f=Fixture(this)
        runCurrent(); f.pager.loadMore(); runCurrent()
        f.favorites.value=f.favorites.value!!.filterNot { it=="f24" }; runCurrent()
        assertEquals(f.favorites.value!!.take(40),f.ids)
        assertEquals(40,f.ids.size)
        assertTrue(f.pager.state.value.hasMore)
    }

    @Test fun missingWorksStillAdvanceCursorAndReachTheEnd()=runTest {
        val f=Fixture(this) { ids -> ids.filter { it=="f54" }.map { CardRow(it,it,"") } }
        runCurrent()
        assertTrue(f.ids.isEmpty())
        assertTrue(f.pager.state.value.hasMore)
        f.pager.loadMore(); runCurrent()
        f.pager.loadMore(); runCurrent()
        assertEquals(listOf("f54"),f.ids)
        assertFalse(f.pager.state.value.hasMore)
        val count=f.calls.size
        f.pager.loadMore(); runCurrent()
        assertEquals(count,f.calls.size)
    }

    @Test fun failureKeepsLoadedCardsAndNeedsExplicitRetry()=runTest {
        var fail=true
        val f=Fixture(this) { ids ->
            if(ids.first()=="f20" && fail) { fail=false; error("read failed") }
            ids.map { CardRow(it,it,"") }
        }
        runCurrent(); f.pager.loadMore(); runCurrent()
        assertEquals(20,f.ids.size)
        assertTrue(f.pager.state.value.pageError)
        val count=f.calls.size
        f.pager.loadMore(); runCurrent()
        assertEquals(count,f.calls.size)
        f.pager.loadMore(retry=true); runCurrent()
        assertEquals(List(40) { "f$it" },f.ids)
        assertFalse(f.pager.state.value.pageError)
    }

    @Test fun initialFailureCanRetryWithoutAnExistingCursor()=runTest {
        var fail=true
        val f=Fixture(this) { ids ->
            if(ids.first()=="f0" && fail) { fail=false; error("initial failure") }
            ids.map { CardRow(it,it,"") }
        }
        runCurrent()
        assertTrue(f.pager.state.value.pageError)
        assertFalse(f.pager.isCurrent())
        f.pager.loadMore(retry=true); runCurrent()
        assertEquals(List(20) { "f$it" },f.ids)
        assertFalse(f.pager.state.value.pageError)
        assertTrue(f.pager.isCurrent())
    }

    @Test fun readFailureAtTheEndCanReloadTheSameWindow()=runTest {
        val f=Fixture(this)
        f.favorites.value=listOf("one","two")
        runCurrent()
        assertFalse(f.pager.state.value.hasMore)
        f.pager.readFailed()
        f.pager.loadMore(retry=true); runCurrent()
        assertEquals(listOf("one","two"),f.ids)
        assertFalse(f.pager.state.value.pageError)
    }
}
