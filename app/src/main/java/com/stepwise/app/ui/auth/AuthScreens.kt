package com.stepwise.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.stepwise.app.data.account.AccountManager
import com.stepwise.app.data.account.UserAccount
import com.stepwise.app.security.AppLock
import com.stepwise.app.ui.components.ActivityRings
import com.stepwise.app.ui.components.RingColors
import com.stepwise.app.ui.components.RingSpec

/**
 * Sign-in: tap your name, or create an account with just your name. Accounts with the lock
 * turned on must pass fingerprint or pattern/PIN first.
 */
@Composable
fun LoginScreen(accounts: AccountManager) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val existing = accounts.accounts.value
    var creating by remember { mutableStateOf(existing.isEmpty()) }
    var name by remember { mutableStateOf("") }
    val lockAvailable = remember { AppLock.isAvailable(context) }
    var useLock by remember { mutableStateOf(lockAvailable) }
    var error by remember { mutableStateOf<String?>(null) }

    fun unlockThen(account: UserAccount) {
        if (account.lockEnabled && activity != null && AppLock.isAvailable(context)) {
            AppLock.authenticate(
                activity,
                title = "Unlock StepWise",
                subtitle = "Hi ${account.firstName}! Use your fingerprint or screen lock",
                onSuccess = { accounts.signIn(account.id) },
                onFailure = { error = it },
            )
        } else {
            accounts.signIn(account.id)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier
                .size(120.dp)
                .background(RingColors.Background, CircleShape)
                .padding(10.dp),
        ) {
            ActivityRings(
                rings = listOf(
                    RingSpec(0.8f, RingColors.StepsStart, RingColors.StepsEnd),
                    RingSpec(0.6f, RingColors.ActiveStart, RingColors.ActiveEnd),
                    RingSpec(0.45f, RingColors.WaterStart, RingColors.WaterEnd),
                ),
                modifier = Modifier.fillMaxSize(),
                ringWidth = 13.dp,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("StepWise", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Walk more, drink water, see your progress.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))

        if (!creating && existing.isNotEmpty()) {
            Text("Who's walking today?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            existing.forEach { account ->
                OutlinedCard(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable { error = null; unlockThen(account) },
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                account.name.take(1).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(account.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (account.lockEnabled) Icon(Icons.Filled.Lock, contentDescription = "Locked")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            TextButton(onClick = { creating = true; error = null }) { Text("Add a new person") }
        } else {
            Text("What's your name?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            Text(
                "Your name stays on this phone. Each person's steps, water, food and weight are kept separate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("Your name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            if (lockAvailable) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Lock with fingerprint or pattern", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Uses your phone's fingerprint, face, pattern or PIN",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = useLock, onCheckedChange = { useLock = it })
                }
            } else {
                Text(
                    "Set up a fingerprint or screen lock (pattern/PIN) in your phone's settings to lock StepWise.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    error = null
                    when {
                        accounts.findByName(name) != null -> error = "Someone called ${name.trim()} already uses StepWise on this phone. Pick a different name."
                        useLock && lockAvailable && activity != null -> AppLock.authenticate(
                            activity,
                            title = "Confirm it's you",
                            subtitle = "This is how you'll unlock StepWise",
                            onSuccess = { accounts.createAccount(name, lockEnabled = true) },
                            onFailure = { error = it },
                        )
                        else -> accounts.createAccount(name, lockEnabled = false)
                    }
                },
                enabled = AccountManager.isValidName(name),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Let's go") }
            if (existing.isNotEmpty()) {
                TextButton(onClick = { creating = false; error = null }) { Text("Back to the list of people") }
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

/** Shown when the app opens (or returns after a minute) for a user with the lock turned on. */
@Composable
fun LockScreen(user: UserAccount, onUnlocked: () -> Unit, onSwitchUser: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var error by remember { mutableStateOf<String?>(null) }
    val available = remember { AppLock.isAvailable(context) }

    fun prompt() {
        if (activity == null) return
        AppLock.authenticate(
            activity,
            title = "Unlock StepWise",
            subtitle = "Hi ${user.firstName}! Use your fingerprint or screen lock",
            onSuccess = onUnlocked,
            onFailure = { error = it },
        )
    }

    LaunchedEffect(Unit) { if (available) prompt() }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("StepWise is locked", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("Signed in as ${user.name}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        if (available) {
            Button(onClick = { error = null; prompt() }) { Text("Unlock") }
        } else {
            Text(
                "Your phone no longer has a fingerprint or screen lock, so StepWise can't stay locked.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onUnlocked) { Text("Continue") }
        }
        TextButton(onClick = onSwitchUser) { Text("Switch user") }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}
