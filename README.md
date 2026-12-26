<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — смартфон, звуковые волны и символ приватности" width="100%"></p>

<p align="center"><sub>Открытый щит приватности для Android · 0.2.5</sub></p>

<h1 align="center">Ваш разговор — ваше дело.</h1>

<p align="center">Микрофон, сотовая вышка и фоновые права смартфона на одном экране.<br>Sentinel ловит ультразвуковые маяки, отслеживает сброс в 2G и предупреждает, если другое приложение перехватило микрофон.</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-0.2.5.apk"><img src="https://img.shields.io/badge/Sentinel_0.2.5-APK-006859?style=for-the-badge&logo=android&logoColor=white" alt="Скачать sentinel-0.2.5.apk"></a>
  <a href="https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-offline-0.2.5.apk"><img src="https://img.shields.io/badge/Offline_0.2.5-Zero_Internet-1E3A5F?style=for-the-badge" alt="Скачать sentinel-offline-0.2.5.apk"></a>
  <a href="docs/obtainium.json"><img src="https://img.shields.io/badge/Obtainium-Config-4A5568?style=for-the-badge" alt="Obtainium config"></a>
</p>

<p align="center"><sub>Android 6.0+ · Без root · 0 трекеров · Открытый код (<a href="LICENSE">The Unlicense</a>) · По умолчанию только тихие уведомления · <a href="https://github.com/fghjkl567/sentinel-android/releases/tag/v0.2.5">SHA256SUMS</a></sub></p>

<p align="center">
  <a href="README.en.md">English</a> ·
  <a href="docs/USER_GUIDE.md">Руководство</a> ·
  <a href="docs/CHANGELOG.md">История версий</a> ·
  <a href="docs/README.md">Вся документация</a>
</p>

---

<p align="center">
  <img src="docs/screenshots/home.png" width="250" alt="Главный экран Обзор в теме AMOLED Кобальт">
  <img src="docs/screenshots/triggers.png" width="250" alt="Фоновый триггер ультразвуковых маяков и гибкие паузы">
  <img src="docs/screenshots/hacker.png" width="250" alt="Тема Хакерская и живой статус защиты">
</p>

<details>
<summary><strong>Ещё 6 экранов: спектр звука, сотовая сеть, карта БС, журнал, модули и 8 тем</strong></summary>

<p align="center">
  <img src="docs/screenshots/acoustic.png" width="240" alt="Спектр звука и RMS">
  <img src="docs/screenshots/cellular.png" width="240" alt="Безопасность сотовой сети">
  <img src="docs/screenshots/map.png" width="240" alt="Карта базовых станций">
</p>
<p align="center">
  <img src="docs/screenshots/journal.png" width="240" alt="Зашифрованный журнал событий">
  <img src="docs/screenshots/modules.png" width="240" alt="Управление 12 модулями">
  <img src="docs/screenshots/settings.png" width="240" alt="8 цветовых палитр и оформление">
</p>
</details>

## Когда Sentinel пригодится

| Ситуация | Что происходит в приложении |
|---|---|
| **Переговорка, офис или отель** | За 10 секунд калибрует комнату, ищет ультразвуковые маяки (`17.5–21.5 кГц`), отсекает гул блоков питания и включает маскирующий шум в один тап |
| **Дорога и чужой Wi-Fi** | Держит **Zero-Trust Wi-Fi** по умолчанию, следит за сбросом в 2G (включая Dual-SIM), показывает вышки на карте и ведёт строгий ЧС базовых станций |
| **Подозрение на фоновую запись** | Предупреждает при перехвате микрофона другой программой (`Android 10+`), проверяет внешние аудиовходы и связки разрешений |
| **Риск изъятия устройства** | Хранит журнал и ключи в `AES-256-GCM`, защищает вход PIN-кодом, даёт кнопку экстренной блокировки и код стирания (**Duress Mode**) |

## Как это устроено

<table>
<tr><td width="38%"><img src="docs/assets/readme/audio.svg" alt="Акустическая защита и ультразвуковые маяки" width="100%"></td><td>

<sub>Акустика и триггеры</sub>
### Слышит ультразвук и игнорирует бытовой шум

Обычные детекторы ложно срабатывают от зарядок, экранов и уведомлений телефона. Sentinel анализирует устойчивость несущей частоты, отсекает системные звуки Android и подстраивает пороги по трём полосам шума автоматически.

Сырой звук обрабатывается строго в оперативной памяти и никогда не сохраняется на диск.

</td></tr>
<tr><td>

<sub>Сеть и Zero-Trust</sub>
### Проверяет вышки локально или полностью офлайн

По умолчанию Sentinel никому не доверяет: даже при подключении к Wi-Fi защита не ослабляется, а каждая базовая станция сверяется с локальной базой Room и зашифрованным Чёрным списком.

Нужна абсолютная автономность? В сборке `sentinel-offline-0.2.5.apk` разрешение `android.permission.INTERNET` вырезано из манифеста на этапе сборки.

</td><td><img src="docs/assets/readme/cellular.svg" alt="Карта базовых станций и сотовая диагностика" width="100%"></td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="PIN, Duress Mode и зашифрованный журнал" width="100%"></td><td>

<sub>Приватность и модули</sub>
### Работает только то, что вы включили

Все **12 модулей** переключаются в один тап: отключённый модуль сразу освобождает память и останавливает фоновую работу.

Журнал, ключи и настройки защищены через Android Keystore, а перенести конфигурацию на другой телефон можно зашифрованным файлом (`.sprofile`, `.skeys`).

</td></tr>
</table>

## Проверьте работу за 60 секунд

1. **Скачайте APK:** [sentinel-0.2.5.apk](https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-0.2.5.apk) (полная) или [sentinel-offline-0.2.5.apk](https://github.com/fghjkl567/sentinel-android/releases/download/v0.2.5/sentinel-offline-0.2.5.apk) (без доступа в сеть).
2. **Нажмите «Мастер 10 с»** в *Настройки → Профили и автозащита* — пороги подстроятся под ваше помещение.
3. **Запустите «Самотест»** в том же блоке — за секунду увидите, как срабатывает детектор FSK-маяка, отсеивается фон БП и проверяются права системы.

> Все официальные релизы подписаны одним ключом — обновления ставятся поверх без потери PIN и ключей (SHA-256 сертификата: `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`).

## Честные границы

- **Без магии:** чувствительность к ультразвуку зависит от микрофона конкретного смартфона.
- **Сигнал к проверке:** единичная сотовая аномалия указывает, что стоит осмотреться, но сама по себе не доказывает перехват.
- **Без сюрпризов:** фоновые триггеры по умолчанию присылают тихое уведомление (`NOTIFY_ONLY`) и не перехватывают экран.

Подробности: [Модель угроз](docs/THREAT_MODEL_AND_HARDENING.md) · [Приватность](docs/PRIVACY.md).

## Разработчикам

<details>
<summary><strong>Сборка из исходников, 535 тестов (JaCoCo 98%) и индекс документации</strong></summary>

- **Стек:** Kotlin, Jetpack Compose, чистое ядро `:core:model`, `minSdk 23`, `targetSdk 35`, JDK 17, Gradle Wrapper 8.9.
- **Контур качества `0.2.5`:** `fastCheck` (`535` JVM-тестов, JaCoCo `98.0%` строк / `87.3%` ветвей на критичной криптографии, `0` ошибок Android Lint) + `AndroidKeyStoreIntegrationTest` на AOSP API 23 / 34 / 35.

```bash
./gradlew fastCheck
./gradlew assembleDebug
./gradlew -Psentinel.offline=true assembleDebug
```

| Раздел | Документ |
|---|---|
| Руководство пользователя | [docs/USER_GUIDE.md](docs/USER_GUIDE.md) |
| Полная история версий | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Каталог всей документации | [docs/README.md](docs/README.md) |
| Архитектура и карта кода | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [ARCHITECTURE_MAP.md](ARCHITECTURE_MAP.md) |
| Сборка и подписанный релиз | [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) · [docs/RELEASING.ru.md](docs/RELEASING.ru.md) |

</details>

---

<p align="center">Общественное достояние · <a href="LICENSE">The Unlicense</a></p>
