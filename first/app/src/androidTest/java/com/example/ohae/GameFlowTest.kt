package com.example.ohae

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.domain.Difficulty
import com.example.ohae.domain.GameEngine
import com.example.ohae.ui.GameViewModel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameFlowTest {
    @Test fun rulesAndSettingsAreReachableFromMenu() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.rules)).perform(click())
            onView(withText(R.string.rule_one_title)).check(matches(isDisplayed()))
            pressBack()
            onView(withId(R.id.settings)).perform(click())
            onView(withId(R.id.theme_system)).check(matches(isDisplayed()))
        }
    }

    @Test fun gameBoardSurvivesActivityRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity)[GameViewModel::class.java]
                model.start(Difficulty.HARD)
                assertTrue(model.playHuman(4))
                assertFalse(model.playHuman(3))
                model.playComputer()
                assertEquals(2, model.current.board.count { it != '_' })
            }
            var before = ""
            scenario.onActivity { before = ViewModelProvider(it)[GameViewModel::class.java].current.board }
            scenario.recreate()
            scenario.onActivity {
                val model = ViewModelProvider(it)[GameViewModel::class.java]
                assertEquals(before, model.current.board)
                assertEquals(Difficulty.HARD, model.current.difficulty)
            }
        }
    }

    @Test fun computerGameOpensFromMenu() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.play)).perform(click())
            onView(withId(R.id.computer)).perform(scrollTo(), click())
            onView(withId(R.id.easy)).perform(scrollTo(), click())
            onView(withId(R.id.board)).check(matches(isDisplayed()))
            onView(withText(R.string.your_turn)).check(matches(isDisplayed()))
        }
    }
}
