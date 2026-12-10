package com.example.ohae

import android.app.Application
import android.view.View
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.GameDatabase
import com.example.ohae.data.MatchEntity
import com.example.ohae.data.MatchRepository
import com.example.ohae.data.MatchStats
import com.example.ohae.ui.HistoryBoardView
import org.hamcrest.Matcher
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class HistoryFlowTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val dao get() = GameDatabase.get(app).matches()
    private val prefix = "history-test-${UUID.randomUUID()}-"
    private lateinit var before: MatchStats

    @Before fun insertOnlyThisTestsFixtures() {
        before = dao.statistics()
        val now = System.currentTimeMillis()
        listOf(
            Triple("win", "XXXOO____", "WIN"),
            Triple("loss", "XX_OOOX__", "LOSS"),
            Triple("draw", "XOXXOOOXX", "DRAW")
        ).forEachIndexed { index, (id, board, outcome) ->
            dao.insert(MatchEntity(prefix + id, now, now + 3000 - index, "MEDIUM", outcome,
                board, board.count { it != '_' }))
        }
        refreshRepository()
    }

    @After fun removeOnlyThisTestsFixtures() {
        listOf("win", "loss", "draw").forEach { dao.delete(prefix + it) }
        refreshRepository()
    }

    private fun refreshRepository() {
        val done = CountDownLatch(1)
        MatchRepository.get(app).refresh { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    private fun awaitCondition(check: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!check()) {
            if (System.nanoTime() > deadline) fail("Timed out waiting for history update")
            Thread.sleep(30)
        }
    }

    private fun listAction(position: Int, childId: Int? = null) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(RecyclerView::class.java)
        override fun getDescription() = "Click history row $position"
        override fun perform(controller: UiController, view: View) {
            val list = view as RecyclerView
            list.scrollToPosition(position)
            controller.loopMainThreadForAtLeast(200)
            val row = list.findViewHolderForAdapterPosition(position)!!.itemView
            (childId?.let { row.findViewById<View>(it) } ?: row).performClick()
            controller.loopMainThreadUntilIdle()
        }
    }

    private fun topOfList() = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(RecyclerView::class.java)
        override fun getDescription() = "Scroll to history filters"
        override fun perform(controller: UiController, view: View) {
            (view as RecyclerView).scrollToPosition(0)
            controller.loopMainThreadForAtLeast(200)
        }
    }

    @Test fun historyFiltersDetailsRotationAndConfirmedDeletionUpdateStatistics() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.stats)).perform(click())
            onView(withId(R.id.history)).perform(scrollTo(), click())
            awaitCondition {
                var count = 0
                scenario.onActivity { count = it.findViewById<RecyclerView>(R.id.history_list).adapter!!.itemCount }
                count == before.wins + before.losses + before.draws + 4
            }
            onView(withId(R.id.history_list)).perform(listAction(1))
            onView(withId(R.id.detail_outcome)).check(matches(withText(R.string.history_win)))
            scenario.onActivity { assertEquals("XXXOO____", it.findViewById<HistoryBoardView>(R.id.detail_board).board) }
            scenario.recreate()
            onView(withId(R.id.detail_outcome)).check(matches(withText(R.string.history_win)))
            onView(withId(R.id.detail_delete)).perform(scrollTo(), click())
            onView(withText(R.string.cancel)).perform(click())
            assertTrue(dao.history().any { it.id == prefix + "win" })

            onView(withId(R.id.detail_delete)).perform(scrollTo(), click())
            scenario.recreate() // The pending confirmation must remain attached to this match.
            onView(withText(R.string.delete)).perform(click())
            awaitCondition { dao.history().none { it.id == prefix + "win" } }
            awaitCondition {
                var historyOpen = false
                scenario.onActivity {
                    val host = it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main) as NavHostFragment
                    historyOpen = host.navController.currentDestination?.id == R.id.history
                }
                historyOpen
            }
            assertEquals(before.copy(losses = before.losses + 1, draws = before.draws + 1), dao.statistics())

            onView(withId(R.id.history_list)).perform(topOfList())
            onView(withId(R.id.filter_loss)).perform(click())
            scenario.recreate()
            onView(withId(R.id.filter_loss)).check(matches(isChecked()))
            awaitCondition {
                var count = 0
                scenario.onActivity { count = it.findViewById<RecyclerView>(R.id.history_list).adapter!!.itemCount }
                count == before.losses + 2 // Header, old losses, one new loss.
            }
            onView(withId(R.id.filter_draw)).perform(click())
            onView(withId(R.id.history_list)).perform(listAction(1, R.id.history_delete))
            onView(withText(R.string.cancel)).perform(click())
            assertTrue(dao.history().any { it.id == prefix + "draw" })
            pressBack()
            onView(withId(R.id.total)).check(matches(withText(app.getString(R.string.total_format,
                before.wins + before.losses + before.draws + 2))))
        }
    }
}
