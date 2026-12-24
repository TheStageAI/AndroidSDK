package ai.thestage.qlip.tutor_semantic_search

import ai.thestage.qlip.TheStageAI
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.nio.ByteBuffer
import java.nio.ByteOrder

// The tutorial "Search by meaning in a notes app" in Kotlin: the same
// calls in the same order as lib/search.dart. MainActivity runs these
// when the app is built with --dart-define=RUN_KOTLIN=true.

data class Note(val id: Int, val title: String, val body: String)

/** The notes database: each note's vector and space id in its row. */
class NotesDao(context: Context) {
    private val db = SQLiteDatabase.openOrCreateDatabase(
        context.getDatabasePath("notes_kotlin.db").apply { parentFile?.mkdirs() },
        null,
    ).apply {
        execSQL(
            "CREATE TABLE IF NOT EXISTS notes(id INTEGER PRIMARY KEY, " +
                "title TEXT NOT NULL, body TEXT NOT NULL, vector BLOB, space_id TEXT)",
        )
    }

    /** Saves a note; a changed note loses its vector, so Step 4 embeds it again. */
    fun saveNote(note: Note) {
        db.rawQuery("SELECT title, body FROM notes WHERE id = ?", arrayOf("${note.id}")).use {
            if (it.moveToFirst() && it.getString(0) == note.title && it.getString(1) == note.body) return
        }
        db.insertWithOnConflict(
            "notes",
            null,
            ContentValues().apply {
                put("id", note.id)
                put("title", note.title)
                put("body", note.body)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun saveVector(id: Int, v: FloatArray, space: String) {
        val bytes = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asFloatBuffer().put(v)
        db.update(
            "notes",
            ContentValues().apply {
                put("vector", bytes.array())
                put("space_id", space)
            },
            "id = ?",
            arrayOf("$id"),
        )
    }

    fun allVectors(): List<Pair<Note, FloatArray>> =
        db.rawQuery("SELECT id, title, body, vector FROM notes WHERE vector IS NOT NULL", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val fb = ByteBuffer.wrap(c.getBlob(3)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    val v = FloatArray(fb.remaining()).also { fb.get(it) }
                    add(Note(c.getInt(0), c.getString(1), c.getString(2)) to v)
                }
            }
        }

    fun notesNotIn(space: String): List<Note> =
        db.rawQuery(
            "SELECT id, title, body FROM notes WHERE space_id IS NULL OR space_id != ?",
            arrayOf(space),
        ).use { c ->
            buildList { while (c.moveToNext()) add(Note(c.getInt(0), c.getString(1), c.getString(2))) }
        }

    fun forgetVectors() = db.execSQL("UPDATE notes SET vector = NULL, space_id = NULL")
}

class SemanticSearch(private val dao: NotesDao) {

    // Step 1: load the embedding model, once
    suspend fun loadModel() {
        TheStageAI.start_model(
            model_name = "embed",
            model_type = "embedding-gemma",
            engines_path = "TheStageAI/embeddinggemma-2",
        )
    }

    // Step 2: embed one note with the document task, store it with its space id
    @Suppress("UNCHECKED_CAST")
    suspend fun index(note: Note) {
        val r = TheStageAI.infer(
            model_name = "embed",
            input_json = mapOf(
                "text" to "${note.title}\n${note.body}",
                "task" to "document",
            ),
        )[0]
        val v = (r["embedding"] as List<Double>).map { it.toFloat() }.toFloatArray()
        dao.saveVector(note.id, v, r["embedding_space_id"] as String)
    }

    // Step 3: embed the query, score every note, keep the best above a floor
    fun dot(a: List<Float>, b: FloatArray): Float =
        a.indices.sumOf { (a[it] * b[it]).toDouble() }.toFloat()

    @Suppress("UNCHECKED_CAST")
    suspend fun search(text: String): List<Pair<Note, Float>> {
        val q = (TheStageAI.infer(
            model_name = "embed",
            input_json = mapOf("text" to text, "task" to "query"),
        )[0]["embedding"] as List<Double>).map { it.toFloat() }
        return dao.allVectors()
            .map { (note, v) -> note to dot(q, v) }
            .filter { it.second > 0.3f }
            .sortedByDescending { it.second }
            .take(10)
    }

    // Step 4: re-embed notes with no vector or one from another space
    suspend fun keepIndexCorrect(): Int {
        val current = TheStageAI.infer(
            model_name = "embed",
            input_json = mapOf("text" to "x", "task" to "document"),
        )[0]["embedding_space_id"] as String
        val stale = dao.notesNotIn(current)
        stale.forEach { index(it) }
        return stale.size
    }
}
