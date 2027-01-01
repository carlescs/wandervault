package cat.company.wandervault

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import cat.company.wandervault.ui.LocalSharedTransitionScope
import cat.company.wandervault.ui.navigation.AppRoutes
import cat.company.wandervault.ui.navigation.WanderVaultNavHost
import cat.company.wandervault.ui.screens.AppLockScreen
import cat.company.wandervault.ui.screens.AppLockViewModel
import cat.company.wandervault.ui.screens.ShareScreen
import cat.company.wandervault.ui.theme.WanderVaultTheme
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {

    private val appLock: AppLockViewModel by viewModel()

    /** Non-null while there is a pending `ACTION_SEND` intent waiting to be handled. */
    private var shareIntentState: Intent? by mutableStateOf(null)

    /** Non-null when the app was opened via a trip notification; cleared after navigation. */
    private var notificationTripId: Int? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        lifecycleScope.launch { appLock.isEnabled.collect(::hideFromRecents) }
        setContent {
            WanderVaultTheme {
                // Not tied to the lifecycle, so that the app is locked before it is drawn again.
                val isLocked by appLock.isLocked.collectAsState()
                // Keeps the screen the user was on while the content is replaced by the lock. It is
                // replaced, not covered, because dialogs would show on top of a cover.
                val contentState = rememberSaveableStateHolder()
                if (isLocked) {
                    AppLockScreen(onUnlocked = appLock::onUnlocked)
                } else {
                    contentState.SaveableStateProvider(CONTENT_STATE_KEY) { Content() }
                }
            }
        }
    }

    @Composable
    private fun Content() {
        WanderVaultApp(
            shareIntent = shareIntentState,
            onShareHandled = {
                shareIntentState = null
                // Clear the intent so a configuration change does not re-open the share
                // overlay with the same document.
                setIntent(Intent(Intent.ACTION_MAIN))
            },
            notificationTripId = notificationTripId,
            onNotificationTripHandled = {
                notificationTripId = null
                // Clear the intent so a configuration change does not re-trigger
                // the notification deep-link.
                setIntent(Intent(Intent.ACTION_MAIN))
            },
        )
    }

    override fun onStart() {
        super.onStart()
        appLock.onAppEntered()
    }

    override fun onStop() {
        super.onStop()
        appLock.onAppLeft()
    }

    /** Keeps trips out of the preview in the recent apps list. */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            // Also blocks screenshots; older versions can't hide only the preview.
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            shareIntentState = intent
        }
        val tripId = intent?.getIntExtra(EXTRA_TRIP_ID, -1)?.takeIf { it > 0 }
        if (tripId != null) {
            notificationTripId = tripId
        }
    }

    companion object {
        /** Intent extra key for the trip ID carried by notification tap intents. */
        const val EXTRA_TRIP_ID = "extra_trip_id"

        private const val CONTENT_STATE_KEY = "content"
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@PreviewScreenSizes
@Composable
fun WanderVaultApp(
    shareIntent: Intent? = null,
    onShareHandled: () -> Unit = {},
    notificationTripId: Int? = null,
    onNotificationTripHandled: () -> Unit = {},
) {
    val navController = rememberNavController()

    // Navigate to the trip detail screen when the app is opened via a notification.
    LaunchedEffect(notificationTripId) {
        if (notificationTripId != null) {
            navController.navigate(AppRoutes.tripDetail(notificationTripId)) {
                launchSingleTop = true
            }
            onNotificationTripHandled()
        }
    }

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                WanderVaultNavHost(
                    navController = navController,
                    modifier = Modifier
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        // Keeps the focused field above the keyboard on every screen.
                        .imePadding(),
                )
            }
        }
    }

    // Overlay the share flow when a document was shared into the app.
    if (shareIntent != null) {
        ShareScreen(
            shareIntent = shareIntent,
            onDismiss = onShareHandled,
        )
    }
}
