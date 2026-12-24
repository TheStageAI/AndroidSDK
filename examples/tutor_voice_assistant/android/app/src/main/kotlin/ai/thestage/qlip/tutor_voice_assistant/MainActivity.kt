package ai.thestage.qlip.tutor_voice_assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : FlutterActivity() {

    private var events: EventChannel.EventSink? = null
    private val main = Handler(Looper.getMainLooper())
    private var cooking: CookingAgent? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // The SDK opens the microphone itself; Android needs RECORD_AUDIO
    // granted first. Ask at launch, as the voice_agent example does.
    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                1001,
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // The Kotlin agent with tools (CookingAgent.kt), for the Flutter UI
    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        val messenger = engine.dartExecutor.binaryMessenger
        EventChannel(messenger, "tutor_voice_assistant/events")
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, sink: EventChannel.EventSink) {
                    events = sink
                }

                override fun onCancel(args: Any?) {
                    events = null
                }
            })
        MethodChannel(messenger, "tutor_voice_assistant/agent")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "start" -> scope.launch {
                        try {
                            val agent = CookingAgent(scope) { m ->
                                main.post { events?.success(m) }
                            }
                            cooking = agent
                            agent.start(
                                llm = call.argument<String>("llm")!!,
                                voice = call.argument<String>("voice")!!,
                            )
                            result.success(null)
                        } catch (e: Throwable) {
                            result.error("start", e.message, null)
                        }
                    }
                    "stop" -> scope.launch {
                        cooking?.stop()
                        cooking = null
                        result.success(null)
                    }
                    "show" -> {
                        cooking?.show(call.argument<Int>("step")!!)
                        result.success(null)
                    }
                    "interrupt" -> {
                        cooking?.interrupt()
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }
    }
}
