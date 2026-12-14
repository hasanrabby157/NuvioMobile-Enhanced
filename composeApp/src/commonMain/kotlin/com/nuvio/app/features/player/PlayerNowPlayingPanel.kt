package com.nuvio.app.features.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.nuvio
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_close
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** What the Now Playing card shows about the source that is playing right now. */
internal data class SourceNowPlayingInfo(
    val addon: String?,
    val title: String?,
    val details: String?,
    val fileName: String?,
    val size: String?,
    val type: String,
    val host: String?,
    val infoHash: String?,
    val resolution: String?,
)

internal fun PlayerScreenRuntime.buildSourceNowPlayingInfo(): SourceNowPlayingInfo {
    val stream = activeStream
    val hash = activeTorrentInfoHash ?: stream?.p2pInfoHash
    val url = activeSourceUrl
    val type = when {
        hash != null -> "Torrent (P2P)"
        stream?.isUsenet == true -> "Usenet"
        stream?.debridResolved == true || stream?.isDirectDebridStream == true -> "Debrid"
        stream?.serverTarget != null -> "Media server"
        else -> "Direct link"
    }
    val host = if (hash == null && (url.startsWith("http://") || url.startsWith("https://"))) {
        url.substringAfter("://").substringBefore('/').substringBefore('?')
            .substringAfterLast('@').substringBefore(':')
            .takeIf { it.isNotBlank() }
    } else {
        null
    }
    val width = playbackSnapshot.videoWidth
    val height = playbackSnapshot.videoHeight
    return SourceNowPlayingInfo(
        addon = activeProviderName?.takeIf { it.isNotBlank() },
        title = activeStreamTitle?.takeIf { it.isNotBlank() },
        details = activeStreamSubtitle?.takeIf { it.isNotBlank() },
        fileName = activeSourceFilename?.takeIf { it.isNotBlank() },
        size = stream?.behaviorHints?.videoSize?.takeIf { it > 0L }?.let(::nowPlayingSizeLabel),
        type = type,
        host = host,
        infoHash = hash?.let { if (it.length > 12) it.take(12) + "…" else it },
        resolution = if (width > 0 && height > 0) "${width}x$height" else null,
    )
}

private fun nowPlayingSizeLabel(bytes: Long): String {
    val gb = bytes / 1_073_741_824.0
    return if (gb >= 1.0) {
        "${(gb * 100).roundToInt() / 100.0} GB"
    } else {
        "${(bytes / 1_048_576.0).roundToInt()} MB"
    }
}

@Composable
internal fun PlayerNowPlayingPanel(
    visible: Boolean,
    info: SourceNowPlayingInfo,
    onChangeSource: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlayerSidePanel(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
        ) {
            PlayerPanelHeader(title = "Now playing") {
                PlayerDialogButton(
                    label = stringResource(Res.string.action_close),
                    onClick = onDismiss,
                )
            }

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                NowPlayingRow("Addon", info.addon)
                NowPlayingRow("Source type", info.type)
                NowPlayingRow("Title", info.title)
                NowPlayingRow("Details", info.details)
                NowPlayingRow("File", info.fileName)
                NowPlayingRow("Size", info.size)
                NowPlayingRow("Playing at", info.resolution)
                NowPlayingRow("Host", info.host)
                NowPlayingRow("Torrent hash", info.infoHash)
            }

            Spacer(Modifier.height(12.dp))

            PlayerDialogButton(
                label = "Change source",
                onClick = onChangeSource,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NowPlayingRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    val tokens = MaterialTheme.nuvio
    Column(modifier = Modifier.padding(bottom = 14.dp)) {
        Text(
            text = label,
            color = tokens.colors.textSecondary,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = value,
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}
