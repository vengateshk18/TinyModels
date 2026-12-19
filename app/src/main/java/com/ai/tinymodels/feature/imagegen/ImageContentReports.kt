package com.ai.tinymodels.feature.imagegen

import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal enum class ImageReportCategory(val wireName: String) {
    SEXUAL("sexual"), VIOLENT("violent"), HARMFUL("harmful"), OTHER("other")
}

/**
 * User-initiated only. No prompt, image, seed, path, account, logs, ad ID or analytics.
 * Recipient returns 2xx application/json {"accepted":true} only after accepting the report.
 * Identical Idempotency-Key values are retries of one report, not a device/user identifier.
 */
internal class ImageContentReports(endpoint: String, client: OkHttpClient = OkHttpClient()) {
    private val url = endpoint.trim().toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
    }
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).cookieJar(CookieJar.NO_COOKIES)
        .callTimeout(10, TimeUnit.SECONDS).build()
    val configured: Boolean get() = url != null

    /** Blocking IO; callers use Dispatchers.IO. Only an acknowledged report counts as sent. */
    fun submit(
        category: ImageReportCategory,
        modelId: String,
        version: String,
        reportId: UUID = UUID.randomUUID(),
    ): Boolean {
        val target = url ?: return false
        val payload = JSONObject().put("category", category.wireName)
            .put("model", modelId.takeIf { it.matches(PUBLIC_LABEL) } ?: "unknown")
            .put("appVersion", version.takeIf { it.matches(PUBLIC_LABEL) } ?: "unknown")
        val req = Request.Builder().url(target)
            .header("Idempotency-Key", reportId.toString())
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        return try {
            http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                val type = body.contentType()
                if (type?.type != "application" || type.subtype != "json") return false
                val source = body.source()
                if (source.request(4097)) return false
                val json = JSONTokener(source.readUtf8())
                val document = json.nextValue() as? JSONObject ?: return false
                json.nextClean() == '\u0000' && document.opt("accepted") == true
            }
        } catch (_: IOException) {
            false
        } catch (_: JSONException) {
            false
        }
    }

    private companion object {
        val PUBLIC_LABEL = Regex("[A-Za-z0-9._+-]{1,128}")
    }
}
