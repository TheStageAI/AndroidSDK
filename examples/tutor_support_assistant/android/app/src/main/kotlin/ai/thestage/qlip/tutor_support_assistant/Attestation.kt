package ai.thestage.qlip.tutor_support_assistant

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenProvider
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/**
 * Step 2: proof that the request comes from your genuine app (Play
 * Integrity). Set [CLOUD_PROJECT_NUMBER] to your Google Cloud project
 * number and install the app from Play to get real tokens; while it is
 * 0, [integrityToken] returns "dev", which only the dev gateway accepts.
 */
class Attestation(private val context: Context) {
    private var provider: StandardIntegrityTokenProvider? = null

    suspend fun integrityToken(body: String): String {
        if (CLOUD_PROJECT_NUMBER == 0L) return "dev"
        // once per app launch (takes a moment)
        val p = provider ?: IntegrityManagerFactory
            .createStandard(context.applicationContext)
            .prepareIntegrityToken(
                PrepareIntegrityTokenRequest.builder()
                    .setCloudProjectNumber(CLOUD_PROJECT_NUMBER)
                    .build(),
            )
            .await()
            .also { provider = it }
        // each session: bind the token to this exact request
        return p.request(
            StandardIntegrityTokenRequest.builder()
                .setRequestHash(sha256Hex(body))
                .build(),
        ).await().token()
    }

    private fun sha256Hex(s: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val CLOUD_PROJECT_NUMBER = 0L
    }
}
