package com.stepwise.app.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.db.DailySummaryEntity
import com.stepwise.app.data.db.DayTotal
import com.stepwise.app.data.db.UserProfileEntity
import com.stepwise.app.data.db.WeightEntryEntity
import com.stepwise.app.data.mergeDay
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.CalorieEngine
import com.stepwise.app.domain.DayView
import com.stepwise.app.domain.GoalEngine
import com.stepwise.app.domain.Units
import com.stepwise.app.domain.WeightPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

enum class TrendRange(val days: Int, val label: String) {
    WEEK(7, "Week"),
    MONTH(30, "Month"),
    QUARTER(90, "3 months"),
}

enum class TrendMetric(val label: String) {
    STEPS("Steps"),
    CALORIES("Calories"),
    WEIGHT("Weight"),
    WATER("Water"),
}

data class TrendsUiState(
    val range: TrendRange = TrendRange.WEEK,
    val metric: TrendMetric = TrendMetric.STEPS,
    val values: List<Float> = emptyList(),
    val labels: List<String> = emptyList(),
    val overlay: List<Float?> = emptyList(),
    val goal: Float? = null,
    val dimBelowGoal: Boolean = false,
    val weightRaw: List<Pair<Int, Double>> = emptyList(),
    val weightTrend: List<Pair<Int, Double>> = emptyList(),
    val weightGoal: Double? = null,
    val headline: String = "",
    val legend: String = "",
    val insights: List<String> = emptyList(),
)

private data class Inputs(
    val rows: List<DailySummaryEntity>,
    val food: List<DayTotal>,
    val water: List<DayTotal>,
    val weights: List<WeightEntryEntity>,
    val profile: UserProfileEntity?,
    val settings: AppSettings,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TrendsViewModel @Inject constructor(
    private val repository: StepWiseRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val range = MutableStateFlow(TrendRange.WEEK)
    private val metric = MutableStateFlow(TrendMetric.STEPS)

    val state: StateFlow<TrendsUiState> = combine(range, metric) { r, m -> r to m }
        .flatMapLatest { (r, m) ->
            val to = repository.today()
            val from = to - r.days + 1
            val profileAndSettings = combine(repository.profile, settingsRepository.settings) { p, s -> p to s }
            combine(
                repository.observeRange(from, to),
                repository.observeFoodTotals(from, to),
                repository.observeWaterTotals(from, to),
                repository.weights,
                profileAndSettings,
            ) { rows, food, water, weights, ps ->
                build(r, m, from, to, Inputs(rows, food, water, weights, ps.first, ps.second))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrendsUiState())

    fun setRange(value: TrendRange) {
        range.value = value
    }

    fun setMetric(value: TrendMetric) {
        metric.value = value
    }

    private fun build(r: TrendRange, m: TrendMetric, from: Long, to: Long, input: Inputs): TrendsUiState {
        val s = input.settings
        val p = input.profile
        val weightKg = input.weights.lastOrNull()?.weightKg ?: p?.startWeightKg ?: 70.0
        val stride = p?.let { CalorieEngine.strideMeters(it.heightCm, it.sex, it.strideCmOverride) } ?: 0.72
        val rowsByDay = input.rows.associateBy { it.epochDay }
        val food = input.food.associate { it.epochDay to it.total }
        val water = input.water.associate { it.epochDay to it.total }
        val days = (from..to).toList()
        val views: List<DayView> = days.map { d ->
            mergeDay(rowsByDay[d], d, s.stepGoal, stride, weightKg, food[d], water[d] ?: 0)
        }
        val labels = labelsFor(r, days)
        val base = TrendsUiState(range = r, metric = m, labels = labels)

        return when (m) {
            TrendMetric.STEPS -> {
                val withData = views.filter { rowsByDay.containsKey(it.epochDay) }
                val avg = if (withData.isEmpty()) 0 else withData.map { it.steps }.average().roundToInt()
                val hit = withData.count { it.stepGoal > 0 && it.steps >= it.stepGoal }
                val best = withData.maxByOrNull { it.steps }
                val insights = mutableListOf("Goal hit on $hit of ${withData.size} tracked days")
                if (best != null && best.steps > 0) {
                    insights += "Best day: ${dayName(best.epochDay)}, ${Units.steps(best.steps)} steps"
                }
                if (r != TrendRange.WEEK) bestWeekday(withData)?.let { insights += it }
                base.copy(
                    values = views.map { it.steps.toFloat() },
                    goal = views.last().stepGoal.toFloat(),
                    dimBelowGoal = true,
                    headline = "${Units.steps(avg)} steps a day on average",
                    legend = "Bars: steps · dashed line: today's goal · faded bars missed the goal",
                    insights = insights,
                )
            }

            TrendMetric.CALORIES -> {
                val age = p?.let { LocalDate.now().year - it.birthYear } ?: 35
                val baseline = p?.let {
                    (1.2 * CalorieEngine.bmr(weightKg, it.heightCm, age, it.sex)).roundToInt()
                } ?: 0
                val burns = views.map { v -> if (rowsByDay.containsKey(v.epochDay)) baseline + v.activeKcal.toFloat() else 0f }
                val logged = views.filter { it.intakeKcal != null }
                val deficits = logged.mapNotNull { CalorieEngine.dayDeficit(baseline, it.activeKcal, it.intakeKcal) }
                val avgDeficit = if (deficits.isEmpty()) null else deficits.average().roundToInt()
                val total = deficits.sum()
                base.copy(
                    values = burns,
                    overlay = views.map { it.intakeKcal?.toFloat() },
                    headline = avgDeficit?.let { "Average deficit: $it kcal a day" } ?: "Log food to see your deficit",
                    legend = "Bars: estimated total burn · dots: calories eaten",
                    insights = listOf(
                        "Food logged on ${logged.size} of ${views.size} days",
                        "Estimated total deficit: ${"%,d".format(total)} kcal (about ${
                            Units.weight(total / CalorieEngine.KCAL_PER_KG, s.metric)
                        })",
                    ),
                )
            }

            TrendMetric.WEIGHT -> {
                val all = input.weights.map { WeightPoint(it.epochDay, it.weightKg) }
                val trend = GoalEngine.movingAverage(all).filter { it.epochDay in from..to }
                val raw = all.filter { it.epochDay in from..to }
                val change = if (trend.size >= 2) trend.last().kg - trend.first().kg else null
                val toUnit = { kg: Double -> Units.fromKg(kg, s.metric) }
                base.copy(
                    weightRaw = raw.map { (it.epochDay - from).toInt() to toUnit(it.kg) },
                    weightTrend = trend.map { (it.epochDay - from).toInt() to toUnit(it.kg) },
                    weightGoal = p?.goalWeightKg?.let(toUnit),
                    headline = trend.lastOrNull()?.let { "7-day average: ${Units.weight(it.kg, s.metric)}" }
                        ?: raw.lastOrNull()?.let { "Latest: ${Units.weight(it.kg, s.metric)}" }
                        ?: "No weigh-ins in this period",
                    legend = "Dots: weigh-ins · line: 7-day average · dashed line: goal",
                    insights = listOfNotNull(
                        "Weigh-ins in this period: ${raw.size}",
                        change?.let { "Trend change: ${Units.signedWeight(it, s.metric)}" },
                        if (raw.size in 1..2) "The trend line needs at least 3 weigh-ins in 7 days" else null,
                    ),
                )
            }

            TrendMetric.WATER -> {
                val withWater = views.filter { it.waterMl > 0 }
                val avg = if (withWater.isEmpty()) 0 else withWater.map { it.waterMl }.average().roundToInt()
                val met = views.count { it.waterMl >= s.waterGoalMl }
                base.copy(
                    values = views.map { it.waterMl.toFloat() },
                    goal = s.waterGoalMl.toFloat(),
                    dimBelowGoal = true,
                    headline = "${Units.water(avg, s.metric)} a day on logged days",
                    legend = "Bars: water · dashed line: goal",
                    insights = listOf("Water goal met on $met of ${views.size} days"),
                )
            }
        }
    }

    private fun labelsFor(r: TrendRange, days: List<Long>): List<String> = when (r) {
        TrendRange.WEEK -> days.map {
            LocalDate.ofEpochDay(it).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }
        else -> {
            val fmt = DateTimeFormatter.ofPattern("d MMM")
            val mid = days.size / 2
            days.mapIndexed { i, d ->
                if (i == 0 || i == mid || i == days.lastIndex) LocalDate.ofEpochDay(d).format(fmt) else ""
            }
        }
    }

    private fun dayName(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("EEE d MMM"))

    private fun bestWeekday(views: List<DayView>): String? {
        val byWeekday = views.groupBy { LocalDate.ofEpochDay(it.epochDay).dayOfWeek }
        val best: Map.Entry<DayOfWeek, List<DayView>> =
            byWeekday.maxByOrNull { entry -> entry.value.map { it.steps }.average() } ?: return null
        val avg = best.value.map { it.steps }.average().roundToInt()
        if (avg <= 0) return null
        val name = best.key.getDisplayName(TextStyle.FULL, Locale.getDefault())
        return "Most active weekday: $name (${Units.steps(avg)} on average)"
    }
}
