import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:thestage_android_sdk/src/method_channels.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  const nodes = MethodChannel('test_nodes');

  VoiceAgentNodeDispatcher dispatcher(List<TSAgentTool> tools) =>
      VoiceAgentNodeDispatcher(
        nodesChannel: nodes,
        portEvents: const Stream.empty(),
        sendNodePort: (_, __, ___) async {},
        publishNodeEvent: (_, __) async {},
      )..registerTools(tools);

  final timer = TSAgentTool(
    name: 'set_timer',
    description: 'Start a kitchen timer.',
    parameters: const {
      'type': 'object',
      'properties': {
        'minutes': {'type': 'integer'},
      },
      'required': ['minutes'],
    },
    handler: (args) => jsonEncode({'ok': true, 'minutes': args['minutes']}),
  );

  test('a native tool call runs the Dart handler', () async {
    final d = dispatcher([timer]);
    final out = await d.handleMethodCall(const MethodCall(
      'voice_agent.tool_call',
      {
        'name': 'set_timer',
        'arguments': {'minutes': 8},
      },
    ));
    expect(jsonDecode(out as String), {'ok': true, 'minutes': 8});
  });

  test('unknown tools and thrown handlers answer with an error', () async {
    final boom = TSAgentTool(
      name: 'boom',
      description: 'Fails.',
      handler: (_) => throw StateError('no oven'),
    );
    final d = dispatcher([boom]);
    final unknown = jsonDecode(await d.handleMethodCall(const MethodCall(
      'voice_agent.tool_call',
      {'name': 'nope', 'arguments': {}},
    )) as String);
    expect(unknown['ok'], false);
    expect(unknown['error'], contains('unknown tool nope'));
    final thrown = jsonDecode(await d.handleMethodCall(const MethodCall(
      'voice_agent.tool_call',
      {'name': 'boom', 'arguments': {}},
    )) as String);
    expect(thrown['ok'], false);
    expect(thrown['error'], contains('no oven'));
  });

  test('start() sends tool descriptors and passes new keys through',
      () async {
    Map<Object?, Object?>? sent;
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    for (final name in [
      MethodChannels.voiceAgentEvents,
      MethodChannels.voiceAgentPorts,
    ]) {
      messenger.setMockMethodCallHandler(
          MethodChannel(name), (_) async => null);
    }
    messenger.setMockMethodCallHandler(
      const MethodChannel(MethodChannels.main),
      (call) async {
        if (call.method == MethodRoute.voiceAgentStart) {
          sent = call.arguments as Map<Object?, Object?>;
          return <String, Object?>{};
        }
        return null;
      },
    );
    final agent = TSVoiceAgent();
    await agent.start(
      config: {
        'llm_provider': 'local',
        'unspoken_tags': ['type'],
        'audio_source': {'kind': 'file', 'path': '/tmp/in.wav'},
        'audio_sink': {'kind': 'file', 'path': '/tmp/out.wav'},
      },
      tools: [timer],
    );
    expect(sent, isNotNull);
    expect(sent!['tools'], [timer.to_descriptor()]);
    expect(sent!['unspoken_tags'], ['type']);
    expect((sent!['audio_source'] as Map)['kind'], 'file');
  });
}
