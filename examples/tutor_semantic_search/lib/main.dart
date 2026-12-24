import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:path_provider/path_provider.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'db.dart';
import 'notes.dart';
import 'search.dart';

// ---------------------------------------------------------------------------
// Semantic search: the example behind the tutorial "Search by meaning in
// a notes app". This file draws the screen; search.dart holds the
// tutorial's steps in Dart. The same steps in Kotlin are in
// android/app/src/main/kotlin/.../SemanticSearch.kt; start the app with
//   adb shell am start -n <package>/.MainActivity --ez kotlin true
// to run those instead. `--ez autorun true` runs the suggested queries
// once and prints the results to logcat.
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
const _kotlin = MethodChannel('tutor_semantic_search/kotlin');
// set from the launch intent (MainActivity)
var _run_kotlin = false;

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Semantic search',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.indigo),
        useMaterial3: true,
      ),
      home: const SearchScreen(),
    ),
  );
}

class SearchScreen extends StatefulWidget {
  const SearchScreen({super.key});

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  final _query = TextEditingController();
  String _status = 'Loading the model (the first run downloads it)';
  bool _ready = false;
  List<(Note, double?)> _hits = [];

  @override
  void initState() {
    super.initState();
    _setUp();
  }

  void _show(String status) {
    // also in logcat, to read timings off a test run
    debugPrint('tutor_semantic_search: $status');
    setState(() => _status = status);
  }

  Future<void> _setUp() async {
    try {
      final launch = await _kotlin.invokeMapMethod<String, bool>('launch');
      _run_kotlin = launch?['kotlin'] ?? false;
      final t0 = DateTime.now();
      if (_run_kotlin) {
        final r = await _kotlin.invokeMapMethod<String, Object?>('setUp', {
          'api_token': _api_token,
          'notes': [
            for (final n in sample_notes) [n.id, n.title, n.body],
          ],
        });
        _show('Kotlin: model loaded in ${r!['load_ms']} ms');
        _reportIndex(r['indexed'] as int, r['index_ms'] as int);
      } else {
        // Setup: once per app launch
        await TheStageFlutterSDK.initialize(api_token: _api_token);
        final dir = await getApplicationDocumentsDirectory();
        db = NotesDb('${dir.path}/notes.db');
        for (final note in sample_notes) {
          await db.saveNote(note);
        }
        // Step 1
        await loadModel();
        _show(
          'model loaded in '
          '${DateTime.now().difference(t0).inMilliseconds} ms',
        );
        await _reindex();
      }
      setState(() => _ready = true);
      if (launch?['autorun'] ?? false) {
        for (final q in suggested_queries) {
          await _search(q);
        }
      }
    } catch (e) {
      _show('Error: $e');
    }
  }

  // Step 4 (and Step 2 for every note it finds)
  Future<void> _reindex({bool all = false}) async {
    final t = DateTime.now();
    if (_run_kotlin) {
      final r = await _kotlin.invokeMapMethod<String, Object?>('reindex');
      _reportIndex(r!['indexed'] as int, r['index_ms'] as int);
      return;
    }
    if (all) await db.forgetVectors();
    final n = await keepIndexCorrect();
    _reportIndex(n, DateTime.now().difference(t).inMilliseconds);
  }

  void _reportIndex(int n, int ms) {
    _show(
      n == 0
          ? 'index up to date, nothing to embed ($ms ms)'
          : '$n notes indexed in $ms ms (${(ms / n).round()} ms per note)',
    );
  }

  Future<void> _search(String text) async {
    if (!_ready || text.trim().isEmpty) return;
    _query.text = text;
    final t = DateTime.now();
    List<(Note, double?)> hits;
    if (_run_kotlin) {
      final rows = await _kotlin.invokeListMethod<Map>('search', {
        'text': text,
      });
      hits = [
        for (final r in rows!)
          (
            Note(r['id'] as int, r['title'] as String, r['body'] as String),
            (r['score'] as num).toDouble(),
          ),
      ];
    } else {
      hits = await find(text);
    }
    final ms = DateTime.now().difference(t).inMilliseconds;
    for (final (n, s) in hits) {
      debugPrint(
        'tutor_semantic_search:   ${s?.toStringAsFixed(2) ?? 'exact'}  '
        '${n.title}: ${n.body}',
      );
    }
    _show('"$text": ${hits.length} result(s) in $ms ms');
    // the closest three: with short notes, even unrelated ones score
    // around 0.5, so the floor alone keeps most of them
    setState(() => _hits = hits.take(3).toList());
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: Text(_run_kotlin ? 'Semantic search (Kotlin)' : 'Semantic search'),
        actions: [
          IconButton(
            tooltip: 'Re-index every note',
            onPressed: _ready ? () => _reindex(all: true) : null,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          TextField(
            controller: _query,
            decoration: const InputDecoration(
              hintText: 'Search by meaning',
              border: OutlineInputBorder(),
            ),
            onSubmitted: _search,
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            children: [
              for (final q in suggested_queries)
                ActionChip(label: Text(q), onPressed: () => _search(q)),
            ],
          ),
          const SizedBox(height: 8),
          Text(_status, style: Theme.of(context).textTheme.bodySmall),
          for (final (note, score) in _hits)
            ListTile(
              title: Text(note.title),
              subtitle: Text(note.body),
              trailing: Text(score?.toStringAsFixed(2) ?? 'exact'),
            ),
        ],
      ),
    );
  }
}
