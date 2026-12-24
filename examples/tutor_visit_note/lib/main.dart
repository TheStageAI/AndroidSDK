import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

import 'visit_note.dart';

// ---------------------------------------------------------------------------
// Visit note: the example behind the tutorial "Visit notes that check
// themselves, for a clinic app".
// This file draws the screen; visit_note.dart holds the tutorial's steps.
//
// Token: injected at build time via
//   flutter run --dart-define-from-file=secrets.json
// Audio: push a 16 kHz mono WAV to the app's folder (see README), or pass
//   --dart-define=AUDIO=/path/to/file.wav
// ---------------------------------------------------------------------------
const _api_token = String.fromEnvironment('TS_API_TOKEN');
// true: run the tutorial's Kotlin tab (android/app/src/main/kotlin/...)
// instead of lib/visit_note.dart; same screen, same output
const _kotlin = bool.fromEnvironment('KOTLIN');
const _audio = String.fromEnvironment(
  'AUDIO',
  defaultValue:
      '/sdcard/Android/data/com.example.tutor_visit_note/files/visit.wav',
);

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Visit note',
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.indigo),
        useMaterial3: true,
      ),
      home: const RunScreen(),
    ),
  );
}

class RunScreen extends StatefulWidget {
  const RunScreen({super.key});

  @override
  State<RunScreen> createState() => _RunScreenState();
}

class _RunScreenState extends State<RunScreen> {
  static const _native = MethodChannel('tutor/kotlin');
  bool _loaded = false;
  bool _busy = false;
  String _progress = '';
  String _result = '';
  final _log = <String>[];

  void _append(String line) {
    debugPrint('[tutor_visit_note] $line');
    if (!mounted) return;
    setState(() => _log.add(line));
  }

  Future<void> _run() async {
    setState(() {
      _busy = true;
      _result = '';
      _log.clear();
    });
    try {
      if (_api_token.isEmpty) {
        throw StateError('TS_API_TOKEN is empty: see README, secrets.json');
      }
      if (!_loaded) {
        // Setup: token once per process, then every model the steps use
        if (!_kotlin) {
          await TheStageFlutterSDK.initialize(api_token: _api_token);
        }
        final sub = TheStageFlutterSDK.on_progress.listen((e) {
          if (mounted) {
            setState(() => _progress = '${e['model_name']}: ${e['phase']}');
          }
        });
        final t = DateTime.now();
        if (_kotlin) {
          _native.setMethodCallHandler((call) async {
            _append('${call.arguments}');
          });
          await _native.invokeMethod('load', {
            'api_token': _api_token,
            'test_lines': const bool.fromEnvironment('TEST_LINES'),
          });
        } else {
          await load_models();
        }
        await sub.cancel();
        _append('models loaded in ${DateTime.now().difference(t).inSeconds} s');
        _loaded = true;
      }
      if (!File(_audio).existsSync()) {
        throw StateError('No audio at $_audio: see README');
      }
      final out = _audio.replaceAll(RegExp(r'\.wav$'), '') + '_review.txt';
      final text = _kotlin
          ? '${await _native.invokeMethod('run', {'audio': _audio, 'out': out})}'
          : await run_visit_note(_audio, out, _append);
      setState(() => _result = text);
    } catch (e) {
      _append('error: $e');
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
          _progress = '';
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Visit note')),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Text(
              'Audio: $_audio',
              style: Theme.of(context).textTheme.bodySmall,
            ),
            const SizedBox(height: 12),
            FilledButton(
              onPressed: _busy ? null : _run,
              child: Text(_busy ? 'Running...' : 'Run'),
            ),
            if (_progress.isNotEmpty) ...[
              const SizedBox(height: 8),
              Text(_progress),
            ],
            const SizedBox(height: 12),
            for (final l in _log)
              Text(l, style: const TextStyle(fontFamily: 'monospace')),
            if (_result.isNotEmpty) ...[
              const Divider(height: 32),
              SelectableText(
                _result,
                style: const TextStyle(fontFamily: 'monospace', fontSize: 13),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
