package io.github.hazymorning.malu.web

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FollowingTest {
    private val lights = setOf("light.kitchen", "light.downstairs")
    private val followed = mutableListOf<Set<String>>()

    private fun TestScope.following() = Following({ followed += it }, backgroundScope)

    @Test
    fun nothingIsFollowedBeforeTheLastRunIsKnown() = runTest {
        following().pageUses("page", lights, replace = false)
        advanceTimeBy(60_000)
        assertEquals(emptyList<Set<String>>(), followed)
    }

    @Test
    fun aPageThatAsksForWhatItUsedLastTimeChangesNothing() = runTest {
        val following = following()
        following.resume(lights)
        runCurrent()
        following.pageUses("page", lights, replace = true)
        following.pageReady()
        advanceTimeBy(60_000)
        assertEquals(listOf(lights), followed)
    }

    @Test
    fun whatOnlyTheLastRunUsedIsLetGoAfterThePageIsReady() = runTest {
        val following = following()
        following.resume(lights + "light.removed")
        following.pageUses("page", lights, replace = false)
        following.pageReady()
        advanceTimeBy(4_000)
        assertEquals(listOf(lights + "light.removed"), followed)
        advanceTimeBy(2_000)
        assertEquals(lights, followed.last())
    }

    @Test
    fun withoutAPageItIsLetGoAllTheSame() = runTest {
        following().resume(setOf("light.removed"))
        advanceTimeBy(31_000)
        assertEquals(listOf(setOf("light.removed"), emptySet()), followed)
    }

    @Test
    fun whatAPageAsksForIsFollowedAtOnce() = runTest {
        val following = following()
        following.resume(lights)
        runCurrent()
        following.pageUses("page", setOf("light.new"), replace = false)
        runCurrent()
        assertEquals(listOf(lights, lights + "light.new"), followed)
    }

    @Test
    fun aPageThatNamesEverythingFollowsNoMoreThanAnyHomeHas() = runTest {
        val following = following()
        following.resume(emptySet())
        val named = (0 until 25_000).map { "sensor.s$it" }
        following.pageUses("page", named.take(15_000).toSet(), replace = false)
        following.pageUses("page", named.drop(15_000).toSet(), replace = false)
        runCurrent()
        assertEquals(10_000, followed.last().size)
    }
}
