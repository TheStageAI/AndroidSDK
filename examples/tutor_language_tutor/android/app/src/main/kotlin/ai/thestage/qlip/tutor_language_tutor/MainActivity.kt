package ai.thestage.qlip.tutor_language_tutor

import android.Manifest
import android.content.pm.PackageManager
import io.flutter.embedding.android.FlutterActivity

class MainActivity : FlutterActivity() {

    // The SDK opens the microphone itself; Android needs RECORD_AUDIO
    // granted first. Ask at launch, as the voice_agent example does.
    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                1001,
            )
        }
    }
}
