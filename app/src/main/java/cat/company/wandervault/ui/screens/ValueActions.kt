package cat.company.wandervault.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import cat.company.wandervault.R

/** Button that copies [value] to the clipboard. [label] says what it is, e.g. "Confirmation No.". */
@Composable
internal fun CopyValueButton(label: String, value: String) {
    val context = LocalContext.current
    IconButton(onClick = { context.copyToClipboard(label, value) }) {
        Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = stringResource(R.string.copy_value, label),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Button that searches for [place], e.g. an address, in the user's maps app. */
@Composable
internal fun OpenInMapsButton(place: String) {
    val context = LocalContext.current
    IconButton(onClick = { context.openInMaps(place) }) {
        Icon(
            imageVector = Icons.Outlined.Map,
            contentDescription = stringResource(R.string.open_in_maps),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun Context.copyToClipboard(label: String, value: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, value))
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, R.string.value_copied, Toast.LENGTH_SHORT).show()
    }
}

private fun Context.openInMaps(place: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, "geo:0,0?q=${Uri.encode(place)}".toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_maps_app, Toast.LENGTH_SHORT).show()
    }
}
