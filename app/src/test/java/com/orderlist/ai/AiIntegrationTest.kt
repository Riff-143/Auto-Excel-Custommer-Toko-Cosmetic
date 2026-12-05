package com.orderlist.ai

import com.orderlist.ai.data.remote.AiAnalyzeRequest
import com.orderlist.ai.data.remote.AiAnalyzeResponse
import com.orderlist.ai.data.remote.AiAnalysisMapper
import com.orderlist.ai.data.remote.AiApiClient
import com.orderlist.ai.data.remote.AiCallResult
import com.orderlist.ai.data.remote.AiConfig
import com.orderlist.ai.domain.analysis.AnalysisValidator
import com.orderlist.ai.domain.model.ItemFlag
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class AiIntegrationTest {

    private lateinit var server: MockWebServer

    private val responseJson = """
        {
          "provider": "gemini",
          "model": "gemini-2.0-flash",
          "customerName": "Bu Iin",
          "models": [
            {
              "name": "SANDAL CROSS 7 CM",
              "isNew": true,
              "colors": [
                {
                  "name": "Burgandy",
                  "isNew": true,
                  "items": [
                    {"size": "34 - 35", "qty": 1, "sourceLine": "34 - 35 = 1"},
                    {"size": "36-37", "qty": 2, "sourceLine": "36 - 37 = 2"}
                  ]
                }
              ]
            }
          ],
          "pending": [{"originalText": "kirim besok", "reason": "catatan"}],
          "warnings": ["Warna Burgandy kemungkinan typo"]
        }
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `client posts text to the backend and parses the answer`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(responseJson))
        val client = AiApiClient(
            http = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build(),
            json = AiApiClient.defaultJson,
        )
        val result = client.analyze(
            AiConfig(backendUrl = server.url("/").toString(), appToken = "rahasia"),
            AiAnalyzeRequest(text = "36 - 37 = 2", customerName = "Bu Iin"),
        )
        assertTrue("expected success but got $result", result is AiCallResult.Success)
        val record = server.takeRequest()
        assertEquals("/api/analyze", record.path)
        assertEquals("rahasia", record.getHeader("X-App-Token"))
        assertTrue(record.body.readUtf8().contains("36 - 37 = 2"))
    }

    @Test
    fun `maps dto into the editable domain model`() {
        val dto = Json { ignoreUnknownKeys = true }.decodeFromString(AiAnalyzeResponse.serializer(), responseJson)
        val analysis = AiAnalysisMapper.toAnalysis(dto, rawText = "raw", customerName = "")
        assertEquals("Bu Iin", analysis.customerName)
        assertEquals(1, analysis.models.size)
        assertEquals("BURGANDY", analysis.models[0].colors[0].name)
        assertEquals("34-35", AnalysisValidator.normalizeSize(analysis.models[0].colors[0].items[0].size))
        assertEquals(3, analysis.totalQty)
        assertEquals(1, analysis.pending.size)
        assertTrue(analysis.models[0].colors[0].items.first().flags.contains(ItemFlag.TYPO_SUSPECTED))
    }

    @Test
    fun `rejects answered with an auth error`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))
        val client = AiApiClient(http = OkHttpClient(), json = AiApiClient.defaultJson)
        val result = client.analyze(AiConfig(backendUrl = server.url("/").toString()), AiAnalyzeRequest("x"))
        assertTrue(result is AiCallResult.Failure)
        assertTrue((result as AiCallResult.Failure).message.contains("token", ignoreCase = true))
    }

    @Test
    fun `reports a helpful message when the backend is down`() = runBlocking {
        val port = server.port
        server.shutdown()
        val client = AiApiClient(http = OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS).build())
        val result = client.analyze(AiConfig(backendUrl = "http://127.0.0.1:$port"), AiAnalyzeRequest("x"))
        assertTrue(result is AiCallResult.Failure)
        assertTrue((result as AiCallResult.Failure).retryable)
    }

    @Test
    fun `accepts answers wrapped in markdown fences`() {
        val wrapped = "```json\n$responseJson\n```"
        assertEquals(responseJson, AiApiClient.extractJsonObject(wrapped))
    }

    @Test
    fun `builds endpoints from partial urls`() {
        assertEquals("https://api.example.com/api/analyze", AiApiClient.endpoint("api.example.com", "/api/analyze"))
        assertEquals("https://api.example.com/api/analyze", AiApiClient.endpoint("https://api.example.com/", "/api/analyze"))
        assertEquals("https://api.example.com/api/analyze", AiApiClient.endpoint("https://api.example.com/api/analyze", "/api/analyze"))
    }

    @Test
    fun `friendly errors are human readable`() {
        assertTrue(AiApiClient.friendlyHttpError(429, "").contains("Batas"))
        assertTrue(AiApiClient.friendlyHttpError(500, "").contains("Parser lokal"))
    }
}
