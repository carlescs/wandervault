package cat.company.wandervault

import android.content.Intent
import android.os.Bundle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.navigation.compose.rememberNavController
import cat.company.wandervault.ui.LocalSharedTransitionScope
import cat.company.wandervault.ui.navigation.AppRoutes
import cat.company.wandervault.ui.navigation.WanderVaultNavHost
import cat.company.wandervault.ui.screens.ShareScreen
import cat.company.wandervault.ui.theme.WanderVaultTheme

class MainActivity : ComponentActivity() {

    /** Non-null while there is a pending `ACTION_SEND` intent waiting to be handled. */
    private var shareIntentState: Intent? by mutableStateOf(null)

    /** Non-null when the app was opened via a trip notification; cleared after navigation. */
    private var notificationTripId: Int? by mutableStateOf(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            WanderVaultTheme {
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
