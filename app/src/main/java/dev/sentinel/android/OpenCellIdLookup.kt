package dev.sentinel.android

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection


object OpenCellIdLookup {
    data class Result(
        val latitude: Double?,
        val longitude: Double?,
        val rangeMeters: Int?,
        val samples: Int?,
        val radio: String?,
        val message: String,
        val fromCache: Boolean,
        val notFoundInDatabase: Boolean = false
    )

    private val cache = OpenCellIdLimits.newCache<String, OpenCellIdLimits.CacheEntry<Result>>()
    private var lastRequestAtMs = 0L
    @Volatile
    var cacheTtlMs: Long? = OpenCellIdLimits.MAX_CACHE_TTL_MS

    fun clearCache() {
        synchronized(cache) { cache.clear() }
    }

    suspend fun lookup(context: Context, apiKey: String, cell: CellularDiagnostics.CellObservation): Result =
        withContext(Dispatchers.IO) {
            val isRussian = UiText.isRussian(context)
            val key = apiKey.trim()
            require(key.isNotEmpty()) { UiText.get(isRussian, "Укажите API-ключ OpenCellID.", "Enter an OpenCellID API key.") }
            val mcc = cell.mcc?.toIntOrNull()
                ?: return@withContext unavailable(UiText.get(isRussian, "Для этой соты нет MCC.", "MCC is unavailable for this cell."))
            val mnc = cell.mnc?.toIntOrNull()
                ?: return@withContext unavailable(UiText.get(isRussian, "Для этой соты нет MNC.", "MNC is unavailable for this cell."))
            val areaCode = cell.areaCode
                ?: return@withContext unavailable(UiText.get(isRussian, "Для этой соты нет TAC/LAC.", "TAC/LAC is unavailable for this cell."))
            val cellId = cell.cellId
                ?: return@withContext unavailable(UiText.get(isRussian, "Для этой соты нет Cell ID.", "Cell ID is unavailable for this cell."))
            val radio = cell.databaseRadio
                ?: return@withContext unavailable(UiText.get(isRussian, "Технология этой соты не поддерживается поиском.", "This cell technology is not supported by the lookup."))

            val cacheKey = "$mcc:$mnc:$areaCode:$cellId:$radio"
            val now = System.currentTimeMillis()
            synchronized(cache) {
                OpenCellIdLimits.getFresh(cache, cacheKey, now, cacheTtlMs)?.let { cached ->
                    return@withContext cached.copy(
                        fromCache = true,
                        message = UiText.get(isRussian, "Результат из локального кэша. ${cached.message}", "Result from local cache. ${cached.message}")
                    )
                }
                if (now - lastRequestAtMs < MIN_REQUEST_INTERVAL_MS) {
                    return@withContext unavailable(UiText.get(isRussian, "Подождите несколько секунд перед следующим запросом.", "Wait a few seconds before the next request."))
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
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.requestMethod = "GET"

                val status = connection.responseCode
                if (status in 300..399) {
                    return@withContext unavailable(UiText.get(isRussian, "OpenCellID вернул перенаправление (HTTP $status); запрос остановлен ради защиты ключа.", "OpenCellID returned a redirect (HTTP $status); the request stopped to protect the API key."))
                }
                if (status !in 200..299) {
                    return@withContext unavailable(UiText.get(isRussian, "OpenCellID вернул HTTP $status.", "OpenCellID returned HTTP $status."))
                }

                val body = connection.inputStream.use { OpenCellIdLimits.readUtf8(it) }
                val result = parseResponse(body, isRussian)
                if (result.latitude != null && result.longitude != null) {
                    synchronized(cache) {
                        cache[cacheKey] = OpenCellIdLimits.CacheEntry(result, System.currentTimeMillis())
                    }
                }
                result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailable(UiText.get(isRussian, "Не удалось связаться с OpenCellID. Проверьте сеть, ключ и лимит запросов.", "Could not reach OpenCellID. Check the network, API key and request limit."))
            } finally {
                connection?.disconnect()
            }
        }

    internal fun parseResponse(body: String, isRussian: Boolean): Result {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return unavailable(UiText.get(isRussian, "OpenCellID вернул ответ в неизвестном формате.", "OpenCellID returned an unrecognized response format."))

        val statusText = (json.opt("status") as? String)?.trim()?.lowercase()
        val errorText = ((json.opt("error") as? String) ?: (json.opt("message") as? String))?.trim()?.lowercase()
        val errorCode = nonNegativeInt(json, "code")
        if (statusText == "error" || json.has("error")) {
            val isNotFound = errorCode == 1 || errorText?.contains("not found") == true
            val message = when {
                errorCode == 2 || errorText?.contains("key") == true || errorText?.contains("token") == true || errorText?.contains("auth") == true ->
                    UiText.get(isRussian, "OpenCellID отклонил API-ключ. Проверьте ключ и не публикуйте его.", "OpenCellID rejected the API key. Check the key and do not share it.")
                errorCode == 4 || errorCode == 5 || errorText?.contains("limit") == true || errorText?.contains("quota") == true || errorText?.contains("balance") == true ->
                    UiText.get(isRussian, "Превышен лимит запросов OpenCellID. Попробуйте позже.", "OpenCellID request limit reached. Try again later.")
                isNotFound ->
                    UiText.get(isRussian, "Сота не найдена в базе OpenCellID (фактор сомнительной БС).", "Cell was not found in the OpenCellID database (suspicious BS factor).")
                else ->
                    UiText.get(isRussian, "OpenCellID сообщил об ошибке обработки запроса.", "OpenCellID reported an error processing the request.")
            }
            return unavailable(message, notFoundInDatabase = isNotFound)
        }

        if (!json.has("lat") || !json.has("lon")) {
            return unavailable(
                UiText.get(isRussian, "Сота не найдена в базе OpenCellID (фактор сомнительной БС).", "Cell was not found in the OpenCellID database (suspicious BS factor)."),
                notFoundInDatabase = true
            )
        }

        val latitude = json.optDouble("lat", Double.NaN)
        val longitude = json.optDouble("lon", Double.NaN)
        if (!latitude.isFinite() || !longitude.isFinite() ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0
        ) {
            return unavailable(UiText.get(isRussian, "OpenCellID вернул некорректные координаты.", "OpenCellID returned invalid coordinates."))
        }
        return Result(
            latitude = latitude,
            longitude = longitude,
            rangeMeters = nonNegativeInt(json, "range"),
            samples = nonNegativeInt(json, "samples"),
            radio = (json.opt("radio") as? String)?.takeIf { it.isNotBlank() },
            message = UiText.get(isRussian, "Оценка из краудсорсинговой базы OpenCellID. Это не точные координаты антенны и не доказательство подмены соты.", "Estimate from the crowdsourced OpenCellID database. These are not precise antenna coordinates and do not prove cell spoofing."),
            fromCache = false
        )
    }

    // optInt silently turns malformed optional values into apparently measured zeroes.
    internal fun nonNegativeInt(json: JSONObject, field: String): Int? =
        json.opt(field)?.toString()?.toIntOrNull()?.takeIf { it >= 0 }

    private fun unavailable(message: String, notFoundInDatabase: Boolean = false) = Result(
        latitude = null,
        longitude = null,
        rangeMeters = null,
        samples = null,
        radio = null,
        message = message,
        fromCache = false,
        notFoundInDatabase = notFoundInDatabase
    )

    private const val MIN_REQUEST_INTERVAL_MS = 3_000L
}
