package com.example.ohae

import android.app.Application
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ohae.online.OnlineApi
import com.example.ohae.online.OnlineViewModel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OnlineKeyboardTest {
    private fun waitFor(scenario: ActivityScenario<MainActivity>, condition: (MainActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 8000
        do {
            var satisfied = false
            scenario.onActivity { satisfied = condition(it) }
            if (satisfied) return
            SystemClock.sleep(25)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("Expected keyboard/layout state was not reached")
    }

    @Test fun codeRemainsVisibleWhileTypingWithKeyboard() = checkKeyboard(false)
    @Test fun codeRemainsVisibleWithKeyboardInLandscape() = checkKeyboard(true)

    private fun checkKeyboard(landscape: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cacheName = "keyboard-test-${UUID.randomUUID()}.json"
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.requestedOrientation = if (landscape)
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                waitFor(scenario) { (it.resources.configuration.screenWidthDp > it.resources.configuration.screenHeightDp) == landscape }
                scenario.onActivity { activity ->
                    ViewModelProvider(activity, object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T =
                            OnlineViewModel(app, OnlineApi(), cacheName) as T
                    })[OnlineViewModel::class.java]
                }
                onView(withId(R.id.play)).perform(scrollTo(), click())
                onView(withId(R.id.online)).perform(scrollTo(), click())
                waitFor(scenario) { it.findViewById<View>(R.id.online_code)?.isEnabled == true }
                onView(withId(R.id.online_code)).perform(scrollTo(), click())
                fun showKeyboard() {
                    scenario.onActivity { activity ->
                        val code = activity.findViewById<EditText>(R.id.online_code)
                        code.requestFocus()
                        WindowCompat.getInsetsController(activity.window, code).show(WindowInsetsCompat.Type.ime())
                    }
                    waitFor(scenario) { activity ->
                        ViewCompat.getRootWindowInsets(activity.findViewById(R.id.main))?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    }
                    waitFor(scenario) { activity ->
                        val root = activity.findViewById<View>(R.id.main)
                        val code = activity.findViewById<EditText>(R.id.online_code)
                        val navHost = activity.findViewById<View>(R.id.nav_host_fragment_content_main)
                        val keyboardHeight = ViewCompat.getRootWindowInsets(root)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        val rootXY = IntArray(2).also(root::getLocationOnScreen)
                        val navXY = IntArray(2).also(navHost::getLocationOnScreen)
                        val codeXY = IntArray(2).also(code::getLocationOnScreen)
                        val keyboardTop = rootXY[1] + root.height - keyboardHeight
                        val visible = Rect()
                        code.getGlobalVisibleRect(visible) && visible.height() == code.height &&
                            codeXY[1] + code.height <= keyboardTop &&
                            navXY[1] + navHost.height <= keyboardTop
                    }
                }
                showKeyboard()
                onView(withId(R.id.online_code)).perform(typeText("ABC"))
                onView(withId(R.id.online_code)).check(matches(withText("ABC")))
                onView(withId(R.id.online_code)).perform(typeText("123"))
                onView(withId(R.id.online_code)).check(matches(withText("ABC123")))
                scenario.onActivity { activity ->
                    assertTrue(ViewCompat.getRootWindowInsets(activity.findViewById(R.id.main))!!.isVisible(WindowInsetsCompat.Type.ime()))
                }
                onView(withId(R.id.online_code)).perform(closeSoftKeyboard())
                waitFor(scenario) { activity ->
                    !ViewCompat.getRootWindowInsets(activity.findViewById(R.id.main))!!.isVisible(WindowInsetsCompat.Type.ime())
                }
                onView(withId(R.id.online_code)).perform(scrollTo(), click())
                showKeyboard()
                onView(withId(R.id.online_code)).check(matches(withText("ABC123")))
                onView(withId(R.id.online_code)).perform(closeSoftKeyboard())
            }
        } finally {
            File(app.noBackupFilesDir, cacheName).delete()
        }
    }
}
