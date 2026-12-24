package ai.thestage.qlip.tutor_semantic_search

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

/** Runs SemanticSearch.kt for the Flutter screen when the app is
 *  started with `--ez kotlin true`. */
class MainActivity : FlutterActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var search: SemanticSearch? = null
    private var dao: NotesDao? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "tutor_semantic_search/kotlin")
            .setMethodCallHandler { call, result ->
                scope.launch {
                    try {
                        result.success(withContext(Dispatchers.Default) { handle(call.method, call.arguments) })
                    } catch (e: Throwable) {
                        result.error("kotlin", e.message ?: e.toString(), null)
                    }
                }
            }
    }

    private suspend fun handle(method: String, args: Any?): Any? = when (method) {
        "launch" -> mapOf(
            "kotlin" to intent.getBooleanExtra("kotlin", false),
            "autorun" to intent.getBooleanExtra("autorun", false),
        )
        "setUp" -> {
            val a = args as Map<*, *>
            // Setup: once per app launch
            TheStageAI.registerContext(applicationContext)
            TheStageAI.initialize(api_token = a["api_token"] as String)
            val d = NotesDao(applicationContext).also { dao = it }
            (a["notes"] as List<*>).forEach {
                val n = it as List<*>
                d.saveNote(Note((n[0] as Number).toInt(), n[1] as String, n[2] as String))
            }
            val s = SemanticSearch(d).also { search = it }
            val t0 = System.nanoTime()
            s.loadModel()
            val loadMs = (System.nanoTime() - t0) / 1_000_000
            val t1 = System.nanoTime()
            val n = s.keepIndexCorrect()
            mapOf("load_ms" to loadMs, "indexed" to n, "index_ms" to (System.nanoTime() - t1) / 1_000_000)
        }
        "reindex" -> {
            dao!!.forgetVectors()
            val t = System.nanoTime()
            val n = search!!.keepIndexCorrect()
            mapOf("indexed" to n, "index_ms" to (System.nanoTime() - t) / 1_000_000)
        }
        "search" -> search!!.search((args as Map<*, *>)["text"] as String).map { (n, s) ->
            mapOf("id" to n.id, "title" to n.title, "body" to n.body, "score" to s.toDouble())
        }
        else -> throw IllegalArgumentException("unknown method $method")
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
