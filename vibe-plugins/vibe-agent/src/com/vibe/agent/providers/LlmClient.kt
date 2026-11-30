// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.providers

import com.vibe.agent.util.obj
import com.vibe.agent.util.arr
import com.intellij.openapi.diagnostic.logger
import com.vibe.agent.i18n.VibeI18n.t
import com.vibe.agent.resilience.ProxySettings
import com.vibe.agent.resilience.FirstTokenTimeout
import com.vibe.agent.resilience.FirstTokenTimeoutException
import com.vibe.agent.resilience.InterruptiblePause
import com.vibe.agent.resilience.RetryObserver
import com.vibe.agent.resilience.RetryPause
import com.vibe.agent.resilience.RetryPolicy

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** One inline image: raw base64 payload (no data: prefix) plus its MIME type. */
data class ImagePart(val mimeType: String, val base64: String)

/**
 * An HTTP failure with the status and the vendor's request id.
 *
 * The body stays in [message] for the feed, where it explains the refusal; the log takes only the
 * status and the id ([com.vibe.agent.acp.TurnFailure.logLine]) — a vendor may echo the prompt back.
 */
class ProviderHttpException(val status: Int, val requestId: String?, val body: String = "") :
  RuntimeException("HTTP $status" + if (body.isBlank()) "" else ": " + body)

data class ChatMessage(
  val role: String,
  val text: String,
  val images: List<ImagePart> = emptyList(),
  /** Assistant only: its reasoning as streamed; on the wire only for a model that requires it back. */
  val reasoning: String? = null,
  /** Assistant only: the tools it called in this message (the direct chat's tool loop). */
  val toolCalls: List<ToolCall> = emptyList(),
  /** Role [ToolCalls.ROLE] only: the results of one round, answered together. */
  val toolResults: List<ToolResult> = emptyList(),
  /** Assistant only, from the thread history: the tool rounds before this answer; expanded by [ToolRounds.expand] before sending. */
  val toolRounds: List<ToolRound> = emptyList(),
  /** Assistant only: the thinking blocks of a tool-calling answer on Anthropic's wire, as they streamed. */
  val thinking: List<ThinkingBlock> = emptyList(),
  /** The [ThinkingBlock.PrefixKey] [thinking] was produced after; null when unknown, and then the blocks never reach Claude */
  val thinkingKey: String? = null,
  /** Who produced [thinking], `provider/model` ([ResponsesReplay.keyOf]); null in a thread older than the field */
  val thinkingBy: String? = null,
  /** Assistant only: the effort its request was sent at, `provider/model#effort` ([EffortUpdates]); null when none */
  val effortMark: String? = null,
  /** Assistant only: this answer's output items on the Responses wire, in place of its text and calls for the same model. */
  val responses: ResponsesReplay? = null,
  /**
   * System only: tools offered from this point on ([InlineTools]); such a message carries no text
   * Sent only where the model takes them, dropped on every other route — there `tools` carries the found tools instead
   */
  val toolAdditions: List<ToolSpec> = emptyList(),
) {
  /** Text-only copy for models without vision; the dropped images are named so the model knows context went missing. */
  fun withoutImages(): ChatMessage =
    if (images.isEmpty()) this
    else copy(text = (text + "\n[${images.size} image(s) omitted: model has no vision]").trim(), images = emptyList())
}

/**
 * Per-protocol message serialization, kept free of transport so it is unit-testable.
 * A message without images keeps the plain-string wire shape; images switch the
 * content to the vendor's multipart form. A blank text next to images is dropped:
 * Anthropic and Gemini reject empty text blocks, and it carries nothing anyway.
 */
internal object LlmMessages {
  private const val DATA_URL_PREFIX = "data:"
  private const val THINK_OPEN = "<think>\n"
  private const val THINK_CLOSE = "\n</think>\n\n"
  private const val DATA_URL_BASE64_MARKER = ";base64,"

  /**
   * openai: "content" is a string, or [{type:text},{type:image_url,image_url:{url:data-url}}…].
   *
   * [echoReasoning] puts an assistant message's reasoning back as `reasoning_content` — only for a
   * model that requires it (`ECHO_REASONING`); a wire that does not expect the field may reject it.
   * [thinkTags] puts it back inside the content as `<think>…</think>` instead (`REASONING_AS_THINK_TAGS`)
   */
  fun openAi(m: ChatMessage, echoReasoning: Boolean = false, thinkTags: Boolean = false): JsonObject = buildJsonObject {
    put("role", m.role)
    val echoed = m.reasoning?.takeIf { echoReasoning && m.role == "assistant" && it.isNotEmpty() }
    if (echoed != null && !thinkTags) put("reasoning_content", echoed)
    val text = if (echoed != null && thinkTags) THINK_OPEN + echoed + THINK_CLOSE + m.text else m.text
    // An answer that only calls tools has no text; openai wants null there, not an empty string.
    if (m.images.isEmpty()) put("content", if (m.toolCalls.isNotEmpty() && text.isBlank()) ToolCalls.NO_CONTENT else JsonPrimitive(text))
    else put("content", JsonArray(buildList {
      if (m.text.isNotBlank()) add(buildJsonObject { put("type", "text"); put("text", m.text) })
      m.images.forEach { img ->
        add(buildJsonObject {
          put("type", "image_url")
          put("image_url", buildJsonObject { put("url", DATA_URL_PREFIX + img.mimeType + DATA_URL_BASE64_MARKER + img.base64) })
        })
      }
    }))
    if (m.toolCalls.isNotEmpty()) put("tool_calls", ToolCalls.openAiCalls(m.toolCalls))
  }

  /** anthropic: "content" is a string, or [{type:image,source:{base64}}…,{type:text}]. */
  /**
   * [cacheable] marks the end of the stable prefix: everything up to and including this message is
   * the same on the next turn, so the provider may bill it as a cache hit. Marked on the message
   * rather than on the whole request because that is where the boundary actually is.
   * [thinking] — the blocks this message carries back, as [ThinkingReplay.blocksFor] chose them
   */
  /** The messages of an Anthropic request and the prefix key its answer is produced after */
  class AnthropicMessages(val messages: List<JsonObject>, val answerKey: String)

  /**
   * The messages of an Anthropic request, each carrying the thinking blocks [replay] admits after its own prefix
   * A block's admission changes the bytes of its message and so the prefix of every later one: the key is fed in order
   */
  fun anthropicMessages(wire: List<ChatMessage>, system: String, tools: String, replay: ThinkingReplay, requester: String,
                        boundary: Int?, ttl: String?): AnthropicMessages {
    val key = ThinkingBlock.PrefixKey(system, tools)
    val messages = wire.mapIndexed { index, message ->
      val blocks = replay.blocksFor(message, key.current(), requester)
      key.add(anthropic(message, thinking = blocks).toString())
      anthropic(message, cacheable = index == boundary, ttl = ttl, thinking = blocks)
    }
    return AnthropicMessages(messages, key.current())
  }

  fun anthropic(m: ChatMessage, cacheable: Boolean = false, ttl: String? = null,
                thinking: List<ThinkingBlock> = emptyList()): JsonObject = when {
    m.toolAdditions.isNotEmpty() -> InlineTools.message(m.toolAdditions)
    m.role == EffortUpdates.ROLE -> EffortUpdates.anthropicMessage(m.text)
    m.role == ToolCalls.ROLE -> ToolCalls.anthropicResults(m)
    m.toolCalls.isNotEmpty() -> ToolCalls.anthropicAssistant(m, thinking)
    thinking.isNotEmpty() -> buildJsonObject {
      put("role", m.role)
      put("content", JsonArray(buildList {
        thinking.forEach { add(it.toWire()) }
        if (m.text.isNotBlank()) add(buildJsonObject {
          put("type", "text")
          put("text", m.text)
          if (cacheable) put("cache_control", cacheControl(ttl))
        })
      }))
    }
    else -> anthropicPlain(m, cacheable, ttl)
  }

  private fun anthropicPlain(m: ChatMessage, cacheable: Boolean, ttl: String?): JsonObject = buildJsonObject {
    put("role", m.role)
    if (m.images.isEmpty() && !cacheable) put("content", m.text)
    else if (m.images.isEmpty()) put("content", JsonArray(listOf(buildJsonObject {
      put("type", "text")
      put("text", m.text)
      put("cache_control", cacheControl(ttl))
    })))
    else put("content", JsonArray(buildList {
      m.images.forEach { img ->
        add(buildJsonObject {
          put("type", "image")
          put("source", buildJsonObject {
            put("type", "base64")
            put("media_type", img.mimeType)
            put("data", img.base64)
          })
        })
      }
      if (m.text.isNotBlank()) add(buildJsonObject {
        put("type", "text")
        put("text", m.text)
        if (cacheable) put("cache_control", cacheControl(ttl))
      })
    }))
  }

  /** Маркер кэша: `ttl` пишется только когда он есть — вендор по умолчанию даёт пять минут. */
  fun cacheControl(ttl: String?): JsonObject = buildJsonObject {
    put("type", "ephemeral")
    PromptCache.ttlOf(ttl)?.let { put("ttl", it) }
  }

  /** gemini: "parts" is [{text}] plus one {inlineData:{mimeType,data}} per image; assistant role becomes "model". */
  fun gemini(m: ChatMessage): JsonObject = when {
    m.role == ToolCalls.ROLE -> ToolCalls.geminiResults(m)
    m.toolCalls.isNotEmpty() -> ToolCalls.geminiAssistant(m)
    else -> geminiPlain(m)
  }

  private fun geminiPlain(m: ChatMessage): JsonObject = buildJsonObject {
    put("role", if (m.role == "assistant") "model" else "user")
    put("parts", JsonArray(buildList {
      if (m.images.isEmpty() || m.text.isNotBlank()) add(buildJsonObject { put("text", m.text) })
      m.images.forEach { img ->
        add(buildJsonObject {
          put("inlineData", buildJsonObject { put("mimeType", img.mimeType); put("data", img.base64) })
        })
      }
    }))
  }
}

/**
 * What a request reads from the IDE settings, at the moment it is sent
 * An interface so the wire can be tested without an application:
 * The IDE keeps these in `PropertiesComponent`, which a unit test does not have
 * And a test that cannot send a request cannot see what the request carries
 */
interface LlmSettings {
  /** Nothing leaves the machine but requests to models that run on it */
  val offline: Boolean

  /** The reasoning level the person chose, in the words [ReasoningMode.levelOf] reads */
  val reasoningLevel: String

  /** Seconds the first fragment of a turn may take; the floor of [FirstTokenTimeout.limit] */
  val firstTokenSeconds: Int get() = (FirstTokenTimeout.DEFAULT_SETTING_MS / 1000).toInt()

  /** The live IDE settings, read on every request: a toggle between two requests applies to the second */
  object Ide : LlmSettings {
    override val offline: Boolean get() = com.vibe.agent.settings.VibeAgentSettings.offline
    override val reasoningLevel: String get() = com.vibe.agent.settings.VibeAgentSettings.reasoningLevel
    override val firstTokenSeconds: Int get() = com.vibe.agent.settings.VibeAgentSettings.agentFirstTokenSeconds
  }
}

/**
 * Direct streaming chat against a provider endpoint.
 * Wire protocols mirror VibeIDE: "openai" (chat/completions SSE), "openai-responses"
 * (responses SSE, [ResponsesWire]), "gemini" and
 * "anthropic" (messages SSE; the base URL must already include the versioned
 * root — the client appends only the method name, per the VibeIDE spec).
 * Model-level extraBody is merged into the request verbatim (vendor quirks).
 * Pure transport: no IDE types in here.
 */
class LlmClient(
  /** How requests leave: the configured route, or straight out for a provider marked «direct» ([ProviderClients]) */
  private val clients: ProviderRoutes = ProviderClients(CHAT_CONNECT_TIMEOUT),
  /**
   * Whose quirk catalogue to apply. Null is not «нет проекта вообще», it is «работа вне проекта» —
   * settings pages and the catalogue probe, which have their own entry in the registry.
   */
  private val projectBase: String? = null,
  /** What a request reads from the IDE settings: the live ones, unless a test of the wire gives its own */
  private val settings: LlmSettings = LlmSettings.Ide,
) {
  private fun quirks(): List<ModelQuirks.Rule> = ModelQuirksRegistry.rulesFor(projectBase)

  /**
   * What the provider said this turn cost, filled in as the stream reports it.
   *
   * Held on the client rather than returned from [chat] because both wires report it in pieces and
   * at different moments: reading it at the end is the only place that sees the whole answer.
   */
  @Volatile
  private var lastUsage: TokenUsage = TokenUsage.NONE

  /** Usage of the last completed request, or [TokenUsage.NONE] when the provider reported none. */
  fun lastUsage(): TokenUsage = lastUsage

  /**
   * Which model the provider said actually answered, filled in as the stream reports it.
   *
   * Kept beside the usage for the same reason: only the end of the turn sees the whole answer.
   */
  @Volatile
  private var lastAnsweredModel: String? = null

  /** The model a gateway named in [ModelEcho.ROUTED_MODEL_HEADER]: stronger than the body, which keeps the router's id */
  @Volatile
  private var lastRoutedModel: String? = null

  /** The model of the last completed request as the provider named it, or null when it named none. */
  fun lastAnsweredModel(): String? = lastRoutedModel ?: lastAnsweredModel

  /**
   * Why the provider said the last answer ended, filled in as the stream reports it.
   *
   * Beside the usage for the same reason: the stream says it once, at the very end.
   */
  @Volatile
  private var lastStopReason: StopReason? = null

  /** Why the last completed request's answer ended, as the provider named it; null when it named nothing. */
  fun lastStopReason(): StopReason? = lastStopReason

  /**
   * Whether the vendor's own terminal was seen on the stream in flight: `[DONE]` on the OpenAI wires,
   * `message_stop` on Anthropic's. A terminal marker is not a [StopReason] — a vendor may close an answer
   * without saying why — so it is remembered apart from [lastStopReason] and never turned into one.
   */
  @Volatile
  private var terminalMarkerSeen = false

  /**
   * Whether the last streamed answer ended at a normal end of stream with neither a stop reason nor a terminal
   * marker: the connection closed, but nothing on the wire said the answer was finished.
   *
   * Set only once the stream has ended on its own ([streamSse]), never on a failure, a stop or a retry — a broken
   * read is an exception, not an answer that ended early — and never by a whole-body request, which has no stream.
   */
  @Volatile
  private var streamEndedWithoutTerminal = false

  /** True when the last successful stream ended at EOF saying neither why nor that it was done; false otherwise. */
  fun streamEndedWithoutTerminal(): Boolean = streamEndedWithoutTerminal

  @Volatile private var thinking = ThinkingAccumulator()
  @Volatile private var lastThinkingKey: String? = null
  @Volatile private var lastThinkingBy: String? = null

  /** Cache diagnostics asked for on the request in flight ([CacheDiagnostics]) */
  @Volatile private var diagnosticsAsk: CacheDiagnostics.Ask? = null

  @Volatile private var lastMessageId: String? = null

  @Volatile private var lastCacheMiss: CacheDiagnostics.Miss? = null

  /** The id of the last Anthropic answer: the next request of the same conversation names it for cache diagnostics */
  fun lastMessageId(): String? = lastMessageId

  /** The vendor's reason the last request missed the prompt cache; null when not asked, not missed or still pending */
  fun lastCacheMiss(): CacheDiagnostics.Miss? = lastCacheMiss

  /**
   * The tools a call written as text may name, with their schemas ([TextToolCalls]); empty when the request offered none
   * A model without tools is not read for calls: markup in its answer is text it meant to show
   */
  @Volatile private var textCallTools: Map<String, JsonObject> = emptyMap()

  /** Calls the answer wrote as text, when the wire brought none ([readTextCalls]) */
  @Volatile private var textToolCalls: List<ToolCall> = emptyList()

  /** Call markup of the last answer that did not parse ([lastUnparsedToolMarkup]) */
  @Volatile private var unparsedToolMarkup: String? = null

  /** Whether the request in flight adds found tools in place ([InlineTools]) */
  @Volatile private var inlineTools = false

  /** The credit token of the request in flight; cleared when the vendor refuses it ([anthropicWithCredit]) */
  @Volatile private var creditToken: String? = null

  /** The thinking blocks of the last answer on Anthropic's wire, in answer order; empty on the other wires. */
  fun lastThinking(): List<ThinkingBlock> = thinking.blocks()

  /** The [ThinkingBlock.PrefixKey] the last Anthropic answer was produced after; null after a request on another wire */
  fun lastThinkingKey(): String? = lastThinkingKey

  /** Who produced [lastThinking], `provider/model`; null after a request on another wire */
  fun lastThinkingBy(): String? = lastThinkingBy

  @Volatile private var lastEffortMark: String? = null

  /** The vendor's id of the last request, for a report about it; null when it sent none */
  @Volatile private var lastRequestId: String? = null

  /** The effort the last request was sent at, for the answer to keep ([EffortUpdates]); null when not tracked */
  fun lastEffortMark(): String? = lastEffortMark

  /** The vendor's id of the last request, for a report about a failure; null when it sent none */
  fun lastRequestId(): String? = lastRequestId

  @Volatile private var responses = ResponsesAccumulator()
  @Volatile private var lastResponsesKey: String? = null

  /** The output items of the last answer on the Responses wire, to go back with it; null on the other wires. */
  fun lastResponses(): ResponsesReplay? =
    lastResponsesKey?.let { key -> responses.items().takeIf { it.isNotEmpty() }?.let { ResponsesReplay(key, it) } }

  @Volatile private var offeredTools: List<ToolSpec> = emptyList()
  @Volatile private var toolCalls = ToolCallAccumulator()

  /** The tools the model called in the last completed request, in answer order; empty when it called none. */
  fun lastToolCalls(): List<ToolCall> = toolCalls.calls().ifEmpty { textToolCalls }

  /**
   * Call markup the answer carried that did not parse; null when there was none or it became calls
   * Held back from the feed: the caller tells the model instead of showing the person fragments of a call
   */
  fun lastUnparsedToolMarkup(): String? = unparsedToolMarkup

  /**
   * The held markup of an answer ([ToolMarkupFilter]): calls when the wire brought none, else it was text after all
   * The words before and after the calls stay the answer; markup that does not parse is kept for [lastUnparsedToolMarkup]
   * Both ends go to the IDE log with the format and the model: how often a model does this is known only from there
   */
  private fun readTextCalls(held: String, modelId: String, onDelta: (String) -> Unit) {
    if (toolCalls.calls().isNotEmpty()) return onDelta(held)
    val read = TextToolCalls.parse(held, textCallTools)
    when (read.outcome) {
      TextToolCalls.Outcome.TEXT -> onDelta(held)
      TextToolCalls.Outcome.UNPARSED -> {
        if (read.answer.isNotEmpty()) onDelta(read.answer)
        unparsedToolMarkup = held
        logger<LlmClient>().warn("Tool call written as text did not parse: model=$modelId, format=${read.format}")
      }
      TextToolCalls.Outcome.CALLS -> {
        if (read.answer.isNotEmpty()) onDelta(read.answer)
        textToolCalls = read.calls.mapIndexed { index, call ->
          ToolCall(id = TEXT_CALL_ID + (index + 1), name = call.name, arguments = call.arguments.toString())
        }
        logger<LlmClient>().info(
          "Tool calls read from answer text: model=$modelId, format=${read.format}, calls=${read.calls.joinToString { it.name }}")
      }
    }
  }

  /**
   * Whether a request to this model on [wire] may carry tools; anything but [ModelQuirks.ToolSupport.YES] and the request
   * with tools fails as a whole.
   */
  fun toolSupport(model: ModelEntry, wire: String): ModelQuirks.ToolSupport =
    ModelQuirks.toolSupport(quirkIdOf(model), wire, quirks())

  /** True when this model on [wire] takes tools only with reasoning off, so a turn with tools goes without it. */
  fun reasoningYieldsToTools(model: ModelEntry, wire: String): Boolean =
    ModelQuirks.reasoningYieldsToTools(quirkIdOf(model), wire, quirks())

  /**
   * Requested id → the snapshot that answered it, learned from replies of this client.
   *
   * Quirks are written for real builds, and a floating alias never contains the build name, so they
   * used to miss behind `~vendor/model-latest`. The first reply teaches the snapshot; every later
   * request of that model is shaped by it. A substitution by another model is not learned (see
   * [ModelEcho.quirkId]).
   */
  private val snapshots = java.util.concurrent.ConcurrentHashMap<String, String>()

  private fun quirkIdOf(model: ModelEntry): String = ModelEcho.quirkId(model.id, snapshots[model.id])

  /**
   * Whether tools found mid-conversation reach this model as a system message rather than in `tools` ([InlineTools])
   * The caller builds `tools` by the same answer: one decision, or found tools would be offered nowhere
   */
  fun addsToolsInPlace(provider: ResolvedProvider, model: ModelEntry): Boolean = InlineTools.supported(
    provider.baseUrl, ProvidersService.protocolFor(provider.protocol, model.protocol), quirkIdOf(model), quirks())

  private val json = Json { ignoreUnknownKeys = true }
  @Volatile private var cancelled: () -> Boolean = { false }
  /** The `prompt_cache_key` of the request in flight; see [chat]. */
  @Volatile private var cacheKey: String? = null
  @Volatile private var activeBody: java.io.InputStream? = null

  /** `Retry-After` of the last response, if the provider sent one. */
  @Volatile private var lastRetryAfter: String? = null

  /** The wait between two attempts: a stop ends it at once instead of at the next polling step */
  private val retryPause = InterruptiblePause(SLEEP_STEP_MS)

  /** First-fragment delays of this client's recent turns per model; the slowest of them lifts the next wait. */
  private val firstTokenHistory = FirstTokenTimeout.History()

  /** How long the attempt in flight may think before its first fragment; 0 turns the guard off. */
  @Volatile private var firstTokenLimitMs = 0L

  /** When the attempt in flight started counting: from here, not from the first byte of the stream. */
  private val attemptStartedAt = java.util.concurrent.atomic.AtomicLong(0)

  /** When the first fragment of the attempt in flight arrived; 0 while the model is still silent. */
  private val firstFragmentAt = java.util.concurrent.atomic.AtomicLong(0)

  /** Set by the guard that gave up on the attempt in flight, so the read failure is named for what it is. */
  private val firstTokenExpired = java.util.concurrent.atomic.AtomicBoolean(false)

  /** The model of the attempt in flight: the history is per model, and one key may serve several. */
  @Volatile private var attemptModelKey = ""

  /** Aborts the in-flight stream from any thread: closing the body wakes a read blocked on a silent server. */
  fun cancel() {
    activeBody?.let { runCatching { it.close() } }
    retryPause.wake()
  }

  /** Blocking call; invoke from a pooled thread. onDelta receives text chunks as they stream. */
  fun chat(
    provider: ResolvedProvider,
    model: ModelEntry,
    messages: List<ChatMessage>,
    isCancelled: () -> Boolean = { false },
    /** Told when a pause between two attempts starts and when it ends, so the chat can show it instead of looking frozen */
    retries: RetryObserver = RetryObserver.NONE,
    /**
     * Рассуждение модели, если провод его присылает.
     *
     * Отдельным колбэком, а не подмешиванием в ответ: мысль и ответ живут в разных местах ленты,
     * и склеенные они дают текст, который нельзя ни свернуть, ни скопировать как ответ. По
     * умолчанию — в никуда: у большинства вызовов (инлайн-правка, мост в Telegram) места для
     * мысли нет вовсе.
     */
    onThought: (String) -> Unit = {},
    /**
     * Tools the model may call. Empty — the request is exactly what it was before tools existed. The calls
     * are read after the request with [lastToolCalls]; running them is the caller's business.
     */
    tools: List<ToolSpec> = emptyList(),
    /**
     * The conversation's `prompt_cache_key` ([PromptCacheKey]); sent only to a provider that declared it accepts one.
     * Null — a request outside a conversation, which has no cache worth routing to.
     */
    promptCacheKey: String? = null,
    /**
     * A refusal's credit for this retry ([FallbackCredit]): sent on Anthropic's wire only
     * A token the vendor refuses is dropped and the request goes again without it, so a credit never costs the answer
     */
    fallbackCredit: String? = null,
    /**
     * Ask Anthropic why the prompt cache missed against the previous response ([CacheDiagnostics]); null — not asked
     * Sent to Anthropic's own API only: the vendors on the same wire never said they take the field
     */
    cacheDiagnostics: CacheDiagnostics.Ask? = null,
    onDelta: (String) -> Unit,
  ) {
    this.thought = onThought
    this.creditToken = fallbackCredit
    this.diagnosticsAsk = cacheDiagnostics
    lastMessageId = null
    lastCacheMiss = null
    this.cancelled = isCancelled
    this.cacheKey = promptCacheKey
    lastUsage = TokenUsage.NONE
    lastAnsweredModel = null
    lastRoutedModel = null
    lastStopReason = null
    terminalMarkerSeen = false
    streamEndedWithoutTerminal = false
    // The MODEL decides, falling back to the provider: one key can serve three formats (OpenCode Go: MiniMax and Qwen
    // over /v1/messages, GLM and Kimi over /v1/chat/completions, Grok and GPT over /v1/responses).
    val wire = ProvidersService.protocolFor(provider.protocol, model.protocol)
    inlineTools = addsToolsInPlace(provider, model)
    // Found tools travel in place only where the model takes them; elsewhere the caller put them in `tools` already
    val messages = if (inlineTools) messages else messages.filter { it.toolAdditions.isEmpty() }
    offeredTools = if (tools.isEmpty() || toolSupport(model, wire) != ModelQuirks.ToolSupport.YES) emptyList() else tools
    // Tools found mid-conversation are offered too when they travel in place: a call to one of them is still a call
    textCallTools = if (offeredTools.isEmpty()) emptyMap()
    else (offeredTools + messages.flatMap { it.toolAdditions }).associate { it.name to it.schema }
    toolCalls = ToolCallAccumulator()
    // The offline promise is kept HERE, at the single door out: a check in the UI would be a reminder, and a reminder is not a guarantee
    // A provider whose models run here is still allowed — nothing leaves the machine
    // Its address alone would not say so: a proxy on localhost may lead to the cloud
    if (settings.offline && !provider.runsLocally) {
      throw IllegalStateException(t("offline.blocked", "provider" to provider.entry.id))
    }
    if (wire == ModelQuirks.WIRE_OPENAI && ModelQuirks.has(quirkIdOf(model), ModelQuirks.Quirk.RESPONSES_ONLY, quirks())) {
      throw IllegalStateException(t("provider.responsesOnly", "model" to model.id))
    }
    // The size of what the model has to read before its first word — the one thing about a long thread
    // that is knowable in advance, and the reason a 400-message chat waits longer than an empty one.
    val promptTokens = messages.sumOf { com.vibe.agent.context.ContextBudget.estimateTokens(it.text) }
    attemptModelKey = provider.entry.id + "/" + model.id
    var attempt = 1
    while (true) {
      try {
        // A header belongs to the response that carried it: an attempt that gets no response, a dropped connection
        // Must not inherit the `Retry-After` of an earlier request and stop the turn over a wait nobody asked for
        lastRetryAfter = null
        // A retry starts a new answer: calls half-collected from the failed stream are not calls.
        toolCalls = ToolCallAccumulator()
        textToolCalls = emptyList()
        unparsedToolMarkup = null
        lastStopReason = null
        // An attempt starts with no terminal seen and no verdict about an earlier stream: a retry is a new answer
        terminalMarkerSeen = false
        streamEndedWithoutTerminal = false
        thinking = ThinkingAccumulator()
        lastThinkingKey = null
        lastThinkingBy = null
        lastEffortMark = null
        responses = ResponsesAccumulator()
        lastResponsesKey = null
        // Reasoning that arrives as tags inside the answer is taken out ONCE for every wire: a model writing `<think>` can
        // stand behind any of them, and a copy of the rule per wire would drift. A fresh splitter per attempt: a broken
        // stream may have stopped inside an unclosed tag.
        // An answer to a request with tools is read for calls written as text before it reaches the feed
        val markup = if (textCallTools.isNotEmpty()) ToolMarkupFilter(onDelta) else null
        // Every fragment that reaches the feed is a sign the model is working; the first of them ends the
        // first-fragment wait for this attempt, and is remembered to size the wait of the next turn.
        val answer: (String) -> Unit = { fragment ->
          noteFirstFragment()
          (markup?.let { it::accept } ?: onDelta)(fragment)
        }
        val inline = InlineThinking(onAnswer = answer, onThought = { thought ->
          noteFirstFragment()
          onThought(thought)
        })
        // Armed before the request leaves: the person waits from the click, not from the response headers.
        firstFragmentAt.set(0)
        firstTokenExpired.set(false)
        firstTokenLimitMs = FirstTokenTimeout.limit(
          settingMs = settings.firstTokenSeconds * 1000L,
          promptTokens = promptTokens,
          recentFirstTokenMs = firstTokenHistory.recent(attemptModelKey),
          retry = attempt - 1)
        attemptStartedAt.set(System.currentTimeMillis())
        when (wire) {
          "anthropic" -> anthropicWithCredit(provider, model, messages, inline::accept)
          "gemini" -> geminiChat(provider, model, messages, inline::accept)
          ModelQuirks.WIRE_OPENAI_RESPONSES -> openAiResponsesChat(provider, model, messages, inline::accept)
          else -> openAiChat(provider, model, messages, inline::accept)
        }
        // Придержанный хвост отдаётся здесь: без этого последние символы ответа теряются, когда
        // поток кончился на том, что могло быть началом тега.
        inline.finish()
        markup?.finish()?.let { held -> readTextCalls(held, model.id, onDelta) }
        lastAnsweredModel?.let { answered ->
          if (ModelEcho.quirkId(model.id, answered) == answered) snapshots[model.id] = answered
        }
        return
      }
      catch (e: Exception) {
        // A rate limit is a queue, not an error: the provider said «через тридцать секунд», and
        // turning that into a red line throws away a turn the user already paid to compose.
        val status = RetryPolicy.statusFromMessage(e.message)
        val kind = RetryPolicy.classify(status, e)
        // Measured HERE and nowhere else: serialising a thread with pictures on every turn would buy nothing
        val size = if (status != null && status in 500..599) {
          com.vibe.agent.resilience.RequestSize.of(messages, offeredTools)
        }
        else null
        if (cancelled()) throw e
        // A body too heavy for the provider fails the same way on every attempt: repeating it only makes the
        // failure later. The size and the way out travel in the message, so the card shows them as they are.
        if (size != null && com.vibe.agent.resilience.RequestSize.stopsRetries(status, size)) {
          val tail = t("retry.bodySize", "request" to com.vibe.agent.resilience.RequestSize.kb(size.requestChars),
                       "schemas" to com.vibe.agent.resilience.RequestSize.kb(size.schemaChars)) +
                     " " + t("retry.bodySizeAdvice")
          val http = e as? ProviderHttpException
          // The tail joins the provider's own words in the body: the card shows the detail of the HTTP cause
          if (http != null) throw ProviderHttpException(http.status, http.requestId, (http.body + "\n" + tail).trim())
          throw RuntimeException((status?.let { "HTTP $it: " } ?: "") + tail, e)
        }
        val delay = when (val verdict = RetryPolicy.verdict(kind, attempt, RetryPolicy.retryAfterSeconds(lastRetryAfter))) {
          RetryPolicy.Verdict.Stop -> throw e
          // The status stays in the text: the failover decision downstream classifies the failure by it
          is RetryPolicy.Verdict.TooLong -> throw RuntimeException(
            (status?.let { "HTTP $it: " } ?: "") +
              t("retry.tooLong", "seconds" to verdict.retryAfterSeconds, "limit" to RetryPolicy.MAX_RETRY_AFTER_SECONDS), e)
          is RetryPolicy.Verdict.Wait -> verdict.delayMs
        }
        // Anything already streamed stays on screen; the retry appends to it rather than replacing
        // it, which is honest — those tokens were produced and paid for.
        retries.onPause(RetryPause(attempt, RetryPolicy.MAX_ATTEMPTS - 1, delay, status, kind, e.message?.take(PAUSE_DETAIL_CHARS)))
        val slept = try {
          retryPause.await(delay, cancelled)
        }
        finally {
          retries.onResume()
        }
        // A stop during the wait is a stop, not the failure that caused the wait
        if (!slept) throw java.io.InterruptedIOException(STOPPED_BY_USER)
        attempt++
      }
    }
  }

  /**
   * GET model catalog; openai-style {data:[{id}]} and gemini-style {models:[{name}]} are both understood.
   * Each model comes with what the catalog says it accepts, when it says it ([CatalogModel]).
   */
  fun listModels(provider: ResolvedProvider, fetchUrl: String?): List<CatalogModel> {
    val entry = provider.entry
    // Same auth/header/query treatment as chat requests — the catalog endpoint is not special.
    val url = ProviderRequest.catalogUrl(provider.baseUrl, fetchUrl)
    val builder = authorizedRequest(provider, url, provider.protocol, CATALOG_TIMEOUT_MS).GET()
    val response = clients.of(provider).send(builder.build(), HttpResponse.BodyHandlers.ofString())
    lastRequestId = response.headers().firstValue(REQUEST_ID_HEADER).orElse(null)
    if (response.statusCode() !in 200..299) throw ProviderHttpException(response.statusCode(), lastRequestId)
    val root = json.parseToJsonElement(response.body()).jsonObject
    // Заодно запоминаем, какое окно провайдер приписывает своим моделям: второй поход в сеть ради
    // одной цифры был бы расточительством, а расхождение с конфигом надо кому-то заметить.
    ClaimedContextRegistry.record(entry.id, ClaimedContext.parse(root))
    return CatalogModel.parse(root)
  }

  /**
   * FIM completion over the legacy `/completions` endpoint (openai protocol only) —
   * prefix/suffix as API fields, special tokens are the server's business (VibeIDE approach).
   * Non-streaming; max_tokens mirrors VibeIDE: 300 cloud / 96 local.
   */
  fun fimComplete(provider: ResolvedProvider, model: ModelEntry, prefix: String, suffix: String, stop: List<String>): String {
    val body = withExtras(buildJsonObject {
      put("model", model.id)
      put("prompt", prefix)
      put("suffix", suffix)
      put("stream", false)
      put("max_tokens", if (provider.runsLocally) FIM_MAX_TOKENS_LOCAL else FIM_MAX_TOKENS_CLOUD)
      if (stop.isNotEmpty()) put("stop", JsonArray(stop.map { kotlinx.serialization.json.JsonPrimitive(it) }))
    }, model.extraBody)
    val request = requestBuilder(provider, "completions", ModelQuirks.WIRE_OPENAI)
      .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
      .build()
    val response = clients.of(provider).send(request, HttpResponse.BodyHandlers.ofString())
    lastRequestId = response.headers().firstValue(REQUEST_ID_HEADER).orElse(null)
    if (response.statusCode() !in 200..299) {
      throw ProviderHttpException(response.statusCode(), lastRequestId, response.body().take(300))
    }
    return json.parseToJsonElement(response.body()).jsonObject["choices"].arr()?.firstOrNull()
      .obj()?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
  }

  private fun geminiChat(provider: ResolvedProvider, model: ModelEntry, messages: List<ChatMessage>, onDelta: (String) -> Unit) {
    val system = messages.filter { it.role == "system" }.joinToString("\n") { it.text }
    val body = withExtras(buildJsonObject {
      if (system.isNotBlank()) put("systemInstruction", buildJsonObject {
        put("parts", JsonArray(listOf(buildJsonObject { put("text", system) })))
      })
      put("contents", JsonArray(messages.filter { it.role != "system" }.map(LlmMessages::gemini)))
      if (offeredTools.isNotEmpty()) put("tools", ToolCalls.geminiTools(offeredTools))
      put("generationConfig", buildJsonObject {
        model.temperature?.let { put("temperature", it) }
        model.topP?.let { put("topP", it) }
        model.topK?.let { put("topK", it) }
        model.maxOutputTokens?.let { put("maxOutputTokens", it) }
      })
    }.let { withReasoning(it, "gemini", model) }, model.extraBody)
    val url = provider.baseUrl.trimEnd('/') + "/models/" + model.id + ":streamGenerateContent?alt=sse"
    val request = authorizedRequest(provider, url, "gemini", provider.entry.timeoutMs ?: DEFAULT_REQUEST_TIMEOUT_MS)
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build()
    streamSse(provider, request) { data ->
      val event = eventObject(data) ?: return@streamSse
      ModelEcho.fromGeminiEvent(event)?.let { lastAnsweredModel = it }
      StopReason.fromGeminiEvent(event)?.let { lastStopReason = it }
      // У Gemini мысль и ответ лежат в одном массиве частей и различаются пометкой `thought`:
      // раньше бралась ПЕРВАЯ часть, то есть при включённых рассуждениях мысль уезжала в ответ.
      ReasoningStream.fromGeminiEvent(event)?.let { thought(it) }
      toolCalls.geminiEvent(event)
      ReasoningStream.answerFromGeminiEvent(event)?.let { onDelta(it) }
    }
  }

  private fun openAiChat(provider: ResolvedProvider, model: ModelEntry, messages: List<ChatMessage>, onDelta: (String) -> Unit) {
    // The quirks catalogue rewrites what this particular model refuses to be asked, and does it
    // BEFORE extraBody so a hand-written entry in providers.json always wins over our guess.
    val overrides = quirks()
    val quirkId = quirkIdOf(model)
    val asked = ModelQuirks.applyToMessages(quirkId, messages, overrides)
    val streaming = ModelQuirks.supportsStreaming(quirkId, overrides)
    val body = withExtras(ModelQuirks.applyToBody(quirkId, overrides = overrides, body = buildJsonObject {
      put("model", model.id)
      put("stream", true)
      // Without this the OpenAI wire streams no usage at all and the turn is billed by guesswork.
      // Servers that do not know the option ignore an unknown field, which is why it is safe to
      // send to every openai-compatible endpoint rather than to a list of known-good ones.
      put("stream_options", buildJsonObject { put("include_usage", true) })
      model.temperature?.let { put("temperature", it) }
      model.topP?.let { put("top_p", it) }
      model.maxOutputTokens?.let { put("max_tokens", it) }
      // A model that requires its reasoning back gets it; no other model ever sees the field.
      val echo = ModelQuirks.has(quirkId, ModelQuirks.Quirk.ECHO_REASONING, overrides)
      val thinkTags = ModelQuirks.has(quirkId, ModelQuirks.Quirk.REASONING_AS_THINK_TAGS, overrides)
      // A round's results are one message here and several on this wire.
      put("messages", JsonArray(asked.flatMap {
        if (it.role == ToolCalls.ROLE) ToolCalls.openAiResults(it) else listOf(LlmMessages.openAi(it, echo, thinkTags))
      }))
      if (offeredTools.isNotEmpty()) put("tools", ToolCalls.openAiTools(offeredTools))
      PromptCacheKey.sent(provider.entry.promptCacheKey, cacheKey)?.let { put("prompt_cache_key", it) }
    }.let {
      // A model that takes tools here only without reasoning gets the turn without it rather than a 400 for the whole
      // turn; the chat says so once ([reasoningYieldsToTools]).
      val yields = offeredTools.isNotEmpty() && ModelQuirks.reasoningYieldsToTools(quirkId, ModelQuirks.WIRE_OPENAI, overrides)
      withReasoning(it, ReasoningMode.dialectOf(ModelQuirks.WIRE_OPENAI, provider.entry.reasoningDialect), model, forceOff = yields)
    }), model.extraBody)
    if (ModelQuirks.quirksOf(quirkId, overrides).isNotEmpty()) {
      logger<LlmClient>().info("Model quirks applied for " + quirkId + ": " + ModelQuirks.noteOf(quirkId, overrides))
    }
    val request = requestBuilder(provider, "chat/completions", ModelQuirks.WIRE_OPENAI)
      .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
      .build()
    if (!streaming) {
      // A model that refuses to stream answers in one piece. Delivering it as a single delta keeps
      // the rest of the chat unaware: waiting silently is bad, but crashing on «stream unsupported»
      // is worse, and that is what happened before the catalogue existed.
      onDelta(sendWhole(provider, request))
      return
    }
    streamSse(provider, request) { data ->
      // `[DONE]` is the wire's own terminal: it ends the answer even when no chunk carried a `finish_reason`
      if (data == "[DONE]") {
        terminalMarkerSeen = true
        return@streamSse
      }
      val chunk = eventObject(data) ?: return@streamSse
      TokenUsage.fromOpenAiChunk(chunk)?.let { lastUsage = lastUsage.merge(it) }
      ModelEcho.fromOpenAiChunk(chunk)?.let { lastAnsweredModel = it }
      StopReason.fromOpenAiChunk(chunk)?.let { lastStopReason = it }
      // reasoning_content — как его называют китайские OpenAI-совместимые эндпоинты (DeepSeek, GLM).
      ReasoningStream.fromOpenAiChunk(chunk)?.let { thought(it) }
      toolCalls.openAiChunk(chunk)
      val delta = chunk["choices"].arr()?.firstOrNull()
        .obj()?.get("delta").obj()?.get("content")?.jsonPrimitive?.contentOrNull
      if (delta != null) onDelta(delta)
    }
  }

  /**
   * The Responses wire ([ResponsesWire]): `/responses`, stateless, the conversation and the model's own output items in
   * `input`. Quirks and extras apply as on chat/completions, in this wire's field names.
   */
  private fun openAiResponsesChat(provider: ResolvedProvider, model: ModelEntry, messages: List<ChatMessage>, onDelta: (String) -> Unit) {
    val overrides = quirks()
    val quirkId = quirkIdOf(model)
    val key = ResponsesReplay.keyOf(provider.entry.id, model.id)
    lastResponsesKey = key
    // The effort the slider asks for now; with updates in the input, the request keeps the thread's first one
    val asked = (withReasoning(JsonObject(emptyMap()), ModelQuirks.WIRE_OPENAI_RESPONSES, model)[REASONING] as? JsonObject)
      ?.get(EFFORT)?.jsonPrimitive?.contentOrNull
    val plan = asked?.takeIf { ModelQuirks.has(quirkId, ModelQuirks.Quirk.EFFORT_BY_UPDATE, overrides) }
      ?.let { EffortUpdates.plan(messages, key, it) }
    lastEffortMark = plan?.mark
    val (instructions, input) = ResponsesWire.input(ModelQuirks.applyToMessages(quirkId, plan?.messages ?: messages, overrides), key)
    // The plan's route takes streamed requests only, whatever a quirk says about the model elsewhere
    val streaming = ModelQuirks.supportsStreaming(quirkId, overrides) || onChatGptPlan(provider)
    val body = withExtras(ModelQuirks.applyToBody(quirkId, wire = ModelQuirks.WIRE_OPENAI_RESPONSES, overrides = overrides, body = buildJsonObject {
      put("model", model.id)
      put("stream", true)
      // Nothing is kept at the vendor between requests: what the conversation needs travels in `input`.
      put("store", false)
      if (instructions.isNotBlank()) put("instructions", instructions)
      put("input", input)
      model.temperature?.let { put("temperature", it) }
      model.topP?.let { put("top_p", it) }
      model.maxOutputTokens?.let { put("max_output_tokens", it) }
      if (offeredTools.isNotEmpty()) put("tools", ResponsesWire.tools(offeredTools))
      PromptCacheKey.sent(provider.entry.promptCacheKey, cacheKey)?.let { put("prompt_cache_key", it) }
    }.let { withReasoning(it, ModelQuirks.WIRE_OPENAI_RESPONSES, model) }.let { planned ->
      if (plan == null) planned
      else JsonObject(planned + (REASONING to JsonObject((planned[REASONING] as JsonObject) + (EFFORT to JsonPrimitive(plan.requestEffort)))))
    }), model.extraBody).let { built ->
      // The ChatGPT plan's route takes a narrower request than the API: shaped last, so nothing written by hand breaks it
      if (!onChatGptPlan(provider)) built
      else com.vibe.agent.providers.chatgpt.ChatGptPlanBody.shape(built, t("chatgpt.namespace.description")).also { shaped ->
        if (shaped.removed.isNotEmpty()) logger<LlmClient>().info("ChatGPT plan route: fields taken out of the request: ${shaped.removed}")
      }.body
    }
    if (ModelQuirks.quirksOf(quirkId, overrides).isNotEmpty()) {
      logger<LlmClient>().info("Model quirks applied for " + quirkId + ": " + ModelQuirks.noteOf(quirkId, overrides))
    }
    val request = requestBuilder(provider, "responses", ModelQuirks.WIRE_OPENAI_RESPONSES)
      .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
      .build()
    if (!streaming) {
      val answer = sendWholeBody(provider, request)
      TokenUsage.fromResponsesBody(answer)?.let { lastUsage = lastUsage.merge(it) }
      ModelEcho.fromResponsesBody(answer)?.let { lastAnsweredModel = it }
      StopReason.fromResponsesBody(answer)?.let { lastStopReason = it }
      ResponsesWire.outputItems(answer).forEach { item ->
        responses.item(item)
        toolCalls.responsesItem(item)
      }
      onDelta(ResponsesWire.outputText(answer))
      return
    }
    var completed = false
    try {
      streamResponses(provider, request, onDelta) { completed = true }
    }
    catch (e: RuntimeException) {
      // The plan's codes in words a person can act on, with the code and the request id for a report
      val said = if (onChatGptPlan(provider)) com.vibe.agent.providers.chatgpt.ChatGptErrors.describe(e.message, lastRequestId) else null
      throw if (said != null) RuntimeException(said, e) else e
    }
    // On the plan's route only `response.completed` is success: a stream that just ended may have been cut by a limit
    if (onChatGptPlan(provider) && !completed && !cancelled()) throw RuntimeException(t("chatgpt.error.incomplete"))
  }

  /** Whether [provider] spends a ChatGPT plan rather than an API key */
  private fun onChatGptPlan(provider: ResolvedProvider): Boolean = provider.entry.auth.type == AuthSpec.CHATGPT

  /** One streamed Responses answer: its events read into the accumulators, its text to [onDelta] */
  private fun streamResponses(provider: ResolvedProvider, request: HttpRequest, onDelta: (String) -> Unit, onCompleted: () -> Unit) {
    streamSse(provider, request) { data ->
      val event = eventObject(data) ?: return@streamSse
      ResponsesWire.failure(event)?.let { throw RuntimeException(it) }
      if (ResponsesWire.completed(event)) onCompleted()
      TokenUsage.fromResponsesEvent(event)?.let { lastUsage = lastUsage.merge(it) }
      ModelEcho.fromResponsesEvent(event)?.let { lastAnsweredModel = it }
      StopReason.fromResponsesEvent(event)?.let { lastStopReason = it }
      ReasoningStream.fromResponsesEvent(event)?.let { thought(it) }
      ResponsesWire.doneItem(event)?.let { item ->
        responses.item(item)
        toolCalls.responsesItem(item)
      }
      ResponsesWire.textDelta(event)?.let { onDelta(it) }
    }
  }

  /**
   * The Anthropic request, walking the vendor's ladder when it carries a credit token
   * The refusal came before any output, so a 400 here streamed nothing, and the attempt can be sent again as is
   */
  private fun anthropicWithCredit(provider: ResolvedProvider, model: ModelEntry, messages: List<ChatMessage>,
                                  onDelta: (String) -> Unit) {
    var repeated = false
    while (true) {
      try {
        return anthropicChat(provider, model, messages, onDelta)
      }
      catch (e: RuntimeException) {
        if (creditToken == null) throw e
        when (FallbackCredit.onError(e.message)) {
          FallbackCredit.OnError.RAISE -> throw e
          FallbackCredit.OnError.REPEAT -> if (repeated) creditToken = null else repeated = true
          FallbackCredit.OnError.DROP_TOKEN -> creditToken = null
        }
      }
    }
  }

  private fun anthropicChat(provider: ResolvedProvider, model: ModelEntry, asked: List<ChatMessage>, onDelta: (String) -> Unit) {
    val overrides = quirks()
    // The effort the slider asks for now, as the request would carry it with extraBody laid over; with updates in the
    // messages, the request keeps the thread's first one
    val reasoning = withReasoning(JsonObject(emptyMap()), ModelQuirks.WIRE_ANTHROPIC, model)
    val plan = EffortUpdates.anthropicEffort(JsonObject(reasoning + (model.extraBody ?: JsonObject(emptyMap()))))
      ?.takeIf { EffortUpdates.anthropicSupported(provider.baseUrl, quirkIdOf(model), overrides) }
      ?.let { EffortUpdates.plan(asked, ResponsesReplay.keyOf(provider.entry.id, model.id), it) }
    lastEffortMark = plan?.mark
    val messages = plan?.messages ?: asked
    // A system message that adds tools stays where it is in the conversation; only text goes to the top-level field
    val system = messages.filter { it.role == "system" && it.toolAdditions.isEmpty() }.joinToString("\n") { it.text }
    val body = withExtras(buildJsonObject {
      put("model", model.id)
      put("stream", true)
      put("max_tokens", model.maxOutputTokens ?: DEFAULT_MAX_OUTPUT_TOKENS)
      model.temperature?.let { put("temperature", it) }
      model.topP?.let { put("top_p", it) }
      model.topK?.let { put("top_k", it) }
      // A big, unchanging preamble is re-sent every turn and billed every turn; marking it as
      // cacheable turns that into a one-off cost. Marked only when it is big enough to matter —
      // a cache entry is itself a write, and writing one for two lines is a loss.
      if (system.isNotBlank()) {
        if (PromptCache.shouldCacheSystem(system)) {
          put("system", JsonArray(listOf(buildJsonObject {
            put("type", "text")
            put("text", system)
            put("cache_control", LlmMessages.cacheControl(model.cacheTtl))
          })))
        }
        else put("system", system)
      }
      // The stable prefix of the conversation is billed once instead of on every turn; the
      // boundary never includes the last message, which is precisely what changed.
      val wire = messages.filter { it.role != "system" || it.toolAdditions.isNotEmpty() }
      val boundary = PromptCache.cacheBoundary(wire)
      val tools = if (offeredTools.isNotEmpty()) ToolCalls.anthropicTools(offeredTools) else null
      val requester = ResponsesReplay.keyOf(provider.entry.id, model.id)
      val messages = LlmMessages.anthropicMessages(wire, system, tools?.toString().orEmpty(),
                                                   ThinkingReplay.of(quirkIdOf(model), overrides), requester, boundary, model.cacheTtl)
      lastThinkingKey = messages.answerKey
      lastThinkingBy = requester
      put("messages", JsonArray(messages.messages))
      tools?.let { put("tools", it) }
      creditToken?.let { put(FallbackCredit.FIELD, it) }
      diagnosticsAsk?.takeIf { AnthropicApi.official(provider.baseUrl) }?.let { put(CacheDiagnostics.FIELD, CacheDiagnostics.field(it)) }
    }.let { withReasoning(it, "anthropic", model) }.let { planned ->
      if (plan == null) planned
      else JsonObject(planned + (OUTPUT_CONFIG to JsonObject((planned[OUTPUT_CONFIG] as JsonObject) + (EFFORT to JsonPrimitive(plan.requestEffort)))))
    }
      // Quirks were applied on the OpenAI path only, which left the Anthropic-compatible endpoints
      // — where MiniMax and Qwen actually live — sending exactly the fields those models ignore.
      .let { ModelQuirks.applyToBody(quirkIdOf(model), it, overrides, ModelQuirks.WIRE_ANTHROPIC) },
      model.extraBody)
    val request = requestBuilder(provider, "messages", ModelQuirks.WIRE_ANTHROPIC)
      // Без бета-заголовка вендор молча оставит пять минут — по цене часовой записи.
      .apply {
        // One header with every beta the request needs: the credit is redeemed only when the retry carries the same set
        val betas = listOfNotNull(
          PromptCache.EXTENDED_TTL_BETA.takeIf { PromptCache.needsExtendedBeta(model.cacheTtl) },
          FallbackCredit.BETA.takeIf { FallbackCredit.offered(provider.baseUrl) },
          InlineTools.BETA.takeIf { inlineTools },
          EffortUpdates.ANTHROPIC_BETA.takeIf { plan != null },
        )
        if (betas.isNotEmpty()) header("anthropic-beta", betas.joinToString(","))
      }
      .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
      .build()
    streamSse(provider, request) { data ->
      val obj = eventObject(data) ?: return@streamSse
      // Input, cache reads and cache writes arrive at `message_start`; the output count at
      // `message_delta`. One reader for both, because both put it under `usage`.
      TokenUsage.fromAnthropicEvent(obj)?.let { lastUsage = lastUsage.merge(it) }
      ModelEcho.fromAnthropicEvent(obj)?.let { lastAnsweredModel = it }
      CacheDiagnostics.messageId(obj)?.let { lastMessageId = it }
      CacheDiagnostics.miss(obj)?.let { lastCacheMiss = it }
      StopReason.fromAnthropicEvent(obj)?.let { lastStopReason = it }
      // `message_stop` closes the answer even when no `message_delta` carried a `stop_reason`
      if (obj["type"]?.jsonPrimitive?.contentOrNull == "message_stop") terminalMarkerSeen = true
      thinking.anthropicEvent(obj)
      // Рассуждение приезжает тем же событием, но другой дельтой: без этой ветки модель молчала
      // ровно столько, сколько думала, и это выглядело как зависание.
      ReasoningStream.fromAnthropicEvent(obj)?.let { thought(it) }
      toolCalls.anthropicEvent(obj)
      if (obj["type"]?.jsonPrimitive?.contentOrNull == "content_block_delta") {
        val text = obj["delta"].obj()?.get("text")?.jsonPrimitive?.contentOrNull
        if (text != null) onDelta(text)
      }
    }
  }

  /**
   * Requests of the OpenAI-compatible and Anthropic wires; Gemini builds its own URL ([geminiChat])
   * The caller names the wire rather than the provider: a model may speak another wire than its provider,
   * And the wire decides where an undeclared key goes ([ProviderAuth])
   */
  private fun requestBuilder(provider: ResolvedProvider, method: String, wire: String): HttpRequest.Builder =
    authorizedRequest(provider, provider.baseUrl.trimEnd('/') + "/" + method, wire,
                      provider.entry.timeoutMs ?: DEFAULT_REQUEST_TIMEOUT_MS)
      .header("Content-Type", "application/json")

  /**
   * The one door every request to a provider goes through: address and headers come from [ProviderRequest]
   */
  private fun authorizedRequest(provider: ResolvedProvider, url: String, wire: String, timeoutMs: Long): HttpRequest.Builder {
    val target = ProviderRequest.target(provider.entry, provider.apiKey, wire, url)
    val builder = HttpRequest.newBuilder(URI.create(target.url)).timeout(Duration.ofMillis(timeoutMs))
    target.headers.forEach { (k, v) -> builder.header(k, v) }
    return builder
  }

  /**
   * Reasoning fields are merged the same way as model extras, and BEFORE them: a model that spells
   * its own thinking field differently must be able to override ours from `extraBody`.
   */
  /** Куда отдавать рассуждение текущего запроса. Сбрасывается на каждый вызов [chat]. */
  private var thought: (String) -> Unit = {}

  private fun withReasoning(body: JsonObject, protocol: String, model: ModelEntry, forceOff: Boolean = false): JsonObject {
    val asked = if (forceOff) ReasoningMode.Level.OFF
                else ReasoningMode.levelOf(settings.reasoningLevel)
    val fields = reasoningFields(protocol, asked, quirkIdOf(model), model.reasoning,
                                 model.maxOutputTokens ?: DEFAULT_MAX_OUTPUT_TOKENS, quirks())
    return if (fields.isEmpty()) body else JsonObject(body + fields)
  }

  private fun withExtras(body: JsonObject, extra: JsonObject?): JsonObject {
    if (extra == null || extra.isEmpty()) return body
    return JsonObject(body + extra)
  }

  /** One-shot request for a model that refuses to stream; the whole answer comes back as text. */
  private fun sendWhole(provider: ResolvedProvider, request: HttpRequest): String {
    val answer = sendWholeBody(provider, request)
    // A whole answer carries its usage at the top level, where the stream's last chunk carries it.
    TokenUsage.fromOpenAiChunk(answer)?.let { lastUsage = lastUsage.merge(it) }
    ModelEcho.fromOpenAiChunk(answer)?.let { lastAnsweredModel = it }
    StopReason.fromOpenAiChunk(answer)?.let { lastStopReason = it }
    answer["choices"].arr()?.firstOrNull().obj()?.get("message").obj()?.let { toolCalls.openAiMessage(it) }
    return answer["choices"].arr()?.firstOrNull()
      .obj()?.get("message").obj()?.get("content")?.jsonPrimitive?.contentOrNull ?: ""
  }

  /** The body of a one-shot request, after the same checks a stream gets: a stop, then the status. */
  private fun sendWholeBody(provider: ResolvedProvider, request: HttpRequest): JsonObject {
    val response = clients.of(provider).send(request, HttpResponse.BodyHandlers.ofString())
    lastRetryAfter = response.headers().firstValue("retry-after").orElse(null)
    lastRequestId = response.headers().firstValue(REQUEST_ID_HEADER).orElse(null)
    response.headers().firstValue(ModelEcho.ROUTED_MODEL_HEADER).orElse(null)?.takeIf { it.isNotBlank() }?.let { lastRoutedModel = it }
    if (cancelled()) throw java.io.InterruptedIOException(STOPPED_BY_USER)
    if (response.statusCode() !in 200..299) {
      throw ProviderHttpException(response.statusCode(), lastRequestId, response.body().take(500))
    }
    return json.parseToJsonElement(response.body()).jsonObject
  }

  /**
   * One SSE event as an object, or null when it is not one — and then it is skipped, not thrown on.
   *
   * A stream carries more than the events we read: keep-alives, `[DONE]`, a vendor's own extension, a line that is not
   * JSON at all. Reading each of them as an object ended the whole turn with a stack trace in the feed — and a turn
   * already paid for died on a line nobody needed (caught on MiniMax's Anthropic endpoint 18.09.2026).
   */
  private fun eventObject(data: String): JsonObject? {
    if (data.isEmpty()) return null
    val element = runCatching { json.parseToJsonElement(data) }.getOrNull() ?: return null
    return element as? JsonObject
  }

  /**
   * The first fragment of the attempt in flight arrived: the guard stands down, and the delay joins the
   * history that sizes the wait of the next turn. Later fragments change nothing — this is the first one.
   */
  private fun noteFirstFragment() {
    val now = System.currentTimeMillis()
    if (firstFragmentAt.compareAndSet(0, now)) {
      val started = attemptStartedAt.get()
      if (started > 0) firstTokenHistory.note(attemptModelKey, now - started)
    }
  }

  private fun streamSse(provider: ResolvedProvider, request: HttpRequest, onData: (String) -> Unit) {
    val response = clients.of(provider).send(request, HttpResponse.BodyHandlers.ofInputStream())
    // The provider knows its own window; guessing shorter means being refused again.
    lastRetryAfter = response.headers().firstValue("retry-after").orElse(null)
    lastRequestId = response.headers().firstValue(REQUEST_ID_HEADER).orElse(null)
    response.headers().firstValue(ModelEcho.ROUTED_MODEL_HEADER).orElse(null)?.takeIf { it.isNotBlank() }?.let { lastRoutedModel = it }
    val body = response.body()
    activeBody = body
    val guard = armFirstTokenGuard(body)
    try {
      // Stop may have been pressed while we waited for the headers.
      if (cancelled()) throw java.io.InterruptedIOException(STOPPED_BY_USER)
      body.bufferedReader().use { reader ->
        if (response.statusCode() !in 200..299) {
          throw ProviderHttpException(response.statusCode(), lastRequestId, reader.readText().take(500))
        }
        reader.forEachLine { line ->
          if (cancelled()) throw java.io.InterruptedIOException(STOPPED_BY_USER)
          if (line.startsWith("data:")) onData(line.removePrefix("data:").trim())
        }
        // Here, and only here, the stream ended on its own: a break below is a failure, and a failure is not an
        // answer that ended early. So the verdict is reached after the last line and never in the catch.
        streamEndedWithoutTerminal = !terminalMarkerSeen && lastStopReason == null
      }
    }
    catch (e: java.io.IOException) {
      // The guard's close and cancel()'s close are the same IOException; only one of them is a stop.
      if (firstTokenExpired.get()) throw firstTokenRefusal()
      if (cancelled()) throw java.io.InterruptedIOException(STOPPED_BY_USER) else throw e
    }
    finally {
      guard?.cancel(false)
      activeBody = null
    }
  }

  /**
   * Arms the first-fragment guard for the stream about to be read.
   *
   * Closing the body is the only way to wake a read blocked on a server that has gone quiet, and it is
   * the same door [cancel] uses — which is why the refusal has to be told apart from a stop afterwards.
   * The wait counts from the click: the time already spent on the connection is not given back.
   */
  private fun armFirstTokenGuard(body: java.io.InputStream): java.util.concurrent.ScheduledFuture<*>? {
    val limit = firstTokenLimitMs
    if (limit <= 0 || firstFragmentAt.get() != 0L) return null
    val remaining = limit - (System.currentTimeMillis() - attemptStartedAt.get())
    if (remaining <= 0) return null
    val task = Runnable {
      if (firstFragmentAt.get() != 0L || cancelled()) return@Runnable
      if (firstTokenExpired.compareAndSet(false, true)) runCatching { body.close() }
    }
    return try {
      com.intellij.util.concurrency.AppExecutorUtil.getAppScheduledExecutorService()
        .schedule(task, remaining, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    catch (e: java.util.concurrent.RejectedExecutionException) {
      null
    }
  }

  /** The refusal of the attempt that never got its first fragment: its real wait, not the setting. */
  private fun firstTokenRefusal(): FirstTokenTimeoutException {
    val waitedMs = (System.currentTimeMillis() - attemptStartedAt.get()).coerceAtLeast(0)
    val limitMs = firstTokenLimitMs
    val message = t("chat.noFirstToken",
                    "waited" to (waitedMs / 1000), "limit" to (limitMs / 1000))
    return FirstTokenTimeoutException(waitedMs, limitMs, message)
  }

  internal companion object {
    /** The longest a wait goes without looking at the stop flag; [InterruptiblePause.wake] ends it sooner */
    const val SLEEP_STEP_MS = 250L

    /** How much of the provider's own message travels with a pause */
    const val PAUSE_DETAIL_CHARS = 200

    /**
     * The reasoning fields of one request: the person's level, brought to what this model accepts.
     *
     * Pure — the setting and the quirk rules come in as arguments — so the whole decision is testable, not only its
     * parts: the declaration, the catalogue's answer, the clamp and the dialect meet here and nowhere else.
     */
    fun reasoningFields(
      protocol: String,
      asked: ReasoningMode.Level,
      modelId: String,
      declared: ReasoningMode.Support?,
      maxOutputTokens: Int,
      overrides: List<ModelQuirks.Rule> = emptyList(),
    ): JsonObject {
      // What the entry leaves unsaid comes from the quirk catalogue: a model fetched from the vendor's list carries no
      // declaration at all, and «off» must still be off on a model that reasons by default.
      val support = ReasoningMode.merged(declared, ModelQuirks.reasoningOf(modelId, protocol, overrides))
      // Ползунок один на приложение, наборы уровней у моделей разные: просимое приводится к тому,
      // что модель объявила принимать. Ничего не объявила — идёт как есть.
      val level = ReasoningMode.clamp(asked, support)
      // Какое написание мышления принимает эта модель — свойство модели, а не наше умолчание:
      // оба написания отвергаются с 400 на «не своих» моделях (ModelQuirks.ADAPTIVE_THINKING).
      val adaptive = ModelQuirks.has(modelId, ModelQuirks.Quirk.ADAPTIVE_THINKING, overrides)
      val levels = !ModelQuirks.has(modelId, ModelQuirks.Quirk.NO_REASONING_LEVELS, overrides)
      return ReasoningMode.bodyFields(protocol, level, maxOutputTokens, support, adaptive, levels)
    }

    /**
     * Model traffic gets its own proxy, separate from the IDE's: people routinely need one and not
     * the other, and folding them together means either sending corporate traffic through a
     * personal tunnel or losing the tunnel exactly where it was the point.
     *
     * A malformed setting is logged and ignored rather than thrown: a typo in a proxy address must
     * not make the chat unusable, but it must not pass for «прокси работает» either.
     *
     * No setting — no selector, and the JVM default applies, which the platform replaces at startup with the IDE's
     * own (`OverrideDefaultJdkProxy`): model requests then take the route of the whole IDE
     */
    fun defaultClient(timeout: Duration, direct: Boolean = false): HttpClient {
      val builder = HttpClient.newBuilder().connectTimeout(timeout)
      com.vibe.agent.util.IdeHttpTrust.apply(builder)
      // Straight out means past OUR proxy and past the IDE's one: without a selector the JVM default is the IDE's
      if (direct) return builder.proxy(HttpClient.Builder.NO_PROXY).build()
      val spec = runCatching { com.vibe.agent.resilience.ProxySettings.parse(com.vibe.agent.settings.VibeAgentSettings.llmProxyUrl) }
        .getOrElse {
          logger<LlmClient>().warn("LLM proxy setting is malformed and was ignored: ${it.message}")
          null
        }
      // `ProxySelector.of(...)` отправлял бы в прокси ВСЁ, включая локальные модели на этой же
      // машине: заданный прокси ломал Ollama на localhost:11434 и локальный muse-glimmer. Решение
      // о том, идёт ли хост мимо, принимает [ProxySettings.bypasses]; здесь только проводка.
      spec?.let { builder.proxy(BypassingProxySelector(it.toProxy(), System.getenv("NO_PROXY") ?: System.getenv("no_proxy"))) }
      return builder.build()
    }

    /**
     * Выбор прокси по хосту: петля и перечисленное в `NO_PROXY` идут напрямую.
     *
     * Отдельный класс, а не лямбда, потому что `ProxySelector` — абстрактный класс с двумя
     * методами, и второй обязателен. `connectFailed` молчит осознанно: выбор здесь статический,
     * запасного маршрута нет, и «запомнить неудачу» означало бы ровно ничего.
     */
    private class BypassingProxySelector(
      private val proxy: java.net.Proxy,
      private val noProxy: String?,
    ) : java.net.ProxySelector() {
      override fun select(uri: java.net.URI): List<java.net.Proxy> =
        if (ProxySettings.bypasses(uri.host.orEmpty(), noProxy)) listOf(java.net.Proxy.NO_PROXY) else listOf(proxy)

      override fun connectFailed(uri: java.net.URI, address: java.net.SocketAddress, failure: java.io.IOException) = Unit
    }

    /**
     * Client for catalog polling only: the chat client waits 20 s for a connection (a chat is
     * worth waiting for), while a catalog refresh runs behind a served cache and must not.
     */
    fun forCatalog(): LlmClient =
      LlmClient(ProviderClients(Duration.ofMillis(CATALOG_TIMEOUT_MS)))

    /** A chat is worth waiting for: the connection may take this long before the request is called failed */
    val CHAT_CONNECT_TIMEOUT: Duration = Duration.ofSeconds(20)

    val STOPPED_BY_USER: String get() = t("common.stoppedByUser")
    /** Default per-request timeout when a provider does not set `timeoutMs` (10 min). */
    const val DEFAULT_REQUEST_TIMEOUT_MS = 600_000L
    /** Model catalog timeout: short on purpose — a cached catalog is served meanwhile, so a
     *  silent endpoint must not hold the refresh for half a minute. */
    const val CATALOG_TIMEOUT_MS = 10_000L
    /** FIM completion budget, VibeIDE parity: local models are latency-bound, cloud can afford more. */
    const val FIM_MAX_TOKENS_LOCAL = 96
    const val FIM_MAX_TOKENS_CLOUD = 300
    /** Ids of calls read from the answer's text: the wire gave them none, and the tool results must name them */
    private const val TEXT_CALL_ID = "text-call-"

    private const val REASONING = "reasoning"
    private const val REQUEST_ID_HEADER = "x-request-id"
    private const val EFFORT = "effort"
    private const val OUTPUT_CONFIG = "output_config"

    /** Anthropic requires max_tokens; used when the model entry does not set maxOutputTokens. */
    const val DEFAULT_MAX_OUTPUT_TOKENS = 8192
  }
}
