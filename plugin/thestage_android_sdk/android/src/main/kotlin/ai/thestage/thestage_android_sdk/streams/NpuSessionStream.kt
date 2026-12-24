package ai.thestage.thestage_android_sdk.streams

import ai.thestage.qlip.NpuSessionEvent
import ai.thestage.qlip.TheStageAI
import android.os.Handler
import android.os.Looper
import io.flutter.plugin.common.EventChannel

// ----------------------------------------------------------------------
// NpuSessionStream
// ----------------------------------------------------------------------
/**
 * NPU session events to the Dart `npu_session` EventChannel
 * (`TheStageFlutterSDK.npu_session_events`): one event per loss and
 * one per new session after it. The SDK listener is registered only
 * while Dart listens; events are sent on the main thread as Flutter
 * requires.
 */
class NpuSessionStream : EventChannel.StreamHandler {

    // Private Attributes
    // ------------------------------------------------------------------
    private val __main = Handler(Looper.getMainLooper())
    private var __listener: ((NpuSessionEvent) -> Unit)? = null

    // EventChannel.StreamHandler
    // ------------------------------------------------------------------
    override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
        __detach()
        val sink = events ?: return
        val l: (NpuSessionEvent) -> Unit = { ev ->
            val m = mapOf(
                "kind" to ev.kind.name.lowercase(),
                "generation" to ev.generation,
                "recoverable" to ev.recoverable,
                "message" to ev.message,
            )
            __main.post {
                try {
                    sink.success(m)
                } catch (_: Throwable) {
                }
            }
        }
        __listener = l
        TheStageAI.add_npu_session_listener(l)
    }

    override fun onCancel(arguments: Any?) = __detach()

    // Public Methods
    // ------------------------------------------------------------------
    fun close() = __detach()

    // Private Methods
    // ------------------------------------------------------------------
    private fun __detach() {
        __listener?.let { TheStageAI.remove_npu_session_listener(it) }
        __listener = null
    }
}
