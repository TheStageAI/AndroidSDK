import 'dart:async';
import 'dart:convert';

// ---------------------------------------------------------------------------
// TSAgentTool
// ---------------------------------------------------------------------------
/// Runs one tool call: receives the model's arguments and returns the
/// text the model reads, usually a short JSON string.
typedef TSAgentToolHandler = FutureOr<String> Function(
  Map<String, dynamic> arguments,
);

/// A tool of your own for the voice agent's on-device LLM, run in Dart.
///
/// Pass a list to `TSVoiceAgent.start(tools: ...)`. The model is told
/// [name], [description] and [parameters] (a JSON Schema object); when
/// it calls the tool, [handler] runs and its result goes back to the
/// model. Like the native `tools` field, these replace the `llm_tools`
/// preset. An OpenAI-compatible endpoint gets no tools.
class TSAgentTool {
  const TSAgentTool({
    required this.name,
    required this.description,
    this.parameters = const {
      'type': 'object',
      'properties': <String, dynamic>{},
    },
    required this.handler,
  });

  final String name;
  final String description;
  final Map<String, dynamic> parameters;
  final TSAgentToolHandler handler;

  /// What the native side receives in `config['tools']`.
  Map<String, dynamic> to_descriptor() => {
    'name': name,
    'description': description,
    'parameters': parameters,
  };
}

/// Runs a native `voice_agent.tool_call` against [tools]. A thrown
/// handler or an unknown name answers with an error the model can
/// read, so the agent can still reply.
Future<String> run_agent_tool(
  Map<String, TSAgentTool> tools,
  String? name,
  Map<String, dynamic> arguments,
) async {
  final tool = tools[name];
  if (tool == null) {
    return jsonEncode({'ok': false, 'error': 'unknown tool $name'});
  }
  try {
    return await tool.handler(arguments);
  } catch (e) {
    return jsonEncode({'ok': false, 'error': e.toString()});
  }
}
