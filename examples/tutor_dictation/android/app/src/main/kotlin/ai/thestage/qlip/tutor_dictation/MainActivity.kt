package ai.thestage.qlip.tutor_dictation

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
 * Runs the tutorial's Kotlin code ([Dictation]) for the Flutter screen
 * over the `tutor/kotlin` channel: `start`, `stop`, and `render`
 * calls back to Dart with the field's text.
 */
class MainActivity : FlutterActivity() {

    // ------------------------------------------------------------------
    // Private Attributes
    // ------------------------------------------------------------------
    private val __scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )
    private var __dictation: Dictation? = null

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
                            // one Dictation per screen: it keeps the
                            // field's text between sessions
                            val d = __dictation ?: Dictation(
                                applicationContext, __scope,
                            ) { done, live ->
                                channel.invokeMethod(
                                    "render",
                                    mapOf("done" to done, "live" to live),
                                )
                            }
                            __dictation = d
                            d.start(
                                api_token = call.argument<String>(
                                    "api_token"
                                ).orEmpty(),
                                language = call.argument<String>(
                                    "language"
                                ) ?: "en",
                            )
                            result.success(null)
                        }
                        "stop" -> {
                            __dictation?.stop()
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
