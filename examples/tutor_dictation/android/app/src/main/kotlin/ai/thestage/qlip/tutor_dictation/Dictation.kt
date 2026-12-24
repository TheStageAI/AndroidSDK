package ai.thestage.qlip.tutor_dictation

import ai.thestage.qlip.TheStageAI
import ai.thestage.qlip.models.asr.ASREngine
import ai.thestage.qlip.models.asr.ASRTurn
import ai.thestage.qlip.voice_agent.TheStageAgentConfig
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// ----------------------------------------------------------------------
// Dictation
// ----------------------------------------------------------------------
/**
 * The tutorial's Kotlin tab, step by step. The app runs it instead of
 * lib/main.dart when built with --dart-define=KOTLIN=true; [render]
 * gets the two strings an EditText would show (normal and grey).
 * Step 1 (the microphone permission) is asked on the Flutter side.
 */
class Dictation(
    private val context: Context,
    private val scope: CoroutineScope,
    private val render: (done: String, live: String) -> Unit,
) {

    // ------------------------------------------------------------------
    // Private Attributes
    // ------------------------------------------------------------------
    private var __engine: ASREngine? = null
    private var __listener: Job? = null
    // Step 3: text already in the field when Dictate was tapped
    private var __base = ""
    private var __text = ""

    // ------------------------------------------------------------------
    // Public Methods
    // ------------------------------------------------------------------
    suspend fun start(api_token: String, language: String) {
        // Setup: once per app launch (a repeat call is a no-op)
        TheStageAI.registerContext(context)
        TheStageAI.initialize(api_token = api_token)
        __base = if (__text.isEmpty()) "" else "$__text "

        // Step 2: start a live ASR session
        val engine = TheStageAI.asr_engine(
            TheStageAgentConfig(
                vad = "TheStageAI/silero-vad",
                stt = "TheStageAI/thewhisper-large-v3-turbo",
                stt_language = language,
            )
        )
        __engine = engine
        __listener = scope.launch {
            // Step 3
            engine.turns.collect { turn -> show(turn) }
        }
        // the SDK now owns the mic
        engine.start()
    }

    // Step 4: stop and keep the text
    suspend fun stop() {
        __engine?.stop()
        __listener?.join()
        __engine = null
    }

    // ------------------------------------------------------------------
    // Private Methods
    // ------------------------------------------------------------------
    // Step 3: put the words in the text field. committed is the whole
    // session so far, so it goes after base as is, every update. The
    // hypothesis stays on screen at the end of a turn too: a last word
    // the SDK has not committed yet is committed with the next turn.
    private fun show(turn: ASRTurn) {
        val done = __base + turn.committed
        __text = done
        render(done, turn.hypothesis)
    }
}
