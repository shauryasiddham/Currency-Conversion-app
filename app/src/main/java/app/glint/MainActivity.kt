package app.glint

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.glint.ui.common.CrashSheet
import app.glint.ui.common.LocalContainer
import app.glint.ui.common.UpdateSheet
import app.glint.ui.history.HistoryScreen
import app.glint.ui.model.ModelSetupScreen
import app.glint.ui.onboarding.OnboardingScreen
import app.glint.ui.result.ResultScreen
import app.glint.ui.scan.ScanScreen
import app.glint.ui.settings.SettingsScreen
import app.glint.ui.theme.GlintTheme
import kotlinx.coroutines.launch

sealed interface Route {
    data object Scan : Route
    data class Result(val id: Long) : Route
    data object History : Route
    data object Settings : Route
    data object Model : Route
    data object Onboarding : Route
}

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_SHOW_UPDATE = "show_update" }

    private var showUpdate by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        showUpdate = intent.getBooleanExtra(EXTRA_SHOW_UPDATE, false)
        val container = (application as GlintApp).container
        setContent {
            GlintTheme {
                CompositionLocalProvider(LocalContainer provides container) { GlintRoot(container, showUpdate) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SHOW_UPDATE, false)) showUpdate = true
    }
}

@Composable
private fun GlintRoot(c: AppContainer, showUpdate: Boolean) {
    val settings by c.settings.settings.collectAsState(initial = null)
    val s = settings ?: return // DataStore loads in a few ms; the splash covers it
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Route>().apply { if (!s.onboarded) add(Route.Onboarding) } }
    val top = stack.lastOrNull() ?: Route.Scan

    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    // Check for a new version on launch (at most every 6 hours), or when the notification was tapped.
    LaunchedEffect(showUpdate) {
        val now = System.currentTimeMillis()
        if (showUpdate || (s.autoUpdate && now - c.settings.lastUpdateCheck() > 6 * 3_600_000L)) {
            c.settings.markUpdateCheck(now)
            val info = c.updater.check()
            if (info != null && !showUpdate && info.versionCode <= c.settings.skippedVersion()) c.updater.dismiss()
        }
    }

    BackHandler(enabled = stack.isNotEmpty() && top != Route.Onboarding) { pop() }

    Box(Modifier.fillMaxSize()) {
        // The scanner stays alive underneath so returning to it is instant; it sleeps the camera while covered.
        if (top != Route.Onboarding) {
            ScanScreen(
                active = top == Route.Scan,
                settings = s,
                onOpenResult = { push(Route.Result(it)) },
                onOpenHistory = { push(Route.History) },
                onOpenSettings = { push(Route.Settings) },
            )
        }
        AnimatedContent(
            targetState = top,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.97f)) togetherWith
                    (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 1.02f))
            },
            label = "nav",
        ) { route ->
            when (route) {
                Route.Scan -> Box(Modifier.fillMaxSize())
                Route.Onboarding -> OnboardingScreen(
                    onStart = { scope.launch { c.settings.setOnboarded() }; stack.clear() },
                    onSetupAi = { scope.launch { c.settings.setOnboarded() }; stack.clear(); push(Route.Model) },
                )
                is Route.Result -> ResultScreen(route.id, s, onBack = ::pop, onSetupModel = { push(Route.Model) })
                Route.History -> HistoryScreen(onBack = ::pop, onOpen = { push(Route.Result(it)) })
                Route.Settings -> SettingsScreen(s, onBack = ::pop, onManageModel = { push(Route.Model) })
                Route.Model -> ModelSetupScreen(s, onBack = ::pop, onReady = ::pop)
            }
        }
        UpdateSheet()
        CrashSheet()
    }
}
