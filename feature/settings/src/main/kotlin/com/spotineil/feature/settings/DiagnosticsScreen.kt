package com.spotineil.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings → About → tap the version five times. Shows what a bug report needs, all read on the
 * phone: the app and Android version, the last crash saved by `CrashReporter`, and a dump of every
 * thread with its stack. "Share report" sends that text through any app the person picks.
 *
 * Logcat is not included: Android stopped letting an app read the system log (READ_LOGS is a
 * signature permission), so the screen says so instead of showing nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val settings by viewModel.state.collectAsStateWithLifecycle()
    // Rebuilt on demand (and whenever the crash-log switch changes), because a thread dump is a
    // picture of right now.
    var refreshes by remember { mutableIntStateOf(0) }
    val report = remember(refreshes, settings.crashLogsEnabled, viewModel.appVersion) {
        diagnosticsReport(context, viewModel.appVersion)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_diagnostics)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_crash_logs)) },
                    supportingContent = { Text(stringResource(R.string.settings_crash_logs_desc)) },
                    trailingContent = { Switch(settings.crashLogsEnabled, { viewModel.setCrashLogs(it) }) },
                    modifier = Modifier
                        .clickable { viewModel.setCrashLogs(!settings.crashLogsEnabled) }
                        .testTag("settings_crash_logs"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_diagnostics_report)) },
                    supportingContent = { Text(stringResource(R.string.settings_diagnostics_report_desc)) },
                    leadingContent = { Icon(Icons.Rounded.Share, null) },
                    modifier = Modifier.clickable { shareReport(context, report) }.testTag("settings_diagnostics_share"),
                )
            }
            item {
                Text(
                    report,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("diagnostics_report"),
                )
            }
            item {
                Button(
                    onClick = { refreshes++ },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(16.dp),
                ) { Text(stringResource(R.string.settings_diagnostics_refresh)) }
            }
        }
    }
}

/** Everything the screen shows, as the text that goes into a bug report. */
internal fun diagnosticsReport(context: Context, version: String): String = buildString {
    appendLine("App: Spotineil $version")
    appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()})")
    appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
    appendLine()
    appendLine("--- Last crash ---")
    appendLine(lastCrash(context) ?: "Nothing saved")
    appendLine()
    appendLine("--- Logcat ---")
    appendLine("Not available: Android does not let an app read the system log.")
    appendLine()
    appendLine("--- Threads ---")
    append(threadDump())
}

/** The report `CrashReporter` saved on its last crash, or null. */
internal fun lastCrash(context: Context): String? =
    File(context.filesDir, "last_crash.txt").takeIf { it.exists() }
        ?.let { runCatching { it.readText() }.getOrNull() }
        ?.takeIf { it.isNotBlank() }

/** Every thread with its state and stack, sorted by name so two dumps compare easily. */
internal fun threadDump(): String =
    Thread.getAllStackTraces().entries
        .sortedBy { it.key.name }
        .joinToString("\n\n") { (thread, stack) ->
            val frames = stack.joinToString("") { "\n    at $it" }
            "\"${thread.name}\" ${thread.state}${if (thread.isDaemon) " (daemon)" else ""}$frames"
        }

private fun shareReport(context: Context, report: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_diagnostics_subject))
        putExtra(Intent.EXTRA_TEXT, report)
    }
    try {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.settings_diagnostics_share))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        // Nothing can receive shared text.
    }
}
