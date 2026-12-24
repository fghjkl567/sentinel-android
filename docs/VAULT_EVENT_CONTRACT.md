# Контракт журнала и защищённого хранилища — M23–M28

[English](VAULT_EVENT_CONTRACT.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md)

[ADDED] Проектный контракт реализации и приёмки; не реализация и не отметка о прохождении тестов. Перед изменением кода сверить фактический SHA.

## Проверенная база и ограничения

e5bbb19: EventLogger использует EncryptedVaultStore (AES-256-GCM, Android Keystore, AtomicFile, noBackupFilesDir), schema SEVT v1, до 1000 событий, 2 MiB сериализованного payload, 48/500 символов category/message. PIN gate пока не криптографическая граница журнала. VaultKeyManager (случайный DEK, PBKDF2-HMAC-SHA256 310000 итераций, соль, Keystore HMAC pepper), PinEncryptedVaultStore (до 8 MiB plaintext) и VaultMigrationCoordinator уже есть и имеют инструментальные тесты, но не подключены к EventLogger. Manifest v3 с domain-separated MAC, чтение аутентифицированного v2; persistent intent, destruction marker. Не заявлять hardware anti-rollback или production security. Сохранять текущие KDF/форматы до отдельной миграции и review.

## M23 [MODIFIED] EventLogger

Типизированный EventSink, единый writer, bounded queue, versioned schema. Разрешённые поля: тип, UTC, монотонная длительность, локальная generation, качество/источник/UNKNOWN, ограниченные числовые метаданные. Без PCM, PIN, API keys, координат, cell IDs, SSID/BSSID, URI, DNS payload и необработанных exception messages. Событие start requested отличать от confirmed active, stop requested от released. Dedup/rate limit; запись только при разрешённой сессии, при Lock отменить/дождаться writer, закрыть DEK и очистить UI. Консервативный default для заблокированного vault — drop без plaintext fallback, без скрытой очереди чувствительных данных. При storage error не заявлять сохранение. M23 контракт до M15/M09, интеграция после M26; старый SEVT v1 читается явно, несовместимая версия fail-closed.

## M24 [MODIFIED] История и экспорт

Пагинация, bounded retention, фильтры, явное удаление и экспорт через SAF CREATE_DOCUMENT после primary authentication. JSON/CSV schema version и preview; escape CSV formula injection, исключить секреты и точную геолокацию по умолчанию. Опциональный компактный спектральный snapshot только по явной команде, без PCM, отдельный лимит и предупреждение о потенциально чувствительных данных. Экспорт plaintext лишь после явного предупреждения: копия вне контроля Sentinel, Duress её не уничтожит. Не создавать временный plaintext в app cache. Ошибка/отмена экспорта — сообщить, удалить частичную копию best effort; не обещать удаление файла у провайдера.

## M25 [MODIFIED] PIN lifecycle

Сохранить независимые auto-lock и stopMicOnBackground; ручной Lock всегда требует PIN. Primary/guest/duress маршруты изолированы; PIN 6–12 цифр по текущему коду, rate limit на все попытки, KDF вне Main, одинаковые сообщения отказа. Изменение PIN — reauthentication и crash-safe rewrap того же случайного DEK; новый PIN не считать действующим до согласованного commit wrapper/verifier, тестировать старый/новый после каждого прерывания. Не отключать PIN-bound vault простым переключателем: в первом варианте запретить disable после migration до отдельного безопасного rekey/explicit reset. Emergency Lock не уничтожает данные: остановить сессии, закрыть DEK, очистить UI и поля. Monotonic deadline в живой сессии (M05), cold start fail-closed при сомнительном состоянии часов. Очистка mutable buffers best effort; String/GC/OS/RAM не контролируются полностью.

## M26 [MODIFIED] Интеграция PIN-bound Vault

Использовать существующий coordinator, не писать второй. Единая transaction/serialization boundary для EventLogger и coordinator: их отдельные locks сами по себе не предотвращают concurrent append во время миграции. Заморозить writer/readers, определить empty/new-install path (текущий coordinator отказывается при отсутствии legacy payload), завершить plaintext migration и проверить schema до перехода. После durable intent состояние MIGRATION_PENDING не разрешает обычный legacy read/write; только явное безопасное resume с primary PIN. Проверить новую копию, аутентифицированный PIN_ACTIVE manifest, повторно проверить payload; лишь затем revoke legacy key и cleanup. После PIN_ACTIVE никогда не создавать legacy key, не читать старый формат как fallback. Не удалять единственную расшифровываемую копию при ошибке. Проверить совместимость v2/v3, partial deletion, missing pepper, corrupted wrapper/manifest/ciphertext, wrong PIN, storage full и process death в каждом checkpoint. Атомарность отдельных AtomicFile не равна атомарности всей транзакции. Не обещать устойчивость против удаления/rollback обоих marker/manifest скомпрометированной ОС. Session close синхронизировать с writer и копиями ключа; отсутствие действующей session = отказ. Нужен отдельный reviewed implementation PR с реальными upgrade fixtures; не переключать EventLogger в docs PR.

## M27 [MODIFIED] Guest, Duress и emergency contacts

После M26 и security review; выключено по умолчанию. Guest — allowlist безопасных экранов/данных, не получает DEK, полный журнал, настройки, экспорт или смену credentials; не создавать duplicate vault. Duress setup требует primary auth, отдельного несовпадающего PIN, явного предупреждения о необратимости, подтверждения и недеструктивной проверки. Emergency Lock отдельный. Подтверждённое Duress действие: остановить диагностику, commit durable destruction latch, закрыть все сессии, отозвать все контролируемые key wrappers/pepper и legacy aliases, проверить невозможность обычного unlock/read, затем best-effort cleanup. Неполное уничтожение — не выдавать за success; восстановление после crash повторяет revoke, не восстанавливает ключ. Не обещать удаление NAND, чужих данных, внешних экспортов или всего телефона. Emergency contacts — отдельный opt-in, заранее выбранные получатели/сообщение, явное согласие на передачу, состояние доставки/отказ/offline; не требовать silent SMS или скрытую сеть, не задерживать отзыв ключа. Не отправлять автоматически местоположение/PIN/журнал; не включать до самостоятельной оценки рисков.

## M28 [MODIFIED] Storage и Backup

Существующие ограничения сохранять до отдельного тестируемого изменения: journal 1000/2 MiB, PIN payload 8 MiB, waterfall 48 frames. Предложенные дополнительные ceilings (не измеренные): snapshot 256 KiB/32 entries, cell cache 256 entries/1 MiB, media references 64, offline maps off; карты получают отдельную пользовательскую квоту после review. Bounded queue и byte accounting включая временные AtomicFile/миграционные копии. При ENOSPC stop writes и сохранить последнюю валидную копию; очистка только безопасно эвиктируемых данных, не удалять vault ради места. allowBackup=false уже есть, отдельно проверить backup/dataExtractionRules, OEM device transfer, noBackupFilesDir, shared prefs wrappers, URI grants, экспорт, notification previews, screenshots; не обещать универсальный запрет переноса. Кроссплатформенные versioned schemas и shared test vectors, native key-store adapters; Android API19 только отдельный legacy experiment без ослабления основного клиента.

## Критерии приёмки

| ID | Проверка | Статус нового критерия |
|---|---|---|
| V01 | SEVT v1 upgrade, typed schema, malformed/oversize input | NOT RUN |
| V02 | Lock/write/close race, stale callback, no plaintext | NOT RUN |
| V03 | Экспорт SAF, CSV injection, cancel/revoke | NOT RUN |
| V04 | PIN rewrap, wrong PIN, rate limit, clock/reboot | NOT RUN |
| V05 | Все 6 coordinator checkpoints + empty/new/legacy plaintext | NOT RUN |
| V06 | Concurrent append/migrate, v2/v3 MAC, no fallback | NOT RUN |
| V07 | Missing pepper/key, tamper, ENOSPC, recovery | NOT RUN |
| V08 | Guest allowlist, Emergency Lock без потери данных | NOT RUN |
| V09 | Duress opt-in, interrupted revoke, repeat activation | NOT RUN |
| V10 | Backup/restore, OEM transfer, export copies, key revocation | NOT RUN |
| V11 | Quota/eviction, long-running writes, no raw audio | NOT RUN |
| V12 | Emergency contacts consent/offline/failure; no silent delivery | NOT RUN |

Это будущие критерии; сохранить существующие регрессионные тесты. Указывать точный SHA/run, фактический результат и окружение; существующая частичная проверка не означает прохождение нового критерия.

## Существующие проектные документы

- [APP_LOCK_SECURITY](APP_LOCK_SECURITY.md)
- [DURESS_MODE_DESIGN](DURESS_MODE_DESIGN.ru.md)
- [ANDROID_LOCK_SCREEN](ANDROID_LOCK_SCREEN.ru.md)
