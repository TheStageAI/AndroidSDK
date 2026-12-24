package ai.thestage.thestage_android_sdk.handlers

import ai.thestage.qlip.TheStageAI
import ai.thestage.thestage_android_sdk.TheStageFlutterPlugin
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ----------------------------------------------------------------------
// NPU session Handlers (Android only)
// ----------------------------------------------------------------------
//
// npu_session_state, debug_end_npu_session.

/** The NPU session's state, or null without the NPU runtime. */
internal fun TheStageFlutterPlugin.__handle_npu_session_state(
    result: MethodChannel.Result,
) {
    val st = TheStageAI.npu_session_state()
    if (st == null) {
        result.success(null)
        return
    }
    result.success(
        mapOf(
            "generation" to st.generation,
            "open" to st.open,
            "recoverable" to st.recoverable,
            "buffers" to st.buffers,
            "dsp_maps" to st.dsp_maps,
            "dsp_maps_max" to st.dsp_maps_max,
            "dsp_evictions" to st.dsp_evictions,
            "mapped_bytes" to st.mapped_bytes,
        )
    )
}

/** A debuggable app only: ends the NPU session (for testing). */
internal fun TheStageFlutterPlugin.__handle_debug_end_npu_session(
    call: MethodCall,
    result: MethodChannel.Result,
) {
    val info = __app_context?.applicationInfo
    val debuggable = info != null && (info.flags and
        android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    if (!debuggable) {
        result.error(
            "DEBUG_ONLY",
            "debug_end_npu_session works in a debuggable app only",
            null,
        )
        return
    }
    val retry = call.argument<Boolean>("retry") ?: true
    __scope.launch(Dispatchers.Default) {
        val ok = TheStageAI.end_npu_session_for_test(retry)
        withContext(Dispatchers.Main) { result.success(ok) }
    }
}
