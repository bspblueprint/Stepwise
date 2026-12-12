package com.stepwise.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.stepwise.app.MainActivity
import com.stepwise.app.data.WidgetSnapshot
import com.stepwise.app.di.AppEntryPoint
import com.stepwise.app.domain.Units
import com.stepwise.app.domain.VoiceTemplate
import com.stepwise.app.domain.WaterProgress
import com.stepwise.app.reminder.WaterReminderController
import dagger.hilt.android.EntryPointAccessors

/*
 * All widgets collect a live data flow while they're on screen (instead of a one-time
 * snapshot), so logging water anywhere redraws them straight away.
 */

private val Black = Color(0xFF000000)
private val White = ColorProvider(Color.White)
private val Grey = ColorProvider(Color(0xFF9E9EA3))
private val StepsColor = ColorProvider(Color(0xFFFF5C9A))
private val ActiveColor = ColorProvider(Color(0xFFC6FF3C))
private val WaterColor = ColorProvider(Color(0xFF5CF0FF))
private val Blue = ColorProvider(Color(0xFF00A8E8))

private fun ringsBitmap(s: WidgetSnapshot) = WidgetBitmaps.activityRings(
    listOf(
        Triple(WidgetBitmaps.ratio(s.steps, s.stepGoal, cap = false), WidgetBitmaps.STEPS.first, WidgetBitmaps.STEPS.second),
        Triple(WidgetBitmaps.ratio(s.activeKcal, s.activeKcalGoal, cap = false), WidgetBitmaps.ACTIVE.first, WidgetBitmaps.ACTIVE.second),
        Triple(WidgetBitmaps.ratio(s.waterMl, s.waterGoalMl, cap = false), WidgetBitmaps.WATER.first, WidgetBitmaps.WATER.second),
    )
)

// ---------------------------------------------------------------------------------------
// 1. "StepWise today": rings + steps, active kcal, water, +250 ml (3x2)
// ---------------------------------------------------------------------------------------

class StepWiseWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = repository(context)
        val initial = repo.widgetSnapshot()
        val live = repo.widgetSnapshotFlow()
        provideContent {
            val s by live.collectAsState(initial)
            val rings = remember(s.steps, s.stepGoal, s.activeKcal, s.activeKcalGoal, s.waterMl, s.waterGoalMl) { ringsBitmap(s) }
            GlanceTheme {
                Row(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(Black)
                        .cornerRadius(20.dp)
                        .padding(12.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(rings),
                        contentDescription = "Steps, active calories and water rings",
                        modifier = GlanceModifier.size(104.dp),
                    )
                    Spacer(GlanceModifier.width(12.dp))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Metric("STEPS", Units.steps(s.steps), "/${Units.steps(s.stepGoal)}", StepsColor)
                        Metric("ACTIVE", "${s.activeKcal}", "/${s.activeKcalGoal} kcal", ActiveColor)
                        Metric("WATER", Units.water(s.waterMl, s.metric), "/${Units.water(s.waterGoalMl, s.metric)}", WaterColor)
                        Button(
                            text = "+250 ml",
                            onClick = addWater(250),
                            modifier = GlanceModifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(backgroundColor = Blue, contentColor = White),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun repository(context: Context) =
            EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java).repository()

        /** Redraws every StepWise widget on the home screen. */
        suspend fun refresh(context: Context) {
            listOf(WaterWidget(), StepWiseWidget(), StepsRingWidget()).forEach { widget ->
                try {
                    widget.updateAll(context)
                } catch (e: Exception) {
                    // No widgets of this type placed, or Glance is busy; the next update catches up.
                }
            }
        }

        /** Redraws the widget that was just tapped first, then all the others. */
        suspend fun refreshTappedFirst(context: Context, tapped: GlanceId) {
            val manager = GlanceAppWidgetManager(context)
            val owner: GlanceAppWidget? = listOf(WaterWidget(), StepWiseWidget(), StepsRingWidget()).firstOrNull { widget ->
                runCatching { manager.getGlanceIds(widget.javaClass).contains(tapped) }.getOrDefault(false)
            }
            if (owner != null) runCatching { owner.update(context, tapped) }
            refresh(context)
        }
    }
}

class StepWiseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StepWiseWidget()
}

// ---------------------------------------------------------------------------------------
// 2. "Steps ring": a progress ring with the step count in the middle (2x2)
// ---------------------------------------------------------------------------------------

class StepsRingWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = StepWiseWidget.repository(context)
        val initial = repo.widgetSnapshot()
        val live = repo.widgetSnapshotFlow()
        provideContent {
            val s by live.collectAsState(initial)
            val ring = remember(s.steps, s.stepGoal) {
                WidgetBitmaps.activityRings(
                    listOf(Triple(WidgetBitmaps.ratio(s.steps, s.stepGoal, cap = false), WidgetBitmaps.STEPS.first, WidgetBitmaps.STEPS.second)),
                    ringFraction = 0.11f,
                )
            }
            GlanceTheme {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(Black)
                        .cornerRadius(20.dp)
                        .padding(8.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(ring),
                        contentDescription = "${s.steps} of ${s.stepGoal} steps",
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "STEPS", style = TextStyle(color = StepsColor, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                        Text(text = Units.steps(s.steps), style = TextStyle(color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                        Text(
                            text = if (s.steps >= s.stepGoal) "Goal done!" else "/${Units.steps(s.stepGoal)}",
                            style = TextStyle(color = StepsColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }
        }
    }
}

class StepsRingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StepsRingWidget()
}

// ---------------------------------------------------------------------------------------
// 3. "Water": Droppy scenes, the shaking glass, the planned-vs-drunk bar, +250 ml
// ---------------------------------------------------------------------------------------

class WaterWidget : GlanceAppWidget() {

    /** Re-lays out for the widget's exact size, so the animation always fits. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = StepWiseWidget.repository(context)
        val initial = repo.widgetSnapshot()
        val live = repo.widgetSnapshotFlow()
        provideContent {
            val s by live.collectAsState(initial)
            GlanceTheme { WaterContent(s) }
        }
    }
}

@Composable
private fun WaterContent(s: WidgetSnapshot) {
    val context = LocalContext.current
    val size = LocalSize.current
    val scene = s.waterScene
    val card = GlanceModifier
        .fillMaxSize()
        .background(Black)
        .cornerRadius(20.dp)
        .padding(10.dp)
        .clickable(actionStartActivity<MainActivity>())

    if (scene != null) {
        val animation = remember(scene) { DroppyFrames.flipper(context, scene) }
        if (size.height >= 190.dp) {
            Column(modifier = card, horizontalAlignment = Alignment.CenterHorizontally) {
                AndroidRemoteViews(remoteViews = animation, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
                SceneText(scene, s, showLine = true)
                Spacer(GlanceModifier.height(6.dp))
                SceneButtons(scene)
            }
        } else {
            Row(modifier = card, verticalAlignment = Alignment.CenterVertically) {
                AndroidRemoteViews(remoteViews = animation, modifier = GlanceModifier.fillMaxHeight().width(size.width * 0.46f))
                Spacer(GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    SceneText(scene, s, showLine = size.height >= 130.dp)
                    Spacer(GlanceModifier.height(6.dp))
                    SceneButtons(scene)
                }
            }
        }
        return
    }

    // Calm state: glass (shaking right after a tap), amounts, planned-vs-drunk bar, buttons.
    val goal = s.waterGoalMl.coerceAtLeast(1)
    val shakeFrom = s.shakeFromMl
    val shake = remember(shakeFrom, s.waterMl) {
        shakeFrom?.let {
            DroppyFrames.flipper(
                context,
                DroppyFrames.glassShake(it / goal.toFloat(), s.waterMl / goal.toFloat(), (s.waterMl - it).coerceAtLeast(0)),
            )
        }
    }
    val glass = remember(s.waterMl, goal) { WidgetBitmaps.glass(context, WidgetBitmaps.ratio(s.waterMl, goal)) }
    val bar = remember(s.waterMl, s.plannedByNowMl, goal) { WidgetBitmaps.waterBar(s.waterMl, s.plannedByNowMl, goal) }
    val behind = WaterProgress.isBehind(s.waterMl, s.plannedByNowMl)
    val compact = size.height < 130.dp

    Row(modifier = card, verticalAlignment = Alignment.CenterVertically) {
        // Glass column: fixed width so the text column always lines up.
        Box(modifier = GlanceModifier.width(60.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            if (shake != null) {
                AndroidRemoteViews(remoteViews = shake, modifier = GlanceModifier.fillMaxSize())
            } else {
                Image(
                    provider = ImageProvider(glass),
                    contentDescription = "Water ${s.waterMl} of $goal ml",
                    modifier = GlanceModifier.size(width = 54.dp, height = 70.dp),
                )
            }
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(
            modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "WATER", style = TextStyle(color = WaterColor, fontSize = 10.sp, fontWeight = FontWeight.Bold))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(text = Units.water(s.waterMl, s.metric), style = TextStyle(color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(text = " / ${Units.water(goal, s.metric)}", style = TextStyle(color = WaterColor, fontSize = 12.sp), maxLines = 1)
            }
            Spacer(GlanceModifier.height(5.dp))
            Image(
                provider = ImageProvider(bar),
                contentDescription = "Drunk ${s.waterMl} ml, planned by now ${s.plannedByNowMl} ml, goal $goal ml",
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(8.dp),
            )
            Spacer(GlanceModifier.height(4.dp))
            if (!compact) {
                Text(
                    text = "Drunk ${Units.water(s.waterMl, s.metric)} \u00B7 Planned ${Units.water(s.plannedByNowMl, s.metric)}",
                    style = TextStyle(color = Grey, fontSize = 10.sp),
                    maxLines = 1,
                )
            }
            Text(
                text = WaterProgress.status(s.waterMl, s.plannedByNowMl, goal, s.metric),
                style = TextStyle(color = if (behind) StepsColor else ActiveColor, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(6.dp))
            // One wide button that always fits on one line.
            Button(
                text = "+250 ml",
                onClick = addWater(250),
                modifier = GlanceModifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(backgroundColor = Blue, contentColor = White),
                maxLines = 1,
            )
        }
    }
}

/** Title and one line for a scene. Ask scenes always use the same yes/no question. */
@Composable
private fun SceneText(scene: DroppyFrames.Scene, s: WidgetSnapshot, showLine: Boolean) {
    when (scene.kind) {
        DroppyFrames.Kind.ASK -> {
            Headline("Did you drink ${VoiceTemplate.amountWords(s.pendingWaterMl)}?", WaterColor)
            if (showLine) Body("${s.pendingWaterLabel.ifBlank { "Water time" }} · ${scene.line}")
        }
        DroppyFrames.Kind.SKIPPED -> {
            Headline(scene.title, StepsColor)
            if (showLine) Body(scene.line)
        }
        DroppyFrames.Kind.CELEBRATE -> {
            Headline(scene.title, ActiveColor)
            if (showLine) Body("${Units.water(s.waterMl, s.metric)} of ${Units.water(s.waterGoalMl, s.metric)} today")
        }
    }
}

@Composable
private fun SceneButtons(scene: DroppyFrames.Scene) {
    val blue = ButtonDefaults.buttonColors(backgroundColor = Blue, contentColor = White)
    val grey = ButtonDefaults.buttonColors(backgroundColor = ColorProvider(Color(0xFF3A3A3C)), contentColor = White)
    when (scene.kind) {
        DroppyFrames.Kind.ASK -> Row(modifier = GlanceModifier.fillMaxWidth()) {
            Button(text = "Drank ✓", onClick = actionRunCallback<DrankAction>(), modifier = GlanceModifier.defaultWeight(), colors = blue)
            Spacer(GlanceModifier.width(6.dp))
            Button(text = "Skip", onClick = actionRunCallback<SkipAction>(), modifier = GlanceModifier.defaultWeight(), colors = grey)
        }
        DroppyFrames.Kind.SKIPPED -> Button(
            text = "Drink now +250 ml",
            onClick = addWater(250),
            modifier = GlanceModifier.fillMaxWidth(),
            colors = blue,
            maxLines = 1,
        )
        DroppyFrames.Kind.CELEBRATE -> Unit
    }
}

@Composable
private fun Headline(text: String, color: ColorProvider) {
    Text(text = text, style = TextStyle(color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 2)
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = TextStyle(color = White, fontSize = 12.sp), maxLines = 2)
}

@Composable
private fun Small(text: String) {
    Text(text = text, style = TextStyle(color = Grey, fontSize = 10.sp), maxLines = 1)
}

@Composable
private fun Metric(label: String, value: String, target: String, color: ColorProvider) {
    Column(modifier = GlanceModifier.padding(bottom = 4.dp)) {
        Text(text = label, style = TextStyle(color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = value, style = TextStyle(color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold))
            Text(text = target, style = TextStyle(color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
    }
}

class WaterWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WaterWidget()
}

// ---------------------------------------------------------------------------------------
// Actions: log water, then redraw the tapped widget first and the rest after.
// ---------------------------------------------------------------------------------------

private fun addWater(ml: Int) = actionRunCallback<AddWaterAction>(actionParametersOf(AddWaterAction.ML_KEY to ml))

class AddWaterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val ml = parameters[ML_KEY] ?: 250
        StepWiseWidget.repository(context).logWater(ml)
        StepWiseWidget.refreshTappedFirst(context, glanceId)
    }

    companion object {
        val ML_KEY = ActionParameters.Key<Int>("ml")
    }
}

class DrankAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WaterReminderController.drank(context)
        StepWiseWidget.refreshTappedFirst(context, glanceId)
    }
}

class SkipAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WaterReminderController.skip(context)
        StepWiseWidget.refreshTappedFirst(context, glanceId)
    }
}
