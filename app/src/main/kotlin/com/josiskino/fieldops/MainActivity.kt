package com.josiskino.fieldops

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.josiskino.fieldops.domain.Language
import com.josiskino.fieldops.presentation.FieldOpsScreen
import com.josiskino.fieldops.presentation.FieldOpsViewModel
import com.josiskino.fieldops.sync.ConnectivityMonitor
import com.josiskino.fieldops.sync.EXTRA_ACCEPT
import com.josiskino.fieldops.sync.EXTRA_MAP_INTERVENTION
import com.josiskino.fieldops.sync.EXTRA_NOTIFICATION_ID
import com.josiskino.fieldops.sync.EXTRA_OPEN_INTERVENTION
import com.josiskino.fieldops.sync.EXTRA_OPEN_PANE
import com.josiskino.fieldops.sync.EXTRA_ROUTE_INTERVENTION
import com.josiskino.fieldops.sync.EXTRA_TECHNICIAN
import com.josiskino.fieldops.sync.FieldOpsNotifications
import com.josiskino.fieldops.sync.enqueueAcceptance
import com.josiskino.fieldops.sync.isDemoMissionId
import com.josiskino.fieldops.sync.PushRegistrationWorker
import com.josiskino.fieldops.sync.SyncScheduler
import com.josiskino.fieldops.widget.FieldOpsWidgets
import java.util.Locale
import android.content.ContextWrapper
import android.content.res.Resources
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

class MainActivity : ComponentActivity() {
    private var notificationMapIntent by mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationAction(intent)
        notificationMapIntent = intent
    }

    /** Closes the alert that launched the activity and queues an acceptance when asked. */
    private fun handleNotificationAction(intent: Intent?) {
        intent ?: return
        val notification = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        if (notification != 0) FieldOpsNotifications(this).cancel(notification)
        val id = intent.getStringExtra(EXTRA_OPEN_INTERVENTION)?.takeIf(String::isDemoMissionId)
        val owner = intent.getStringExtra(EXTRA_TECHNICIAN)
        if (id != null && owner != null && intent.getBooleanExtra(EXTRA_ACCEPT, false)) {
            enqueueAcceptance(this, id, owner)
            // Only accept once if the activity is recreated with the same intent.
            intent.removeExtra(EXTRA_ACCEPT)
        }
    }

    private val model: FieldOpsViewModel by viewModels {
        viewModelFactory {
            initializer {
                val dependencies = GlobalContext.get()
                FieldOpsViewModel(
                    dependencies.get(),
                    dependencies.get(),
                    dependencies.get(),
                    dependencies.get<ConnectivityMonitor>().connected,
                    dependencies.get<SyncScheduler>()::request,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleNotificationAction(intent)
        notificationMapIntent = intent
        if (BuildConfig.SYNC_SERVER_URL.isNotBlank()) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    model.online.collectLatest { online ->
                        if (online) model.observeRemoteChanges()
                    }
                }
            }
        }
        val syncProgress = GlobalContext.get().get<SyncScheduler>().progress
        setContent {
            val progress by syncProgress.collectAsStateWithLifecycle(null)
            val state by model.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.technicianId, state.loading) {
                if (!state.loading) PushRegistrationWorker.schedule(this@MainActivity)
            }
            LaunchedEffect(state.interventions, state.technicianId) {
                if (!state.loading) FieldOpsWidgets.updateAll(this@MainActivity)
            }
            val online by model.online.collectAsStateWithLifecycle()
            val error by model.error.collectAsStateWithLifecycle()
            WithWorkspaceLocale(state.language) {
                MaterialTheme(
                    colorScheme = if (isSystemInDarkTheme()) DARK_COLORS else LIGHT_COLORS,
                    typography = FIELD_OPS_TYPOGRAPHY,
                ) {
                    val mapIntent = notificationMapIntent
                    FieldOpsScreen(
                        state, online, error, progress, model,
                        mapInterventionId = mapIntent?.getStringExtra(EXTRA_MAP_INTERVENTION)?.takeIf(String::isDemoMissionId),
                        openInterventionId = mapIntent?.getStringExtra(EXTRA_OPEN_INTERVENTION)?.takeIf(String::isDemoMissionId),
                        routeInterventionId = mapIntent?.getStringExtra(EXTRA_ROUTE_INTERVENTION)?.takeIf(String::isDemoMissionId),
                        openPane = mapIntent?.getStringExtra(EXTRA_OPEN_PANE),
                        onMapRequestHandled = { notificationMapIntent = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun WithWorkspaceLocale(language: Language, content: @Composable () -> Unit) {
    if (language == Language.SYSTEM) {
        content()
    } else {
        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        val localized = remember(context, configuration, language) {
            val resources = context.createConfigurationContext(
                Configuration(configuration).apply { setLocale(Locale.forLanguageTag(language.tag)) },
            ).resources
            // Wrap the activity instead of replacing it, so permission launchers and startActivity
            // still find the activity through the context chain.
            object : ContextWrapper(context) {
                override fun getResources(): Resources = resources
            }
        }
        CompositionLocalProvider(
            LocalContext provides localized,
            LocalConfiguration provides localized.resources.configuration,
            content = content,
        )
    }
}

private val LIGHT_COLORS = lightColorScheme(
    primary = Color(0xFF6F52ED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEFECFF),
    onPrimaryContainer = Color(0xFF513BC0),
    secondary = Color(0xFF5F5B68),
    background = Color(0xFFF2F2F0),
    surface = Color.White,
    surfaceContainer = Color(0xFFECECE9),
    onSurface = Color(0xFF1A1A19),
    onSurfaceVariant = Color(0xFF4D4D4C),
    outlineVariant = Color(0xFFDADAD6),
)
private val DARK_COLORS = darkColorScheme(
    primary = Color(0xFFC9BFFF),
    primaryContainer = Color(0xFF392982),
    surface = Color(0xFF252523),
    background = Color(0xFF1C1C1A),
)

@OptIn(ExperimentalTextApi::class)
internal fun headingFont(size: Int) = FontFamily(
    Font(
        R.font.bricolage_grotesque,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600), FontVariation.opticalSizing(size.sp)),
    ),
)

private val FIELD_OPS_TYPOGRAPHY = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(
            fontFamily = headingFont(18), fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp,
        ),
        titleLarge = base.titleLarge.copy(
            fontFamily = headingFont(16), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp,
        ),
        titleMedium = base.titleMedium.copy(
            fontFamily = headingFont(16), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp,
        ),
    )
}
