<p align="center"><img src="docs/assets/readme/sentinel-hero.svg" alt="Sentinel — смартфон, звуковые волны и символ приватности" width="100%"></p>

<p align="center"><sub>Локальный щит приватности для Android · без root</sub></p>

<h1 align="center">Ваш разговор — ваше дело.</h1>

<p align="center">Узнайте, что слышит микрофон, к какой вышке подключён телефон и какие разрешения работают в фоне.<br>Анализ звука, сотовой сети и приватности проходит прямо на устройстве.</p>

<p align="center">
  <a href="https://github.com/fghjkl567/sentinel-android/releases/latest"><img src="https://img.shields.io/badge/Скачать_Sentinel_0.2.5-APK-006859?style=for-the-badge&logo=android&logoColor=white" alt="Скачать Sentinel 0.2.5 APK"></a>
  <a href="https://github.com/fghjkl567/sentinel-android/releases/latest"><img src="https://img.shields.io/badge/Offline_сборка-без_сети-1E3A5F?style=for-the-badge" alt="Скачать Offline APK"></a>
  <a href="docs/obtainium.json"><img src="https://img.shields.io/badge/Obtainium-автообновление-4A5568?style=for-the-badge" alt="Obtainium"></a>
</p>

<p align="center">
  <a href="README.en.md">English</a> ·
  <a href="docs/USER_GUIDE.md">Руководство</a> ·
  <a href="docs/CHANGELOG.md">Что нового в 0.2.5</a> ·
  <a href="docs/README.md">Вся документация</a> ·
  <a href="LICENSE">The Unlicense</a>
</p>

---

<p align="center">
  <img src="docs/screenshots/home.png" width="250" alt="Главный экран Обзор в теме AMOLED Кобальт">
  <img src="docs/screenshots/map.png" width="250" alt="Карта базовых станций и фильтры угроз">
  <img src="docs/screenshots/hacker.png" width="250" alt="Тема Хакерская и живой статус защиты">
</p>

<details>
<summary><strong>Ещё скриншоты: спектр звука, триггеры, сотовая сеть, журнал, модули и 8 тем</strong></summary>

<p align="center">
  <img src="docs/screenshots/acoustic.png" width="240" alt="Спектр звука и RMS">
  <img src="docs/screenshots/triggers.png" width="240" alt="Гибкие настройки триггеров">
  <img src="docs/screenshots/cellular.png" width="240" alt="Безопасность сотовой сети">
</p>
<p align="center">
  <img src="docs/screenshots/journal.png" width="240" alt="Зашифрованный журнал событий">
  <img src="docs/screenshots/modules.png" width="240" alt="Управление 12 модулями">
  <img src="docs/screenshots/settings.png" width="240" alt="8 цветовых палитр и оформление">
</p>
</details>

## Что Sentinel делает для вас

<table>
<tr><td width="40%"><img src="docs/assets/readme/audio.svg" alt="Акустическая защита и ультразвуковые маяки" width="100%"></td><td>

<sub>Акустика и УЗ-маяки</sub>
### Слышьте то, что скрыто в фоне

Микрофон показывает живой спектр и ловит ультразвуковые маяки, отсекая ровный гул блоков питания и уведомления телефона.

**Мастер за 10 секунд** калибрует комнату по трём полосам, а при угрозе Sentinel предупредит в шторке или включит маскирующий шум. Сырой звук остаётся в памяти и никогда не пишется на диск.

</td></tr>
<tr><td>

<sub>Сотовая сеть и Zero-Trust</sub>
### Проверяйте вышки, а не верьте им на слово

По умолчанию включён **Zero-Trust Wi-Fi**: Sentinel не снижает защиту в незнакомых сетях и ведёт строгий Чёрный список базовых станций.

На карте видны знакомые и подозрительные вышки, работает Dual-SIM, предупреждение о сбросе в 2G и пассивный аудит BLE/Wi-Fi. В сборке `sentinel-offline` разрешение `INTERNET` вырезано из манифеста целиком.

</td><td><img src="docs/assets/readme/cellular.svg" alt="Карта базовых станций и сотовая диагностика" width="100%"></td></tr>
<tr><td><img src="docs/assets/readme/privacy.svg" alt="PIN, Duress Mode и зашифрованный журнал" width="100%"></td><td>

<sub>Приватность и контроль</sub>
### Всё под вашим ключом

Журнал событий, ЧС вышек и API-ключи хранятся в `AES-256-GCM` через Android Keystore. Есть PIN-блокировка, код экстренного стирания (**Duress Mode**) и переносимые зашифрованные бэкапы (`.sprofile`, `.skeys`).

Любой из **12 модулей** отключается в один тап — выключенный модуль сразу освобождает память и не расходует батарею.

</td></tr>
</table>

## Попробуйте за минуту

1. **Установите APK** со страницы [релизов](https://github.com/fghjkl567/sentinel-android/releases/latest): `sentinel-0.2.5.apk` (полная версия) или `sentinel-offline-0.2.5.apk` (полный офлайн).
2. **Нажмите «Мастер 10 с»** в разделе *Настройки → Профили и автозащита* — Авто-профиль сам подстроит пороги всех триггеров под ваше помещение.
3. **Запустите «Самотест»** прямо там же, чтобы за секунду убедиться, что детектор маяков, фильтр помех и уведомления готовы к работе.

> Обновляется поверх без потери PIN и ключей (SHA-256 сертификата подписи всех релизов: `f939981b73abab0e33b797c93358d5dbc5b160869c6d0b111f2459b142bccb90`).

## Честные границы

Sentinel работает в рамках прав обычного Android-приложения (`Android 6.0+`, API 23–35):
- чувствительность к ультразвуку зависит от конкретного микрофона смартфона;
- единичная сотовая аномалия — повод осмотреться, а не доказательство перехвата;
- фоновые триггеры по умолчанию присылают только уведомление (`NOTIFY_ONLY`) и не перехватывают экран.

Подробный разбор угроз и ограничений: [Модель угроз](docs/THREAT_MODEL_AND_HARDENING.md) · [Приватность](docs/PRIVACY.md).

## Разработчикам и подробности

<details>
<summary><strong>Сборка из исходников, тесты (535/535) и карта документации</strong></summary>

- **Стек:** Kotlin, Jetpack Compose, чистое ядро `:core:model`, JDK 17, Gradle Wrapper 8.9.
- **Проверенный контур `0.2.5`:** `fastCheck` (`535` JVM-тестов, JaCoCo `98.0%` строк / `87.3%` ветвей на критичной криптографии, Android Lint `0` ошибок) + `AndroidKeyStoreIntegrationTest` на AOSP API 23 / 34 / 35.

```bash
./gradlew fastCheck
./gradlew assembleDebug
./gradlew -Psentinel.offline=true assembleDebug
```

| Раздел | Документ |
|---|---|
| Пошаговое руководство | [docs/USER_GUIDE.md](docs/USER_GUIDE.md) |
| Полный список изменений | [docs/CHANGELOG.md](docs/CHANGELOG.md) |
| Индекс всей документации | [docs/README.md](docs/README.md) |
| Архитектура и карта кода | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [ARCHITECTURE_MAP.md](ARCHITECTURE_MAP.md) |
| Сборка и подписанный релиз | [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) · [docs/RELEASING.ru.md](docs/RELEASING.ru.md) |

</details>

---

<p align="center">Общественное достояние · <a href="LICENSE">The Unlicense</a></p>
