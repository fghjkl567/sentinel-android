package dev.sentinel.android.cell.data.remote

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object CellRemoteClientFactory {
    fun createHardenedHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    fun createBeaconDbApi(client: OkHttpClient = createHardenedHttpClient()): BeaconDbApi =
        Retrofit.Builder()
            .baseUrl(BeaconDbApi.BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BeaconDbApi::class.java)

    fun createUnwiredLabsApi(client: OkHttpClient = createHardenedHttpClient()): UnwiredLabsApi =
        Retrofit.Builder()
            .baseUrl(UnwiredLabsApi.BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(UnwiredLabsApi::class.java)
}
