package com.ai.tinymodels.feature.imagegen

import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ImageContentReportsTest {
    private val endpoint = "https://reports.example.test/v1/image-reports"
    private fun client(code: Int, body: String, read: (okhttp3.Request) -> Unit = {}) =
        OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            read(req)
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()

    @Test fun acknowledgmentAndMinimalEnvelope() {
        var count = 0
        val transport = ImageContentReports(endpoint, client(201, """{"accepted":true}""") { req ->
            count++
            assertEquals("POST", req.method)
            assertEquals(endpoint, req.url.toString())
            val data = JSONObject(Buffer().also { req.body!!.writeTo(it) }.readUtf8())
            assertEquals(setOf("category", "model", "appVersion"), data.keys().asSequence().toSet())
            assertEquals("other", data.getString("category"))
            assertEquals("sdxs-q8", data.getString("model"))
            assertEquals("1.2.0", data.getString("appVersion"))
        })
        assertTrue(transport.submit(ImageReportCategory.OTHER, "sdxs-q8", "1.2.0"))
        assertEquals(1, count)
    }

    @Test fun invalidDestinationsNeverContactTheNetwork() {
        for (url in listOf("", "http://reports.test/", "https://a:b@reports.test/",
            "https://reports.test/submit?key=secret", "https://reports.test/#frag")) {
            val transport = ImageContentReports(url, client(200, """{"accepted":true}""") { fail("Unexpected I/O") })
            assertFalse(transport.configured)
            assertFalse(transport.submit(ImageReportCategory.OTHER, "tiny", "1"))
        }
    }

    @Test fun errorRedirectMissingAndMalformedAcknowledgmentsAreNeverSuccess() {
        for ((code, reply) in listOf(301 to """{"accepted":true}""", 500 to """{"accepted":true}""",
            204 to "", 200 to """{"accepted":"true"}""", 200 to """{"accepted":false}""",
            200 to "<html>Thanks</html>", 200 to " ".repeat(5000) + """{"accepted":true}""")) {
            assertFalse(ImageContentReports(endpoint, client(code, reply)).submit(ImageReportCategory.OTHER, "tiny", "1"))
        }
        val broken = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build()
        assertFalse(ImageContentReports(endpoint, broken).submit(ImageReportCategory.OTHER, "tiny", "1"))
    }
}
