package com.example.ohae

import android.util.TypedValue
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.Matcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import com.example.ohae.ui.GameCellButton
import com.example.ohae.ui.GameViewModel

@RunWith(AndroidJUnit4::class)
class GameScrollTest {
    private fun settleWindow() = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isRoot()
        override fun getDescription() = "Wait for resize/rotation and Activity recreation to finish"
        override fun perform(controller: UiController, view: View) {
            controller.loopMainThreadForAtLeast(800)
        }
    }

    private fun findScroll(root: View): NestedScrollView? {
        if (root is NestedScrollView) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findScroll(root.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun smallWindow(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val density = activity.resources.displayMetrics.density
            activity.window.setLayout((320 * density).toInt(), (560 * density).toInt())
        }
        onView(isRoot()).perform(settleWindow())
    }

    private fun stableAfterClick(waitMillis: Long) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(GridLayout::class.java)
        override fun getDescription() = "Check every frame for board/scroll jumps while a turn changes"

        override fun perform(controller: UiController, view: View) {
            val board = view as GridLayout
            val scroll = findScroll(board.rootView)!!
            val turn = scroll.findViewById<TextView>(R.id.turn)
            // Equivalent to a larger user font: the longer computer status needs to wrap.
            turn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
            controller.loopMainThreadForAtLeast(400)
            scroll.scrollTo(0, 100)
            controller.loopMainThreadForAtLeast(300)
            assertTrue("The test must exercise an overflowing game screen", scroll.scrollY > 0)

            fun position(): List<Int> {
                val location = IntArray(2)
                board.getLocationOnScreen(location)
                return listOf(location[1], scroll.scrollY, turn.height, board.height)
            }
            val before = position()
            val frames = mutableListOf<List<Int>>()
            val textFits = mutableListOf<Boolean>()
            val choreographer = Choreographer.getInstance()
            val recorder = object : Choreographer.FrameCallback {
                override fun doFrame(time: Long) {
                    frames += position()
                    textFits += turn.layout.height + turn.compoundPaddingTop + turn.compoundPaddingBottom <= turn.height
                    choreographer.postFrameCallback(this)
                }
            }
            choreographer.postFrameCallback(recorder)
            try {
                click().perform(controller, board.getChildAt(0))
                controller.loopMainThreadForAtLeast(waitMillis)
            } finally { choreographer.removeFrameCallback(recorder) }
            assertTrue("Frames must be recorded during the turn", frames.size > 3)
            assertTrue("The status must remain fully visible", textFits.all { it })
            val marks = (0 until board.childCount).count { (board.getChildAt(it) as GameCellButton).mark != '_' }
            assertEquals("The complete human/bot exchange must be exercised", if (waitMillis >= 900) 2 else 1, marks)
            assertEquals("Board, scroll and title must stay in place through the whole turn. Frames: ${frames.distinct()}",
                listOf(before), frames.distinct())
        }
    }

    @Test fun computerTurnKeepsBoardAndScrollStillWithLargeTextOnSmallScreen() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            smallWindow(scenario)
            onView(withId(R.id.play)).perform(scrollTo(), click())
            onView(withId(R.id.computer)).perform(scrollTo(), click())
            onView(withId(R.id.easy)).perform(scrollTo(), click())
            onView(withId(R.id.board)).perform(stableAfterClick(900))
        }
    }

    @Test fun localTurnKeepsBoardAndScrollStillWithLargeTextOnSmallScreen() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            smallWindow(scenario)
            onView(withId(R.id.play)).perform(scrollTo(), click())
            onView(withId(R.id.multiplayer)).perform(scrollTo(), click())
            onView(withId(R.id.board)).perform(stableAfterClick(500))
        }
    }

    @Test fun landscapeStatusPaneDoesNotJumpDuringComputerTurn() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            onView(isRoot()).perform(settleWindow())
            onView(withId(R.id.play)).perform(scrollTo(), click())
            onView(withId(R.id.computer)).perform(scrollTo(), click())
            onView(withId(R.id.easy)).perform(scrollTo(), click())
            try {
                scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                var landscape = false
                for (attempt in 0 until 100) {
                    scenario.onActivity {
                        landscape = it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                            it.findViewById<View>(R.id.game_split) != null &&
                            it.window.decorView.width > it.window.decorView.height
                    }
                    if (landscape) break
                    Thread.sleep(30)
                }
                assertTrue(landscape)
                onView(withId(R.id.board)).perform(object : ViewAction {
                    override fun getConstraints(): Matcher<View> = isAssignableFrom(GridLayout::class.java)
                    override fun getDescription() = "Keep the landscape status pane still while the bot moves"
                    override fun perform(controller: UiController, view: View) {
                        val scroll = findScroll(view.rootView)!!
                        val turn = scroll.findViewById<TextView>(R.id.turn)
                        turn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
                        controller.loopMainThreadForAtLeast(400)
                        scroll.scrollTo(0, 80)
                        controller.loopMainThreadForAtLeast(250)
                        val before = listOf(scroll.scrollY, turn.height, scroll.getChildAt(0).height)
                        val frames = mutableListOf<List<Int>>()
            val textFits = mutableListOf<Boolean>()
                        val choreographer = Choreographer.getInstance()
                        val recorder = object : Choreographer.FrameCallback {
                            override fun doFrame(time: Long) {
                                frames += listOf(scroll.scrollY, turn.height, scroll.getChildAt(0).height)
                                textFits += turn.layout.height + turn.compoundPaddingTop + turn.compoundPaddingBottom <= turn.height
                                choreographer.postFrameCallback(this)
                            }
                        }
                        choreographer.postFrameCallback(recorder)
                        try {
                            click().perform(controller, (view as GridLayout).getChildAt(0))
                            controller.loopMainThreadForAtLeast(900)
                        } finally { choreographer.removeFrameCallback(recorder) }
                        assertTrue(frames.size > 3)
                        assertTrue("The status must remain fully visible", textFits.all { it })
                        assertEquals(listOf(before), frames.distinct())
                    }
                })
                scenario.onActivity { assertEquals(2, ViewModelProvider(it)[GameViewModel::class.java].current.board.count { mark -> mark != '_' }) }
            } finally {
                scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                onView(isRoot()).perform(settleWindow())
            }
        }
    }
}
