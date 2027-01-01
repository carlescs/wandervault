package cat.company.wandervault.ui.screens

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import cat.company.wandervault.R
import cat.company.wandervault.ui.theme.WanderVaultTheme

/**
 * Shown instead of the app's content while it is locked. Asks for the phone's screen lock right
 * away, and again when the user taps the button.
 *
 * @param onUnlocked Called when the user has passed the screen lock.
 */
@Composable
fun AppLockScreen(onUnlocked: () -> Unit) {
    val unlock = rememberDeviceUnlock(onUnlocked)
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasAsked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasAsked) {
            // The system refuses to ask while the app isn't in front yet.
            lifecycleOwner.withResumed { hasAsked = true }
            unlock()
        }
    }
    AppLockContent(onUnlockClick = unlock)
}

@Composable
private fun AppLockContent(onUnlockClick: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = stringResource(R.string.app_lock_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onUnlockClick) {
                Text(stringResource(R.string.app_lock_unlock))
            }
        }
    }
}

/** Whether the phone has a PIN, pattern or password, without which the app can't be locked. */
internal fun Context.hasScreenLock(): Boolean =
    getSystemService(KeyguardManager::class.java).isDeviceSecure

/**
 * Returns an action that asks for the phone's fingerprint, face, PIN, pattern or password.
 *
 * If the screen lock has been removed since the app lock was turned on, [onUnlocked] is called
 * straight away, as there is nothing left to ask for. Removing it takes the PIN itself.
 */
@Composable
private fun rememberDeviceUnlock(onUnlocked: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val title = stringResource(R.string.app_lock_title)
    val currentOnUnlocked by rememberUpdatedState(onUnlocked)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) currentOnUnlocked()
    }
    return {
        if (!context.hasScreenLock()) {
            currentOnUnlocked()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            showUnlockPrompt(context, title) { currentOnUnlocked() }
        } else {
            // Before Android 11 BiometricPrompt can't reliably fall back to the PIN.
            @Suppress("DEPRECATION")
            context.getSystemService(KeyguardManager::class.java)
                .createConfirmDeviceCredentialIntent(title, null)
                ?.let(launcher::launch)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.R)
private fun showUnlockPrompt(context: Context, title: String, onUnlocked: () -> Unit) {
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onUnlocked()
                }
            },
        )
}

@Preview(showBackground = true)
@Composable
private fun AppLockScreenPreview() {
    WanderVaultTheme {
        AppLockContent(onUnlockClick = {})
    }
}
