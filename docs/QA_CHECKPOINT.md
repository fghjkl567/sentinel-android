# Skewy · 20.12.2026 · контрольная точка / QA checkpoint

Приёмка открыта. См. результаты от 21 декабря и задание для продолжения ниже. / Acceptance remains open. See the 21 December results and handoff below.

## Проверенные исходники / Verified inputs

- AOSP x86_64 API 29, 23, 35, 36. RC 557bea40a73341b5789e3f63cb0c27d1ae607e86 (код приложения совпадает с 8bf966a94407d61ce512614acd333788aa1538e0), 29 JVM, 53 instrumentation per API. Diagnostics 978f427b3f3db051c9bc81031f911d961764d73d → 60bb2df7d921d27c3b3eccd57bc62fd3d9074a4b after PIN delay fix, 43 JVM, 46 instrumentation per API. All 8 smoke checks passed. System phone ANR in first API 36 RC run. API 23 RC microphone denial, grant and start/stop verified with host audio disabled. Реальные устройства и запись звука не проверены.
- SHA-256 исходной матрицы / prior AOSP debug and test APKs (978f427 prefix identifies the work directory, APK includes the fix from 60bb2df).
~~~
dd79d950ae42f22b10320baef6001151ad611adceea6d104f8180f7b89127404  557bea4-debug.apk
ca71a1cb6fe1745e9a0f39c125c201a524796b01d7010a3065f9c02ab29c4f3c  557bea4-test.apk
ec9b66a16ae2e5763c621ae297642c131c5bc92dcc044b818dfeda7cb25b1b80  978f427-debug.apk
def8e6b192799d09ca548881a38092d43e53ddc457e7fe860436c56103e26068  978f427-test.apk
~~~

## Новые кандидаты / New candidates

Отдельные сборки с временными ключами, без публикации. / Separate disposable keys. Keys discarded. APK v1/v2, single signer, strict JAR verification of AAB against the same certificate and SHA256SUMS passed. No production signing. Debug/release JVM tests RC 29 each, consolidated Diagnostics 56 each. Both passed 23 Python tests. Lint debug/release 0 errors, 11 warnings each. Kept 4 synchronous preference writes for lifecycle and key/PIN persistence and 7 dependency upgrade notices pending separate compatibility testing. Explicit backup exclusions and launcher icon added. Diagnostics uses RC cellular compatibility checks and guards unprocessed audio on API 23. No lint baseline changes.

SHA-256 APK, AAB и сертификата / certificate. Only valid for these builds. A new temporary key changes release digests.
~~~
candidate
ca71a1cb6fe1745e9a0f39c125c201a524796b01d7010a3065f9c02ab29c4f3c  app-debug-androidTest.apk
7af174e42a4d212bfff27f14dbaf5b30957cced1fee015252e705481b00d9805  app-debug.apk
cca0d8d0985201093a6231c735b4ffe2760273dfaaea84150cd915f0f94a6335  app-release.apk
238f612bceba6840c6e6322639b8458371588141c28af5dd5cbf17d1d5ef48a6  app-release.aab
ccdc9045acd90401c3bc8a076158278e1b772f3648ed194230c0b211b521e588  qa.der
~~~
~~~
integration
c35522606689643585c256c2b5772f4b5bac453b8f36aebc7ada07dfeec9a301  app-debug-androidTest.apk
8c8c2439a63f0c389e1a0e0b6e8e020a2cac4a7cc367ad60b4fc4c5b640653aa  app-debug.apk
660b971de3ae6baa83285e6ea902624c15fcce23dd2cbd4e5fe752641e80ed9c  app-release.apk
38af16132f7fe6c72f0a802c1ab16126e6de7ef0fe68154dff80e7df92f057af  app-release.aab
ce77d6862af0858071137b5fa31aef97df1548def6565920f35243f8010b13a0  qa.der
~~~

## Следующие проверки / Resume here

1. Google APIs • qa/rc-device-matrix e1c86d1ff65215410f822e370780c96dfe08a43e. Use its qa/rc-candidate.json and tools/device_matrix_smoke.py. Master 018e19a6e6482cf726a8a58d22719fc378bde8e6 run 50169342755, four core jobs passed, artifact 17169119558. ZIP de6e36ebea399d2c9d8ec49dbacdaa8adc0cffe59a42c2a08a02a9a11fd1fab6 and APK 2cc7d2666d6d63645978130f2ebcb96cffe44750bbb5932c0fac734b06d823e6 verified.

### 21 декабря 2026 / 21 December 2026

Google APIs x86_64, master APK above only. Local smoke results below are separate from required CI gates.

| API | Загрузка / Boot | Результат / Result |
| --- | --- | --- |
| 26 | 39.6 s | Two initial attempts failed to clear main. Local runner patch passed 7/7 with no captured ANR or fatal exception. |
| 28 | 55 s | Smoke passed. Google Search ANR. |
| 30 | 66 s | Smoke passed. Google Search ANR. |
| 31 | 171 s | First AVD lacked space. After recovery, System UI ANR before installation. Fresh KVM run on 22 December passed all seven checks (105 s boot). |
| 33 | 85 s / 50 s | Google APIs r17 booted twice. System UI ANR during SystemUIAuxiliaryDumpService blocked the first two runs before installation. A fresh KVM run passed all seven checks on 22 December (214 s boot). Dialer and keyboard ANRs on first boot. |
| 35 | 82 s | Initial System UI and phone ANRs blocked installation. Fresh AVD passed smoke with two Google Play services ANRs. |
| 36 | 102 s | Viewport readiness failed before install. Phone, System UI and Google processes reported ANRs. One retry lacked /dev/kvm access. After KVM recovered, the next fresh AVD failed initial readiness with a com.android.phone ANR before installation. |

API 26 used the [tested runner patch](qa/api26-logcat.patch) against e1c86d1. It reads the crash buffer without clearing logs on the disposable emulator. Boot and final logs were retained locally. Both mocked tests passed, including the failure path for an unreadable buffer. The QA branch remains unchanged because its push trigger runs the device matrix. To reproduce, apply the patch in a clean local checkout of e1c86d1 and run `python3 tools/test_device_matrix_smoke.py` before the pinned smoke test.

API 33 storage workaround. The first manual download failed integrity validation and was discarded. The replacement archive matched the Google SDK manifest (1,707,857,511 bytes, SHA-1 2b96f5bd5c79bfe1cc645e70b3e630b5755d9711). Sparse extraction used 3.1 GiB. Temporary AVD data lived in tmpfs. First boot used 2 cores and 3072 MiB, reboot 3 cores and 4096 MiB. Both stopped at initial readiness with the unmodified runner. Neither attempt reached the app.

2. Обновление и данные / Upgrade and data. AOSP API 29 instrumentation passed for RC 1332a951a147552537f1fcd173cae3516bff88c2 (53/53) and Diagnostics 850a1032f8e7275ea3bc880bae0a581c7ee7558f (55/55). APK hashes above. Both debug APKs and the original RC 557bea4 shared signing certificate SHA-256 dcd825b326d66cd2dcef09f992c2a295aa948c10a8d7b9511f8b42da460c5be6. API 29 same-version debug replacement passed using adb install -r from 557bea4 to 1332a95 to 850a103. After correcting swipe coordinates, waiting for package replacement and collecting journal rows across scroll positions, both cold launches required the original PIN despite disabled auto-lock. Manual lock was applied before each replacement. RC rejected an incorrect PIN and remained locked after force-stop. Both retained microphone permission and AUDIO entries at 13:31:39 and 13:31:48. Diagnostics showed the grant prompt after ADB revocation. No ANR or fatal exception in the captured final logcat. This does not verify a signed release upgrade.

Diagnostics API 23 passed AudioDiagnosticsTest and AudioHardwareCapabilitiesInstrumentedTest (2/2), microphone denial then grant, start and stop, displayed 48 kHz. Host audio disabled. No physical device or real microphone verified.

### Замена release-APK / Release APK replacement

API 29 AOSP, 0.1.0, versionCode 1 throughout. Built original.apk from 557bea4 offline. Verified the input APK hashes above and re-signed copies from 1332a95 (candidate.apk) and 850a103 (integration.apk) with the same temporary key as original.apk. All three passed v1/v2 verification and shared the certificate below. Private key discarded. Both adb install -r replacements preserved manual lock across cold launch, PIN, disabled auto-lock, microphone grant and AUDIO rows at 16:36:59 and 16:37:08. RC rejected a wrong PIN and stayed locked after force-stop. Diagnostics reflected permission revocation. No ANR or fatal exception in captured logcat. Higher version codes and production signing remain untested.

~~~
a62f9f70a39ac48fa73b95bdd8065533124ca2b71818a92ad48630afc3a7c4a6  candidate.apk
eb3e87d2465c34454545097d9e79d53680b7921ebefa31a5def41eafee2490a0  integration.apk
9449d696fa2d1a77dc54559faf3512820b2c88993214b4d9be1a49777eaea483  original.apk
8bc4d9213d7388ff2c1b690e2e4de03528efccfa00c4d08e571a02fc62e1e6ad  qa.der
~~~

### Сверка веток / Branch review

GitHub API snapshot before this documentation update. RC a1cf32e726caa689c5b23d3ba39928e975511821 contains master 018e19a and main d87f8c4. Neither RC nor Diagnostics 5874ce5238e0c93fa07c4159bb96440ea31adbb8 had a workflow run for that SHA. Local merge-tree previews found conflicts in android-ci.yml and release.yml for #10 against RC and 16 documentation files for #7 against Diagnostics. No refs changed during previews.

3. Проверка веток. 41 remote heads matched local references before this checkpoint. All 11 PRs were drafts. #19 → #5 already in RC ancestry. Runs 50266442765 (build, release-validation) and 50265264796 (API 23/29) failed with no recorded steps for failed jobs and logs unavailable (BlobNotFound). Cause unknown. #1 vault job failed. #2/#4/#6 heads in RC. #11 M29 → #12 M06 and #13 M11.1 in Diagnostics. The conflict counts above describe the pre-merge trees. Preserve branch history. No automatic promotion. Require successful exact-candidate gates before master then main. No paid Actions, force-push or releases.

### Согласование веток / Branch reconciliation

PR #10 (971744c68a2f3b0576f1918010e1a49771811343) reviewed against ca6bbe1. Retained the RC workflows unchanged. The rollout already shares build artifacts and uses a cold API 29 boot. RC additionally requires smoke tests, KVM, APK hash checks and complete instrumentation results. Clean API 23 caches stay opt-in. Signing remains isolated from publication and requires successful master CI. Local checks do not establish hosted CI success.

PR #7 (33dcf9a9739731ad8d1655c56e0b331e2ef6cb9b) reconciled with d38c397. Adopted the bilingual index, guides, contracts and illustrations. Retained current build, PIN, privacy, architecture and signing guidance. See [documentation](README.en.md) for the dated design and acceptance records.

## 22.12.2026 · Проверка API 33 / API 33 smoke test

На новом стенде с KVM все семь проверок API 33 прошли. Два предыдущих зависания System UI не воспроизвелись в этом запуске. Причина зависаний остаётся неизвестной.

Google APIs x86_64 r17, fresh disk-backed AVD, 2 vCPUs, 4096 MiB RAM, SwiftShader, cold boot in 214 s. After a 45 s settling period, the unmodified e1c86d1 runner passed api33-high-density (1440 × 3200, 560 dpi) with the pinned master APK from artifact 17169119558. ZIP and APK SHA-256 matched qa/rc-candidate.json. The app opened, profile refresh and acoustic controls were reachable, and the inspector reflected the ADB microphone grant. No ANR or fatal exception appeared in the captured pre-test and post-test logs.

Separately, Diagnostics b9e7730 passed 56/56 JVM tests and assembleDebug on JDK 17 and Gradle 8.9. The API 33 result applies only to master 018e19a. Hosted CI remains open.

## 22.12.2026 · Проверка API 31 / API 31 smoke test

На API 31 прошли все семь проверок. В сохранённых журналах Android нет ANR и фатальных исключений. Эмулятор сообщил об ошибках графического буфера.

Google APIs x86_64 r14, fresh disk-backed KVM AVD, 2 vCPUs, 4096 MiB RAM, SwiftShader, 105 s boot and 45 s settling time. The unmodified e1c86d1 runner passed api31-tall (1080 × 2400, 440 dpi) with the verified master 018e19a APK from artifact 17169119558. The emulator reported ColorBuffer lookup and texture binding errors. Visual correctness remains unverified.

Diagnostics 4e6e0ff passed local lintDebug with 0 errors and 11 warnings (4 synchronous preference writes and 7 dependency updates).

## 22.12.2026 · Блокер API 36 / API 36 blocker

На API 36 оба запуска остановились при начальной проверке готовности Android до установки APK. Проверки приложения не выполнялись. Журналы и отчёты сохранены на стенде.

Google APIs x86_64 r07, disk-backed KVM AVD, 4096 MiB RAM, SwiftShader, no snapshots. The e1c86d1 runner used api36-wide with the verified master APK from artifact 17169119558. Both attempts waited 45 s after boot before invoking the unchanged runner.

| Boot | Elapsed | System UI failure before installation |
|---|---|---|
| Fresh, 2 vCPUs | 114.5 s | SystemUIService waited 20,004 ms. Google Play services and the keyboard also reported ANRs. |
| Same AVD restarted, 3 vCPUs | 63.0 s | System UI failed to complete process startup. |

Both reports contain zero app checks. The second run changed both CPU count and AVD state, so the timing difference cannot be attributed to CPU count alone. Keep the readiness check enabled. Revisit with a different image revision or host.

## 23.12.2026 · Смена PIN и холодная загрузка / PIN rotation and cold boot

Diagnostics `6a8a2e4` · AOSP API 34 x86_64 · `headless_api34` · KVM · 2048 MiB · 2 vCPU · `-no-snapshot`
Debug APK SHA-256 `87c126af9a8a94f855959a85283c8af6186a7a89f515c5594b907dddadc20847`

На чистой установке включили PIN, перенесли журнал и сменили код. После полной остановки и запуска того же AVD изменился идентификатор загрузки ядра. Первый проход остановился на диалоге зависшего `com.android.systemui`. После выбора «Подождать» в той же загрузке старый PIN был отклонён, новый открыл приложение. Файл PIN-журнала сохранился, прежний файл не появился.

On a fresh install, enable the PIN, migrate the journal, change the PIN and cold-boot the same AVD. The kernel boot ID changed. A System UI ANR blocked the initial unlock check. After selecting Wait, the old PIN was rejected and the new PIN opened the app. The PIN journal file remained present and the legacy file remained absent. This run did not compare individual records or simulate sudden power loss on physical hardware.

## 23.12.2026 · Обновление журнала / Journal upgrade

Diagnostics `bcbf751` → `dc2947a` · AOSP API 34 x86_64 · `headless_api34` · 2048 MiB · 2 vCPU · KVM

| Debug APK | SHA-256 |
|---|---|
| `bcbf751` | `bf7f1cc497628edd875bd12a874a4443af366238a45e99d2d23553e5c3a93cbc` |
| `dc2947a` | `5feaa0dbdc829d6af7fcfffcf2724dce56a6387d6bac2602a6da195c01534dae` |

1. В прежней версии задали PIN, запустили и остановили измерение, затем вручную заблокировали приложение. При загрузке AVD дождались ответа System UI через «Подождать».
2. Установили новую версию с той же отладочной подписью через `adb install -r`. Блокировка сохранилась. После входа со старым PIN отдельно подтвердили перенос журнала.
3. После переноса и повторно после смены PIN и перезапуска процесса совпали количество, текст и время двух записей AUDIO (13:42:28 и 13:42:37). Старый PIN отклонён, новый открыл журнал. Прежний файл не появился снова.

On the older build, configure an app PIN, start and stop measurement, then lock manually. The emulator required Wait on a System UI ANR during startup. Replace the APK with `adb install -r` using the same debug signer. The lock survived. Unlock with the original PIN and explicitly migrate the journal. Both AUDIO records matched by count, message and timestamp after migration and again after PIN rotation and process restart. The previous PIN failed, the new PIN opened the journal and the legacy file remained absent.

Установленный пакет не имел флага `ALLOW_BACKUP`. На AVD с единственным транспортом `com.android.localtransport/.LocalTransport` временно включили Backup Manager. Для `bmgr backupnow --monitor dev.sentinel.android` ответ по пакету — `Backup is not allowed`. Вернули Backup Manager в выключенное состояние.

The installed package lacked `ALLOW_BACKUP`. With only LocalTransport active, Android reported `Backup is not allowed` for Sentinel even though the overall backup command returned success. Backup Manager was disabled again. Release upgrade, restore and OEM device transfer remain open.

На физическом устройстве ещё предстоит проверить обновление релизной сборки, восстановление и перенос данных.

## 23.12.2026 · AndroidKeyStore и маркер / AndroidKeyStore and marker

Diagnostics `12fab5d` · AOSP x86_64 · KVM · 2048 MiB · 2 vCPU · Gradle 8.9 · `scripts/run-local-ci.sh --offline`

| API | AndroidKeyStoreIntegrationTest | fastCheck | Всего / Total |
|---|---|---|---|
| 23 | 4/4 | 3 s | 101 s |
| 34 | 4/4 | 353 s | 522 s |
| 35 | 4/4 | 4 s | 215 s |

На API 34 после отмены первой попытки повторный прогон прошёл полностью. Проверены 181 JVM-тест, JaCoCo (96,6% строк и 85,8% ветвей) и Lint (0 ошибок, 12 предупреждений). На API 23 и 35 Gradle использовал актуальные результаты JVM. На каждом AVD заново проверены чтение и отзыв ключа AES, отсутствие исходного ключа HMAC при открытии журнала или проверке PIN, отказ при замене ключа под прежним именем.

В отдельной проверке на API 34 поверх `dc2947a` установили debug-сборку и открыли перенесённый журнал. В фоне смоделировали незавершённую запись пустым файлом `sentinel-vault-destroyed.new`. Возврат в тот же процесс и запуск после принудительной остановки показали только сообщение о недоступности. Контрольные суммы журнала, маркера миграции и манифеста совпали с исходными. Временный файл остался на месте.

The first API 34 attempt was cancelled. Its full rerun passed 181 JVM tests, both JaCoCo tasks (96.6% lines, 85.8% branches) and lint (0 errors, 12 warnings). API 23 and 35 reused the JVM results. Fresh tests on each AVD covered AES key persistence and revocation, missing HMAC keys for the journal and PIN verifier, and same-alias replacement.

A separate API 34 debug upgrade from `dc2947a` opened the migrated journal. After staging an empty `sentinel-vault-destroyed.new` in the background, both same-process resume and launch after force-stop showed only an unavailable state. The sidecar remained, with unchanged hashes for the journal, migration intent and manifest. These emulator checks do not establish TEE or StrongBox protection.

## 23.12.2026 · Сеть, приватность и 320 dp / Cellular, privacy and 320 dp

Diagnostics `eb37d98` · AOSP API 34 x86_64 · `headless_api34` · KVM · 2048 MiB · 2 vCPU
Debug APK SHA-256 `69f6c8f087081ac1d5f8c828108b513bc0fa64226e83dea05daaed3c48b94802`

Пройдены `./gradlew --offline fastCheck assembleDebug` (JaCoCo 97,7% строк / 87,4% ветвей, Lint 0 ошибок) и `tools/internal_smoke.py` (6/6 проверок на штатной сборке с `FLAG_SECURE`). Подтверждена блокировка `screencap` в штатной сборке. На ширине 320 dp при масштабе шрифта 200% на русском и английском проверены верхние кнопки, профиль устройства, акустическая диагностика (ожидание, запуск, остановка, `-78,0 dBFS` RU / `-77.9 dBFS` EN), разделённые карточки локальной сотовой сети и OpenCellID с явными подписями недоступных значений, объединённый раздел «Приватность, блокировка и журнал», прокручиваемый экран настройки PIN, экстренная блокировка, объединённые переключатели (≥48 dp), экран разблокировки и журнал событий. У всех необрезанных элементов управления подтверждены области нажатия ≥48 dp и порядок узлов сверху вниз. Для обновления 8 снимков экрана 720×1280 в README использована временная демосборка без чувствительных данных, после чего `FLAG_SECURE` сразу восстановлен. Проверка озвучивания TalkBack и радиоданных на физическом устройстве остаётся открытой.

Passed `./gradlew --offline fastCheck assembleDebug` (JaCoCo 97.7% lines / 87.4% branches, Lint 0 errors) and `tools/internal_smoke.py` (6/6 checks on the regular `FLAG_SECURE` build). Confirmed `screencap` is blocked on the regular build. At 320 dp and 200% font scale in both Russian and English, verified stacked top controls, device profile, acoustic diagnostics (idle, start, stop, `-78,0 dBFS` RU / `-77.9 dBFS` EN), separated local cellular and optional OpenCellID cards with explicit unavailable labels, the grouped Privacy, lock and journal section, scrollable PIN setup, Emergency lock, merged Switch rows (≥48 dp), unlock flow and event journal. Unclipped interactive controls met ≥48 dp touch targets and top-to-bottom traversal order. A temporary demo build refreshed 8 720×1280 screenshots with no sensitive data, and `FLAG_SECURE` was restored immediately. Spoken TalkBack walkthrough and real modem observations on a physical device remain open.

## 23.12.2026 · Вторичные экраны и матрица API 23/34/35 / Secondary screens and API 23/34/35 matrix

Diagnostics `38cc6c2` · AOSP x86_64 · KVM · 2048 MiB · 2 vCPU · `scripts/run-local-ci.sh --offline`
Debug APK SHA-256 `f88b82e90dfd7dd29cef926aa24d8ebd8ca53356d13f859067c88c3bbd5a997f`

На `headless_api34` повторно пройден `tools/internal_smoke.py` (6/6) и проверены подробный вид и все вторичные экраны на ширине 320 dp при масштабе шрифта 200% на русском и английском без замечаний по областям нажатия (≥48 dp) и порядку обхода: подробный профиль устройства (`Предпочтительный выход` без пустого прочерка), TalkBack-описания ползунка порога (`Порог уровня` / `Level threshold`) и обоих графиков (`График спектра: 10 полос` / `История спектра: 48 из 48 кадров`), подробная справка GSM и список незапрашиваемых разрешений, прокручиваемые экраны **Смена PIN**, **Разблокировать Sentinel**, **Перенос журнала** и **Отключение PIN** (включая завершение отключения PIN). Переснят `home.png` с равной высотой верхних кнопок; `FLAG_SECURE` восстановлен и подтверждён.

| API | AndroidKeyStoreIntegrationTest | fastCheck | Всего / Total |
|---|---|---|---|
| 23 | 4/4 | 3 s | 79 s |
| 34 | 4/4 | 8 s | 146 s |
| 35 | 4/4 | 2 s | 123 s |

On `headless_api34`, `tools/internal_smoke.py` passed (6/6), and Detailed view plus all secondary screens passed at 320 dp and 200% font scale in both Russian and English with zero ≥48 dp touch-target or traversal-order issues: detailed preferred output without bare dashes, TalkBack descriptions for the threshold slider (`Level threshold`) and both acoustic charts (`Spectrum chart: 10 bands` / `Spectrum history: 48 of 48 frames`), GSM reference and individual non-requested permissions, plus scrollable **Change PIN**, **Unlock Sentinel**, **Migrate journal** and **Disable PIN** flows (including completing PIN removal). Refreshed `home.png` with equal-height top buttons and restored `FLAG_SECURE`. Offline `scripts/run-local-ci.sh --offline` passed 4/4 `AndroidKeyStoreIntegrationTest` on API 23 (79 s), API 34 (146 s) and API 35 (123 s). Spoken TalkBack walkthrough and physical-device checks remain open.

## 23.12.2026 · M30: OpenCellID и эвристики сотовой сети / M30: OpenCellID and cellular heuristics

Diagnostics `0566a4f` → `794fe2d` · AOSP API 34 x86_64 · `headless_api34` · KVM · 2048 MiB · 2 vCPU
Debug APK SHA-256 `cf7793aea665bac199322b1ab05dfa10ae5cdc3c26f50197c1c18ce2f5763be5`

Пройдены `./gradlew --offline fastCheck assembleDebug` (JaCoCo 97,7% строк / 87,4% ветвей, Lint 0 ошибок), `scripts/run-local-ci.sh --offline` на API 34 (4/4 `AndroidKeyStoreIntegrationTest`, 157 с) и `tools/internal_smoke.py` (6/6 на штатной сборке с `FLAG_SECURE`). В `0566a4f` усилена работа OpenCellID (запрет HTTP-редиректов, разбор HTTP 200 error body без эха сырого ответа сервера, TTL кэша 15 минут с очисткой при блокировке, предпросмотр отправляемых полей MCC/MNC/TAC/LAC/Cell ID/RAT). В `794fe2d` добавлены расчёт возраста сотовых наблюдений и пометка устаревшего кэша (>60 с), а также RAT-осведомлённые эвристики (`RAT_DOWNGRADE_TO_2G`, `RAT_CHANGED`, `OPERATOR_CHANGED`, `AREA_CODE_CHANGED`, `STALE_CELL_CACHE`, `MULTIPLE_SERVING_CELLS`, `NEIGHBOR_LIST_DROPPED`, сравнение скачков сигнала только внутри одной технологии). Проверка реальных радиоданных и сетевых ответов OpenCellID на физическом устройстве с SIM остаётся открытой.

Passed `./gradlew --offline fastCheck assembleDebug` (JaCoCo 97.7% lines / 87.4% branches, Lint 0 errors), `scripts/run-local-ci.sh --offline` on API 34 (4/4 `AndroidKeyStoreIntegrationTest`, 157 s) and `tools/internal_smoke.py` (6/6 on the regular `FLAG_SECURE` build). `0566a4f` hardened OpenCellID (disabled redirects, HTTP 200 error parsing without raw server echoes, 15-minute cache TTL cleared on lock, pre-send preview of MCC/MNC/TAC/LAC/Cell ID/RAT). `794fe2d` added cellular observation age and >60 s stale-cache labeling plus RAT-aware heuristics (`RAT_DOWNGRADE_TO_2G`, `RAT_CHANGED`, `OPERATOR_CHANGED`, `AREA_CODE_CHANGED`, `STALE_CELL_CACHE`, `MULTIPLE_SERVING_CELLS`, `NEIGHBOR_LIST_DROPPED`, same-RAT-only signal-step comparison). Live modem and OpenCellID network checks on a physical phone with a SIM remain open.

## 23.12.2026 · 0.3.1: переключаемые модули и 320 dp / 200% / 0.3.1: toggleable modules and 320 dp / 200%

`feature/modular-architecture` `aa3ba79` · AOSP API 34 x86_64 · `headless_api34` · KVM · 2048 MiB · 2 vCPU
Debug APK SHA-256 `afbaf9f1acb45b871df01bcc791eb4b6c11dc1cf00bfdc7ccb141ddb059c6606`

Пройдены `./gradlew --offline fastCheck assembleDebug` (222/222 JVM-тестов, JaCoCo 98,0% строк / 87,6% ветвей, Lint 0 ошибок), `python3 -m unittest discover -s tools` (24/24) и `tools/internal_smoke.py` (6/6 на штатной сборке с `FLAG_SECURE`). На ширине 320 dp (`720×1280` @ 360 dpi) при масштабе шрифта 200% на русском и английском пройдены 13/13 проверок: блокировка `screencap` через `FLAG_SECURE`, области нажатия >=48 dp без обрезки для кнопки `Модули: 4/4` / `Modules: 4/4`, всех 4 переключателей и кнопки «Включить все модули», независимое отключение OpenCellID (`3/4`) с сохранением локальной сотовой диагностики, сохранение настроек после `force-stop`, автоматическая блокировка OpenCellID с подсказкой при выключении сотовой сети (`2/4`), скрытие всех 4 опциональных модулей (`0/4`) с сохранением обязательных разделов приватности и защиты, и возврат к `4/4`. Обновлены `docs/screenshots/home.png` и добавлен `docs/screenshots/modules.png` через временную демосборку с немедленным восстановлением `FLAG_SECURE`. Проверка озвучивания TalkBack и физического устройства остаётся открытой.

Passed `./gradlew --offline fastCheck assembleDebug` (222/222 JVM tests, JaCoCo 98.0% lines / 87.6% branches, Lint 0 errors), `python3 -m unittest discover -s tools` (24/24) and `tools/internal_smoke.py` (6/6 on the regular `FLAG_SECURE` build). Verified 13/13 checks at 320 dp (`720×1280` @ 360 dpi) and 200% font scale in both RU and EN: `FLAG_SECURE` blocking `screencap`, >=48 dp unclipped touch targets for `Modules: 4/4`, all 4 switches and `Enable all modules`, independent OpenCellID disable (`3/4`) keeping local cellular intact, preference persistence across `force-stop`, disabling Cellular disabling OpenCellID with hint (`2/4`), hiding all 4 optional modules (`0/4`) while preserving mandatory privacy and protection sections, and restoring `4/4`. Refreshed `docs/screenshots/home.png` and added `docs/screenshots/modules.png` via a temporary demo build with immediate `FLAG_SECURE` restoration. Spoken TalkBack walkthrough and physical-device checks remain open.

## 24.12.2026 · Матрица Top-25 устройств и границы API 23/34/35 / Top-25 device matrix and API 23/34/35 boundaries

`feature/top25-device-emulation-qa` · AOSP x86_64 · KVM · 2048 MiB · 2 vCPU · Gradle 8.9
Debug APK SHA-256 `e11739b7785a582c804098ad742c784e2290cc059122ec9501646ec9d7ed19a5`

Пройдены `./gradlew --offline fastCheck assembleDebug assembleDebugAndroidTest` (381/381 Kotlin JVM-тест: 72 в `:core:model` и 309 в `:app`, включая 100/100 параметризованных проверок `Top25DeviceMatrixTest` для 25 профилей устройств; JaCoCo 98,0% строк / 87,6% ветвей; Lint 0 ошибок) и `python3 -m unittest discover -s tools` (22/22). На локальном стенде AOSP выполнены живые эмуляции по всем трём границам API и прогон всех 25 конфигураций экрана/плотности/шрифта на API 34 (от Samsung Galaxy S24 Ultra `1440×3120 @600 dpi` и Galaxy Z Fold 6 `1856×2160 @374 dpi` до компактного 320 dp `720×1280 @360 dpi` при шрифте 200%): 25/25 запусков без сбоев с подтверждённым `FLAG_SECURE`.

| Стенд / Stand | Прогон / Suite | Результат / Result |
|---|---|---|
| `headless_api34` (API 34) | Live Top-25 viewport/density/font sweep | **25/25 PASS**, `FLAG_SECURE=OK`, 0 crashes |
| `headless_api34` (API 34) | `tools/internal_smoke.py` + `AndroidKeyStoreIntegrationTest` | **6/6 smoke PASS**, **4/4 KeyStore OK** (49.6 s) |
| `headless_api23` (API 23, `minSdk`) | Clean launch + `AndroidKeyStoreIntegrationTest` | Launch OK (1.7 s, 0 crashes), **4/4 KeyStore OK** (23.1 s) |
| `headless_api35` (API 35, `targetSdk`) | `tools/internal_smoke.py` + `AndroidKeyStoreIntegrationTest` | **6/6 smoke PASS**, **4/4 KeyStore OK** (31.1 s) |

Passed `./gradlew --offline fastCheck assembleDebug assembleDebugAndroidTest` (381/381 Kotlin JVM tests: 72 in `:core:model` and 309 in `:app`, including 100/100 parameterized assertions in `Top25DeviceMatrixTest` across 25 device profiles; JaCoCo 98.0% lines / 87.6% branches; Lint 0 errors) and `python3 -m unittest discover -s tools` (22/22). Live AOSP local-stand emulations passed across all 25 viewport/density/font-scale profiles on API 34 (Samsung Galaxy S24 Ultra, Z Fold 6, Pixel 9 Pro/8a/7/6a, Xiaomi 14/Redmi Note 13 Pro/13C, POCO X6 Pro, OnePlus 12/Nord CE 4, Nothing Phone 2a, Motorola Edge 50 Pro/G84, Sony Xperia 1 VI, ASUS Zenfone 11 Ultra, Honor Magic 6 Pro, Oppo Reno 12, Vivo X100, and Compact 320 dp @ 200% font scale) with zero crashes and verified `FLAG_SECURE`, plus `AndroidKeyStoreIntegrationTest` 4/4 on API 23, 34 and 35 and `tools/internal_smoke.py` 6/6 on API 34 and 35. Physical-device radio, BLE/Wi-Fi hardware and TEE/StrongBox verification remain open.

## 24.12.2026 · FFT-окна, Mic Hold, база БС и регулируемые лимиты / FFT windows, Mic Hold, cell baseline & adjustable limits

`feature/docs-architecture-roadmap-sync` · AOSP API 34 x86_64 · `headless_api34` · KVM · 2048 MiB · 2 vCPU · Gradle 8.9
Debug APK SHA-256 `c2af48eae46e91d2c2898f82872a59bf8eae684f45036eb84ff959b6e1af9f62`

Пройдены `./gradlew --offline fastCheck assembleDebug assembleDebugAndroidTest` (включая `FftWindowAndMicHoldTest`, `CellBaselineTrackerTest`, `StorageBudgetCatalogTest`, `SensitiveClipboardTest`, `RoadmapParityTest` и `Top25DeviceMatrixTest`; JaCoCo 98,0% строк / 87,6% ветвей; Lint 0 ошибок), `python3 -m unittest discover -s tools` (22/22), `tools/internal_smoke.py` (**6/6 PASS** на `headless_api34`) и `AndroidKeyStoreIntegrationTest` (**4/4 OK**, 53,1 с на `headless_api34`). Подтверждены регулируемые опциональные лимиты и сроки хранения (`StorageLimitsConfig` / `StorageLimitsStore`, включая режимы без лимита/без срока) и защищённое копирование отчёта с `EXTRA_IS_SENSITIVE` на Android 13+.

Passed `./gradlew --offline fastCheck assembleDebug assembleDebugAndroidTest` (including `FftWindowAndMicHoldTest`, `CellBaselineTrackerTest`, `StorageBudgetCatalogTest`, `SensitiveClipboardTest`, `RoadmapParityTest` and `Top25DeviceMatrixTest`; JaCoCo 98.0% lines / 87.6% branches; Lint 0 errors), `python3 -m unittest discover -s tools` (22/22), `tools/internal_smoke.py` (**6/6 PASS** on `headless_api34`) and `AndroidKeyStoreIntegrationTest` (**4/4 OK**, 53.1 s on `headless_api34`). Verified optional user-adjustable storage/retention limits (`StorageLimitsConfig` / `StorageLimitsStore`, including unlimited/no-expiry modes) and Android 13+ `EXTRA_IS_SENSITIVE` clipboard handling.

## 24.12.2026 · SAF-треки маскировки, калибровочные тоны, хронология БС и приватность / Masking SAF tracks, calibration tones, cell timeline & privacy guidance

`feature/privacy-guidance-journal-filter-qa` · AOSP API 34 x86_64 · `headless_api34` · KVM · 2048 MiB · 2 vCPU · Gradle 8.9
Debug APK SHA-256 `9e89d0960ca0b770bed8bde2a20b5f05f389b2e64cdd634845fe3792d397a137`

Пройдены `./gradlew --offline fastCheck assembleDebug assembleDebugAndroidTest` (включая `MaskingMixConfigTest`, `AcousticCalibrationToolsTest`, `CellTimelineAndLocationContextTest`, `AppPrivacyGuidanceCatalogTest`, `RoadmapParityTest` и `Top25DeviceMatrixTest`; JaCoCo 98,0% строк / 87,6% ветвей; Lint 0 ошибок), `python3 -m unittest discover -s tools` (22/22), `tools/internal_smoke.py` (**6/6 PASS** на `headless_api34`) и `AndroidKeyStoreIntegrationTest` (**4/4 OK**, 53,3 с на `headless_api34`).

Passed `./gradlew --offline fastCheck assembleDebug assembleDebugAndroidTest` (including `MaskingMixConfigTest`, `AcousticCalibrationToolsTest`, `CellTimelineAndLocationContextTest`, `AppPrivacyGuidanceCatalogTest`, `RoadmapParityTest` and `Top25DeviceMatrixTest`; JaCoCo 98.0% lines / 87.6% branches; Lint 0 errors), `python3 -m unittest discover -s tools` (22/22), `tools/internal_smoke.py` (**6/6 PASS** on `headless_api34`) and `AndroidKeyStoreIntegrationTest` (**4/4 OK**, 53.3 s on `headless_api34`).

## 24.12.2026 · Карта БС (опасные/неопасные), локальный DNS-VPN и The Unlicense / Map tower layer, local DNS VPN & The Unlicense

`feature/unlicense-docs-and-final-qa` · AOSP API 34 x86_64 · `headless_api34` · KVM · 3072 MiB · 3 vCPU · Gradle 8.9
Debug APK SHA-256 `192f1ee48f35e708dbd45cd83709250f1544456f1cba78beb163c01fe32384be`

Пройдены `./gradlew --offline --max-workers=4 fastCheck assembleDebug assembleDebugAndroidTest` (включая `MapLayerModelTest`, `MapLayerViewModelTest`, `NetworkMetadataEngineTest`, `NetworkDiagnosticsViewModelTest`, `ModuleConfigStoreTest` для 10/9 модулей, `RoadmapParityTest` и `Top25DeviceMatrixTest`; JaCoCo 98,0% строк / 87,6% ветвей; Lint 0 ошибок), `python3 -m unittest discover -s tools` (22/22), `tools/internal_smoke.py` (**6/6 PASS** на `headless_api34`) и `AndroidKeyStoreIntegrationTest` (**4/4 OK**, 53,4 с на `headless_api34`).

Passed `./gradlew --offline --max-workers=4 fastCheck assembleDebug assembleDebugAndroidTest` (including `MapLayerModelTest`, `MapLayerViewModelTest`, `NetworkMetadataEngineTest`, `NetworkDiagnosticsViewModelTest`, `ModuleConfigStoreTest` for 10/9 modules, `RoadmapParityTest` and `Top25DeviceMatrixTest`; JaCoCo 98.0% lines / 87.6% branches; Lint 0 errors), `python3 -m unittest discover -s tools` (22/22), `tools/internal_smoke.py` (**6/6 PASS** on `headless_api34`) and `AndroidKeyStoreIntegrationTest` (**4/4 OK**, 53.4 s on `headless_api34`).

## 24.12.2026 · Сводная матрица 0.3.5 (offline-сборка + API 23/34/35) / Consolidated 0.3.5 matrix (offline flavor + API 23/34/35)

`integration/0.3.5-consolidated` / `stabilization/diagnostics` · AOSP x86_64 · KVM · 3072 MiB · 3 vCPU · Gradle 8.9
Debug APK SHA-256 `5c3661cb0e61b30be6c9e6787363ae90f0fcceb8b5d474c85997944628090836`

| Проверка / Check | Стенд / Target | Результат / Result |
|---|---|---|
| `-Psentinel.offline=true assembleDebug` | Merged manifest check | **PASS**, разрешение `INTERNET` отсутствует / `INTERNET` absent |
| `fastCheck` (`:core:model` + `:app`) | Local JVM + Robolectric API 34 | **PASS**, JaCoCo **98,0% / 87,6%**, Lint **0 ошибок** |
| `headless_api23` (`minSdk 23`) | Clean launch + `AndroidKeyStoreIntegrationTest` | Launch OK (1.9 s, 0 crashes), **4/4 KeyStore OK** (29.2 s) |
| `headless_api34` (API 34) | `tools/internal_smoke.py` + `AndroidKeyStoreIntegrationTest` | **6/6 smoke PASS**, **4/4 KeyStore OK** (53.4 s) |
| `headless_api35` (`targetSdk 35`) | `tools/internal_smoke.py` + `AndroidKeyStoreIntegrationTest` | **6/6 smoke PASS**, **4/4 KeyStore OK** (30.8 s) |

## 24.12.2026 · Первая приёмка на физическом устройстве (Android 14 / API 34) / First physical-device verification (Android 14 / API 34)

`stabilization/diagnostics` `ef6e155` · Physical OEM device (`arm64-v8a`, Android 14 / API 34, `1080×2400 @ 480 dpi`, `android.hardware.hardware_keystore=41` / TEE, `audio.pro`, `audio.low_latency`, `telephony`, `bluetooth_le`, `wifi`, `nfc`).
- Debug APK SHA-256: `5c3661cb0e61b30be6c9e6787363ae90f0fcceb8b5d474c85997944628090836`
- Instrumentation APK SHA-256: `289176c82191bb76937938a71ef036bc572a20a2d1004591d0561a0cdb0702d0`

| Проверка / Check | Результат / Result | Примечание / Notes |
|---|---|---|
| `AndroidKeyStoreIntegrationTest` | **4/4 PASS** | Реальный аппаратный TEE (`hardware_keystore=41`): AES-GCM, pepper, защита от подмены ключа, HMAC PIN-верификатор |
| `AudioDiagnosticsTest` | **1/1 PASS** | Реальный микрофон: 2 полных цикла захвата `AudioRecord`, конечный dBFS/спектр БПФ и чистое освобождение |
| `AudioHardwareCapabilitiesInstrumentedTest` | **1/1 PASS** | Чтение профиля без запроса прав: `48/44,1/32/16 кГц`, `UNPROCESSED` и 18–21 кГц заявлены, выход `48000 Гц · 192 кадров/буфер` |
| Полный прогон (`am instrument`) | **OK (6 tests) · 14.2 s** | Все 6 инструментальных и аппаратных тестов прошли на физическом телефоне |
| `FLAG_SECURE` и защита экрана | **PASS** | Подтверждён флаг `SECURE` в `dumpsys window windows`; захват защищённого экрана заблокирован |
| Живой обход модулей и `ModuleConfigStore` | **PASS · 0 crashes / 0 ANR** | Проверены подробный профиль, гигиена (0 активных аудиозаписей), радио-периметр, пассивный `LinkProperties` (Wi-Fi/DNS), карта БС, маскирование, «Проверка комнаты» и сохранение переключения модулей после `force-stop` |

Открытыми для последующей аппаратной приёмки остаются: физическое устройство с Android 6.0 (API 23), проверка живого сотового модема и внешней сверки с активной SIM-картой, живой `LocalDnsVpnService` под реальным трафиком, калибровка реальной АЧХ микрофона, озвучивание TalkBack и обновление подписанной release-сборки с повышением `versionCode`.

First physical OEM verification (`arm64-v8a`, Android 14 / API 34, hardware Keystore v41 / TEE, `audio.pro` / `audio.low_latency`): all **6/6** instrumentation & hardware tests passed in **14.2 s** (`AndroidKeyStoreIntegrationTest` 4/4 on hardware TEE, `AudioDiagnosticsTest` 1/1 on the real microphone, `AudioHardwareCapabilitiesInstrumentedTest` 1/1 reporting `48000 Hz · 192 frames/buffer` and `UNPROCESSED` support), `FLAG_SECURE` verified via `dumpsys window`, and live walkthrough of device profile, hygiene, radio perimeter, passive `LinkProperties`, map layer, audio masking, Room Check, and `ModuleConfigStore` persistence across `force-stop` completed with **0 crashes / 0 ANRs**. Test package `dev.sentinel.android.test` was uninstalled after verification. Remaining hardware checks: physical Android 6.0 (API 23), live SIM modem + external lookup, live `LocalDnsVpnService`, measured microphone frequency response, spoken TalkBack walkthrough, and signed release upgrade with incremented `versionCode`.

## 24.12.2026 · Полная сверка перед 0.5 на коммите `0f73926` / Pre-0.5 exact-commit verification (`0f73926`)

| Проверка / Check | Результат / Result | Детали / Details |
|---|---|---|
| `./gradlew --offline fastCheck` | **PASS** | `:core:model:test` + `:app:testDebugUnitTest` (**345/345 OK**), JaCoCo **98.0% lines / 87.3% branches** (все 8 крипто-классов ≥ 80%), Android Lint **0 errors** |
| `python3 -m unittest discover -s tools` | **22/22 OK** | Все вспомогательные инструменты сборки/проверки |
| `shellcheck scripts/run-local-ci.sh` | **PASS (0 warnings)** | Чистая проверка CI-скрипта |
| `assembleDebug` + `assembleDebugAndroidTest` + `-Psentinel.offline=true assembleDebug` | **PASS** | Все три варианта APK (стандартный, инструментальный, офлайн без `INTERNET`) собраны чисто |
| `headless_api34` (`emulator-5584`) `AndroidKeyStoreIntegrationTest` | **4/4 PASS (57.3 s)** | Реальный провайдер AndroidKeyStore API 34 |
| `headless_api34` (`emulator-5584`) `bmgr backupnow dev.sentinel.android` (LocalTransport) | **PASS (`Backup is not allowed`)** | Подтверждён отказ ОС в резервном копировании с `allowBackup=false`, `fullBackupContent=false`, `data_extraction_rules.xml` |

## Задание для продолжения / Handoff

Продолжай Skewy с этой контрольной точки. Сверь удалённые ветки, инструкции и локальные правки. Используй локальный .env.qa, один эмулятор, до двух Gradle workers. Не повторяй пройденную AOSP-матрицу. Проверь доступ к KVM и место для распаковки SDK и создания AVD. Для API 33 проверенная распаковка разреженного образа и временный AVD в памяти решили проблему места. Не повторяй успешный прогон API 33 без изменения условий. На API 31 сценарий прошёл. На API 36 две попытки заблокированы зависанием System UI. Не повторяй их без смены ревизии образа или стенда. На API 26 используй приложенный патч. Сохрани ошибки Google APIs и используй только указанный APK master. Не повторяй проверенную замену отладочных APK на API 29 без изменений кода. Замены release-APK с одинаковым кодом версии прошли. Продолжай с блокеров Google APIs и проверки статуса обязательных CI-гейтов. Не запускай платные проверки. При появлении следующей версии проверь переход с повышением versionCode. Остановись после двух попыток исправить одну ошибку. Обнови обе дорожные карты по фактам. Сохрани обязательные CI-гейты. Без платных Actions, production-ключей, публикаций и force-push.
