package com.example.campernavigator.ui.components

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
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
 *
 * A TextureView (not a SurfaceView), so the image follows Compose alpha and clipping: the AR view
 * fades in and out as a whole.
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
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var surface: Surface? = null

                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        // The camera needs exactly the offered buffer size, not the view size.
                        texture.setDefaultBufferSize(currentSize.first, currentSize.second)
                        surface = Surface(texture).also { client.setSurface(it) }
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        // TextureView resets the buffer size to the view size on layout changes.
                        texture.setDefaultBufferSize(currentSize.first, currentSize.second)
                    }

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        client.setSurface(null) // returns once the camera no longer writes into it
                        surface?.release()
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
    )
}
