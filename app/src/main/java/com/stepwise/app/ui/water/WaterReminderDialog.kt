package com.stepwise.app.ui.water

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

/**
 * Pop-up shown when the user opens StepWise from a water reminder: a thirsty, panting
 * Droppy begs for water, then jumps for joy when a glass is logged.
 */
@Composable
fun WaterReminderDialog(onDrink: () -> Unit, onSkip: () -> Unit, onDismiss: () -> Unit) {
    var drank by remember { mutableStateOf(false) }
    var jumpKey by remember { mutableIntStateOf(0) }
    val seed = remember { (System.currentTimeMillis() / 1000).toInt() }

    LaunchedEffect(drank) {
        if (drank) {
            delay(1_600)
            onDismiss()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1B2E)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val mood = if (drank) DroppyMood.CELEBRATING else DroppyMood.THIRSTY
                Droppy(mood = mood, jumpKey = jumpKey, modifier = Modifier.size(170.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    if (drank) "Glug glug, thank you!" else "Did you drink your water?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    DroppyLines.line(mood, seed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFB8DDF5),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                if (!drank) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = onSkip) { Text("Skip", color = Color(0xFFB8DDF5)) }
                        Button(
                            onClick = {
                                onDrink()
                                drank = true
                                jumpKey++
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00A8E8)),
                        ) { Text("Drank it ✓ glug!") }
                    }
                }
            }
        }
    }
}
