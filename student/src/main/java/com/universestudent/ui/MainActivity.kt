package com.universestudent.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.universestudent.i18n.I18n
import com.universestudent.i18n.t

enum class Screen {
    /** Tabs */
    HOME, CALENDAR, STUDY, FOCUS, GRADES,
    /** Opened from a tab */
    TIMETABLE, SCHOOL_TASKS, SETTINGS, LANGUAGE,
}

private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Screen.HOME, "Today", Icons.Rounded.Home),
    Tab(Screen.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth),
    Tab(Screen.STUDY, "Learn", Icons.Rounded.School),
    Tab(Screen.FOCUS, "Focus", Icons.Rounded.Timer),
    Tab(Screen.GRADES, "Marks", Icons.Rounded.Grade),
)

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)
    private var requestedScreen by mutableStateOf<Screen?>(null)
    private var requestedAdd by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestedScreen = screenFrom(intent)
        if (intent?.getStringExtra(EXTRA_SCREEN) == "add") requestedAdd++
        setContent {
            StudentTheme {
                CompositionLocalProvider(LocalResumeTick provides resumeTick) {
                    AppRoot(requestedScreen, requestedAdd) { requestedScreen = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedScreen = screenFrom(intent)
        if (intent.getStringExtra(EXTRA_SCREEN) == "add") requestedAdd++
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    private fun screenFrom(i: Intent?): Screen? = when (i?.getStringExtra(EXTRA_SCREEN)) {
        "home" -> Screen.HOME
        "tasks" -> Screen.SCHOOL_TASKS
        "learn" -> Screen.STUDY
        "focus" -> Screen.FOCUS
        "calendar" -> Screen.CALENDAR
        "add" -> Screen.HOME
        else -> null
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppRoot(requested: Screen?, addTick: Int, consumed: () -> Unit) {
    // First launch: pick the language before anything else.
    var langChosen by remember { mutableStateOf(I18n.chosen) }
    if (!langChosen) {
        LanguageScreen(onBack = null) { langChosen = true }
        return
    }

    var tab by remember { mutableStateOf(Screen.HOME) }
    val stack = remember { mutableStateListOf<Screen>() }
    val shown = stack.lastOrNull() ?: tab

    fun go(s: Screen) {
        if (TABS.any { it.screen == s }) { stack.clear(); tab = s } else stack.add(s)
    }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else tab = Screen.HOME }

    var adding by remember { mutableStateOf<AddRequest?>(null) }
    LaunchedEffect(addTick) { if (addTick > 0) adding = AddRequest() }
    adding?.let { r -> AddTaskSheet(r) { adding = null } }

    LaunchedEffect(requested) {
        if (requested != null) { go(requested); consumed() }
    }
    BackHandler(enabled = stack.isNotEmpty() || tab != Screen.HOME) { back() }

    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background)) {
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) {
            CompositionLocalProvider(LocalAddTask provides { r: AddRequest -> adding = r }) {
            AnimatedContent(shown, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) }, label = "screen") { s ->
                when (s) {
                    Screen.HOME -> StudentHomeScreen(::go)
                    Screen.CALENDAR -> StudentCalendarScreen(back = null) { go(Screen.SCHOOL_TASKS) }
                    Screen.STUDY -> StudyScreen(back = null)
                    Screen.FOCUS -> FocusScreen()
                    Screen.GRADES -> GradesScreen(back = null)
                    Screen.TIMETABLE -> TimetableScreen(::back)
                    Screen.SCHOOL_TASKS -> SchoolTasksScreen(::back)
                    Screen.SETTINGS -> SettingsScreen(::back, ::go)
                    Screen.LANGUAGE -> LanguageScreen(::back) { back() }
                }
            }
            }
            // One tap to add homework or a test from the main screens.
            if (shown == Screen.HOME || shown == Screen.CALENDAR || shown == Screen.SCHOOL_TASKS) {
                ExtendedFloatingActionButton(
                    onClick = { adding = AddRequest() },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text(t("Add")) },
                    containerColor = STUDENT, contentColor = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
                )
            }
        }
        NavigationBar(containerColor = cs.surface) {
            TABS.forEach { item ->
                NavigationBarItem(
                    selected = stack.isEmpty() && tab == item.screen,
                    onClick = { go(item.screen) },
                    icon = { Icon(item.icon, null) },
                    label = { Text(t(item.label), maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = STUDENT.copy(alpha = 0.22f), selectedIconColor = STUDENT, selectedTextColor = STUDENT),
                )
            }
        }
    }
}
