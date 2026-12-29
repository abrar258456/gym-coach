package com.company.gymme.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.company.gymme.R
import com.company.gymme.ui.kit.QuietButton
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

private fun Context.isOnline(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/** A button that shows the video in place: the player and its data are only loaded when the user asks. */
@Composable
fun VideoOnDemand(videoId: String, onOpenExternally: (String) -> Unit, modifier: Modifier = Modifier) {
    var shown by rememberSaveable(videoId) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(stringResource(if (shown) R.string.video_hide else R.string.video_show), onClick = { shown = !shown }, Modifier.fillMaxWidth())
        if (shown) YouTubeVideo(videoId, onOpenExternally)
    }
}

/** An embedded, non-autoplaying YouTube player; falls back to an "Open in YouTube" button. */
@Composable
fun YouTubeVideo(videoId: String, onOpenExternally: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val online = remember(videoId) { context.isOnline() }
    var failed by remember(videoId) { mutableStateOf(false) }

    if (!online || failed) {
        Column(
            modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(if (!online) R.string.video_offline else R.string.video_cannot_play),
                style = MaterialTheme.typography.bodyLarge,
            )
            OutlinedButton(onClick = { onOpenExternally(videoId) }, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(stringResource(R.string.video_open_youtube))
            }
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    // A new video id (or lifecycle owner) gets a brand-new view; the old one is released in onRelease.
    key(videoId, lifecycleOwner) {
        EmbeddedPlayer(videoId, lifecycleOwner.lifecycle, onError = { failed = true }, modifier)
    }
}

@Composable
private fun EmbeddedPlayer(videoId: String, lifecycle: Lifecycle, onError: () -> Unit, modifier: Modifier) {
    val currentOnError by rememberUpdatedState(onError)
    AndroidView(
        factory = { context ->
            YouTubePlayerView(context).apply {
                enableAutomaticInitialization = false
                lifecycle.addObserver(this)
                initialize(
                    object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            youTubePlayer.cueVideo(videoId, 0f)
                        }

                        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                            currentOnError()
                        }
                    },
                    IFramePlayerOptions.Builder(context).controls(1).build(),
                )
            }
        },
        onRelease = { view ->
            lifecycle.removeObserver(view)
            view.release()
        },
        modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f),
    )
}
