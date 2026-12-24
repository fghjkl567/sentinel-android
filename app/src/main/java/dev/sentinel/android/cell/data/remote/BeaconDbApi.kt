package dev.sentinel.android.cell.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class BeaconDbCellTower(
    @SerializedName("radioType") val radioType: String?,
    @SerializedName("mobileCountryCode") val mobileCountryCode: Int,
    @SerializedName("mobileNetworkCode") val mobileNetworkCode: Int,
    @SerializedName("locationAreaCode") val locationAreaCode: Int,
    @SerializedName("cellId") val cellId: Long,
    @SerializedName("signalStrength") val signalStrength: Int? = null
)

data class BeaconDbRequest(
    @SerializedName("radioType") val radioType: String?,
    @SerializedName("considerIp") val considerIp: Boolean = false,
    @SerializedName("cellTowers") val cellTowers: List<BeaconDbCellTower>
)

data class BeaconDbLocation(
    @SerializedName("lat") val lat: Double?,
    @SerializedName("lng") val lng: Double?
)

data class BeaconDbResponse(
    @SerializedName("location") val location: BeaconDbLocation?,
    @SerializedName("accuracy") val accuracy: Double?
)

interface BeaconDbApi {
    @POST("v1/geolocate")
    suspend fun geolocate(
        @Body request: BeaconDbRequest,
        @Header("User-Agent") userAgent: String = DEFAULT_USER_AGENT
    ): Response<BeaconDbResponse>

    companion object {
        const val BASE_URL = "https://api.beacondb.net/"
        const val DEFAULT_USER_AGENT = "SentinelAndroid/0.3 (https://github.com/fghjkl567/sentinel-android)"
    }
}
