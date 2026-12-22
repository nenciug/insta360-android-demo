package ro.gabriel.studio360

import android.app.Application
import android.content.Context
import com.arashivision.sdk.camera.InstaCameraSDK
import com.arashivision.sdk.media.InstaMediaSDK

/**
 * Bridge to the official camera SDK (com.arashivision.sdk:sdk-camera
 * 2.3.2, from the SDK archive Gabriel provided (same demo as the initial
 * commit 9dc4ba1 "Prima incarcare").
 *
 * The SDK is only initialized when Gabriel explicitly taps the button in
 * the Camera tab. Nothing here runs at app start, and the app itself
 * sends no data anywhere. Note: the vendor SDK's own activation flow
 * (appId/secretKey, entered by Gabriel and stored only on the device)
 * is the vendor's process; it is never triggered automatically.
 */
object SdkBridge {

    @Volatile
    var initialized: Boolean = false
        private set

    fun init(context: Context): String {
        if (initialized) return "SDK-ul oficial e deja inițializat."
        return try {
            val app = context.applicationContext as Application
            InstaCameraSDK.init(app) {
                cacheDir = app.externalCacheDir?.absolutePath
            }
            InstaMediaSDK.init(app)
            initialized = true
            "SDK-ul oficial a fost inițializat local. " +
                "Conectarea completă (preview live, moduri, stitching) " +
                "se face prin SDK, după activarea cu datele tale de dezvoltator."
        } catch (e: Exception) {
            "Inițializarea SDK a eșuat: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun saveDeveloperKeys(context: Context, appId: String, secretKey: String) {
        context.getSharedPreferences("sdk_local", Context.MODE_PRIVATE)
            .edit()
            .putString("app_id", appId.trim())
            .putString("secret_key", secretKey.trim())
            .apply()
    }

    fun hasDeveloperKeys(context: Context): Boolean {
        val prefs = context.getSharedPreferences("sdk_local", Context.MODE_PRIVATE)
        return !prefs.getString("app_id", "").isNullOrBlank() &&
            !prefs.getString("secret_key", "").isNullOrBlank()
    }
}
