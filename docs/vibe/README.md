# Документация VibeIDEA (docs/vibe)

Корень навигации: каждый документ достижим отсюда живыми ссылками (ASCII-деревья ссылок не создают — не использовать).

## Карта

- [idea.md](idea.md) — концепт: что строим и почему так.
- [roadmap.md](roadmap.md) — план по фазам; единственный источник правды «что сделано».
- [functional.md](functional.md) — версионно-независимый каталог возможностей продукта.
- [parityVibeIde.md](parityVibeIde.md) — сверка с VibeIDE: что уже умеем, чего не хватает и что переносить не нужно.
- [decisions.md](decisions.md) — журнал решений (включая ночные).
- [manuals/langFileSpec.md](manuals/langFileSpec.md) — спека языкового файла `~/.vibe/lang/<код>.json`: формат, подстановки, поведение при запуске (самодостаточная, для LLM).
- [manuals/codeGraphSpec.md](manuals/codeGraphSpec.md) — спека графа проекта `.vibe/codeGraph.json`: узлы, связи с происхождением, инкрементальность, примеры jq (для агентов и парсеров).
- [manuals/agentRunsSpec.md](manuals/agentRunsSpec.md) — спека журнала прогонов `.vibe/agent-runs.jsonl`: формат, правило сиротства, усечение (для парсеров/дашбордов).
- [manuals/projectContextSpec.md](manuals/projectContextSpec.md) — что агент обязан читать и чего не должен касаться: `.cursor/rules`, `.vibe/ignore`, папки-справочники, таблица доступа (самодостаточная, для LLM).
- [manuals/release.md](manuals/release.md) — как выпустить релиз: ветка, сборка с гейтом дистрибутива, заметки, тег, публикация, права.
- [manuals/compareModels.md](manuals/compareModels.md) — как сравнить две модели на своём репозитории: почему не по бенчмаркам, порядок прогонов, что считать кроме метрики.
- [manuals/debugging.md](manuals/debugging.md) — отладка TS и PHP: адаптеры ставятся снаружи, проверка доктором, подключение через LSP4IJ.
- [manuals/teamMemory.md](manuals/teamMemory.md) — память команды VibeMemory: подключение агента `vibeidea` в кабинете, где токен, инструменты команды в прямом чате и у внешних агентов
- [manuals/telegramBridge.md](manuals/telegramBridge.md) — мост в Telegram: свой бот, разрешение чата владельцем, команды, прокси и чего пока нет.
- [manuals/commandsSpec.md](manuals/commandsSpec.md) — спека команд проекта `.vibe/commands.json`: формат, что отклоняется и почему, разрешение по хешу, секреты по имени (самодостаточная, для LLM).
- [manuals/editReview.md](manuals/editReview.md) — разбор правок агента по одной: как начать, что делает каждое решение, куда переходит ход, клавиши
- [manuals/skillsSpec.md](manuals/skillsSpec.md) — спека Agent Skills `.vibe/skills/<id>/SKILL.md`: формат, шесть ключей шапки, валидатор, пример (самодостаточная, для LLM).
- [manuals/httpApiSpec.md](manuals/httpApiSpec.md) — спека входящего HTTP API (loopback + Bearer): как дёрнуть агента из CI/бота/крона (самодостаточная, для LLM).
- [manuals/mcpSpec.md](manuals/mcpSpec.md) — спека MCP-сервера в IDE: адрес, версии протокола, инструменты, ошибки (самодостаточная, для LLM).
- [manuals/mcpServersSpec.md](manuals/mcpServersSpec.md) — свои MCP-серверы человека в `.vibe/mcp.json`:
    форма файла, поля, права чужих инструментов и что говорится на ошибку
- [manuals/httpClientSpec.md](manuals/httpClientSpec.md) — спека формата `.http` и окружений: как писать запросы и чем они выполняются (самодостаточная, для LLM).
- [manuals/dataSourcesSpec.md](manuals/dataSourcesSpec.md) — спека `.vibe/dataSources.json`: подключения к БД, драйверы, пределы панели (самодостаточная, для LLM).
- [manuals/acpSmoke.md](manuals/acpSmoke.md) — ручной чек-лист живого прогона ACP (12 шагов): то, что подделкой агента не проверить.
- [manuals/liveCheck.md](manuals/liveCheck.md) — очередь проверок руками по сборкам: что тесты и гейты увидеть не могут; проверенное вычёркивается, итог — строкой в roadmap.
- [manuals/languageServers.md](manuals/languageServers.md) — как поставить vtsls/Phpactor для TS/PHP.
- [manuals/acpAgentsSpec.md](manuals/acpAgentsSpec.md) — спека реестра ACP-агентов `~/.jetbrains/acp.json` (самодостаточная, для LLM).
- [manuals/providersSpec.md](manuals/providersSpec.md) — спека `providers.json`: свои LLM-провайдеры для прямого чата (самодостаточная, для LLM).
- [manuals/pipelinesSpec.md](manuals/pipelinesSpec.md) — спека `.vibe/pipelines.json`: цепочки шагов-ролей (самодостаточная, для LLM).
- [manuals/rolesSpec.md](manuals/rolesSpec.md) — спека `.vibe/roles.json`: куда пишет роль `qa` по умолчанию, общая с VibeIDE (самодостаточная, для LLM).
- [manuals/directChatTools.md](manuals/directChatTools.md) — как включить инструменты в прямом чате с моделью: общая память VibeMemory, чтение без вопросов, запись с согласия.
- [manuals/serversSpec.md](manuals/serversSpec.md) — спека `.vibe/servers.json`: декларативный дев-стек с волнами и readyCheck (самодостаточная, для LLM).
- [manuals/buildWindows.md](manuals/buildWindows.md) — сборка артефактов на Windows одной командой: что нужно заранее, что получится, чем проверить.
- [manuals/modelQuirksSpec.md](manuals/modelQuirksSpec.md) — спека `.vibe/modelQuirks.json`: что конкретная модель отказывается принимать (самодостаточная, для LLM).
- [manuals/designSpec.md](manuals/designSpec.md) — спека дизайн-контекста `.vibe/design/` (4 файла; самодостаточная, для LLM).
- [manuals/hooksSpec.md](manuals/hooksSpec.md) — спека `.vibe/hooks.json`: хуки проекта вокруг работы агента (самодостаточная, для LLM).
- [manuals/patrolsSpec.md](manuals/patrolsSpec.md) — спека дежурных проверок `.vibe/patrols.json`: дешёвая проба по расписанию решает, звать ли модель (самодостаточная, для LLM).
- [manuals/decisionsSpec.md](manuals/decisionsSpec.md) — спека журнала решений `docs/decisions/`: что записывать, где лежит, как его видит агент (самодостаточная, для LLM).
- [manuals/inboxSpec.md](manuals/inboxSpec.md) — спека входящего `docs/inbox/`: внешний документ в корпусе проекта, шапка происхождения, границы.
- [manuals/auditSpec.md](manuals/auditSpec.md) — спека журнала `.vibe/audit.jsonl`: формат записей аудита агента (для парсеров/дашбордов).
- [manuals/skillEvalsSpec.md](manuals/skillEvalsSpec.md) — спека `evals/evals.json`: случаи, которыми проверяется навык, и правила их написания (самодостаточная, для LLM).
- [manuals/slopSpec.md](manuals/slopSpec.md) — детектор нейрослопа: где работает, как начать, правки проекта `.vibe/slop.json`, директива подавления, арифметика и список правил (самодостаточная, для LLM).
- [releaseDonationPhrases.md](releaseDonationPhrases.md) — блок «Поддержать проект» в релизах: состав (строка, подпись, ссылка на Boosty, оба QR), пул фраз, отложенные, история использования.
- [references/releaseNotes-v0.1.0.md](references/releaseNotes-v0.1.0.md) — заметки первого релиза: образец оформления, на который равняются следующие.
- [references/phpstormParity.md](references/phpstormParity.md) — разбор паритета с PhpStorm: что включено, что проприетарно, что писать самим (03.09.2026).
- [references/digest20260831.md](references/digest20260831.md) — разбор внешнего дайджеста 31.08.2026: фолбэк при отзыве доступа к модели, подстановка секретов, навыки как пакет, режимы отказа агентов, сравнение моделей; бэклог с приоритетами.
- [references/releaseNotes-v0.3.0.md](references/releaseNotes-v0.3.0.md) — заметки к релизу v0.3.0: честный расход, управляемая фоновая работа, кэш под контролем.
- [references/releaseNotes-v0.2.0.md](references/releaseNotes-v0.2.0.md) — заметки к релизу v0.2.0 (образец оформления: разделы с эмодзи, обход неподписанной сборки, «чего пока нет», блок поддержки).
- [references/digest20260902.md](references/digest20260902.md) — разбор внешнего дайджеста 02.09.2026: ломающие изменения Fable 5.1, регрессии агентного цикла, MCP Tasks и Skills over MCP, экономика кэш-чтений; бэклог с приоритетами.
- [references/digest20260901.md](references/digest20260901.md) — разбор внешнего дайджеста 01.09.2026: формат API на уровне модели (OpenCode Go), гранулярность причуд (MiniMax), атрибуция действий в журнале (NIST), защита журнала от инструментов агента, Claude Agent SDK и лимиты подписки; бэклог с приоритетами.
- [references/vibeideUxParity.md](references/vibeideUxParity.md) — поведенческие спеки экранов VibeIDE (эталон UX-паритета волн A/B/C).
- [references/spotifyPortalAiPlugins.md](references/spotifyPortalAiPlugins.md) — разбор маркетплейса плагинов Spotify Portal (11.09.2026): что взять — отказ хука в чужом формате, проверка ответившей модели, правила навыков с побочными эффектами, эвалы навыков; что не брать и почему.
- [references/aiAgentsForBeginners.md](references/aiAgentsForBeginners.md) — разбор курса Microsoft «AI Agents for Beginners» (09.12.2026): сверка 18 тем с кодом и набором, что взять — рамка `<external_content>`, каталог «угроза → защита», red-team; что не брать и почему.
- [references/harnessTaxAndUnhobbling.md](references/harnessTaxAndUnhobbling.md) — разбор статьи HarnessTax и поста «Unhobbling agent harnesses» (15.12.2026): сверка выводов про цену обвязки с кодом прямого чата, что взять — пределы хода для модели, инструмент «сообщить о проблеме среды», нижняя граница упаковки; что не брать и почему.
- [knowledge/README.md](knowledge/README.md) — база знаний: индекс обязателен, запись без строки в индексе не существует.
- [../../FORK_CHANGES.md](../../FORK_CHANGES.md) — реестр отклонений от апстрима + плейбук синка.
- [../../CLAUDE.md](../../CLAUDE.md) — специфика проекта для сессий Claude.

## Конвенции

- Наши доки живут только в `docs/vibe/` (у апстрима свой `docs/` — не трогаем). Имена файлов и папок — camelCase (исключения: README.md и общепринятые верхнеуровневые).
- Мануалы — только в `docs/vibe/manuals/` (папка появится с первым мануалом).
- Фича с форматом/сценарием обязана иметь самодостаточную спеку + пример (проверка: агент в чистом проекте собирает файл, не выходя в интернет).
