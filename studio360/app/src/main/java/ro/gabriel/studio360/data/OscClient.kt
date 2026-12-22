package ro.gabriel.studio360.data

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Local-only client for the Open Spherical Camera (OSC) protocol.
 *
 * Talks exclusively to the camera's own Wi-Fi hotspot gateway
 * (default 192.168.42.1) over plain HTTP on the local link.
 * No cloud, no account, no serial-number check, no telemetry:
 * this class cannot reach the internet and contains no external host.
 *
 * Note: OSC availability depends on the camera firmware/mode. On recent
 * models the hotspot SSID ends in ".OSC" when OSC is active. If the X5
 * does not answer, full control requires the vendor's official SDK
 * (application + appId/secretKey from Insta360) - see README.
 */
class OscClient(private val host: String = DEFAULT_HOST) {

    data class Result(val ok: Boolean, val body: String, val error: String? = null)

    fun info(): Result = get("/osc/info")

    fun state(): Result = post("/osc/state", "{}")

    fun listFiles(entryCount: Int = 50): Result = command(
        "camera.listFiles",
        JSONObject()
            .put("fileType", "all")
            .put("entryCount", entryCount)
            .put("maxThumbSize", 0)
    )

    fun takePicture(): Result = command("camera.takePicture", JSONObject())

    fun startCapture(): Result = command("camera.startCapture", JSONObject())

    fun stopCapture(): Result = command("camera.stopCapture", JSONObject())

    private fun command(name: String, params: JSONObject): Result {
        val payload = JSONObject().put("name", name).put("parameters", params)
        return post("/osc/commands/execute", payload.toString())
    }

    private fun get(path: String): Result = request(path, null)

    private fun post(path: String, json: String): Result = request(path, json)

    private fun request(path: String, json: String?): Result {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("http://$host$path").openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 8000
                requestMethod = if (json == null) "GET" else "POST"
                if (json != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json;charset=utf-8")
                }
            }
            if (json != null) conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
            } ?: ""
            Result(ok = code in 200..299, body = body, error = if (code in 200..299) null else "HTTP $code")
        } catch (e: Exception) {
            Result(ok = false, body = "", error = e.message ?: e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val DEFAULT_HOST = "192.168.42.1"
    }
}

/** Pretty-print a JSON payload for display; falls back to raw text. */
fun prettyJson(raw: String): String = runCatching {
    when {
        raw.trimStart().startsWith("{") -> JSONObject(raw).toString(2)
        else -> raw
    }
}.getOrDefault(raw)
