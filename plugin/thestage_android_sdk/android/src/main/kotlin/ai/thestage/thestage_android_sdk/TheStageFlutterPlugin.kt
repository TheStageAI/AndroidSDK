package ai.thestage.thestage_android_sdk

import ai.thestage.qlip.TheStageAI
import ai.thestage.qlip.audio.AudioStreamPlayer
import ai.thestage.thestage_android_sdk.handlers.__handle_audio_drain
import ai.thestage.thestage_android_sdk.handlers.__handle_audio_enqueue
import ai.thestage.thestage_android_sdk.handlers.__handle_audio_pause
import ai.thestage.thestage_android_sdk.handlers.__handle_clone_voice
import ai.thestage.thestage_android_sdk.handlers.__handle_import_voice
import ai.thestage.thestage_android_sdk.handlers.__handle_cloned_voices
import ai.thestage.thestage_android_sdk.handlers.__handle_delete_cloned_voice
import ai.thestage.thestage_android_sdk.handlers.__handle_rename_cloned_voice
import ai.thestage.thestage_android_sdk.handlers.__handle_audio_resume
import ai.thestage.thestage_android_sdk.handlers.__handle_audio_start
import ai.thestage.thestage_android_sdk.handlers.__handle_audio_stop
import ai.thestage.thestage_android_sdk.handlers.__handle_available_updates
import ai.thestage.thestage_android_sdk.handlers.__handle_bundled_engine_path
import ai.thestage.thestage_android_sdk.handlers.__handle_cancel_start_model
import ai.thestage.thestage_android_sdk.handlers.__handle_check_model_availability
import ai.thestage.thestage_android_sdk.handlers.ASRNodeEngineHandlers
import ai.thestage.thestage_android_sdk.handlers.__handle_asr_engine_start
import ai.thestage.thestage_android_sdk.handlers.__handle_asr_engine_stop
import ai.thestage.thestage_android_sdk.handlers.__handle_finish_stream
import ai.thestage.thestage_android_sdk.handlers.__handle_flush_stream
import ai.thestage.thestage_android_sdk.handlers.__handle_infer
import ai.thestage.thestage_android_sdk.handlers.__handle_debug_end_npu_session
import ai.thestage.thestage_android_sdk.handlers.__handle_npu_session_state
import ai.thestage.thestage_android_sdk.handlers.__handle_initialize
import ai.thestage.thestage_android_sdk.handlers.__handle_installed_models
import ai.thestage.thestage_android_sdk.handlers.__handle_list_components
import ai.thestage.thestage_android_sdk.handlers.__handle_load_components
import ai.thestage.thestage_android_sdk.handlers.__handle_memory_footprint
import ai.thestage.thestage_android_sdk.handlers.__handle_prefetch_model
import ai.thestage.thestage_android_sdk.handlers.__handle_remove_model
import ai.thestage.thestage_android_sdk.handlers.__handle_maintain_models
import ai.thestage.thestage_android_sdk.handlers.__handle_reset_models
import ai.thestage.thestage_android_sdk.handlers.__handle_repair_model
import ai.thestage.thestage_android_sdk.handlers.__handle_screen_recorder_is_recording
import ai.thestage.thestage_android_sdk.handlers.__handle_screen_recorder_start
import ai.thestage.thestage_android_sdk.handlers.__handle_screen_recorder_stop
import ai.thestage.thestage_android_sdk.handlers.__handle_send_stream
import ai.thestage.thestage_android_sdk.handlers.__handle_start_model
import ai.thestage.thestage_android_sdk.handlers.__handle_start_stream
import ai.thestage.thestage_android_sdk.handlers.__handle_stop_model
import ai.thestage.thestage_android_sdk.handlers.__handle_stop_stream
import ai.thestage.thestage_android_sdk.handlers.__handle_stream_append
import ai.thestage.thestage_android_sdk.handlers.__handle_stream_cancel
import ai.thestage.thestage_android_sdk.handlers.__handle_stream_finish
import ai.thestage.thestage_android_sdk.handlers.__handle_unload_components
import ai.thestage.thestage_android_sdk.handlers.__handle_update_available
import ai.thestage.thestage_android_sdk.handlers.__handle_verify_model
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_begin_listening
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_clear_history
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_enroll_speaker
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_interrupt
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_publish_node_event
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_say
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_send_node_port
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_send_request
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_set_system_prompt
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_set_voice
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_start
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_stop
import ai.thestage.thestage_android_sdk.handlers.__handle_voice_agent_update_interrupt_config
import ai.thestage.thestage_android_sdk.internal.MethodChannels
import ai.thestage.thestage_android_sdk.internal.MethodRoute
import ai.thestage.thestage_android_sdk.streams.ASRStreamHandler
import ai.thestage.thestage_android_sdk.streams.DeveloperLogStream
import ai.thestage.thestage_android_sdk.streams.InferStreamHandler
import ai.thestage.thestage_android_sdk.streams.NpuSessionStream
import ai.thestage.thestage_android_sdk.streams.VoiceAgentBroadcastStream
import ai.thestage.thestage_android_sdk.streams.VoiceAgentPortStream
import ai.thestage.thestage_android_sdk.streams.ScreenDemoRecorder
import ai.thestage.thestage_android_sdk.streams.VoiceAgentStateStream
import android.app.Activity
import android.util.Log
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.PluginRegistry
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

// ----------------------------------------------------------------------
// TheStageFlutterPlugin
// ----------------------------------------------------------------------
/**
 * FlutterPlugin entry point for the TheStage AI Android SDK.
 *
 * Mirrors Swift's `TheStageFlutterPlugin`: it owns the
 * channel wiring + route dispatch and delegates each route
 * to a handler extension (in `handlers/`) wired onto the new
 * SDK APIs ([ai.thestage.qlip.TheStageAI],
 * [ai.thestage.qlip.voice_agent.TheStageVoiceAgent],
 * [ai.thestage.qlip.audio.AudioStreamPlayer], and the
 * TTS streamer). The four voice-agent EventChannels and the
 * push/one-shot TTS stream channel are set up here.
 */
class TheStageFlutterPlugin :
    FlutterPlugin,
    ActivityAware,
    MethodChannel.MethodCallHandler,
    EventChannel.StreamHandler {

    // Internal Attributes (shared with handler extensions)
    // ------------------------------------------------------------------
    internal var __app_context: android.content.Context? = null
    internal var __progress_sink: EventChannel.EventSink? = null

    /** Current foreground Activity (null while detached). Used by the
     *  screen recorder to launch the capture-consent dialog. */
    internal var __activity: Activity? = null

    internal var __stream_handler: InferStreamHandler? = null
    internal var __asr_handler: ASRStreamHandler? = null
    internal var __asr_node_engine: ASRNodeEngineHandlers? = null
    internal var __voice_agent_handler: VoiceAgentStateStream? = null

    internal val __audio_players:
        ConcurrentHashMap<String, AudioStreamPlayer> =
            ConcurrentHashMap()

    internal val __scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )

    // In-flight start_model calls keyed by model_name, so
    // cancel_start_model can stop a load the app no longer wants.
    internal val __start_jobs: ConcurrentHashMap<String, Job> =
        ConcurrentHashMap()

    // Private Attributes
    // ------------------------------------------------------------------
    private lateinit var __method_channel: MethodChannel
    private lateinit var __progress_channel: EventChannel
    private lateinit var __tts_channel: EventChannel
    private lateinit var __va_events_channel: EventChannel
    private lateinit var __va_llm_deltas_channel: EventChannel
    private lateinit var __va_transcripts_channel: EventChannel
    private lateinit var __va_vad_probs_channel: EventChannel
    private lateinit var __va_tts_levels_channel: EventChannel
    private lateinit var __va_ports_channel: EventChannel
    private lateinit var __va_nodes_channel: MethodChannel
    private lateinit var __logs_channel: EventChannel
    private lateinit var __npu_channel: EventChannel
    private val __npu_stream = NpuSessionStream()
    private lateinit var __asr_engine_channels: List<EventChannel>

    private var __activity_binding: ActivityPluginBinding? = null

    // Relays the screen-capture consent result to the recorder.
    private val __activity_result_listener =
        PluginRegistry.ActivityResultListener {
            requestCode, resultCode, data ->
            ScreenDemoRecorder.onActivityResult(
                requestCode, resultCode, data
            )
        }

    // FlutterPlugin
    // ------------------------------------------------------------------
    override fun onAttachedToEngine(
        binding: FlutterPlugin.FlutterPluginBinding
    ) {
        __app_context = binding.applicationContext

        __method_channel = MethodChannel(
            binding.binaryMessenger, MethodChannels.MAIN
        )
        __method_channel.setMethodCallHandler(this)

        __progress_channel = EventChannel(
            binding.binaryMessenger, MethodChannels.PROGRESS
        )
        __progress_channel.setStreamHandler(this)

        val stream_handler = InferStreamHandler(__scope)
        __tts_channel = EventChannel(
            binding.binaryMessenger, MethodChannels.TTS_STREAM
        )
        __tts_channel.setStreamHandler(stream_handler)
        __stream_handler = stream_handler
        // Push ASR sessions (Dart `ASRStream`) emit on the same
        // stream channel, keyed by stream_id.
        __asr_handler = ASRStreamHandler(__scope) { stream_handler.sink }

        // Microphone-mode ASR engine (Dart `TSASREngine`): one
        // EventChannel per engine output; Dart may listen before
        // asr_engine.start.
        val asr_engine = ASRNodeEngineHandlers(__scope)
        __asr_node_engine = asr_engine
        __asr_engine_channels = listOf(
            MethodChannels.ASR_ENGINE_TURNS to asr_engine.turns,
            MethodChannels.ASR_ENGINE_TRANSCRIPTS to
                asr_engine.transcripts,
            MethodChannels.ASR_ENGINE_PARTIALS to asr_engine.partials,
            MethodChannels.ASR_ENGINE_VAD_PROBABILITIES to
                asr_engine.vad_probabilities,
            MethodChannels.ASR_ENGINE_EVENTS to asr_engine.events,
        ).map { (name, handler) ->
            EventChannel(binding.binaryMessenger, name).also {
                it.setStreamHandler(handler)
            }
        }

        // Voice-agent state stream backs the main
        // `voice_agent_events` channel and owns the agent;
        // the four broadcast streams tap its flows.
        val va_handler = VoiceAgentStateStream(__scope)
        __va_events_channel = EventChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_EVENTS,
        )
        __va_events_channel.setStreamHandler(va_handler)
        __voice_agent_handler = va_handler

        val llm_deltas = VoiceAgentBroadcastStream(
            scope = __scope,
            agent_provider = { va_handler.agent },
            port = { agent -> agent.llm_deltas },
        )
        __va_llm_deltas_channel = EventChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_LLM_DELTAS,
        )
        __va_llm_deltas_channel.setStreamHandler(llm_deltas)
        va_handler.register_tap(llm_deltas)

        val transcripts = VoiceAgentBroadcastStream(
            scope = __scope,
            agent_provider = { va_handler.agent },
            port = { agent -> agent.transcripts },
        )
        __va_transcripts_channel = EventChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_TRANSCRIPTS,
        )
        __va_transcripts_channel.setStreamHandler(transcripts)
        va_handler.register_tap(transcripts)

        val vad_probs = VoiceAgentBroadcastStream(
            scope = __scope,
            agent_provider = { va_handler.agent },
            port = { agent -> agent.vad_probabilities },
        )
        __va_vad_probs_channel = EventChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_VAD_PROBABILITIES,
        )
        __va_vad_probs_channel.setStreamHandler(vad_probs)
        va_handler.register_tap(vad_probs)

        val tts_levels = VoiceAgentBroadcastStream(
            scope = __scope,
            agent_provider = { va_handler.agent },
            port = { agent -> agent.tts_levels },
        )
        __va_tts_levels_channel = EventChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_TTS_LEVELS,
        )
        __va_tts_levels_channel.setStreamHandler(tts_levels)
        va_handler.register_tap(tts_levels)

        // Port multiplexer: one `{port, value}` stream carrying the
        // built-in channels plus any custom node port. Bound to the
        // agent over its lifetime by the state stream.
        val port_stream = VoiceAgentPortStream(
            __scope,
            { va_handler.agent },
        )
        __va_ports_channel = EventChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_PORTS,
        )
        __va_ports_channel.setStreamHandler(port_stream)

        // Custom-node lifecycle bridge (MethodChannel): FlutterBridgeNode
        // instances forward on_start / on_state / on_event / on_stop to
        // Dart over this channel.
        __va_nodes_channel = MethodChannel(
            binding.binaryMessenger,
            MethodChannels.VOICE_AGENT_NODES,
        )
        va_handler.configure(__va_nodes_channel, port_stream)

        // Developer-log bridge: stream the SDK diagnostics ring to
        // `flutter run` (mirrors the Apple SDK's `logs` channel).
        __logs_channel = EventChannel(
            binding.binaryMessenger, MethodChannels.LOGS
        )
        __logs_channel.setStreamHandler(DeveloperLogStream())

        // NPU session losses and recoveries (Dart
        // `npu_session_events`).
        __npu_channel = EventChannel(
            binding.binaryMessenger, MethodChannels.NPU_SESSION
        )
        __npu_channel.setStreamHandler(__npu_stream)
    }

    override fun onDetachedFromEngine(
        binding: FlutterPlugin.FlutterPluginBinding
    ) {
        // Engine teardown = app quit (graceful exit /
        // swipe-away destroys the activity + engine). Close
        // all active models so the SDK releases its
        // NPU sessions. The app's foreground
        // service keeps the process alive after the UI
        // closes, so without this an NPU session stays
        // allocated into the next launch. Best-effort — a hard OS kill
        // may skip this; backgrounding never reaches here,
        // so background work keeps running.
        try {
            TheStageAI.stop_all_models()
        } catch (e: Exception) {
            Log.w(
                "TheStageFlutterPlugin",
                "stop_all_models on detach failed: " +
                    "${e.message}"
            )
        }
        __method_channel.setMethodCallHandler(null)
        __progress_channel.setStreamHandler(null)
        __tts_channel.setStreamHandler(null)
        __va_events_channel.setStreamHandler(null)
        __va_llm_deltas_channel.setStreamHandler(null)
        __va_transcripts_channel.setStreamHandler(null)
        __va_vad_probs_channel.setStreamHandler(null)
        __va_tts_levels_channel.setStreamHandler(null)
        __va_ports_channel.setStreamHandler(null)
        __va_nodes_channel.setMethodCallHandler(null)
        __logs_channel.setStreamHandler(null)
        __npu_channel.setStreamHandler(null)
        __npu_stream.close()
        for (c in __asr_engine_channels) c.setStreamHandler(null)
        __asr_handler?.cancel_all()
        __asr_handler = null
        // Off the main thread and outside __scope (cancelled below):
        // the engine releases the microphone and its models.
        __asr_node_engine?.let { engine ->
            CoroutineScope(Dispatchers.Default).launch {
                try { engine.stop() } catch (_: Throwable) {}
            }
        }
        __asr_node_engine = null

        for (p in __audio_players.values) {
            try { p.stop() } catch (_: Throwable) {}
        }
        __audio_players.clear()
        __scope.cancel()
    }

    // ActivityAware
    // ------------------------------------------------------------------
    override fun onAttachedToActivity(
        binding: ActivityPluginBinding
    ) {
        __attach_activity(binding)
    }

    override fun onReattachedToActivityForConfigChanges(
        binding: ActivityPluginBinding
    ) {
        __attach_activity(binding)
    }

    override fun onDetachedFromActivityForConfigChanges() {
        __detach_activity()
    }

    override fun onDetachedFromActivity() {
        __detach_activity()
    }

    private fun __attach_activity(binding: ActivityPluginBinding) {
        __detach_activity()
        __activity_binding = binding
        __activity = binding.activity
        binding.addActivityResultListener(__activity_result_listener)
    }

    private fun __detach_activity() {
        __activity_binding?.removeActivityResultListener(
            __activity_result_listener
        )
        __activity_binding = null
        __activity = null
    }

    // EventChannel.StreamHandler (progress)
    // ------------------------------------------------------------------
    override fun onListen(
        arguments: Any?,
        events: EventChannel.EventSink?
    ) {
        __progress_sink = events
    }

    override fun onCancel(arguments: Any?) {
        __progress_sink = null
    }

    // MethodChannel.MethodCallHandler
    // ------------------------------------------------------------------
    override fun onMethodCall(
        call: MethodCall,
        result: MethodChannel.Result
    ) {
        when (call.method) {
            // Lifecycle
            MethodRoute.INITIALIZE ->
                __handle_initialize(call, result)
            MethodRoute.START_MODEL ->
                __handle_start_model(call, result)
            MethodRoute.STOP_MODEL ->
                __handle_stop_model(call, result)

            // Components
            MethodRoute.LIST_COMPONENTS ->
                __handle_list_components(call, result)
            MethodRoute.LOAD_COMPONENTS ->
                __handle_load_components(call, result)
            MethodRoute.UNLOAD_COMPONENTS ->
                __handle_unload_components(call, result)
            MethodRoute.BUNDLED_ENGINE_PATH ->
                __handle_bundled_engine_path(call, result)
            MethodRoute.INSTALLED_MODELS ->
                __handle_installed_models(call, result)
            MethodRoute.AVAILABLE_UPDATES ->
                __handle_available_updates(call, result)
            MethodRoute.UPDATE_AVAILABLE ->
                __handle_update_available(call, result)
            MethodRoute.REMOVE_MODEL ->
                __handle_remove_model(call, result)
            MethodRoute.VERIFY_MODEL ->
                __handle_verify_model(call, result)
            MethodRoute.REPAIR_MODEL ->
                __handle_repair_model(call, result)
            MethodRoute.MAINTAIN_MODELS ->
                __handle_maintain_models(result)
            MethodRoute.RESET_MODELS ->
                __handle_reset_models(result)
            MethodRoute.MEMORY_FOOTPRINT ->
                __handle_memory_footprint(call, result)

            // Voice cloning
            MethodRoute.CLONE_VOICE ->
                __handle_clone_voice(call, result)
            MethodRoute.IMPORT_VOICE ->
                __handle_import_voice(call, result)
            MethodRoute.CLONED_VOICES ->
                __handle_cloned_voices(result)
            MethodRoute.DELETE_CLONED_VOICE ->
                __handle_delete_cloned_voice(call, result)
            MethodRoute.RENAME_CLONED_VOICE ->
                __handle_rename_cloned_voice(call, result)

            // Inference / streaming
            MethodRoute.INFER ->
                __handle_infer(call, result)
            MethodRoute.START_STREAM ->
                __handle_start_stream(call, result)
            MethodRoute.STREAM_APPEND ->
                __handle_stream_append(call, result)
            MethodRoute.STREAM_FINISH ->
                __handle_stream_finish(call, result)
            MethodRoute.STREAM_CANCEL ->
                __handle_stream_cancel(call, result)
            MethodRoute.SEND ->
                __handle_send_stream(call, result)
            MethodRoute.FLUSH ->
                __handle_flush_stream(call, result)
            MethodRoute.FINISH_STREAM ->
                __handle_finish_stream(call, result)
            MethodRoute.STOP_STREAM ->
                __handle_stop_stream(call, result)

            // Audio
            MethodRoute.AUDIO_START ->
                __handle_audio_start(call, result)
            MethodRoute.AUDIO_ENQUEUE ->
                __handle_audio_enqueue(call, result)
            MethodRoute.AUDIO_PAUSE ->
                __handle_audio_pause(call, result)
            MethodRoute.AUDIO_RESUME ->
                __handle_audio_resume(call, result)
            MethodRoute.AUDIO_DRAIN ->
                __handle_audio_drain(call, result)
            MethodRoute.AUDIO_STOP ->
                __handle_audio_stop(call, result)

            // Voice agent
            MethodRoute.VOICE_AGENT_START ->
                __handle_voice_agent_start(call, result)
            MethodRoute.VOICE_AGENT_STOP ->
                __handle_voice_agent_stop(call, result)
            MethodRoute.VOICE_AGENT_INTERRUPT ->
                __handle_voice_agent_interrupt(call, result)
            MethodRoute.VOICE_AGENT_SAY ->
                __handle_voice_agent_say(call, result)
            MethodRoute.VOICE_AGENT_SET_VOICE ->
                __handle_voice_agent_set_voice(call, result)
            MethodRoute.VOICE_AGENT_CLEAR_HISTORY ->
                __handle_voice_agent_clear_history(call, result)
            MethodRoute.VOICE_AGENT_UPDATE_INTERRUPT_CONFIG ->
                __handle_voice_agent_update_interrupt_config(
                    call, result
                )
            MethodRoute.VOICE_AGENT_ENROLL_SPEAKER ->
                __handle_voice_agent_enroll_speaker(call, result)
            MethodRoute.VOICE_AGENT_BEGIN_LISTENING ->
                __handle_voice_agent_begin_listening(call, result)
            MethodRoute.VOICE_AGENT_SEND_NODE_PORT ->
                __handle_voice_agent_send_node_port(call, result)
            MethodRoute.VOICE_AGENT_PUBLISH_NODE_EVENT ->
                __handle_voice_agent_publish_node_event(call, result)
            MethodRoute.VOICE_AGENT_SEND_REQUEST ->
                __handle_voice_agent_send_request(call, result)
            MethodRoute.VOICE_AGENT_SET_SYSTEM_PROMPT ->
                __handle_voice_agent_set_system_prompt(call, result)

            // ASR engine (microphone mode)
            MethodRoute.ASR_ENGINE_START ->
                __handle_asr_engine_start(call, result)
            MethodRoute.ASR_ENGINE_STOP ->
                __handle_asr_engine_stop(call, result)

            MethodRoute.SCREEN_RECORDER_IS_RECORDING ->
                __handle_screen_recorder_is_recording(call, result)
            MethodRoute.SCREEN_RECORDER_START ->
                __handle_screen_recorder_start(call, result)
            MethodRoute.SCREEN_RECORDER_STOP ->
                __handle_screen_recorder_stop(call, result)

            // Android-only routes
            MethodRoute.ANDROID_PREFETCH_MODEL ->
                __handle_prefetch_model(call, result)
            MethodRoute.ANDROID_CHECK_MODEL_AVAILABILITY ->
                __handle_check_model_availability(call, result)
            MethodRoute.ANDROID_CANCEL_START_MODEL ->
                __handle_cancel_start_model(call, result)
            MethodRoute.ANDROID_NPU_SESSION_STATE ->
                __handle_npu_session_state(result)
            MethodRoute.ANDROID_DEBUG_END_NPU_SESSION ->
                __handle_debug_end_npu_session(call, result)

            else -> result.notImplemented()
        }
    }

    internal companion object {
        const val TAG = "TheStageFlutterPlugin"
    }
}
