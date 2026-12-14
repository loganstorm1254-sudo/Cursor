package com.onehome.launcher

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

object WeatherClient {
    fun currentCelsius(latitude: Double, longitude: Double): Int? {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m",
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
        }
        return try {
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val temp = JSONObject(body).getJSONObject("current").getDouble("temperature_2m")
            temp.roundToInt()
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
