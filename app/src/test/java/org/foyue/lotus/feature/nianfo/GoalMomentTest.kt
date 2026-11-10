package org.foyue.lotus.feature.nianfo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalMomentTest {
    @Test
    fun theHandFeelsTheStringHoweverMuchATapCounts() {
        assertTrue(finishesString(shown = 107, amount = 1))
        assertFalse(finishesString(shown = 106, amount = 1))
        assertTrue(finishesString(shown = 100, amount = 10))
        assertFalse(finishesString(shown = 90, amount = 10))
        assertTrue(finishesString(shown = 0, amount = 108))
    }

    @Test
    fun theCountThatReachesTheGoalRejoices() {
        assertTrue(reachesGoal(before = 999, after = 1000, goal = 1000, byUser = true))
        // Adding a round of 108 that passes the goal counts too.
        assertTrue(reachesGoal(before = 950, after = 1058, goal = 1000, byUser = true))
    }

    @Test
    fun onlyOnceAndOnlyForTheUsersOwnCounting() {
        assertFalse(reachesGoal(before = 1000, after = 1001, goal = 1000, byUser = true))
        // Opening the screen loads the day's count: that is not a moment.
        assertFalse(reachesGoal(before = 0, after = 1200, goal = 1000, byUser = false))
        assertFalse(reachesGoal(before = 998, after = 999, goal = 1000, byUser = true))
    }

    @Test
    fun noGoalNoMoment() {
        assertFalse(reachesGoal(before = 0, after = 1, goal = 0, byUser = true))
    }
}
