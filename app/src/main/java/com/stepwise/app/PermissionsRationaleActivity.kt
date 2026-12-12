package com.stepwise.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stepwise.app.ui.theme.StepWiseTheme

/** Shown by Health Connect when the user taps "Read privacy policy" for StepWise. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            StepWiseTheme {
                Surface(Modifier.fillMaxSize()) {
                    PrivacyPolicyContent(onClose = { finish() })
                }
            }
        }
    }
}

const val PRIVACY_POLICY_TEXT = """StepWise reads the following from Health Connect, only after you allow it:

• Steps – to show your daily steps, streaks, goals and charts.
• Distance – to show how far you walked.
• Active calories burned – to use your watch's calorie data instead of our estimate.
• Weight – to import weigh-ins from smart scales and other apps into your trend.

How your data is used
• Everything stays on this phone, in the app's private storage. Your name is only used to keep each person's logs separate on this phone and to greet you. StepWise has no server and sends nothing anywhere.
• Data is never sold, shared, used for advertising, or used for credit or insurance decisions.
• You can export your data as a CSV file, or delete all of it from Profile > Delete all data.
• You can withdraw Health Connect access at any time in Health Connect settings.

Calorie and goal numbers are estimates for general wellness, not medical advice. Talk to a doctor before starting a weight-loss plan, especially if you have a health condition."""

@androidx.compose.runtime.Composable
fun PrivacyPolicyContent(onClose: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text("Privacy policy", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Text(PRIVACY_POLICY_TEXT, style = MaterialTheme.typography.bodyMedium)
        if (onClose != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onClose) { Text("Close") }
        }
    }
}
