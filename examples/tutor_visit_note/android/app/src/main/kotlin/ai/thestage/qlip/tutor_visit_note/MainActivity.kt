package ai.thestage.qlip.tutor_visit_note

import ai.thestage.qlip.TheStageAI
import android.os.Bundle
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ----------------------------------------------------------------------
// MainActivity
// ----------------------------------------------------------------------
/**
 * Runs the tutorial's Kotlin code (VisitNote.kt) for the Flutter screen
 * over the `tutor/kotlin` channel: `load` and `run`; `log` lines
 * call back to Dart.
 */
class MainActivity : FlutterActivity() {

    // ------------------------------------------------------------------
    // Private Attributes
    // ------------------------------------------------------------------
    private val __scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )

    // ------------------------------------------------------------------
    // Public Methods
    // ------------------------------------------------------------------
    override fun onCreate(saved_instance_state: Bundle?) {
        super.onCreate(saved_instance_state)
        // Creates the app's own files folder, the one the README pushes
        // the recording into. A folder made first by `adb shell mkdir`
        // belongs to the shell user and the app cannot read it.
        getExternalFilesDir(null)
    }

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        val channel = MethodChannel(
            engine.dartExecutor.binaryMessenger, "tutor/kotlin",
        )
        val log: (String) -> Unit = { line ->
            __scope.launch { channel.invokeMethod("log", line) }
        }
        channel.setMethodCallHandler { call, result ->
            __scope.launch {
                try {
                    val out = withContext(Dispatchers.Default) {
                        when (call.method) {
                            "load" -> {
                                // Setup: once per app launch
                                TheStageAI.registerContext(
                                    applicationContext
                                )
                                TheStageAI.initialize(
                                    api_token = call.argument<String>(
                                        "api_token"
                                    ).orEmpty(),
                                )
                                testLines = call.argument<Boolean>(
                                    "test_lines"
                                ) == true
                                loadModels()
                                null
                            }
                            "run" -> runVisitNote(
                                File(call.argument<String>("audio")!!),
                                File(call.argument<String>("out")!!),
                                log,
                            )
                            else -> throw NotImplementedError(call.method)
                        }
                    }
                    result.success(out)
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
