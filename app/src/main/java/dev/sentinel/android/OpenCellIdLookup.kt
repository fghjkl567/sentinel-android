package dev.sentinel.android

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Explicit OpenCellID lookup. API keys are accepted only for this call and
 * are never persisted or logged. Cell identifiers are sent to OpenCellID.
 */
object OpenCellIdLookup {
    data class Result(
        val latitude: Double?,
        val longitude: Double?,
        val rangeMeters: Int?,
        val samples: Int?,
        val radio: String?,
        val message: String,
        val fromCache: Boolean
    )

    private val cache = mutableMapOf<String, Result>()
    private var lastRequestAtMs = 0L

    suspend fun lookup(context: Context, apiKey: String, cell: CellularDiagnostics.CellObservation): Result =
        withContext(Dispatchers.IO) {
            val key = apiKey.trim()
            require(key.isNotEmpty()) { UiText.get(context, "Укажите API-ключ OpenCellID.", "Enter an OpenCellID API key.") }
            val mcc = cell.mcc?.toIntOrNull()
                ?: return@withContext unavailable(UiText.get(context, "Для этой соты нет MCC.", "MCC is unavailable for this cell."))
            val mnc = cell.mnc?.toIntOrNull()
                ?: return@withContext unavailable(UiText.get(context, "Для этой соты нет MNC.", "MNC is unavailable for this cell."))
            val areaCode = cell.areaCode
                ?: return@withContext unavailable(UiText.get(context, "Для этой соты нет TAC/LAC.", "TAC/LAC is unavailable for this cell."))
            val cellId = cell.cellId
                ?: return@withContext unavailable(UiText.get(context, "Для этой соты нет Cell ID.", "Cell ID is unavailable for this cell."))
            val radio = cell.databaseRadio
                ?: return@withContext unavailable(UiText.get(context, "Технология этой соты не поддерживается поиском.", "This cell technology is not supported by the lookup."))

            val cacheKey = "$mcc:$mnc:$areaCode:$cellId:$radio"
            synchronized(cache) {
                cache[cacheKey]?.let { return@withContext it.copy(fromCache = true, message = UiText.get(context, "Результат из локального кэша. ${it.message}", "Result from local cache. ${it.message}")) }
            }

            val now = System.currentTimeMillis()
            synchronized(cache) {
                if (now - lastRequestAtMs < MIN_REQUEST_INTERVAL_MS) {
                    return@withContext unavailable(UiText.get(context, "Подождите несколько секунд перед следующим запросом.", "Wait a few seconds before the next request."))
                }
                lastRequestAtMs = now
            }

            var connection: HttpsURLConnection? = null
            try {
                val uri = Uri.parse("https://opencellid.org/cell/get").buildUpon()
                    .appendQueryParameter("key", key)
                    .appendQueryParameter("mcc", mcc.toString())
                    .appendQueryParameter("mnc", mnc.toString())
                    .appendQueryParameter("lac", areaCode.toString())
                    .appendQueryParameter("cellid", cellId.toString())
                    .appendQueryParameter("radio", radio)
                    .appendQueryParameter("format", "json")
                    .build()
                connection = URL(uri.toString()).openConnection() as HttpsURLConnection
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.requestMethod = "GET"

                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    return@withContext unavailable(UiText.get(context, "OpenCellID вернул HTTP $status.", "OpenCellID returned HTTP $status."))
                }

                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext unavailable(UiText.get(context, "OpenCellID вернул ответ в неизвестном формате.", "OpenCellID returned an unrecognized response format."))
                if (!json.has("lat") || !json.has("lon")) {
                    val detail = json.optString("message").takeIf { it.isNotBlank() }
                    return@withContext unavailable(detail ?: UiText.get(context, "Сота не найдена в базе OpenCellID.", "Cell was not found in the OpenCellID database."))
                }

                val latitude = json.optDouble("lat", Double.NaN)
                val longitude = json.optDouble("lon", Double.NaN)
                if (!latitude.isFinite() || !longitude.isFinite() ||
                    latitude !in -90.0..90.0 || longitude !in -180.0..180.0
                ) {
                    return@withContext unavailable(UiText.get(context, "OpenCellID вернул некорректные координаты.", "OpenCellID returned invalid coordinates."))
                }
                val result = Result(
                    latitude = latitude,
                    longitude = longitude,
                    rangeMeters = json.optInt("range").takeIf { json.has("range") && it >= 0 },
                    samples = json.optInt("samples").takeIf { json.has("samples") },
                    radio = json.optString("radio").takeIf { it.isNotBlank() },
                    message = UiText.get(context, "Оценка из краудсорсинговой базы OpenCellID. Это не точные координаты антенны и не доказательство подмены соты.", "Estimate from the crowdsourced OpenCellID database. These are not precise antenna coordinates and do not prove cell spoofing."),
                    fromCache = false
                )
                synchronized(cache) { cache[cacheKey] = result }
                result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailable(UiText.get(context, "Не удалось связаться с OpenCellID. Проверьте сеть, ключ и лимит запросов.", "Could not reach OpenCellID. Check the network, API key and request limit."))
            } finally {
                connection?.disconnect()
            }
        }

    private fun unavailable(message: String) = Result(
        latitude = null,
        longitude = null,
        rangeMeters = null,
        samples = null,
        radio = null,
        message = message,
        fromCache = false
    )

    private const val MIN_REQUEST_INTERVAL_MS = 3_000L
}
