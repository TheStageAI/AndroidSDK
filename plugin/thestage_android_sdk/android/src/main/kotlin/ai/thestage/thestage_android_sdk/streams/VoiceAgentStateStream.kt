package ai.thestage.thestage_android_sdk.streams

import ai.thestage.qlip.models.llm.tools.Tool
import ai.thestage.qlip.voice_agent.AudioSink
import ai.thestage.qlip.voice_agent.AudioSource
import ai.thestage.qlip.voice_agent.InterruptTrigger
import ai.thestage.qlip.voice_agent.SlidingWindowMemory
import ai.thestage.qlip.voice_agent.TheStageAgentCapabilities
import ai.thestage.qlip.voice_agent.TheStageAgentConfig
import ai.thestage.qlip.voice_agent.TheStageVoiceAgent
import ai.thestage.qlip.voice_agent.graph.InterruptMode
import ai.thestage.qlip.voice_agent.graph.TheStageAgentState
import ai.thestage.qlip.voice_agent.graph.TurnEndMode
import ai.thestage.qlip.voice_agent.graph.TurnStartMode
import ai.thestage.thestage_android_sdk.internal.__parse_devices
import ai.thestage.thestage_android_sdk.internal.__parse_embedding
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ----------------------------------------------------------------------
// VoiceAgentStateStream
// ----------------------------------------------------------------------
/**
 * EventChannel stream handler backing the main
 * `voice_agent_events` channel. Owns the
 * [TheStageVoiceAgent] instance, bridges its `events` flow
 * onto the Dart sink, and binds/unbinds the three
 * broadcast taps ([VoiceAgentBroadcastStream]) over the
 * agent's lifetime. Mirrors Swift's `VoiceAgentStateStream`.
 */
class VoiceAgentStateStream(
    private val __scope: CoroutineScope,
) : EventChannel.StreamHandler {

    // Private Attributes
    // ------------------------------------------------------------------
    private var __event_sink: EventChannel.EventSink? = null
    private var __agent: TheStageVoiceAgent? = null
    private var __event_job: Job? = null
    private val __taps:
        MutableList<VoiceAgentBroadcastStream> =
            mutableListOf()
    private val __bridge_nodes:
        MutableList<FlutterBridgeNode> = mutableListOf()
    private var __nodes_channel: MethodChannel? = null
    private var __port_stream: VoiceAgentPortStream? = null

    // Public Attributes
    // ------------------------------------------------------------------
    val has_sink: Boolean get() = __event_sink != null
    val agent: TheStageVoiceAgent? get() = __agent
    val bridge_nodes: List<FlutterBridgeNode> get() = __bridge_nodes

    // Public Methods
    // ------------------------------------------------------------------
    fun register_tap(tap: VoiceAgentBroadcastStream) {
        __taps.add(tap)
        __agent?.let { tap.bind(it) }
    }

    /** Wire the custom-node method channel + the port multiplexer so
     *  `extra_nodes` and their ports can bridge to Dart. */
    fun configure(
        nodes_channel: MethodChannel,
        port_stream: VoiceAgentPortStream,
    ) {
        __nodes_channel = nodes_channel
        __port_stream = port_stream
    }

    // EventChannel.StreamHandler
    // ------------------------------------------------------------------
    override fun onListen(
        arguments: Any?,
        events: EventChannel.EventSink?
    ) {
        __event_sink = events
    }

    override fun onCancel(arguments: Any?) {
        __event_job?.cancel()
        __event_job = null
        __event_sink = null
    }

    // Lifecycle
    // ------------------------------------------------------------------
    /** Start the agent and return its capabilities payload
     *  ([TheStageAgentCapabilities.to_map]). A failed start leaves
     *  nothing running. */
    suspend fun start(config: Map<String, Any?>): Map<String, Any?> {
        // Tear down any agent still running so we never have two live
        // graphs capturing the mic at once - two graphs means two ASR
        // nodes transcribing the same utterance, i.e. doubled replies.
        if (__agent != null) stop()

        val agent_config = __parse_config(config)
        val agent = TheStageVoiceAgent(config = agent_config)
        __agent = agent

        for (tap in __taps) tap.bind(agent)

        val sink = __event_sink
        __event_job = __scope.launch(Dispatchers.Default) {
            agent.events.collect { event ->
                val dict = mutableMapOf<String, Any?>(
                    "kind" to event.kind.raw,
                )
                for ((k, v) in event.data) dict[k] = v
                withContext(Dispatchers.Main) {
                    try {
                        sink?.success(dict)
                    } catch (_: Throwable) {}
                }
            }
        }

        try {
            agent.start()
        } catch (e: Throwable) {
            stop()
            throw e
        }
        __port_stream?.bind(agent)
        return capabilities_payload()
    }

    /** Capabilities of the running agent (all `false` with reasons
     *  when none runs). */
    fun capabilities_payload(): Map<String, Any?> =
        (__agent?.capabilities ?: TheStageAgentCapabilities.EMPTY)
            .to_map()

    suspend fun stop() {
        __event_job?.cancel()
        __event_job = null
        for (tap in __taps) tap.unbind()
        __port_stream?.unbind()
        __agent?.stop()
        __agent = null
        __bridge_nodes.clear()
    }

    fun interrupt() {
        __agent?.interrupt()
    }

    suspend fun say(text: String) {
        __agent?.say(text)
    }

    /** Any subset of [voice_id] / [voice_dir] / [language]; `null`
     *  keeps the current value. */
    suspend fun set_voice(
        voice_id: String?,
        voice_dir: String?,
        language: String?,
    ) {
        __agent?.set_voice(
            voice_id = voice_id,
            voice_dir = voice_dir,
            language = language,
        )
    }

    fun set_system_prompt(prompt: String) {
        __agent?.set_system_prompt(prompt)
    }

    fun clear_history() {
        __agent?.clear_history()
    }

    fun update_interrupt_config(
        min_speech_ms: Int?,
        min_playback_ms: Int?,
        mode: InterruptTrigger?,
        onset_ms: Int?,
        threshold: Double?,
    ) {
        __agent?.update_interrupt_config(
            min_speech_ms = min_speech_ms,
            min_playback_ms = min_playback_ms,
            mode = mode,
            onset_ms = onset_ms,
            threshold = threshold,
        )
    }

    /** Set or clear the enrolled speaker embedding on the live agent. */
    suspend fun enroll_speaker(embedding: DoubleArray?) {
        __agent?.enroll_speaker(embedding)
    }

    /** Open the mic + begin listening after an `auto_listen=false`
     *  start (deferred-mic). No-op if already listening. */
    suspend fun begin_listening() {
        __agent?.begin_listening()
    }

    /** Send a value onto a custom node's named port and register the
     *  reverse forward so the node's emissions reach Dart. */
    fun send_node_port(
        node_id: String,
        port: String,
        value: String,
    ) {
        val node =
            __bridge_nodes.firstOrNull { it.id == node_id } ?: return
        __port_stream?.register_node_port_forward(node, port)
        node.send_port(port, value)
    }

    fun publish_node_event(
        node_id: String,
        event: Map<String, Any?>,
    ) {
        val node =
            __bridge_nodes.firstOrNull { it.id == node_id } ?: return
        node.publish_bus_event(event)
    }

    fun send_request(text: String) {
        __agent?.send_request(text)
    }


    // Private Methods
    // ------------------------------------------------------------------
    private fun __parse_config(
        dict: Map<String, Any?>
    ): TheStageAgentConfig {
        val provider_type =
            dict["llm_provider"] as? String
                ?: "openai_compatible"

        var config = TheStageAgentConfig(
            vad = dict["vad"] as? String
                ?: "TheStageAI/silero-vad",
            stt = dict["stt"] as? String
                ?: "TheStageAI/thewhisper-large-v3-turbo",
            // Absent `tts` -> null (transcription-only). Apps that
            // speak always send it, so this is a no-op for them.
            tts = dict["tts"] as? String,
            wake_word = dict["wake_word"] as? String,
            llm_provider = provider_type,
            // Local engines path (on-device LLM) — distinct from the
            // OpenAI-compatible model name below.
            llm = dict["llm"] as? String,
            llm_model = dict["llm_model"] as? String
                ?: "gpt-4o-mini",
            llm_endpoint = dict["llm_endpoint"] as? String
                ?: "https://api.openai.com/v1/chat/completions",
            llm_api_key = dict["llm_api_key"] as? String ?: "",
        )

        // Built-in tools of the on-device LLM (Apple's mapping):
        // none|off|false, web|live, phone, voice|all|true; absent
        // = voice. An OpenAI-compatible endpoint gets none.
        config = config.copy(
            llm_tools = TheStageAgentConfig.llm_tools_of(
                dict["llm_tools"]
            )
        )
        // Absent: the default, DefaultTools.voice_system_prompt.
        (dict["system_prompt"] as? String)?.let {
            config = config.copy(system_prompt = it)
        }
        __as_int(dict["max_tokens"])?.let {
            config = config.copy(max_tokens = it)
        }
        __as_double(dict["temperature"])?.let {
            config = config.copy(temperature = it)
        }

        (dict["tts_voice"] as? String)?.let {
            config = config.copy(tts_voice = it)
        }
        (dict["tts_voice_dir"] as? String)
            ?.takeIf { it.isNotEmpty() }
            ?.let { config = config.copy(tts_voice_dir = it) }
        (dict["tts_language"] as? String)
            ?.takeIf { it.isNotEmpty() }
            ?.let { config = config.copy(tts_language = it) }
        // Text between these tags is shown, not spoken (`*`: any).
        (dict["unspoken_tags"] as? List<*>)?.let { tags ->
            config = config.copy(
                unspoken_tags = tags.filterIsInstance<String>()
            )
        }
        (dict["require_full_stack"] as? Boolean)?.let {
            config = config.copy(require_full_stack = it)
        }
        __as_double(dict["vad_threshold"])?.let {
            config = config.copy(vad_threshold = it)
        }
        __as_int(dict["silence_timeout_ms"])?.let {
            config = config.copy(silence_timeout_ms = it)
        }
        (dict["interrupt_mode"] as? String)?.let {
            config = config.copy(
                interrupt_mode = __parse_interrupt_mode(it)
            )
        }
        // Legacy control: `allow_interruptions` is now a computed
        // property of `interrupt_mode` on the config. Preserve the
        // wire flag by mapping false -> NONE (interruptions off).
        // Applied after the explicit `interrupt_mode` parse so an
        // explicit "off" wins over a mode set in the same call.
        if ((dict["allow_interruptions"] as? Boolean) == false) {
            config = config.copy(interrupt_mode = InterruptMode.NONE)
        }
        __as_double(dict["interrupt_threshold"])?.let {
            config = config.copy(interrupt_threshold = it)
        }
        __as_int(dict["interrupt_min_speech_ms"])?.let {
            config = config.copy(interrupt_min_speech_ms = it)
        }
        __as_int(dict["interrupt_onset_ms"])?.let {
            config = config.copy(interrupt_onset_ms = it)
        }
        __as_int(dict["interrupt_min_playback_ms"])?.let {
            config =
                config.copy(interrupt_min_playback_ms = it)
        }
        __as_int(dict["interrupt_initial_lockout_ms"])?.let {
            config =
                config.copy(interrupt_initial_lockout_ms = it)
        }
        __as_int(dict["interrupt_thinking_lockout_ms"])?.let {
            config =
                config.copy(interrupt_thinking_lockout_ms = it)
        }
        __as_int(dict["interrupt_post_tool_lockout_ms"])?.let {
            config =
                config.copy(interrupt_post_tool_lockout_ms = it)
        }
        __as_int(dict["pre_roll_ms"])?.let {
            config = config.copy(pre_roll_ms = it)
        }
        (dict["aec_enabled"] as? Boolean)?.let {
            config = config.copy(aec_enabled = it)
        }
        (dict["speculative_whisper"] as? Boolean)?.let {
            config = config.copy(speculative_whisper = it)
        }
        (dict["asr_streaming"] as? Boolean)?.let {
            config = config.copy(asr_streaming = it)
        }
        __as_int(dict["asr_partial_interval_ms"])?.let {
            config = config.copy(asr_partial_interval_ms = it)
        }
        (dict["debug_timeline"] as? Boolean)?.let {
            config = config.copy(debug_timeline = it)
        }
        // `component_offload` is intentionally NOT parsed here — the
        // STT/TTS-LLM memory swap is an internal, not-yet-validated
        // optimization kept on the SDK config for tests only, not an
        // advertised public config surface.
        // Undocumented TTS stream overrides — both default true in
        // the agent config; parsed only so a power user can flip
        // them, not advertised in the public config surface.
        (dict["tts_realtime_gate"] as? Boolean)?.let {
            config = config.copy(tts_realtime_gate = it)
        }
        (dict["tts_chained_chunks"] as? Boolean)?.let {
            config = config.copy(tts_chained_chunks = it)
        }
        // Wire key stays `ww_threshold` (matches iOS's over-the-wire
        // contract); the native field is `ww_threshold_score`.
        __as_double(dict["ww_threshold"])?.let {
            config = config.copy(ww_threshold_score = it)
        }
        __as_int(dict["conversation_timeout_sec"])?.let {
            config = config.copy(conversation_timeout_sec = it)
        }
        (dict["stt_language"] as? String)?.let {
            config = config.copy(stt_language = it)
        }

        (dict["vad_device"] as? String)?.let {
            config = config.copy(vad_device = it)
        }
        (dict["stt_device"] as? String)?.let {
            config = config.copy(stt_device = it)
        }
        (dict["tts_device"] as? String)?.let {
            config = config.copy(tts_device = it)
        }
        (dict["ww_device"] as? String)?.let {
            config = config.copy(ww_device = it)
        }
        __parse_devices(dict["stt_devices"])?.let {
            config = config.copy(stt_devices = it)
        }
        __parse_devices(dict["tts_devices"])?.let {
            config = config.copy(tts_devices = it)
        }

        (dict["stt_revision"] as? String)?.let {
            config = config.copy(stt_revision = it)
        }
        (dict["tts_revision"] as? String)?.let {
            config = config.copy(tts_revision = it)
        }
        (dict["vad_revision"] as? String)?.let {
            config = config.copy(vad_revision = it)
        }
        (dict["ww_revision"] as? String)?.let {
            config = config.copy(ww_revision = it)
        }
        (dict["llm_revision"] as? String)?.let {
            config = config.copy(llm_revision = it)
        }
        // Devices: absent or "" = best available for the model on
        // this SoC (the SDK default); "npu" / "cpu" constrain it.
        (dict["llm_device"] as? String)?.let {
            config = config.copy(llm_device = it)
        }
        // The local LLM's context (0 / absent: the bundle's), and the
        // history window: the last `memory_turns` user + assistant
        // turn pairs go to the LLM (Kotlin: `chat_memory`).
        __as_int(dict["llm_n_ctx"])?.let {
            config = config.copy(llm_n_ctx = it)
        }
        // Speculative decoding of the local LLM (null: the bundle's
        // choice). Swift's key name; the start config's `use_mtp`.
        (dict["speculative_decoding"] as? Boolean)?.let {
            config = config.copy(speculative_decoding = it)
        }
        __as_int(dict["memory_turns"])?.takeIf { it > 0 }?.let {
            config = config.copy(
                chat_memory = SlidingWindowMemory(max_turns = it)
            )
        }

        // VAD / endpointing extras.
        __as_int(dict["vad_onset_ms"])?.let {
            config = config.copy(vad_onset_ms = it)
        }
        __as_int(dict["max_accumulation_ms"])?.let {
            config = config.copy(max_accumulation_ms = it)
        }

        // Turn detection (endpointing strategy + DNN smart-turn knobs).
        // `turn_start_mode` gates leaving `sleeping`; `turn_end_mode`
        // (legacy alias `turn_detection_mode`) selects the endpointer.
        (dict["turn_start_mode"] as? String)?.let {
            config = config.copy(
                turn_start_mode = TurnStartMode.parse(it)
            )
        }
        (dict["turn_end_mode"] as? String
            ?: dict["turn_detection_mode"] as? String)?.let {
            config = config.copy(turn_end_mode = TurnEndMode.parse(it))
        }
        (dict["turn_detector"] as? String)?.let {
            config = config.copy(turn_detector = it)
        }
        (dict["turn_detector_device"] as? String)?.let {
            config = config.copy(turn_detector_device = it)
        }
        (dict["turn_detector_revision"] as? String)?.let {
            config = config.copy(turn_detector_revision = it)
        }
        __as_double(dict["turn_eot_threshold"])?.let {
            config = config.copy(turn_eot_threshold = it)
        }
        __as_int(dict["turn_eot_confirm_count"])?.let {
            config = config.copy(turn_eot_confirm_count = it)
        }
        __as_double(dict["turn_eot_high_confidence"])?.let {
            config = config.copy(turn_eot_high_confidence = it)
        }
        __as_int(dict["turn_pause_trigger_ms"])?.let {
            config = config.copy(turn_pause_trigger_ms = it)
        }
        __as_int(dict["turn_reeval_interval_ms"])?.let {
            config = config.copy(turn_reeval_interval_ms = it)
        }
        __as_int(dict["turn_max_silence_ms"])?.let {
            config = config.copy(turn_max_silence_ms = it)
        }
        __as_int(dict["turn_window_ms"])?.let {
            config = config.copy(turn_window_ms = it)
        }
        __as_int(dict["turn_min_speech_ms"])?.let {
            config = config.copy(turn_min_speech_ms = it)
        }
        __as_int(dict["turn_asr_silence_hangover_ms"])?.let {
            config = config.copy(turn_asr_silence_hangover_ms = it)
        }

        // Speaker identification (gating + enrollment).
        (dict["speaker_id"] as? String)?.let {
            config = config.copy(speaker_id = it)
        }
        (dict["speaker_id_device"] as? String)?.let {
            config = config.copy(speaker_id_device = it)
        }
        // The app sends this and it was being dropped here, so
        // the Kotlin default won and the speaker model resolved
        // its pinned commit no matter what the app asked for --
        // silently, because a missing key is indistinguishable
        // from an unset one.
        (dict["speaker_id_revision"] as? String)?.let {
            config = config.copy(speaker_id_revision = it)
        }
        __as_double(dict["speaker_similarity_threshold"])?.let {
            config = config.copy(speaker_similarity_threshold = it)
        }
        __parse_embedding(dict["enrolled_speaker_embedding"])?.let {
            config = config.copy(enrolled_speaker_embedding = it)
        }
        (dict["auto_listen"] as? Boolean)?.let {
            config = config.copy(auto_listen = it)
        }

        // AEC tuning (the voice apps' sliders). Both are plain
        // TheStageAgentConfig fields; absent keys keep the SDK
        // defaults.
        __as_int(dict["aec_warmup_ms"])?.let {
            config = config.copy(aec_warmup_ms = it)
        }
        __as_int(dict["aec_playback_gate_tail_ms"])?.let {
            config = config.copy(aec_playback_gate_tail_ms = it)
        }

        // The app's own tools, run in Dart: each call goes over the
        // nodes channel (`voice_agent.tool_call`) and the handler's
        // string is what the model reads. Like the Kotlin field,
        // they replace the `llm_tools` preset.
        (dict["tools"] as? List<*>)?.let { list ->
            config = config.copy(tools = __parse_tools(list))
        }

        // File audio instead of mic / speaker, for scripted runs:
        // {kind: 'file', path, lead_ms?} hears a WAV, {kind: 'file',
        // path} records the speech to a WAV.
        __parse_audio_source(dict["audio_source"])?.let {
            config = config.copy(audio_source = it)
        }
        __parse_audio_sink(dict["audio_sink"])?.let {
            config = config.copy(audio_sink = it)
        }

        // Custom graph nodes bridged to Dart. Each descriptor becomes a
        // FlutterBridgeNode forwarding its lifecycle over the nodes
        // channel. Only wired when the plugin supplied that channel.
        __bridge_nodes.clear()
        val nodes_channel = __nodes_channel
        if (nodes_channel != null) {
            @Suppress("UNCHECKED_CAST")
            val descs =
                dict["extra_nodes"] as? List<Map<String, Any?>>
            if (descs != null) {
                val parsed = mutableListOf<FlutterBridgeNode>()
                for (desc in descs) {
                    val id = desc["id"] as? String ?: continue
                    parsed.add(
                        FlutterBridgeNode(
                            id,
                            __parse_agent_states(desc["run_when"]),
                            nodes_channel,
                        )
                    )
                }
                __bridge_nodes.addAll(parsed)
                config = config.copy(extra_nodes = parsed)
            }
        }

        return config
    }

    private fun __parse_tools(list: List<*>): List<Tool> =
        list.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val name = m["name"] as? String ?: return@mapNotNull null
            @Suppress("UNCHECKED_CAST")
            val params = m["parameters"] as? Map<String, Any?>
                ?: mapOf(
                    "type" to "object",
                    "properties" to emptyMap<String, Any?>(),
                )
            Tool(
                name = name,
                description = m["description"] as? String ?: "",
                parameters = params,
                execute = { call -> __call_dart_tool(call.name,
                    call.arguments) },
            )
        }

    /** Run a tool's Dart handler; its string goes to the model. */
    private suspend fun __call_dart_tool(
        name: String,
        arguments: Map<String, Any?>,
    ): String {
        val channel = __nodes_channel
            ?: return __tool_error("no Dart handler")
        val reply = CompletableDeferred<String>()
        withContext(Dispatchers.Main) {
            channel.invokeMethod(
                "voice_agent.tool_call",
                mapOf("name" to name, "arguments" to arguments),
                object : MethodChannel.Result {
                    override fun success(result: Any?) {
                        reply.complete(result?.toString() ?: "")
                    }
                    override fun error(
                        code: String,
                        message: String?,
                        details: Any?,
                    ) {
                        reply.complete(__tool_error(message ?: code))
                    }
                    override fun notImplemented() {
                        reply.complete(__tool_error("no Dart handler"))
                    }
                },
            )
        }
        return reply.await()
    }

    private fun __tool_error(message: String): String =
        org.json.JSONObject(
            mapOf("ok" to false, "error" to message)
        ).toString()

    private fun __parse_audio_source(v: Any?): AudioSource? {
        val m = v as? Map<*, *> ?: return null
        val kind = m["kind"] as? String
        require(kind == "file") {
            "audio_source kind must be 'file' (got $kind)"
        }
        val path = m["path"] as? String
        require(!path.isNullOrEmpty()) { "audio_source needs a path" }
        return WavFileAudioSource(
            path, lead_ms = __as_int(m["lead_ms"]) ?: 0,
        )
    }

    private fun __parse_audio_sink(v: Any?): AudioSink? {
        val m = v as? Map<*, *> ?: return null
        val kind = m["kind"] as? String
        require(kind == "file") {
            "audio_sink kind must be 'file' (got $kind)"
        }
        val path = m["path"] as? String
        require(!path.isNullOrEmpty()) { "audio_sink needs a path" }
        return WavFileAudioSink(path)
    }

    private fun __as_int(v: Any?): Int? = when (v) {
        is Int -> v
        is Long -> v.toInt()
        is Number -> v.toInt()
        else -> null
    }

    private fun __as_double(v: Any?): Double? = when (v) {
        is Double -> v
        is Float -> v.toDouble()
        is Int -> v.toDouble()
        is Number -> v.toDouble()
        else -> null
    }

    /**
     * Parse the wire interrupt-mode string into [InterruptMode]. Accepts
     * BOTH the legacy trigger strings (`none` / `speech_only` /
     * `wake_word`) and the five new mode strings, so old and new callers
     * both work. Mirrors iOS's `__parse_interrupt_mode`.
     */
    private fun __parse_interrupt_mode(value: String): InterruptMode =
        when (value) {
            "none" -> InterruptMode.NONE
            "vad", "speech_only" -> InterruptMode.VAD
            "vad_wake_word", "wake_word" ->
                InterruptMode.VAD_WAKE_WORD
            "vad_speaker_id" -> InterruptMode.VAD_SPEAKER_ID
            "vad_speaker_id_wake_word" ->
                InterruptMode.VAD_SPEAKER_ID_WAKE_WORD
            else -> InterruptMode.VAD
        }

    /** Parse a `run_when` string list into agent states (unknown names
     *  dropped). Mirrors iOS's `__parse_agent_states`. */
    private fun __parse_agent_states(
        value: Any?,
    ): Set<TheStageAgentState> {
        val list = value as? List<*> ?: return emptySet()
        return list.mapNotNull { raw ->
            (raw as? String)?.let { s ->
                TheStageAgentState.entries.firstOrNull { it.raw == s }
            }
        }.toSet()
    }
}
