package com.yrlwa.spacelingo.ai

import com.yrlwa.spacelingo.model.AppSettings
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class ApiException(
    val httpCode: Int?,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

object GrokApi {
    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    val webSocketClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    fun requireApiKey(apiKey: String): String {
        if (apiKey.isBlank()) throw ApiException(null, "请先在设置里填写 xAI API Key")
        return apiKey
    }

    fun url(settings: AppSettings, path: String): String = settings.normalizedBaseUrl + path

    fun url(baseUrl: String, path: String): String =
        AppSettings.normalizeBaseUrl(baseUrl) + path

    fun realtimeUrl(settings: AppSettings): String {
        val base = settings.normalizedBaseUrl
        val wsBase = when {
            base.startsWith("https://", ignoreCase = true) ->
                "wss://" + base.substring("https://".length)
            base.startsWith("http://", ignoreCase = true) ->
                "ws://" + base.substring("http://".length)
            base.startsWith("wss://", ignoreCase = true) ||
                base.startsWith("ws://", ignoreCase = true) -> base
            else -> "wss://$base"
        }.trimEnd('/')
        val model = URLEncoder.encode(settings.realtimeModel.trim(), "UTF-8")
        return "$wsBase/realtime?model=$model&reasoning.effort=none"
    }

    fun authorizedRequest(url: String, apiKey: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $apiKey")

    fun httpError(code: Int, body: String?): ApiException {
        val detail = parseErrorMessage(body)
        val message = when (code) {
            400 -> "请求被 xAI 拒绝（400）" + detail.suffix()
            401 -> "API Key 无效或没有权限（401）"
            403 -> "没有访问该模型的权限（403）" + detail.suffix()
            404 -> "接口不存在（404）" + detail.suffix() + "。请检查 Base URL 与模型名"
            413 -> "音频片段过大（413）"
            429 -> "请求过多或额度不足（429）" + detail.suffix()
            in 500..599 -> "xAI 服务暂时不可用（$code）" + detail.suffix()
            else -> "请求失败（$code）" + detail.suffix()
        }
        return ApiException(code, message)
    }

    fun parseErrorMessage(body: String?): String {
        if (body.isNullOrBlank()) return ""
        val parsed = runCatching {
            val json = JSONObject(body)
            when (val error = json.opt("error")) {
                is JSONObject -> error.optString("message").ifBlank { error.optString("code") }
                is String -> error
                else -> json.optString("message").ifBlank { json.optString("detail") }
            }
        }.getOrNull()
        return (parsed?.takeIf { it.isNotBlank() } ?: body).trim().take(300)
    }

    private fun String.suffix(): String = if (isBlank()) "" else "：$this"

    fun friendlyMessage(t: Throwable): String = when (t) {
        is ApiException -> t.message ?: "请求失败"
        is SocketTimeoutException -> "连接 xAI 超时，请检查 VPN/代理或稍后再试"
        is UnknownHostException -> "无法解析 xAI 域名，请检查网络/VPN"
        is ConnectException -> "无法连接 xAI，请检查网络/VPN"
        is SSLException -> "TLS 连接失败，请检查网络或代理"
        else -> t.message?.takeIf { it.isNotBlank() }?.take(240) ?: "请求失败（${t.javaClass.simpleName}）"
    }

    /**
     * Calls GET /models to verify base URL, API key and connectivity. Runs on the caller's
     * thread (use Dispatchers.IO).
     */
    fun listModels(apiKey: String, baseUrl: String): List<String> {
        requireApiKey(apiKey)
        val request = authorizedRequest(url(baseUrl, "/models"), apiKey)
            .header("Accept", "application/json")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw httpError(response.code, body)
            val json = JSONObject(body)
            val data: JSONArray = json.optJSONArray("data") ?: JSONArray()
            val ids = ArrayList<String>(data.length())
            for (i in 0 until data.length()) {
                val id = data.optJSONObject(i)?.optString("id").orEmpty()
                if (id.isNotBlank()) ids += id
            }
            return ids
        }
    }
}
