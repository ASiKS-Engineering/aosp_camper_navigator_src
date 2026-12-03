package com.example.campernavigator.ui.components

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.campernavigator.service.HailoPreviewClient

/**
 * Live image of the front camera from HailoVision (see [HailoPreviewClient]), in the camera's aspect ratio.
 * Shows nothing while no image is possible; [onState] reports the state, e.g. to fall back to the map.
 * Content drawn on top of this view (AR overlay) is composed above the SurfaceView.
 */
@Composable
fun HailoCameraView(
    modifier: Modifier = Modifier,
    onState: (HailoPreviewClient.State) -> Unit = {},
) {
    val context = LocalContext.current
    val client = remember { HailoPreviewClient(context) }
    val state by client.state.collectAsState()
    val currentOnState by rememberUpdatedState(onState)

    DisposableEffect(client) {
        client.start()
        onDispose { client.stop() }
    }
    LaunchedEffect(state) { currentOnState(state) }

    val size = when (val s = state) {
        is HailoPreviewClient.State.Available -> s.width to s.height
        is HailoPreviewClient.State.Streaming -> s.width to s.height
        else -> null
    } ?: return
    val currentSize by rememberUpdatedState(size)

    AndroidView(
        modifier = modifier.aspectRatio(size.first.toFloat() / size.second),
        factory = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) = Unit

                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                        // The camera needs exactly the offered buffer size (set by setFixedSize below).
                        if (width == currentSize.first && height == currentSize.second) {
                            client.setSurface(holder.surface)
                        }
                    }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        client.setSurface(null) // returns once the camera no longer writes into it
                    }
                })
            }
        },
        update = { view -> view.holder.setFixedSize(size.first, size.second) },
    )
}
