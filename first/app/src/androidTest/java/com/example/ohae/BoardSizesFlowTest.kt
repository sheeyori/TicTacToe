package com.example.ohae

import android.app.Application
import android.content.pm.ActivityInfo
import android.view.View
import android.widget.GridLayout
import androidx.core.os.bundleOf
import androidx.lifecycle.ViewModelProvider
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
import com.example.ohae.domain.*
import com.example.ohae.ui.*
import org.hamcrest.Matcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BoardSizesFlowTest {
    private val app get()=ApplicationProvider.getApplicationContext<Application>()
    private val dao get()=GameDatabase.get(app).matches()
    private fun settle(ms: Long=500)=object:ViewAction {
        override fun getConstraints():Matcher<View> = isRoot()
        override fun getDescription()="Wait for layout/bot"
        override fun perform(controller:UiController,view:View) { controller.loopMainThreadForAtLeast(ms) }
    }
    private fun cell(index:Int)=object:ViewAction {
        override fun getConstraints():Matcher<View> = isAssignableFrom(GridLayout::class.java)
        override fun getDescription()="Play a large-board cell"
        override fun perform(controller:UiController,view:View) {
            (view as GridLayout).getChildAt(index).performClick()
            controller.loopMainThreadForAtLeast(30)
        }
    }
    private fun runLocal(size:Int) {
        var id:String?=null
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.play)).perform(click())
                onView(withId(if(size==4) R.id.size_four else R.id.size_five)).perform(scrollTo(),click())
                scenario.recreate()
                onView(withId(if(size==4) R.id.size_four else R.id.size_five)).check(matches(isChecked()))
                onView(withId(R.id.multiplayer)).perform(scrollTo(),click())
                scenario.onActivity {
                    val grid=it.findViewById<GridLayout>(R.id.board)
                    assertEquals(size*size,grid.childCount)
                    assertEquals(size,grid.rowCount)

                }
                val before=dao.history().map { it.id }.toSet()
                val cells=if(size==4) listOf(0,4,1,5,2,6,3) else listOf(0,1,6,2,12,3,18,5,24)
                onView(withId(R.id.board)).perform(cell(cells[0]),cell(cells[1]))
                scenario.recreate()
                for(index in cells.drop(2)) onView(withId(R.id.board)).perform(cell(index))
                onView(isRoot()).perform(settle(1200))
                val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5)
                var record:MatchEntity?=null
                while(record==null && System.nanoTime()<deadline) {
                    record=dao.history().firstOrNull { it.id !in before && it.boardSize==size }
                    if(record==null) Thread.sleep(30)
                }
                val match=record!!
                id=match.id
                assertEquals(cells.joinToString("") { MatchReplay.encodeCell(it) },match.moves)
                assertEquals("WIN",match.outcome)
                onView(withId(R.id.again)).perform(scrollTo(),click())
                scenario.onActivity { assertEquals(size*size,it.findViewById<GridLayout>(R.id.board).childCount) }
                onView(withId(R.id.board)).perform(cell(size*size-1))
                onView(withId(R.id.restart)).perform(scrollTo(),click())
                onView(withText(R.string.restart)).perform(click())
                scenario.onActivity { assertTrue(GameEngine.isEmpty(ViewModelProvider(it)[GameViewModel::class.java].current.board)) }
                scenario.onActivity {
                    val host=it.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main) as NavHostFragment
                    host.navController.navigate(R.id.match_detail,bundleOf("matchId" to match.id))
                }
                onView(isRoot()).perform(settle())
                scenario.onActivity { assertEquals(match.board,it.findViewById<HistoryBoardView>(R.id.detail_board).board) }
                onView(withId(R.id.replay_start)).perform(scrollTo(),click())
                scenario.onActivity { assertEquals(GameEngine.emptyBoard(size),it.findViewById<HistoryBoardView>(R.id.detail_board).board) }
                repeat(cells.size) { onView(withId(R.id.replay_next)).perform(scrollTo(),click()) }
                scenario.onActivity { assertEquals(match.board,it.findViewById<HistoryBoardView>(R.id.detail_board).board) }
                scenario.recreate()
                onView(isRoot()).perform(settle())
                scenario.onActivity { assertEquals(match.board,it.findViewById<HistoryBoardView>(R.id.detail_board).board) }
            }
        } finally { id?.let(dao::delete) }
    }
    @Test fun localFourByFourCanRestartFinishAndReplay() = runLocal(4)
    @Test fun localFiveByFiveKeepsFiveCellDiagonalAndHighCellIndicesInHistory() = runLocal(5)

    @Test fun largeComputerGameRespondsAndDiscardsOldCalculationAfterRestart() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.play)).perform(click())
            onView(withId(R.id.size_five)).perform(scrollTo(),click())
            onView(withId(R.id.computer)).perform(scrollTo(),click())
            onView(withId(R.id.hard)).perform(scrollTo(),click())
            onView(withId(R.id.board)).perform(cell(24))
            onView(isRoot()).perform(settle(900))
            scenario.onActivity {
                val model=ViewModelProvider(it)[GameViewModel::class.java]
                assertEquals(2,model.current.board.count { it!='_' })
                model.restart()
                model.playHuman(0)
                model.playComputer()
                model.startLocal()
            }
            onView(isRoot()).perform(settle(800))
            scenario.onActivity {
                val state=ViewModelProvider(it)[GameViewModel::class.java].current
                assertEquals(GameMode.LOCAL,state.mode)
                assertTrue(GameEngine.isEmpty(state.board))
                assertEquals(5,state.size)
            }
        }
    }
}
