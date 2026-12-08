package id.shisen.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.shisen.app.R
import id.shisen.app.util.AppUpdateManager
import id.shisen.app.util.DownloadStorageHelper
import id.shisen.app.util.UpdateReleaseInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun AppUpdateDialogs(
    releaseInfo: UpdateReleaseInfo,
    onDismiss: () -> Unit,
    onRequestInstallPermission: (apkPath: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDownloading by remember { mutableStateOf(false) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(releaseInfo.assetSizeBytes) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    if (!isDownloading) {
        AlertDialog(
            onDismissRequest = onDismiss,
            icon = {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = stringResource(R.string.update_available_title)
                )
            },
            title = {
                Text(
                    text = "${stringResource(R.string.update_available_title)} (${releaseInfo.versionTag})",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (releaseInfo.assetSizeBytes > 0L) {
                        Text(
                            text = "APK Size: ${DownloadStorageHelper.formatBytes(releaseInfo.assetSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = releaseInfo.releaseNotes.ifBlank { "Pembaruan performa, perbaikan sumber stream, dan peningkatan stabilitas." },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    errorMsg?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        errorMsg = null
                        isDownloading = true
                        downloadJob = scope.launch {
                            val file = AppUpdateManager.downloadUpdateApk(
                                context = context,
                                url = releaseInfo.downloadUrl,
                                expectedBytes = releaseInfo.assetSizeBytes
                            ) { dl, tot ->
                                downloadedBytes = dl
                                if (tot > 0) totalBytes = tot
                            }
                            isDownloading = false
                            if (file != null && file.exists()) {
                                if (AppUpdateManager.canRequestPackageInstalls(context)) {
                                    context.startActivity(AppUpdateManager.buildInstallIntent(context, file))
                                    onDismiss()
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    onRequestInstallPermission(file.absolutePath)
                                    val permIntent = Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(permIntent)
                                }
                            } else {
                                errorMsg = "Gagal mengunduh APK pembaruan"
                            }
                        }
                    },
                    modifier = Modifier.testTag("update_download_button")
                ) {
                    Text(stringResource(R.string.update_btn_now))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_later_button")
                ) {
                    Text(stringResource(R.string.update_btn_later))
                }
            }
        )
    } else {
        val progress = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    text = "Mengunduh ${releaseInfo.versionTag}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${DownloadStorageHelper.formatBytes(downloadedBytes)} / ${DownloadStorageHelper.formatBytes(totalBytes)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            text = "${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        downloadJob?.cancel()
                        isDownloading = false
                    },
                    modifier = Modifier.testTag("update_cancel_download_button")
                ) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}
