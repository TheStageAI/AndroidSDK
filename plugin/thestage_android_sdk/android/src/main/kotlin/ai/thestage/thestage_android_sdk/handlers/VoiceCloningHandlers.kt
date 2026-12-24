package ai.thestage.thestage_android_sdk.handlers

import ai.thestage.qlip.TheStageAI
import ai.thestage.qlip.models.tts.ClonedVoice
import ai.thestage.thestage_android_sdk.TheStageFlutterPlugin
import ai.thestage.thestage_android_sdk.internal.__fail
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ----------------------------------------------------------------------
// VoiceCloningHandlers
// ----------------------------------------------------------------------
// Voices cloned on the device: make one from a recording, import
// one made elsewhere (a Neuphonic `.mtv` file), list, rename, delete. Keys are read by name on the Dart side
// (lib/src/thestage_flutter_sdk.dart, ClonedVoice.from_map).

/** `clone_voice(model_name, audio, sample_rate, transcript,
 *  language, name?, encoder_path?)` -> Map (a voice). */
internal fun TheStageFlutterPlugin.__handle_clone_voice(
    call: MethodCall,
    result: MethodChannel.Result,
) {
    @Suppress("UNCHECKED_CAST")
    val args = call.arguments as? Map<String, Any?>
    val model_name = args?.get("model_name") as? String
    val audio = when (val a = args?.get("audio")) {
        is FloatArray -> a
        is DoubleArray -> FloatArray(a.size) { a[it].toFloat() }
        is List<*> -> FloatArray(a.size) {
            (a[it] as Number).toFloat() }
        else -> null
    }
    val rate = (args?.get("sample_rate") as? Number)?.toInt()
    val transcript = args?.get("transcript") as? String
    val language = args?.get("language") as? String
    if (model_name == null || audio == null || rate == null ||
        transcript == null || language == null
    ) {
        __fail(result, "clone_voice needs model_name, audio, " +
            "sample_rate, transcript and language.")
        return
    }
    val name = args["name"] as? String
    val encoder = (args["encoder_path"] as? String)
        ?.takeIf { it.isNotEmpty() }
    __scope.launch(Dispatchers.Default) {
        try {
            val v = if (encoder != null) {
                TheStageAI.clone_voice(model_name, audio, rate,
                    transcript, language, name, encoder)
            } else {
                TheStageAI.clone_voice(model_name, audio, rate,
                    transcript, language, name)
            }
            withContext(Dispatchers.Main) {
                result.success(__voice_map(v))
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { __fail(result, e) }
        }
    }
}

/** `import_voice(model_name, data, transcript, language, name?)`
 *  -> Map (a voice): a Neuphonic voice file (`.mtv`) as bytes. */
internal fun TheStageFlutterPlugin.__handle_import_voice(
    call: MethodCall,
    result: MethodChannel.Result,
) {
    @Suppress("UNCHECKED_CAST")
    val args = call.arguments as? Map<String, Any?>
    val model_name = args?.get("model_name") as? String
    val data = args?.get("data") as? ByteArray
    val transcript = args?.get("transcript") as? String
    val language = args?.get("language") as? String
    if (model_name == null || data == null || transcript == null ||
        language == null
    ) {
        __fail(result, "import_voice needs model_name, data, " +
            "transcript and language.")
        return
    }
    val name = args["name"] as? String
    __scope.launch(Dispatchers.Default) {
        try {
            val v = TheStageAI.import_voice(model_name, data, transcript,
                language, name)
            withContext(Dispatchers.Main) {
                result.success(__voice_map(v))
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { __fail(result, e) }
        }
    }
}

/** `cloned_voices()` -> List<Map>, sorted by name. */
internal fun TheStageFlutterPlugin.__handle_cloned_voices(
    result: MethodChannel.Result,
) {
    try {
        result.success(TheStageAI.cloned_voices.all.map(::__voice_map))
    } catch (e: Exception) {
        __fail(result, e)
    }
}

/** `delete_cloned_voice(voice_id)` -> bool (false: none). */
internal fun TheStageFlutterPlugin.__handle_delete_cloned_voice(
    call: MethodCall,
    result: MethodChannel.Result,
) {
    @Suppress("UNCHECKED_CAST")
    val id = (call.arguments as? Map<String, Any?>)
        ?.get("voice_id") as? String
    if (id == null) {
        __fail(result, "Missing voice_id.")
        return
    }
    try {
        result.success(TheStageAI.cloned_voices.remove(id))
    } catch (e: Exception) {
        __fail(result, e)
    }
}

/** `rename_cloned_voice(voice_id, name)` -> Map (the voice). */
internal fun TheStageFlutterPlugin.__handle_rename_cloned_voice(
    call: MethodCall,
    result: MethodChannel.Result,
) {
    @Suppress("UNCHECKED_CAST")
    val args = call.arguments as? Map<String, Any?>
    val id = args?.get("voice_id") as? String
    val name = args?.get("name") as? String
    if (id == null || name == null) {
        __fail(result, "Missing voice_id or name.")
        return
    }
    try {
        result.success(__voice_map(
            TheStageAI.cloned_voices.rename(id, name)))
    } catch (e: Exception) {
        __fail(result, e)
    }
}

private fun __voice_map(v: ClonedVoice): Map<String, Any> = mapOf(
    "voice_id" to v.id,
    "name" to v.name,
    "language" to v.language,
    "transcript" to v.transcript,
    "seconds" to v.seconds,
    "created_ms" to v.created_ms,
)
