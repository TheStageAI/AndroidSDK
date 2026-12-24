package ai.thestage.qlip.tutor_support_assistant

import ai.thestage.qlip.TheStageAI
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Play Integrity for the Dart code (Step 2), and SupportAssistant.kt
 *  for the Flutter screen when the app is started with
 *  `--ez kotlin true`. */
class MainActivity : FlutterActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var kotlin: MethodChannel
    private var assistant: SupportAssistant? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        val attestation = Attestation(this)
        MethodChannel(messenger, "tutor_support_assistant/attest")
            .setMethodCallHandler { call, result ->
                scope.launch {
                    try {
                        val body = call.argument<String>("body") ?: ""
                        result.success(attestation.integrityToken(body))
                    } catch (e: Throwable) {
                        result.error("attest", e.message ?: e.toString(), null)
                    }
                }
            }
        kotlin = MethodChannel(messenger, "tutor_support_assistant/kotlin")
        kotlin.setMethodCallHandler { call, result ->
            scope.launch {
                try {
                    result.success(handle(call.method, call.arguments as? Map<*, *>, attestation))
                } catch (e: Throwable) {
                    result.error("kotlin", e.message ?: e.toString(), null)
                }
            }
        }
    }

    private suspend fun handle(method: String, a: Map<*, *>?, attestation: Attestation): Any? =
        when (method) {
            "launch" -> mapOf(
                "kotlin" to intent.getBooleanExtra("kotlin", false),
                "autorun" to intent.getBooleanExtra("autorun", false),
            )
            "setUp" -> {
                // Setup: once per app launch
                TheStageAI.registerContext(applicationContext)
                TheStageAI.initialize(api_token = a!!["api_token"] as String)
                val articles = (a["articles"] as List<*>).map {
                    val r = it as List<*>
                    Article(r[0] as String, r[1] as String, r[2] as String)
                }
                val s = SupportAssistant(a["gateway_url"] as String, articles) { d ->
                    kotlin.invokeMethod(
                        "refund",
                        mapOf(
                            "arguments" to mapOf(
                                "order_id" to d.orderId,
                                "items" to d.items,
                                "reason" to d.reason,
                            ),
                        ),
                    )
                }
                s.loadModels()
                val body = JSONObject()
                    .put("user_session", a["user_session"] as String)
                    .put("device_id", "android-example")
                    .toString()
                s.startSession(body, attestation.integrityToken(body))
                s.indexHelp()
                assistant = s
                null
            }
            "ask" -> assistant!!.ask(
                a!!["text"] as String,
                onText = { t -> ui { kotlin.invokeMethod("text", mapOf("answer" to t)) } },
                onTool = { n -> ui { kotlin.invokeMethod("tool", mapOf("name" to n)) } },
            )
            "confirmRefund" -> assistant!!.confirmRefund(
                RefundDraft(
                    id = a!!["id"] as String,
                    orderId = a["order_id"] as String,
                    items = (a["items"] as List<*>).map { "$it" },
                    reason = a["reason"] as String,
                ),
            )
            else -> throw IllegalArgumentException("unknown method $method")
        }

    private suspend fun ui(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
