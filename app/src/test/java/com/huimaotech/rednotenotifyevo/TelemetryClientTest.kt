package com.huimaotech.rednotenotifyevo

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryClientTest {

    @Test
    fun sendPayloadPostsJsonAndHandles204Success() {
        val server = MockWebServer().apply {
            enqueue(MockResponse.Builder().code(204).build())
            start()
        }
        try {
            val payload = TelemetryCore.buildCollectPayloadJson(
                clientId = "11111111-2222-4333-8444-555555555555",
                device = TelemetryDeviceInfo("xiaohongshu", "1.2.4", "15", "Google"),
                sessionId = "1735171860",
                events = listOf(TelemetryEvent(TelemetryEvents.APP_OPEN)),
            )!!
            val client = TelemetryHttpClient(
                endpointUrl = server.url("/collect").toString(),
                client = OkHttpClient(),
            )
            assertTrue(client.sendPayload(payload))

            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/collect", recorded.url.encodedPath)
            assertTrue(recorded.headers["Content-Type"]?.startsWith("application/json") == true)
            val body = recorded.body!!.utf8()
            assertTrue(body.contains("\"client_id\":\"11111111-2222-4333-8444-555555555555\""))
            assertTrue(body.contains("\"name\":\"app_open\""))
            assertTrue(body.contains("\"app_id\":\"xiaohongshu\""))
        } finally {
            server.close()
        }
    }

    @Test
    fun sendPayloadFailsSilentlyOnServerErrorAndUnreachableHost() {
        val server = MockWebServer().apply {
            enqueue(MockResponse.Builder().code(503).build())
            start()
        }
        try {
            val client = TelemetryHttpClient(
                endpointUrl = server.url("/collect").toString(),
                client = OkHttpClient(),
            )
            assertFalse(client.sendPayload("""{"client_id":"a","events":[]}"""))
        } finally {
            server.close()
        }

        // Closed server simulates network failure; must return false without throwing.
        val closedClient = TelemetryHttpClient(
            endpointUrl = server.url("/collect").toString(),
            client = OkHttpClient(),
        )
        assertFalse(closedClient.sendPayload("""{"client_id":"a","events":[]}"""))
    }
}
