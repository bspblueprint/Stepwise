package com.stepwise.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieEngineTest {

    @Test
    fun bmrMatchesMifflinStJeor() {
        // 80 kg, 180 cm, 35 y male: 800 + 1125 - 175 + 5 = 1755
        assertEquals(1755.0, CalorieEngine.bmr(80.0, 180.0, 35, Sex.MALE), 0.001)
        // Same body, female: 1755 - 166 = 1589
        assertEquals(1589.0, CalorieEngine.bmr(80.0, 180.0, 35, Sex.FEMALE), 0.001)
    }

    @Test
    fun stepKcalIsNetOfResting() {
        val stride = CalorieEngine.strideMeters(175.0, Sex.MALE) // ~0.726 m -> ~4.6 km/h -> MET 3.5
        val kcal = CalorieEngine.netStepKcal(10_000, stride, 75.0)
        // 10,000 steps / 105 spm = 95 min; (3.5 - 1) x 75 x 1.587 h = ~298 kcal
        assertEquals(298.0, kcal, 5.0)
        assertEquals(0.0, CalorieEngine.netStepKcal(0, stride, 75.0), 0.0)
    }

    @Test
    fun deficitIsCappedForSafety() {
        // 1 kg a week wanted (1,100 kcal/day) is capped at 750
        assertEquals(750, CalorieEngine.deficitGoal(1.0, 120.0))
        // 60 kg person: 1% of body weight a week = 660 kcal/day cap
        assertEquals(550, CalorieEngine.deficitGoal(0.5, 60.0))
        assertEquals(660, CalorieEngine.deficitGoal(1.0, 60.0))
    }

    @Test
    fun intakeNeverBelowFloor() {
        val plan = CalorieEngine.plan(
            weightKg = 50.0, heightCm = 150.0, ageYears = 60, sex = Sex.FEMALE,
            weeklyLossKg = 0.5, goalWeightKg = 45.0, stepGoal = 3_000, strideM = 0.62,
        )
        assertTrue(plan.intakeTarget >= 1_200)
        assertTrue(plan.deficitGoal >= 0)
    }

    @Test
    fun maintenanceHasNoDeficit() {
        val plan = CalorieEngine.plan(80.0, 180.0, 35, Sex.MALE, 0.5, 80.0, 8_000, 0.75)
        assertEquals(0, plan.deficitGoal)
        assertNull(plan.weeksToGoal)
    }

    @Test
    fun deficitIsNullWithoutIntake() {
        assertNull(CalorieEngine.dayDeficit(2_000, 300.0, null))
        assertEquals(800, CalorieEngine.dayDeficit(2_000, 300.0, 1_500))
    }
}

class GoalEngineTest {

    @Test
    fun raisesGoalWhenHitOften() {
        val last7 = listOf(9_000, 8_500, 9_200, 8_100, 8_900, 7_000, 8_300)
        // hits 6 of 7 at 8,000; median 8,500 x 1.1 = 9,350, capped at +1,000 -> 9,000
        assertEquals(9_000, GoalEngine.adaptStepGoal(last7, 8_000))
    }

    @Test
    fun easesGoalWhenMissedOften() {
        val last7 = listOf(4_000, 5_000, 3_500, 6_000, 4_500, 9_000, 5_200)
        // hits 1 of 7 at 8,000; median 5,000 x 1.05 = 5,250
        assertEquals(5_250, GoalEngine.adaptStepGoal(last7, 8_000))
    }

    @Test
    fun keepsGoalWithTooLittleData() {
        assertEquals(8_000, GoalEngine.adaptStepGoal(listOf(1_000, 2_000), 8_000))
    }

    @Test
    fun movingAverageNeedsThreeEntries() {
        val points = listOf(WeightPoint(1, 80.0), WeightPoint(2, 79.0), WeightPoint(3, 78.0), WeightPoint(20, 70.0))
        val ma = GoalEngine.movingAverage(points)
        assertEquals(1, ma.size)
        assertEquals(3L, ma[0].epochDay)
        assertEquals(79.0, ma[0].kg, 0.001)
    }
}

class MotivationEngineTest {

    private fun days(vararg met: Boolean, start: Long = 100): List<DayResult> =
        met.mapIndexed { i, m -> DayResult(start + i, if (m) 10_000 else 1_000, 8_000) }

    @Test
    fun unfinishedTodayDoesNotBreakStreak() {
        val history = days(true, true, true, false) // day 103 = today, not met yet
        assertEquals(3, MotivationEngine.streak(history, today = 103).current)
    }

    @Test
    fun oneMissedDayPerWeekIsForgiven() {
        val monday = 4L // 1970-01-05 was a Monday
        val history = listOf(
            DayResult(monday, 9_000, 8_000),
            DayResult(monday + 1, 1_000, 8_000), // missed, forgiven
            DayResult(monday + 2, 9_000, 8_000),
            DayResult(monday + 3, 9_000, 8_000),
        )
        assertEquals(3, MotivationEngine.streak(history, today = monday + 3).current)
    }

    @Test
    fun twoMissesInAWeekBreakStreak() {
        val monday = 4L
        val history = listOf(
            DayResult(monday, 9_000, 8_000),
            DayResult(monday + 1, 1_000, 8_000),
            DayResult(monday + 2, 9_000, 8_000),
            DayResult(monday + 3, 1_000, 8_000),
            DayResult(monday + 4, 9_000, 8_000),
        )
        assertEquals(2, MotivationEngine.streak(history, today = monday + 4).current)
    }

    @Test
    fun levelsFollowThresholds() {
        assertEquals(1, MotivationEngine.level(0).level)
        assertEquals(2, MotivationEngine.level(500).level)
        assertEquals(3, MotivationEngine.level(1_500).level)
        assertEquals(1_000, MotivationEngine.level(500).xpForNextLevel)
    }

    @Test
    fun weekIndexStartsOnMonday() {
        // 1970-01-04 (day 3) was a Sunday, 1970-01-05 (day 4) a Monday.
        assertEquals(MotivationEngine.weekIndex(0), MotivationEngine.weekIndex(3))
        assertEquals(MotivationEngine.weekIndex(3) + 1, MotivationEngine.weekIndex(4))
    }
}

class ReminderMathTest {
    private fun at(h: Int, m: Int) = java.time.LocalDateTime.of(2026, 12, 3, h, m)

    @Test
    fun beforeWindowFiresAtStart() {
        assertEquals(at(8, 0), ReminderMath.nextWaterReminder(at(6, 30), 90, 8, 21))
    }

    @Test
    fun insideWindowAddsInterval() {
        assertEquals(at(11, 30), ReminderMath.nextWaterReminder(at(10, 0), 90, 8, 21))
    }

    @Test
    fun lastReminderCanLandOnEndHour() {
        assertEquals(at(21, 0), ReminderMath.nextWaterReminder(at(19, 30), 90, 8, 21))
    }

    @Test
    fun pastWindowMovesToTomorrow() {
        assertEquals(at(8, 0).plusDays(1), ReminderMath.nextWaterReminder(at(20, 0), 90, 8, 21))
        assertEquals(at(8, 0).plusDays(1), ReminderMath.nextWaterReminder(at(23, 50), 60, 8, 21))
    }

    @Test
    fun windowCheck() {
        assertTrue(ReminderMath.isInsideWindow(java.time.LocalTime.of(8, 0), 8, 21))
        assertTrue(ReminderMath.isInsideWindow(java.time.LocalTime.of(21, 0), 8, 21))
        assertEquals(false, ReminderMath.isInsideWindow(java.time.LocalTime.of(21, 1), 8, 21))
    }
}

class WaterPlanTest {
    private val wake = java.time.LocalTime.of(6, 30)
    private fun at(h: Int, m: Int) = java.time.LocalDateTime.of(2026, 12, 4, h, m)

    @Test
    fun planMatchesTheDayPlan() {
        val slots = WaterPlan.slots(wake)
        assertEquals(1, slots.count { it.kind == SlotKind.WAKE })
        assertEquals(4, slots.count { it.kind == SlotKind.MORNING })
        assertEquals(4, slots.count { it.kind == SlotKind.AFTERNOON })
        assertEquals(2, slots.count { it.kind == SlotKind.EVENING })
        assertEquals(1, slots.count { it.kind == SlotKind.SIPS })
        assertEquals(3_100, WaterPlan.totalMl(wake))
        // Nothing after 8:30 pm, so no night-time trips
        assertTrue(slots.all { it.time <= java.time.LocalTime.of(20, 30) })
    }

    @Test
    fun nextSlotWalksThroughTheDay() {
        assertEquals(at(6, 40), WaterPlan.next(at(5, 0), wake).first)
        assertEquals(at(8, 0), WaterPlan.next(at(6, 40), wake).first)
        assertEquals(at(12, 30), WaterPlan.next(at(11, 5), wake).first)
        assertEquals(at(20, 30), WaterPlan.next(at(19, 0), wake).first)
        assertEquals(at(6, 40).plusDays(1), WaterPlan.next(at(20, 30), wake).first)
    }

    @Test
    fun wakeTimeMovesFirstSlot() {
        assertEquals(java.time.LocalTime.of(7, 10), WaterPlan.slots(java.time.LocalTime.of(7, 0)).first().time)
        assertEquals(java.time.LocalTime.of(6, 0), WaterPlan.wakeFromMinutes(360))
    }
}

class VoiceTemplateTest {
    @Test
    fun fillsEveryPlaceholder() {
        val text = VoiceTemplate.fill(
            "Hey {name}! It's {time}. Drink {amount} ({ml}) for your {reminder}.",
            name = "Karuna", amount = "a glass", ml = 250, time = "10:00 AM", reminder = "Morning glass",
        )
        assertEquals("Hey Karuna! It's 10:00 AM. Drink a glass (250 ml) for your Morning glass.", text)
    }

    @Test
    fun placeholdersIgnoreCaseAndSpacesAreTidied() {
        assertEquals("Hi Karuna, drink up", VoiceTemplate.fill("  Hi {NAME},   drink up ", "Karuna", "a glass", 250, "", ""))
    }

    @Test
    fun amountWordsMatchThePlan() {
        assertEquals("2 glasses", VoiceTemplate.amountWords(500))
        assertEquals("a glass", VoiceTemplate.amountWords(250))
        assertEquals("a few sips", VoiceTemplate.amountWords(100))
    }

    @Test
    fun samplesUseOnlyKnownTokens() {
        val known = VoiceTemplate.TOKENS.map { it.token }.toSet()
        val used = Regex("\\{[a-z]+\\}").findAll(VoiceTemplate.SAMPLE_REMINDER + VoiceTemplate.SAMPLE_NAG).map { it.value }.toSet()
        assertTrue(known.containsAll(used))
    }
}

class WaterProgressTest {
    private val wake = java.time.LocalTime.of(6, 30)
    private fun t(h: Int, m: Int) = java.time.LocalTime.of(h, m)

    @Test
    fun plannedFollowsTheDayPlan() {
        // Before the first slot nothing is planned; after the last slot the whole goal is.
        assertEquals(0, WaterProgress.plannedByNow(true, t(6, 0), wake, 8, 21, 3_100))
        assertEquals(3_100, WaterProgress.plannedByNow(true, t(21, 0), wake, 8, 21, 3_100))
        // At 10:00: wake 500 + 8:00 + 9:00 + 10:00 = 1,250 ml of the 3,100 ml plan
        assertEquals(1_250, WaterProgress.plannedByNow(true, t(10, 0), wake, 8, 21, 3_100))
    }

    @Test
    fun plannedScalesToTheUsersGoal() {
        // Same moment with a 2.5 L goal: 1,250 / 3,100 x 2,500 = 1,008 ml
        assertEquals(1_008, WaterProgress.plannedByNow(true, t(10, 0), wake, 8, 21, 2_500))
    }

    @Test
    fun intervalModeGrowsEvenly() {
        assertEquals(0, WaterProgress.plannedByNow(false, t(7, 0), wake, 8, 20, 2_400))
        assertEquals(1_200, WaterProgress.plannedByNow(false, t(14, 0), wake, 8, 20, 2_400))
        assertEquals(2_400, WaterProgress.plannedByNow(false, t(22, 0), wake, 8, 20, 2_400))
    }

    @Test
    fun statusText() {
        assertEquals("On track", WaterProgress.status(1_000, 1_050, 3_000, true))
        assertEquals("500 ml behind plan", WaterProgress.status(500, 1_000, 3_000, true))
        assertEquals("250 ml ahead of plan", WaterProgress.status(1_250, 1_000, 3_000, true))
        assertEquals("Goal reached!", WaterProgress.status(3_000, 2_000, 3_000, true))
        assertTrue(WaterProgress.isBehind(500, 1_000))
    }
}

class StepCounterMathTest {
    private val lifetime = 4_441_313L // a phone's lifetime counter, like the bug report
    private val t0 = 1_000_000_000_000L

    private fun count(r: StepCounterMath.Result) = (r as StepCounterMath.Result.Count).steps

    @Test
    fun normalWalkingCountsTheDifference() {
        // 120 steps in 60 seconds
        assertEquals(120L, count(StepCounterMath.delta(lifetime, lifetime + 120, false, t0, t0 + 60_000)))
    }

    @Test
    fun outOfOrderReadingIsIgnoredNotAddedAsLifetimeCount() {
        // The old code added the whole counter here (up to 40,000 each time).
        assertEquals(StepCounterMath.Result.Stale, StepCounterMath.delta(lifetime + 10, lifetime, false, t0, t0 + 1_000))
    }

    @Test
    fun restartNeverAddsTheRawCounter() {
        assertEquals(0L, count(StepCounterMath.delta(lifetime, lifetime + 500, rebooted = true, lastAtMs = t0, atMs = t0 + 600_000)))
        assertEquals(0L, count(StepCounterMath.delta(lifetime, 12, rebooted = true, lastAtMs = t0, atMs = t0 + 600_000)))
    }

    @Test
    fun firstReadingOnlySetsTheBaseline() {
        assertEquals(0L, count(StepCounterMath.delta(-1, lifetime, false, 0, t0)))
    }

    @Test
    fun impossibleJumpIsCappedToHumanPace() {
        // A 1-million-step jump in 10 seconds is capped at 10 s x 4 steps + 50
        assertEquals(90L, count(StepCounterMath.delta(lifetime, lifetime + 1_000_000, false, t0, t0 + 10_000)))
    }

    @Test
    fun rebootDetectionUsesBootTime() {
        assertTrue(StepCounterMath.isReboot(t0, t0 + 3_600_000))
        assertEquals(false, StepCounterMath.isReboot(t0, t0 + 20_000)) // clock jitter
        assertEquals(false, StepCounterMath.isReboot(0, t0)) // nothing saved yet
    }
}

class WorkoutMathTest {
    @Test
    fun timeIsTheDefaultAndCyclingHasNoStepTarget() {
        assertEquals(TargetType.TIME, WorkoutMath.targetTypesFor(WorkoutType.CYCLE).first())
        assertTrue(TargetType.STEPS !in WorkoutMath.targetTypesFor(WorkoutType.CYCLE))
        assertEquals(60, WorkoutMath.defaultTarget(WorkoutType.WALK, TargetType.TIME))
    }

    @Test
    fun progressByTimeStepsAndDistance() {
        assertEquals(0.5, WorkoutMath.progress(TargetType.TIME, 60, 1_800, 0, 0.0), 1e-9)
        assertEquals(0.25, WorkoutMath.progress(TargetType.STEPS, 6_000, 600, 1_500, 0.0), 1e-9)
        assertEquals(1.2, WorkoutMath.progress(TargetType.DISTANCE, 15_000, 3_000, 0, 18_000.0), 1e-9)
    }

    @Test
    fun milestonesFireOncePerQuarter() {
        assertEquals(25, WorkoutMath.milestoneCrossed(0.24, 0.26))
        assertEquals(null, WorkoutMath.milestoneCrossed(0.26, 0.30))
        assertEquals(100, WorkoutMath.milestoneCrossed(0.99, 1.0))
        assertEquals(null, WorkoutMath.milestoneCrossed(1.0, 1.4))
    }

    @Test
    fun timeToGo() {
        assertEquals(1_200L, WorkoutMath.secondsToGo(TargetType.TIME, 60, 2_400, 0, 0.0))
        // 3 km of 6 km in 30 min -> about 30 min to go
        assertEquals(1_800L, WorkoutMath.secondsToGo(TargetType.DISTANCE, 6_000, 1_800, 0, 3_000.0))
    }

    @Test
    fun gpsFilterDropsWobbleAndTeleports() {
        assertEquals(FixVerdict.ACCEPT, WorkoutMath.judgeFix(WorkoutType.WALK, 8f, 7.0, 5.0))
        assertEquals(FixVerdict.JITTER, WorkoutMath.judgeFix(WorkoutType.WALK, 8f, 2.0, 5.0))
        assertEquals(FixVerdict.REJECT, WorkoutMath.judgeFix(WorkoutType.WALK, 60f, 30.0, 5.0))
        assertEquals(FixVerdict.REJECT, WorkoutMath.judgeFix(WorkoutType.WALK, 8f, 200.0, 5.0))
        assertEquals(FixVerdict.ACCEPT, WorkoutMath.judgeFix(WorkoutType.CYCLE, 8f, 40.0, 5.0)) // 28.8 km/h
    }

    @Test
    fun haversineOneHundredthDegreeLatitude() {
        assertEquals(1_111.95, WorkoutMath.haversineM(12.97, 77.59, 12.98, 77.59), 0.5)
    }

    @Test
    fun caloriesForAnHourOfEach() {
        // 70 kg, 1 h, 5 km walk -> MET 3.5 -> 2.5 x 70 = 175
        assertEquals(175.0, WorkoutMath.activeKcal(WorkoutType.WALK, 70.0, 3_600, 5_000.0), 0.01)
        // 70 kg, 1 h, 18 km ride -> MET 6.8 -> 5.8 x 70 = 406
        assertEquals(406.0, WorkoutMath.activeKcal(WorkoutType.CYCLE, 70.0, 3_600, 18_000.0), 0.01)
    }

    @Test
    fun formatting() {
        assertEquals("1:02:09", WorkoutMath.clock(3_729))
        assertEquals("8:05", WorkoutMath.clock(485))
        assertEquals("10:00 /km", WorkoutMath.pace(3_000.0, 1_800))
        assertEquals("1 h", WorkoutMath.targetText(TargetType.TIME, 60))
        assertEquals("15.0 km", WorkoutMath.km(15_000.0))
    }
}

class LiveTrackingNeverDropsTest {
    @Test
    fun walkDistanceNeverDropsWhenGpsTakesOver() {
        val stride = 0.7
        // 150 steps = 105 m by stride; GPS has only 60 m while warming up
        val before = WorkoutMath.walkDistanceM(40.0, 140, stride)
        val after = WorkoutMath.walkDistanceM(60.0, 150, stride)
        assertTrue(after >= before)
        assertEquals(105.0, after, 1e-9)
        // later GPS is ahead and wins
        assertEquals(900.0, WorkoutMath.walkDistanceM(900.0, 1_100, stride), 1e-9)
    }

    @Test
    fun caloriesAddUpAndStandingStillAddsNothing() {
        assertEquals(0.0, WorkoutMath.kcalFor(WorkoutType.WALK, 70.0, 0.3, 60.0), 1e-9)
        assertEquals(0.0, WorkoutMath.kcalFor(WorkoutType.CYCLE, 70.0, 1.0, 60.0), 1e-9)
        // 1 hour at 5 km/h, added second by second = 175 kcal (same as the whole-session formula)
        var k = 0.0
        repeat(3_600) { k += WorkoutMath.kcalFor(WorkoutType.WALK, 70.0, 5.0, 1.0) }
        assertEquals(175.0, k, 0.01)
    }
}
