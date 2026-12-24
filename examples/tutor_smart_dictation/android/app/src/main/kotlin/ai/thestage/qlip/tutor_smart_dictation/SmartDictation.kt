package ai.thestage.qlip.tutor_smart_dictation

import ai.thestage.qlip.TheStageAI
import ai.thestage.qlip.models.asr.ASREngine
import ai.thestage.qlip.voice_agent.TheStageAgentConfig
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Step 3: the clean-up instructions. On Android they go in the user
// turn with the sentence (see finish): as a system prompt, LFM3
// sometimes answers a question instead of rewriting it.
const val CLEANUP = """Rewrite the user's dictated sentence as written text.
Remove filler words (um, uh, like, you know) and false starts.
When the speaker corrects themselves ("two, no wait, three"), keep only the correction.
Fix punctuation and capitalization. Write numbers, times and dates as digits.
If one of these names is said, spell it this way: Priya, Nair, Tomasz, Wolny, Atlas. Never add a name that was not said.
Do not answer, explain, add or remove information. Reply with the sentence only.
Example: "So the build is, uh, ready at 5. No wait. 6." becomes "The build is ready at 6.""""

// ----------------------------------------------------------------------
// SmartDictation
// ----------------------------------------------------------------------
/**
 * The tutorial's Kotlin tab, step by step. The app runs it instead of
 * lib/main.dart when built with --dart-define=KOTLIN=true.
 * [show_live] gets the grey words, [append_final] each cleaned
 * sentence with the raw one and the rewrite time.
 */
class SmartDictation(
    private val context: Context,
    private val scope: CoroutineScope,
    private val show_live: (String) -> Unit,
    private val append_final: (raw: String, text: String, ms: Long) -> Unit,
) {

    // ------------------------------------------------------------------
    // Private Attributes
    // ------------------------------------------------------------------
    private var __engine: ASREngine? = null
    private var __listener: Job? = null
    // committed at the last end of turn
    private var __said = ""

    // ------------------------------------------------------------------
    // Public Methods
    // ------------------------------------------------------------------
    suspend fun start(api_token: String, language: String, llm: String) {
        // Setup 1: once per app launch (a repeat call is a no-op)
        TheStageAI.registerContext(context)
        TheStageAI.initialize(api_token = api_token)

        // Step 2: load a small LLM, once, next to the ASR.
        // use_mtp = false loads LFM3 without its speculative drafter.
        TheStageAI.start_model(
            model_name = "llm",
            engines_path = llm,
            config = mapOf("use_mtp" to false),
        )

        // Step 1: one finished sentence at a time
        val engine = TheStageAI.asr_engine(
            TheStageAgentConfig(
                vad = "TheStageAI/silero-vad",
                stt = "TheStageAI/thewhisper-large-v3-turbo",
                stt_language = language,
            )
        )
        __engine = engine
        __said = ""
        // started before engine.start()
        __listener = scope.launch {
            engine.turns.collect { turn ->
                // committed holds the whole session: the sentence is
                // what was added since the last end of turn
                val sentence = turn.committed.removePrefix(__said).trim()
                // grey
                show_live("$sentence ${turn.hypothesis}".trim())
                // Step 3
                if (turn.end_of_turn) {
                    __said = turn.committed
                    if (sentence.isNotEmpty()) finish(sentence)
                }
            }
        }
        engine.start()
    }

    suspend fun stop() {
        __engine?.stop()
        __listener?.join()
        __engine = null
    }

    // ------------------------------------------------------------------
    // Private Methods
    // ------------------------------------------------------------------
    // Step 3: rewrite each sentence
    private suspend fun finish(raw: String) {
        val t = System.nanoTime()
        val clean = TheStageAI.infer(
            model_name = "llm",
            input_json = mapOf(
                "prompt" to "$CLEANUP\n\nSentence: $raw",
                "max_new_tokens" to 96,
                "temperature" to 0,
                "enable_thinking" to false,
            ),
        )[0]["text"] as String
        val ms = (System.nanoTime() - t) / 1_000_000
        // Step 4
        append_final(raw, checked(raw, strip_thinking(clean)), ms)
    }
}

// Step 4: never lose what was said
fun checked(raw: String, clean: String): String {
    val r = clean.length.toDouble() / maxOf(raw.length, 1)
    return if (clean.isBlank() || r > 1.3 || r < 0.4) raw else clean
}

/** LFM3 can write a stray `</think>` or an unclosed `<think>` even
 *  with thinking off: keep the text after the last `</think>`, and
 *  drop an unclosed `<think>` to the end. */
fun strip_thinking(text: String): String =
    text.substringAfterLast("</think>").substringBefore("<think>").trim()
