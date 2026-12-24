package ai.thestage.qlip.tutor_read_aloud

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    // Step 4: the number rules (Numbers.kt) for the Flutter UI
    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, "tutor_read_aloud/numbers")
            .setMethodCallHandler { call, result ->
                if (call.method == "say") {
                    result.success(Numbers.say(call.argument<String>("text")!!))
                } else {
                    result.notImplemented()
                }
            }
    }
}
