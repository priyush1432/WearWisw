package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val TAG = "WeatherRepository"

class WeatherRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun fetchWeatherForCity(cityName: String): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val cleanCity = cityName.trim().ifBlank { "New York" }
            val encoded = URLEncoder.encode(cleanCity, "UTF-8")
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
            val geoJson = getJson(geoUrl)
            val results = geoJson.optJSONArray("results")
            if (results == null || results.length() == 0) {
                return@withContext Result.failure(IllegalArgumentException("City '$cleanCity' not found."))
            }
            val first = results.getJSONObject(0)
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val resolvedName = first.optString("name", cleanCity)
            fetchWeatherForCoords(lat, lon, resolvedName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed fetching weather for city=$cityName", e)
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchWeatherFromDeviceLocation(fallbackCity: String): Result<WeatherInfo> {
        return try {
            val fused = LocationServices.getFusedLocationProviderClient(context)
            val location = fused.lastLocation.await()
            if (location != null) {
                val cityLabel = reverseGeocodeName(location.latitude, location.longitude) ?: "Local"
                fetchWeatherForCoords(location.latitude, location.longitude, cityLabel)
            } else {
                fetchWeatherForCity(fallbackCity)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Location unavailable, falling back to city=$fallbackCity", e)
            fetchWeatherForCity(fallbackCity)
        }
    }

    private suspend fun fetchWeatherForCoords(
        latitude: Double,
        longitude: Double,
        cityLabel: String
    ): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                "&timezone=auto"
            val json = getJson(url)
            val current = json.getJSONObject("current")
            val temp = current.getDouble("temperature_2m").roundToInt()
            val feelsLike = current.getDouble("apparent_temperature").roundToInt()
            val humidity = current.optInt("relative_humidity_2m", 50)
            val wind = current.optDouble("wind_speed_10m", 0.0).roundToInt()
            val code = current.optInt("weather_code", 0)
            val (condition, isRainy) = mapWmoCode(code)

            Result.success(
                WeatherInfo(
                    city = cityLabel,
                    temperatureC = temp,
                    feelsLikeC = feelsLike,
                    condition = condition,
                    isRainy = isRainy,
                    humidityPercent = humidity,
                    windKph = wind
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed fetching Open-Meteo forecast", e)
            Result.failure(e)
        }
    }

    private suspend fun reverseGeocodeName(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        runCatching {
            val geo = android.location.Geocoder(context)
            @Suppress("DEPRECATION")
            geo.getFromLocation(lat, lon, 1)?.firstOrNull()?.let { addr ->
                addr.locality ?: addr.subAdminArea ?: addr.adminArea
            }
        }.getOrNull()
    }

    private fun getJson(url: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "WearWiseAI-Android/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Weather service returned HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            return JSONObject(body)
        }
    }

    private fun mapWmoCode(code: Int): Pair<String, Boolean> = when (code) {
        0 -> "Clear" to false
        1, 2 -> "Partly Cloudy" to false
        3 -> "Overcast" to false
        45, 48 -> "Foggy" to false
        51, 53, 55, 56, 57 -> "Drizzle" to true
        61, 63, 65, 66, 67 -> "Rain" to true
        71, 73, 75, 77 -> "Snow" to false
        80, 81, 82 -> "Showers" to true
        85, 86 -> "Snow Showers" to false
        95, 96, 99 -> "Thunderstorm" to true
        else -> "Mild" to false
    }
}
