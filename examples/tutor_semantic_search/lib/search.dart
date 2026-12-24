import 'dart:typed_data';

import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'db.dart';
import 'notes.dart';

// The tutorial "Search by meaning in a notes app", step by step.
// main.dart opens `db` and draws the screen.

late NotesDb db;

/// Step 1: load the embedding model, once.
Future<void> loadModel() async {
  await TheStageFlutterSDK.start_model(
    model_name: 'embed',
    engines_path: 'TheStageAI/embeddinggemma-2',
    model_type: 'embedding-gemma',
  );
}

/// Step 2: embed one note with the document task and store the vector
/// and its space id next to the note. One text per call.
Future<void> index(Note note) async {
  final r = (await TheStageFlutterSDK.infer(
    model_name: 'embed',
    input_json: {'text': '${note.title}\n${note.body}', 'task': 'document'},
  ))[0];
  await db.saveVector(
    note.id,
    Float32List.fromList((r['embedding'] as List).cast<double>()),
    r['embedding_space_id'] as String,
  );
}

/// Step 3: embed the query, score every note, keep the best above a floor.
Future<List<(Note, double)>> search(String text) async {
  final q = ((await TheStageFlutterSDK.infer(
    model_name: 'embed',
    input_json: {'text': text, 'task': 'query'},
  ))[0]['embedding'] as List).cast<double>();
  // Vectors are unit length: the dot product is the similarity
  double dot(List<double> v) {
    var s = 0.0;
    for (var i = 0; i < q.length; i++) {
      s += q[i] * v[i];
    }
    return s;
  }

  final hits = (await db.allVectors())
      .map((e) => (e.$1, dot(e.$2)))
      .where((h) => h.$2 > 0.3)
      .toList()
    ..sort((a, b) => b.$2.compareTo(a.$2));
  return hits.take(10).toList();
}

/// Step 4: embed every note that has no vector yet or one from another
/// space (another model or size). Returns how many it embedded.
Future<int> keepIndexCorrect() async {
  final rows = await TheStageFlutterSDK.infer(
    model_name: 'embed',
    input_json: {'text': 'x', 'task': 'document'},
  );
  final current = rows[0]['embedding_space_id'] as String;
  var n = 0;
  for (final note in await db.notesNotIn(current)) {
    await index(note);
    n++;
  }
  return n;
}

/// In a real app: exact words first (FTS5), then the meaning results
/// that are not already in the list. Exact hits have no score (null).
Future<List<(Note, double?)>> find(String text) async {
  final exact = await db.keyword(text);
  final ids = {for (final n in exact) n.id};
  return [
    for (final n in exact) (n, null),
    for (final (n, s) in await search(text))
      if (!ids.contains(n.id)) (n, s),
  ];
}
