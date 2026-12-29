package com.example

import com.example.harness.model.QwenServerStatus
import com.example.harness.remote.QwenLocalClient
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QwenLocalClientTest {

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val validEndpoint = "http://127.0.0.1:11435/v1"

    private fun stubClient(handler: (Int) -> Response): OkHttpClient {
        val calls = AtomicInteger(0)
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                val idx = calls.incrementAndGet()
                handler(idx).newBuilder().request(chain.request()).build()
            }
            .build()
    }

    private fun resp(code: Int, body: String): Response = Response.Builder()
        .request(okhttp3.Request.Builder().url("http://127.0.0.1/").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("stub")
        .body(body.toResponseBody(jsonType))
        .build()

    @Test
    fun checkHealth_coversRejectOpenAiFallbackEmptyHttpErrorAndIoError() = runBlocking {
        val client = QwenLocalClient(stubClient { resp(200, "{}") })
        val rejected = client.checkHealth("http://evil.example/v1")
        assertTrue(rejected is QwenServerStatus.Offline)

        val onlineData = QwenLocalClient(
            stubClient {
                resp(200, """{"data":[{"id":"qwen2.5-0.5b","meta":{"n_ctx":2048}}]}""")
            }
        ).checkHealth(validEndpoint)
        assertTrue(onlineData is QwenServerStatus.Online)
        onlineData as QwenServerStatus.Online
        assertEquals("qwen2.5-0.5b", onlineData.modelId)
        assertEquals(2048, onlineData.nCtx)

        val onlineModels = QwenLocalClient(
            stubClient { resp(200, """{"models":[{"name":"llama-fallback"}]}""") }
        ).checkHealth(validEndpoint)
        assertTrue(onlineModels is QwenServerStatus.Online)
        assertEquals("llama-fallback", (onlineModels as QwenServerStatus.Online).modelId)
        assertNull(onlineModels.nCtx)

        val onlineEmpty = QwenLocalClient(
            stubClient { resp(200, """{"data":[]}""") }
        ).checkHealth(validEndpoint)
        assertTrue(onlineEmpty is QwenServerStatus.Online)
        assertEquals("modelo-local", (onlineEmpty as QwenServerStatus.Online).modelId)

        val http500 = QwenLocalClient(
            stubClient { resp(500, "boom") }
        ).checkHealth(validEndpoint)
        assertTrue(http500 is QwenServerStatus.Offline)
        assertTrue((http500 as QwenServerStatus.Offline).reason.contains("HTTP 500"))

        val ioClient = OkHttpClient.Builder().addInterceptor { throw IOException("refused") }.build()
        val ioOffline = QwenLocalClient(ioClient).checkHealth(validEndpoint)
        assertTrue(ioOffline is QwenServerStatus.Offline)
        assertTrue((ioOffline as QwenServerStatus.Offline).reason.contains("refused"))
    }

    @Test
    fun requestIntent_coversRejectPrimary400Fallback500EmptyChoicesAndBlankModel() = runBlocking {
        val rejected = QwenLocalClient(stubClient { resp(200, "{}") })
            .requestIntent("http://192.168.0.10:11435/v1", "m", "hi", "ctx")
        assertTrue(rejected.isFailure)

        val okPrimary = QwenLocalClient(
            stubClient {
                resp(
                    200,
                    """{"model":"qwen-local","choices":[{"message":{"content":"{\"action\":\"FOCUS_HUB\",\"target\":\"paulinia\",\"enabled\":null,\"explanation\":\"Ir\"}"}}]}"""
                )
            }
        ).requestIntent(validEndpoint, "qwen-local", "ir para paulinia", "tab=map")
        assertTrue(okPrimary.isSuccess)
        assertEquals("qwen-local", okPrimary.getOrThrow().modelId)
        assertEquals(200, okPrimary.getOrThrow().httpCode)

        // HTTP 400 on primary anyOf schema falls back automatically to json_object
        val fallbackClient = QwenLocalClient(
            stubClient { attempt ->
                if (attempt == 1) {
                    resp(400, "unsupported schema")
                } else {
                    resp(200, """{"choices":[{"message":{"content":"{\"action\":\"STATUS_REPORT\",\"target\":\"ethanol\",\"enabled\":null,\"explanation\":\"Ok\"}"}}]}""")
                }
            }
        )
        val okFallback = fallbackClient.requestIntent(validEndpoint, null, "status", "tab=data")
        assertTrue(okFallback.isSuccess)
        assertEquals("local-qwen", okFallback.getOrThrow().modelId)
        assertEquals(200, okFallback.getOrThrow().httpCode)

        val http500 = QwenLocalClient(
            stubClient { resp(500, "server failed") }
        ).requestIntent(validEndpoint, "m", "teste", "ctx")
        assertTrue(http500.isFailure)
        assertTrue(http500.exceptionOrNull()?.message?.contains("HTTP 500") == true)

        val emptyChoices = QwenLocalClient(
            stubClient { resp(200, """{"choices":[]}""") }
        ).requestIntent(validEndpoint, "m", "teste", "ctx")
        assertTrue(emptyChoices.isSuccess)
        assertEquals("", emptyChoices.getOrThrow().content)
    }
}
