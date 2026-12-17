# 0.1.0 — audit integration (internal / pre-release)

## RU

- База: `test/0.1.0-internal` (`d2ab427`).
- SKW-001: накопление полного PCM-кадра и безопасная обработка одного сэмпла.
- SKW-002: при миграции legacy-журнала выбираются последние 1000 непустых записей из всего допустимого файла (до 2 МиБ). Формат, лимит истории и проверка зашифрованной копии до удаления plaintext сохранены. Уже потерянные ранее события не восстанавливаются.
- SKW-003: ручная PIN-блокировка сохраняется независимо от автоблокировки; неправильный PIN не снимает её. Тест вызывает реальный метод `markManuallyLocked()`.
- Актуализирована документация RU/EN. PIN не связан с действующим ключом журнала; новая миграция и Duress не активированы.
- CI интеграционного PR запускает smoke на API 23/29. Проверить результаты Actions и SHA-256 APK; обновление с сохранением данных и физические устройства требуют отдельной проверки. Не production-релиз.

- P2: Gradle Wrapper 8.9 с SHA-256, Actions на Node.js 24 и проверка release APK/AAB временным ключом; публикация production не запускается.

## EN

- Base: `test/0.1.0-internal` (`d2ab427`).
- SKW-001: accumulate complete PCM frames and handle a single sample safely.
- SKW-002: retain the newest 1,000 nonblank records across the entire bounded legacy file (up to 2 MiB). Preserve format, retention limit and encrypted read-back before plaintext cleanup. Previously lost events cannot be recovered.
- SKW-003: persist manual PIN lock independently of auto-lock; invalid PIN does not clear it. Regression test invokes the actual `markManuallyLocked()` API.
- RU/EN documentation updated. The PIN does not unlock the active journal key; new PIN migration and Duress remain disabled.
- Integration PR runs smoke on API 23/29. Check Actions and APK SHA-256; in-place upgrade/data retention and physical devices still require separate validation. Not a production release.

- P2: Gradle Wrapper 8.9 with SHA-256, Node.js 24 Actions, and release APK/AAB validation using an ephemeral key; no production publication.
