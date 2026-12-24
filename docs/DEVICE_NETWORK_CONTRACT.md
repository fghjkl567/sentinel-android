# Контракт диагностики устройства, сети и карт — M29–M36

[English](DEVICE_NETWORK_CONTRACT.en.md) · [Roadmap](ACOUSTIC_ROADMAP.md)

[ADDED] Проектный контракт реализации и приёмки; не реализация и не отметка о прохождении тестов. Перед изменением кода сверить фактический SHA.

## База и границы

e5bbb19: DeviceCapabilityProfile проверяет getMinBufferSize candidates, features, разрешения и Keystore load; PrivacyInspector — собственные permissions; CellularDiagnostics — cached CellInfo, API guards NR/TD-SCDMA и timestamps; CellularRiskAnalyzer — conservative INFO/LOW/MODERATE; CellularCipherAssessment — UNKNOWN без trusted source; OpenCellIdLookup — явный HTTPS, 8 s connect/read timeout, 3 s throttle, session cache. PR #6 добавляет bounds (не считать слитым). feature/wireless-status отдельная ветка, не перезаписывать. No-root, только публичные API и собственное устройство, никаких перехватов чужих коммуникаций.

## M29 [MODIFIED] Capability Profile

Разделить feature present, permission granted, API supported, probe successful, calibrated, UNKNOWN. Probe явным действием, без лишних permissions, без сети, без создания второго AudioRecord. Keystore load ≠ аппаратно защищённый key; SecurityLevel только доступным API. Собственные permissions и ссылки Settings; installed-app inventory лишь при явно разрешённой package visibility и store policy, не QUERY_ALL_PACKAGES по умолчанию. Не собирать IMEI/IMSI/MAC или устойчивый fingerprint.

## M30 [MODIFIED] Cellular Watch

Снимок own serving/neighbor metadata с RAT, subscription context только где доступно, source, timestamp/age, unknown fields. Не считать getAllCellInfo свежим: API29+ requestCellInfoUpdate опционально по явному действию, rate-limited/not guaranteed, stale отображать. Точная геолокация по фактическим требованиям API, отказ/approximate/no SIM/offline без crash. RAT-aware baseline, сравнивать сопоставимые наблюдения, учитывать mobility, handover/roaming, dual SIM, stale cache; единичный признак не доказывает rogue BTS. Не перехватывать IMSI, звонки, SMS, не инициировать downgrade. OpenCellID: сохранить явный запрос с preview полей MCC/MNC/TAC/LAC/Cell ID/RAT, key per request, redacted URL/logs, no cleartext, disable untrusted redirects, bounded response/cache/TTL, finite timeout, HTTP200 error body, coordinates validation, attribution CC BY-SA. Проверить и интегрировать PR #6 до расширения; другие базы — отдельный license/privacy review. Persistent cache только opt-in encrypted с квотой.

## M31 [MODIFIED] Mobile Cipher

Использовать существующий CellularCipherAssessment. A5/0 отсутствие GSM air-interface ciphering, A5/1 и A5/2 legacy/weak, A5/3 KASUMI, A5/4 128-bit key variant; не эквивалент LTE/5G или end-to-end encryption. Реальный negotiated cipher только если публичный trusted source явно предоставляет алгоритм, timestamp/source/confidence; иначе UNKNOWN/not exposed. Не выводить из RAT, RSSI, Cell ID; не добавлять privileged modem access или interception.

## M32 [MODIFIED] Wireless Privacy

Сверить feature/wireless-status; показывать наблюдаемое airplane/Wi-Fi/Bluetooth/mobile/location, separately observed vs requested; unknown при permission/API/OEM ограничении. Направлять пользователя в системные панели/Settings; не включать/выключать защищённые состояния, не обещать смену RAT 2G–5G. Runtime permission matrix для API 23/29/31/33/34/35/36, Bluetooth nearby и Wi-Fi scan requirements по конкретному API, не использовать neverForLocation если данные применяются к геолокации. Checklist/profile — явное действие, без скрытого сканирования.

## M33 [MODIFIED] Network Watch

Отдельный optional local VpnService, системное consent prepare при каждом новом разрешении, BIND_VPN_SERVICE, FGS/notification по актуальному API, явный Stop и onRevoke cleanup. Только один VPN на пользователя/профиль: объяснить конфликт с корпоративным VPN, не вытеснять без согласия. MVP opt-out always-on на API27+, no lockdown/boot auto-start. TUN сам по себе не пересылает трафик: не включать до корректного bounded IPv4/IPv6 forwarding, DNS/TCP/UDP, protected upstream sockets (protect), loop prevention, MTU, reconnect, failure cleanup и проверок connectivity. При ошибке закрывать собственный TUN и показывать фактическое состояние; это не kill switch. Метаданные собственного разрешённого трафика: агрегированные counts, transport/destination при отдельном opt-in, DNS только доступный plaintext протокол; DoH/DoT/ECH/TLS/QUIC ограничивают наблюдаемость, не выполнять TLS MITM, CA installation, content capture, скрытый upload или attribution guess. По умолчанию no persistent raw domains/IP/packet payload; M23 contract и privacy review; проверить Play VpnService policy до распространения.

## M34 [MODIFIED] Location Fusion

GNSS/network location только после явного действия, coarse/precise status, timestamps/age и source-reported accuracy. Cell database estimate и Wi-Fi наблюдение не равны координатам телефона; без известной геометрии/калибровки не заявлять triangulation из RSSI. Wi-Fi scans permission/throttle/cached results, опциональный RTT только supported hardware/API/permissions и известные anchor positions. Не усреднять коррелированные estimates как независимые, не выдумывать confidence radius. При конфликте показать несколько источников/UNKNOWN. Без фоновой геолокации и автоматической отправки BSSID/cell IDs; внешний geolocation provider только opt-in и review.

## M35 [MODIFIED] Maps

Provider-neutral map model (coordinates, source, timestamp, uncertainty, annotation), адаптеры Google/Yandex/OSM отдельно, один выбранный provider, no map SDK initialized before consent/choice where feasible. Отображение не запускает сбор location автоматически. Перед provider request объяснить сетевые данные (viewport/tiles, IP, SDK telemetry), attribution, terms, региональную доступность и key restrictions. APK не хранит private server keys; public client key с app/signature restrictions только если provider требует. Offline только лицензированный download/self-hosted или provider-approved; стандартные OSM public raster tiles запрещают bulk/prefetch offline. Quotas, eviction, no silent downloads; offline fallback без карты, локальная таблица.

## M36 [MODIFIED] Incident Reports

Отчёт по явному запросу из allowlisted metadata; observation/source/time/quality/alternative explanations, без verdict о слежке. Пользователь выбирает интервал и поля, preview/redaction, M24 export policy. Не включать автоматически точные координаты, identifiers, private DNS/URLs, секреты и raw PCM. No auto-send, no forensic/legal certainty. Версионировать схему и учитывать retention.

## Критерии приёмки

| ID | Проверка | Статус нового критерия |
|---|---|---|
| N01 | No SIM/dual SIM/airplane/permission denial/API guards | NOT RUN |
| N02 | Stale cell timestamps, handover/roaming/RAT, false positives | NOT RUN |
| N03 | OpenCellID bounds/TTL/HTTP200 error/redirect/key redaction | NOT RUN |
| N04 | Cipher UNKNOWN и отсутствие догадок | NOT RUN |
| N05 | Wireless read-only, Settings intents, denied permission | NOT RUN |
| N06 | VPN consent/revoke/conflict/IPv4/IPv6/DNS/MTU/network loss | NOT RUN |
| N07 | VPN no payload/MITM, encrypted DNS limits | NOT RUN |
| N08 | Location source age/accuracy, no fabricated coordinates | NOT RUN |
| N09 | Map consent, provider error/offline/attribution/quota | NOT RUN |
| N10 | Incident export redaction, no automatic network | NOT RUN |

Это будущие критерии; сохранить существующие регрессионные тесты. Указывать точный SHA/run, фактический результат и окружение; существующая частичная проверка не означает прохождение нового критерия.

## Источники

- https://developer.android.com/reference/android/telephony/TelephonyManager
- https://developer.android.com/develop/connectivity/wifi/wifi-scan
- https://developer.android.com/develop/connectivity/wifi/wifi-rtt
- https://developer.android.com/develop/connectivity/vpn
- https://operations.osmfoundation.org/policies/tiles/
