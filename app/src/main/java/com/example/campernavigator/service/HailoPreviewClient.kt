package com.example.campernavigator.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import android.view.Surface
import com.asiks.hailovision.IHailoVisionPreview
import com.asiks.hailovision.IHailoVisionPreviewCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Client of HailoVision's IHailoVisionPreview: the live image of the front camera that HailoVision analyses
 * (speed limit signs, objects), as a second stream of the same camera session. Used by the AR view.
 *
 * Usage: [start], wait for [State.Available], create a surface of exactly that buffer size, [setSurface];
 * the image runs once the state is [State.Streaming]. Before the surface is destroyed call [setSurface] with
 * null (it returns once the camera no longer writes into it), finally [stop].
 */
class HailoPreviewClient(context: Context) {

    sealed interface State {
        /** Not bound, or HailoVision is not running / not installed. */
        data object Disconnected : State

        /** Bound, waiting for the camera. */
        data object Waiting : State

        /** The camera is open; a surface of this buffer size can be set. */
        data class Available(val width: Int, val height: Int) : State

        /** The camera writes into the surface. */
        data class Streaming(val width: Int, val height: Int) : State

        /** No image, see IHailoVisionPreviewCallback.REASON_*. A later Available/Streaming may follow. */
        data class Stopped(val reason: Int) : State
    }

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow<State>(State.Disconnected)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var service: IHailoVisionPreview? = null
    @Volatile private var surface: Surface? = null
    @Volatile private var size: Pair<Int, Int>? = null
    private var bound = false

    private val callback = object : IHailoVisionPreviewCallback.Stub() {
        override fun onPreviewAvailable(width: Int, height: Int) {
            size = width to height
            _state.value = State.Available(width, height)
            // A surface that is still set (camera restart) is used again by the service without a new call.
        }

        override fun onPreviewStarted() {
            val s = size ?: return
            _state.value = State.Streaming(s.first, s.second)
        }

        override fun onPreviewStopped(reason: Int) {
            if (reason == IHailoVisionPreviewCallback.REASON_REPLACED) surface = null
            _state.value = State.Stopped(reason)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val s = IHailoVisionPreview.Stub.asInterface(binder)
            service = s
            _state.value = State.Waiting
            try {
                Log.i(TAG, "connected, service version ${s.version}")
                s.attach(callback)
                surface?.let { s.setSurface(callback, it) }
            } catch (e: RemoteException) {
                Log.w(TAG, "attach failed", e)
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            // HailoVision died; the system reconnects when it runs again.
            service = null
            _state.value = State.Disconnected
        }
    }

    /** Binds to HailoVision. Does not start it: the connection is made whenever it runs. Main thread. */
    fun start() {
        if (bound) return
        val intent = Intent(IHailoVisionPreview.ACTION_BIND).setComponent(COMPONENT)
        bound = try {
            appContext.bindService(intent, connection, 0)
        } catch (e: SecurityException) {
            Log.w(TAG, "no permission to bind HailoVision", e)
            false
        }
        if (!bound) {
            // bindService() may have registered the connection even when it returns false.
            runCatching { appContext.unbindService(connection) }
            Log.w(TAG, "HailoVision preview service not available")
        }
    }

    /** Removes the surface, detaches and unbinds. Main thread. */
    fun stop() {
        if (!bound) return
        try {
            service?.detach(callback)
        } catch (e: RemoteException) {
            Log.w(TAG, "detach failed", e)
        }
        surface = null
        service = null
        runCatching { appContext.unbindService(connection) }
        bound = false
        _state.value = State.Disconnected
    }

    /**
     * Sets the display surface (buffer size from [State.Available]) or with null removes it. With null it returns
     * once the camera no longer writes into the old surface, so it may be released afterwards.
     */
    fun setSurface(newSurface: Surface?) {
        // Every call with a surface reconfigures the camera session (the service receives a new Surface object).
        if (newSurface != null && newSurface === surface) return
        surface = newSurface
        try {
            service?.setSurface(callback, newSurface)
        } catch (e: RemoteException) {
            Log.w(TAG, "setSurface failed", e)
        }
        if (newSurface == null) {
            size?.let { if (_state.value is State.Streaming) _state.value = State.Available(it.first, it.second) }
        }
    }

    companion object {
        private const val TAG = "HailoPreviewClient"
        private val COMPONENT = ComponentName("com.asiks.hailovision", "com.asiks.hailovision.HailoVisionService")
    }
}
