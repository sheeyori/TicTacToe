package com.example.ohae

import android.app.Application
import android.view.View
import androidx.core.os.bundleOf
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.data.*
import com.example.ohae.domain.MatchReplay
import com.example.ohae.ui.HistoryBoardView
import org.hamcrest.Matcher
import org.hamcrest.Matchers.not
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ReplayFlowTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val dao get() = GameDatabase.get(app).matches()

    private fun refresh() {
        val done = CountDownLatch(1)
        MatchRepository.get(app).refresh { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    private fun settle() = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isRoot()
        override fun getDescription() = "Wait for navigation and repository observer"
        override fun perform(controller: UiController, view: View) { controller.loopMainThreadForAtLeast(500) }
    }

    @Test fun replayCanStepBothWaysSurviveRotationAndLeaveStatisticsUnchanged() {
        val id = "replay-${UUID.randomUUID()}"
        dao.insert(MatchEntity(id,100,200,"MEDIUM","WIN","XXXOO____",5,"LOCAL","03142"))
        refresh()
        val stats = dao.statistics()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val host = it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main) as NavHostFragment
                    host.navController.navigate(R.id.match_detail, bundleOf("matchId" to id))
                }
                onView(isRoot()).perform(settle())
                fun board(expected: String) { scenario.onActivity { assertEquals(expected, it.findViewById<HistoryBoardView>(R.id.detail_board).board) } }
                board("XXXOO____")
                onView(withId(R.id.replay_start)).perform(scrollTo(), click())
                board("_________")
                onView(withId(R.id.replay_previous)).check(matches(not(isEnabled())))
                onView(withId(R.id.replay_next)).perform(scrollTo(), click())
                board("X________")
                onView(withId(R.id.replay_next)).perform(scrollTo(), click())
                board("X__O_____")
                scenario.recreate()
                onView(isRoot()).perform(settle())
                board("X__O_____")
                onView(withId(R.id.replay_previous)).perform(scrollTo(), click())
                board("X________")
                for (step in 2..5) {
                    onView(withId(R.id.replay_next)).perform(scrollTo(), click())
                    board(MatchReplay.boards("03142")[step])
                }
                onView(withId(R.id.replay_next)).check(matches(not(isEnabled())))
                onView(withId(R.id.replay_finish)).perform(scrollTo(), click())
                board("XXXOO____")
                onView(withId(R.id.replay_start)).check(matches(isDisplayed()))
                assertEquals(stats, dao.statistics())
                assertEquals(1, dao.history().count { it.id == id })
            }
        } finally { dao.delete(id); refresh() }
    }

    @Test fun legacyMatchShowsFinalBoardWithoutInventedReplay() {
        val id = "legacy-${UUID.randomUUID()}"
        dao.insert(MatchEntity(id,100,200,"MEDIUM","WIN","XXXOO____",5))
        refresh()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val host = it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main) as NavHostFragment
                    host.navController.navigate(R.id.match_detail, bundleOf("matchId" to id))
                }
                onView(isRoot()).perform(settle())
                onView(withId(R.id.replay_unavailable)).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withId(R.id.replay_start)).check(matches(withEffectiveVisibility(Visibility.GONE)))
                scenario.onActivity { assertEquals("XXXOO____", it.findViewById<HistoryBoardView>(R.id.detail_board).board) }
            }
        } finally { dao.delete(id); refresh() }
    }

    @Test fun soundSwitchSurvivesRecreationAndReopeningSettings() {
        val preferences = ThemePreferences(app)
        val old = preferences.sounds
        try {
            preferences.sounds = true
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.settings)).perform(scrollTo(), click())
                onView(withId(R.id.sound)).perform(scrollTo()).check(matches(isChecked())).perform(click())
                assertFalse(preferences.sounds)
                scenario.recreate()
                onView(withId(R.id.sound)).perform(scrollTo()).check(matches(not(isChecked())))
                onView(withId(R.id.sound)).perform(click())
                assertTrue(preferences.sounds)
            }
        } finally { preferences.sounds = old }
    }
}
