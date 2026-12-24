// ---------------------------------------------------------------------------
// MethodChannels
// ---------------------------------------------------------------------------
/// Platform-channel names. Android uses the base
/// `thestage_android_sdk`; the iOS counterpart uses `thestage_apple_sdk`.
/// The route suffixes are identical across platforms.
class MethodChannels {
  static const String main = 'thestage_android_sdk';
  static const String progress = 'thestage_android_sdk/progress';
  static const String ttsStream = 'thestage_android_sdk/tts_stream';
  static const String voiceAgentEvents =
      'thestage_android_sdk/voice_agent_events';
  static const String voiceAgentLLMDeltas =
      'thestage_android_sdk/voice_agent_llm_deltas';
  static const String voiceAgentTranscripts =
      'thestage_android_sdk/voice_agent_transcripts';
  static const String voiceAgentVADProbabilities =
      'thestage_android_sdk/voice_agent_vad_probabilities';
  static const String voiceAgentTTSLevels =
      'thestage_android_sdk/voice_agent_tts_levels';
  static const String voiceAgentPorts =
      'thestage_android_sdk/voice_agent_ports';
  static const String voiceAgentNodes =
      'thestage_android_sdk/voice_agent_nodes';
  static const String asrEngineEvents =
      'thestage_android_sdk/asr_engine_events';
  static const String asrEngineTurns =
      'thestage_android_sdk/asr_engine_turns';
  static const String asrEngineTranscripts =
      'thestage_android_sdk/asr_engine_transcripts';
  static const String asrEnginePartials =
      'thestage_android_sdk/asr_engine_partials';
  static const String asrEngineVADProbabilities =
      'thestage_android_sdk/asr_engine_vad_probabilities';
  static const String logs = 'thestage_android_sdk/logs';
  static const String npuSession = 'thestage_android_sdk/npu_session';
}

// ---------------------------------------------------------------------------
// MethodRoute
// ---------------------------------------------------------------------------
/// Method-route names. The cross-platform routes match the iOS
/// `MethodRoute` constants exactly. The `android*` block at the bottom
/// are Android-only routes with no iOS equivalent.
class MethodRoute {
  static const String initialize = 'initialize';
  static const String startModel = 'start_model';
  static const String stopModel = 'stop_model';

  static const String listComponents = 'list_components';
  static const String loadComponents = 'load_components';
  static const String unloadComponents = 'unload_components';
  static const String bundledEnginePath = 'get_bundled_engine_path';

  static const String memoryFootprint = 'memory_footprint';

  // Model lifecycle.
  static const String installedModels = 'installed_models';
  static const String availableUpdates = 'available_updates';
  static const String updateAvailable = 'update_available';
  static const String removeModel = 'remove_model';
  static const String verifyModel = 'verify_model';
  static const String repairModel = 'repair_model';
  static const String maintainModels = 'maintain_models';
  static const String resetModels = 'reset_models';

  // Voices cloned on the device.
  static const String cloneVoice = 'clone_voice';
  static const String clonedVoices = 'cloned_voices';
  static const String deleteClonedVoice = 'delete_cloned_voice';
  static const String renameClonedVoice = 'rename_cloned_voice';
  static const String importVoice = 'import_voice';

  static const String infer = 'infer';
  static const String startStream = 'start_stream';
  static const String send = 'send';
  static const String flush = 'flush';
  static const String finishStream = 'finish_stream';
  static const String stopStream = 'stop_stream';

  // Push input INTO a live infer_stream session (Nemotron
  // diarization / multispeaker). Distinct from the routes above,
  // which drive push streams by stream_id.
  static const String streamAppend = 'stream_append';
  static const String streamFinish = 'stream_finish';
  static const String streamCancel = 'stream_cancel';

  static const String audioStart = 'audio_start';
  static const String audioEnqueue = 'audio_enqueue';
  static const String audioPause = 'audio_pause';
  static const String audioResume = 'audio_resume';
  static const String audioDrain = 'audio_drain';
  static const String audioStop = 'audio_stop';

  static const String voiceAgentStart = 'voice_agent.start';
  static const String voiceAgentStop = 'voice_agent.stop';
  static const String voiceAgentInterrupt = 'voice_agent.interrupt';
  static const String voiceAgentSay = 'voice_agent.say';
  static const String voiceAgentSetVoice = 'voice_agent.set_voice';
  static const String voiceAgentClearHistory =
      'voice_agent.clear_history';
  static const String voiceAgentUpdateInterruptConfig =
      'voice_agent.update_interrupt_config';
  static const String voiceAgentEnrollSpeaker =
      'voice_agent.enroll_speaker';
  static const String voiceAgentBeginListening =
      'voice_agent.begin_listening';
  static const String voiceAgentSendNodePort =
      'voice_agent.send_node_port';
  static const String voiceAgentPublishNodeEvent =
      'voice_agent.publish_node_event';
  static const String voiceAgentSendRequest =
      'voice_agent.send_request';
  static const String voiceAgentSetSystemPrompt =
      'voice_agent.set_system_prompt';

  static const String asrEngineStart = 'asr_engine.start';
  static const String asrEngineStop = 'asr_engine.stop';

  static const String screenRecorderIsRecording =
      'screen_recorder.is_recording';
  static const String screenRecorderStart = 'screen_recorder.start';
  static const String screenRecorderStop = 'screen_recorder.stop';

  // Android-only routes (no iOS equivalent).
  static const String androidPrefetchModel = 'prefetch_model';
  static const String androidCheckModelAvailability =
      'check_model_availability';
  static const String androidCancelStartModel = 'cancel_start_model';
  static const String androidNpuSessionState = 'npu_session_state';
  static const String androidDebugEndNpuSession = 'debug_end_npu_session';
}
