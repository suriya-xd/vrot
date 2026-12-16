package com.suriya.wellness

import android.graphics.Color
import android.os.Bundle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suriya.wellness.data.settings.AppSettings
import com.suriya.wellness.data.settings.SettingsRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.permissions.PermissionChecker
import com.suriya.wellness.ui.nav.VrotNavHost
import com.suriya.wellness.ui.onboarding.OnboardingScreen
import com.suriya.wellness.ui.theme.VrotTheme
import com.suriya.wellness.ui.usage.LocalAppInfo
import com.suriya.wellness.ui.theme.isDark
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var permissionChecker: PermissionChecker
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var appInfo: AppInfoProvider

    /** Set when the widget asks for the Short-form stats screen; cleared once it is shown. */
    private var openShortform by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openShortform = intent?.action == ACTION_OPEN_SHORTFORM
        setContent {
            val settings: AppSettings? by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            val status by permissionChecker.status.collectAsStateWithLifecycle()
            val loaded = settings ?: return@setContent // DataStore reads in a few ms; avoids an onboarding flash.
            val dark = loaded.theme.isDark()

            // Keep status-bar icons readable when the in-app theme differs from the system's.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }

            VrotTheme(darkTheme = dark, dynamicColor = loaded.dynamicColor) {
                CompositionLocalProvider(LocalAppInfo provides appInfo) {
                    Surface(Modifier.fillMaxSize()) {
                        if (loaded.onboardingDone) {
                            VrotNavHost(status, openShortform = openShortform, onShortformOpened = { openShortform = false })
                        } else {
                            OnboardingScreen()
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_SHORTFORM) openShortform = true
    }

    override fun onResume() {
        super.onResume()
        // Every grant happens in a system screen, so re-read on return (spec: onboarding re-checks in onResume).
        permissionChecker.refresh()
    }

    companion object {
        /** From the widget: open on the Short-form stats screen. */
        const val ACTION_OPEN_SHORTFORM = "com.suriya.wellness.action.OPEN_SHORTFORM"

        // Same scrims androidx.activity uses by default for 3-button navigation.
        private val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
