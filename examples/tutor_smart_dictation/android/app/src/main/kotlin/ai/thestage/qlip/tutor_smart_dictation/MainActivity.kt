package ai.thestage.qlip.tutor_smart_dictation

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

// ----------------------------------------------------------------------
// MainActivity
// ----------------------------------------------------------------------
/**
 * Runs the tutorial's Kotlin code ([SmartDictation]) for the Flutter
 * screen over the `tutor/kotlin` channel: `start` and `stop`; `live`
 * and `final` call back to Dart.
 */
class MainActivity : FlutterActivity() {

    // ------------------------------------------------------------------
    // Private Attributes
    // ------------------------------------------------------------------
    private val __scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )
    private var __dictation: SmartDictation? = null

    // ------------------------------------------------------------------
    // Public Methods
    // ------------------------------------------------------------------
    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        val channel = MethodChannel(
            engine.dartExecutor.binaryMessenger, "tutor/kotlin",
        )
        channel.setMethodCallHandler { call, result ->
            __scope.launch {
                try {
                    when (call.method) {
                        "start" -> {
                            val d = SmartDictation(
                                applicationContext,
                                __scope,
                                show_live = { text ->
                                    channel.invokeMethod(
                                        "live", mapOf("text" to text),
                                    )
                                },
                                append_final = { raw, text, ms ->
                                    channel.invokeMethod(
                                        "final",
                                        mapOf(
                                            "raw" to raw,
                                            "text" to text,
                                            "ms" to ms.toInt(),
                                        ),
                                    )
                                },
                            )
                            __dictation = d
                            d.start(
                                api_token = call.argument<String>(
                                    "api_token"
                                ).orEmpty(),
                                language = call.argument<String>(
                                    "language"
                                ) ?: "en",
                                llm = call.argument<String>("llm")
                                    ?: "TheStageAI/LFM3-1.7B",
                            )
                            result.success(null)
                        }
                        "stop" -> {
                            __dictation?.stop()
                            __dictation = null
                            result.success(null)
                        }
                        else -> result.notImplemented()
                    }
                } catch (e: Throwable) {
                    result.error("kotlin", e.message, null)
                }
            }
        }
    }

    override fun onDestroy() {
        __scope.cancel()
        super.onDestroy()
    }
}
