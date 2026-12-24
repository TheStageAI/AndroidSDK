package ai.thestage.qlip.tutor_voice_assistant

import ai.thestage.qlip.models.llm.tools.DefaultTools
import ai.thestage.qlip.models.llm.tools.Tool
import ai.thestage.qlip.voice_agent.TheStageAgentConfig
import ai.thestage.qlip.voice_agent.TheStageAgentEvent
import ai.thestage.qlip.voice_agent.TheStageVoiceAgent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// The Kotlin code of the tutorial "Hands-free cooking mode for a recipe
// app": the voice agent with three tools of the app (Step 5). The
// Flutter UI drives it over a platform channel (MainActivity.kt) and
// draws what [send] reports. TheStageFlutterSDK.initialize (Dart) has
// already initialized the SDK in this process.
class CookingAgent(
    private val scope: CoroutineScope,
    // to the UI: a transcript, a reply delta, an agent event, a tool
    // call or a screen change, as a small map
    private val send: (Map<String, Any?>) -> Unit,
) {
    private var agent: TheStageVoiceAgent? = null
    private val jobs = mutableListOf<Job>()

    // Your app's state for the open recipe (step, timers, amounts)
    val cook = Cooking(lemonSpaghetti, scope) { send(mapOf("type" to "screen") + it) }

    private val goToStep = Tool(
        name = "go_to_step",
        description = "Move through the recipe and return the " +
            "step to read out. which: next, previous or repeat.",
        parameters = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "which" to mapOf(
                    "type" to "string",
                    "enum" to listOf("next", "previous", "repeat"),
                ),
            ),
            "required" to listOf("which"),
        ),
        execute = { call ->
            cook.go(call.arguments["which"] as? String ?: "repeat")
        },
    )

    private val setTimer = Tool(
        name = "set_timer",
        description = "Start a kitchen timer for some minutes.",
        parameters = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "minutes" to mapOf("type" to "integer"),
            ),
            "required" to listOf("minutes"),
        ),
        execute = { call ->
            val minutes = call.arguments["minutes"] as? Number
            cook.startTimer(minutes?.toInt() ?: 0)
        },
    )

    private val ingredientAmount = Tool(
        name = "ingredient_amount",
        description = "Amount of one ingredient of this recipe " +
            "for a number of servings.",
        parameters = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "ingredient" to mapOf("type" to "string"),
                "servings" to mapOf("type" to "integer"),
            ),
            "required" to listOf("ingredient", "servings"),
        ),
        execute = { call ->
            val name = call.arguments["ingredient"] as? String
            val servings = call.arguments["servings"] as? Number
            cook.amount(name ?: "", servings?.toInt() ?: 4)
        },
    )

    private fun kitchen(step: Int) = "\n\n" +
        "You are the cooking mode of a recipe app. The cook's hands are busy.\n" +
        "Answer in one short sentence.\n" +
        "For steps, timers and amounts, always call a tool, every time:\n" +
        "go_to_step, set_timer, ingredient_amount. Never compute or guess\n" +
        "amounts yourself; say them in the units the tool returns.\n" +
        "The open recipe is ${cook.recipe.title}, serves ${cook.recipe.serves}. " +
        "The cook is on step ${step + 1}."

    suspend fun start(llm: String, voice: String) {
        // Steps 1 + 2: the agent (VAD + ASR + LLM + TTS as one) loads
        // the language model from its id
        val config = TheStageAgentConfig(
            vad = "TheStageAI/silero-vad",
            stt = "TheStageAI/thewhisper-large-v3-turbo",
            tts = "TheStageAI/neutts-nano-multilingual",
            tts_voice = voice,
            llm_provider = "local",
            llm = llm,
            // Step 5: the app's tools
            tools = listOf(goToStep, setTimer, ingredientAmount),
            system_prompt = DefaultTools.voice_system_prompt + kitchen(cook.step),
            // greedy and plain decoding (no drafter): the same answer
            // every time
            temperature = 0.0,
            speculative_decoding = false,
            // never speak stray reasoning
            unspoken_tags = listOf("think"),
            // Step 4: barge-in after 600 ms of user speech
            interrupt_min_speech_ms = 600,
        )
        val agent = TheStageVoiceAgent(config)
        this.agent = agent
        // Step 3, before start
        listen(agent)
        // listening from here
        agent.start()
    }

    // Step 3: show the conversation
    private fun listen(agent: TheStageVoiceAgent) {
        jobs += scope.launch {
            agent.transcripts.collect { send(mapOf("type" to "transcript", "text" to it)) }
        }
        jobs += scope.launch {
            agent.llm_deltas.collect { send(mapOf("type" to "delta", "text" to it)) }
        }
        jobs += scope.launch {
            agent.events.collect { e ->
                when (e.kind) {
                    TheStageAgentEvent.Kind.STATE_CHANGED ->
                        send(mapOf("type" to "state", "state" to e.data["state"]))
                    // Step 4: show that the reply was cut
                    TheStageAgentEvent.Kind.RESPONSE_DONE ->
                        if (e.data["interrupted"] == true) {
                            send(mapOf("type" to "interrupted"))
                        }
                    TheStageAgentEvent.Kind.PLAYBACK_STARTED ->
                        send(mapOf("type" to "playback"))
                    TheStageAgentEvent.Kind.TOOL_STARTED -> send(
                        mapOf(
                            "type" to "tool",
                            "name" to e.data["name"],
                            "arguments" to e.data["arguments"],
                        )
                    )
                    TheStageAgentEvent.Kind.ERROR ->
                        send(mapOf("type" to "error", "message" to e.data["message"]))
                    else -> {}
                }
            }
        }
    }

    // The cook taps Back / Next on screen: the model learns the new step
    fun show(step: Int) {
        cook.show(step)
        agent?.set_system_prompt(DefaultTools.voice_system_prompt + kitchen(cook.step))
    }

    fun interrupt() {
        agent?.interrupt()
    }

    suspend fun stop() {
        agent?.stop()
        agent = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        cook.stop()
    }
}
