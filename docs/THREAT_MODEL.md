# Модель угроз, реестр данных и рисков — M02/M38

[English](THREAT_MODEL.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md) · [Privacy](PRIVACY.md) · [Security acceptance](SECURITY_ACCEPTANCE.md)

Read-only ревью исходников 2026-12-18, база dev/0.2-diagnostics ef59ab6. Не пентест, юридическая оценка или аудит production. Draft #11/#12/#13 прошли CI, но не интегрированы; #4/#5/#6 покрывают существующие работы аудита. Документ определяет классификацию угроз/потоков, не статус реализации.

## Область и допущения доверия

Защищать конфиденциальность собственных диагностических данных, целостность vault и UI, согласие, безопасный lifecycle, доступность и достоверность доказательств. Доверять штатным Android sandbox, Keystore и публичным API в документированных границах; проверять пользовательские входы. Внешний диктофон, compromised OS/root, привилегированные OEM-приложения, принуждение, физический доступ к помещению, вредоносный accessibility/IME и сторонняя облачная инфраструктура не полностью контролируются. Нет гарантии обнаружения слежки или предотвращения произвольной записи; не получать чужие коммуникации.

## Границы доверия

- B1 UI / Android IPC: exported launcher, системные диалоги разрешений, клавиатура, lifecycle, будущие tiles/notifications. Intent не даёт неявной авторизации.
- B2 Сенсоры / ОС: AudioRecord, TelephonyManager, route, timestamps, cached/unknown; данные — наблюдения, не доказательства.
- B3 Память / хранилище / Keystore: UI lock ≠ криптосессия, atomic file ≠ транзакция, шифрование ≠ исключение backup.
- B4 Сеть / провайдеры: HTTPS OpenCellID, недоверенный ответ, срок хранения у стороннего сервиса вне контроля; будущие карты/VPN/contacts требуют нового согласия и review.
- B5 Сборка / распространение: исходники, CI, зависимости, артефакты, подпись, обновление; debug APK не production.
- B6 Физическая среда: динамик/микрофон, акустическая связь, внешние диктофоны, безопасность слуха и атрибуция; внешняя калибровка.

## Реестр данных (текущие, если не помечены planned)

| ID | Data | Flow | Хранение / срок | Передача / ограничение | Roadmap |
|---|---|---|---|---|---|
| F01 | PCM16 / microphone | AudioRecord → PcmFrameBuffer → RMS/FFT → UI | Только память; до Stop/Lock, best-effort очистка; waterfall 48 кадров. | Нет намеренной передачи или сохранения PCM; проверка артефакта нужна. | M06/M11/M14 |
| F02 | Device / permission metadata | PackageManager, Build, AudioRecord.getMinBufferSize → DeviceCapabilityProfile | Модель/OS/permissions в UI; запрос свойства не запускает запись. | Локально; #11 OEM declarations ещё draft. | M29 |
| F03 | Cell metadata | TelephonyManager → CellularDiagnostics → CellularRiskAnalyzer → UI | Снимок в памяти, может быть cached; Lock не полностью очищает. | Локально до явной OpenCellID сверки. | M30 |
| F04 | API key / cell identifiers | MainActivity → OpenCellIdLookup → HTTPS GET opencellid.org/cell/get | Ключ в String на время запроса, поле очищается; cache в процессе, без TTL/bound на dev. | Передаются key, MCC/MNC, TAC/LAC, cell ID, RAT; сервер видит IP и запрос. Не отправляет GPS coordinates. | M30 |
| F05 | PIN / verifier | MainActivity → AppLockStore → PBKDF2/HMAC Keystore | salt/verifier, retry state and lock preferences в private SharedPreferences; raw PIN не записывается намеренно. | Локально; PIN не является ключом активного journal. | M25/M26 |
| F06 | Event history | MainActivity.recordEvent → EventLogger → EncryptedVaultStore | До 1000 событий/2 MiB serialized; noBackupFilesDir; legacy plaintext при upgrade, удаление после read-back. | Локально; generic strings, обязательная typed allowlist будущего M23. | M23/M26/M28 |
| F07 | Preferences / UI | sentinel_lock, sentinel_appearance; Compose state | PIN settings/theme/view в private prefs; sensitive UI in memory; FLAG_SECURE установлен. | Нет гарантии от внешней камеры, IME, OEM transfer или compromised OS. | M25/M28 |
| F08 | PIN wrapped DEK / migration | VaultKeyManager → PinEncryptedVaultStore → VaultMigrationCoordinator | Standalone primitives; wrapper, pepper, intent, MAC manifest; не подключены к рабочему EventLogger. | Локально; session/transaction integration gate. | M26 |
| F09 | Future media / maps / VPN / export | SAF / provider adapters / VpnService / export | Планируется; отдельные quotas, permissions, consent, deletion. | Не считать текущими потоками; новый review до реализации. | M20/M24/M33–M36 |

## Реестр рисков и передача реализации

P0 — gate релиза/функции, не автоматически подтверждённая критическая уязвимость. P1 требует review/mitigation соответствующего scope. SEC — идентификаторы документационного аудита, не CVE и не новые milestones. Наблюдения статические, не проверенные exploits.

| ID | Priority | Roadmap | Доказательство / риск | Приёмка | Передача |
|---|---|---|---|---|---|
| SEC-01 | P0 / feature gate | M23/M26 | PIN — UI gate; EventLogger использует самостоятельный Keystore AES key; PIN coordinator не подключён. | V02,V05–V07 | PIN-bound writer только после проверенной транзакции и session lifecycle. Не объявлять текущую запись PIN-encrypted. |
| SEC-02 | P0 | M05/M25 | AppLockStore.shouldLockOnLaunch зависит от autoLockEnabled; dev не содержит durable manual latch. PR #4/#5 уже исправляют этот scope. | V04,V08 | Перенести исправление через согласованную интеграцию; проверить recreation, process death, write failure, manual lock при auto-lock off. |
| SEC-03 | P1 | M05/M23/M30 | MainActivity.lockInterface очищает audio/PIN/key field, но не cellObservations, cellFindings, openCellIdResult и не отменяет все lookup/jobs. journal state очищается отдельным effect. Риск late completion/retained state. | A02–A04,V02,N03 | Согласовать Lock как generation boundary для всех чувствительных результатов; проверять гонки и отмену; физическая очистка RAM не обещается. |
| SEC-04 | P1 | M05/M25 | AppLockStore и lifecycle используют currentTimeMillis для grace/rate limits; риск изменения часов. Не доказан bypass на устройстве. | A04,V04 | Проверять изменение времени/часового пояса, reboot, commit failure, cancellation; монотонный live deadline, fail-closed при неопределённости. |
| SEC-05 | P1 | M28 | allowBackup=false, noBackupFilesDir для vault; явных backup rules в исходном manifest нет; OEM transfer и merged manifest не проверены. | V10,R05 | Проверить API23/31+/OEM D2D, prefs/wrappers, legacy log; не обещать универсальное исключение переноса. |
| SEC-06 | P1 | M30 | OpenCellIdLookup на dev читает body без лимита и хранит unbounded map; PR #6 добавляет bounds, но ещё не интегрирован. Redirect/TTL/privacy отдельно. | N03,R05 | Интеграция #6 после review; test bounded response, cache, cancellation, redirects, redacted URL and key. |
| SEC-07 | P1 / docs | M29 | getMinBufferSize — только кандидаты, не создание/старт AudioRecord. PR #11 добавляет OEM declarations, не физическую проверку. | D05,D11,N01 | Исправлено в PRIVACY/ARCHITECTURE в этом PR; отдельно проверять реальный source/rate/route. |
| SEC-08 | P1 / docs | M02/M40 | Planned masking, maps, wireless/VPN и emergency flows местами в настоящем времени. | R07 | Явно отделить deployed, draft и planned; запрет абсолютных обещаний. |
| SEC-09 | P1 | M23/M28 | EventLogger.parseLegacy на dev ограничивает первые 4000 строк перед takeLast(1000); PR #5 содержит исправление tail. Журнал принимает generic strings, не typed allowlist. | V01,V11 | Не дублировать #5; проверить migration fixture и allowlist при M23, сохранять последний валидный ciphertext. |
| SEC-10 | P1 | M04/M07/M19 | Foreground start и PIN gating для будущих сервисов не реализованы; manifest только launcher Activity. Риск будущего расширения, не текущий exposed service. | A01–A10,P09–P11 | Проверять merged manifest и разрешённые команды, notification Stop, revoke, no hidden starts. |
| SEC-11 | P1 | M13/M17/M18 | Нельзя измерить безопасность слуха или невозможность восстановления речи по цифровому уровню/FFT. Риск вредных обещаний. | D09–D11,P12–P13,R04 | Лабораторная проверка внешним эталоном; NUHF research-only, обычное маскирование не гарантия. |
| SEC-12 | P1 | M38/M39 | CI debug PASS не доказывает production security, подпись, dependency integrity или MASVS compliance. | R05–R07 | Проверять точный signed artifact, SBOM, dependency review, no secrets, release variant. |

## Внешние поверхности утечки вне хранилища Sentinel (0.45)

Зашифрованное хранилище `noBackupFilesDir` и отзыв ключей при Duress защищают только данные внутри контура Sentinel. Модель угроз явно учитывает пять внешних поверхностей, где данные могут покинуть vault:

1. **Экспорт (SAF: отчёты Markdown, снимки спектрограммы, PCAP/JSON, GeoJSON):** выполняется только по явному действию пользователя (`ACTION_CREATE_DOCUMENT`), без сырых PCM-отсчётов, PIN и API-ключей. После сохранения файл находится под контролем ОС/файлового менеджера, не шифруется ключами Sentinel и не затрагивается при Duress-очистке.
2. **Резервные копии Android и перенос на другое устройство (D2D):** в `AndroidManifest.xml` заданы `android:allowBackup="false"`, `android:fullBackupContent="false"` и `android:dataExtractionRules="@xml/data_extraction_rules"`, исключающие все домены (`root`, `file`, `database`, `sharedpref`, `external`) как для `cloud-backup`, так и для `device-transfer`. Проверено автотестом `VaultFailureAndBackupMatrixTest` и `bmgr` (LocalTransport). При этом root-бэкапы и нестандартные OEM-утилиты миграции находятся вне контроля обычного приложения.
3. **Снимки и запись экрана:** `MainActivity` устанавливает `FLAG_SECURE`, блокируя системные скриншоты, превью в списке недавних приложений и стандартную запись экрана. Это не защищает от внешней камеры, физического подглядывания или модифицированной ОС.
4. **Уведомления и экран блокировки:** постоянные уведомления (`SentinelMonitorService`, `AudioMaskingService`) и оповещения триггеров не содержат PIN, API-ключей, сырых записей журнала или полных идентификаторов сот; предусмотрены глобальный и потриггерные переключатели уведомлений и кнопка «Стоп». Тем не менее сам факт активности уведомления может быть виден на экране блокировки в зависимости от настроек Android.
5. **Буфер обмена и внешние копии:** копирование отчётов и снимков выполняется через `SensitiveClipboard` с флагом `ClipDescription.EXTRA_IS_SENSITIVE` (Android 13+). Сторонние клавиатуры, менеджеры буфера, облачные диски и мессенджеры, куда пользователь вставил или переслал файл, находятся вне зоны контроля Sentinel и не стираются при очистке приложения.

## Остаточный риск и правила доказательств

Конфиденциальность at rest не покрывает доступ в разблокированном процессе, compromised OS, внешнюю камеру и экспортированные копии. Аутентификация не авторизует автоматически все поздние асинхронные результаты. Нельзя гарантировать полную очистку RAM или физическое стирание NAND. Обязательны feature-specific opt-in, понятный Stop/revoke, ограниченное хранение, UNKNOWN и отсутствие скрытой сети/захвата. M38 привязывает доказательства к SHA и артефакту; статическое ревью, написанный тест, CI PASS, физическая и подписанная production-проверка различаются. Риск закрывается только подтверждённой интеграцией и соответствующими тестами либо явным принятием владельцем с ограничением scope.
