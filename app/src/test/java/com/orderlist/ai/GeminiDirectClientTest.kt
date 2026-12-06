package com.orderlist.ai

import com.orderlist.ai.data.remote.AiAnalyzeRequest
import com.orderlist.ai.data.remote.AiApiClient
import com.orderlist.ai.data.remote.AiCallResult
import com.orderlist.ai.data.remote.AiConfig
import com.orderlist.ai.data.remote.AiHealthResult
import com.orderlist.ai.data.remote.AiMode
import com.orderlist.ai.data.remote.GeminiDirectClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * "API key langsung" (BYOK) mode: the app calls Gemini itself with the key the user pasted.
 * These tests pin the wire format so the direct mode stays compatible with the backend mode.
 */
class GeminiDirectClientTest {

    private lateinit var server: MockWebServer
    private lateinit var http: OkHttpClient
    private lateinit var client: GeminiDirectClient

    private val apiKey = "AIzaTESTKEY1234567890"

    private val answerJson = """
        {
          "customerName": "Bu Iin",
          "models": [
            {
              "name": "SANDAL CROSS 7 CM",
              "isNew": true,
              "colors": [
                {
                  "name": "BURGANDY",
                  "isNew": true,
                  "items": [
                    { "size": "36-37", "qty": 1, "note": "", "sourceLine": "36 - 37 = 1", "lineNumber": 3 }
                  ]
                }
              ]
            }
          ],
          "pending": [ { "originalText": "kirim besok ya", "reason": "bukan ukuran", "lineNumber": 9 } ],
          "warnings": []
        }
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        http = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        client = GeminiDirectClient(
            http = http,
            baseUrl = server.url("/").toString().trimEnd('/'),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun config(key: String = apiKey, model: String = AiConfig.DEFAULT_GEMINI_MODEL) =
        AiConfig(mode = AiMode.GEMINI_DIRECT, geminiKey = key, geminiModel = model)

    /** A real Gemini `generateContent` envelope wrapping the JSON answer as text. */
    private fun envelope(text: String): String = buildJsonObject {
        put(
            "candidates",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put(
                            "content",
                            buildJsonObject {
                                put(
                                    "parts",
                                    buildJsonArray { add(buildJsonObject { put("text", text) }) },
                                )
                            },
                        )
                    },
                )
            },
        )
    }.toString()

    @Test
    fun `without a key nothing is sent over the network`() = runBlocking {
        val result = client.analyze(config(key = "  "), AiAnalyzeRequest(text = "CROSS 36 = 1"))

        assertTrue(result is AiCallResult.Failure)
        assertTrue((result as AiCallResult.Failure).message.contains("API key"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `request carries the key in a header, the prompt and the line numbered text`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(envelope(answerJson).toString()))

        val result = client.analyze(
            config(),
            AiAnalyzeRequest(
                text = "CROSS 7 CM\nBurgandy 36 - 37 = 1",
                customerName = "Bu Iin",
                knownModels = listOf("SANDAL CROSS 7 CM"),
                knownColors = listOf("BURGANDY"),
            ),
        )

        val recorded = server.takeRequest()
        assertTrue(recorded.path!!.contains("models/gemini-2.0-flash:generateContent"))
        assertEquals(apiKey, recorded.getHeader("x-goog-api-key"))
        assertFalse(recorded.path!!.contains(apiKey))

        val body = recorded.body.readUtf8()
        assertTrue(body.contains("systemInstruction"))
        assertTrue(body.contains("ORDERLIST AI"))
        assertTrue(body.contains("responseMimeType"))
        assertTrue(body.contains("2| Burgandy 36 - 37 = 1"))

        assertTrue(result is AiCallResult.Success)
        val response = (result as AiCallResult.Success).response
        assertEquals("gemini", response.provider)
        assertEquals("gemini-2.0-flash", response.model)
        assertEquals("SANDAL CROSS 7 CM", response.models.single().name)
        assertEquals(1, response.models.single().colors.single().items.single().qty ?: -1)
        assertEquals(1, response.pending.size)
    }

    @Test
    fun `invalid key becomes a friendly message without leaking the key`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}""",
            ),
        )

        val result = client.analyze(config(), AiAnalyzeRequest(text = "x")) as AiCallResult.Failure

        assertTrue(result.message.contains("tidak valid"))
        assertFalse(result.technical.orEmpty().contains(apiKey))
        assertFalse(result.message.contains(apiKey))
    }

    @Test
    fun `quota errors are retryable, blocked prompts are not`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setBody("""{"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED"}}"""),
        )
        val quota = client.analyze(config(), AiAnalyzeRequest(text = "x")) as AiCallResult.Failure
        assertTrue(quota.retryable)
        assertTrue(quota.message.contains("Kuota"))

        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"promptFeedback":{"blockReason":"SAFETY"},"candidates":[]}"""),
        )
        val blocked = client.analyze(config(), AiAnalyzeRequest(text = "x")) as AiCallResult.Failure
        assertFalse(blocked.retryable)
        assertTrue(blocked.message.contains("SAFETY"))
    }

    @Test
    fun `model ids are sanitised and defaulted`() {
        assertEquals("gemini-2.0-flash", GeminiDirectClient.normalizeModel(""))
        assertEquals("gemini-2.0-flash", GeminiDirectClient.normalizeModel("models/gemini-2.0-flash"))
        assertEquals("gemini-2.5-flash", GeminiDirectClient.normalizeModel(" gemini-2.5-flash "))
        assertEquals("gemini-2.0-flash", GeminiDirectClient.normalizeModel("../../secrets"))
    }

    @Test
    fun `health check validates the key without generating tokens`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"name":"models/gemini-2.0-flash"}"""))

        val result = client.check(config())

        val recorded = server.takeRequest()
        assertEquals("/v1beta/models/gemini-2.0-flash", recorded.path)
        assertEquals("GET", recorded.method)
        assertEquals(apiKey, recorded.getHeader("x-goog-api-key"))
        assertTrue(result is AiHealthResult.Success)
        assertEquals("gemini", (result as AiHealthResult.Success).response.provider)
    }

    @Test
    fun `AiApiClient routes direct mode without touching the backend url`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(envelope(answerJson).toString()))
        val api = AiApiClient(
            http = http,
            direct = GeminiDirectClient(http = http, baseUrl = server.url("/").toString().trimEnd('/')),
        )

        val result = api.analyze(
            AiConfig(mode = AiMode.GEMINI_DIRECT, geminiKey = apiKey, backendUrl = ""),
            AiAnalyzeRequest(text = "CROSS 36 = 1"),
        )

        assertTrue(result is AiCallResult.Success)
        assertTrue(server.takeRequest().path!!.startsWith("/v1beta/models/"))
    }

    @Test
    fun `a key alone does not configure backend mode and vice versa`() {
        assertFalse(AiConfig(mode = AiMode.BACKEND, geminiKey = "abc").isConfigured)
        assertTrue(AiConfig(mode = AiMode.BACKEND, backendUrl = "https://x").isConfigured)
        assertTrue(AiConfig(mode = AiMode.GEMINI_DIRECT, geminiKey = "abc").isConfigured)
        assertFalse(AiConfig(mode = AiMode.GEMINI_DIRECT, backendUrl = "https://x").isConfigured)
        assertEquals("AIza••••••7890", AiConfig(geminiKey = apiKey).maskedKey)
    }

    @Test
    fun `json wrapped in prose from the model is still decoded`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(envelope("Berikut hasilnya:\n```json\n$answerJson\n```").toString()),
        )

        val result = client.analyze(config(), AiAnalyzeRequest(text = "x"))

        assertTrue(result is AiCallResult.Success)
        assertEquals("Bu Iin", (result as AiCallResult.Success).response.customerName)
    }
}
