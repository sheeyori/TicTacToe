package com.example.ohae

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnlineUiTest {
    @Test fun onlineEntryKeepsOfflineModesAndValidatesRoomCodeWithoutNetwork() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.play)).perform(scrollTo(), click())
            onView(withId(R.id.computer)).check(matches(isDisplayed()))
            onView(withId(R.id.online)).perform(scrollTo(), click())
            onView(withId(R.id.online_code)).perform(scrollTo(), replaceText("12"), closeSoftKeyboard())
            onView(withId(R.id.online_join)).perform(scrollTo(), click())
            onView(withId(R.id.online_error)).perform(scrollTo()).check(matches(withText(R.string.online_error_code)))
            scenario.recreate()
            onView(withId(R.id.online_code)).perform(scrollTo()).check(matches(withText("12")))
        }
    }
}
