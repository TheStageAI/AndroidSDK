import 'dart:async';

import 'package:flutter/services.dart';

import 'agent_tool.dart';

// ---------------------------------------------------------------------------
// AgentNodeContext
// ---------------------------------------------------------------------------
/// Per-invocation handle passed to a [TSAgentNode]'s lifecycle
/// hooks. Carries the node's current gate state and the I/O helpers for
/// talking to its native ports.
class AgentNodeContext {
  AgentNodeContext({
    required this.nodeId,
    required this.state,
    required this.isGateOpen,
    required void Function(String port, String value) sendPort,
    required void Function(Map<String, dynamic> event) publishEvent,
    required Stream<Map<String, dynamic>> portEvents,
  }) : _sendPort = sendPort,
       _publishEvent = publishEvent,
       _portEvents = portEvents;

  final String nodeId;
  final String state;
  final bool isGateOpen;
  final void Function(String port, String value) _sendPort;
  final void Function(Map<String, dynamic> event) _publishEvent;
  final Stream<Map<String, dynamic>> _portEvents;

  /// Push a value onto this node's named output port.
  void sendPort(String name, String value) => _sendPort(name, value);

  /// Inject a bus event. Supported kinds today: `USER_REQUEST` with
  /// `text` (drives the LLM -> TTS path as if the user spoke).
  void publishEvent(Map<String, dynamic> event) => _publishEvent(event);

  /// Receive values emitted on this node's named port (`$nodeId.$name`).
  Stream<String> recvPort(String name) {
    final fullName = '$nodeId.$name';
    return _portEvents
        .where((event) => event['port'] == fullName)
        .map((event) => event['value']?.toString() ?? '');
  }
}

// ---------------------------------------------------------------------------
// TSAgentNode
// ---------------------------------------------------------------------------
/// Base class for a custom Dart agent node appended to the native graph
/// via `extra_nodes`. The native side hosts a `FlutterBridgeNode` twin
/// that forwards lifecycle hooks here over the nodes channel.
abstract class TSAgentNode {
  String get id;

  /// Agent states in which the node's gate is open (empty = always).
  List<String> get runWhen;

  /// Serialized descriptor sent to the native side inside the config.
  Map<String, dynamic> toDescriptor() => {
    'id': id,
    'run_when': runWhen,
  };

  Future<void> onStart(AgentNodeContext context) async {}

  Future<void> onStop() async {}

  Future<void> onState(AgentNodeContext context, String state) async {}

  Future<void> onEvent(
    AgentNodeContext context,
    Map<String, dynamic> event,
  ) async {}
}

// ---------------------------------------------------------------------------
// VoiceAgentNodeDispatcher
// ---------------------------------------------------------------------------
/// Routes native node-lifecycle callbacks (`voice_agent.node_on_*`) to
/// the matching [TSAgentNode]. Owns the nodes [MethodChannel]
/// handler for the lifetime of a running agent.
class VoiceAgentNodeDispatcher {
  VoiceAgentNodeDispatcher({
    required MethodChannel nodesChannel,
    required Stream<Map<String, dynamic>> portEvents,
    required Future<void> Function(String nodeId, String port, String value)
    sendNodePort,
    required Future<void> Function(
      String nodeId,
      Map<String, dynamic> event,
    )
    publishNodeEvent,
  }) : _nodesChannel = nodesChannel,
       _portEvents = portEvents,
       _sendNodePort = sendNodePort,
       _publishNodeEvent = publishNodeEvent;

  final MethodChannel _nodesChannel;
  final Stream<Map<String, dynamic>> _portEvents;
  final Future<void> Function(String nodeId, String port, String value)
  _sendNodePort;
  final Future<void> Function(String nodeId, Map<String, dynamic> event)
  _publishNodeEvent;
  final Map<String, TSAgentNode> _nodes = {};
  final Map<String, TSAgentTool> _tools = {};

  void registerNodes(List<TSAgentNode> nodes) {
    _nodes
      ..clear()
      ..addEntries(nodes.map((node) => MapEntry(node.id, node)));
  }

  void registerTools(List<TSAgentTool> tools) {
    _tools
      ..clear()
      ..addEntries(tools.map((tool) => MapEntry(tool.name, tool)));
  }

  void installHandler() {
    _nodesChannel.setMethodCallHandler(handleMethodCall);
  }

  void dispose() {
    _nodesChannel.setMethodCallHandler(null);
    _nodes.clear();
    _tools.clear();
  }

  /// Handles one native call on the nodes channel. Public for tests.
  Future<Object?> handleMethodCall(MethodCall call) async {
    final args = _asMap(call.arguments);
    if (call.method == 'voice_agent.tool_call') {
      return run_agent_tool(
        _tools,
        args['name']?.toString(),
        _asMap(args['arguments']),
      );
    }
    final nodeId = args['id']?.toString();
    if (nodeId == null) return null;

    final node = _nodes[nodeId];
    if (node == null) return null;

    final context = AgentNodeContext(
      nodeId: nodeId,
      state: args['state']?.toString() ?? 'idle',
      isGateOpen: args['is_gate_open'] == true,
      sendPort: (port, value) {
        unawaited(_sendNodePort(nodeId, port, value));
      },
      publishEvent: (event) {
        unawaited(_publishNodeEvent(nodeId, event));
      },
      portEvents: _portEvents,
    );

    switch (call.method) {
      case 'voice_agent.node_on_start':
        await node.onStart(context);
      case 'voice_agent.node_on_stop':
        await node.onStop();
      case 'voice_agent.node_on_state':
        await node.onState(context, context.state);
      case 'voice_agent.node_on_event':
        final event = _asMap(args['event']);
        await node.onEvent(context, event);
    }
    return null;
  }

  Map<String, dynamic> _asMap(Object? value) {
    if (value is! Map) return {};
    return value.map(
      (key, val) => MapEntry(key.toString(), val),
    );
  }
}
