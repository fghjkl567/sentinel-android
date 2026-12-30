package dev.sentinel.android

import android.content.Context
import android.net.Uri
import dev.sentinel.android.cell.CachedCellTowerRecord
import dev.sentinel.android.cell.CellRadioType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.util.Locale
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

    data class AreaResult(
        val towers: List<CachedCellTowerRecord>,
        val message: String,
        val fromCache: Boolean
    )

    private val cache = OpenCellIdLimits.newCache<String, OpenCellIdLimits.CacheEntry<Result>>()
    private val areaCache = OpenCellIdLimits.newCache<String, OpenCellIdLimits.CacheEntry<AreaResult>>(32)
    private var lastRequestAtMs = 0L
    @Volatile
    var cacheTtlMs: Long? = OpenCellIdLimits.MAX_CACHE_TTL_MS

    fun clearCache() {
        synchronized(cache) { cache.clear() }
        synchronized(areaCache) { areaCache.clear() }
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

    internal fun nonNegativeLong(json: JSONObject, field: String): Long? =
        json.opt(field)?.toString()?.toLongOrNull()?.takeIf { it >= 0L }

    /**
     * Loads up to [limit] known real base stations within a ~1.7 km × 1.7 km bounding box around
     * [centerLat]/[centerLon] (for example, around the serving tower's coordinates — zero GPS required)
     * using OpenCellID's `cell/getInArea` endpoint so they can be cached into Room and displayed on the map.
     */
    suspend fun lookupInArea(
        context: Context,
        apiKey: String,
        centerLat: Double,
        centerLon: Double,
        mcc: Int? = null,
        mnc: Int? = null,
        halfSideMeters: Double = 850.0,
        limit: Int = 50
    ): AreaResult = withContext(Dispatchers.IO) {
        val isRussian = UiText.isRussian(context)
        val key = apiKey.trim()
        if (key.isEmpty()) {
            return@withContext AreaResult(
                towers = emptyList(),
                message = UiText.get(isRussian, "Укажите API-ключ OpenCellID в Настройках.", "Configure an OpenCellID API key in Settings."),
                fromCache = false
            )
        }
        val bbox = OpenCellIdLimits.computeAreaBbox(centerLat, centerLon, halfSideMeters)
            ?: return@withContext AreaResult(
                towers = emptyList(),
                message = UiText.get(isRussian, "Нет корректного ориентира (координат БС) для поиска вокруг.", "No valid reference tower coordinates available for area search."),
                fromCache = false
            )
        val safeLimit = limit.coerceIn(1, 50)
        val cacheKey = "${"%.3f".format(Locale.US, centerLat)}:${"%.3f".format(Locale.US, centerLon)}:${mcc ?: "*"}:${mnc ?: "*"}"
        val now = System.currentTimeMillis()
        synchronized(areaCache) {
            OpenCellIdLimits.getFresh(areaCache, cacheKey, now, cacheTtlMs)?.let { cached ->
                return@withContext cached.copy(
                    fromCache = true,
                    message = UiText.get(
                        isRussian,
                        "БС в радиусе загружены из локального кэша: ${cached.towers.size}.",
                        "Area towers loaded from local cache: ${cached.towers.size}."
                    )
                )
            }
        }
        synchronized(cache) {
            if (now - lastRequestAtMs < MIN_REQUEST_INTERVAL_MS) {
                return@withContext AreaResult(
                    towers = emptyList(),
                    message = UiText.get(isRussian, "Подождите несколько секунд перед следующим запросом.", "Wait a few seconds before the next request."),
                    fromCache = false
                )
            }
            lastRequestAtMs = now
        }

        var connection: HttpsURLConnection? = null
        try {
            val builder = Uri.parse("https://opencellid.org/cell/getInArea").buildUpon()
                .appendQueryParameter("key", key)
                .appendQueryParameter("BBOX", bbox)
                .appendQueryParameter("limit", safeLimit.toString())
                .appendQueryParameter("format", "json")
            mcc?.takeIf { it in 0..999 }?.let { builder.appendQueryParameter("mcc", it.toString()) }
            mnc?.takeIf { it in 0..999 }?.let { builder.appendQueryParameter("mnc", it.toString()) }

            connection = URL(builder.build().toString()).openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.requestMethod = "GET"

            val status = connection.responseCode
            if (status in 300..399) {
                return@withContext AreaResult(
                    towers = emptyList(),
                    message = UiText.get(isRussian, "OpenCellID вернул перенаправление (HTTP $status); запрос остановлен ради защиты ключа.", "OpenCellID returned a redirect (HTTP $status); stopped to protect API key."),
                    fromCache = false
                )
            }
            if (status !in 200..299) {
                return@withContext AreaResult(
                    towers = emptyList(),
                    message = UiText.get(isRussian, "OpenCellID (район БС) вернул HTTP $status.", "OpenCellID area lookup returned HTTP $status."),
                    fromCache = false
                )
            }

            val body = connection.inputStream.use { OpenCellIdLimits.readUtf8(it, OpenCellIdLimits.MAX_AREA_RESPONSE_BYTES) }
            val parsed = parseAreaResponse(body, System.currentTimeMillis(), isRussian)
            if (parsed.towers.isNotEmpty()) {
                synchronized(areaCache) {
                    areaCache[cacheKey] = OpenCellIdLimits.CacheEntry(parsed, System.currentTimeMillis())
                }
            }
            parsed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AreaResult(
                towers = emptyList(),
                message = UiText.get(isRussian, "Не удалось загрузить БС в радиусе из OpenCellID. Проверьте сеть, ключ и лимит запросов.", "Could not load nearby towers from OpenCellID. Check network, API key, and quota."),
                fromCache = false
            )
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseAreaResponse(body: String, nowMs: Long, isRussian: Boolean): AreaResult {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return AreaResult(
                towers = emptyList(),
                message = UiText.get(isRussian, "OpenCellID вернул ответ в неизвестном формате.", "OpenCellID returned an unrecognized response format."),
                fromCache = false
            )

        val statusText = (json.opt("status") as? String)?.trim()?.lowercase()
        val errorText = ((json.opt("error") as? String) ?: (json.opt("message") as? String))?.trim()?.lowercase()
        val errorCode = nonNegativeInt(json, "code")
        if (statusText == "error" || json.has("error")) {
            val msg = when {
                errorCode == 2 || errorText?.contains("key") == true || errorText?.contains("token") == true || errorText?.contains("auth") == true ->
                    UiText.get(isRussian, "OpenCellID отклонил API-ключ. Проверьте ключ в Настройках.", "OpenCellID rejected the API key. Check it in Settings.")
                errorCode == 4 || errorCode == 5 || errorText?.contains("limit") == true || errorText?.contains("quota") == true || errorText?.contains("balance") == true ->
                    UiText.get(isRussian, "Превышен лимит запросов OpenCellID. Попробуйте позже.", "OpenCellID request limit reached. Try again later.")
                errorCode == 1 || errorText?.contains("not found") == true || errorText?.contains("no cell") == true ->
                    UiText.get(isRussian, "В базе OpenCellID нет БС в этом квадрате (~1.7 км).", "OpenCellID has no towers recorded in this ~1.7 km area.")
                else ->
                    UiText.get(isRussian, "OpenCellID сообщил об ошибке запроса района БС.", "OpenCellID reported an error fetching area towers.")
            }
            return AreaResult(towers = emptyList(), message = msg, fromCache = false)
        }

        val cellsArray = json.optJSONArray("cells")
            ?: return AreaResult(
                towers = emptyList(),
                message = UiText.get(isRussian, "В ответе OpenCellID нет списка БС для этого квадрата.", "OpenCellID response contained no cells for this area."),
                fromCache = false
            )

        val records = ArrayList<CachedCellTowerRecord>(minOf(cellsArray.length(), 50))
        for (i in 0 until minOf(cellsArray.length(), 50)) {
            val obj = cellsArray.optJSONObject(i) ?: continue
            val mcc = nonNegativeInt(obj, "mcc")?.takeIf { it in 1..999 } ?: continue
            val mnc = nonNegativeInt(obj, "mnc")?.takeIf { it in 0..999 } ?: continue
            val lac = nonNegativeInt(obj, "lac") ?: continue
            val cid = nonNegativeLong(obj, "cellid") ?: nonNegativeLong(obj, "cid") ?: continue
            val lat = obj.optDouble("lat", Double.NaN)
            val lon = obj.optDouble("lon", Double.NaN)
            if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            if (lat == 0.0 && lon == 0.0) continue
            val radioStr = (obj.opt("radio") as? String)?.trim()?.uppercase(Locale.US).orEmpty()
            val radio = when (radioStr) {
                "GSM" -> CellRadioType.GSM
                "UMTS", "WCDMA" -> CellRadioType.WCDMA
                "LTE" -> CellRadioType.LTE
                "NR", "5G" -> CellRadioType.NR
                "CDMA" -> CellRadioType.CDMA
                else -> CellRadioType.UNKNOWN
            }
            val range = nonNegativeInt(obj, "range")
            records += CachedCellTowerRecord(
                mcc = mcc,
                mnc = mnc,
                lac = lac,
                cid = cid,
                radioType = radio,
                latitude = lat,
                longitude = lon,
                accuracyMeters = range,
                source = "OPEN_CELL_ID_AREA",
                updatedAtMs = nowMs
            )
        }
        val msg = if (records.isEmpty()) {
            UiText.get(isRussian, "В базе OpenCellID не найдено БС в этом квадрате (~1.7 км).", "No towers found in OpenCellID for this ~1.7 km area.")
        } else {
            UiText.get(
                isRussian,
                "Загружено БС в радиусе (~1.7 км): ${records.size} — сохранены в офлайн-базу Room и нанесены на карту.",
                "Loaded nearby towers (~1.7 km): ${records.size} — saved to offline Room DB and plotted on map."
            )
        }
        return AreaResult(towers = records, message = msg, fromCache = false)
    }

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
