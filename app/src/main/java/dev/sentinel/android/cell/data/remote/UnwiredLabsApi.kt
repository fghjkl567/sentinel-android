package dev.sentinel.android.cell.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

data class UnwiredLabsCell(
    @SerializedName("lac") val lac: Int,
    @SerializedName("cid") val cid: Long,
    @SerializedName("signal") val signal: Int? = null
)

data class UnwiredLabsRequest(
    @SerializedName("token") val token: String,
    @SerializedName("radio") val radio: String?,
    @SerializedName("mcc") val mcc: Int,
    @SerializedName("mnc") val mnc: Int,
    @SerializedName("cells") val cells: List<UnwiredLabsCell>,
    @SerializedName("address") val address: Int = 0
)

data class UnwiredLabsResponse(
    @SerializedName("status") val status: String?,
    @SerializedName("lat") val lat: Double?,
    @SerializedName("lon") val lon: Double?,
    @SerializedName("accuracy") val accuracy: Int?,
    @SerializedName("message") val message: String? = null
)

interface UnwiredLabsApi {
    @POST("v2/process.php")
    suspend fun process(@Body request: UnwiredLabsRequest): Response<UnwiredLabsResponse>

    companion object {
        const val BASE_URL = "https://us1.unwiredlabs.com/"
    }
}
