@file:OptIn(ExperimentalMaterial3Api::class)

package com.stepwise.app.ui.trends

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stepwise.app.ui.components.BarChart
import com.stepwise.app.ui.components.ScreenScaffold
import com.stepwise.app.ui.components.SectionCard
import com.stepwise.app.ui.components.WeightChart

@Composable
fun TrendsScreen(vm: TrendsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()

    ScreenScaffold(title = "Trends") { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TrendMetric.entries.forEach { m ->
                        FilterChip(
                            selected = state.metric == m,
                            onClick = { vm.setMetric(m) },
                            label = { Text(m.label) },
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrendRange.entries.forEach { r ->
                        FilterChip(
                            selected = state.range == r,
                            onClick = { vm.setRange(r) },
                            label = { Text(r.label) },
                        )
                    }
                }
            }
            item {
                SectionCard {
                    Text(state.headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    if (state.metric == TrendMetric.WEIGHT) {
                        if (state.weightRaw.isEmpty() && state.weightTrend.isEmpty()) {
                            Text("Log your weight from the Today tab to see a trend here.")
                        } else {
                            WeightChart(
                                raw = state.weightRaw,
                                trend = state.weightTrend,
                                dayCount = state.range.days,
                                goal = state.weightGoal,
                            )
                        }
                    } else {
                        BarChart(
                            values = state.values,
                            labels = state.labels,
                            goal = state.goal,
                            overlay = state.overlay,
                            dimBelowGoal = state.dimBelowGoal,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.legend,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionCard(title = "Insights") {
                    state.insights.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
