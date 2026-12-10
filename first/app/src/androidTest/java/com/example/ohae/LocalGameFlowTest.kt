package com.example.ohae

import android.app.Application
import android.content.pm.PackageManager
import android.view.View
import android.widget.GridLayout
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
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
import com.example.ohae.data.MatchRepository
import com.example.ohae.data.MatchStats
import com.example.ohae.domain.GameMode
import com.example.ohae.domain.Outcome
import com.example.ohae.ui.GameViewModel
import org.hamcrest.Matcher
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LocalGameFlowTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val dao get() = GameDatabase.get(app).matches()
    private lateinit var beforeIds: Set<String>
    private lateinit var before: MatchStats

    @Before fun rememberExistingResults() {
        beforeIds = dao.history().map { it.id }.toSet()
        before = dao.statistics()
        refresh()
    }

    @After fun removeOnlyThisTestsNewLocalMatches() {
        if (!::beforeIds.isInitialized) return
        dao.history().filter { it.mode == GameMode.LOCAL.name && it.id !in beforeIds }
            .forEach { dao.delete(it.id) }
        refresh()
    }

    private fun refresh() {
        val done = CountDownLatch(1)
        MatchRepository.get(app).refresh { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    private fun awaitCondition(check: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!check()) {
            if (System.nanoTime() > deadline) fail("Timed out waiting for the completed local game")
            Thread.sleep(30)
        }
    }

    private fun cell(index: Int, wait: Long = 50) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(GridLayout::class.java)
        override fun getDescription() = "Play local cell $index"
        override fun perform(controller: UiController, view: View) {
            (view as GridLayout).getChildAt(index).performClick()
            controller.loopMainThreadForAtLeast(wait)
        }
    }

    private fun openLocal() {
        onView(withId(R.id.play)).perform(click())
        onView(withId(R.id.multiplayer)).perform(scrollTo(), click())
        onView(withId(R.id.player_x)).check(matches(withText(R.string.local_player_x)))
        onView(withId(R.id.player_o)).check(matches(withText(R.string.local_player_o)))
        onView(withId(R.id.turn)).check(matches(withText(R.string.local_turn_x)))
    }

    private fun finish(scenario: ActivityScenario<MainActivity>, cells: List<Int>, expected: Outcome, title: Int) {
        cells.forEach { onView(withId(R.id.board)).perform(cell(it)) }
        awaitCondition {
            var resultOpen = false
            scenario.onActivity {
                val host = it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main) as NavHostFragment
                resultOpen = host.navController.currentDestination?.id == R.id.result
            }
            resultOpen
        }
        onView(withId(R.id.title)).check(matches(withText(title)))
        awaitCondition { dao.history().any { it.mode == "LOCAL" && it.id !in beforeIds } }
        val record = dao.history().single { it.mode == "LOCAL" && it.id !in beforeIds }
        assertEquals(expected.name, record.outcome)
        assertEquals(cells.size, record.moveCount)
        assertEquals(cells.joinToString(""), record.moves)
        val after = dao.statistics()
        assertEquals(before.wins, after.wins)
        assertEquals(before.losses, after.losses)
        assertEquals(before.draws, after.draws)
        assertEquals(before.localXWins + if (expected == Outcome.WIN) 1 else 0, after.localXWins)
        assertEquals(before.localOWins + if (expected == Outcome.LOSS) 1 else 0, after.localOWins)
        assertEquals(before.localDraws + if (expected == Outcome.DRAW) 1 else 0, after.localDraws)
    }

    @Test fun localXWinSurvivesRotationRestartAndAppearsInSeparateHistory() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openLocal()
            onView(withId(R.id.board)).perform(cell(0, 600))
            onView(withId(R.id.turn)).check(matches(withText(R.string.local_turn_o)))
            scenario.onActivity {
                val model = ViewModelProvider(it)[GameViewModel::class.java]
                assertEquals(1, model.current.board.count { mark -> mark != '_' })
                model.playComputer()
                assertEquals(1, model.current.board.count { mark -> mark != '_' })
            }
            onView(withId(R.id.board)).perform(cell(3))
            scenario.recreate()
            scenario.onActivity {
                val model = ViewModelProvider(it)[GameViewModel::class.java]
                assertEquals(GameMode.LOCAL, model.current.mode)
                assertEquals("X__O_____", model.current.board)
                assertFalse(model.playHuman(0))
            }
            onView(withId(R.id.restart)).perform(scrollTo(), click())
            onView(withText(R.string.cancel)).perform(click())
            onView(withId(R.id.restart)).perform(scrollTo(), click())
            onView(withText(R.string.restart)).perform(click())
            onView(withId(R.id.turn)).check(matches(withText(R.string.local_turn_x)))
            finish(scenario, listOf(0, 3, 1, 4, 2), Outcome.WIN, R.string.local_win_x)
            scenario.recreate()
            onView(withId(R.id.title)).check(matches(withText(R.string.local_win_x)))
            onView(withId(R.id.menu)).perform(scrollTo(), click())
            onView(withId(R.id.stats)).perform(click())
            onView(withId(R.id.stats_mode_local)).perform(click())
            onView(withId(R.id.wins_label)).check(matches(withText(R.string.local_x_wins)))
            onView(withId(R.id.wins)).check(matches(withText((before.localXWins + 1).toString())))
            onView(withId(R.id.history)).perform(scrollTo(), click())
            onView(withId(R.id.history_mode_local)).check(matches(isChecked()))
            pressBack()
            onView(withId(R.id.stats_mode_local)).perform(scrollTo()).check(matches(isChecked()))
        }
    }

    @Test fun localOWinAndReplayKeepBothPlayersHuman() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openLocal()
            finish(scenario, listOf(0, 3, 1, 4, 8, 5), Outcome.LOSS, R.string.local_win_o)
            onView(withId(R.id.again)).perform(scrollTo(), click())
            onView(withId(R.id.board)).perform(cell(4, 600))
            onView(withId(R.id.turn)).check(matches(withText(R.string.local_turn_o)))
            scenario.onActivity {
                val game = ViewModelProvider(it)[GameViewModel::class.java].current
                assertEquals(GameMode.LOCAL, game.mode)
                assertEquals(1, game.board.count { mark -> mark != '_' })
            }
        }
    }

    @Test fun localDrawDoesNotChangeComputerStatistics() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openLocal()
            finish(scenario, listOf(0, 1, 2, 4, 3, 5, 7, 6, 8), Outcome.DRAW, R.string.draw_title)
        }
    }

    @Test fun applicationHasInternetForOnlineAndNoFirebaseSdk() {
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue("android.permission.INTERNET" in permissions) // Online mode needs access; offline play remains local.
        try {
            Class.forName("com.google.firebase.FirebaseApp")
            fail("Firebase SDK must be removed")
        } catch (_: ClassNotFoundException) { }
    }
}
