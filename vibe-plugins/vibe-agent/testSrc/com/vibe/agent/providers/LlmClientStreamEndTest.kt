// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.providers

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * How an answer on the OpenAI chat wire ends, read where the client decides: a stub server writes the stream
 *
 * A server may close the connection right after a text chunk and say nothing more: no `finish_reason`, no `[DONE]`.
 * The text the person received is real, but nothing on the wire said the answer was finished — and telling
 * «the answer is over» from «the answer stopped mid-thought» is what a resumed turn is built on
 * Here the same stub holds every ending: the vendor's own terminal, its reason, and neither of the two
 */
class LlmClientStreamEndTest {
  private val bodies = CopyOnWriteArrayList<String>()

  /** What the stub answers with: a prepared stream, or one whole body */
  @Volatile
  private var served: String = ""

  @Volatile
  private var contentType: String = "text/event-stream"

  private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
    createContext("/") { exchange -> answer(exchange) }
    start()
  }

  private val baseUrl = "http://127.0.0.1:${server.address.port}/v1"

  private val http: HttpClient = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build()

  @AfterTest
  fun stop() {
    // The server of one test must not answer the next one's request: each case ends on its own port
    server.stop(0)
    ModelQuirksRegistry.forget(QUIRK_PROJECT)
  }

  /** Writes the prepared body as it is: what the wire does after the last byte is what the test reads */
  private fun answer(exchange: HttpExchange) {
    bodies += exchange.requestBody.readAllBytes().decodeToString()
    val text = served.toByteArray()
    exchange.responseHeaders.add("Content-Type", contentType)
    exchange.sendResponseHeaders(200, text.size.toLong())
    exchange.responseBody.use { it.write(text) }
  }

  /** One request on the OpenAI chat wire; the answer is the text the caller received, chunk by chunk */
  private fun chat(modelId: String = "m", projectBase: String? = null): Pair<LlmClient, String> {
    val settings = object : LlmSettings {
      override val offline: Boolean = false
      override val reasoningLevel: String = "off"
    }
    val provider = ResolvedProvider(
      ProviderEntry(id = "stub", baseURL = baseUrl, protocol = "openai"),
      "openai", baseUrl, apiKey = KEY, localAddress = LocalAddress.isLocal(baseUrl),
    )
    val client = LlmClient({ http }, projectBase, settings)
    val answer = StringBuilder()
    client.chat(provider, ModelEntry(id = modelId), listOf(ChatMessage("user", "hello"))) { answer.append(it) }
    return client to answer.toString()
  }

  /** A chunk of answer text, as the stream carries it */
  private fun textChunk(text: String): String = "data: {\"choices\":[{\"delta\":{\"content\":\"$text\"}}]}\n\n"

  @Test
  fun `an end of stream after a text chunk with no finish reason leaves the text and no terminal`() {
    served = textChunk("hi")
    val (client, text) = chat()
    assertEquals("hi", text)
    assertEquals(null, client.lastStopReason())
    assertTrue(client.streamEndedWithoutTerminal(), "обрыв без терминала принят за законченный ответ")
  }

  @Test
  fun `the wire's own terminal ends an answer that named no finish reason`() {
    // `[DONE]` is a terminal marker, not a stop reason: the answer is finished without saying why
    served = textChunk("hi") + "data: [DONE]\n\n"
    val (client, text) = chat()
    assertEquals("hi", text)
    assertFalse(client.streamEndedWithoutTerminal(), "терминал провода не засчитан за конец ответа")
  }

  @Test
  fun `a finish reason ends an answer that sent no DONE`() {
    served = textChunk("hi") + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"
    val (client, text) = chat()
    assertEquals("hi", text)
    assertFalse(client.streamEndedWithoutTerminal(), "названная причина не засчитана за конец ответа")
  }

  @Test
  fun `a whole-body answer has no stream that could end early`() {
    // A model that refuses to stream answers in one piece; there is no stream, so there is no early end of one
    ModelQuirksRegistry.install(QUIRK_PROJECT, listOf(
      ModelQuirks.Rule(Regex("^whole-only$"), setOf(ModelQuirks.Quirk.NO_STREAMING), "test")))
    contentType = "application/json"
    served = "{\"id\":\"chatcmpl-1\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"whole-only\"," +
             "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"whole answer\"}," +
             "\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":2,\"total_tokens\":3}}"
    val (client, text) = chat(modelId = "whole-only", projectBase = QUIRK_PROJECT)
    assertEquals("whole answer", text)
    assertFalse(client.streamEndedWithoutTerminal(), "ответ целиком сочтён оборванным потоком")
  }

  private companion object {
    const val KEY = "test-key"
    const val QUIRK_PROJECT = "/stream-end-test"
  }
}
