import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'recipe.dart';

// ---------------------------------------------------------------------------
// Cooking mode: the example behind the tutorial "Hands-free cooking mode
// for a recipe app". Talk with busy hands ("next step", "set a timer for
// 8 minutes", "how much butter for 6?"), it answers out loud, talk over
// it to interrupt. The screen shows the current step, the timer, the
// conversation, the tool calls and the agent's state.
//
// The same agent with the same three tools of the app, two ways:
//   * default: from Kotlin (android/.../CookingAgent.kt, the Kotlin tab
//     of the tutorial);
//   * --dart-define=AGENT=dart: from Dart, the tools in lib/recipe.dart
//     (the Flutter tab).
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
const _llm = String.fromEnvironment(
  'LLM',
  defaultValue: 'TheStageAI/LFM3-1.7B',
);
const _voice = String.fromEnvironment('VOICE', defaultValue: 'dave');
const _kotlin = String.fromEnvironment('AGENT', defaultValue: 'kotlin') != 'dart';

// The Kotlin agent (MainActivity.kt + CookingAgent.kt)
const _native = MethodChannel('tutor_voice_assistant/agent');
const _native_events = EventChannel('tutor_voice_assistant/events');

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Cooking mode',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.indigo),
        useMaterial3: true,
      ),
      home: const AssistantScreen(),
    ),
  );
}

// Thinking is off, but LFM3 can still write some (a stray </think> or
// an unclosed <think>): never show it.
String strip_thinking(String s) {
  var t = s;
  final end = t.lastIndexOf('</think>');
  if (end >= 0) t = t.substring(end + '</think>'.length);
  final start = t.indexOf('<think>');
  if (start >= 0) t = t.substring(0, start);
  return t.trim();
}

class Bubble {
  final bool user;
  String text;
  bool interrupted = false;
  Bubble(this.user, this.text);
}

class AssistantScreen extends StatefulWidget {
  const AssistantScreen({super.key});

  @override
  State<AssistantScreen> createState() => _AssistantScreenState();
}

class _AssistantScreenState extends State<AssistantScreen> {
  final agent = TSVoiceAgent();
  // the Flutter tab's recipe state and tools
  late final Cooking cooking = Cooking(lemonSpaghetti, () => setState(() {
        step = cooking.step;
        timer_left = cooking.timer_left;
      }));
  final chat = <Bubble>[];
  final tool_calls = <String>[];
  String status = 'idle';
  int step = 0;
  int? timer_left;
  bool _running = false;
  bool _starting = false;
  bool _initialized = false;
  String? _error;
  StreamSubscription? _native_sub;
  final _scroll = ScrollController();
  // turn latency: the end of the cook's turn to the first sound
  DateTime? _heard_at;
  int? latency_ms;

  @override
  void initState() {
    super.initState();
    // Step 3: show the conversation. Subscribe before start().
    if (_kotlin) {
      _native_sub = _native_events.receiveBroadcastStream().listen(
            (m) => _on_native(Map<String, dynamic>.from(m as Map)),
          );
    } else {
      listen(agent);
    }
  }

  @override
  void dispose() {
    _native_sub?.cancel();
    super.dispose();
  }

  // chat.addUser / chat.appendAssistant / chat.markInterrupted of the
  // tutorial
  void add_user(String text) {
    _heard_at = DateTime.now();
    setState(() => chat.add(Bubble(true, text)));
    _to_bottom();
  }

  void _to_bottom() => WidgetsBinding.instance.addPostFrameCallback((_) {
        if (_scroll.hasClients) {
          _scroll.jumpTo(_scroll.position.maxScrollExtent);
        }
      });

  void _first_sound() {
    final t = _heard_at;
    if (t == null) return;
    _heard_at = null;
    final ms = DateTime.now().difference(t).inMilliseconds;
    debugPrint('turn_latency_ms=$ms');
    setState(() => latency_ms = ms);
  }

  void append_assistant(String delta) => setState(() {
        if (chat.isEmpty || chat.last.user) {
          chat.add(Bubble(false, delta));
        } else {
          chat.last.text += delta;
        }
        _to_bottom();
      });

  void mark_interrupted() => setState(() {
        if (chat.isNotEmpty && !chat.last.user) chat.last.interrupted = true;
      });

  // The Flutter tab: the plugin's agent
  void listen(TSVoiceAgent agent) {
    agent.transcripts.listen(add_user);
    agent.llm_deltas.listen(append_assistant);
    agent.events.listen((e) {
      // iOS nests data, Android is flat
      final d = (e['data'] as Map?) ?? e;
      if (e['kind'] == 'state_changed') {
        setState(() => status = '${d['state']}');
      }
      // Step 4: show that the reply was cut
      if (e['kind'] == 'response_done' && d['interrupted'] == true) {
        mark_interrupted();
      }
      if (e['kind'] == 'playback_started') _first_sound();
      if (e['kind'] == 'tool_started') {
        setState(() => tool_calls.add('${d['name']}(${d['arguments']})'));
      }
      if (e['kind'] == 'error') setState(() => _error = '${d['message']}');
    });
  }

  // The Kotlin tab: what CookingAgent.kt reports
  void _on_native(Map<String, dynamic> m) {
    switch (m['type']) {
      case 'transcript':
        add_user(m['text'] as String);
      case 'delta':
        append_assistant(m['text'] as String);
      case 'state':
        setState(() => status = '${m['state']}');
      case 'interrupted':
        mark_interrupted();
      case 'playback':
        _first_sound();
      case 'tool':
        setState(() => tool_calls.add('${m['name']}(${m['arguments']})'));
      case 'error':
        setState(() => _error = '${m['message']}');
      case 'screen':
        setState(() {
          if (m['step'] != null) step = m['step'] as int;
          if (m['timer_left_s'] != null) timer_left = m['timer_left_s'] as int;
        });
    }
  }

  Future<void> _toggle() async {
    if (_running) {
      if (_kotlin) {
        await _native.invokeMethod('stop');
      } else {
        await agent.stop();
        cooking.stop();
      }
      setState(() {
        _running = false;
        status = 'idle';
      });
      return;
    }
    setState(() {
      _starting = true;
      _error = null;
    });
    try {
      if (!_initialized) {
        // Setup: once per app launch
        await TheStageFlutterSDK.initialize(api_token: _api_token);
        _initialized = true;
      }
      // The first start downloads all four models.
      if (_kotlin) {
        await _native.invokeMethod('start', {'llm': _llm, 'voice': _voice});
      } else {
        // Steps 1 + 2: on Android the agent loads the LLM from its id.
        cooking.step = step;
        await agent.start(
          // Step 5: the app's tools, run in Dart
          tools: cooking.tools(),
          config: {
            'vad': 'TheStageAI/silero-vad',
            'stt': 'TheStageAI/thewhisper-large-v3-turbo',
            'tts': 'TheStageAI/neutts-nano-multilingual',
            'tts_voice': _voice,
            'llm_provider': 'local',
            'llm': _llm,
            // greedy and plain decoding (no drafter): the same answer
            // every time
            'temperature': 0,
            'speculative_decoding': false,
            // never speak stray reasoning
            'unspoken_tags': ['think'],
            // Step 4: barge-in after 600 ms of user speech
            'interrupt_min_speech_ms': 600,
            'system_prompt': kitchen(lemonSpaghetti, step),
          },
        );
      }
      setState(() => _running = true);
    } catch (e) {
      setState(() => _error = '$e');
    } finally {
      setState(() => _starting = false);
    }
  }

  // The cook taps Back / Next; the model learns the new step
  Future<void> _goTo(int next) async {
    final last = lemonSpaghetti.steps.length - 1;
    setState(() => step = next.clamp(0, last));
    if (!_running) return;
    if (_kotlin) {
      await _native.invokeMethod('show', {'step': step});
    } else {
      cooking.step = step;
      await agent.set_system_prompt(kitchen(lemonSpaghetti, step));
    }
  }

  Future<void> _interrupt() =>
      _kotlin ? _native.invokeMethod('interrupt') : agent.interrupt();

  String _clock(int s) => '${s ~/ 60}:${(s % 60).toString().padLeft(2, '0')}';

  @override
  Widget build(BuildContext context) {
    final t = timer_left;
    return Scaffold(
      appBar: AppBar(title: Text(lemonSpaghetti.title)),
      body: SafeArea(
        child: Column(
          children: [
            ListTile(
              title: Text('Step ${step + 1} of ${lemonSpaghetti.steps.length}'),
              subtitle: Text(lemonSpaghetti.steps[step]),
              trailing: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  IconButton(
                    onPressed: () => _goTo(step - 1),
                    icon: const Icon(Icons.chevron_left),
                  ),
                  IconButton(
                    onPressed: () => _goTo(step + 1),
                    icon: const Icon(Icons.chevron_right),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Row(
                children: [
                  Text('state: $status'),
                  if (latency_ms != null)
                    Text(
                      '  ·  reply after ${(latency_ms! / 1000).toStringAsFixed(1)} s',
                    ),
                  const Spacer(),
                  if (t != null)
                    Text(
                      t == 0 ? 'Timer done' : 'Timer ${_clock(t)}',
                      style: const TextStyle(fontWeight: FontWeight.bold),
                    ),
                ],
              ),
            ),
            if (tool_calls.isNotEmpty)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 4, 16, 0),
                child: Text(
                  'tools: ${tool_calls.join(', ')}',
                  style: const TextStyle(color: Colors.grey, fontSize: 12),
                ),
              ),
            Expanded(
              child: ListView(
                controller: _scroll,
                padding: const EdgeInsets.all(16),
                children: [
                  for (final b in chat)
                    Align(
                      alignment:
                          b.user ? Alignment.centerRight : Alignment.centerLeft,
                      child: Container(
                        margin: const EdgeInsets.symmetric(vertical: 4),
                        padding: const EdgeInsets.all(10),
                        decoration: BoxDecoration(
                          color: b.user
                              ? Colors.indigo.shade100
                              : Colors.grey.shade200,
                          borderRadius: BorderRadius.circular(12),
                        ),
                        child: Text(
                          b.user
                              ? b.text
                              : strip_thinking(b.text) +
                                  (b.interrupted ? ' (interrupted)' : ''),
                        ),
                      ),
                    ),
                ],
              ),
            ),
            if (_error != null)
              Text(_error!, style: const TextStyle(color: Colors.red)),
            Padding(
              padding: const EdgeInsets.all(16),
              child: Row(
                children: [
                  Expanded(
                    child: FilledButton.icon(
                      onPressed: _starting ? null : _toggle,
                      icon: Icon(_running ? Icons.stop : Icons.mic),
                      label: Text(
                        _starting
                            ? 'Loading models...'
                            : _running
                                ? 'Stop'
                                : 'Start',
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  // a stop button works like barge-in
                  OutlinedButton(
                    onPressed: _running ? _interrupt : null,
                    child: const Text('Interrupt'),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
