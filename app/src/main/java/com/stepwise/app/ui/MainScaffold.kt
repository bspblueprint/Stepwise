package com.stepwise.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.stepwise.app.ui.dashboard.DashboardScreen
import com.stepwise.app.ui.profile.ProfileScreen
import com.stepwise.app.ui.reminders.RemindersScreen
import com.stepwise.app.ui.rewards.RewardsScreen
import com.stepwise.app.ui.trends.TrendsScreen
import com.stepwise.app.ui.workout.WorkoutScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("today", "Today", Icons.Filled.Home),
    Tab("workout", "Workout", Icons.Filled.PlayArrow),
    Tab("trends", "Trends", Icons.Filled.DateRange),
    Tab("rewards", "Rewards", Icons.Filled.Star),
    Tab("profile", "Profile", Icons.Filled.Person),
)

@Composable
fun MainScaffold(openWorkout: Boolean = false, onWorkoutOpened: () -> Unit = {}) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    fun goTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Tapping the live workout notification opens the Workout tab.
    LaunchedEffect(openWorkout) {
        if (openWorkout) {
            goTo("workout")
            onWorkoutOpened()
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = { goTo(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "today",
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        ) {
            val openReminders = { navController.navigate("reminders") { launchSingleTop = true } }
            composable("today") { DashboardScreen(onOpenReminders = openReminders, onOpenWorkout = { goTo("workout") }) }
            composable("workout") { WorkoutScreen() }
            composable("trends") { TrendsScreen() }
            composable("rewards") { RewardsScreen(onOpenReminders = openReminders) }
            composable("profile") { ProfileScreen(onOpenReminders = openReminders) }
            composable("reminders") { RemindersScreen(onBack = { navController.popBackStack() }) }
        }
    }
}
