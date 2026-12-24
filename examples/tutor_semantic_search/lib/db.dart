import 'dart:typed_data';

import 'package:sqlite3/sqlite3.dart';

import 'notes.dart';

/// The notes database: one SQLite file with the notes, each note's
/// vector and space id in the same row (a BLOB of 768 floats, 3 KB), and
/// an FTS5 table for exact words. This is the `db` the tutorial's steps
/// call (`saveVector`, `allVectors`, `notesNotIn`).
class NotesDb {
  NotesDb(String path) : _db = sqlite3.open(path) {
    _db.execute('''
      CREATE TABLE IF NOT EXISTS notes(
        id INTEGER PRIMARY KEY,
        title TEXT NOT NULL,
        body TEXT NOT NULL,
        vector BLOB,
        space_id TEXT
      );
      CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts5(title, body);
    ''');
  }

  final Database _db;

  /// Saves a note. A changed note loses its vector, so Step 4 embeds it
  /// again.
  Future<void> saveNote(Note note) async {
    final old = _db.select(
      'SELECT title, body FROM notes WHERE id = ?',
      [note.id],
    );
    if (old.isNotEmpty &&
        old.first['title'] == note.title &&
        old.first['body'] == note.body) {
      return;
    }
    _db.execute(
      'INSERT OR REPLACE INTO notes(id, title, body) VALUES (?, ?, ?)',
      [note.id, note.title, note.body],
    );
    _db.execute('DELETE FROM notes_fts WHERE rowid = ?', [note.id]);
    _db.execute(
      'INSERT INTO notes_fts(rowid, title, body) VALUES (?, ?, ?)',
      [note.id, note.title, note.body],
    );
  }

  /// Step 2's storage: the floats as bytes, next to the note.
  Future<void> saveVector(int id, Float32List v, String space) async {
    _db.execute(
      'UPDATE notes SET vector = ?, space_id = ? WHERE id = ?',
      [v.buffer.asUint8List(v.offsetInBytes, v.lengthInBytes), space, id],
    );
  }

  /// Every note that has a vector, with the vector.
  Future<List<(Note, Float32List)>> allVectors() async => [
    for (final r in _db.select(
      'SELECT id, title, body, vector FROM notes WHERE vector IS NOT NULL',
    ))
      (
        _note(r),
        Float32List.view(Uint8List.fromList(r['vector'] as List<int>).buffer),
      ),
  ];

  /// Notes with no vector yet, or a vector from another space.
  Future<List<Note>> notesNotIn(String space) async => [
    for (final r in _db.select(
      'SELECT id, title, body FROM notes '
      'WHERE space_id IS NULL OR space_id != ?',
      [space],
    ))
      _note(r),
  ];

  /// Exact words (FTS5): the query as one phrase, so a code like
  /// INV-2291 matches as written.
  Future<List<Note>> keyword(String text, {int limit = 5}) async {
    final phrase = '"${text.replaceAll('"', '""')}"';
    return [
      for (final r in _db.select(
        'SELECT n.id, n.title, n.body FROM notes_fts f '
        'JOIN notes n ON n.id = f.rowid '
        'WHERE notes_fts MATCH ? LIMIT ?',
        [phrase, limit],
      ))
        _note(r),
    ];
  }

  /// Drops every vector (the "Re-index" button).
  Future<void> forgetVectors() async {
    _db.execute('UPDATE notes SET vector = NULL, space_id = NULL');
  }

  Note _note(Row r) =>
      Note(r['id'] as int, r['title'] as String, r['body'] as String);
}
