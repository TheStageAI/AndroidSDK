package ai.thestage.qlip.tutor_meeting_notes

import ai.thestage.qlip.TheStageAI
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

// The tutorial "Sales call recap for a CRM app": its Kotlin tab, step
// by step. The app runs it instead of lib/notes.dart when built with
// --dart-define=KOTLIN=true.

const val MAP_PROMPT = """You write the recap of a sales call. From this part of a transcript, write:
- 3 to 6 short bullet points: the customer's problem, numbers, budget, timeline and decisions
- next steps as "- [ ] Owner: task, deadline", only for things a speaker said "I'll" do; the owner is that speaker
Say what was decided and any numbers that were agreed. Keep numbers, amounts and dates exactly as said. Use only what the transcript says. No introduction.

Write every next step on its own line in exactly this form: "- [ ] " (dash, space, empty checkbox, space), then the owner's name, a colon, and the task. Example line:
- [ ] Dana: send the revised quote by Friday
Never put the owner inside the brackets. Add a deadline only if one was said."""

const val REDUCE_PROMPT = """Merge these partial recaps into one recap with exactly two sections:
## Summary
(at most 6 bullet points; say what was decided and any numbers that were agreed)
## Next steps
(one "- [ ] Owner: task" per line, no duplicates)
Keep every number and date and every owner as the recaps give them. Use only what the recaps say.

Write every next step on its own line in exactly this form: "- [ ] " (dash, space, empty checkbox, space), then the owner's name, a colon, and the task. Example line:
- [ ] Dana: send the revised quote by Friday
Never put the owner inside the brackets. Add a deadline only if one was said."""

data class Turn(
    val speaker: String,
    val start: Double,
    val end: Double,
    val text: String,
)

/** Setup: load every model the steps use. Call once. */
suspend fun loadModels(llm: String = "TheStageAI/gemma-4-E2B-it") {
    // Step 2 models: diarizer, speaker embedder, VAD, ASR...
    TheStageAI.start_model(
        model_name = "diar",
        engines_path = "TheStageAI/Nemotron-3-Diarization",
    )
    TheStageAI.start_model(
        model_name = "embed",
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
    // ...wired into one "who said what" model
    TheStageAI.start_model(
        model_name = "meeting",
        model_type = "nemotron-multispeaker",
        // composites have no bundle
        engines_path = "",
        config = mapOf(
            "diarization" to "diar",
            "embedding" to "embed",
            "vad" to "vad",
            "asr" to "asr",
        ),
    )
    // Step 4 model: Gemma 4 E2B writes the summary (text only)
    TheStageAI.start_model(
        model_name = "llm",
        engines_path = llm,
        model_type = "gemma4-vl",
    )
}

/** Steps 1 to 5. Returns the text of notes.md. */
suspend fun runMeetingNotes(
    audio: File,
    out: File,
    log: (String) -> Unit,
): String {
    // Step 1: audio the models accept
    val samples = readWav16kMono(audio)
    log("audio: ${"%.1f".format(samples.size / 16000.0)} s")

    // Step 2: who said what
    val t0 = System.nanoTime()
    val rows = TheStageAI.infer(
        model_name = "meeting",
        input_json = mapOf("audio" to samples),
    )
    // one row per turn ("turn" to {...}), then the speakers and a profile
    @Suppress("UNCHECKED_CAST")
    val turns = rows.mapNotNull { it["turn"] as? Map<String, Any?> }.map { t ->
        Turn(
            speaker = (t["identity"] ?: t["speaker"]).toString(),
            start = (t["start"] as Number).toDouble(),
            end = (t["end"] as Number).toDouble(),
            text = (t["text"] ?: "").toString().trim(),
        )
    }.filter { it.text.isNotEmpty() }
    log("turns: ${turns.size}, asr: ${since(t0)} s")

    // Step 3: a transcript people can read
    val merged = mutableListOf<Turn>()
    for (t in turns) {
        val last = merged.lastOrNull()
        val sameSpeaker = last != null && last.speaker == t.speaker
        if (sameSpeaker && t.start - last!!.end < 2.0) {
            merged[merged.size - 1] = last.copy(
                end = t.end,
                text = last.text + " " + t.text,
            )
        } else merged += t
    }
    val lines = merged.map {
        "[${clock(it.start)}] ${display(it.speaker)}: ${it.text}"
    }

    // Step 4: summary and next steps (map, then reduce)
    val t1 = System.nanoTime()
    val chunks = chunks(lines, maxChars = 6_000)
    val partials = chunks.map { llm(it, MAP_PROMPT) }
    val summary = llm(partials.joinToString("\n\n"), REDUCE_PROMPT)
    log("llm: ${since(t1)} s, ${chunks.size} chunk(s)")
    val minutes = samples.size / 16000.0 / 60
    val total = (System.nanoTime() - t0) / 1e9
    log(
        "total: ${"%.1f".format(total)} s, " +
            "${"%.1f".format(total / minutes)} s per audio minute"
    )

    // Step 5: write the recap to a file
    val title = audio.nameWithoutExtension
    val transcript = lines.joinToString("\n\n")
    val notes =
        "# $title\n\n${summary.trim()}\n\n## Transcript\n\n$transcript\n"
    out.writeText(notes)
    log("wrote $out")
    return notes
}

/** One LLM call: greedy, thinking off, so the same meeting gives the
 *  same notes. */
// One model call, thinking off. Gemma 4 decodes greedily on Android,
// so the same meeting gives the same notes.
suspend fun llm(prompt: String, system: String): String =
    TheStageAI.infer(
        model_name = "llm",
        input_json = mapOf(
            "prompt" to prompt,
            "system_prompt" to system,
            "max_new_tokens" to 400,
            "enable_thinking" to false,
        ),
    )[0]["text"].toString().trim()

/** 16-bit PCM WAV (16 kHz mono) to floats in [-1, 1]. */
fun readWav16kMono(file: File): FloatArray {
    val bytes = file.readBytes()
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(
        buf.getShort(22).toInt() == 1 && buf.getInt(24) == 16_000 &&
            buf.getShort(34).toInt() == 16
    ) { "Need 16 kHz mono 16-bit WAV" }
    // walk RIFF chunks to "data"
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

/** SPEAKER_00 / speaker-0 -> "Speaker 1"; saved names stay. */
fun display(id: String): String {
    val m = Regex("^speaker[-_]?(\\d+)$", RegexOption.IGNORE_CASE)
        .find(id) ?: return id
    return "Speaker ${m.groupValues[1].toInt() + 1}"
}

/** 75.3 -> "01:15" */
fun clock(s: Double): String =
    "%02d:%02d".format(s.toInt() / 60, s.toInt() % 60)

/** Lines grouped into chunks of at most [maxChars] characters. */
fun chunks(lines: List<String>, maxChars: Int): List<String> {
    val out = mutableListOf<String>()
    val current = StringBuilder()
    for (line in lines) {
        if (current.isNotEmpty() &&
            current.length + line.length + 1 > maxChars
        ) {
            out += current.toString()
            current.clear()
        }
        if (current.isNotEmpty()) current.append('\n')
        current.append(line)
    }
    if (current.isNotEmpty()) out += current.toString()
    return out
}

private fun since(t: Long): String =
    "%.1f".format((System.nanoTime() - t) / 1e9)
