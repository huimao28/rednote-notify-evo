package com.huimaotech.rednotenotifyevo

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class AiClientMockWebServerTest {
 private fun server(): Pair<MockWebServer,OkHttpClient> {
  val server=MockWebServer().apply { start() }
  return server to OkHttpClient()
 }
 @Test fun chatAndResponsesRequestsAreComplete() = runBlocking {
  val (server,http)=server()
  try {
   server.enqueue(MockResponse.Builder().body("{\"choices\":[{\"message\":{\"content\":\"chat-ok\"}}]}").build())
   server.enqueue(MockResponse.Builder().body("{\"output\":[{\"content\":[{\"type\":\"output_text\",\"text\":\"response-ok\"}]}]}").build())
   val client=OkHttpAiCompletionClient(http) { Result.success(AiEndpoint(it, "localhost")) }
   assertEquals("chat-ok",client.complete(AiConfig(endpoint=server.url("/v1/chat/completions").toString(),model="m",apiMode=AiApiMode.CHAT_COMPLETIONS),"key".toCharArray(),"hello"))
   val chat=server.takeRequest();assertEquals("POST",chat.method);assertTrue(chat.body!!.utf8().contains("\"messages\""));assertEquals("Bearer key",chat.headers["Authorization"])
   assertEquals("response-ok",client.complete(AiConfig(endpoint=server.url("/v1/responses").toString(),model="m",apiMode=AiApiMode.RESPONSES),"key".toCharArray(),"hello"))
   val responses=server.takeRequest();val body=responses.body!!.utf8();assertTrue(body.contains("\"stream\":false"));assertTrue(body.contains("\"input\":\"hello\""))
  } finally { server.close() }
 }
 @Test fun draftQuickTestPayloadContainsOnlyFixedPingNotChat() = runBlocking {
  val (server,http)=server()
  try {
   server.enqueue(MockResponse.Builder().body("{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}").build())
   val client=OkHttpAiCompletionClient(http) { Result.success(AiEndpoint(it,"localhost")) }
   assertEquals("ok",client.complete(AiConfig(endpoint=server.url("/v1/chat/completions").toString(),model="draft"),"temporary".toCharArray(),ProviderQuickTestPolicy.PROMPT))
   val body=server.takeRequest().body!!.utf8()
   assertTrue(body.contains("\"content\":\"ping\""))
   assertFalse(body.contains("conversation",ignoreCase=true))
   assertFalse(body.contains("聊天"))
  } finally { server.close() }
 }
 @Test fun modelsGetParsesIds() = runBlocking {
  val (server,http)=server()
  try {
   server.enqueue(MockResponse.Builder().body("{\"data\":[{\"id\":\"m1\"},{\"id\":\"m2\"}]}").build())
   val provider=AiProviderEntity(displayName="p",baseUrl=server.url("/").toString(),createdAt=1,updatedAt=1,sortOrder=0,appendV1=true)
   assertEquals(listOf("m1","m2"),AiModelsClient(http) { Result.success(AiEndpoint(it, "localhost")) }.fetch(provider,"key".toCharArray()))
   val request=server.takeRequest();assertEquals("GET",request.method);assertEquals("/v1/models",request.url.encodedPath)
  } finally { server.close() }
 }

 @Test fun chatStreamsChatCompletionsResponsesAndFallsBackToJson() = runBlocking {
  val (server,http)=server()
  try {
   val chatSse = """
data: {"choices":[{"delta":{"role":"assistant","content":"你"}}]}

data: {"choices":[{"delta":{"content":"好！"}}]}

data: [DONE]
   """.trimIndent() + "\n"
   val responsesSse = """
event: response.output_text.delta
data: {"type":"response.output_text.delta","delta":"已"}

event: response.output_text.delta
data: {"type":"response.output_text.delta","delta":"完成"}

   """.trimIndent() + "\n"
   server.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(chatSse).build())
   server.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(responsesSse).build())
   server.enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body("""{"choices":[{"message":{"content":"fallback-json"}}]}""").build())

   val client = OkHttpAiCompletionClient(http) { Result.success(AiEndpoint(it, "localhost")) }
   val turns = listOf(
    AiChatTurn(role = AiChatRole.USER, text = "第一问"),
    AiChatTurn(role = AiChatRole.ASSISTANT, text = "第一答"),
    AiChatTurn(role = AiChatRole.USER, text = "追问"),
   )

   val chatChunks = mutableListOf<String>()
   val chatReply = client.chat(
    AiConfig(endpoint = server.url("/v1/chat/completions").toString(), model = "m", apiMode = AiApiMode.CHAT_COMPLETIONS),
    "k".toCharArray(),
    AiChatPromptPolicy.CHAT_SYSTEM,
    turns,
   ) { chatChunks += it }
   assertEquals("你好！", chatReply)
   assertEquals(listOf("你", "好！"), chatChunks)
   val chatBody = server.takeRequest().body!!.utf8()
   assertTrue(chatBody.contains("\"stream\":true"))
   assertTrue(chatBody.contains("第一问") && chatBody.contains("追问"))

   val respChunks = mutableListOf<String>()
   val respReply = client.chat(
    AiConfig(endpoint = server.url("/v1/responses").toString(), model = "m", apiMode = AiApiMode.RESPONSES),
    "k".toCharArray(),
    AiChatPromptPolicy.CHAT_SYSTEM,
    turns,
   ) { respChunks += it }
   assertEquals("已完成", respReply)
   assertEquals(listOf("已", "完成"), respChunks)
   val respBody = server.takeRequest().body!!.utf8()
   assertTrue(respBody.contains("\"stream\":true"))
   assertTrue(respBody.contains("\"input\":["))

   val fallbackChunks = mutableListOf<String>()
   val fallbackReply = client.chat(
    AiConfig(endpoint = server.url("/v1/chat/completions").toString(), model = "m", apiMode = AiApiMode.CHAT_COMPLETIONS),
    "k".toCharArray(),
    AiChatPromptPolicy.CHAT_SYSTEM,
    turns,
   ) { fallbackChunks += it }
   assertEquals("fallback-json", fallbackReply)
   assertEquals(listOf("fallback-json"), fallbackChunks)
  } finally { server.close() }
 }
}
