package dev.sentinel.android

data class HelpTopic(
    val id: String,
    val title: String,
    val whatItIs: String,
    val whyNeeded: String,
    val howToUse: String,
    val importantNote: String
)

/**
 * Plain-language ("на пальцах") help catalog for every tile and card in Sentinel.
 * Pure Kotlin so it is fast-tested and stays consistent across Overview tiles and tab cards.
 */
object SentinelHelpCatalog {

    val allTopicIds: Set<String> = setOf(
        "traffic_light",
        "spectrum",
        "acoustic",
        "map",
        "tiles",
        "cellular",
        "cellular_cipher",
        "open_cell_id",
        "cell_blacklist",
        "offline_storage",
        "discreet_mode",
        "sensor_fallback",
        "network",
        "masking",
        "trigger",
        "room_check",
        "hygiene",
        "radio",
        "wireless",
        "nearby_devices",
        "app_audit",
        "profile",
        "privacy",
        "journal",
        "journal_prefs",
        "appearance",
        "app_profiles",
        "monitoring",
        "trigger_us",
        "trigger_peak",
        "api_keys",
        "modules",
        "card_order",
        "reset_all"
    )

    fun get(topicId: String, isRussian: Boolean): HelpTopic = when (topicId) {
        "traffic_light" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Светофор приватности", "Privacy traffic light"),
            whatItIs = t(
                isRussian,
                "Общая сводка обстановки в один взгляд: Зелёный — спокойно, Жёлтый — стоит присмотреться, Красный — есть серьёзный фактор риска.",
                "An at-a-glance summary of your environment: Green means calm, Yellow means take a closer look, Red means an active risk factor."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы не бегать по 12 разделам вручную: светофор сам складывает в одну картину УЗ-сигналы, камеру, сомнительные вышки связи, аудит прав и гигиену телефона.",
                "Saves you from checking 12 menus manually by combining ultrasonic alerts, camera occupancy, suspicious cell towers, app audit and device hygiene."
            ),
            howToUse = t(
                isRussian,
                "Смотрите на цвет и список причин прямо под ним. Нажмите «Аудит прав» или «Privacy OS», чтобы сразу проверить, кто именно шумит или лезет к датчикам.",
                "Read the color and bullet points underneath, then tap App audit or Privacy OS to inspect the source."
            ),
            importantNote = t(
                isRussian,
                "Зелёный свет — не 100% гарантия отсутствия слежки, а отсутствие заметных для Android тревог. Красный — повод проверить детали, а не паниковать.",
                "Green does not prove zero surveillance, only that Android-visible indicators are calm; red is a prompt to verify, not absolute proof."
            )
        )

        "spectrum", "acoustic" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Спектр, микрофон и ВЧ/УЗ-поиск", "Spectrum, microphone & HF/US scan"),
            whatItIs = t(
                isRussian,
                "Живой анализатор звука в комнате: показывает громкость (dBFS), какие частоты сейчас звучат (спектр и водопад) и есть ли неслышимые ультразвуковые пики выше 17,5 кГц.",
                "A live sound analyzer showing room loudness (dBFS), frequency spectrum/waterfall, and inaudible ultrasonic peaks above 17.5 kHz."
            ),
            whyNeeded = t(
                isRussian,
                "Ультразвуковые маяки используют для скрытой связки устройств и рекламы. А график и история спектра помогают увидеть наводки, фоновый гул (50/60 Гц) или резкие всплески.",
                "Ultrasonic beacons can link devices covertly for tracking; the spectrum and history also expose mains hum (50/60 Hz) and sudden audio spikes."
            ),
            howToUse = t(
                isRussian,
                "Выдайте доступ к микрофону — спектр запустится сам. Нажмите «Калибровка шума» в тихой комнате для эталона. Если появился ВЧ-пик — прослушайте его в пониженном тоне (pitch-down) или добавьте в игнор, если это ваш блок питания.",
                "Grant microphone access to start live analysis. Calibrate in a quiet room for a baseline, and use pitch-down preview or ignore rules for harmless power-supply hum."
            ),
            importantNote = t(
                isRussian,
                "Звук обрабатывается строго в оперативной памяти — аудиофайлы никогда не пишутся на диск. Наводки часто дают зарядки, мониторы и датчики движения.",
                "Audio stays strictly in RAM and is never recorded to files. Chargers, screens and motion sensors often emit harmless HF tones."
            )
        )

        "map" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Карта и базовые станции", "Map & base stations"),
            whatItIs = t(
                isRussian,
                "Карта (OSM, Google или Яндекс), на которой показана ваша разовая точка и базовые станции сотовой связи — зелёные (обычные/проверенные) и красные (2G или сомнительные).",
                "A map (OSM, Google or Yandex) showing your one-shot location fix and nearby cell towers — green (verified/normal) vs red (2G or suspicious)."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы глазами увидеть, где примерно стоит вышка, к которой подключён телефон, и быстро заметить подозрительную или отсутствующую в базе станцию рядом.",
                "Lets you visually inspect where your serving tower is located and spot suspicious, 2G, or unverified stations nearby."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Запросить координату» (однократный GPS, без фоновой слежки) и «БС из Room». Переключателями ниже можно скрывать или показывать безопасные и опасные вышки, а также экспортировать метки в GeoJSON.",
                "Tap Request fix (one-shot, no background tracking) and Load Room BS. Toggle safe/dangerous filters or export pins as GeoJSON."
            ),
            importantNote = t(
                isRussian,
                "Координаты вышек из краудсорсинга приблизительные (радиус сотни метров). При включённом «Только офлайн» онлайн-тайлы не загружаются.",
                "Crowdsourced tower coordinates are approximate (hundreds of meters). Online tiles are disabled in offline mode."
            )
        )

        "tiles" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Плитки инструментов", "Tools & status tiles"),
            whatItIs = t(
                isRussian,
                "Быстрая панель состояния всех включённых модулей: сотовая сеть, DNS/VPN, маскировка, триггер лая, гигиена, радио-эфир, Wi-Fi/BLE, аудит прав и защита.",
                "A quick status grid for every enabled tool: cellular, DNS/VPN, masking, bark trigger, hygiene, radio perimeter, Wi-Fi/BLE, app audit and privacy."
            ),
            whyNeeded = t(
                isRussian,
                "Позволяет за секунду увидеть, где всё спокойно (зелёная точка), а где есть замечания (жёлтая/красная), и сразу прыгнуть в нужный раздел.",
                "Lets you spot calm vs warning tools at a glance and jump directly to the relevant section."
            ),
            howToUse = t(
                isRussian,
                "Нажмите на значок «?» на любой плитке, чтобы прочитать краткую справку по ней, или нажмите на саму плитку, чтобы открыть инструмент.",
                "Tap '?' on any tile for a quick explanation, or tap the tile itself to jump straight to that tool."
            ),
            importantNote = t(
                isRussian,
                "Лишние модули можно отключить в «Настройки → Модули», а порядок карточек — поменять в «Настройки → Порядок карточек».",
                "Unused modules can be turned off in Settings → Modules, and card order can be customized in Settings → Card order."
            )
        )

        "cellular" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Безопасность сотовой сети (БС)", "Cellular security (towers)"),
            whatItIs = t(
                isRussian,
                "Проверка базовой станции, к которой сейчас подключён телефон: поколение связи (5G/LTE/3G/2G), уровень сигнала, код оператора, соседние вышки и история переключений.",
                "Inspects your current cell tower: radio generation (5G/LTE/3G/2G), signal strength, operator codes, neighbor list and handover history."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы вовремя заметить признаки сомнительной вышки (IMSI-ловушки): резкий сброс с LTE/5G в слабый 2G, скачок сигнала при смене БС, исчезновение всех соседей или отсутствие соты в базе OpenCellID / Room.",
                "Helps spot suspicious tower anomalies: forced LTE/5G → 2G downgrades, sudden signal spikes on switch, vanishing neighbors, or missing database entries."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Обновить сведения о сотах». Для проверки по базе без интернета загрузите CSV-дамп OpenCelliD/MLS в Room, либо нажмите гибридную проверку / сверку OpenCellID.",
                "Tap Refresh cell info. Import an OpenCelliD/MLS CSV dump for offline Room verification, or run hybrid / OpenCellID lookup."
            ),
            importantNote = t(
                isRussian,
                "Отсутствие соты в базе или переход в 2G — это фактор риска, а не 100% доказательство перехвата (встречаются новые вышки оператора или слабое покрытие). Алгоритм шифрования A5 обычный Android приложениям не раскрывает.",
                "A missing tower or 2G fallback is a risk factor, not absolute proof of interception (new carrier towers or weak coverage happen). Standard Android hides raw A5 cipher negotiation."
            )
        )

        "cellular_cipher" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Шифрование мобильной связи (A5 / 3G–5G / E2EE)", "Mobile-network ciphering (A5 / 3G–5G / E2EE)"),
            whatItIs = t(
                isRussian,
                "Блок с честным статусом согласованного шифра радиоканала (если доверенный источник модема его раскрывает), метаданными проверки (источник, доступность, время) и справкой по алгоритмам A5/0–A5/4.",
                "Shows the negotiated radio-link cipher status when exposed by a trusted modem source, together with source/availability/timestamp metadata and an A5/0–A5/4 reference."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы понимать разницу между слабым шифрованием 2G (A5/0–A5/2), более стойкими GSM-шифрами A5/3–A5/4, защитой UMTS/LTE/5G (UEA/EEA/NEA) и сквозным шифрованием мессенджеров (E2EE).",
                "Clarifies the difference between weak 2G ciphers (A5/0–A5/2), stronger GSM ciphers (A5/3–A5/4), UMTS/LTE/5G security (UEA/EEA/NEA), and app-level E2EE."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Обновить сведения о сотах», затем при желании раскройте встроенную справку «A5/0–A5/4 и слои шифрования». Если Android не раскрывает алгоритм — Sentinel честно покажет «Неизвестно».",
                "Tap Refresh cell info and expand the built-in A5/0–A5/4 & layers reference. Whenever Android does not expose the cipher, Sentinel honestly reports Unknown."
            ),
            importantNote = t(
                isRussian,
                "Sentinel никогда не «угадывает» A5 по регистрации в 2G, силе сигнала или Cell ID, не перехватывает трафик, не собирает IMSI и не обещает 100% обнаружения IMSI-ловушек.",
                "Sentinel never guesses A5 from 2G registration, signal strength or Cell ID, never intercepts traffic or collects IMSI, and never claims guaranteed IMSI-catcher detection."
            )
        )

        "open_cell_id" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Проверка БС у OpenCellID и провайдеров", "OpenCellID & provider cell lookup"),
            whatItIs = t(
                isRussian,
                "Автоматическая и ручная сверка каждой наблюдаемой базовой станции (MCC/MNC/TAC/Cell ID) через включённых провайдеров: локальную базу Room, бесплатный BeaconDB, OpenCellID (по вашему ключу) и резервный Unwired Labs.",
                "Automatic and manual verification of every observed base station (MCC/MNC/TAC/Cell ID) across enabled providers: local Room cache, free BeaconDB, OpenCellID (using your key), and optional Unwired Labs."
            ),
            whyNeeded = t(
                isRussian,
                "Позволяет сразу видеть, подтверждена ли обслуживающая и каждая соседняя вышка в базах, показать её примерные координаты на карте и вовремя отметить отсутствующую станцию как фактор сомнительной БС.",
                "Immediately checks whether serving and neighbor towers exist in public/local databases, plots approximate coordinates on the map, and flags missing stations as a suspicious BS factor."
            ),
            howToUse = t(
                isRussian,
                "В «Настройки → Проверка БС и Чёрный список (ЧС)» можно включать/отключать автопроверку каждой БС, выбирать отдельных провайдеров и лимит проверяемых сот. API-ключи задаются в «Настройки → API-ключи» (AES-256-GCM / Keystore).",
                "Configure per-BS auto-verification, individual providers and batch caps in Settings → Cell verification & Blacklist. Enter optional API keys in Settings → API keys (AES-256-GCM / Keystore)."
            ),
            importantNote = t(
                isRussian,
                "GPS-координаты телефона не отправляются — передаются только идентификаторы БС. В офлайн-сборке (sentinel.offline=true) и при отключённых сетевых провайдерах используется только локальный кэш Room.",
                "Your phone's GPS is never transmitted — only cell tower IDs. In offline builds (sentinel.offline=true) or with network providers disabled, only the local Room cache is used."
            )
        )

        "cell_blacklist" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Проверка каждой БС и Чёрный список (ЧС)", "Per-BS verification & Cell Blacklist"),
            whatItIs = t(
                isRussian,
                "Гибкие правила автоматической проверки каждой базовой станции по провайдерам (Room / BeaconDB / OpenCellID / Unwired Labs) и автоматического/ручного добавления подозрительных БС в локальный ЧС.",
                "Configurable rules for automatically verifying each base station across providers (Room / BeaconDB / OpenCellID / Unwired Labs) and adding suspicious towers to the local Blacklist."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы не проверять каждую вышку руками: если одна и та же станция систематически отсутствует в базах, участвует в сбросе 4G/5G → 2G, даёт аномально сильный 2G-сигнал или скачок с обнулением соседей, Sentinel запомнит её в ЧС и предупредит при повторном появлении.",
                "Automates tower vetting: when a station repeatedly misses databases, triggers a 4G/5G → 2G downgrade, broadcasts unusually strong 2G, or causes a signal spike/neighbor wipeout, Sentinel flags it in the Blacklist and alerts you on repeat sightings."
            ),
            howToUse = t(
                isRussian,
                "Включайте и настраивайте отдельные правила, порог пропусков (1–5) и порог 2G (dBm) под свой сценарий. Любую вышку на экране «Сеть → Сотовая» можно вручную добавить в ЧС, убрать из ЧС или пометить «Доверенной», чтобы автоправила её не трогали.",
                "Toggle individual rules, miss threshold (1–5), and strong-2G threshold (dBm) here. On Network → Cellular you can manually blacklist, remove, or mark any carrier mast as Trusted so auto-rules skip it."
            ),
            importantNote = t(
                isRussian,
                "Обычное Android-приложение не может запретить модему подключаться к базовой станции на уровне радиомодуля. ЧС — это система раннего предупреждения, пометки на карте и журнала.",
                "A standard Android app cannot block modem RF attachment to a tower. The Blacklist provides early warning alerts, red map highlights, and journal logging."
            )
        )

        "offline_storage" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Офлайн-карты, базы БС и триангуляция без GPS", "Offline maps, cell DB & GPS-free triangulation"),
            whatItIs = t(
                isRussian,
                "Локальное хранение тайлов карт (OSM/Google/Яндекс/Carto + импорт .mbtiles), персистентное сохранение всех подтверждённых вышек OpenCellID/BeaconDB/Unwired в Room и расчёт координат без GPS по триангуляции БС.",
                "On-device map tile cache (OSM/Google/Yandex/Carto + .mbtiles import), persistent Room storage of confirmed OpenCellID/BeaconDB/Unwired towers, and GPS-free cell-tower trilateration."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы карты и определение местоположения продолжали работать даже в авиарежиме, при выключенном GPS или в зоне глушения GNSS, а повторные проверки БС не тратили квоту API.",
                "Keeps maps and positioning working even with GPS off, indoors, or under GNSS jamming, while preventing repeated API lookups for known towers."
            ),
            howToUse = t(
                isRussian,
                "Настройте лимит дискового кэша карт (МБ / Без лимита) и срок хранения, нажмите «Сохранить район офлайн» на карте или импортируйте свой .mbtiles / CSV-дамп OpenCelliD. Включите триангуляцию по БС как резерв при отсутствии GPS.",
                "Tune disk cache size/TTL here, tap Cache area offline on the map or import .mbtiles / OpenCelliD CSV dumps, and enable offline cell trilateration as your GPS fallback."
            ),
            importantNote = t(
                isRussian,
                "Точность триангуляции по БС зависит от плотности вышек (обычно 150–800 м в городе) и всегда честно показывается на карте.",
                "Cell trilateration accuracy depends on tower density (typically 150–800 m in cities) and is always displayed honestly on the map."
            )
        )

        "discreet_mode" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Незаметный режим (маскировка уведомлений и ярлыка)", "Discreet mode (neutral notifications & app alias)"),
            whatItIs = t(
                isRussian,
                "Режим нейтральной маскировки: заменяет тексты уведомлений, заголовок шапки и (по желанию) название ярлыка в меню приложений на нейтральные («Эквалайзер», «Заметки», «Калькулятор» или ваш текст).",
                "Replaces surveillance/detector wording in notifications, the top bar, and optionally the launcher shortcut with neutral labels (Equalizer, Notes, Calculator, or custom text)."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы случайный взгляд на экран блокировки, шторку уведомлений или рабочий стол не раскрывал, что на телефоне запущен детектор УЗ/прослушки или проверка базовых станций.",
                "Prevents shoulder-surfing on the lockscreen, notification shade, or home screen from revealing an ultrasonic/cell security detector."
            ),
            howToUse = t(
                isRussian,
                "Включите «Незаметный режим», выберите пресет уведомлений (или задайте свой текст), уровень скрытия на экране блокировки (PRIVATE/SECRET) и при желании переключите ярлык в лаунчере.",
                "Enable Discreet mode, choose a notification preset or custom text, select lockscreen visibility (PRIVATE/SECRET), and optionally switch the launcher alias."
            ),
            importantNote = t(
                isRussian,
                "Обязательное уведомление фоновой службы Android остаётся видимым по правилам ОС (меняется только текст). В системных «Настройках → Приложения» пакет dev.sentinel.android всё равно виден.",
                "Android's required foreground-service notification stays visible per OS rules (only wording changes), and Android Settings → Apps still displays the underlying package."
            )
        )

        "sensor_fallback" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Методы при выключенном микрофоне или камере", "Fallback methods when mic or camera is disabled"),
            whatItIs = t(
                isRussian,
                "Альтернативный набор проверок, которые продолжают работать, даже если микрофон или камера отключены системным рубильником Android 12+ или без выдачи прав.",
                "Alternative diagnostics that keep working even when Android 12+ system privacy toggles disable the microphone or camera."
            ),
            whyNeeded = t(
                isRussian,
                "Когда ОС подаёт на микрофон тишину из нулей, спектр не видит звук в комнате — но вы всё ещё можете видеть сторонние сессии записи ОС, проверять скрытую электронику магнитометром (мкТл), включать маскировку динамиком и мониторить БС/BLE/Wi-Fi/DNS.",
                "When the OS mutes the mic to digital zeros, spectrum analysis cannot hear the room — yet you can still watch OS recording sessions, sweep nearby electronics with the magnetometer (µT), run speaker-only masking, and monitor cell/BLE/Wi-Fi/DNS."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Замер магнитометра» и откалибруйте фон вдали от металла/динамиков, затем поднесите телефон к проверяемым предметам. Для защиты речи используйте маскировку через динамик.",
                "Calibrate the magnetometer baseline away from metal/speakers, then sweep nearby objects; use speaker-only masking to protect conversations."
            ),
            importantNote = t(
                isRussian,
                "Sentinel не обходит системные переключатели приватности Android. Магнитометр реагирует на любые магниты, динамики, арматуру и блоки питания.",
                "Sentinel never bypasses Android privacy toggles. Magnetometer readings also spike near ordinary magnets, speakers, rebar, and power bricks."
            )
        )

        "nearby_devices" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Устройства и телефоны рядом (пассивный аудит)", "Nearby phones & devices (passive audit)"),
            whatItIs = t(
                isRussian,
                "Пассивный обзор видимых в кэше ОС Wi-Fi точек/хотспотов, сопряжённых Bluetooth-устройств и внешних аудиовходов с классификацией (смартфоны, умные колонки, IP-камеры, BLE-трекеры) и оценкой рисков.",
                "Passive overview of OS-cached Wi-Fi APs/hotspots, paired Bluetooth devices and external audio peripherals with class detection (smartphones, smart speakers, IP cameras, BLE trackers) and exposure scoring."
            ),
            whyNeeded = t(
                isRussian,
                "Помогает оценить акустическую и радиообстановку в комнате: сколько рядом телефонов/устройств с микрофонами, есть ли слабые Wi-Fi сети, скрытые SSID, BLE-трекеры и совпадает ли это с живым УЗ-пиком или 2G-аномалией.",
                "Clarifies your room's acoustic & radio exposure: nearby mic-bearing phones/speakers/cameras, weak Wi-Fi, hidden SSIDs, BLE trackers, cross-referenced with live ultrasonic peaks or 2G anomalies."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Обновить пассивный срез устройств рядом» и при необходимости отфильтруйте только смартфоны, трекеры или камеры.",
                "Tap Refresh passive nearby snapshot and optionally filter to smartphones, trackers, or cameras."
            ),
            importantNote = t(
                isRussian,
                "Sentinel работает строго пассивно (без сканирования портов и атак) и не может знать, запущена ли запись на чужом телефоне.",
                "Sentinel is strictly passive (no port scans or attacks) and cannot inspect whether recording is active on someone else's phone."
            )
        )

        "network" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Сеть, DNS и локальный VPN-инспектор", "Network, DNS & local VPN inspector"),
            whatItIs = t(
                isRussian,
                "Диагностика текущего подключения (Wi-Fi / мобильная сеть, Private DNS, прокси) и встроенный локальный DNS-инспектор без отправки трафика на чужие серверы.",
                "Checks active link metadata (Wi-Fi/cellular, Private DNS, proxy) plus an on-device local DNS inspector that never sends traffic to remote servers."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы понять, защищены ли ваши DNS-запросы (DoT/Private DNS), нет ли скрытого прокси, и увидеть, к каким доменам стучатся приложения на телефоне.",
                "Verifies whether DNS queries are protected (Private DNS), checks for unexpected proxies, and logs which domains apps query."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Обновить» для снимка сети. Если хотите увидеть журнал DNS-запросов — включите локальный DNS-инспектор (VPN) и при необходимости выгрузите отчёт в JSON или PCAP.",
                "Tap Refresh for a link snapshot, or enable the local DNS VPN inspector to log queries and export JSON/PCAP."
            ),
            importantNote = t(
                isRussian,
                "Локальный VPN работает прямо внутри устройства только для учёта DNS-метаданных; Android позволяет держать активным только один VPN за раз.",
                "The local VPN runs strictly on-device for DNS metadata only; Android allows only one active VPN at a time."
            )
        )

        "masking" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Акустическая маскировка", "Acoustic masking"),
            whatItIs = t(
                isRussian,
                "Локальный генератор маскирующего шума (розовый, белый, речеподобный) с возможностью подмешать свою музыку с телефона.",
                "An on-device masking sound generator (pink, white, speech-shaped noise) with optional mixing of your own local audio tracks."
            ),
            whyNeeded = t(
                isRussian,
                "Создаёт акустический фон рядом с телефоном или на столе, чтобы осложнить разборчивую запись тихого разговора на сторонние диктофоны поблизости.",
                "Creates acoustic background noise near your phone or table to make casual voice recording harder to transcribe."
            ),
            howToUse = t(
                isRussian,
                "Выберите пресет («Офис/разговор», «Ночной» и т.д.), отрегулируйте громкость и баланс шум/музыка, при желании добавьте треки с телефона и нажмите «Включить».",
                "Pick a preset (Office/voice, Night, etc.), adjust level and noise/music mix, optionally add local tracks, and press Start."
            ),
            importantNote = t(
                isRussian,
                "Динамик смартфона не заменяет профессиональную аппаратную «глушилку», но заметно снижает разборчивость речи на близком расстоянии. На время воспроизведения микрофон Sentinel ставится на паузу.",
                "A phone speaker is not a hardware jammer, but it raises the noise floor nearby. Sentinel pauses its own microphone while masking plays."
            )
        )

        "trigger" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Триггер лая / резких всплесков", "Dog bark / sharp burst trigger"),
            whatItIs = t(
                isRussian,
                "Отдельный детектор резких повторяющихся звуков в диапазоне 300–2500 Гц (лай собаки, крик, хлопки), который умеет автоматически подавать выбранный ответный сигнал.",
                "A dedicated detector for sharp repetitive bursts in 300–2500 Hz (dog barks, shouts, bangs) that triggers your chosen response."
            ),
            whyNeeded = t(
                isRussian,
                "Помогает автоматически реагировать на лай агрессивной собаки или резкий шум — например, включить ВЧ-тон, розовый шум, музыку или просто прислать уведомление.",
                "Automates a reaction to aggressive barking or sudden bursts — e.g., play a high-frequency tone, pink noise, music or notify only."
            ),
            howToUse = t(
                isRussian,
                "Включите тумблер работы в фоне, настройте ползунками порог громкости, число всплесков за 3 секунды, паузу (фикс или случайный диапазон), реакцию и длительность (вплоть до ∞). Для проверки нажмите «Тест реакции».",
                "Enable background operation, set threshold, bursts in 3s, cooldown (fixed or random range), response mode and duration (up to ∞), then tap Test."
            ),
            importantNote = t(
                isRussian,
                "Динамики большинства смартфонов слабее воспроизводят частоты выше 16–18 кГц — эффективность ВЧ-тона зависит от модели телефона. Будьте осторожны со слухом и животными.",
                "Most smartphone speakers roll off above 16–18 kHz, so HF output depends on hardware. Use responsibly around people and pets."
            )
        )

        "room_check" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Проверка комнаты перед разговором", "Room Check wizard"),
            whatItIs = t(
                isRussian,
                "Короткий пошаговый чек-лист подготовки помещения и телефона к приватному разговору: шум, УЗ-эфир, гигиена устройства и радиомодули.",
                "A quick step-by-step checklist before a private conversation: noise floor, ultrasonic scan, device hygiene and active radios."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы ничего не забыть перед важной встречей: сразу видно, какие пункты уже пройдены, а какие стоит дожать.",
                "Makes sure nothing is missed before a sensitive meeting by summarizing completed and pending checks."
            ),
            howToUse = t(
                isRussian,
                "Нажмите на любой неподтверждённый пункт — Sentinel сразу перебросит вас в нужный экран (спектр, гигиену или радио-периметр).",
                "Tap any pending step to jump directly to spectrum, hygiene or radio perimeter."
            ),
            importantNote = t(
                isRussian,
                "Это чек-лист цифровой гигиены телефона, он не заменяет физический осмотр помещения на скрытые камеры или жучки.",
                "This is a digital-hygiene checklist and does not replace physical inspection for hidden cameras or bugs."
            )
        )

        "hygiene" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Гигиена устройства и контроль камеры", "Device hygiene & camera monitor"),
            whatItIs = t(
                isRussian,
                "Проверка состояния безопасности Android: включены ли отладка USB/ADB, экран блокировки, сторонние аудиозаписи, активные микрофоны и кто прямо сейчас занял камеру.",
                "Audits Android security posture: USB/ADB debugging, screen lock, active audio recordings, audio routing and real-time camera occupancy."
            ),
            whyNeeded = t(
                isRussian,
                "Помогает поймать ситуации, когда другое приложение в фоне открыло камеру, пишет звук или на телефоне забыта включённая отладка по USB.",
                "Helps catch background camera access, active recordings, or accidentally left-on USB debugging."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Обновить» для проверки. Если заметили неожиданную активность камеры — нажмите «Privacy Dashboard Android», чтобы ОС показала конкретное приложение.",
                "Tap Refresh to inspect. If unexpected camera activity appears, open Android Privacy Dashboard to see which app accessed it."
            ),
            importantNote = t(
                isRussian,
                "Android сообщает Sentinel факт занятия камеры и её ID, но имя стороннего приложения из соображений приватности показывает только системный Privacy Dashboard.",
                "Android reports camera busy/free events, while only the system Privacy Dashboard reveals which third-party app opened it."
            )
        )

        "radio" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Радио-эфир (чек-лист встречи)", "Radio perimeter (meeting checklist)"),
            whatItIs = t(
                isRussian,
                "Контрольная панель всех беспроводных модулей телефона: Авиарежим, Wi-Fi, Bluetooth, NFC и Геолокация.",
                "A quick checklist of all wireless radios on your device: Airplane mode, Wi-Fi, Bluetooth, NFC and Location."
            ),
            whyNeeded = t(
                isRussian,
                "Перед закрытой встречей помогает в один клик убедиться, что телефон не светит MAC-адресами Wi-Fi/Bluetooth и не передаёт данные по радиоканалу.",
                "Before a confidential meeting, confirms at a glance that Wi-Fi, Bluetooth, NFC and cellular radios are off."
            ),
            howToUse = t(
                isRussian,
                "Если рядом с модулем горит «Включён» — нажмите кнопку быстрого перехода в системные настройки и выключите его (или включите Авиарежим).",
                "Tap the quick-settings shortcut beside any active radio to turn it off or enable Airplane mode."
            ),
            importantNote = t(
                isRussian,
                "Обычным приложениям Android запрещено молча выключать Авиарежим/Wi-Fi/NFC без участия пользователя — кнопки открывают нужный экран системы напрямую.",
                "Standard Android apps cannot silently toggle Airplane mode or radios without user action — buttons open the exact system toggle screen."
            )
        )

        "wireless" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Пассивный аудит Wi-Fi и Bluetooth", "Passive Wi-Fi & BLE audit"),
            whatItIs = t(
                isRussian,
                "Осмотр ближайших Wi-Fi сетей (открытые без пароля, старый слабый WEP/WPA) и Bluetooth-устройств/меток рядом без подключения к ним.",
                "Passively inspects nearby Wi-Fi networks (open or weak WEP/WPA) and Bluetooth beacons/trackers without connecting."
            ),
            whyNeeded = t(
                isRussian,
                "Предупреждает о небезопасных открытых точках доступа («злых двойниках») и помогает заметить навязчивые BLE-трекеры поблизости.",
                "Warns about insecure open hotspots and helps spot nearby Bluetooth trackers or beacons."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Обновить» на вкладке «Сеть → Wi-Fi/BLE». Sentinel проверит видимый эфир локально, без отправки MAC/SSID в интернет.",
                "Tap Refresh under Network → Wi-Fi/BLE. Everything is evaluated locally without uploading MACs or SSIDs."
            ),
            importantNote = t(
                isRussian,
                "Android ограничивает частоту сканирования Wi-Fi и скрывает часть данных без разрешения на геолокацию/устройства поблизости.",
                "Android throttles Wi-Fi scans and requires location/nearby-devices permission to show full scan results."
            )
        )

        "app_audit" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Аудит прав приложений", "App permission audit"),
            whatItIs = t(
                isRussian,
                "Контекстная проверка установленных приложений: какие программы одновременно имеют доступ к чувствительным данным (микрофон, камера, гео, контакты, СМС) И к каналам передачи наружу (Интернет, СМС, Bluetooth).",
                "A contextual audit of installed apps showing which ones combine sensitive data access (mic, camera, location, contacts, SMS) with exfiltration channels (Internet, SMS, Bluetooth)."
            ),
            whyNeeded = t(
                isRussian,
                "Фонарик с доступом к микрофону и интернету — повод насторожиться. Модуль раскладывает приложения по уровню риска, чтобы сразу видеть подозрительные связки прав.",
                "Highlights apps with risky permission combinations (e.g., mic + camera + Internet) ranked by exposure."
            ),
            howToUse = t(
                isRussian,
                "Используйте фильтр риска и сортировку. Нажмите на приложение, чтобы открыть его системные разрешения, удалить или добавить в список доверенных («Доверять»).",
                "Filter by risk or sort, then open system permissions, uninstall, or mark trusted apps."
            ),
            importantNote = t(
                isRussian,
                "Аудит показывает потенциальные возможности по выданным правам, а не доказывает факт слежки. Все расчёты идут 100% офлайн на телефоне.",
                "Shows potential capability based on granted permissions, not proof of spying. Runs 100% offline on-device."
            )
        )

        "profile" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Профиль устройства и железа", "Device & hardware profile"),
            whatItIs = t(
                isRussian,
                "Технический паспорт возможностей вашего смартфона: версия Android, уровень патча безопасности, поддержка Android Keystore / StrongBox и возможности аудио-тракта.",
                "A local capability summary of your phone: Android version, security patch level, Keystore/StrongBox availability and audio hardware limits."
            ),
            whyNeeded = t(
                isRussian,
                "Помогает понять, хранятся ли ключи шифрования Sentinel в аппаратном чипе (TEE/StrongBox) и тянет ли микрофон ультразвуковые частоты до 22 кГц.",
                "Shows whether Sentinel's encryption keys are hardware-backed and whether your microphone supports ultrasonic frequencies."
            ),
            howToUse = t(
                isRussian,
                "Откройте карточку и нажмите «Обновить». При включённом «Подробном виде» отображаются расширенные параметры.",
                "Open the card and tap Refresh. Enable Detailed view for additional hardware metadata."
            ),
            importantNote = t(
                isRussian,
                "Эти сведения никуда не отправляются и используются только локально для понимания границ защиты на вашем железе.",
                "Device metadata never leaves your phone and is only shown locally."
            )
        )

        "privacy" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Приватность, PIN и лимиты хранения", "Privacy, PIN & storage quotas"),
            whatItIs = t(
                isRussian,
                "Центр защиты самого приложения Sentinel: PIN-код (и привязка ключей журнала к PIN), автоблокировка при сворачивании, экстренный код уничтожения (Duress) и лимиты локального кэша.",
                "Controls protection of Sentinel itself: PIN lock (with PIN-bound journal encryption), auto-lock on background, Duress wipe policy and local cache quotas."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы никто посторонний, взяв телефон в руки, не смог открыть ваш журнал событий, карту и настройки. А квоты не дают локальным базам раздуваться.",
                "Prevents unauthorized access to your journal, map and settings, and keeps local caches bounded."
            ),
            howToUse = t(
                isRussian,
                "Задайте PIN-код, настройте таймер автоблокировки и при желании переведите журнал в режим «AES + PIN». Здесь же регулируются сроки жизни кэша БС и кадров водопада.",
                "Set a PIN, configure auto-lock timeout, optionally enroll PIN-bound journal encryption, and adjust cache limits."
            ),
            importantNote = t(
                isRussian,
                "Восстановить забытый PIN невозможно (ключи хранятся только у вас, без облаков). Ввод специального Duress-кода безвозвратно стирает хранилище.",
                "Forgotten PINs cannot be recovered (no cloud recovery). Triggering a Duress code permanently destroys stored vault data."
            )
        )

        "journal" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Зашифрованный журнал событий", "Encrypted event journal"),
            whatItIs = t(
                isRussian,
                "Локальная хронология всех срабатываний: история спектра, УЗ-маяки, триггеры, камера, сотовые вышки, сеть/DNS, карта и экспорт. Хранится в файле с шифрованием AES-256-GCM.",
                "An AES-256-GCM encrypted timeline of all events: spectrum snapshots, US beacons, triggers, camera, cells, network/DNS, map and exports."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы задним числом разобрать, что происходило с телефоном, пока он лежал в кармане или на столе: когда скакнул спектр, когда сменилась БС или включалась камера.",
                "Lets you review what happened while your phone was in your pocket or on a desk — spectrum spikes, tower switches, or camera activity."
            ),
            howToUse = t(
                isRussian,
                "Выберите нужный «Тип записей» (в списке или чипах со счётчиками) и «Период просмотра». Нажмите на любую запись, чтобы открыть подробный разбор и перейти в нужный раздел.",
                "Pick an Entry type (dropdown or count chips) and time window, then tap any entry for a detailed breakdown and section jump."
            ),
            importantNote = t(
                isRussian,
                "Кнопка «Очистить» удаляет только записи журнала, не трогая ключи шифрования и PIN. Экспорт и копирование обезличены и помечаются EXTRA_IS_SENSITIVE.",
                "Clear removes entries only without touching encryption keys or PIN. Exports and clipboard copies are redacted and flagged EXTRA_IS_SENSITIVE."
            )
        )

        "journal_prefs" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Настройки журнала и фильтров", "Journal & filter settings"),
            whatItIs = t(
                isRussian,
                "Постоянные настройки ленты «Журнал»: выбранный фильтр по типу, период просмотра, лимит отображаемых записей, показ быстрых чипов и переключатели скрытия шумных типов событий.",
                "Persistent preferences for the Journal feed: active type filter, time window, visible entry limit, quick filter chips toggle, and per-type visibility switches."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы выбранные фильтры не сбрасывались после перезапуска, а сам экран «Журнал» оставался чистым и показывал только важные для вас категории событий.",
                "Keeps your chosen filters across app restarts while keeping the Journal tab focused on the event categories you care about."
            ),
            howToUse = t(
                isRussian,
                "Отключите лишние типы (например, частые снимки «Спектр» или «Отчёты»), задайте удобный период и лимит ленты. Все изменения сохраняются автоматически.",
                "Turn off noisy types (such as frequent Spectrum snapshots or Exports), pick your preferred window and feed limit. Changes save automatically."
            ),
            importantNote = t(
                isRussian,
                "Скрытые типы не удаляются из зашифрованного хранилища AES-256-GCM — их можно снова включить в любой момент.",
                "Hidden types are never deleted from the AES-256-GCM encrypted vault — you can re-enable them at any time."
            )
        )

        "app_profiles" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Профили среды по всему приложению", "Whole-app environment profiles"),
            whatItIs = t(
                isRussian,
                "Готовые и пользовательские профили («На улице», «В помещении / Дома», «В офисе / На встрече», «В дороге», «Скрытный» + ваши сохранённые профили), которые в один тап переключают настройки всего Sentinel.",
                "Built-in and custom saved profiles (Outdoors, Indoors/Home, Office/Meeting, Travel, Stealth, plus your own saved presets) that switch coordinated Sentinel settings in one tap."
            ),
            whyNeeded = t(
                isRussian,
                "На улице нужен триггер лая, GPS и повышенный порог шума; в офисе — незаметный режим, тихая шторка, триангуляция без GPS и строгий ЧС БС; дома — чувствительный спектр без лишних баннеров.",
                "Outdoors calls for bark trigger, GPS and higher noise threshold; office/meetings call for discreet mode, silent notifications, GPS-free triangulation and strict cell blacklist."
            ),
            howToUse = t(
                isRussian,
                "Нажмите на любой готовый профиль, чтобы применить его сразу, или настройте всё под себя и нажмите «Сохранить текущий профиль» под своим названием.",
                "Tap any preset to apply it immediately, or customize Sentinel and save your current setup under a custom name."
            ),
            importantNote = t(
                isRussian,
                "Переключение профиля не удаляет журнал, PIN, API-ключи и чёрный список БС — меняются только режимы работы и пороги.",
                "Switching profiles never erases your journal, PIN, API keys, or cell blacklist — only active modes and thresholds."
            )
        )

        "appearance" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Оформление, темы и спойлер сот", "Appearance, themes & cell spoiler"),
            whatItIs = t(
                isRussian,
                "Настройка внешнего вида всего приложения: светлая/тёмная/авто яркость, 8 цветовых палитр (AMOLED Кобальт, Розовая, Жёлтая, Хакерская и др.), подробный режим и порог сворачивания соседних сот.",
                "Controls brightness mode, 8 full-app color palettes (AMOLED Cobalt, Rose, Sunshine, Hacker Matrix, etc.), engineering view and neighbor-cell spoiler threshold."
            ),
            whyNeeded = t(
                isRussian,
                "Позволяет подстроить Sentinel под свой вкус и экран (OLED-экономия или высокая читаемость днём), а спойлер прячет длинные списки соседних вышек.",
                "Lets you tailor Sentinel to your taste and display, while the spoiler keeps long neighbor-cell lists tidy."
            ),
            howToUse = t(
                isRussian,
                "Нажмите на любую палитру — цвета применятся мгновенно ко всем вкладкам. Ползунком ниже задайте, с какого числа соседних сот сворачивать их под спойлер.",
                "Tap any palette swatch to re-theme the whole app instantly, and drag the slider to choose when neighbor cells collapse."
            ),
            importantNote = t(
                isRussian,
                "Все палитры проверены автотестом контрастности WCAG AA в светлой и тёмной темах, чтобы текст всегда оставался читаемым.",
                "Every palette is verified by automated WCAG AA contrast tests in both light and dark modes."
            )
        )

        "monitoring" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Фоновый мониторинг, старт и уведомления", "Background monitor, startup & alerts"),
            whatItIs = t(
                isRussian,
                "Управление постоянной службой мониторинга (шторка Android): автостарт спектра, частота записи спектра в журнал, глобальные тумблеры уведомлений, всплывающие баннеры и кнопки шторки.",
                "Controls the persistent Foreground Service: spectrum auto-start, journal logging interval, global/source notification switches, heads-up popup mode and shade actions."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы Sentinel незаметно следил за эфиром, камерой и сотовой сетью, даже когда экран погашен, но при этом не надоедал лишними шторками, когда не нужно.",
                "Keeps acoustic, camera and cellular checks active even with the screen off, while letting you silence unwanted banners."
            ),
            howToUse = t(
                isRussian,
                "Включите или выключите нужные каналы уведомлений, задайте ползунками задержку старта и интервал журнала (фикс, случайный диапазон от–до или 0). Нажмите «Запустить/Остановить фоновый мониторинг».",
                "Toggle notification switches, drag timing sliders (fixed, random range, or 0), and start/stop the foreground monitor."
            ),
            importantNote = t(
                isRussian,
                "Постоянное уведомление в шторке — обязательное требование Android для честной работы микрофона в фоне: Sentinel никогда не слушает микрофон скрытно.",
                "The persistent shade notification is required by Android for transparent foreground mic use — Sentinel never records covertly."
            )
        )

        "trigger_us" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Триггер: прослушка / УЗ-маяк", "Trigger: surveillance / US beacon"),
            whatItIs = t(
                isRussian,
                "Автоматическая реакция, когда фоновый мониторинг слышит узкополосный ультразвуковой маяк выше 17,5 кГц.",
                "An automated reaction when background monitoring detects a narrowband ultrasonic beacon above 17.5 kHz."
            ),
            whyNeeded = t(
                isRussian,
                "Позволяет мгновенно отреагировать на потенциальный УЗ-трекер: открыть Авиарежим, включить розовый/речевой шум, запустить свою музыку/радио или ответный ВЧ-сигнал.",
                "Reacts automatically to potential ultrasonic trackers by opening Airplane mode, playing masking noise, launching music/radio, or emitting an HF tone."
            ),
            howToUse = t(
                isRussian,
                "Включите триггер, выберите действие и настройте ползунками паузу (кулдаун) и длительность (фикс, случайный диапазон от–до или ∞ бесконечно до Стоп). Кнопка «Проверить реакцию» тестирует сценарий сразу.",
                "Enable the trigger, choose an action, set cooldown and duration with sliders (fixed, random range or ∞), and use Test reaction."
            ),
            importantNote = t(
                isRussian,
                "Работает независимо от триггера пика шума и триггера лая — настройки не перезаписывают друг друга. Если музыка уже играет, повторное срабатывание не поставит её на паузу.",
                "Runs independently from noise-peak and bark triggers. Repeated triggers will not pause already-playing music."
            )
        )

        "trigger_peak" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Триггер: пик шума / голоса", "Trigger: noise / voice peak"),
            whatItIs = t(
                isRussian,
                "Автоматический сценарий при превышении общей громкости в комнате выше заданного порога dBFS.",
                "An automated reaction whenever overall room loudness crosses your chosen dBFS threshold."
            ),
            whyNeeded = t(
                isRussian,
                "Удобно, например, если хотите включать маскирующий шум или музыку, как только в помещении начинается громкий разговор или посторонний шум.",
                "Useful when you want masking noise, music or an alert to kick in as soon as loud speech or noise starts."
            ),
            howToUse = t(
                isRussian,
                "Ползунком выставите порог dBFS (чем правее, тем громче должен быть звук), настройте кулдаун и длительность (фикс / от–до рандом / ∞) и выберите действие.",
                "Drag the dBFS threshold slider, configure cooldown and duration (fixed / random range / ∞), and choose the action."
            ),
            importantNote = t(
                isRussian,
                "При слишком низком пороге (например, −45 dBFS) триггер может срабатывать от обычного фонового гула — подберите значение под вашу комнату.",
                "Setting the threshold too low (e.g., −45 dBFS) can trigger on ambient hum — tune it to your room."
            )
        )

        "api_keys" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Зашифрованные API-ключи", "Encrypted provider API keys"),
            whatItIs = t(
                isRussian,
                "Хранилище ваших личных ключей для необязательных внешних сервисов: OpenCellID, Unwired Labs и карт-провайдера — с настраиваемым сохранением при обновлениях и шифрованным бэкапом.",
                "Storage for your personal keys used by optional external lookups: OpenCellID, Unwired Labs and custom map providers, with configurable update retention and encrypted backup."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы ключи не слетали при обновлении или перезапуске приложения, не требовали повторного ввода и никогда не хранились в открытом виде на диске.",
                "Prevents keys from being lost across app updates or restarts without ever storing them in plaintext on disk."
            ),
            howToUse = t(
                isRussian,
                "Вставьте ключ в нужное поле — при включённом тумблере «Сохранять при обновлениях» он шифруется (AES-256-GCM / Android Keystore) и переживает обычные обновления поверх установленной версии. Для переноса на другой телефон или переустановки с нуля используйте «Экспорт (.skeys)» и «Импорт (.skeys)» с паролем (PBKDF2-HMAC-SHA256 + AES-256-GCM).",
                "Paste a key into its field — with 'Keep across updates' ON it is encrypted (AES-256-GCM / Android Keystore) and survives in-place updates. For clean reinstalls, signature changes, or device migration, use password-protected 'Export (.skeys)' and 'Import (.skeys)' (PBKDF2-HMAC-SHA256 + AES-256-GCM)."
            ),
            importantNote = t(
                isRussian,
                "При обычном обновлении поверх той же подписи APK ключи сохраняются автоматически. Удаление приложения очищает Android Keystore — на этот случай сделайте файл .skeys. При Duress-уничтожении ключи стираются навсегда независимо от настроек.",
                "In-place updates signed with the same key preserve stored keys automatically. Uninstalling clears Android Keystore — keep an encrypted .skeys backup for clean reinstalls. Duress wipe always destroys keys permanently."
            )
        )

        "modules" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Модули и регион радиочастот", "Modules & radio region"),
            whatItIs = t(
                isRussian,
                "Выключатель для каждого из 12 модулей Sentinel (плюс кнопки «Включить все» / «Отключить все») и выбор региона частот (300 стран/территорий).",
                "Toggle switches for all 12 Sentinel modules (plus Enable all / Disable all) and a radio-frequency region selector (300 countries/territories)."
            ),
            whyNeeded = t(
                isRussian,
                "Позволяет выключить всё лишнее для экономии батареи и чистоты интерфейса, а выбор региона помогает точно оценивать, типичны ли 2G/3G и частоты сети для вашей страны.",
                "Lets you disable unused modules for a cleaner UI, while the region profile checks whether 2G/3G and bands match your country."
            ),
            howToUse = t(
                isRussian,
                "Отключайте ненужные модули тумблерами. Для региона оставьте «Авто (по MCC)» — Sentinel сам определит страну по оператору, либо выберите вручную.",
                "Toggle modules on/off. Leave region on Auto (by MCC) for automatic detection or pick a country manually."
            ),
            importantNote = t(
                isRussian,
                "Выключенный модуль полностью останавливает свой сбор данных и скрывает карточки из вкладок, пока вы снова его не включите.",
                "Disabling a module stops its state and hides its cards until re-enabled."
            )
        )

        "card_order" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Порядок карточек во всех меню", "Card order across all menus"),
            whatItIs = t(
                isRussian,
                "Редактор последовательности карточек для каждой вкладки («Обзор», «Звук», «Сеть», «Настройки»).",
                "A reorder tool letting you arrange the exact card sequence inside Overview, Audio, Network and Settings."
            ),
            whyNeeded = t(
                isRussian,
                "Чтобы самые важные для вас инструменты (например, карта, соты или спектр) всегда были в самом верху, а редкие настройки — внизу.",
                "Keeps your most-used tools (like map, cellular or spectrum) at the top and rarely changed cards at the bottom."
            ),
            howToUse = t(
                isRussian,
                "Выберите раздел из списка и двигайте карточки кнопками «↑» / «↓». Либо включите «Кнопки ↑ / ↓ прямо на карточках», чтобы сортировать их прямо на месте в любом меню.",
                "Pick a tab and press ↑ / ↓, or enable Inline ↑ / ↓ buttons to reorder cards directly inside any menu."
            ),
            importantNote = t(
                isRussian,
                "В разделе «Сеть» верхняя полоса быстрых кнопок тоже автоматически подстраивается под ваш порядок карточек. Вернуть стандарт можно кнопкой «Сбросить».",
                "Network's top quick-jump bar automatically matches your custom order, and Reset restores defaults anytime."
            )
        )

        "reset_all" -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Общий сброс настроек", "Reset all settings"),
            whatItIs = t(
                isRussian,
                "Возврат всех настроек интерфейса, модулей, тем, порядка карточек, ползунков триггеров, карты и лимитов к заводским значениям Sentinel.",
                "Restores all UI, module, theme, card-order, trigger-slider, map and quota settings back to Sentinel defaults."
            ),
            whyNeeded = t(
                isRussian,
                "Если экспериментировали с настройками и хочется быстро вернуться к проверенной базовой конфигурации в один клик.",
                "Handy when you want to return cleanly to the tested default setup in one tap."
            ),
            howToUse = t(
                isRussian,
                "Нажмите «Сбросить ВСЕ настройки» и подтвердите действие во всплывающем окне.",
                "Tap Reset ALL settings and confirm in the dialog."
            ),
            importantNote = t(
                isRussian,
                "Ваш PIN-код, зашифрованный журнал событий и сохранённые в Keystore API-ключи при общем сбросе НЕ удаляются — они очищаются только отдельными кнопками.",
                "Your PIN, encrypted event journal, and Keystore API keys are NOT deleted by Global Reset — each has its own dedicated clear action."
            )
        )

        else -> HelpTopic(
            id = topicId,
            title = t(isRussian, "Справка Sentinel", "Sentinel help"),
            whatItIs = t(isRussian, "Локальный инструмент диагностики приватности устройства.", "Local on-device privacy diagnostics tool."),
            whyNeeded = t(isRussian, "Помогает контролировать датчики, радиоэфир и настройки безопасности телефона.", "Helps inspect device sensors, radio signals and security posture."),
            howToUse = t(isRussian, "Все основные действия выполняются кнопками внутри карточки.", "Use the controls inside this card to inspect or configure."),
            importantNote = t(isRussian, "Sentinel работает локально и не отправляет ваши данные без явного разрешения.", "Sentinel runs locally and never uploads your data without explicit action.")
        )
    }

    private fun t(isRussian: Boolean, ru: String, en: String): String = if (isRussian) ru else en
}
