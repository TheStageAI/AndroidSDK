package ai.thestage.qlip.tutor_visit_note

import ai.thestage.qlip.TheStageAI
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

// The tutorial "Visit notes that check themselves, for a clinic app":
// its Kotlin tab, step by step. The app runs it instead of
// lib/visit_note.dart when built with --dart-define=KOTLIN=true.

const val NOTE_PROMPT = """Write a clinical visit note from the transcript.
Use exactly four sections, each line starting with its letter:
S: what the patient reports. O: what was measured or observed.
A: the clinician's assessment. P: the plan the clinician stated.
One short fact per line. Use only what is said in the transcript.
If a section has nothing, write "S: not discussed".
Write the note once, with all four sections S, O, A and P, each at
least one line."""

/** TEST_LINES: two lines that are wrong on purpose (Step 3 test). */
var testLines = false
// EmbeddingGemma 2 scores every line of a short visit high: on the
// sample visit the correct lines score 0.87 to 0.89 and the X-ray line
// 0.74. Start at 0.8 and tune it on your own visits.
const val THRESHOLD = 0.8

/** Setup 2: load the models. Call once. */
suspend fun loadModels(llm: String = "TheStageAI/LFM3-1.7B") {
    // Step 1: four models wired into one "who said what" model
    TheStageAI.start_model(
        model_name = "diar",
        engines_path = "TheStageAI/Nemotron-3-Diarization",
    )
    TheStageAI.start_model(
        model_name = "voice",
        engines_path = "TheStageAI/speaker-id-v2",
    )
    TheStageAI.start_model(
        model_name = "vad",
        engines_path = "TheStageAI/silero-vad",
    )
    TheStageAI.start_model(
        model_name = "asr",
        engines_path = "TheStageAI/thewhisper-large-v3-turbo",
    )
    TheStageAI.start_model(
        model_name = "visit",
        model_type = "nemotron-multispeaker",
        // composites have no bundle
        engines_path = "",
        config = mapOf(
            "diarization" to "diar",
            "embedding" to "voice",
            "vad" to "vad",
            "asr" to "asr",
        ),
    )
    // Step 2: the LLM that drafts the note.
    // use_mtp = false loads LFM3 without its speculative drafter.
    TheStageAI.start_model(
        model_name = "llm",
        engines_path = llm,
        config = mapOf("use_mtp" to false),
    )
    // Step 3: the embedder that checks the draft
    TheStageAI.start_model(
        model_name = "embed",
        model_type = "embedding-gemma",
        engines_path = "TheStageAI/embeddinggemma-2",
    )
}

/** Steps 1 to 4. Returns the review text (also written to [out]). */
suspend fun runVisitNote(
    visitFile: File,
    out: File,
    log: (String) -> Unit,
): String {
    // Step 1: a transcript with who said what
    // 16 kHz mono 16-bit WAV, as FloatArray in [-1, 1]
    val samples = readWav16kMono(visitFile)
    val t0 = System.nanoTime()
    val rows = TheStageAI.infer(
        model_name = "visit",
        input_json = mapOf("audio" to samples),
    )
    // one row per turn ("turn" to {...}), then the speakers and a profile
    @Suppress("UNCHECKED_CAST")
    val turns = rows.mapNotNull { it["turn"] as? Map<String, Any?> }
        .filter { (it["text"] ?: "").toString().isNotBlank() }
    // The clinician speaks first, so the first speaker is the clinician
    val first = turns.firstOrNull()?.get("speaker")
    val lines = turns.map { t ->
        val who = if (t["speaker"] == first) "Clinician" else "Patient"
        val start = (t["start"] as Number).toDouble()
        "[${clock(start)}] $who: ${t["text"].toString().trim()}"
    }
    log("transcript: ${lines.size} lines, asr ${since(t0)} s")

    // Step 2: draft the note ("llm": started in Setup 2)
    val t1 = System.nanoTime()
    val draft = TheStageAI.infer(
        model_name = "llm",
        input_json = mapOf(
            // The instructions go in the user turn, before the
            // transcript: as the system prompt, LFM3 relabels the
            // transcript lines with S/O/A/P instead of writing a note.
            "prompt" to "$NOTE_PROMPT\n\nTranscript:\n" +
                lines.joinToString("\n"),
            "max_new_tokens" to 400,
            // greedy: the same visit gives the same note
            "temperature" to 0,
            "enable_thinking" to false,
        ),
    )[0]["text"] as String
    log(
        "draft: ${since(t1)} s for " +
            "${samples.size / 16000} s of visit"
    )
    val note = noteLines(stripThinking(draft)) + if (testLines) listOf(
        // Wrong on purpose: an easy case and a hard case
        "P: Ordered a chest X-ray.",
        "P: Prescribed amoxicillin 500 mg.",
    ) else emptyList()

    // Step 3: flag lines the conversation doesn't support
    // ("embed": started in Setup 2)
    suspend fun vec(s: String, task: String): List<Double> {
        @Suppress("UNCHECKED_CAST")
        return (TheStageAI.infer(
            model_name = "embed",
            input_json = mapOf("text" to s, "task" to task),
        )[0]["embedding"] as List<Number>).map { it.toDouble() }
    }
    val said = lines.map { vec(it, "document") }
    val scores = note.map { line ->
        val q = vec(line, "query")
        said.map { v -> q.indices.sumOf { q[it] * v[it] } }
    }
    val missing = note.map { termsMissing(it, lines) }
    val flagged = note.indices.map { i ->
        (scores[i].maxOrNull() ?: -1.0) < THRESHOLD ||
            !numbersAppear(note[i], lines) || missing[i].isNotEmpty()
    }

    // Step 4: review, flagged lines first
    val sb = StringBuilder()
    sb.append("${flagged.count { it }} line(s) to check:\n\n")
    for (i in note.indices) {
        if (!flagged[i]) continue
        val best = scores[i].indices.maxByOrNull { scores[i][it] }
        val why = when {
            !numbersAppear(note[i], lines) -> "a number nobody said"
            missing[i].isNotEmpty() ->
                "never said: ${missing[i].joinToString(", ")}"
            else -> "no close line"
        }
        sb.append("! ${note[i]}\n    $why; best ")
        sb.append("%.2f".format(best?.let { scores[i][it] } ?: -1.0))
        sb.append(": ${best?.let { lines[it] } ?: ""}\n")
    }
    sb.append("\nAll lines (best score):\n")
    for (i in note.indices) {
        val mark = if (flagged[i]) "!" else " "
        val best = scores[i].maxOrNull() ?: -1.0
        sb.append("$mark ${"%.2f".format(best)}  ${note[i]}\n")
    }
    sb.append("\nTranscript:\n${lines.joinToString("\n")}\n")
    out.writeText(sb.toString())
    log("wrote $out")
    return sb.toString()
}

/** One note: a small model sometimes starts the note over (an "S:"
 *  line after the "P:" lines). Keep the first copy. */
fun noteLines(draft: String): List<String> {
    val order = "SOAP"
    val out = mutableListOf<String>()
    var last = -1
    for (raw in draft.lines()) {
        val l = raw.trim()
        if (l.isEmpty()) continue
        val i = if (l.length > 1 && l[1] == ':') order.indexOf(l[0])
        else -1
        if (i in 0 until last) break
        if (i >= 0) last = i
        if (l !in out) out += l
    }
    return out
}

/** Every number in the line must appear in the transcript:
 *  embeddings see "250 mg" and "500 mg" as close. */
fun numbersAppear(line: String, transcript: List<String>): Boolean {
    val all = transcript.joinToString(" ")
    return Regex("\\d+([.,]\\d+)?").findAll(line)
        .all { all.contains(it.value) }
}

/** Every drug or test the line names must appear in the transcript.
 *  Generic lists (drug-name endings and common tests), not tuned to
 *  any visit: embeddings see "amoxicillin" and "azithromycin" as
 *  close. */
fun termsMissing(line: String, transcript: List<String>): List<String> {
    val endings = listOf(
        "pril", "olol", "sartan", "statin", "mab", "cillin", "mycin",
        "oxacin", "azole", "prazole", "tidine", "dipine", "formin",
        "gliptin", "lukast", "terol", "sone", "olone", "cycline", "vir",
        "parin", "xaban", "semide", "thiazide", "zepam", "zolam",
        "oxetine", "profen", "fenac", "coxib", "caine", "setron",
    )
    val tests = listOf(
        "a1c", "ekg", "ecg", "echocardiogram", "mri", "ct scan", "x-ray",
        "ultrasound", "biopsy", "cbc", "lipid panel", "colonoscopy",
        "mammogram", "urinalysis", "stress test", "tsh", "psa",
        "troponin", "blood work",
    )
    val drug = Regex(
        "\\b[a-z]{3,}(${endings.joinToString("|")})\\b",
        RegexOption.IGNORE_CASE,
    )
    val all = transcript.joinToString(" ").lowercase()
    val low = line.lowercase()
    val named = drug.findAll(line).map { it.value.lowercase() }.toSet() +
        tests.filter { low.contains(it) }
    // "x-ray" said as "xray" or "x ray" still counts
    val squashed = all.replace("-", "").replace(" ", "")
    return named.filter {
        !all.contains(it) && !squashed.contains(it.replace("-", ""))
    }.sorted()
}

/** 16-bit PCM WAV (16 kHz mono) to floats in [-1, 1]. */
fun readWav16kMono(file: File): FloatArray {
    val bytes = file.readBytes()
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(
        buf.getShort(22).toInt() == 1 && buf.getInt(24) == 16_000 &&
            buf.getShort(34).toInt() == 16
    ) { "Need 16 kHz mono 16-bit WAV" }
    var pos = 12
    while (pos + 8 <= bytes.size) {
        val id = String(bytes, pos, 4, Charsets.US_ASCII)
        val size = buf.getInt(pos + 4)
        if (id == "data") return FloatArray(size / 2) { i ->
            buf.getShort(pos + 8 + i * 2) / 32768f
        }
        pos += 8 + size + (size and 1)
    }
    error("No data chunk")
}

/** 75.3 -> "01:15" */
fun clock(s: Double): String =
    "%02d:%02d".format(s.toInt() / 60, s.toInt() % 60)

/** LFM3 can write a stray `</think>` or an unclosed `<think>` even
 *  with thinking off: keep the text after the last `</think>`, and
 *  drop an unclosed `<think>` to the end. */
fun stripThinking(text: String): String =
    text.substringAfterLast("</think>").substringBefore("<think>").trim()

private fun since(t: Long): String =
    "%.1f".format((System.nanoTime() - t) / 1e9)
