package ro.gabriel.studio360

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Local control of the camera over its own Wi-Fi hotspot using the open
 * OSC (Open Spherical Camera) protocol. No vendor servers, no account,
 * no serial-number checks: the phone talks directly to 192.168.42.1.
 *
 * Availability depends on the camera firmware/mode. If the camera does
 * not answer OSC, every call returns a readable error instead of
 * pretending to work.
 */
object OscClient {

    private const val BASE = "http://192.168.42.1"

    suspend fun info(): String = get("$BASE/osc/info")

    suspend fun state(): String = post("$BASE/osc/state", "{}")

    suspend fun listFiles(): String = execute(
        """{"name":"camera.listFiles","parameters":{"fileType":"all","entryCount":50,"maxThumbSize":0}}"""
    )

    suspend fun takePicture(): String = execute("""{"name":"camera.takePicture"}""")

    suspend fun startCapture(): String = execute("""{"name":"camera.startCapture"}""")

    suspend fun stopCapture(): String = execute("""{"name":"camera.stopCapture"}""")

    private suspend fun execute(body: String): String =
        post("$BASE/osc/commands/execute", body)

    suspend fun postPublic(url: String, body: String): String = post(url, body)

    /** Downloads a camera file over the local hotspot into app storage. */
    suspend fun download(
        context: android.content.Context,
        fileUrl: String
    ): String = withContext(Dispatchers.IO) {
        try {
            val name = fileUrl.substringAfterLast('/').ifBlank { "camera-file" }
            val dir = java.io.File(
                context.getExternalFilesDir(null),
                "Movies/360Studio/descarcate"
            ).apply { mkdirs() }
            val out = java.io.File(dir, name)
            val conn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 60000
            }
            conn.inputStream.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            conn.disconnect()
            "Descărcat local: ${out.absolutePath} (${out.length() / 1024} KB)"
        } catch (e: Exception) {
            "Descărcarea a eșuat: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 6000
                requestMethod = "GET"
            }
            readResponse(conn)
        } catch (e: Exception) {
            "Eroare: ${e.message ?: e.javaClass.simpleName}. " +
                "Verifică dacă ești conectat la hotspotul camerei X5."
        }
    }

    private suspend fun post(url: String, body: String): String = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 8000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json;charset=utf-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            readResponse(conn)
        } catch (e: Exception) {
            "Eroare: ${e.message ?: e.javaClass.simpleName}. " +
                "Verifică dacă ești conectat la hotspotul camerei X5."
        }
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let {
            BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
        } ?: ""
        conn.disconnect()
        return if (text.isBlank()) "HTTP $code (răspuns gol)" else text.take(4000)
    }
}

/** Extra OSC operations, appended as extension functions. */
suspend fun OscClient.getOptions(): String = executePublic(
    """{"name":"camera.getOptions","parameters":{"optionNames":["captureMode","fileFormat","exposureProgram","iso","shutterSpeed","whiteBalance","remainingSpace","totalSpace","batteryLevel"]}}"""
)

suspend fun OscClient.setCaptureMode(mode: String): String = executePublic(
    """{"name":"camera.setOptions","parameters":{"options":{"captureMode":"$mode"}}}"""
)

suspend fun OscClient.setFileFormat(type: String, width: Int, height: Int, framerate: Int): String =
    executePublic(
        """{"name":"camera.setOptions","parameters":{"options":{"fileFormat":{"type":"$type","width":$width,"height":$height,"framerate":$framerate}}}}"""
    )

suspend fun OscClient.deleteFile(fileUrl: String): String = executePublic(
    """{"name":"camera.delete","parameters":{"fileUrls":["$fileUrl"]}}"""
)

suspend fun OscClient.executePublic(body: String): String =
    postPublic("http://192.168.42.1/osc/commands/execute", body)
