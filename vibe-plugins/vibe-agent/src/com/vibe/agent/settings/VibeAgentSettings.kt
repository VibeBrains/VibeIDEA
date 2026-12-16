// Copyright 2026 VibeBrains. Use of this source code is governed by the GNU AGPL-3.0 license.
package com.vibe.agent.settings

import com.intellij.ide.util.PropertiesComponent

/**
 * Agent-behaviour knobs with defaults (no hard-coded behaviour in services).
 * Application-level via [PropertiesComponent]; every user-significant threshold
 * lives here so a service never carries a magic number. VibeIDE defaults are
 * kept verbatim where they still apply to the ACP model.
 *
 * Security-shaped switches (hooks, audit) default OFF on purpose: cloning a
 * foreign repository must not run its code or start logging without consent.
 */
object VibeAgentSettings {
  // --- hooks (.vibe/hooks.json) ---
  const val DEFAULT_HOOKS_ENABLED = false
  // --- audit (.vibe/local/audit.jsonl) ---
  const val DEFAULT_AUDIT_ENABLED = false
  const val DEFAULT_AUDIT_ROTATION_MB = 10
  const val MIN_AUDIT_ROTATION_MB = 1
  const val MAX_AUDIT_ROTATION_MB = 1000
  // --- verify-gate ---
  const val VERIFY_OFF = "off"
  const val VERIFY_WARN = "warn"
  const val VERIFY_ENFORCE = "enforce"
  val VERIFY_MODES = listOf(VERIFY_OFF, VERIFY_WARN, VERIFY_ENFORCE)
  const val DEFAULT_VERIFY_MODE = VERIFY_OFF
  const val DEFAULT_VERIFY_COMMAND = ""
  const val DEFAULT_VERIFY_MAX_ATTEMPTS = 3
  const val MIN_VERIFY_MAX_ATTEMPTS = 1
  const val MAX_VERIFY_MAX_ATTEMPTS = 10
  const val DEFAULT_VERIFY_TIMEOUT_MS = 300_000
  const val MIN_VERIFY_TIMEOUT_MS = 5_000
  const val MAX_VERIFY_TIMEOUT_MS = 1_800_000
  // --- turn checks ---
  const val CHECKS_OFF = "off"
  const val CHECKS_NOTIFY = "notify"
  const val CHECKS_ENFORCE = "enforce"
  val CHECKS_MODES = listOf(CHECKS_OFF, CHECKS_NOTIFY, CHECKS_ENFORCE)
  const val DEFAULT_CHECKS_MODE = CHECKS_NOTIFY
  const val DEFAULT_CHECKS_MAX_ATTEMPTS = 2
  const val MIN_CHECKS_MAX_ATTEMPTS = 1
  const val MAX_CHECKS_MAX_ATTEMPTS = 10
  const val DEFAULT_CHECKS_MAX_FILES = 40
  const val MIN_CHECKS_MAX_FILES = 1
  const val MAX_CHECKS_MAX_FILES = 5000
  const val DEFAULT_CHECKS_MAX_FILE_KB = 512
  const val MIN_CHECKS_MAX_FILE_KB = 16
  const val MAX_CHECKS_MAX_FILE_KB = 65536
  // --- terminal (client-executed terminal/… for non-Claude agents) ---
  const val DEFAULT_TERMINAL_ENABLED = true
  /** Fallback output cap when an agent's terminal/create omits outputByteLimit (never unbounded). */
  const val DEFAULT_TERMINAL_OUTPUT_BYTE_LIMIT = 1_048_576L

  /** Half an hour: longer than any check worth watching, shorter than a night. 0 = без ограничения. */
  const val DEFAULT_BG_TTL_MINUTES = 30
  const val DEFAULT_BG_POLL_SECONDS = 60

  /** A day is the point past which «срок жизни» stops meaning anything. */
  const val MAX_BG_TTL_MINUTES = 24 * 60
  const val MAX_BG_POLL_SECONDS = 3600
  // --- /watch (video and audio review) ---
  const val DEFAULT_WATCH_SCENE_THRESHOLD = 0.3
  const val DEFAULT_WATCH_MAX_FRAMES = 12
  const val MIN_WATCH_MAX_FRAMES = 2
  const val MAX_WATCH_MAX_FRAMES = 40
  const val DEFAULT_WATCH_FRAME_HEIGHT = 720
  const val MIN_WATCH_FRAME_HEIGHT = 240
  const val MAX_WATCH_FRAME_HEIGHT = 1080
  const val DEFAULT_WATCH_SUBTITLE_LANGUAGES = "ru,en"

  // --- design gate ---
  const val DESIGN_OFF = "off"
  const val DESIGN_NOTIFY = "notify"
  const val DESIGN_ENFORCE_FLOOR = "enforceFloor"
  val DESIGN_MODES = listOf(DESIGN_OFF, DESIGN_NOTIFY, DESIGN_ENFORCE_FLOOR)
  /** Off by default: measuring needs an open preview, and a gate that cannot run must not nag. */
  const val DEFAULT_DESIGN_MODE = DESIGN_OFF
  const val DEFAULT_DESIGN_MAX_ATTEMPTS = 2
  const val MIN_DESIGN_MAX_ATTEMPTS = 1
  const val MAX_DESIGN_MAX_ATTEMPTS = 5
  const val DESIGN_MEASURE_TIMEOUT_MS = 20_000L

  // --- text-slop gate ---
  const val SLOP_OFF = "off"
  const val SLOP_NOTIFY = "notify"
  const val SLOP_ENFORCE = "enforce"
  val SLOP_MODES = listOf(SLOP_OFF, SLOP_NOTIFY, SLOP_ENFORCE)
  /**
   * Notify by default: the check needs nothing running and costs nothing, so unlike the design gate it can be on from
   * the start; sending the agent back is the person's choice, because the rewrite is another turn they pay for.
   */
  const val DEFAULT_SLOP_MODE = SLOP_NOTIFY
  const val DEFAULT_SLOP_MAX_ATTEMPTS = 2
  const val MIN_SLOP_MAX_ATTEMPTS = 1
  const val MAX_SLOP_MAX_ATTEMPTS = 5
  /** How long one rule of the detector may match a text; the default lives with the detector, which runs without the IDE */
  const val DEFAULT_SLOP_RULE_BUDGET_SEC = (com.vibe.agent.slop.SlopBudget.DEFAULT_RULE_MILLIS / 1000).toInt()
  const val MIN_SLOP_RULE_BUDGET_SEC = 1
  const val MAX_SLOP_RULE_BUDGET_SEC = 60

  // --- FIM autocomplete ---
  const val DEFAULT_FIM_ENABLED = true
  const val DEFAULT_FIM_DEBOUNCE_MS = 250
  const val MIN_FIM_DEBOUNCE_MS = 50
  const val MAX_FIM_DEBOUNCE_MS = 2000
  const val DEFAULT_FIM_CACHE_SIZE = 200
  const val MIN_FIM_CACHE_SIZE = 0
  const val MAX_FIM_CACHE_SIZE = 5000

  // --- seed set (VibeBrains) ---
  /**
   * An untouched copy of an older revision carries no edit of the person's, so updating it costs
   * nothing and the set must not freeze at whatever release first created the project
   */
  const val DEFAULT_SEED_AUTO_UPDATE = true
  // --- run ledger (.vibe/agent-runs.jsonl) ---
  const val DEFAULT_RUN_LEDGER_ENABLED = true
  const val DEFAULT_RUN_LEDGER_MAX_RECORDS = 500
  const val MIN_RUN_LEDGER_MAX_RECORDS = 50
  const val MAX_RUN_LEDGER_MAX_RECORDS = 10_000
  const val DEFAULT_RUN_LEDGER_RETENTION_DAYS = 30
  const val MIN_RUN_LEDGER_RETENTION_DAYS = 1
  const val MAX_RUN_LEDGER_RETENTION_DAYS = 365

  // --- context guard (what goes INTO the model) ---
  /** Masking is off by default: the agent often needs to work with a config that has a token in it. */
  const val DEFAULT_MASK_SECRETS_IN_CONTEXT = false
  /** Warn once per project that was never opened here before — a foreign repo can address the agent. */
  const val DEFAULT_WARN_FOREIGN_PROJECT = true

  // --- incoming HTTP API (VibeIDE contract: loopback only, off by default) ---
  const val DEFAULT_HTTP_API_ENABLED = false
  // Off by default: an MCP client gets the reading tools only until a human opens a class on purpose.
  const val DEFAULT_MCP_ALLOW_WRITE = false
  const val DEFAULT_MCP_ALLOW_EXECUTE = false
  /** 0 = any free port; the chosen one is reported in the settings page and the panel log. */
  const val DEFAULT_HTTP_API_PORT = 0
  const val MIN_HTTP_API_PORT = 0
  const val MAX_HTTP_API_PORT = 65535
  /** A run started over HTTP cannot wait forever: the caller gets a failure with a reason instead. */
  const val DEFAULT_HTTP_API_WAIT_TIMEOUT_SEC = 600

  // --- ACP handshake (a cold npx-launched agent can be slow to answer initialize) ---
  const val DEFAULT_HANDSHAKE_TIMEOUT_SEC = 60
  const val MIN_HANDSHAKE_TIMEOUT_SEC = 10
  const val MAX_HANDSHAKE_TIMEOUT_SEC = 600
  const val DEFAULT_DIRECT_TOOLS_ENABLED = true
  /**
   * Working tool rounds between checkpoints of a direct-chat turn: VibeIDE's controlled-mode pause
   * It asks rather than stops: a dead stop at a few rounds left an edit that needs some reads and a grep undone
   */
  const val DEFAULT_DIRECT_TOOL_CHECKPOINT_ROUNDS = 25
  /** Zero never asks: the turn runs until the model answers in words or the hard limit ends it */
  const val MIN_DIRECT_TOOL_CHECKPOINT_ROUNDS = 0
  const val MAX_DIRECT_TOOL_CHECKPOINT_ROUNDS = com.vibe.agent.providers.ToolLoopCheckpoint.HARD_LIMIT
  /**
   * The floor of the fold trigger. A fold too early lands in the window again at once, and a run then folds over
   * and over: each fold is a summary and a fresh cache (HarnessTax, arXiv 2612.05657: a trigger at half the window
   * made runs costlier and less accurate, a late one cost nothing). 60–70 % lies between the measured points.
   */
  const val MIN_COMPACT_TRIGGER_PERCENT = 70
  const val MAX_COMPACT_TRIGGER_PERCENT = 95
  const val MIN_COMPACT_TARGET_PERCENT = 20
  const val MAX_COMPACT_TARGET_PERCENT = 80
  const val MIN_COMPACT_KEEP_RECENT = 2
  const val MAX_COMPACT_KEEP_RECENT = 50
  const val DEFAULT_TOOL_SEARCH_THRESHOLD = 20
  const val MIN_TOOL_SEARCH_THRESHOLD = 5
  const val MAX_TOOL_SEARCH_THRESHOLD = 200

  private const val KEY_HOOKS_ENABLED = "vibe.agent.hooks.enabled"
  private const val KEY_AUDIT_ENABLED = "vibe.agent.audit.enabled"
  private const val KEY_AUDIT_ROTATION_MB = "vibe.agent.audit.rotationMB"
  private const val KEY_VERIFY_MODE = "vibe.agent.verifyGate.mode"
  private const val KEY_VERIFY_COMMAND = "vibe.agent.verifyGate.command"
  private const val KEY_VERIFY_MAX_ATTEMPTS = "vibe.agent.verifyGate.maxAttempts"
  private const val KEY_VERIFY_TIMEOUT_MS = "vibe.agent.verifyGate.timeoutMs"
  private const val KEY_CHECKS_MODE = "vibe.agent.turnChecks.mode"
  private const val KEY_CHECKS_MAX_ATTEMPTS = "vibe.agent.turnChecks.maxAttempts"
  private const val KEY_CHECKS_MAX_FILES = "vibe.agent.turnChecks.maxFiles"
  private const val KEY_CHECKS_MAX_FILE_KB = "vibe.agent.turnChecks.maxFileKb"
  private const val KEY_TERMINAL_ENABLED = "vibe.agent.terminal.enabled"
  private const val KEY_BG_TTL_MIN = "vibe.agent.bg.ttlMinutes"
  private const val KEY_BG_POLL_SEC = "vibe.agent.bg.pollSeconds"
  private const val KEY_HANDSHAKE_TIMEOUT_SEC = "vibe.agent.handshakeTimeoutSec"
  private const val KEY_PERMISSION_MODE = "vibe.agent.permissionMode"
  private const val KEY_DIRECT_TOOLS_ENABLED = "vibe.agent.directTools.enabled"
  // A new key, not the old one: the old value was a stop, and a person who set it meant something else
  private const val KEY_DIRECT_TOOL_CHECKPOINT_ROUNDS = "vibe.agent.directTools.checkpointRounds"
  private const val KEY_COMPACT_TRIGGER_PERCENT = "vibe.agent.compaction.triggerPercent"
  private const val KEY_COMPACT_TARGET_PERCENT = "vibe.agent.compaction.targetPercent"
  private const val KEY_COMPACT_KEEP_RECENT = "vibe.agent.compaction.keepRecent"
  private const val KEY_TOOL_SEARCH_THRESHOLD = "vibe.agent.directTools.searchThreshold"
  private const val KEY_WATCH_SCENE_THRESHOLD = "vibe.agent.watch.sceneThreshold"
  private const val KEY_WATCH_MAX_FRAMES = "vibe.agent.watch.maxFrames"
  private const val KEY_WATCH_FRAME_HEIGHT = "vibe.agent.watch.frameHeight"
  private const val KEY_SILENCE_MINUTES = "vibe.agent.silenceMinutes"
  private const val KEY_FIRST_TOKEN_SECONDS = "vibe.agent.firstTokenSeconds"
  private const val KEY_ROLE_BUDGET = "vibe.agent.roleBudgetTokens"
  private const val KEY_COUNCIL = "vibe.agent.councilAdvisers"
  private const val KEY_CONTEXT_FILTER = "vibe.agent.contextFilterMode"
  private const val KEY_LLM_PROXY = "vibe.agent.llmProxyUrl"
  private const val KEY_PROXY_DIRECT = "vibe.agent.proxyDirect"
  private const val KEY_DIGEST_TIME = "vibe.agent.digestTime"
  private const val KEY_DOCS_FOLDER = "vibe.agent.docsFolder"
  private const val KEY_EMBEDDING_MODEL = "vibe.agent.embeddingModel"
  private const val KEY_MINIMALISM = "vibe.agent.minimalismMode"
  private const val KEY_TERSE = "vibe.agent.terseMode"
  private const val KEY_METRIC_PATTERN = "vibe.agent.metricPattern"
  private const val KEY_OFFLINE = "vibe.agent.offline"
  private const val KEY_REASONING = "vibe.agent.reasoningLevel"
  private const val KEY_TELEGRAM_ENABLED = "vibe.agent.telegramEnabled"
  private const val KEY_TELEGRAM_CHATS = "vibe.agent.telegramChats"
  private const val KEY_TELEGRAM_PROJECT = "vibe.agent.telegramProject"
  private const val KEY_TELEGRAM_PROXY = "vibe.agent.telegramProxy"
  private const val KEY_TELEGRAM_VOICE_LANG = "vibe.agent.telegramVoiceLanguage"
  private const val KEY_TELEGRAM_VOICE_CLEANUP = "vibe.agent.telegramVoiceCleanup"
  private const val KEY_METRIC_DIRECTION = "vibe.agent.metricDirection"
  private const val KEY_FAILOVER = "vibe.agent.failoverChain"
  private const val KEY_ESCALATE_TO = "vibe.agent.escalateTo"
  private const val KEY_WAVE_WORKTREES = "vibe.agent.waveWorktrees"
  private const val KEY_AUTOPILOT = "vibe.agent.autopilot.enabled"
  private const val KEY_AUTOPILOT_MAX_TURNS = "vibe.agent.autopilot.maxTurns"
  private const val KEY_AUTOPILOT_CHECKPOINT = "vibe.agent.autopilot.checkpointEvery"
  private const val KEY_AUTOPILOT_MAX_TOKENS = "vibe.agent.autopilot.maxTokens"

  /** Off by default: a ceiling nobody set must not become a wall in the middle of real work. */
  const val DEFAULT_ROLE_BUDGET_TOKENS = 0
  const val MAX_ROLE_BUDGET_TOKENS = 100_000_000

  /**
   * Autopilot: off by default, and bounded when on.
   *
   * A default-on autopilot would spend somebody's money on the first day they installed the IDE,
   * and the limit exists so that «продолжай» automated cannot become «продолжай» forever.
   */
  const val DEFAULT_AUTOPILOT_MAX_TURNS = 10
  const val MAX_AUTOPILOT_TURNS = 100
  const val DEFAULT_AUTOPILOT_CHECKPOINT = 3

  /** Base language of the product; the person can clear it to let the transcriber decide. */
  const val DEFAULT_VOICE_LANGUAGE = "ru"

  /** Tokens one unattended stretch may spend; 0 turns the ceiling off. Turns are not money. */
  const val DEFAULT_AUTOPILOT_MAX_TOKENS = 200_000
  const val MAX_AUTOPILOT_MAX_TOKENS = 100_000_000

  /** Minutes of total silence before the turn is called hung; 0 turns the switch off. */
  const val DEFAULT_SILENCE_MINUTES = 5
  const val MAX_SILENCE_MINUTES = 120

  /** Seconds a model may think before its first fragment; the floor below which the first-token wait never drops. */
  const val DEFAULT_FIRST_TOKEN_SECONDS = 30
  const val MIN_FIRST_TOKEN_SECONDS = 30
  const val MAX_FIRST_TOKEN_SECONDS = 300
  private const val KEY_WATCH_SUB_LANGS = "vibe.agent.watch.subtitleLanguages"
  private const val KEY_DESIGN_MODE = "vibe.agent.design.mode"
  private const val KEY_DESIGN_MAX_ATTEMPTS = "vibe.agent.design.maxAttempts"
  private const val KEY_SLOP_MODE = "vibe.agent.slop.mode"
  private const val KEY_SLOP_MAX_ATTEMPTS = "vibe.agent.slop.maxAttempts"
  private const val KEY_SLOP_RULE_BUDGET_SEC = "vibe.agent.slop.ruleBudgetSec"
  private const val KEY_FIM_ENABLED = "vibe.agent.fim.enabled"
  private const val KEY_FIM_DEBOUNCE_MS = "vibe.agent.fim.debounceMs"
  private const val KEY_FIM_CACHE_SIZE = "vibe.agent.fim.cacheSize"
  private const val KEY_SEED_AUTO_UPDATE = "vibe.agent.seed.autoUpdate"
  private const val KEY_RUN_LEDGER_ENABLED = "vibe.agent.runs.enabled"
  private const val KEY_RUN_LEDGER_MAX = "vibe.agent.runs.maxRecords"
  private const val KEY_RUN_LEDGER_DAYS = "vibe.agent.runs.retentionDays"
  private const val KEY_MASK_SECRETS = "vibe.agent.context.maskSecrets"
  private const val KEY_WARN_FOREIGN = "vibe.agent.context.warnForeignProject"
  private const val KEY_KNOWN_PROJECTS = "vibe.agent.context.knownProjects"
  private const val KEY_HTTP_API_ENABLED = "vibe.agent.httpApi.enabled"
  private const val KEY_HTTP_API_PORT = "vibe.agent.httpApi.port"
  private const val KEY_MCP_ALLOW_WRITE = "vibe.agent.mcp.allowWrite"
  private const val KEY_MCP_ALLOW_EXECUTE = "vibe.agent.mcp.allowExecute"

  private val props get() = PropertiesComponent.getInstance()

  var hooksEnabled: Boolean
    get() = props.getBoolean(KEY_HOOKS_ENABLED, DEFAULT_HOOKS_ENABLED)
    set(value) = props.setValue(KEY_HOOKS_ENABLED, value, DEFAULT_HOOKS_ENABLED)

  var auditEnabled: Boolean
    get() = props.getBoolean(KEY_AUDIT_ENABLED, DEFAULT_AUDIT_ENABLED)
    set(value) = props.setValue(KEY_AUDIT_ENABLED, value, DEFAULT_AUDIT_ENABLED)

  var auditRotationMb: Int
    get() = props.getInt(KEY_AUDIT_ROTATION_MB, DEFAULT_AUDIT_ROTATION_MB).coerceIn(MIN_AUDIT_ROTATION_MB, MAX_AUDIT_ROTATION_MB)
    set(value) = props.setValue(KEY_AUDIT_ROTATION_MB, value.coerceIn(MIN_AUDIT_ROTATION_MB, MAX_AUDIT_ROTATION_MB), DEFAULT_AUDIT_ROTATION_MB)

  val auditRotationBytes: Long get() = auditRotationMb.toLong() * 1024L * 1024L

  var verifyMode: String
    get() = props.getValue(KEY_VERIFY_MODE, DEFAULT_VERIFY_MODE).let { if (it in VERIFY_MODES) it else DEFAULT_VERIFY_MODE }
    set(value) = props.setValue(KEY_VERIFY_MODE, if (value in VERIFY_MODES) value else DEFAULT_VERIFY_MODE, DEFAULT_VERIFY_MODE)

  var verifyCommand: String
    get() = props.getValue(KEY_VERIFY_COMMAND, DEFAULT_VERIFY_COMMAND)
    set(value) = props.setValue(KEY_VERIFY_COMMAND, value.trim(), DEFAULT_VERIFY_COMMAND)

  var verifyMaxAttempts: Int
    get() = props.getInt(KEY_VERIFY_MAX_ATTEMPTS, DEFAULT_VERIFY_MAX_ATTEMPTS).coerceIn(MIN_VERIFY_MAX_ATTEMPTS, MAX_VERIFY_MAX_ATTEMPTS)
    set(value) = props.setValue(KEY_VERIFY_MAX_ATTEMPTS, value.coerceIn(MIN_VERIFY_MAX_ATTEMPTS, MAX_VERIFY_MAX_ATTEMPTS), DEFAULT_VERIFY_MAX_ATTEMPTS)

  var verifyTimeoutMs: Int
    get() = props.getInt(KEY_VERIFY_TIMEOUT_MS, DEFAULT_VERIFY_TIMEOUT_MS).coerceIn(MIN_VERIFY_TIMEOUT_MS, MAX_VERIFY_TIMEOUT_MS)
    set(value) = props.setValue(KEY_VERIFY_TIMEOUT_MS, value.coerceIn(MIN_VERIFY_TIMEOUT_MS, MAX_VERIFY_TIMEOUT_MS), DEFAULT_VERIFY_TIMEOUT_MS)

  var checksMode: String
    get() = props.getValue(KEY_CHECKS_MODE, DEFAULT_CHECKS_MODE).let { if (it in CHECKS_MODES) it else DEFAULT_CHECKS_MODE }
    set(value) = props.setValue(KEY_CHECKS_MODE, if (value in CHECKS_MODES) value else DEFAULT_CHECKS_MODE, DEFAULT_CHECKS_MODE)

  var checksMaxAttempts: Int
    get() = props.getInt(KEY_CHECKS_MAX_ATTEMPTS, DEFAULT_CHECKS_MAX_ATTEMPTS).coerceIn(MIN_CHECKS_MAX_ATTEMPTS, MAX_CHECKS_MAX_ATTEMPTS)
    set(value) = props.setValue(KEY_CHECKS_MAX_ATTEMPTS, value.coerceIn(MIN_CHECKS_MAX_ATTEMPTS, MAX_CHECKS_MAX_ATTEMPTS), DEFAULT_CHECKS_MAX_ATTEMPTS)

  var checksMaxFiles: Int
    get() = props.getInt(KEY_CHECKS_MAX_FILES, DEFAULT_CHECKS_MAX_FILES).coerceIn(MIN_CHECKS_MAX_FILES, MAX_CHECKS_MAX_FILES)
    set(value) = props.setValue(KEY_CHECKS_MAX_FILES, value.coerceIn(MIN_CHECKS_MAX_FILES, MAX_CHECKS_MAX_FILES), DEFAULT_CHECKS_MAX_FILES)

  var checksMaxFileKb: Int
    get() = props.getInt(KEY_CHECKS_MAX_FILE_KB, DEFAULT_CHECKS_MAX_FILE_KB).coerceIn(MIN_CHECKS_MAX_FILE_KB, MAX_CHECKS_MAX_FILE_KB)
    set(value) = props.setValue(KEY_CHECKS_MAX_FILE_KB, value.coerceIn(MIN_CHECKS_MAX_FILE_KB, MAX_CHECKS_MAX_FILE_KB), DEFAULT_CHECKS_MAX_FILE_KB)

  val checksMaxFileBytes: Long get() = checksMaxFileKb.toLong() * 1024L

  /**
   * Lifetime of a background command in minutes, and how often it reports; 0 in the first turns the
   * deadline off.
   *
   * A hardcoded half-hour was right for a check and wrong for a nightly build — and the rule of the
   * project is that anything a person would want to change lives in the settings, not in a constant.
   */
  var backgroundTtlMinutes: Int
    get() = props.getInt(KEY_BG_TTL_MIN, DEFAULT_BG_TTL_MINUTES).coerceIn(0, MAX_BG_TTL_MINUTES)
    set(value) = props.setValue(KEY_BG_TTL_MIN, value.coerceIn(0, MAX_BG_TTL_MINUTES), DEFAULT_BG_TTL_MINUTES)

  var backgroundPollSeconds: Int
    get() = props.getInt(KEY_BG_POLL_SEC, DEFAULT_BG_POLL_SECONDS).coerceIn(0, MAX_BG_POLL_SECONDS)
    set(value) = props.setValue(KEY_BG_POLL_SEC, value.coerceIn(0, MAX_BG_POLL_SECONDS), DEFAULT_BG_POLL_SECONDS)

  /** The two numbers as the pure checker wants them. */
  fun backgroundLimits(): com.vibe.agent.background.TaskLimits.Limits =
    com.vibe.agent.background.TaskLimits.Limits(
      ttlMs = backgroundTtlMinutes * 60_000L,
      pollIntervalMs = backgroundPollSeconds * 1000L,
    )

  var terminalEnabled: Boolean
    get() = props.getBoolean(KEY_TERMINAL_ENABLED, DEFAULT_TERMINAL_ENABLED)
    set(value) = props.setValue(KEY_TERMINAL_ENABLED, value, DEFAULT_TERMINAL_ENABLED)

  var handshakeTimeoutSec: Int
    get() = props.getInt(KEY_HANDSHAKE_TIMEOUT_SEC, DEFAULT_HANDSHAKE_TIMEOUT_SEC).coerceIn(MIN_HANDSHAKE_TIMEOUT_SEC, MAX_HANDSHAKE_TIMEOUT_SEC)
    set(value) = props.setValue(KEY_HANDSHAKE_TIMEOUT_SEC, value.coerceIn(MIN_HANDSHAKE_TIMEOUT_SEC, MAX_HANDSHAKE_TIMEOUT_SEC), DEFAULT_HANDSHAKE_TIMEOUT_SEC)

  /** The direct model chat offers the shared memory server's tools to the model. */
  var directToolsEnabled: Boolean
    get() = props.getBoolean(KEY_DIRECT_TOOLS_ENABLED, DEFAULT_DIRECT_TOOLS_ENABLED)
    set(value) = props.setValue(KEY_DIRECT_TOOLS_ENABLED, value, DEFAULT_DIRECT_TOOLS_ENABLED)

  /**
   * Насколько агенту разрешено действовать без вопроса (`auto`, `edits`, `manual`, `plan`).
   *
   * Умолчание — автопилот: решение владельца 18.09.2026, так же у VibeIDE и у Claude Code. Вопрос
   * на каждую правку человек перестаёт читать на третьем диалоге, и разрешение становится ритуалом.
   */
  var permissionMode: String
    get() = props.getValue(KEY_PERMISSION_MODE, com.vibe.agent.mcp.PermissionMode.DEFAULT.id)
    set(value) = props.setValue(KEY_PERMISSION_MODE, value, com.vibe.agent.mcp.PermissionMode.DEFAULT.id)

  /**
   * Every this many working tool rounds a direct-chat turn reaches a checkpoint ([com.vibe.agent.providers.ToolLoopCheckpoint])
   * The person is asked whether to go on; the autopilot goes on by itself within [autopilotMaxTokens]
   */
  var directToolCheckpointRounds: Int
    get() = props.getInt(KEY_DIRECT_TOOL_CHECKPOINT_ROUNDS, DEFAULT_DIRECT_TOOL_CHECKPOINT_ROUNDS)
      .coerceIn(MIN_DIRECT_TOOL_CHECKPOINT_ROUNDS, MAX_DIRECT_TOOL_CHECKPOINT_ROUNDS)
    set(value) = props.setValue(KEY_DIRECT_TOOL_CHECKPOINT_ROUNDS,
                                value.coerceIn(MIN_DIRECT_TOOL_CHECKPOINT_ROUNDS, MAX_DIRECT_TOOL_CHECKPOINT_ROUNDS),
                                DEFAULT_DIRECT_TOOL_CHECKPOINT_ROUNDS)

  /** Direct chat folds its history when the window is this full, percent. */
  var compactTriggerPercent: Int
    get() = props.getInt(KEY_COMPACT_TRIGGER_PERCENT, com.vibe.agent.context.HistoryCompaction.TRIGGER_PERCENT).coerceIn(MIN_COMPACT_TRIGGER_PERCENT, MAX_COMPACT_TRIGGER_PERCENT)
    set(value) = props.setValue(KEY_COMPACT_TRIGGER_PERCENT, value.coerceIn(MIN_COMPACT_TRIGGER_PERCENT, MAX_COMPACT_TRIGGER_PERCENT), com.vibe.agent.context.HistoryCompaction.TRIGGER_PERCENT)

  /** ...down to this share of the window, percent. */
  var compactTargetPercent: Int
    get() = props.getInt(KEY_COMPACT_TARGET_PERCENT, com.vibe.agent.context.HistoryCompaction.TARGET_PERCENT).coerceIn(MIN_COMPACT_TARGET_PERCENT, MAX_COMPACT_TARGET_PERCENT)
    set(value) = props.setValue(KEY_COMPACT_TARGET_PERCENT, value.coerceIn(MIN_COMPACT_TARGET_PERCENT, MAX_COMPACT_TARGET_PERCENT), com.vibe.agent.context.HistoryCompaction.TARGET_PERCENT)

  /** ...never touching this many of the latest messages. */
  var compactKeepRecent: Int
    get() = props.getInt(KEY_COMPACT_KEEP_RECENT, com.vibe.agent.context.HistoryCompaction.KEEP_RECENT).coerceIn(MIN_COMPACT_KEEP_RECENT, MAX_COMPACT_KEEP_RECENT)
    set(value) = props.setValue(KEY_COMPACT_KEEP_RECENT, value.coerceIn(MIN_COMPACT_KEEP_RECENT, MAX_COMPACT_KEEP_RECENT), com.vibe.agent.context.HistoryCompaction.KEEP_RECENT)

  /** Past this many tools the direct chat offers a tool search instead of every schema. */
  var toolSearchThreshold: Int
    get() = props.getInt(KEY_TOOL_SEARCH_THRESHOLD, DEFAULT_TOOL_SEARCH_THRESHOLD).coerceIn(MIN_TOOL_SEARCH_THRESHOLD, MAX_TOOL_SEARCH_THRESHOLD)
    set(value) = props.setValue(KEY_TOOL_SEARCH_THRESHOLD, value.coerceIn(MIN_TOOL_SEARCH_THRESHOLD, MAX_TOOL_SEARCH_THRESHOLD), DEFAULT_TOOL_SEARCH_THRESHOLD)

  var httpApiEnabled: Boolean
    get() = props.getBoolean(KEY_HTTP_API_ENABLED, DEFAULT_HTTP_API_ENABLED)
    set(value) = props.setValue(KEY_HTTP_API_ENABLED, value, DEFAULT_HTTP_API_ENABLED)

  var httpApiPort: Int
    get() = props.getInt(KEY_HTTP_API_PORT, DEFAULT_HTTP_API_PORT).coerceIn(MIN_HTTP_API_PORT, MAX_HTTP_API_PORT)
    set(value) = props.setValue(KEY_HTTP_API_PORT, value.coerceIn(MIN_HTTP_API_PORT, MAX_HTTP_API_PORT), DEFAULT_HTTP_API_PORT)

  var mcpAllowWrite: Boolean
    get() = props.getBoolean(KEY_MCP_ALLOW_WRITE, DEFAULT_MCP_ALLOW_WRITE)
    set(value) = props.setValue(KEY_MCP_ALLOW_WRITE, value, DEFAULT_MCP_ALLOW_WRITE)

  var mcpAllowExecute: Boolean
    get() = props.getBoolean(KEY_MCP_ALLOW_EXECUTE, DEFAULT_MCP_ALLOW_EXECUTE)
    set(value) = props.setValue(KEY_MCP_ALLOW_EXECUTE, value, DEFAULT_MCP_ALLOW_EXECUTE)

  var maskSecretsInContext: Boolean
    get() = props.getBoolean(KEY_MASK_SECRETS, DEFAULT_MASK_SECRETS_IN_CONTEXT)
    set(value) = props.setValue(KEY_MASK_SECRETS, value, DEFAULT_MASK_SECRETS_IN_CONTEXT)

  var warnForeignProject: Boolean
    get() = props.getBoolean(KEY_WARN_FOREIGN, DEFAULT_WARN_FOREIGN_PROJECT)
    set(value) = props.setValue(KEY_WARN_FOREIGN, value, DEFAULT_WARN_FOREIGN_PROJECT)

  /**
   * Projects the user has already worked in. Not a security boundary — a memory: the warning about
   * a repository seen for the first time must appear once, not on every launch.
   */
  var knownProjects: Set<String>
    get() = props.getValue(KEY_KNOWN_PROJECTS).orEmpty().split('\n').filter { it.isNotBlank() }.toSet()
    set(value) = props.setValue(KEY_KNOWN_PROJECTS, value.joinToString("\n"))

  /**
   * Refresh untouched older revisions of the `.vibe` set on project open.
   *
   * Off means the seeder only reports them and a notification offers an update action — for a person who
   * keeps `.vibe` under version control and wants every change to pass through a commit
   */
  var seedAutoUpdate: Boolean
    get() = props.getBoolean(KEY_SEED_AUTO_UPDATE, DEFAULT_SEED_AUTO_UPDATE)
    set(value) = props.setValue(KEY_SEED_AUTO_UPDATE, value, DEFAULT_SEED_AUTO_UPDATE)

  var runLedgerEnabled: Boolean
    get() = props.getBoolean(KEY_RUN_LEDGER_ENABLED, DEFAULT_RUN_LEDGER_ENABLED)
    set(value) = props.setValue(KEY_RUN_LEDGER_ENABLED, value, DEFAULT_RUN_LEDGER_ENABLED)

  var runLedgerMaxRecords: Int
    get() = props.getInt(KEY_RUN_LEDGER_MAX, DEFAULT_RUN_LEDGER_MAX_RECORDS)
      .coerceIn(MIN_RUN_LEDGER_MAX_RECORDS, MAX_RUN_LEDGER_MAX_RECORDS)
    set(value) = props.setValue(KEY_RUN_LEDGER_MAX, value.coerceIn(MIN_RUN_LEDGER_MAX_RECORDS, MAX_RUN_LEDGER_MAX_RECORDS), DEFAULT_RUN_LEDGER_MAX_RECORDS)

  var runLedgerRetentionDays: Int
    get() = props.getInt(KEY_RUN_LEDGER_DAYS, DEFAULT_RUN_LEDGER_RETENTION_DAYS)
      .coerceIn(MIN_RUN_LEDGER_RETENTION_DAYS, MAX_RUN_LEDGER_RETENTION_DAYS)
    set(value) = props.setValue(KEY_RUN_LEDGER_DAYS, value.coerceIn(MIN_RUN_LEDGER_RETENTION_DAYS, MAX_RUN_LEDGER_RETENTION_DAYS), DEFAULT_RUN_LEDGER_RETENTION_DAYS)

  var fimEnabled: Boolean
    get() = props.getBoolean(KEY_FIM_ENABLED, DEFAULT_FIM_ENABLED)
    set(value) = props.setValue(KEY_FIM_ENABLED, value, DEFAULT_FIM_ENABLED)

  var fimDebounceMs: Int
    get() = props.getInt(KEY_FIM_DEBOUNCE_MS, DEFAULT_FIM_DEBOUNCE_MS).coerceIn(MIN_FIM_DEBOUNCE_MS, MAX_FIM_DEBOUNCE_MS)
    set(value) = props.setValue(KEY_FIM_DEBOUNCE_MS, value.coerceIn(MIN_FIM_DEBOUNCE_MS, MAX_FIM_DEBOUNCE_MS), DEFAULT_FIM_DEBOUNCE_MS)

  var fimCacheSize: Int
    get() = props.getInt(KEY_FIM_CACHE_SIZE, DEFAULT_FIM_CACHE_SIZE).coerceIn(MIN_FIM_CACHE_SIZE, MAX_FIM_CACHE_SIZE)
    set(value) = props.setValue(KEY_FIM_CACHE_SIZE, value.coerceIn(MIN_FIM_CACHE_SIZE, MAX_FIM_CACHE_SIZE), DEFAULT_FIM_CACHE_SIZE)

  var designMode: String
    get() = props.getValue(KEY_DESIGN_MODE, DEFAULT_DESIGN_MODE).let { if (it in DESIGN_MODES) it else DEFAULT_DESIGN_MODE }
    set(value) = props.setValue(KEY_DESIGN_MODE, if (value in DESIGN_MODES) value else DEFAULT_DESIGN_MODE, DEFAULT_DESIGN_MODE)

  var designMaxAttempts: Int
    get() = props.getInt(KEY_DESIGN_MAX_ATTEMPTS, DEFAULT_DESIGN_MAX_ATTEMPTS).coerceIn(MIN_DESIGN_MAX_ATTEMPTS, MAX_DESIGN_MAX_ATTEMPTS)
    set(value) = props.setValue(KEY_DESIGN_MAX_ATTEMPTS, value.coerceIn(MIN_DESIGN_MAX_ATTEMPTS, MAX_DESIGN_MAX_ATTEMPTS), DEFAULT_DESIGN_MAX_ATTEMPTS)

  var slopMode: String
    get() = props.getValue(KEY_SLOP_MODE, DEFAULT_SLOP_MODE).let { if (it in SLOP_MODES) it else DEFAULT_SLOP_MODE }
    set(value) = props.setValue(KEY_SLOP_MODE, if (value in SLOP_MODES) value else DEFAULT_SLOP_MODE, DEFAULT_SLOP_MODE)

  var slopMaxAttempts: Int
    get() = props.getInt(KEY_SLOP_MAX_ATTEMPTS, DEFAULT_SLOP_MAX_ATTEMPTS).coerceIn(MIN_SLOP_MAX_ATTEMPTS, MAX_SLOP_MAX_ATTEMPTS)
    set(value) = props.setValue(KEY_SLOP_MAX_ATTEMPTS, value.coerceIn(MIN_SLOP_MAX_ATTEMPTS, MAX_SLOP_MAX_ATTEMPTS), DEFAULT_SLOP_MAX_ATTEMPTS)

  var slopRuleBudgetSec: Int
    get() = props.getInt(KEY_SLOP_RULE_BUDGET_SEC, DEFAULT_SLOP_RULE_BUDGET_SEC)
      .coerceIn(MIN_SLOP_RULE_BUDGET_SEC, MAX_SLOP_RULE_BUDGET_SEC)
    set(value) = props.setValue(KEY_SLOP_RULE_BUDGET_SEC, value.coerceIn(MIN_SLOP_RULE_BUDGET_SEC, MAX_SLOP_RULE_BUDGET_SEC),
                                DEFAULT_SLOP_RULE_BUDGET_SEC)

  /** A fresh budget for one round of text-slop checks, from the setting above */
  fun slopBudget(isCancelled: () -> Boolean = { false }): com.vibe.agent.slop.SlopBudget =
    com.vibe.agent.slop.SlopBudget(slopRuleBudgetSec * 1000L, isCancelled)

  var watchSceneThreshold: Double
    get() = props.getValue(KEY_WATCH_SCENE_THRESHOLD)?.toDoubleOrNull()?.coerceIn(0.05, 0.9) ?: DEFAULT_WATCH_SCENE_THRESHOLD
    set(value) = props.setValue(KEY_WATCH_SCENE_THRESHOLD, value.coerceIn(0.05, 0.9).toString())

  /**
   * How long a turn may show no sign of life at all before it is ended.
   *
   * Doubled internally: at the limit the chat says so, at twice the limit it stops. Saying and
   * stopping at the same moment would remove the one chance to say «подожди, оно думает».
   */
  /** Tokens one pipeline role may spend per rolling day; 0 turns the budget off. */
  /** `провайдер/модель` через запятую; пусто — совет выключен и честно об этом говорит. */
  /** auto | raw | aggregate | off — как чистится вывод инструментов до попадания в контекст. */
  /** Прокси только для запросов к моделям; пусто — прямое соединение. */
  /** `ЧЧ:ММ` по местному времени; пусто — сводка выключена. */
  /** Папка документации проекта для панели «Документы». */
  /** `провайдер/модель` для эмбеддингов; пусто — поиск по смыслу выключен. */
  /** off | light | full | ultra — сколько кода агенту позволено добавить ради результата. */
  /** Регэксп с одной группой — чем измеряется результат в выводе команды. */
  /**
   * Офлайн-режим: наружу не уходит ничего, включая эмбеддинги и пробы провайдеров.
   *
   * Это не «экономия трафика», а обещание: бывают проекты, где содержимое файлов не может покинуть
   * машину, и такое обещание должно исполняться механизмом, а не памятью человека.
   */
  /** off | low | medium | high — глубина рассуждений, переведённая на диалект каждого провайдера. */
  var reasoningLevel: String
    get() = props.getValue(KEY_REASONING, "off")
    set(value) = props.setValue(KEY_REASONING, value.trim().lowercase(), "off")

  var offline: Boolean
    get() = props.getBoolean(KEY_OFFLINE, false)
    set(value) = props.setValue(KEY_OFFLINE, value, false)

  var telegramEnabled: Boolean
    get() = props.getBoolean(KEY_TELEGRAM_ENABLED, false)
    set(value) = props.setValue(KEY_TELEGRAM_ENABLED, value, false)

  /** Chat ids the owner approved on the desktop; an unapproved chat can do nothing. */
  var telegramChats: String
    get() = props.getValue(KEY_TELEGRAM_CHATS, "")
    set(value) = props.setValue(KEY_TELEGRAM_CHATS, value.trim(), "")

  var telegramProject: String
    get() = props.getValue(KEY_TELEGRAM_PROJECT, "")
    set(value) = props.setValue(KEY_TELEGRAM_PROJECT, value.trim(), "")

  /** Отдельный прокси: Telegram и провайдеры моделей блокируются в разных местах. */
  var telegramProxy: String
    get() = props.getValue(KEY_TELEGRAM_PROXY, "")
    set(value) = props.setValue(KEY_TELEGRAM_PROXY, value.trim(), "")

  var metricPattern: String
    get() = props.getValue(KEY_METRIC_PATTERN, "")
    set(value) = props.setValue(KEY_METRIC_PATTERN, value.trim(), "")

  /** lower | higher — что считается улучшением; решается ДО работы, а не после. */
  var metricDirection: String
    get() = props.getValue(KEY_METRIC_DIRECTION, "lower")
    set(value) = props.setValue(KEY_METRIC_DIRECTION, value.trim().lowercase(), "lower")

  var minimalismMode: String
    get() = props.getValue(KEY_MINIMALISM, "off")
    set(value) = props.setValue(KEY_MINIMALISM, value.trim().lowercase(), "off")

  /** Terse replies ([com.vibe.agent.terse.TerseReplies]): off, lite, full, ultra; on by default at `full` */
  var terseMode: String
    get() = props.getValue(KEY_TERSE, com.vibe.agent.terse.TerseReplies.Level.DEFAULT.id)
    set(value) = props.setValue(KEY_TERSE, value.trim().lowercase(), com.vibe.agent.terse.TerseReplies.Level.DEFAULT.id)

  var embeddingModel: String
    get() = props.getValue(KEY_EMBEDDING_MODEL, "")
    set(value) = props.setValue(KEY_EMBEDDING_MODEL, value.trim(), "")

  var docsFolder: String
    get() = props.getValue(KEY_DOCS_FOLDER, "docs").ifBlank { "docs" }
    set(value) = props.setValue(KEY_DOCS_FOLDER, value.trim(), "docs")

  var digestTime: String
    get() = props.getValue(KEY_DIGEST_TIME, "")
    set(value) = props.setValue(KEY_DIGEST_TIME, value.trim(), "")

  var llmProxyUrl: String
    get() = props.getValue(KEY_LLM_PROXY, "")
    set(value) = props.setValue(KEY_LLM_PROXY, value.trim(), "")

  /** Providers and agents that go straight out, past every proxy ([com.vibe.agent.resilience.ProxyTargets]) */
  var proxyDirect: Set<String>
    get() = com.vibe.agent.resilience.ProxyTargets.parse(props.getValue(KEY_PROXY_DIRECT))
    set(value) = props.setValue(KEY_PROXY_DIRECT, com.vibe.agent.resilience.ProxyTargets.serialize(value), "")

  fun goesDirect(target: String): Boolean = target in proxyDirect

  /** `провайдер/модель` через запятую: куда уходить, когда выбранная цель не отвечает. */
  var failoverChain: String
    get() = props.getValue(KEY_FAILOVER, "")
    set(value) = props.setValue(KEY_FAILOVER, value.trim(), "")

  /**
   * `provider/model` a direct-chat turn moves to when its model fails by an objective sign; empty — no escalation
   * Failover answers «the model is not there», this answers «the model did not manage»
   */
  var escalateTo: String
    get() = props.getValue(KEY_ESCALATE_TO, "")
    set(value) = props.setValue(KEY_ESCALATE_TO, value.trim(), "")

  /**
   * Writing steps of a pipeline wave run each in a git worktree of their own ([com.vibe.agent.pipelines.StepWorktrees])
   * Off by default, as in VibeIDE: a tree costs a checkout, and starts without the project's installed dependencies
   */
  var waveWorktrees: Boolean
    get() = props.getBoolean(KEY_WAVE_WORKTREES, false)
    set(value) = props.setValue(KEY_WAVE_WORKTREES, value, false)

  var contextFilterMode: String
    get() = props.getValue(KEY_CONTEXT_FILTER, "auto")
    set(value) = props.setValue(KEY_CONTEXT_FILTER, value.trim().lowercase(), "auto")

  var councilAdvisers: String
    get() = props.getValue(KEY_COUNCIL, "")
    set(value) = props.setValue(KEY_COUNCIL, value.trim(), "")

  var roleBudgetTokens: Int
    get() = props.getInt(KEY_ROLE_BUDGET, DEFAULT_ROLE_BUDGET_TOKENS).coerceIn(0, MAX_ROLE_BUDGET_TOKENS)
    set(value) = props.setValue(KEY_ROLE_BUDGET, value.coerceIn(0, MAX_ROLE_BUDGET_TOKENS), DEFAULT_ROLE_BUDGET_TOKENS)

  var autopilotEnabled: Boolean
    get() = props.getBoolean(KEY_AUTOPILOT, false)
    set(value) = props.setValue(KEY_AUTOPILOT, value, false)

  var autopilotMaxTurns: Int
    get() = props.getInt(KEY_AUTOPILOT_MAX_TURNS, DEFAULT_AUTOPILOT_MAX_TURNS).coerceIn(0, MAX_AUTOPILOT_TURNS)
    set(value) = props.setValue(KEY_AUTOPILOT_MAX_TURNS, value.coerceIn(0, MAX_AUTOPILOT_TURNS), DEFAULT_AUTOPILOT_MAX_TURNS)

  var autopilotCheckpointEvery: Int
    get() = props.getInt(KEY_AUTOPILOT_CHECKPOINT, DEFAULT_AUTOPILOT_CHECKPOINT).coerceIn(0, MAX_AUTOPILOT_TURNS)
    set(value) = props.setValue(KEY_AUTOPILOT_CHECKPOINT, value.coerceIn(0, MAX_AUTOPILOT_TURNS), DEFAULT_AUTOPILOT_CHECKPOINT)

  var autopilotMaxTokens: Int
    get() = props.getInt(KEY_AUTOPILOT_MAX_TOKENS, DEFAULT_AUTOPILOT_MAX_TOKENS).coerceIn(0, MAX_AUTOPILOT_MAX_TOKENS)
    set(value) = props.setValue(KEY_AUTOPILOT_MAX_TOKENS, value.coerceIn(0, MAX_AUTOPILOT_MAX_TOKENS), DEFAULT_AUTOPILOT_MAX_TOKENS)

  /**
   * Language hint for voice notes; empty means «пусть определяет сам».
   *
   * Worth setting: a short note decoded as the wrong language is the classic failure, and the hint
   * also saves the detection pass.
   */
  var telegramVoiceLanguage: String
    get() = props.getValue(KEY_TELEGRAM_VOICE_LANG, DEFAULT_VOICE_LANGUAGE)
    set(value) = props.setValue(KEY_TELEGRAM_VOICE_LANG, value.trim(), DEFAULT_VOICE_LANGUAGE)

  private const val KEY_VOICE_MODEL = "vibe.agent.voiceModelPath"

  /**
   * A whisper.cpp model file (ggml `.bin`) for voice notes; empty — the model found on the machine
   * ([com.vibe.agent.voice.WhisperModels]), which is used and shown and never written here. With it and
   * `whisper-server` on the machine a dictation is transcribed while it is recorded (decision №84);
   * with it and `whisper-cli` — after «стоп». Models are not bundled: size and quality are the
   * person's choice.
   */
  var voiceModelPath: String
    get() = props.getValue(KEY_VOICE_MODEL, "")
    set(value) = props.setValue(KEY_VOICE_MODEL, value.trim(), "")

  private const val KEY_VOICE_PYTHON = "vibe.agent.voicePythonConsent"

  /**
   * The person has agreed that whisper (Python) may run for the microphone
   * It fetches a model of over a gigabyte on its first run, so it never starts unasked: with no model for whisper.cpp
   * the person is offered the choice, and only a yes, remembered here, lets it run on its own
   */
  var voicePythonConsent: Boolean
    get() = props.getBoolean(KEY_VOICE_PYTHON, false)
    set(value) = props.setValue(KEY_VOICE_PYTHON, value, false)

  private const val KEY_VOICE_LOCAL = "vibe.agent.voiceLocalEnabled"
  private const val KEY_VOICE_MODELS_PATH = "vibe.agent.voiceModelsPath"
  private const val KEY_VOICE_KEEP_ALIVE = "vibe.agent.voiceKeepAliveSec"

  /** VibeIDE's default: a dictation a few minutes after the last one starts without loading the models again */
  const val DEFAULT_VOICE_KEEP_ALIVE_SEC = 300
  const val MAX_VOICE_KEEP_ALIVE_SEC = 3600

  /**
   * Local recognition (sherpa-onnx inside the IDE) for the microphone and the Telegram bridge
   * On by default: it needs no program on the machine, only its models, downloaded once with consent
   * Off when the person chose whisper.cpp instead at the offer of the download, which then is not made again
   */
  var voiceLocalEnabled: Boolean
    get() = props.getBoolean(KEY_VOICE_LOCAL, true)
    set(value) = props.setValue(KEY_VOICE_LOCAL, value, true)

  /** The folder of the speech models; empty — `<system>/vibe/stt/models` ([com.vibe.agent.voice.SttModelStore]) */
  var voiceModelsPath: String
    get() = props.getValue(KEY_VOICE_MODELS_PATH, "")
    set(value) = props.setValue(KEY_VOICE_MODELS_PATH, value.trim(), "")

  /** Seconds the loaded models wait for the next dictation before they leave memory; 0 lets them go at once */
  var voiceKeepAliveSec: Int
    get() = props.getInt(KEY_VOICE_KEEP_ALIVE, DEFAULT_VOICE_KEEP_ALIVE_SEC).coerceIn(0, MAX_VOICE_KEEP_ALIVE_SEC)
    set(value) = props.setValue(KEY_VOICE_KEEP_ALIVE, value.coerceIn(0, MAX_VOICE_KEEP_ALIVE_SEC), DEFAULT_VOICE_KEEP_ALIVE_SEC)

  /**
   * Run voice transcripts through a LOCAL model before using them. On by default because it only
   * ever uses a local provider: nothing leaves the machine, and without one the step is skipped.
   */
  var telegramVoiceCleanup: Boolean
    get() = props.getBoolean(KEY_TELEGRAM_VOICE_CLEANUP, true)
    set(value) = props.setValue(KEY_TELEGRAM_VOICE_CLEANUP, value, true)

  var agentSilenceMinutes: Int
    get() = props.getInt(KEY_SILENCE_MINUTES, DEFAULT_SILENCE_MINUTES).coerceIn(0, MAX_SILENCE_MINUTES)
    set(value) = props.setValue(KEY_SILENCE_MINUTES, value.coerceIn(0, MAX_SILENCE_MINUTES), DEFAULT_SILENCE_MINUTES)

  /**
   * Seconds the first fragment of a turn may take before the attempt is given up and repeated
   * A floor, not the whole wait: a long prompt and a model that has been starting slowly lift it
   * ([com.vibe.agent.resilience.FirstTokenTimeout]) — one constant cannot serve both an empty chat
   * and a 400-message one.
   */
  var agentFirstTokenSeconds: Int
    get() = props.getInt(KEY_FIRST_TOKEN_SECONDS, DEFAULT_FIRST_TOKEN_SECONDS)
      .coerceIn(MIN_FIRST_TOKEN_SECONDS, MAX_FIRST_TOKEN_SECONDS)
    set(value) = props.setValue(KEY_FIRST_TOKEN_SECONDS,
                                value.coerceIn(MIN_FIRST_TOKEN_SECONDS, MAX_FIRST_TOKEN_SECONDS),
                                DEFAULT_FIRST_TOKEN_SECONDS)

  var watchMaxFrames: Int
    get() = props.getInt(KEY_WATCH_MAX_FRAMES, DEFAULT_WATCH_MAX_FRAMES).coerceIn(MIN_WATCH_MAX_FRAMES, MAX_WATCH_MAX_FRAMES)
    set(value) = props.setValue(KEY_WATCH_MAX_FRAMES, value.coerceIn(MIN_WATCH_MAX_FRAMES, MAX_WATCH_MAX_FRAMES), DEFAULT_WATCH_MAX_FRAMES)

  var watchFrameHeight: Int
    get() = props.getInt(KEY_WATCH_FRAME_HEIGHT, DEFAULT_WATCH_FRAME_HEIGHT).coerceIn(MIN_WATCH_FRAME_HEIGHT, MAX_WATCH_FRAME_HEIGHT)
    set(value) = props.setValue(KEY_WATCH_FRAME_HEIGHT, value.coerceIn(MIN_WATCH_FRAME_HEIGHT, MAX_WATCH_FRAME_HEIGHT), DEFAULT_WATCH_FRAME_HEIGHT)

  var watchSubtitleLanguages: String
    get() = props.getValue(KEY_WATCH_SUB_LANGS, DEFAULT_WATCH_SUBTITLE_LANGUAGES)
    set(value) = props.setValue(KEY_WATCH_SUB_LANGS, value.trim().ifEmpty { DEFAULT_WATCH_SUBTITLE_LANGUAGES }, DEFAULT_WATCH_SUBTITLE_LANGUAGES)
}
