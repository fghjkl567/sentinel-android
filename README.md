<p align="center">
  🇷🇺 <strong>Русский</strong> | <a href="README.en.md">🇬🇧 English</a>
</p>

<p align="center">
  <img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — смартфон, акустические волны и щит приватности" width="100%">
</p>

<h1 align="center">Sentinel</h1>

<p align="center">
  <strong>Знайте, что слышит телефон, какой вышке он доверяет и кто трогал ваш микрофон.</strong>
</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/tag/v0.2.5"><img src="https://img.shields.io/badge/Release-v0.2.5-006859?style=flat-square" alt="Релиз v0.2.5"></a>
  <img src="https://img.shields.io/badge/Android-6.0%2B%20(API%2023--35)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 6.0+ (API 23-35)">
  <img src="https://img.shields.io/badge/Kotlin-2.4%20%C2%B7%20Compose%20M3-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4 и Jetpack Compose Material 3">
  <img src="https://img.shields.io/badge/Tests-535%20JVM%20%C2%B7%2098%25%20Vault%20JaCoCo-1E3A5F?style=flat-square" alt="535 JVM-тестов и 98% покрытия криптоядра">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-The%20Unlicense-4A5568?style=flat-square" alt="Лицензия: The Unlicense"></a>
</p>

<p align="center">
  Sentinel превращает ваш Android в локальный радар акустики, сотовой связи и приватности. Приложение ловит ультразвуковые маяки, замечает внезапный сброс в 2G и предупреждает, если сторонняя программа перехватила микрофон. Все вычисления идут прямо на смартфоне без root, а в отдельной сборке Offline разрешение <code>android.permission.INTERNET</code> полностью вырезано из манифеста на этапе сборки.
</p>

<p align="center">
  <a href="#быстрый-старт">Скачать APK</a> ·
  <a href="docs/USER_GUIDE.md">Руководство</a> ·
  <a href="docs/CHANGELOG.md">История версий</a> ·
  <a href="docs/README.md">Вся документация</a>
</p>

---

## Как это выглядит

| Обзор и статус защиты | Умные триггеры ультразвука | 8 тем Material 3 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" width="250" alt="Главный экран Обзор в теме AMOLED Кобальт"> | <img src="docs/screenshots/triggers.png" width="250" alt="Фоновый триггер ультразвуковых маяков и гибкие паузы"> | <img src="docs/screenshots/hacker.png" width="250" alt="Тема Хакерская и живой статус защиты"> |
| Звук, сотовая сеть и права на одном экране. Карточки можно сворачивать и менять местами. | Ловит маяки 17.5–21.5 кГц, пропуская уведомления телефона и ровный гул блоков питания. | 8 встроенных палитр: от глубокого чёрного AMOLED Кобальт до Хакерской. |

<details>
<summary><strong>Ещё 6 экранов: спектр звука, сотовая диагностика, карта БС, журнал, модули и оформление</strong></summary>

<br>

| Живой спектр и водопад | Сотовая безопасность | Карта базовых станций |
| :---: | :---: | :---: |
| <img src="docs/screenshots/acoustic.png" width="240" alt="Спектр звука и RMS"> | <img src="docs/screenshots/cellular.png" width="240" alt="Безопасность сотовой сети"> | <img src="docs/screenshots/map.png" width="240" alt="Карта базовых станций"> |
| Реальные RMS и полосы БПФ строго в пределах частоты Найквиста вашего микрофона. | Контроль сброса в 2G/3G (включая Dual-SIM), декодер 3GPP-каналов и база знакомых вышек. | Отображение найденных БС на OSM, Google, Яндекс Картах или встроенном офлайн-холсте. |

| Зашифрованный журнал | 12 переключаемых модулей | Палитры и оформление |
| :---: | :---: | :---: |
| <img src="docs/screenshots/journal.png" width="240" alt="Зашифрованный журнал событий"> | <img src="docs/screenshots/modules.png" width="240" alt="Управление 12 модулями"> | <img src="docs/screenshots/settings.png" width="240" alt="8 цветовых палитр и оформление"> |
| Локальная хронология в AES-256-GCM с обезличенным экспортом SAF и защитой буфера обмена. | Отключённый модуль сразу останавливает фоновые задачи и освобождает память. | Системная, светлая или тёмная тема в сочетании с 8 контрастными палитрами. |

</details>

---

## За что его ценят

<table>
<tr><td width="36%"><img src="docs/assets/readme/audio.svg" alt="Акустическая защита и ультразвуковые маяки" width="100%"></td><td>

### 🔊 Ультразвуковой радар без ложных срабатываний
Обычные детекторы бесконечно пищат на зарядку в розетке, экран или рингтон. Sentinel за 10 секунд калибрует три полосы шума в комнате, отслеживает устойчивость несущей частоты (`17.5–21.5 кГц`) и отсекает ровный гул блоков питания вместе со звуками самого Android. Сырой звук обрабатывается строго в оперативной памяти и никогда не записывается на диск. Нужна активная маскировка? В один тап запускается локальный белый, розовый или речеподобный шум (либо микс с вашими треками через Android SAF).

</td></tr>
<tr><td>

### 📡 Сотовая защита Zero-Trust и офлайн-карта БС
Подключение к чужому Wi-Fi не повод ослаблять контроль. Sentinel держит **Zero-Trust Wi-Fi** включённым по умолчанию, отслеживает резкий сброс из 5G/4G в 2G (включая Dual-SIM) и офлайн декодирует радиоканалы (`ARFCN`–`NR-ARFCN`) по справочнику ~240 стран. Каждая вышка сверяется с локальной базой Room и зашифрованным Чёрным списком, а внешняя проверка через BeaconDB, Unwired Labs или OpenCellID запускается только по вашему решению.

</td><td width="36%"><img src="docs/assets/readme/cellular.svg" alt="Карта базовых станций и сотовая диагностика" width="100%"></td></tr>
<tr><td width="36%"><img src="docs/assets/readme/privacy.svg" alt="PIN, Duress Mode и зашифрованный журнал" width="100%"></td><td>

### 🔐 Отказоустойчивое хранилище, PIN и Duress Mode
Журнал и ключи провайдеров зашифрованы `AES-256-GCM` со случайным 256-битным ключом под обёрткой `PBKDF2-HMAC-SHA-256` (310 000 итераций) и аппаратным HMAC-ключом Android Keystore. Кнопка **Экстренной блокировки** мгновенно очищает снимки из памяти и закрывает интерфейс, **Гостевой PIN** открывает ограниченный просмотр, а **Duress PIN** необратимо отзывает криптографические ключи хранилища. Иконку в лаунчере можно замаскировать под *Эквалайзер*, *Заметки* или *Калькулятор*, а перенести все настройки на новый телефон помогают зашифрованные бэкапы `.sprofile` и `.skeys`.

</td></tr>
</table>

- **🎙️ Детектор перехвата микрофона и радиопериметр:** На Android 10+ Sentinel сразу предупредит, если другая программа перехватила микрофон (`isClientSilenced`), без дополнительных разрешений. Дополнительно доступны аудит внешних аудиовходов, пассивный поиск неизвестных BLE-трекеров, инспектор Wi-Fi и **Самотест за 1 секунду** для проверки FSK-детектора и прав системы.
- **🧩 12 независимых модулей и честная Offline-сборка:** В приложении работает только то, что вы оставили включённым. Выключенный модуль моментально освобождает память и останавливает фоновые задачи. Нужна полная сетевая изоляция? Ставьте `sentinel-offline-0.2.5.apk` без `android.permission.INTERNET` в манифесте.
- **🔕 Тишина по умолчанию и честные границы:** Фоновые триггеры по умолчанию отправляют спокойное уведомление (`NOTIFY_ONLY`) и не перехватывают открытый экран. Sentinel прямо говорит о физических рамках: дальность приёма ультразвука зависит от микрофона конкретной модели, а единичная сотовая аномалия служит поводом осмотреться, а не доказательством перехвата.

---

## Быстрый старт

**Требуется Android 6.0+ (API 23–35).** Работает локально без root, с нулём трекеров и без привязки к сервисам Google Play.

<p align="left">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-0.2.5.apk"><img src="https://img.shields.io/badge/%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C_Full_APK-sentinel--0.2.5.apk-006859?style=for-the-badge&logo=android&logoColor=white" alt="Скачать sentinel-0.2.5.apk"></a>
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-offline-0.2.5.apk"><img src="https://img.shields.io/badge/%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C_Offline_APK-%D0%91%D0%B5%D0%B7_%D0%B8%D0%BD%D1%82%D0%B5%D1%80%D0%BD%D0%B5%D1%82%D0%B0-1E3A5F?style=for-the-badge&logo=android&logoColor=white" alt="Скачать sentinel-offline-0.2.5.apk"></a>
  <a href="docs/obtainium.json"><img src="https://img.shields.io/badge/Obtainium-%D0%90%D0%B2%D1%82%D0%BE%D0%BE%D0%B1%D0%BD%D0%BE%D0%B2%D0%BB%D0%B5%D0%BD%D0%B8%D1%8F-4A5568?style=for-the-badge" alt="Конфиг Obtainium"></a>
</p>

### Каналы распространения
- **GitHub Releases (основной):** прямые подписанные APK и `SHA256SUMS.txt` на [странице релиза](https://github.com/fghjkl567/sentinel-android/releases/tag/v0.2.5).
- **Obtainium:** импортируйте [docs/obtainium.json](docs/obtainium.json), чтобы получать подписанные обновления напрямую с GitHub.
- **F-Droid / IzzyOnDroid:** метаданные Fastlane и воспроизводимая офлайн-сборка уже готовы ([docs/DISTRIBUTION.md](docs/DISTRIBUTION.md)); публикация в каталоге в планах. *(В Google Play приложение намеренно не размещается.)*

### Проверка работы за 60 секунд
1. **Установите APK** (`sentinel-0.2.5.apk` или автономную `sentinel-offline-0.2.5.apk`) и при желании сверьте хэш с `SHA256SUMS.txt`.
2. **Нажмите «Мастер 10 с»** в разделе *Настройки → Профили и автозащита*, чтобы пороги подстроились под акустику помещения.
3. **Запустите «Самотест»** прямо ниже и за секунду убедитесь, что детектор FSK-маяка, фильтр гула БП и проверки прав ОС работают штатно.

> **Единая подпись релизов:** все официальные сборки подписаны одним сертификатом, поэтому новые версии ставятся поверх без потери PIN, журнала и API-ключей.
> SHA-256 сертификата подписи: `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`

---

## Под капотом

Кодовая база разделена на два прозрачных модуля Gradle, которые легко читать, проверять и собирать локально:

| Слой | Реализация |
|---|---|
| **Чистое ядро и DSP (`:core:model`)** | Ноль зависимостей от `android.*`. Безаллокационная обработка PCM/БПФ (`HANN`/`HAMMING`/`BLACKMAN`/`RECTANGULAR`), движок УЗ-маяков, офлайн-декодер 3GPP-каналов, справочник ~240 стран ITU-T E.212 и анализаторы сот, BLE, Wi-Fi и гигиены. |
| **Android-приложение (`:app`)** | Kotlin `2.4.21`, Jetpack Compose (`compose-bom:2024.12.01`, Material 3), `minSdk 23` / `targetSdk 35`, ручное связывание зависимостей с ленивым созданием ViewModel (`LazyModelHandle`), `kotlinx-coroutines-android:1.9.0`. |
| **Хранение и opt-in сеть** | Локальная БД Room `2.8.5` с индексом по вышкам, Retrofit `3.0.0` (строго opt-in цепочка BeaconDB → Unwired Labs с отключёнными редиректами), `allowBackup="false"` и `data_extraction_rules.xml` с запретом облачного бэкапа и переноса. |
| **Криптография хранилища** | `AndroidKeyStore` (`AES-256-GCM` + неэкспортируемый HMAC-ключ), `PBKDF2-HMAC-SHA-256` (310 000 итераций), атомарная миграция `AtomicFile` (манифесты `v2`/`v3`) и fail-closed `VaultDestructionMarker`. |
| **Контур проверок** | `535` JVM-тестов (`JUnit 4`, `MockK 1.14.13`, `Robolectric 4.14.1` API 34), JaCoCo `98.0%` строк / `87.3%` ветвей по 8 критичным классам vault/PIN (порог `>= 80%`), `0` ошибок Android Lint и `AndroidKeyStoreIntegrationTest` на AOSP API 23, 34 и 35. |

### Локальная сборка

Понадобятся **JDK 17** и Android SDK Platform 35 (Build Tools 34.0.0). В репозитории уже закреплён Gradle Wrapper `8.9`.

```bash
git clone https://github.com/fghjkl567/sentinel-android.git
cd sentinel-android

# Прогон всех 535 JVM-тестов, проверка покрытия JaCoCo и Android Lint
./gradlew fastCheck

# Сборка полной отладочной версии (Full APK)
./gradlew assembleDebug

# Сборка автономной версии без разрешения INTERNET (Offline APK)
./gradlew -Psentinel.offline=true assembleDebug
```

<details>
<summary><strong>Подробная документация проекта</strong></summary>

| Раздел | Документ |
|---|---|
| Подробное руководство пользователя | [docs/USER_GUIDE.md](docs/USER_GUIDE.md) |
| Полная история версий (`0.1.0`–`0.2.5`) | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Архитектура и карта исходников | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [ARCHITECTURE_MAP.md](ARCHITECTURE_MAP.md) |
| Модель угроз и политика приватности | [docs/THREAT_MODEL_AND_HARDENING.md](docs/THREAT_MODEL_AND_HARDENING.md) · [docs/PRIVACY.md](docs/PRIVACY.md) |
| Локальный CI, эмуляторы и релиз | [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) · [docs/RELEASING.ru.md](docs/RELEASING.ru.md) |
| Полный индекс документации | [docs/README.md](docs/README.md) |

</details>

---

## Дорожная карта

- [x] Живой БПФ-водопад, детектор УЗ-маяков `17.5–21.5 кГц`, 3-полосная калибровка за 10 с, фильтры гула БП и системных звуков Android, акустическая маскировка
- [x] Zero-Trust Wi-Fi по умолчанию, эвристики сброса в 2G/3G (включая Dual-SIM), офлайн-декодер 3GPP-каналов (~240 MCC), кэш БС в Room, шифрованный ЧС и карта вышек
- [x] Детектор перехвата микрофона (`isClientSilenced`, Android 10+), аудит внешних аудиовходов, пассивный поиск BLE-трекеров, инспектор Wi-Fi и Самотест за 1 секунду
- [x] Отказоустойчивый журнал `AES-256-GCM` под PIN-обёрткой, Экстренная блокировка, Гостевой PIN, необратимый Duress Mode, бэкапы `.sprofile`/`.skeys` и проверка `AndroidKeyStore` на AOSP API 23 / 34 / 35
- [x] 12 переключаемых модулей, 8 палитр Material 3, автообновления через Obtainium и автономная сборка Offline без доступа в сеть
- [ ] Проверка на физическом устройстве с Android 6.0 (реальный микрофон и аппаратный Keystore)
- [ ] Голосовой проход доступности TalkBack на физическом смартфоне
- [ ] Расширенная матрица приёмки на эмуляторах Google APIs
- [ ] Публикация в каталогах F-Droid / IzzyOnDroid (метаданные Fastlane и воспроизводимая сборка готовы)
- [ ] Обновление двуязычной галереи скриншотов для актуального интерфейса `0.2.5`

---

## Участие и поддержка

Заметили особенность модема на своей модели смартфона, нашли баг в интерфейсе или хотите предложить новую проверку? Pull request, баг-репорты и живая обратная связь всегда приветствуются.

- **Ошибки и уязвимости:** загляните в [docs/REPORTING.md](docs/REPORTING.md) перед отправкой, чтобы реальные PIN, API-ключи, Cell ID или координаты не попали в публичные логи.
- **Планируете правку кода?** Запустите `./gradlew fastCheck` перед PR, чтобы 535 тестов, Android Lint и порог 80%+ покрытия JaCoCo оставались зелёными.
- **Проект оказался полезен?** Поставьте ⭐️ репозиторию на GitHub, чтобы другие пользователи в поиске открытых инструментов приватности для Android могли его найти.

---

<p align="center">
  Передано в общественное достояние под лицензией <a href="LICENSE">The Unlicense</a>.
</p>
