package dev.sentinel.android

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.view.WindowManager
import dev.sentinel.android.cell.data.HybridCellRepository
import dev.sentinel.android.cell.data.local.CellTowerDatabase
import dev.sentinel.android.cell.data.remote.CellRemoteClientFactory

class MainActivity : ComponentActivity() {
    private val asyncApiKeyStore by lazy {
        AsyncApiKeyStore(EncryptedApiKeyStore(applicationContext), lifecycleScope)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val blacklistWriteDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val profileViewModel by viewModels<ProfileViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                ProfileViewModel { withContext(Dispatchers.IO) { DeviceCapabilityProfile.inspect(app) } }
            }
        }
    }
    private val acousticViewModel by viewModels<AcousticViewModel> {
        val app = applicationContext
        val rulesPrefs = app.getSharedPreferences("sentinel_acoustic_rules", Context.MODE_PRIVATE)
        val limitsStore = StorageLimitsStore(app)
        viewModelFactory {
            initializer {
                var modelRef: AcousticViewModel? = null
                val fgMonitorStore = MonitorConfigStore(app)
                val fgPlaybackProbe = AndroidDevicePlaybackMonitor(app) { _, _ -> }
                AcousticViewModel(
                    loadRules = { BeaconRuleEngine.deserialize(rulesPrefs.getString("beacon_rules", null)) },
                    saveRules = { rules -> rulesPrefs.edit().putString("beacon_rules", BeaconRuleEngine.serialize(rules)).apply() },
                    holdMic = { AudioDiagnostics.holdMicrophone(app) },
                    waterfallMaxFramesProvider = { limitsStore.load().waterfallMaxFrames },
                    hardwareNearUltrasoundProvider = {
                        when (AudioHardwareCapabilities.inspect(app).microphoneNearUltrasound) {
                            HardwareSupport.REPORTED_SUPPORTED -> true
                            HardwareSupport.REPORTED_UNSUPPORTED -> false
                            HardwareSupport.UNKNOWN -> null
                        }
                    },
                    selfAudioSuppressionProvider = {
                        val monState = SentinelMonitorService.state.value
                        if (monState.activeSelfAudioFilterReason != null) {
                            true
                        } else {
                            val filterCfg = fgMonitorStore.loadMonitor().selfAudioFilter
                            filterCfg.enabled && (fgPlaybackProbe.currentActiveMask() and filterCfg.enabledMask()) != 0
                        }
                    },
                    captureAudio = { onSample ->
                        AudioDiagnostics.capture(
                            context = app,
                            windowProvider = { modelRef?.uiState?.value?.fftWindow ?: FftWindowFunction.HANN },
                            sourcePreferenceProvider = { fgMonitorStore.loadMonitor().micCaptureSource },
                            onSample = onSample
                        )
                    }
                ).also { modelRef = it }
            }
        }
    }
    private val cellularViewModel by viewModels<CellularViewModel> {
        val app = applicationContext
        val cellDb = CellTowerDatabase.create(app)
        val baselinePrefs = app.getSharedPreferences("sentinel_cell_baseline", Context.MODE_PRIVATE)
        val limitsStore = StorageLimitsStore(app)
        val keyRetentionStore = ApiKeyRetentionStore(app)
        val encryptedCellCache = EncryptedCellCacheStore(app)
        val cellPolicyStore = CellVerificationPolicyStore(app)
        val encryptedBlacklistStore = EncryptedCellBlacklistStore(app)
        val offlineStorageStore = OfflineStorageConfigStore(app)
        val moduleCfgStore = ModuleConfigStore(app)
        MapTileLoader.configure(app) { offlineStorageStore.load() }
        val hybridRepo = HybridCellRepository(
            cellTowerDao = cellDb.cellTowerDao(),
            beaconDbApi = CellRemoteClientFactory.createBeaconDbApi(),
            unwiredLabsApi = CellRemoteClientFactory.createUnwiredLabsApi(),
            readEncryptedCache = { tower ->
                encryptedCellCache.getVerified(tower, ttlMs = limitsStore.load().openCellIdCacheTtlMs)
            },
            writeEncryptedCache = { verified ->
                encryptedCellCache.put(
                    tower = verified.tower,
                    latitude = verified.latitude,
                    longitude = verified.longitude,
                    accuracyMeters = verified.accuracyMeters,
                    provider = verified.source.name,
                    ttlMs = limitsStore.load().openCellIdCacheTtlMs
                )
            }
        )
        viewModelFactory {
            initializer {
                CellularViewModel(
                    readCells = { CellularDiagnostics.read(app) },
                    lookupCell = { key, cell -> OpenCellIdLookup.lookup(app, key, cell) },
                    clearLookupCache = { OpenCellIdLookup.clearCache() },
                    hybridRepository = hybridRepo,
                    countCachedTowers = { withContext(Dispatchers.IO) { cellDb.cellTowerDao().count() } },
                    clearCachedTowers = {
                        withContext(Dispatchers.IO) {
                            cellDb.cellTowerDao().deleteAll()
                            encryptedCellCache.clear()
                        }
                    },
                    loadBaseline = { dev.sentinel.android.cell.CellBaselineTracker.deserialize(baselinePrefs.getString("baseline_v1", null)) },
                    saveBaseline = { serialized -> baselinePrefs.edit().putString("baseline_v1", serialized).apply() },
                    limitsProvider = { limitsStore.load() },
                    persistApiKeys = true,
                    shouldPersistApiKeys = { keyRetentionStore.load().persistAcrossUpdates },
                    shouldClearRamOnLock = { keyRetentionStore.load().clearFromRamOnLock },
                    loadSavedApiKeys = { asyncApiKeyStore.loadCached() },
                    saveApiKeys = { updated -> asyncApiKeyStore.updateDebounced { updated } },
                    offlineOnly = BuildConfig.OFFLINE_ONLY,
                    openCellIdModuleEnabled = { moduleCfgStore.load().isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID) },
                    loadAutoVerifyPolicy = { cellPolicyStore.loadAutoVerify() },
                    saveAutoVerifyPolicy = { cfg -> cellPolicyStore.saveAutoVerify(cfg) },
                    loadBlacklistRules = { cellPolicyStore.loadBlacklistRules() },
                    saveBlacklistRules = { rules -> cellPolicyStore.saveBlacklistRules(rules) },
                    loadBlacklistRegistry = { encryptedBlacklistStore.load() },
                    saveBlacklistRegistry = { reg ->
                        lifecycleScope.launch(blacklistWriteDispatcher) {
                            encryptedBlacklistStore.save(reg)
                        }
                    },
                    shouldPersistOpenCellIdOffline = { offlineStorageStore.load().persistOpenCellIdToRoom },
                    findRoomTowerCoords = { key ->
                        withContext(Dispatchers.IO) {
                            val mcc = key.mcc.toIntOrNull() ?: return@withContext null
                            val mnc = key.mnc.toIntOrNull() ?: return@withContext null
                            val lac = key.areaCode.toInt()
                            val entity = cellDb.cellTowerDao().findTower(mcc, mnc, lac, key.cellId)
                                ?: return@withContext null
                            Triple(entity.latitude, entity.longitude, entity.accuracyMeters)
                        }
                    },
                    resolveSightingLocation = {
                        withContext(Dispatchers.IO) {
                            val posCfg = offlineStorageStore.load().positioningFallback
                            val fine = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val coarse = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val lm = app.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
                            val candidates = mutableListOf<android.location.Location>()
                            if ((fine || coarse) && lm != null) {
                                if (posCfg.preferGps && runCatching { lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                                    try {
                                        lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                                    } catch (_: SecurityException) {
                                        null
                                    } catch (_: Throwable) {
                                        null
                                    }?.let { candidates += it }
                                }
                                if (candidates.isEmpty() && posCfg.allowOsNetworkFallback) {
                                    listOf(
                                        android.location.LocationManager.NETWORK_PROVIDER,
                                        android.location.LocationManager.PASSIVE_PROVIDER
                                    ).forEach { p ->
                                        try {
                                            lm.getLastKnownLocation(p)
                                        } catch (_: SecurityException) {
                                            null
                                        } catch (_: Throwable) {
                                            null
                                        }?.let { candidates += it }
                                    }
                                }
                            }
                            val bestOs = candidates.maxByOrNull { it.time }
                            if (bestOs != null) {
                                return@withContext SightingCoordinate(
                                    latitude = bestOs.latitude,
                                    longitude = bestOs.longitude,
                                    accuracyMeters = bestOs.accuracy.toInt().coerceAtLeast(1),
                                    sourceLabel = if (bestOs.provider == android.location.LocationManager.GPS_PROVIDER) "GPS" else "NET"
                                )
                            }
                            null
                        }
                    },
                    resolveLastResortAreaLocation = {
                        withContext(Dispatchers.IO) {
                            val recentRoom = runCatching { cellDb.cellTowerDao().listRecent(1).firstOrNull() }.getOrNull()
                                ?: return@withContext null
                            SightingCoordinate(
                                latitude = recentRoom.latitude,
                                longitude = recentRoom.longitude,
                                accuracyMeters = recentRoom.accuracyMeters,
                                sourceLabel = "ROOM_AREA"
                            )
                        }
                    },
                    lookupNearbyAreaCells = { key, lat, lon, mcc, mnc ->
                        OpenCellIdLookup.lookupInArea(
                            context = app,
                            apiKey = key,
                            centerLat = lat,
                            centerLon = lon,
                            mcc = mcc,
                            mnc = mnc
                        )
                    }
                )
            }
        }
    }
    private val privacyViewModel by viewModels<PrivacyViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                PrivacyViewModel { PrivacyInspector.snapshot(app) }
            }
        }
    }
    private val hygieneViewModel by viewModels<DeviceHygieneViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                DeviceHygieneViewModel { withContext(Dispatchers.IO) { DeviceHygieneInspector.inspect(app) } }
            }
        }
    }
    private val radioPerimeterViewModel by viewModels<RadioPerimeterViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                RadioPerimeterViewModel { withContext(Dispatchers.IO) { RadioPerimeterInspector.inspect(app) } }
            }
        }
    }
    private val maskingViewModel by viewModels<AudioMaskingViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                AudioMaskingViewModel { stateProvider, onTrackChanged, onInterrupted ->
                    AudioMaskingEngine.play(app, stateProvider, onTrackChanged, onInterrupted)
                }
            }
        }
    }
    private val wirelessAuditViewModel by viewModels<WirelessAuditViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                WirelessAuditViewModel { withContext(Dispatchers.IO) { WirelessAuditInspector.inspectPassive(app) } }
            }
        }
    }
    private val mapLayerViewModel by viewModels<MapLayerViewModel> {
        val app = applicationContext
        val cellDb = CellTowerDatabase.create(app)
        val keyRetentionStore = ApiKeyRetentionStore(app)
        val offlineStorageStore = OfflineStorageConfigStore(app)
        MapTileLoader.configure(app) { offlineStorageStore.load() }
        viewModelFactory {
            initializer {
                MapLayerViewModel(
                    fetchSingleFix = {
                        withContext(Dispatchers.IO) {
                            val posCfg = offlineStorageStore.load().positioningFallback
                            val fine = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val coarse = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val lm = app.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
                            // 1. Optional GPS only when explicitly opted-in by user
                            if (posCfg.preferGps && (fine || coarse) && lm != null &&
                                runCatching { lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) }.getOrDefault(false)
                            ) {
                                val gps = try {
                                    lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                                } catch (_: SecurityException) {
                                    null
                                } catch (_: Throwable) {
                                    null
                                }
                                if (gps != null) {
                                    return@withContext MapPin(
                                        id = "fix_${gps.time}",
                                        latitude = gps.latitude,
                                        longitude = gps.longitude,
                                        accuracyMeters = gps.accuracy.toInt().coerceAtLeast(1),
                                        kind = MapPinKind.CURRENT_LOCATION,
                                        label = "Fix (GPS)",
                                        timestampMs = gps.time
                                    )
                                }
                            }
                            // 2. Primary GPS-free mode: offline cell-tower RSSI trilateration (Room + visible cells)
                            if (posCfg.allowOfflineCellTriangulation) {
                                val triangulated = runCatching {
                                    cellularViewModel.estimateTriangulatedPositionOffline()
                                }.getOrNull()
                                if (triangulated != null) {
                                    val isRu = UiText.isRussian(app)
                                    val now = System.currentTimeMillis()
                                    return@withContext MapPin(
                                        id = "tri_$now",
                                        latitude = triangulated.latitude,
                                        longitude = triangulated.longitude,
                                        accuracyMeters = triangulated.accuracyMeters,
                                        kind = MapPinKind.CURRENT_LOCATION,
                                        label = triangulated.summary(isRu),
                                        timestampMs = now
                                    )
                                }
                            }
                            // 3. Cellular / Wi-Fi OS network provider fallback (no GPS satellites)
                            if (posCfg.allowOsNetworkFallback && (fine || coarse) && lm != null) {
                                val bestNet = listOf(
                                    android.location.LocationManager.NETWORK_PROVIDER,
                                    android.location.LocationManager.PASSIVE_PROVIDER
                                ).mapNotNull { p ->
                                    try {
                                        lm.getLastKnownLocation(p)
                                    } catch (_: SecurityException) {
                                        null
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }.maxByOrNull { it.time }
                                if (bestNet != null) {
                                    return@withContext MapPin(
                                        id = "fix_${bestNet.time}",
                                        latitude = bestNet.latitude,
                                        longitude = bestNet.longitude,
                                        accuracyMeters = bestNet.accuracy.toInt().coerceAtLeast(1),
                                        kind = MapPinKind.CURRENT_LOCATION,
                                        label = "Fix (${bestNet.provider})",
                                        timestampMs = bestNet.time
                                    )
                                }
                            }
                            // 4. Last-resort purely offline Room cell tower area (zero GPS / zero network)
                            val recentRoom = runCatching { cellDb.cellTowerDao().listRecent(1).firstOrNull() }.getOrNull()
                            if (recentRoom != null) {
                                val isRu = UiText.isRussian(app)
                                val now = System.currentTimeMillis()
                                return@withContext MapPin(
                                    id = "room_fix_$now",
                                    latitude = recentRoom.latitude,
                                    longitude = recentRoom.longitude,
                                    accuracyMeters = recentRoom.accuracyMeters,
                                    kind = MapPinKind.CURRENT_LOCATION,
                                    label = UiText.get(
                                        isRu,
                                        "Оценка по базе Room (без GPS)",
                                        "Offline Room cell estimate (no GPS)"
                                    ),
                                    timestampMs = now
                                )
                            }
                            null
                        }
                    },
                    loadRoomTowers = { limit ->
                        withContext(Dispatchers.IO) {
                            val entities = if (limit == null) {
                                cellDb.cellTowerDao().listAll()
                            } else {
                                cellDb.cellTowerDao().listRecent(limit)
                            }
                            val blRegistry = EncryptedCellBlacklistStore(app).load()
                            val blPolicy = CellVerificationPolicyStore(app).loadBlacklistRules()
                            val plottedKeys = HashSet<String>()
                            val roomPins = entities.map { entity ->
                                val keyStr = "${entity.mcc}_${entity.mnc}_${entity.lac}_${entity.cid}"
                                plottedKeys += keyStr
                                val is2g = entity.radioType.equals("GSM", ignoreCase = true)
                                val isBlacklisted = blPolicy.blacklistEnabled && blRegistry.blacklistedEntries.any {
                                    val isStaleProviderMissOnly = !it.manual &&
                                        it.reasonCodes.isNotEmpty() &&
                                        it.reasonCodes.all { code -> code == dev.sentinel.android.cell.CellBlacklistEvaluator.RULE_NOT_FOUND }
                                    !isStaleProviderMissOnly &&
                                        it.key.mcc.toIntOrNull() == entity.mcc &&
                                        it.key.mnc.toIntOrNull() == entity.mnc &&
                                        it.key.areaCode == entity.lac.toLong() &&
                                        it.key.cellId == entity.cid
                                }
                                val blSuffix = if (isBlacklisted) " [ЧС]" else ""
                                MapPin(
                                    id = "room_$keyStr",
                                    latitude = entity.latitude,
                                    longitude = entity.longitude,
                                    accuracyMeters = entity.accuracyMeters,
                                    kind = MapPinKind.CELL_OBSERVATION,
                                    label = "${entity.radioType} ${entity.mcc}/${entity.mnc} CID=${entity.cid} (${entity.source})$blSuffix",
                                    timestampMs = entity.updatedAtMs,
                                    towerRisk = if (is2g || isBlacklisted) MapTowerRisk.SUSPICIOUS_DANGEROUS else MapTowerRisk.SAFE_VERIFIED
                                )
                            }
                            val blacklistPins = if (blPolicy.blacklistEnabled) {
                                blRegistry.blacklistedEntries.mapNotNull { entry ->
                                    val lat = entry.latitude ?: return@mapNotNull null
                                    val lon = entry.longitude ?: return@mapNotNull null
                                    val normMcc = entry.key.mcc.toIntOrNull()?.toString() ?: entry.key.mcc.trim()
                                    val normMnc = entry.key.mnc.toIntOrNull()?.toString() ?: entry.key.mnc.trim()
                                    val keyStr = "${normMcc}_${normMnc}_${entry.key.areaCode}_${entry.key.cellId}"
                                    if (keyStr in plottedKeys) return@mapNotNull null
                                    val srcTag = entry.locationSource?.let { " · ~$it" } ?: ""
                                    MapPin(
                                        id = "bl_$keyStr",
                                        latitude = lat,
                                        longitude = lon,
                                        accuracyMeters = entry.accuracyMeters,
                                        kind = MapPinKind.CELL_OBSERVATION,
                                        label = "${entry.key.technology} ${entry.key.mcc}/${entry.key.mnc} CID=${entry.key.cellId} [ЧС]$srcTag",
                                        timestampMs = entry.lastSeenAtMs,
                                        confidence = dev.sentinel.android.cell.ObservationConfidenceLevel.LOW,
                                        towerRisk = MapTowerRisk.SUSPICIOUS_DANGEROUS
                                    )
                                }
                            } else emptyList()
                            roomPins + blacklistPins
                        }
                    },
                    persistApiKeys = true,
                    shouldPersistApiKeys = { keyRetentionStore.load().persistAcrossUpdates },
                    shouldClearRamOnLock = { keyRetentionStore.load().clearFromRamOnLock },
                    loadSavedApiKeys = { asyncApiKeyStore.loadCached() },
                    saveApiKeys = { updated -> asyncApiKeyStore.updateDebounced { updated } }
                )
            }
        }
    }
    private val networkDiagnosticsViewModel by viewModels<NetworkDiagnosticsViewModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                NetworkDiagnosticsViewModel(
                    inspectLink = { withContext(Dispatchers.IO) { NetworkDiagnosticsInspector.inspect(app) } },
                    onStopVpnService = {
                        runCatching {
                            app.startService(
                                Intent(app, LocalDnsVpnService::class.java).setAction(LocalDnsVpnService.ACTION_STOP)
                            )
                        }
                    }
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) {
            android.os.StrictMode.setVmPolicy(
                android.os.StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build()
            )
        }
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            SentinelApp(
                lifecycle,
                asyncApiKeyStore,
                { profileViewModel },
                { acousticViewModel },
                { cellularViewModel },
                { privacyViewModel },
                { hygieneViewModel },
                { radioPerimeterViewModel },
                { maskingViewModel },
                { wirelessAuditViewModel },
                { mapLayerViewModel },
                { networkDiagnosticsViewModel }
            )
        }
    }
}

@Composable
private fun SentinelApp(
    activityLifecycle: Lifecycle,
    asyncApiKeyStore: AsyncApiKeyStore,
    profileModel: () -> ProfileViewModel,
    acousticModel: () -> AcousticViewModel,
    cellularModel: () -> CellularViewModel,
    privacyModel: () -> PrivacyViewModel,
    hygieneModel: () -> DeviceHygieneViewModel,
    radioPerimeterModel: () -> RadioPerimeterViewModel,
    maskingModel: () -> AudioMaskingViewModel,
    wirelessAuditModel: () -> WirelessAuditViewModel,
    mapLayerModel: () -> MapLayerViewModel,
    networkDiagnosticsModel: () -> NetworkDiagnosticsViewModel
) {
    val context = LocalContext.current
    val marker = remember(context) { VaultDestructionMarker(context) }
    val duressCoordinator = remember(context) { DuressDestructionCoordinator(context) }
    val deviceWipeCoordinator = remember(context) { DeviceWipeCoordinator(context) }
    val emergencyNotifier = remember(context) { EmergencyContactNotifier(context) }
    var deviceWipeConfig by remember(deviceWipeCoordinator) { mutableStateOf(DeviceWipeConfig()) }
    var deviceAdminActive by remember(deviceWipeCoordinator) { mutableStateOf(false) }
    val deviceAdminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        deviceAdminActive = deviceWipeCoordinator.isDeviceAdminActive()
        deviceWipeConfig = deviceWipeCoordinator.loadConfig()
    }
    var recoveryState by remember(marker) { mutableStateOf(StartupRecoveryState.AMBIGUOUS_MARKER_BLOCKED) }
    var recoveryStatusMsg by remember { mutableStateOf("") }
    var recoveryBusy by remember { mutableStateOf(false) }
    var blocked by remember(marker) { mutableStateOf(marker.present) }
    val recoveryScope = rememberCoroutineScope()
    LaunchedEffect(blocked) {
        if (blocked) {
            recoveryState = withContext(Dispatchers.IO) { duressCoordinator.inspectStartupRecovery() }
        }
    }
    if (blocked) {
        StorageBlockedScreen(
            recoveryState = recoveryState,
            statusMessage = recoveryStatusMsg,
            onResumeCleanup = {
                if (recoveryBusy) return@StorageBlockedScreen
                recoveryBusy = true
                recoveryScope.launch {
                    val (outcome, nextState) = withContext(Dispatchers.IO) {
                        val res = duressCoordinator.resumeCleanupOffline()
                        res to duressCoordinator.inspectStartupRecovery()
                    }
                    recoveryState = nextState
                    recoveryStatusMsg = if (outcome.fullyCleaned) {
                        UiText.get(
                            context,
                            "Отзыв ключей и очистка файлов подтверждены. Теперь доступен явный сброс.",
                            "Key revocation and file cleanup verified. Explicit reset is now available."
                        )
                    } else {
                        UiText.get(
                            context,
                            "Очистка не подтверждена полностью; маркер сохранён. Повторите позже.",
                            "Cleanup not fully confirmed; marker retained. Retry later."
                        )
                    }
                    recoveryBusy = false
                }
            },
            onConfirmExplicitReset = {
                if (recoveryBusy) return@StorageBlockedScreen
                recoveryBusy = true
                recoveryScope.launch {
                    val (ok, nextState) = withContext(Dispatchers.IO) {
                        val resetOk = duressCoordinator.confirmExplicitReset(userConfirmed = true)
                        resetOk to duressCoordinator.inspectStartupRecovery()
                    }
                    recoveryState = nextState
                    if (ok) {
                        blocked = false
                        recoveryStatusMsg = ""
                    } else {
                        recoveryStatusMsg = UiText.get(
                            context,
                            "Сброс отклонён: очистка ещё не завершена.",
                            "Reset refused: cleanup is not yet verified."
                        )
                    }
                    recoveryBusy = false
                }
            }
        )
        return
    }
    val lockStore = remember(context) { AppLockStore(context) }
    val duressGuestStore = remember(context, lockStore) { DuressAndGuestPinStore(context, AndroidKeyStoreBridge, lockStore) }
    var guestScope by remember { mutableStateOf<GuestAccessScope?>(null) }
    var duressPinConfigured by remember(duressGuestStore) { mutableStateOf(false) }
    var guestPinConfigured by remember(duressGuestStore) { mutableStateOf(false) }
    var emergencyContactCfg by remember(emergencyNotifier) { mutableStateOf(EmergencyContactConfig()) }
    var secondaryPinStatus by remember { mutableStateOf<String?>(null) }
    val baseLogger = remember(context) { EventLogger(context) }
    val moduleStore = remember(context) { ModuleConfigStore(context) }
    val storageLimitsStore = remember(context) { StorageLimitsStore(context) }
    val profileHandle = remember(profileModel) { LazyModelHandle(profileModel) }
    val acousticHandle = remember(acousticModel) { LazyModelHandle(acousticModel) }
    val cellularHandle = remember(cellularModel) { LazyModelHandle(cellularModel) }
    val hygieneHandle = remember(hygieneModel) { LazyModelHandle(hygieneModel) }
    val radioHandle = remember(radioPerimeterModel) { LazyModelHandle(radioPerimeterModel) }
    val maskingHandle = remember(maskingModel) { LazyModelHandle(maskingModel) }
    val wirelessHandle = remember(wirelessAuditModel) { LazyModelHandle(wirelessAuditModel) }
    val mapHandle = remember(mapLayerModel) { LazyModelHandle(mapLayerModel) }
    val networkHandle = remember(networkDiagnosticsModel) { LazyModelHandle(networkDiagnosticsModel) }
    val privacy = remember(privacyModel) { privacyModel() }
    val monitorConfigStore = remember(context) { MonitorConfigStore(context) }
    val cardOrderStore = remember(context) { CardOrderStore(context) }
    val apiKeyStore = remember(context) { EncryptedApiKeyStore(context) }
    val apiKeyRetentionStore = remember(context) { ApiKeyRetentionStore(context) }
    val discreetModeStore = remember(context) { DiscreetModeStore(context) }
    val offlineStorageStore = remember(context) { OfflineStorageConfigStore(context) }
    val offlineTileStore = remember(context) { OfflineMapTileStore(context) }
    val appProfileStore = remember(context) { AppProfileStore(context) }
    val journalPrefsStore = remember(context) { JournalPreferencesStore(context) }
    val scope = rememberCoroutineScope()
    var moduleConfig by remember(moduleStore) { mutableStateOf(moduleStore.load()) }
    var storageLimits by remember(storageLimitsStore) { mutableStateOf(storageLimitsStore.load()) }
    var monitorConfig by remember(monitorConfigStore) { mutableStateOf(monitorConfigStore.loadMonitor()) }
    var triggerConfig by remember(monitorConfigStore) { mutableStateOf(monitorConfigStore.loadTrigger()) }
    var cardOrder by remember(cardOrderStore) { mutableStateOf(cardOrderStore.load()) }
    var apiKeyRetention by remember(apiKeyRetentionStore) { mutableStateOf(apiKeyRetentionStore.load()) }
    val apiKeyLoadStatus by asyncApiKeyStore.status.collectAsStateWithLifecycle()
    val cachedPersistedApiKeys by asyncApiKeyStore.keys.collectAsStateWithLifecycle()
    var deferredModulesReady by remember { mutableStateOf(false) }
    var apiKeyBackupStatus by remember { mutableStateOf<String?>(null) }
    var pendingExportPassphrase by remember { mutableStateOf<CharArray?>(null) }
    var pendingImportPayload by remember { mutableStateOf<ByteArray?>(null) }
    var importPassphraseError by remember { mutableStateOf<String?>(null) }
    var discreetConfig by remember(discreetModeStore) { mutableStateOf(DiscreetModeConfig()) }
    var offlineStorageConfig by remember(offlineStorageStore) { mutableStateOf(OfflineStorageConfig()) }
    var activeProfileId by remember(appProfileStore) { mutableStateOf<String?>(null) }
    var customProfiles by remember(appProfileStore) { mutableStateOf<List<AppEnvironmentProfile>>(emptyList()) }
    var autoProfileConfig by remember(appProfileStore) { mutableStateOf(AutoProfileConfig.Defaults) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withContext(Dispatchers.IO) {
            val loadedWipeCfg = deviceWipeCoordinator.loadConfig()
            val loadedAdminActive = deviceWipeCoordinator.isDeviceAdminActive()
            val loadedDuress = duressGuestStore.isDuressConfigured
            val loadedGuest = duressGuestStore.isGuestConfigured
            val loadedEmergency = emergencyNotifier.loadConfig()
            val loadedDiscreet = discreetModeStore.load()
            val loadedOffline = offlineStorageStore.load()
            val loadedActiveProfile = appProfileStore.loadActiveProfileId()
            val loadedCustom = appProfileStore.loadCustomProfiles()
            val loadedAuto = appProfileStore.loadAutoConfig()
            withContext(Dispatchers.Main) {
                deviceWipeConfig = loadedWipeCfg
                deviceAdminActive = loadedAdminActive
                duressPinConfigured = loadedDuress
                guestPinConfigured = loadedGuest
                emergencyContactCfg = loadedEmergency
                discreetConfig = loadedDiscreet
                offlineStorageConfig = loadedOffline
                activeProfileId = loadedActiveProfile
                customProfiles = loadedCustom
                autoProfileConfig = loadedAuto
            }
        }
        kotlinx.coroutines.delay(140L)
        deferredModulesReady = true
    }
    var profileApplyStatus by remember { mutableStateOf<String?>(null) }
    var pendingProfileExportPassphrase by remember { mutableStateOf<CharArray?>(null) }
    var pendingProfileImportPayload by remember { mutableStateOf<ByteArray?>(null) }
    var profileImportPassError by remember { mutableStateOf<String?>(null) }
    var triggerSelfTestReport by remember { mutableStateOf<TriggerSelfTestReport?>(null) }
    var roomCalibSecondsLeft by remember { mutableStateOf(0) }
    var roomCalibResult by remember { mutableStateOf<TriggerBandCalibrationResult?>(null) }
    var offlineCacheStats by remember { mutableStateOf(OfflineCacheStats()) }
    var offlineStorageStatus by remember { mutableStateOf<String?>(null) }
    var useCategorizedSettings by rememberSaveable { mutableStateOf(true) }
    var selectedSettingsCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    val keyBackupExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = pendingExportPassphrase
        pendingExportPassphrase = null
        if (uri == null || pass == null) {
            pass?.fill('\u0000')
            return@rememberLauncherForActivityResult
        }
        val persistedKeys = asyncApiKeyStore.loadCached()
        var curOcid = persistedKeys.openCellIdKey
        var curUnwired = persistedKeys.unwiredLabsToken
        var curMap = persistedKeys.mapProviderApiKey
        cellularHandle.ifInitialized {
            curOcid = it.uiState.value.openCellIdKey
            curUnwired = it.uiState.value.unwiredLabsToken
        }
        mapHandle.ifInitialized {
            curMap = it.uiState.value.userProviderApiKey
        }
        val snapshotKeys = StoredApiKeys(
            openCellIdKey = curOcid,
            unwiredLabsToken = curUnwired,
            mapProviderApiKey = curMap
        ).normalized()
        scope.launch(Dispatchers.IO) {
            val currentKeys = if (snapshotKeys.isEmpty) apiKeyStore.load() else snapshotKeys
            val savedOk = try {
                val encrypted = ApiKeyBackupCrypto.encrypt(currentKeys, pass)
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encrypted)
                        out.flush()
                    } != null
                } finally {
                    encrypted.fill(0)
                }
            } catch (_: Exception) {
                false
            } finally {
                pass.fill('\u0000')
            }
            val nowMs = System.currentTimeMillis()
            val updatedRetention = if (savedOk) apiKeyRetentionStore.recordBackupTimestamp(nowMs) else apiKeyRetention
            withContext(Dispatchers.Main) {
                if (savedOk) {
                    apiKeyRetention = updatedRetention
                    apiKeyBackupStatus = UiText.get(
                        context,
                        "Зашифрованный бэкап (.skeys) сохранён. Теперь ключи можно восстановить после любой переустановки.",
                        "Encrypted backup (.skeys) saved. You can now restore keys after any reinstall."
                    )
                } else {
                    apiKeyBackupStatus = UiText.get(
                        context,
                        "Не удалось сохранить зашифрованный файл ключей.",
                        "Could not save encrypted key backup."
                    )
                }
            }
        }
    }
    val keyBackupImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val payload = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        if (bytes.size > 32 * 1024) null else bytes
                    }
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (payload == null || payload.isEmpty()) {
                        apiKeyBackupStatus = UiText.get(
                            context,
                            "Файл пуст или слишком большой для бэкапа .skeys.",
                            "File is empty or too large for a .skeys backup."
                        )
                    } else {
                        pendingImportPayload = payload
                        importPassphraseError = null
                    }
                }
            }
        }
    }
    val profileBackupExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = pendingProfileExportPassphrase
        pendingProfileExportPassphrase = null
        if (uri == null || pass == null) {
            pass?.fill('\u0000')
            return@rememberLauncherForActivityResult
        }
        val snapshotActiveId = activeProfileId
        val snapshotCustom = customProfiles
        val snapshotAuto = autoProfileConfig
        scope.launch(Dispatchers.IO) {
            val savedOk = try {
                val rulesRaw = context.getSharedPreferences("sentinel_acoustic_rules", Context.MODE_PRIVATE)
                    .getString("beacon_rules", null)
                val rules = BeaconRuleEngine.deserialize(rulesRaw)
                val payload = SentinelProfileBackupPayload(
                    activeProfileId = snapshotActiveId,
                    customProfiles = snapshotCustom,
                    autoProfileConfig = snapshotAuto,
                    beaconRules = rules
                )
                val encrypted = ProfileBackupCrypto.encrypt(payload, pass)
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encrypted)
                        out.flush()
                    } != null
                } finally {
                    encrypted.fill(0)
                }
            } catch (_: Exception) {
                false
            } finally {
                pass.fill('\u0000')
            }
            withContext(Dispatchers.Main) {
                profileApplyStatus = if (savedOk) {
                    UiText.get(
                        context,
                        "Зашифрованный бэкап профилей и правил (.sprofile) сохранён.",
                        "Encrypted profiles & beacon rules backup (.sprofile) saved."
                    )
                } else {
                    UiText.get(
                        context,
                        "Не удалось сохранить зашифрованный бэкап (.sprofile).",
                        "Could not save encrypted backup (.sprofile)."
                    )
                }
            }
        }
    }
    val profileBackupImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val data = input.readBytes()
                        if (data.size > 64 * 1024) null else data
                    }
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (bytes == null || bytes.isEmpty()) {
                        profileApplyStatus = UiText.get(
                            context,
                            "Файл пуст или слишком большой для бэкапа .sprofile.",
                            "File is empty or too large for a .sprofile backup."
                        )
                    } else {
                        pendingProfileImportPayload?.fill(0)
                        pendingProfileImportPayload = bytes
                        profileImportPassError = null
                    }
                }
            }
        }
    }
    val mbtilesImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val imported = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        offlineTileStore.importMbtiles(stream, uri.lastPathSegment ?: "offline.mbtiles")
                    }
                }.getOrNull()
                val updatedStats = offlineTileStore.computeStats(0)
                withContext(Dispatchers.Main) {
                    offlineCacheStats = updatedStats
                    offlineStorageStatus = if (imported != null) {
                        UiText.get(context, "Импортирована офлайн-карта: ${imported.name}", "Imported offline map: ${imported.name}")
                    } else {
                        UiText.get(context, "Файл не является корректным архивом .mbtiles.", "File is not a valid .mbtiles SQLite archive.")
                    }
                }
            }
        }
    }
    LaunchedEffect(discreetConfig) {
        val label = discreetConfig.resolveHeaderTitle(UiText.isRussian(context))
        runCatching {
            val activity = context as? ComponentActivity
            @Suppress("DEPRECATION")
            activity?.setTaskDescription(android.app.ActivityManager.TaskDescription(label))
        }
    }
    val monitorServiceState by SentinelMonitorService.state.collectAsStateWithLifecycle()
    val playbackState by TriggerActionExecutor.playbackState.collectAsStateWithLifecycle()
    LaunchedEffect(storageLimits) {
        OpenCellIdLookup.cacheTtlMs = storageLimits.openCellIdCacheTtlMs
        cellularHandle.ifInitialized { it.applyStorageLimits(storageLimits) }
    }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var journalPrefs by remember(journalPrefsStore) { mutableStateOf(journalPrefsStore.load()) }
    fun updateJournalPrefs(next: JournalPreferencesConfig) {
        journalPrefs = next
        journalPrefsStore.save(next)
    }
    var pendingStartMonitor by remember { mutableStateOf(false) }
    var userPausedAudioInSession by remember { mutableStateOf(false) }
    var lastPersistedSpectrumTs by remember { mutableStateOf(0L) }
    var lastPersistedCameraTs by remember { mutableStateOf(0L) }
    var lastPersistedCellTs by remember { mutableStateOf(0L) }
    var lastPersistedTriggerTs by remember { mutableStateOf(0L) }
    var includeSystemAppsInAudit by remember { mutableStateOf(false) }
    var appAuditReport by remember { mutableStateOf(AppPermissionAuditReport()) }
    var nearbyDeviceReport by remember { mutableStateOf<NearbyEnvironmentReport?>(null) }
    var trustedAppCount by remember(context) { mutableStateOf(AppPermissionAuditInspector.loadTrusted(context).size) }
    var auditRefreshNonce by remember { mutableStateOf(0) }
    var isActivityResumed by remember { mutableStateOf(activityLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var resumeEpoch by remember { mutableStateOf(0) }
    var autoLockEnabled by remember { mutableStateOf(lockStore.autoLockEnabled) }
    var autoLockTimeoutMs by remember { mutableStateOf(lockStore.autoLockTimeoutMs) }
    var stopMicOnBackground by remember { mutableStateOf(lockStore.stopMicOnBackground) }
    val lockSession = remember(baseLogger) { LockSession() }
    var unlocked by remember(baseLogger) {
        mutableStateOf(!baseLogger.requiresPin() && !lockStore.shouldLockOnLaunch)
    }
    var pinAction by remember { mutableStateOf<PinAction?>(null) }
    var enrollJournal by remember { mutableStateOf(false) }
    var setupMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var cellGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    var micGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val appearancePrefs = remember(context) {
        val prefs = context.getSharedPreferences("sentinel_appearance", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("palette_v2_migrated", false)) {
            prefs.edit()
                .putString("palette_mode", SentinelPalette.AMOLED_COBALT.prefValue)
                .putBoolean("palette_v2_migrated", true)
                .apply()
        }
        prefs
    }
    var themeMode by remember(appearancePrefs) { mutableStateOf(SentinelThemeMode.fromPref(appearancePrefs.getString("theme_mode", "system"))) }
    var colorPalette by remember(appearancePrefs) { mutableStateOf(SentinelPalette.fromPref(appearancePrefs.getString("palette_mode", SentinelPalette.AMOLED_COBALT.prefValue))) }
    var overviewHeaderStyle by remember(appearancePrefs) { mutableStateOf(OverviewHeaderStyle.fromPref(appearancePrefs.getString("overview_header_style", OverviewHeaderStyle.TACTICAL_BAR.prefValue))) }
    var detailedView by remember(appearancePrefs) { mutableStateOf(appearancePrefs.getBoolean("detailed_view", false)) }
    var activeTab by rememberSaveable { mutableStateOf(SentinelTab.OVERVIEW) }
    var pendingSection by remember { mutableStateOf<String?>(null) }
    var selectedNetKey by remember { mutableStateOf<String?>(null) }

    fun lockInterface() {
        unlocked = false
        activeTab = SentinelTab.OVERVIEW
        pendingSection = null
        exportStatus = null
        if (apiKeyRetention.clearFromRamOnLock) {
            asyncApiKeyStore.clearRamCacheOnly()
        }
        MapTileLoader.clearCache()
        lockSession.invalidate()
        acousticHandle.ifInitialized { it.onLocked(UiText.isRussian(context)) }
        cellularHandle.ifInitialized { it.onLocked() }
        hygieneHandle.ifInitialized { it.onLocked() }
        radioHandle.ifInitialized { it.onLocked() }
        maskingHandle.ifInitialized { it.onLocked(UiText.isRussian(context)) }
        wirelessHandle.ifInitialized { it.onLocked() }
        mapHandle.ifInitialized { it.onLocked() }
        networkHandle.ifInitialized { it.onLocked() }
        privacy.onLocked()
        pinAction = null
        enrollJournal = false
        message = ""
        pin = ""
        confirmation = ""
    }

    fun lockNow() {
        // Stop diagnostics and invalidate the session even if persisting the lock fails.
        lockInterface()
        if (!lockStore.markManuallyLocked()) {
            message = UiText.get(context, "Не удалось сохранить состояние блокировки. Не закрывайте приложение до разблокировки.", "Could not persist the lock state. Do not close the app before unlocking.")
        }
        lockStore.clearBackgroundTimestamp()
    }

    fun requestPinAction(action: PinAction) {
        lockInterface()
        if (lockStore.markManuallyLocked()) {
            pinAction = action
        } else {
            message = UiText.get(context, "Не удалось сохранить блокировку.", "Could not persist the lock.")
        }
    }

    fun recordEvent(category: String, message: String) {
        if (!unlocked) return
        val ticket = lockSession.ticket()
        val eventLogger = lockSession.logger(baseLogger)
        val catUpper = category.uppercase(Locale.US)
        val enrichedMessage = if (catUpper in setOf("EXPORT", "REPORT", "PRIVACY")) {
            message
        } else {
            var geo: JournalEventGeoPoint? = null
            mapHandle.ifInitialized { vm ->
                val pin = vm.uiState.value.currentLocationPin ?: vm.uiState.value.pins.firstOrNull()
                if (pin != null) {
                    val src = when {
                        pin.label.contains("триангул", true) || pin.label.contains("triangul", true) -> "TRIANGULATION"
                        pin.id.startsWith("room_") -> "ROOM"
                        pin.kind == MapPinKind.CURRENT_LOCATION -> "GPS"
                        else -> "LOCAL"
                    }
                    geo = JournalEventGeoPoint(
                        latitude = pin.latitude,
                        longitude = pin.longitude,
                        accuracyMeters = pin.accuracyMeters,
                        source = src
                    )
                }
            }
            var cellRef: JournalEventCellRef? = null
            cellularHandle.ifInitialized { vm ->
                val srv = vm.uiState.value.snapshot.serving
                val mcc = srv?.mcc?.takeIf { it.isNotBlank() }
                val mnc = srv?.mnc?.takeIf { it.isNotBlank() }
                val area = srv?.areaCode?.takeIf { it >= 0L }
                val cid = srv?.cellId?.takeIf { it >= 0L }
                if (mcc != null && mnc != null && area != null && cid != null) {
                    cellRef = JournalEventCellRef(
                        radioType = srv.technology,
                        mcc = mcc,
                        mnc = mnc,
                        areaCode = area,
                        cellId = cid
                    )
                }
            }
            JournalEventContextCodec.attach(message = message, geoPoint = geo, cellRef = cellRef)
        }
        privacy.recordEvent(
            unlocked = unlocked,
            isRussian = UiText.isRussian(context),
            isSessionValid = { unlocked && lockSession.accepts(ticket) },
            appendAndSnapshot = {
                withContext(Dispatchers.IO) {
                    eventLogger.append(category, enrichedMessage)
                    eventLogger.snapshot()
                }
            }
        )
    }

    LaunchedEffect(baseLogger, unlocked) {
        val ticket = lockSession.ticket()
        val eventLogger = lockSession.logger(baseLogger)
        privacy.loadJournal(
            unlocked = unlocked,
            isRussian = UiText.isRussian(context),
            isSessionValid = { unlocked && lockSession.accepts(ticket) },
            snapshot = { withContext(Dispatchers.IO) { eventLogger.snapshot() } }
        )
    }

    val processLifecycle = remember { ProcessLifecycleOwner.get().lifecycle }
    // Re-registering an observer on a settings toggle replays ON_START while still foregrounded.
    DisposableEffect(processLifecycle, lockStore, lockSession, acousticHandle) {
        var expiry: kotlinx.coroutines.Job? = null
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (lockStore.isEnabled) lockStore.markBackgrounded()
                    if (lockStore.stopMicOnBackground) {
                        acousticHandle.ifInitialized { it.onBackgrounded(UiText.isRussian(context)) }
                    }
                    pin = ""
                    confirmation = ""
                    expiry?.cancel()
                    pinAction = null
                    enrollJournal = false
                    if (!unlocked) lockSession.invalidate()
                    if (lockStore.isEnabled && lockStore.autoLockEnabled) {
                        val timeout = lockStore.autoLockTimeoutMs
                        if (timeout <= 0L) lockInterface()
                        else expiry = scope.launch {
                            kotlinx.coroutines.delay(timeout)
                            lockInterface()
                        }
                    }
                }
                Lifecycle.Event.ON_START -> {
                    expiry?.cancel()
                    if (lockStore.shouldLockOnLaunch) lockInterface()
                    lockStore.clearBackgroundTimestamp()
                }
                else -> Unit
            }
        }
        processLifecycle.addObserver(observer)
        onDispose {
            processLifecycle.removeObserver(observer)
            expiry?.cancel()
            lockSession.invalidate()
        }
    }
    var cellDeniedOnce by remember { mutableStateOf(false) }
    var micDeniedOnce by remember { mutableStateOf(false) }
    val cellPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        cellGranted = granted
        val approximateGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            cellDeniedOnce = false
        } else {
            val activity = context as? ComponentActivity
            val showRationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
            if (!showRationale && cellDeniedOnce) {
                AppPermissionAuditInspector.openAppPermissions(context, context.packageName)
            }
            cellDeniedOnce = true
        }
        if (moduleConfig.cellularEnabled) {
            cellularHandle.get().onPermissionResult(
                fineGranted = granted,
                approximateGranted = approximateGranted,
                unlocked = unlocked,
                isRussian = UiText.isRussian(context),
                regionPreference = moduleConfig.regionPreference,
                onEvent = EventSink(::recordEvent)
            )
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val shouldStart = pendingStartMonitor
        pendingStartMonitor = false
        if (shouldStart && micGranted && unlocked) {
            SentinelMonitorService.start(context)
        }
    }
    val allPermissionsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val micNow = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val fineNow = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        micGranted = micNow
        cellGranted = fineNow
        privacy.refreshPermissions()
        acousticHandle.ifInitialized { it.onPermissionResult(micNow, UiText.isRussian(context)) }
        if (pendingStartMonitor && micNow && unlocked) {
            pendingStartMonitor = false
            userPausedAudioInSession = false
            SentinelMonitorService.start(context)
        } else if (micNow && unlocked && !setupMode && moduleConfig.acousticEnabled && !userPausedAudioInSession) {
            if (monitorConfig.backgroundMonitoringEnabled && !monitorServiceState.isRunning) {
                acousticHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                SentinelMonitorService.start(context)
            }
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (granted) {
            micDeniedOnce = false
        } else {
            val activity = context as? ComponentActivity
            val showRationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (!showRationale && micDeniedOnce) {
                AppPermissionAuditInspector.openAppPermissions(context, context.packageName)
            }
            micDeniedOnce = true
        }
        if (moduleConfig.acousticEnabled) {
            val acoustic = acousticHandle.get()
            acoustic.onPermissionResult(granted, UiText.isRussian(context))
            if (granted && !pendingStartMonitor && unlocked && !setupMode && !userPausedAudioInSession) {
                if (monitorConfig.backgroundMonitoringEnabled && !monitorServiceState.isRunning) {
                    acoustic.stopIfRunning(UiText.isRussian(context))
                    maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                    SentinelMonitorService.start(context)
                } else if (monitorConfig.autoStartSpectrumOnMicGrant && !acoustic.uiState.value.isCapturing) {
                    maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                    acoustic.toggleCapture(
                        unlocked = unlocked,
                        setupMode = setupMode,
                        isRussian = UiText.isRussian(context),
                        onEvent = EventSink(::recordEvent)
                    )
                }
            }
        }
        if (pendingStartMonitor) {
            if (granted && unlocked) {
                acousticHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    pendingStartMonitor = false
                    SentinelMonitorService.start(context)
                }
            } else {
                pendingStartMonitor = false
            }
        }
    }
    val cellDumpImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || !unlocked || !moduleConfig.cellularEnabled) return@rememberLauncherForActivityResult
        cellularHandle.get().importCellDump(
            unlocked = unlocked,
            isRussian = UiText.isRussian(context),
            readLines = {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        reader.readLines().asSequence()
                    } ?: emptySequence()
                }
            },
            onEvent = EventSink(::recordEvent)
        )
    }
    val maskingTrackPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || !unlocked || !moduleConfig.audioMaskingEnabled) return@rememberLauncherForActivityResult
        val refs = uris.map { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Audio track"
            MaskingTrackRef(uri = uri.toString(), displayName = name)
        }
        maskingHandle.get().addTracks(refs)
    }
    val mapGeoJsonImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || !unlocked || !moduleConfig.mapLayerEnabled) return@rememberLauncherForActivityResult
        val isRussian = UiText.isRussian(context)
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (raw != null && unlocked) {
                mapHandle.get().importGeoJson(raw, isRussian)
            }
        }
    }
    val mapGeoJsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/geo+json")) { uri ->
        if (uri == null || !unlocked || !moduleConfig.mapLayerEnabled) return@rememberLauncherForActivityResult
        val pins = mapHandle.get().uiState.value.allPins
        val json = MapGeoJsonCodec.exportGeoJson(pins)
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
            }
        }
    }
    fun startLocalDnsVpnService() {
        val snap = runCatching { NetworkDiagnosticsInspector.inspect(context) }.getOrNull()
        val upstream = snap?.dnsServers?.firstOrNull { !it.startsWith("198.18.") && !it.contains(':') }
        val intent = Intent(context, LocalDnsVpnService::class.java).apply {
            if (upstream != null) putExtra(LocalDnsVpnService.EXTRA_UPSTREAM_DNS, upstream)
        }
        runCatching { context.startService(intent) }
    }
    val vpnConsentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && unlocked && moduleConfig.networkMetadataEnabled) {
            startLocalDnsVpnService()
            recordEvent("NETWORK", UiText.get(UiText.isRussian(context), "Пользователь включил локальный DNS-инспектор (VPN)", "User started local DNS inspector (VPN)"))
        }
    }
    val networkJsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null || !unlocked || !moduleConfig.networkMetadataEnabled) return@rememberLauncherForActivityResult
        val isRussian = UiText.isRussian(context)
        val nState = networkHandle.get().uiState.value
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val json = NetworkMetadataExporter.toRedactedJson(
            entries = nState.entries,
            activeTransport = nState.snapshot?.activeTransport ?: "Unknown",
            dnsServers = nState.snapshot?.dnsServers.orEmpty(),
            privateDnsMode = nState.snapshot?.privateDnsMode ?: "Unknown",
            generatedAtIso = iso
        )
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
            }
            if (unlocked) {
                networkHandle.get().onExportStatus(
                    if (ok) UiText.get(isRussian, "Метаданные сети сохранены в JSON.", "Network metadata exported to JSON.")
                    else UiText.get(isRussian, "Не удалось сохранить JSON.", "Could not export JSON.")
                )
            }
        }
    }
    val networkPcapExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.tcpdump.pcap")) { uri ->
        if (uri == null || !unlocked || !moduleConfig.networkMetadataEnabled) return@rememberLauncherForActivityResult
        val isRussian = UiText.isRussian(context)
        val pcap = NetworkMetadataExporter.toRedactedPcap(networkHandle.get().uiState.value.entries)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(pcap) } != null }.getOrDefault(false)
            }
            if (unlocked) {
                networkHandle.get().onExportStatus(
                    if (ok) UiText.get(isRussian, "Обезличенный PCAP сохранён через SAF.", "Redacted PCAP exported via SAF.")
                    else UiText.get(isRussian, "Не удалось сохранить PCAP.", "Could not export PCAP.")
                )
            }
        }
    }
    fun buildRedactedReportMarkdown(isRussian: Boolean): String {
        val pinBound = lockSession.logger(baseLogger) !== baseLogger
        val currentPrivacy = privacy.uiState.value
        val profileSummary = profileHandle.let { handle ->
            var value: RedactedDiagnosticReport.ProfileSummary? = null
            handle.ifInitialized { vm ->
                vm.uiState.value.profile?.let { p ->
                    value = RedactedDiagnosticReport.ProfileSummary(
                        androidRelease = p.androidVersion,
                        sdkInt = p.apiLevel,
                        model = p.deviceName,
                        keystoreAvailable = p.androidKeystoreAvailable,
                        hasTelephony = p.hasTelephony,
                        hasMicrophone = p.hasMicrophone,
                        candidateRatesHz = p.supportedSampleRates
                    )
                }
            }
            value
        }
        val acousticSummary = acousticHandle.let { handle ->
            var value: RedactedDiagnosticReport.AcousticSummary? = null
            handle.ifInitialized { vm ->
                val a = vm.uiState.value
                value = RedactedDiagnosticReport.AcousticSummary(
                    thresholdDbfs = a.thresholdDbfs.toInt(),
                    peakDbfs = a.summary.peakDbfs,
                    thresholdCrossings = a.summary.crossings,
                    sampleRateHz = a.sampleRate
                )
            }
            value
        }
        val cellularSummary = cellularHandle.let { handle ->
            var value: RedactedDiagnosticReport.CellularSummary? = null
            handle.ifInitialized { vm ->
                val c = vm.uiState.value
                val serving = c.snapshot.cells.firstOrNull { it.registered }
                val decoded = serving?.let { RadioChannelDecoder.decode(it.technology, it.channelNumber, c.activeRegion?.ituRegion) }
                value = RedactedDiagnosticReport.CellularSummary(
                    observationCount = c.snapshot.cells.size,
                    servingTechnology = serving?.technology,
                    decodedBand = decoded?.let { DiagnosticsDisplay.decodedChannel(it, isRussian) },
                    regionName = c.activeRegion?.displayName(isRussian),
                    regionMcc = c.activeRegion?.mcc,
                    findingCodes = c.findings.map { it.code }
                )
            }
            value
        }
        val isoTimestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        return DiagnosticReportFormatter.formatMarkdown(
            RedactedDiagnosticReport(
                generatedAtIso = isoTimestamp,
                isRussian = isRussian,
                offlineBuild = BuildConfig.OFFLINE_ONLY,
                profileSummary = profileSummary,
                acousticSummary = acousticSummary,
                cellularSummary = cellularSummary,
                declaredPermissions = currentPrivacy.permissions
                    .filter { it.requested }
                    .map { RedactedDiagnosticReport.PermissionSummary(it.label, it.granted) },
                pinEnabled = lockStore.isEnabled,
                pinBoundJournal = pinBound,
                journalEntryCount = currentPrivacy.journalEvents.size
            )
        )
    }

    fun buildSpectrogramSnapshotMarkdown(isRussian: Boolean): String? {
        var result: String? = null
        acousticHandle.ifInitialized { vm ->
            val a = vm.uiState.value
            val rate = a.sampleRate ?: return@ifInitialized
            if (a.spectrum.isEmpty()) return@ifInitialized
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date())
            result = SpectrogramSnapshotFormatter.formatMarkdown(
                SpectrogramSnapshotData(
                    generatedAtIso = iso,
                    isRussian = isRussian,
                    sampleRateHz = rate,
                    fftWindow = a.fftWindow,
                    ultrasonicBand = a.ultrasonicBand,
                    dbfs = a.dbfs,
                    baselineDbfs = a.noiseFloor.baselineDbfs,
                    thresholdDbfs = a.thresholdDbfs.toInt(),
                    peakDbfs = a.summary.peakDbfs,
                    crossings = a.summary.crossings,
                    bandLabels = SpectrumAnalyzer.bandLabels(rate),
                    spectrumDbfs = a.spectrum,
                    peakHoldDbfs = a.peakHoldBands,
                    waterfallFrameCount = a.waterfallHistory.size,
                    sourceName = a.selectedSource?.name
                )
            )
        }
        return result
    }
    val spectrogramExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri == null || !unlocked) return@rememberLauncherForActivityResult
        val isRussian = UiText.isRussian(context)
        val ticket = lockSession.ticket()
        val md = buildSpectrogramSnapshotMarkdown(isRussian) ?: return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(md.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            if (unlocked && lockSession.accepts(ticket)) {
                acousticHandle.ifInitialized {
                    it.onSnapshotStatus(
                        if (saved) UiText.get(isRussian, "Снимок спектрограммы сохранён (без сырого PCM).", "Spectrogram snapshot saved (no raw PCM).")
                        else UiText.get(isRussian, "Не удалось сохранить снимок.", "Could not save snapshot.")
                    )
                }
            }
        }
    }

    val reportExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri == null || !unlocked) return@rememberLauncherForActivityResult
        val isRussian = UiText.isRussian(context)
        val ticket = lockSession.ticket()
        val markdown = buildRedactedReportMarkdown(isRussian)
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(markdown.toByteArray(Charsets.UTF_8))
                    } ?: error("Unavailable output stream")
                }.isSuccess
            }
            if (!unlocked || !lockSession.accepts(ticket)) return@launch
            exportStatus = if (saved) {
                recordEvent(
                    "REPORT",
                    UiText.get(context, "Экспортирован обезличенный диагностический отчёт", "Exported redacted diagnostic report")
                )
                UiText.get(context, "Обезличенный отчёт сохранён.", "Redacted report saved.")
            } else {
                UiText.get(context, "Не удалось сохранить отчёт.", "Could not save the report.")
            }
        }
    }

    // Android settings can change permissions without going through the launchers.
    DisposableEffect(activityLifecycle, context, privacy) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isActivityResumed = true
                    resumeEpoch += 1
                    if (marker.present) {
                        blocked = true
                        return@LifecycleEventObserver
                    }
                    val permissions = privacy.refreshPermissions()
                    micGranted = permissions.any { it.permission == Manifest.permission.RECORD_AUDIO && it.granted }
                    cellGranted = permissions.any { it.permission == Manifest.permission.ACCESS_FINE_LOCATION && it.granted }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isActivityResumed = false
                }
                else -> Unit
            }
        }
        activityLifecycle.addObserver(observer)
        onDispose { activityLifecycle.removeObserver(observer) }
    }
    LaunchedEffect(micGranted, cellGranted) {
        privacy.refreshPermissions()
        acousticHandle.ifInitialized { it.onPermissionGrantChanged(micGranted) }
        cellularHandle.ifInitialized { it.onPermissionGrantChanged(cellGranted) }
    }

    val darkTheme = when (themeMode) {
        SentinelThemeMode.DARK -> true
        SentinelThemeMode.LIGHT -> false
        SentinelThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val rootView = LocalView.current
    if (!rootView.isInEditMode) {
        SideEffect {
            val window = (rootView.context as? ComponentActivity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, rootView)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = sentinelColorScheme(colorPalette, darkTheme),
        shapes = sentinelShapes
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            val action = pinAction
            if (action != null) {
                PinActionForm(action, busy, message, onCancel = {
                    pinAction = null
                    message = ""
                }) { current, replacement, repeated ->
                    busy = true
                    message = ""
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            val result = withContext(Dispatchers.IO) {
                                when (action) {
                                    PinAction.Change -> lockStore.changePin(current, replacement, repeated)
                                    PinAction.Disable -> synchronized(EventLogger.LOCK) {
                                        val disableResult = if (baseLogger.requiresPin() || VaultKeyManager(context).hasWrappingMetadata()) {
                                            val verified = lockStore.verify(current.copyOf())
                                            if (verified != AppLockStore.VerifyResult.Success) {
                                                verified
                                            } else {
                                                runCatching {
                                                    baseLogger.unbindPinJournalToKeystore(current.copyOf())
                                                    lockStore.disablePin(current)
                                                }.getOrElse { AppLockStore.VerifyResult.StorageError }
                                            }
                                        } else {
                                            lockStore.disablePin(current)
                                        }
                                        if (disableResult == AppLockStore.VerifyResult.Success) {
                                            duressGuestStore.clearSecondaryPinsAfterPrimaryRemoved()
                                        }
                                        disableResult
                                    }
                                }
                            }
                            when (result) {
                                AppLockStore.VerifyResult.Success -> {
                                    pinAction = null
                                    if (action == PinAction.Disable) {
                                        lockSession.closePinJournal()
                                        duressPinConfigured = false
                                        guestPinConfigured = false
                                        unlocked = true
                                        val ticket = lockSession.ticket()
                                        privacy.loadJournal(
                                            unlocked = true,
                                            isRussian = UiText.isRussian(context),
                                            isSessionValid = { unlocked && lockSession.accepts(ticket) },
                                            snapshot = { withContext(Dispatchers.IO) { baseLogger.snapshot() } }
                                        )
                                    } else {
                                        message = UiText.get(context, "Введите новый PIN.", "Enter the new PIN.")
                                    }
                                }
                                is AppLockStore.VerifyResult.RateLimited -> message = UiText.get(context,
                                    "Подождите ${(result.retryAfterMs + 999) / 1000} с.",
                                    "Wait ${(result.retryAfterMs + 999) / 1000} s.")
                                AppLockStore.VerifyResult.Invalid -> message = UiText.get(context, "Неверный PIN-код.")
                                else -> message = UiText.get(context, "Не удалось изменить защиту.", "Could not update protection.")
                            }
                        } finally {
                            current.fill('\u0000')
                            replacement.fill('\u0000')
                            repeated.fill('\u0000')
                            busy = false
                        }
                    }
                }
            } else if (!unlocked) {
                UnlockScreen(
                    enrollJournal = enrollJournal,
                    pin = pin,
                    busy = busy,
                    message = message,
                    onPinChanged = { pin = it },
                    onSubmit = {
                        val submittedPin = pin.toCharArray()
                        val ticket = lockSession.ticket()
                        val consent = enrollJournal
                        pin = ""; busy = true
                        scope.launch {
                            var primaryVerifiedBySecondaryRouter = false
                            if (!consent && (duressGuestStore.isDuressConfigured || duressGuestStore.isGuestConfigured)) {
                                val route = withContext(Dispatchers.Default) {
                                    duressGuestStore.authenticate(submittedPin.copyOf())
                                }
                                if (!lockSession.accepts(ticket)) {
                                    submittedPin.fill('\u0000')
                                    busy = false
                                    return@launch
                                }
                                when (route) {
                                    AuthRoute.Duress -> {
                                        submittedPin.fill('\u0000')
                                        lockInterface()
                                        recoveryState = withContext(Dispatchers.IO) {
                                            duressCoordinator.executeDestruction(
                                                emergencyNotifier = emergencyNotifier,
                                                isRussian = UiText.isRussian(context),
                                                deviceWipeCoordinator = deviceWipeCoordinator
                                            )
                                            duressCoordinator.inspectStartupRecovery()
                                        }
                                        busy = false
                                        blocked = true
                                        return@launch
                                    }
                                    is AuthRoute.Guest -> {
                                        submittedPin.fill('\u0000')
                                        busy = false
                                        guestScope = route.scope
                                        unlocked = true
                                        message = ""
                                        return@launch
                                    }
                                    is AuthRoute.RateLimited -> {
                                        submittedPin.fill('\u0000')
                                        busy = false
                                        message = UiText.get(context, "Слишком много попыток. Подождите ${(route.retryAfterMs + 999) / 1000} сек.", "Too many attempts. Wait ${(route.retryAfterMs + 999) / 1000} sec.")
                                        return@launch
                                    }
                                    AuthRoute.Invalid -> {
                                        submittedPin.fill('\u0000')
                                        busy = false
                                        message = UiText.get(context, "Неверный PIN-код.")
                                        return@launch
                                    }
                                    AuthRoute.Unavailable -> {
                                        submittedPin.fill('\u0000')
                                        busy = false
                                        message = UiText.get(context, "Не удалось проверить PIN или открыть журнал. Не очищайте данные приложения.", "Could not verify the PIN or open the journal. Do not clear app data.")
                                        return@launch
                                    }
                                    AuthRoute.Primary -> {
                                        guestScope = null
                                        primaryVerifiedBySecondaryRouter = true
                                    }
                                }
                            }
                            val result = if (primaryVerifiedBySecondaryRouter) {
                                lockSession.openVerifiedPrimarySession(submittedPin, baseLogger)
                            } else {
                                lockSession.unlock(submittedPin, lockStore, baseLogger, enrollJournal = consent)
                            }
                            busy = false
                            if (!lockSession.accepts(ticket)) return@launch
                            when (result) {
                                AppLockStore.VerifyResult.Success -> { enrollJournal = false; guestScope = null; unlocked = true; message = "" }
                                is AppLockStore.VerifyResult.RateLimited -> message = UiText.get(context, "Слишком много попыток. Подождите ${(result.retryAfterMs + 999) / 1000} сек.", "Too many attempts. Wait ${(result.retryAfterMs + 999) / 1000} sec.")
                                AppLockStore.VerifyResult.Invalid -> message = UiText.get(context, "Неверный PIN-код.")
                                else -> {
                                    enrollJournal = false
                                    message = UiText.get(context,
                                        "Не удалось проверить PIN или открыть журнал. Не очищайте данные приложения.",
                                        "Could not verify the PIN or open the journal. Do not clear app data.")
                                }
                            }
                        }
                    },
                    onCancelEnroll = { enrollJournal = false; pin = ""; message = "" }
                )
            } else if (setupMode) {
                BackHandler(enabled = !busy) {
                    setupMode = false
                    pin = ""
                    confirmation = ""
                    message = ""
                }
                PinSetupScreen(
                    pin = pin,
                    confirmation = confirmation,
                    busy = busy,
                    message = message,
                    onPinChanged = { pin = it },
                    onConfirmationChanged = { confirmation = it },
                    onSubmit = {
                        if (pin.length < AppLockStore.MIN_PIN_LENGTH || pin != confirmation) {
                            message = UiText.get(context, "Нужно минимум 6 цифр; оба PIN должны совпадать.")
                        } else {
                            val submittedPin = pin.toCharArray()
                            pin = ""; confirmation = ""; busy = true
                            scope.launch {
                                val configured = withContext(Dispatchers.Default) { lockStore.configure(submittedPin) }
                                message = if (configured) "" else UiText.get(context, "Не удалось включить PIN-защиту.")
                                busy = false
                                if (configured) setupMode = false
                            }
                        }
                    },
                    onCancel = { setupMode = false; pin = ""; confirmation = ""; message = "" }
                )
            } else if (guestScope != null) {
                val activeGuest = guestScope!!
                val guestProfile = profileHandle.get()
                val guestProfileState by guestProfile.uiState.collectAsStateWithLifecycle()
                Column(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatusCard(
                        title = UiText.get(context, "Гостевой режим Sentinel", "Sentinel Guest View"),
                        status = UiText.get(context, "Ограниченный просмотр разрешённых данных", "Restricted view over allowlisted data"),
                        detail = UiText.get(
                            context,
                            "Доступ к зашифрованному журналу, API-ключам, базе БС и экспорту отключён. Дубликат хранилища не создаётся.",
                            "Encrypted journal, API keys, cell databases and exports are unavailable. No duplicate vault is created."
                        )
                    )
                    if (activeGuest.isSectionAllowed("profile")) {
                        ProfileScreen(guestProfileState, detailedView = false, onRefresh = guestProfile::refresh)
                    }
                    Button(
                        onClick = {
                            guestScope = null
                            lockNow()
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Выйти из гостевого режима", "Exit guest view"))
                    }
                }
            } else {
                // Older Android versions may focus the first EditText and scroll to it on launch.
                // Guard focus requests so returning from PIN screens on non-Overview tabs never crashes.
                val headingFocus = remember { FocusRequester() }
                LaunchedEffect(activeTab) {
                    if (activeTab == SentinelTab.OVERVIEW) {
                        runCatching { headingFocus.requestFocus() }
                    }
                }
                var startupPromptHandled by rememberSaveable { mutableStateOf(false) }
                var showStartupPermDialog by remember { mutableStateOf(false) }
                val missingStartupPerms = remember(micGranted, cellGranted, context) {
                    buildList {
                        if (!micGranted) add(UiText.get(context, "Микрофон (спектр, УЗ, триггер)", "Microphone (spectrum, US, trigger)"))
                        if (!cellGranted) add(UiText.get(context, "Точная геолокация (соты и карта)", "Precise location (cells & map)"))
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            add(UiText.get(context, "Уведомления (фоновые предупреждения)", "Notifications (background alerts)"))
                        }
                    }
                }
                LaunchedEffect(unlocked, monitorConfig.startupPermissions, missingStartupPerms.size) {
                    val sp = monitorConfig.startupPermissions
                    if (unlocked && !startupPromptHandled && sp.shouldPromptNow && missingStartupPerms.isNotEmpty()) {
                        val delayMs = sp.resolveDelayMs()
                        if (delayMs > 0L) {
                            kotlinx.coroutines.delay(delayMs)
                        }
                        if (unlocked && !startupPromptHandled && monitorConfig.startupPermissions.shouldPromptNow) {
                            startupPromptHandled = true
                            showStartupPermDialog = true
                        }
                    }
                }
                val isRussianNow = UiText.isRussian(context)
                val pinBoundJournal = lockSession.logger(baseLogger) !== baseLogger
                val scrollState = rememberScrollState()
                val sectionOffsets = remember { mutableStateMapOf<String, Int>() }

                fun navigateTo(tab: SentinelTab, section: String? = null) {
                    var resolvedTab = tab
                    if (section != null && section in CardOrderConfig.CROSS_TAB_MOVABLE_IDS && tab != SentinelTab.SETTINGS) {
                        val requestedReorderTab = when (tab) {
                            SentinelTab.OVERVIEW -> ReorderableTab.OVERVIEW
                            SentinelTab.AUDIO -> ReorderableTab.AUDIO
                            SentinelTab.NETWORK -> ReorderableTab.NETWORK
                            else -> null
                        }
                        val presentOnRequestedTab = requestedReorderTab != null && section in cardOrder.forTab(requestedReorderTab)
                        if (!presentOnRequestedTab) {
                            val hostTab = CardOrderConfig.CROSS_TAB_POOL.firstOrNull { section in cardOrder.forTab(it) }
                            if (hostTab != null) {
                                resolvedTab = when (hostTab) {
                                    ReorderableTab.OVERVIEW -> SentinelTab.OVERVIEW
                                    ReorderableTab.AUDIO -> SentinelTab.AUDIO
                                    ReorderableTab.NETWORK -> SentinelTab.NETWORK
                                    ReorderableTab.SETTINGS -> tab
                                }
                            }
                        }
                    }
                    if (section != null) {
                        val targetReorderTab = when (resolvedTab) {
                            SentinelTab.OVERVIEW -> ReorderableTab.OVERVIEW
                            SentinelTab.AUDIO -> ReorderableTab.AUDIO
                            SentinelTab.NETWORK -> ReorderableTab.NETWORK
                            SentinelTab.SETTINGS -> ReorderableTab.SETTINGS
                            SentinelTab.JOURNAL -> null
                        }
                        if (targetReorderTab != null && cardOrder.isCollapsed(targetReorderTab, section)) {
                            val expanded = cardOrder.setCollapsed(targetReorderTab, section, collapsed = false)
                            cardOrder = expanded
                            cardOrderStore.save(expanded)
                        }
                    }
                    var categoryChanged = false
                    if (resolvedTab == SentinelTab.SETTINGS) {
                        if (section != null) {
                            val targetCat = SettingsCategory.forCardId(section)
                            if (targetCat != null && targetCat != selectedSettingsCategory) {
                                selectedSettingsCategory = targetCat
                                categoryChanged = true
                            }
                        } else if (selectedSettingsCategory != null) {
                            selectedSettingsCategory = null
                            categoryChanged = true
                        }
                    }
                    if (activeTab != resolvedTab || categoryChanged) {
                        sectionOffsets.clear()
                        activeTab = resolvedTab
                        pendingSection = section
                        if (section == null) {
                            scope.launch { scrollState.scrollTo(0) }
                        }
                    } else if (section != null) {
                        sectionOffsets[section]?.let { target ->
                            scope.launch { scrollState.animateScrollTo(target) }
                        } ?: run { pendingSection = section }
                    } else {
                        scope.launch { scrollState.animateScrollTo(0) }
                    }
                }

                LaunchedEffect(activeTab) {
                    if (pendingSection == null) {
                        scrollState.scrollTo(0)
                    }
                }
                LaunchedEffect(selectedSettingsCategory) {
                    if (activeTab == SentinelTab.SETTINGS && pendingSection == null) {
                        scrollState.scrollTo(0)
                    }
                }
                BackHandler(
                    enabled = (activeTab == SentinelTab.SETTINGS && useCategorizedSettings && selectedSettingsCategory != null) ||
                        activeTab != SentinelTab.OVERVIEW
                ) {
                    when {
                        activeTab == SentinelTab.SETTINGS && useCategorizedSettings && selectedSettingsCategory != null -> {
                            selectedSettingsCategory = null
                            pendingSection = null
                            scope.launch { scrollState.scrollTo(0) }
                        }
                        activeTab != SentinelTab.OVERVIEW -> {
                            selectedSettingsCategory = null
                            pendingSection = null
                            sectionOffsets.clear()
                            activeTab = SentinelTab.OVERVIEW
                        }
                    }
                }
                LaunchedEffect(activeTab, pendingSection) {
                    val targetKey = pendingSection ?: return@LaunchedEffect
                    // Wait for target section offset to settle so sibling layout passes never cancel the jump
                    var lastOffset = -1
                    var stableTicks = 0
                    for (attempt in 0 until 20) {
                        val current = sectionOffsets[targetKey]
                        if (current != null && scrollState.maxValue > 0) {
                            if (current == lastOffset) {
                                stableTicks += 1
                                if (stableTicks >= 2) break
                            } else {
                                lastOffset = current
                                stableTicks = 0
                            }
                        }
                        kotlinx.coroutines.delay(45L)
                    }
                    sectionOffsets[targetKey]?.let { settled ->
                        scrollState.scrollTo(settled.coerceAtLeast(0))
                        kotlinx.coroutines.delay(60L)
                        sectionOffsets[targetKey]?.let { refined ->
                            if (kotlin.math.abs(refined - settled) > 8) {
                                scrollState.scrollTo(refined.coerceAtLeast(0))
                            }
                        }
                        pendingSection = null
                    }
                }

                // Resolve active diagnostic ViewModels lazily only when their module is enabled.
                val profileState = if (moduleConfig.profileEnabled) {
                    val vm = profileHandle.get()
                    val st by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(vm, micGranted, cellGranted) { vm.onPermissionsChanged(micGranted, cellGranted) }
                    st
                } else null

                val acousticState = if (moduleConfig.acousticEnabled) {
                    val vm = acousticHandle.get()
                    val st by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(vm, micGranted) { vm.onPermissionGrantChanged(micGranted) }
                    LaunchedEffect(
                        vm,
                        unlocked,
                        isActivityResumed,
                        activeTab,
                        monitorServiceState.isRunning
                    ) {
                        val isRu = UiText.isRussian(context)
                        if (!monitorServiceState.isRunning) {
                            vm.observeMonitorStream(
                                isRunning = false,
                                sample = null,
                                monitorHistory = monitorServiceState.spectrumHistory,
                                isRussian = isRu,
                                latestWaterfallMode = monitorServiceState.latestWaterfallMode,
                                suppressedBySelfAudio = monitorServiceState.activeSelfAudioFilterReason != null,
                                maskingInterventionsCount = monitorServiceState.maskingInterventionsCount
                            )
                            return@LaunchedEffect
                        }
                        if (!unlocked || !isActivityResumed || (activeTab != SentinelTab.OVERVIEW && activeTab != SentinelTab.AUDIO)) {
                            return@LaunchedEffect
                        }
                        val minFrameGapMs = if (activeTab == SentinelTab.AUDIO) 110L else 220L
                        var lastEmitMs = 0L
                        SentinelMonitorService.latestSampleFlow.collect { sample ->
                            val nowElapsed = android.os.SystemClock.elapsedRealtime()
                            if (sample != null && (nowElapsed - lastEmitMs) < minFrameGapMs) {
                                return@collect
                            }
                            lastEmitMs = nowElapsed
                            val monSnap = SentinelMonitorService.state.value
                            vm.observeMonitorStream(
                                isRunning = monSnap.isRunning,
                                sample = sample,
                                monitorHistory = monSnap.spectrumHistory,
                                isRussian = isRu,
                                latestWaterfallMode = monSnap.latestWaterfallMode,
                                suppressedBySelfAudio = monSnap.activeSelfAudioFilterReason != null,
                                maskingInterventionsCount = monSnap.maskingInterventionsCount
                            )
                        }
                    }
                    LaunchedEffect(
                        unlocked,
                        setupMode,
                        micGranted,
                        isActivityResumed,
                        resumeEpoch,
                        monitorConfig.backgroundMonitoringEnabled,
                        monitorConfig.autoStartSpectrumOnMicGrant,
                        userPausedAudioInSession,
                        monitorServiceState.stoppedByUser
                    ) {
                        if (!unlocked || setupMode || !micGranted || !isActivityResumed ||
                            userPausedAudioInSession || monitorServiceState.stoppedByUser
                        ) {
                            return@LaunchedEffect
                        }
                        // Wait until window is fully resumed so Android 14/15 accepts FOREGROUND_SERVICE_TYPE_MICROPHONE
                        kotlinx.coroutines.delay(200L)
                        if (!isActivityResumed || userPausedAudioInSession || monitorServiceState.stoppedByUser) {
                            return@LaunchedEffect
                        }
                        if (monitorConfig.backgroundMonitoringEnabled) {
                            if (!SentinelMonitorService.state.value.isRunning) {
                                vm.stopIfRunning(UiText.isRussian(context))
                                maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                                runCatching { SentinelMonitorService.start(context) }
                                kotlinx.coroutines.delay(1_000L)
                                if (!SentinelMonitorService.state.value.isRunning &&
                                    monitorConfig.autoStartSpectrumOnMicGrant &&
                                    isActivityResumed &&
                                    !userPausedAudioInSession &&
                                    !vm.uiState.value.isCapturing
                                ) {
                                    vm.toggleCapture(
                                        unlocked = unlocked,
                                        setupMode = setupMode,
                                        isRussian = UiText.isRussian(context),
                                        onEvent = EventSink(::recordEvent)
                                    )
                                }
                            }
                        } else if (monitorConfig.autoStartSpectrumOnMicGrant) {
                            if (!vm.uiState.value.isCapturing && !SentinelMonitorService.state.value.isRunning) {
                                maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                                vm.toggleCapture(
                                    unlocked = unlocked,
                                    setupMode = setupMode,
                                    isRussian = UiText.isRussian(context),
                                    onEvent = EventSink(::recordEvent)
                                )
                            }
                        }
                    }
                    st
                } else null

                LaunchedEffect(unlocked, monitorServiceState.pendingJournalEntries) {
                    if (!unlocked) return@LaunchedEffect
                    val isRu = UiText.isRussian(context)
                    val fresh = monitorServiceState.pendingJournalEntries.filter { it.timestampMs > lastPersistedSpectrumTs }
                    for (entry in fresh) {
                        lastPersistedSpectrumTs = maxOf(lastPersistedSpectrumTs, entry.timestampMs)
                        recordEvent("SPECTRUM", entry.toJournalMessage(isRu))
                    }
                }
                LaunchedEffect(unlocked, monitorServiceState.pendingCameraEvents) {
                    if (!unlocked) return@LaunchedEffect
                    val fresh = monitorServiceState.pendingCameraEvents.filter { it.first > lastPersistedCameraTs }
                    for ((ts, msg) in fresh) {
                        lastPersistedCameraTs = maxOf(lastPersistedCameraTs, ts)
                        recordEvent("CAMERA", msg)
                    }
                }
                LaunchedEffect(unlocked, monitorServiceState.pendingCellEvents) {
                    if (!unlocked) return@LaunchedEffect
                    val fresh = monitorServiceState.pendingCellEvents.filter { it.first > lastPersistedCellTs }
                    for ((ts, msg) in fresh) {
                        lastPersistedCellTs = maxOf(lastPersistedCellTs, ts)
                        recordEvent("CELL", msg)
                    }
                }
                LaunchedEffect(unlocked, monitorServiceState.pendingTriggerEvents) {
                    if (!unlocked) return@LaunchedEffect
                    val fresh = monitorServiceState.pendingTriggerEvents.filter { it.first > lastPersistedTriggerTs }
                    for ((ts, category, msg) in fresh) {
                        lastPersistedTriggerTs = maxOf(lastPersistedTriggerTs, ts)
                        recordEvent(category, msg)
                    }
                }
                LaunchedEffect(unlocked, deferredModulesReady) {
                    if (unlocked && deferredModulesReady) {
                        asyncApiKeyStore.refreshFromDisk()
                        cellularHandle.ifInitialized { it.reloadSavedApiKeys() }
                        mapHandle.ifInitialized { it.reloadSavedApiKey() }
                    }
                }
                LaunchedEffect(unlocked, deferredModulesReady, moduleConfig.appAuditEnabled, includeSystemAppsInAudit, auditRefreshNonce) {
                    if (!unlocked || !deferredModulesReady) return@LaunchedEffect
                    if (!moduleConfig.appAuditEnabled) {
                        appAuditReport = AppPermissionAuditReport()
                        return@LaunchedEffect
                    }
                    val isRu = UiText.isRussian(context)
                    appAuditReport = withContext(Dispatchers.IO) {
                        AppPermissionAuditInspector.inspect(
                            context = context,
                            includeSystemApps = includeSystemAppsInAudit,
                            isRussian = isRu
                        )
                    }
                    trustedAppCount = AppPermissionAuditInspector.loadTrusted(context).size
                }

                val cellularState = if (moduleConfig.cellularEnabled && (deferredModulesReady || activeTab == SentinelTab.NETWORK || activeTab == SentinelTab.SETTINGS)) {
                    val vm = cellularHandle.get()
                    val st by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(vm, cellGranted) { vm.onPermissionGrantChanged(cellGranted) }
                    // Eagle-Security-style configurable foreground auto-scan of nearby BS (periodic + on handover)
                    LaunchedEffect(
                        vm,
                        unlocked,
                        deferredModulesReady,
                        cellGranted,
                        st.autoVerifyConfig.autoScanNearbyCells,
                        st.autoVerifyConfig.safeAutoScanIntervalSeconds
                    ) {
                        if (!unlocked || !deferredModulesReady || !cellGranted || !st.autoVerifyConfig.autoScanNearbyCells) {
                            return@LaunchedEffect
                        }
                        val intervalMs = (st.autoVerifyConfig.safeAutoScanIntervalSeconds * 1_000L)
                            .coerceIn(10_000L, 300_000L)
                        while (true) {
                            if (!vm.uiState.value.isReadingCells && !vm.uiState.value.isBatchVerifyingCells) {
                                vm.refreshCells(
                                    unlocked = true,
                                    isRussian = UiText.isRussian(context),
                                    regionPreference = moduleConfig.regionPreference,
                                    onEvent = EventSink(::recordEvent)
                                )
                            }
                            kotlinx.coroutines.delay(intervalMs)
                        }
                    }
                    LaunchedEffect(
                        vm,
                        unlocked,
                        cellGranted,
                        monitorServiceState.lastBgCellHandoverEpochMs,
                        st.autoVerifyConfig.autoScanNearbyCells,
                        st.autoVerifyConfig.autoScanOnHandover
                    ) {
                        if (!unlocked || !cellGranted || monitorServiceState.lastBgCellHandoverEpochMs <= 0L) {
                            return@LaunchedEffect
                        }
                        if (st.autoVerifyConfig.autoScanNearbyCells && st.autoVerifyConfig.autoScanOnHandover &&
                            !vm.uiState.value.isReadingCells && !vm.uiState.value.isBatchVerifyingCells
                        ) {
                            vm.refreshCells(
                                unlocked = true,
                                isRussian = UiText.isRussian(context),
                                regionPreference = moduleConfig.regionPreference,
                                onEvent = EventSink(::recordEvent)
                            )
                        }
                    }
                    LaunchedEffect(vm, unlocked, monitorServiceState.lastBgCellSyncEpochMs) {
                        if (unlocked && monitorServiceState.lastBgCellSyncEpochMs > 0L) {
                            vm.refreshCachedTowerCount()
                        }
                    }
                    st
                } else null

                val hygieneState = if (moduleConfig.hygieneEnabled && (deferredModulesReady || activeTab == SentinelTab.SETTINGS)) {
                    val vm = hygieneHandle.get()
                    val st by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(vm, unlocked) {
                        if (unlocked && st.snapshot == null && !st.isRefreshing) vm.refresh()
                    }
                    st
                } else null

                val radioState = if (moduleConfig.radioPerimeterEnabled && (deferredModulesReady || activeTab == SentinelTab.NETWORK)) {
                    val vm = radioHandle.get()
                    val st by vm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(vm, unlocked) {
                        if (unlocked && st.snapshot == null && !st.isRefreshing) vm.refresh()
                    }
                    st
                } else null

                val maskingState = if (moduleConfig.audioMaskingEnabled && (deferredModulesReady || activeTab == SentinelTab.AUDIO)) {
                    maskingHandle.get().uiState.collectAsStateWithLifecycle().value
                } else null

                val wirelessState = if (moduleConfig.wirelessAuditEnabled && (deferredModulesReady || activeTab == SentinelTab.NETWORK)) {
                    wirelessHandle.get().uiState.collectAsStateWithLifecycle().value
                } else null

                val mapState = if (moduleConfig.mapLayerEnabled) {
                    val mapVm = mapHandle.get()
                    val st by mapVm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(
                        unlocked,
                        deferredModulesReady,
                        monitorServiceState.lastBgCellSyncEpochMs,
                        cellularState?.blacklistedCells?.size
                    ) {
                        if (unlocked && deferredModulesReady) {
                            mapVm.loadCachedTowersFromRoom(
                                unlocked = true,
                                isRussian = UiText.isRussian(context),
                                silent = true
                            )
                        }
                    }
                    LaunchedEffect(
                        cellularState?.hybridResult,
                        cellularState?.snapshot?.result,
                        cellularState?.snapshot?.cells,
                        cellularState?.findings,
                        cellularState?.cellCheckStatuses,
                        cellularState?.blacklistedCells
                    ) {
                        val cState = cellularState ?: return@LaunchedEffect
                        val hasDangerFinding = cState.findings.any {
                            it.severity == CellularRiskAnalyzer.Severity.MODERATE || it.code == "LEGACY_2G"
                        }
                        val blKeys = cState.blacklistedCells.mapTo(HashSet()) { it.key }
                        val plottedNormKeys = HashSet<String>()
                        fun normCellPinKey(mcc: String, mnc: String, lac: Long, cid: Long): String {
                            val nMcc = mcc.toIntOrNull()?.toString() ?: mcc.trim()
                            val nMnc = mnc.toIntOrNull()?.toString() ?: mnc.trim()
                            return "${nMcc}_${nMnc}_${lac}_${cid}"
                        }
                        // 1. Plot ALL checked cells from the current scan (serving + neighbors)
                        for ((key, check) in cState.cellCheckStatuses) {
                            val lat = check.latitude
                            val lon = check.longitude
                            if (lat != null && lon != null) {
                                val normKey = normCellPinKey(key.mcc, key.mnc, key.areaCode, key.cellId)
                                plottedNormKeys += normKey
                                val is2g = key.technology.equals("GSM", ignoreCase = true)
                                val isBl = key in blKeys || check.state == dev.sentinel.android.cell.CellTowerCheckState.DOWNGRADE_2G
                                val isNotFound = check.state == dev.sentinel.android.cell.CellTowerCheckState.NOT_FOUND
                                val suffix = when {
                                    isBl -> " [ЧС]"
                                    isNotFound -> " [?]"
                                    else -> ""
                                }
                                val srcTag = if ((isBl || isNotFound) && !check.providerLabel.isNullOrBlank()) {
                                    " · ~${check.providerLabel}"
                                } else ""
                                mapVm.attachCellObservationPin(
                                    latitude = lat,
                                    longitude = lon,
                                    accuracyMeters = check.accuracyMeters,
                                    label = "${key.technology} ${key.mcc}/${key.mnc} CID=${key.cellId}$suffix$srcTag",
                                    risk = if (isBl || is2g || isNotFound) MapTowerRisk.SUSPICIOUS_DANGEROUS else MapTowerRisk.SAFE_VERIFIED,
                                    pinId = "room_$normKey"
                                )
                            }
                        }
                        // 2. Plot ALL remembered blacklisted / fake BS with sighting coordinates (GPS or GPS-free)
                        for (entry in cState.blacklistedCells) {
                            val lat = entry.latitude ?: continue
                            val lon = entry.longitude ?: continue
                            val k = entry.key
                            val normKey = normCellPinKey(k.mcc, k.mnc, k.areaCode, k.cellId)
                            if (normKey in plottedNormKeys) continue
                            val srcTag = entry.locationSource?.let { " · ~$it" } ?: ""
                            mapVm.attachCellObservationPin(
                                latitude = lat,
                                longitude = lon,
                                accuracyMeters = entry.accuracyMeters,
                                label = "${k.technology} ${k.mcc}/${k.mnc} CID=${k.cellId} [ЧС]$srcTag",
                                risk = MapTowerRisk.SUSPICIOUS_DANGEROUS,
                                pinId = "bl_$normKey"
                            )
                        }
                        // 3. Plot single serving hybrid / OpenCellID results if not already covered
                        when (val hr = cState.hybridResult) {
                            is dev.sentinel.android.cell.CellVerificationResult.Verified -> {
                                val is2g = hr.tower.radioType == dev.sentinel.android.cell.CellRadioType.GSM
                                mapVm.attachCellObservationPin(
                                    latitude = hr.latitude,
                                    longitude = hr.longitude,
                                    accuracyMeters = hr.accuracyMeters,
                                    label = "${hr.tower.radioType} ${hr.tower.mcc}/${hr.tower.mnc} CID=${hr.tower.cid}",
                                    risk = if (hasDangerFinding || is2g) MapTowerRisk.SUSPICIOUS_DANGEROUS else MapTowerRisk.SAFE_VERIFIED,
                                    pinId = "room_${hr.tower.mcc}_${hr.tower.mnc}_${hr.tower.lac}_${hr.tower.cid}"
                                )
                            }
                            else -> Unit
                        }
                        val ocid = cState.snapshot.result
                        if (ocid?.latitude != null && ocid.longitude != null) {
                            val srv = cState.snapshot.serving
                            val is2g = srv?.technology.equals("GSM", ignoreCase = true)
                            mapVm.attachCellObservationPin(
                                latitude = ocid.latitude,
                                longitude = ocid.longitude,
                                accuracyMeters = ocid.rangeMeters,
                                label = "OpenCellID ${srv?.technology ?: ""} CID=${srv?.cellId ?: "?"}".trim(),
                                risk = if (hasDangerFinding || is2g) MapTowerRisk.SUSPICIOUS_DANGEROUS else MapTowerRisk.SAFE_VERIFIED,
                                pinId = "ocid_${srv?.mcc}_${srv?.mnc}_${srv?.areaCode}_${srv?.cellId}"
                            )
                        } else if (ocid?.notFoundInDatabase == true) {
                            val fix = st.currentLocationPin
                            val srv = cState.snapshot.serving
                            if (fix != null) {
                                mapVm.attachCellObservationPin(
                                    latitude = fix.latitude,
                                    longitude = fix.longitude,
                                    accuracyMeters = fix.accuracyMeters,
                                    label = UiText.get(
                                        context,
                                        "Сомнительная БС (нет в OpenCellID) · ${srv?.technology ?: ""} CID=${srv?.cellId ?: "?"}",
                                        "Suspicious BS (missing in OpenCellID) · ${srv?.technology ?: ""} CID=${srv?.cellId ?: "?"}"
                                    ).trim(),
                                    risk = MapTowerRisk.SUSPICIOUS_DANGEROUS,
                                    pinId = "ocid_missing_${srv?.mcc}_${srv?.mnc}_${srv?.areaCode}_${srv?.cellId}"
                                )
                            }
                        }
                        // 4. Smart distance-gated area preload (~1.7 km OpenCellID) when moving to a new cell area
                        val verifiedServingCoords = cState.snapshot.serving?.let { srv ->
                            val k = if (!srv.mcc.isNullOrBlank() && !srv.mnc.isNullOrBlank() && srv.areaCode != null && srv.cellId != null) {
                                dev.sentinel.android.cell.CellTowerKey(srv.technology, srv.mcc, srv.mnc, srv.areaCode, srv.cellId)
                            } else null
                            val check = k?.let { cState.cellCheckStatuses[it] }
                            val cLat = check?.latitude
                            val cLon = check?.longitude
                            val oLat = ocid?.latitude
                            val oLon = ocid?.longitude
                            when {
                                cLat != null && cLon != null -> cLat to cLon
                                cState.hybridResult is dev.sentinel.android.cell.CellVerificationResult.Verified ->
                                    cState.hybridResult.latitude to cState.hybridResult.longitude
                                oLat != null && oLon != null -> oLat to oLon
                                else -> null
                            }
                        }
                        if (verifiedServingCoords != null && moduleConfig.cellularEnabled && unlocked) {
                            cellularHandle.get().maybeAutoLoadNearbyAreaTowers(
                                unlocked = true,
                                isRussian = UiText.isRussian(context),
                                centerLat = verifiedServingCoords.first,
                                centerLon = verifiedServingCoords.second,
                                onEvent = EventSink(::recordEvent),
                                onTowersLoaded = {
                                    mapVm.loadCachedTowersFromRoom(
                                        unlocked = true,
                                        isRussian = UiText.isRussian(context),
                                        silent = true
                                    )
                                }
                            )
                        }
                        // 5. Project live PCI-only neighbor cells (modem neighbors without global CID/TAC)
                        //    onto an estimated radar ring around the serving/anchor tower (zero GPS required).
                        val pciOnlyNeighbors = cState.snapshot.cells
                            .filter { !it.registered && (it.cellId == null || it.areaCode == null) }
                            .map {
                                CellNeighborRadar.NeighborSignalSample(
                                    technology = it.technology,
                                    physicalCellId = it.physicalCellId,
                                    channelNumber = it.channelNumber,
                                    signalDbm = it.signalDbm
                                )
                            }
                        if (pciOnlyNeighbors.isEmpty()) {
                            mapVm.replaceEstimatedNeighborPins(emptyList())
                        } else {
                            val fallbackAnchor = verifiedServingCoords
                                ?: mapVm.uiState.value.pins.lastOrNull { !it.isEstimatedNeighbor }?.let { it.latitude to it.longitude }
                                ?: mapVm.uiState.value.currentLocationPin?.let { it.latitude to it.longitude }
                            if (fallbackAnchor != null) {
                                val estimated = CellNeighborRadar.buildEstimatedPins(
                                    anchorLat = fallbackAnchor.first,
                                    anchorLon = fallbackAnchor.second,
                                    neighbors = pciOnlyNeighbors,
                                    timestampMs = System.currentTimeMillis(),
                                    isRussian = UiText.isRussian(context)
                                )
                                mapVm.replaceEstimatedNeighborPins(estimated)
                            }
                        }
                    }
                    st
                } else null

                val netState = if (moduleConfig.networkMetadataEnabled) {
                    val netVm = networkHandle.get()
                    val st by netVm.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(netVm, unlocked) {
                        if (unlocked && st.snapshot == null) netVm.refreshLink()
                    }
                    st
                } else null

                val privacyState by privacy.uiState.collectAsStateWithLifecycle()
                val canDisablePin = remember(lockStore, lockStore.isEnabled, pinBoundJournal, marker.present) {
                    lockStore.isEnabled && !marker.present
                }

                val toggleDetail: () -> Unit = {
                    detailedView = !detailedView
                    appearancePrefs.edit().putBoolean("detailed_view", detailedView).apply()
                }
                val setDetailed: (Boolean) -> Unit = { value ->
                    detailedView = value
                    appearancePrefs.edit().putBoolean("detailed_view", value).apply()
                }
                val selectThemeMode: (SentinelThemeMode) -> Unit = { mode ->
                    themeMode = mode
                    appearancePrefs.edit().putString("theme_mode", mode.prefValue).apply()
                }
                val selectPalette: (SentinelPalette) -> Unit = { chosen ->
                    colorPalette = chosen
                    appearancePrefs.edit().putString("palette_mode", chosen.prefValue).apply()
                }
                val selectOverviewHeaderStyle: (OverviewHeaderStyle) -> Unit = { style ->
                    overviewHeaderStyle = style
                    appearancePrefs.edit().putString("overview_header_style", style.prefValue).apply()
                }
                val triggerAcousticPrimary: () -> Unit = {
                    if (moduleConfig.acousticEnabled) {
                        val acoustic = acousticHandle.get()
                        val st = acoustic.uiState.value
                        if (!st.isCapturing && !monitorServiceState.isRunning && !micGranted) {
                            userPausedAudioInSession = false
                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (monitorServiceState.isRunning) {
                            userPausedAudioInSession = true
                            SentinelMonitorService.stop(context)
                            recordEvent(
                                "AUDIO",
                                UiText.get(context, "Фоновый спектр остановлен пользователем", "Background spectrum stopped by user")
                            )
                        } else if (st.isCapturing) {
                            userPausedAudioInSession = true
                            acoustic.toggleCapture(
                                unlocked = unlocked,
                                setupMode = setupMode,
                                isRussian = UiText.isRussian(context),
                                onEvent = EventSink(::recordEvent)
                            )
                        } else {
                            userPausedAudioInSession = false
                            maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                            if (monitorConfig.backgroundMonitoringEnabled) {
                                SentinelMonitorService.start(context)
                            } else {
                                acoustic.toggleCapture(
                                    unlocked = unlocked,
                                    setupMode = setupMode,
                                    isRussian = UiText.isRussian(context),
                                    onEvent = EventSink(::recordEvent)
                                )
                            }
                        }
                    }
                }
                val triggerMapFix: () -> Unit = {
                    if (moduleConfig.mapLayerEnabled) {
                        if (!cellGranted) {
                            cellPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                        } else {
                            mapHandle.get().requestSingleLocationFix(
                                unlocked = unlocked,
                                isRussian = UiText.isRussian(context),
                                onEvent = EventSink(::recordEvent)
                            )
                        }
                    }
                }

                Scaffold(
                    topBar = {
                        if (lockStore.isEnabled || playbackState.isPlaying) {
                            Surface(color = MaterialTheme.colorScheme.surface) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (lockStore.isEnabled) {
                                        Button(
                                            onClick = { lockNow() },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        ) {
                                            Text(UiText.get(context, "Экстренная блокировка", "Emergency lock"))
                                        }
                                    }
                                    if (playbackState.isPlaying) {
                                        Button(
                                            onClick = { TriggerActionExecutor.stopActivePlayback() },
                                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ),
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        ) {
                                            val suffix = if (playbackState.isInfinite) " (∞)" else ""
                                            val lbl = playbackState.label?.let { " · $it" } ?: ""
                                            Text(
                                                UiText.get(context, "Остановить проигрывание$suffix$lbl", "Stop playback$suffix$lbl"),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    bottomBar = {
                        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                        if (!imeVisible) {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                                val tabs = listOf(
                                    SentinelTab.OVERVIEW to UiText.get(context, "Обзор", "Home"),
                                    SentinelTab.AUDIO to UiText.get(context, "Звук", "Audio"),
                                    SentinelTab.NETWORK to UiText.get(context, "Сеть", "Network"),
                                    SentinelTab.JOURNAL to UiText.get(context, "Журнал", "Journal"),
                                    SentinelTab.SETTINGS to UiText.get(context, "Настройки", "Settings")
                                )
                                for ((tab, label) in tabs) {
                                    NavigationBarItem(
                                        selected = activeTab == tab,
                                        onClick = { navigateTo(tab) },
                                        icon = { SentinelTabIcon(tab = tab, selected = activeTab == tab) },
                                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    val requestAllAppPermissions: () -> Unit = {
                        val perms = buildList {
                            add(Manifest.permission.RECORD_AUDIO)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        allPermissionsLauncher.launch(perms)
                    }
                    val toggleBackgroundMonitor: () -> Unit = {
                        if (monitorServiceState.isRunning) {
                            pendingStartMonitor = false
                            userPausedAudioInSession = true
                            SentinelMonitorService.stop(context)
                        } else if (!micGranted) {
                            userPausedAudioInSession = false
                            pendingStartMonitor = true
                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            userPausedAudioInSession = false
                            acousticHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                            maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                pendingStartMonitor = true
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                pendingStartMonitor = false
                                SentinelMonitorService.start(context)
                            }
                        }
                    }
                    val runReactionTest: (SurveillanceReactionConfig) -> Unit = { reaction ->
                        if (playbackState.isPlaying) {
                            TriggerActionExecutor.stopActivePlayback()
                        } else {
                            val durMs = reaction.resolveDurationMs()
                            val label = reaction.action.label(UiText.isRussian(context))
                            when (reaction.action) {
                                SurveillanceReactionAction.NOTIFY_ONLY -> Unit
                                SurveillanceReactionAction.OPEN_AIRPLANE_MODE -> {
                                    TriggerActionExecutor.openAirplaneModeSettings(context)
                                }
                                SurveillanceReactionAction.MASKING_PINK_NOISE -> {
                                    TriggerActionExecutor.launchManagedPlayback(isInfinite = durMs <= 0, label = label) {
                                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.PINK, durMs, reaction.safeVolumeFraction)
                                    }
                                }
                                SurveillanceReactionAction.MASKING_SPEECH_NOISE -> {
                                    TriggerActionExecutor.launchManagedPlayback(isInfinite = durMs <= 0, label = label) {
                                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.SPEECH_SHAPED, durMs, reaction.safeVolumeFraction)
                                    }
                                }
                                SurveillanceReactionAction.MASKING_WHITE_NOISE -> {
                                    TriggerActionExecutor.launchManagedPlayback(isInfinite = durMs <= 0, label = label) {
                                        TriggerActionExecutor.playMaskingBurstBlocking(MaskingNoiseProfile.WHITE, durMs, reaction.safeVolumeFraction)
                                    }
                                }
                                SurveillanceReactionAction.LOCAL_MUSIC_SAF -> {
                                    scope.launch(Dispatchers.Default) {
                                        TriggerActionExecutor.dispatchMediaPlayKey(context, onlyIfNotPlaying = true)
                                    }
                                }
                                SurveillanceReactionAction.EXTERNAL_MEDIA_APP -> {
                                    scope.launch(Dispatchers.Default) {
                                        TriggerActionExecutor.launchMediaTarget(context, reaction.mediaTarget, focusApp = reaction.focusMediaApp)
                                    }
                                }
                                SurveillanceReactionAction.HIGH_FREQ_SIGNAL -> {
                                    TriggerActionExecutor.launchManagedPlayback(isInfinite = durMs <= 0, label = label) {
                                        TriggerActionExecutor.playToneBlocking(
                                            mode = TriggerResponseMode.HIGH_FREQ_TONE,
                                            highFreqHz = reaction.safeHighFreqHz,
                                            waveform = reaction.hfWaveform,
                                            durationMs = durMs,
                                            volumeFraction = reaction.safeVolumeFraction
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val toggleContinuousReaction: (SurveillanceReactionConfig) -> Unit = { reaction ->
                        val label = reaction.action.label(UiText.isRussian(context))
                        when (reaction.action) {
                            SurveillanceReactionAction.MASKING_PINK_NOISE ->
                                TriggerActionExecutor.startOrToggleContinuousNoise(MaskingNoiseProfile.PINK, reaction.safeVolumeFraction, label)
                            SurveillanceReactionAction.MASKING_SPEECH_NOISE ->
                                TriggerActionExecutor.startOrToggleContinuousNoise(MaskingNoiseProfile.SPEECH_SHAPED, reaction.safeVolumeFraction, label)
                            SurveillanceReactionAction.MASKING_WHITE_NOISE ->
                                TriggerActionExecutor.startOrToggleContinuousNoise(MaskingNoiseProfile.WHITE, reaction.safeVolumeFraction, label)
                            SurveillanceReactionAction.HIGH_FREQ_SIGNAL ->
                                TriggerActionExecutor.startOrToggleContinuousTone(
                                    mode = TriggerResponseMode.HIGH_FREQ_TONE,
                                    highFreqHz = reaction.safeHighFreqHz,
                                    waveform = reaction.hfWaveform,
                                    volumeFraction = reaction.safeVolumeFraction,
                                    label = label
                                )
                            else -> runReactionTest(reaction)
                        }
                    }
                    val moveCardUp: (ReorderableTab, String) -> Unit = { tab, id ->
                        val next = cardOrder.moveUp(tab, id)
                        cardOrder = next
                        cardOrderStore.save(next)
                    }
                    val moveCardDown: (ReorderableTab, String) -> Unit = { tab, id ->
                        val next = cardOrder.moveDown(tab, id)
                        cardOrder = next
                        cardOrderStore.save(next)
                    }
                    val moveCardToTab: (ReorderableTab, ReorderableTab, String) -> Unit = { from, to, id ->
                        val next = cardOrder.moveToTab(from, to, id)
                        cardOrder = next
                        cardOrderStore.save(next)
                    }
                    val toggleCardCollapsed: (ReorderableTab, String) -> Unit = { tab, id ->
                        val next = cardOrder.toggleCollapsed(tab, id)
                        cardOrder = next
                        cardOrderStore.save(next)
                    }
                    val collapseAllInTab: (ReorderableTab) -> Unit = { tab ->
                        val next = cardOrder.collapseAll(tab)
                        cardOrder = next
                        cardOrderStore.save(next)
                    }
                    val expandAllInTab: (ReorderableTab) -> Unit = { tab ->
                        val next = cardOrder.expandAll(tab)
                        cardOrder = next
                        cardOrderStore.save(next)
                    }
                    var overviewSearchQuery by rememberSaveable { mutableStateOf("") }
                    var audioSearchQuery by rememberSaveable { mutableStateOf("") }
                    var networkSearchQuery by rememberSaveable { mutableStateOf("") }
                    LaunchedEffect(unlocked) {
                        if (!unlocked) {
                            overviewSearchQuery = ""
                            audioSearchQuery = ""
                            networkSearchQuery = ""
                        }
                    }
                    val jumpToSearchHit: (CrossTabSearchHit) -> Unit = { hit ->
                        overviewSearchQuery = ""
                        audioSearchQuery = ""
                        networkSearchQuery = ""
                        val destTab = when (hit.tab) {
                            ReorderableTab.OVERVIEW -> SentinelTab.OVERVIEW
                            ReorderableTab.AUDIO -> SentinelTab.AUDIO
                            ReorderableTab.NETWORK -> SentinelTab.NETWORK
                            ReorderableTab.SETTINGS -> SentinelTab.SETTINGS
                        }
                        navigateTo(destTab, hit.cardId)
                    }
                    val netChips = cardOrder.forTab(ReorderableTab.NETWORK).mapNotNull { id ->
                        when (id) {
                            "map" -> if (moduleConfig.mapLayerEnabled) "map" to UiText.get(context, "Карта", "Map") else null
                            "cellular" -> if (moduleConfig.cellularEnabled) "cellular" to UiText.get(context, "Сотовая", "Cellular") else null
                            "nearby_devices" -> if (moduleConfig.wirelessAuditEnabled) "nearby_devices" to UiText.get(context, "Рядом", "Nearby") else null
                            "network" -> if (moduleConfig.networkMetadataEnabled) "network" to UiText.get(context, "DNS/VPN", "DNS/VPN") else null
                            "wireless" -> if (moduleConfig.wirelessAuditEnabled) "wireless" to "Wi-Fi/BLE" else null
                            "radio" -> if (moduleConfig.radioPerimeterEnabled) "radio" to UiText.get(context, "Эфир", "Radio") else null
                            else -> null
                        }
                    }
                    val isLandscapeLayout = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                    var landscapeNetworkSearchExpanded by rememberSaveable { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            .imePadding()
                    ) {
                        if (activeTab == SentinelTab.NETWORK && netChips.size >= 2) {
                            val scrollComputedKey by remember(netChips) {
                                derivedStateOf {
                                    netChips
                                        .mapNotNull { (k, _) -> sectionOffsets[k]?.let { off -> k to off } }
                                        .sortedBy { it.second }
                                        .lastOrNull { (_, off) -> off <= scrollState.value + 160 }
                                        ?.first
                                }
                            }
                            val activeNetKey = scrollComputedKey ?: selectedNetKey ?: netChips.first().first
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 2.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(
                                            horizontal = 16.dp,
                                            vertical = if (isLandscapeLayout) 2.dp else 8.dp
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val chipMinHeight = if (isLandscapeLayout) 34.dp else 44.dp
                                    for ((key, label) in netChips) {
                                        if (key == activeNetKey) {
                                            Button(
                                                onClick = {
                                                    selectedNetKey = key
                                                    navigateTo(SentinelTab.NETWORK, key)
                                                },
                                                modifier = Modifier.heightIn(min = chipMinHeight)
                                            ) {
                                                Text(label)
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = {
                                                    selectedNetKey = key
                                                    navigateTo(SentinelTab.NETWORK, key)
                                                },
                                                modifier = Modifier.heightIn(min = chipMinHeight)
                                            ) {
                                                Text(label)
                                            }
                                        }
                                    }
                                    if (isLandscapeLayout) {
                                        OutlinedButton(
                                            onClick = { landscapeNetworkSearchExpanded = !landscapeNetworkSearchExpanded },
                                            modifier = Modifier.heightIn(min = chipMinHeight)
                                        ) {
                                            Text(UiText.get(context, "Поиск", "Search"))
                                        }
                                    }
                                }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                        fun applyEnvironmentProfile(
                            prof: AppEnvironmentProfile,
                            triggerPlan: AutoTriggerPlan? = null,
                            customBanner: String? = null,
                            preserveManualTuning: Boolean = false,
                            adaptUsQualification: Boolean = true,
                            preserveNotificationPrefs: Boolean = false,
                            respectKeepDiscreet: Boolean = false
                        ) {
                            val isRu = UiText.isRussian(context)
                            val baseMon = prof.applyToMonitor(monitorConfig, preserveNotificationPrefs = preserveNotificationPrefs)
                            val nextMon = triggerPlan?.applyToMonitor(
                                current = baseMon,
                                preserveManualReactionTuning = preserveManualTuning,
                                adaptUltrasonicQualification = adaptUsQualification
                            ) ?: baseMon
                            monitorConfig = nextMon
                            monitorConfigStore.saveMonitor(nextMon)
                            val baseTrig = triggerConfig.copy(thresholdDbfs = prof.peakTriggerThresholdDbfs)
                            val nextTrig = triggerPlan?.applyToTrigger(
                                current = baseTrig,
                                preserveManualReactionTuning = preserveManualTuning
                            ) ?: baseTrig
                            triggerConfig = nextTrig
                            monitorConfigStore.saveTrigger(nextTrig)
                            if (triggerPlan != null) {
                                val physStore = PhysicalSecurityConfigStore(context)
                                physStore.saveUsb(triggerPlan.applyToUsb(physStore.loadUsb()))
                            }
                            appProfileStore.saveQuietShieldSnapshot(active = false)
                            if (monitorServiceState.isRunning) {
                                SentinelMonitorService.refreshNotification(context)
                            }
                            val nextOff = prof.applyToOfflineStorage(offlineStorageConfig)
                            offlineStorageConfig = nextOff
                            offlineStorageStore.save(nextOff)
                            if (!respectKeepDiscreet) {
                                val nextDis = prof.applyToDiscreet(discreetConfig)
                                discreetConfig = nextDis
                                discreetModeStore.save(nextDis)
                            }
                            cellularHandle.ifInitialized { c ->
                                c.updateAutoVerifyConfig(prof.applyToAutoVerify(c.uiState.value.autoVerifyConfig))
                                c.updateBlacklistRules(prof.applyToBlacklist(c.uiState.value.blacklistRules))
                            }
                            activeProfileId = prof.id
                            appProfileStore.saveActiveProfileId(prof.id)
                            profileApplyStatus = customBanner ?: UiText.get(
                                isRu,
                                "Применён профиль «${prof.displayName(true)}».",
                                "Applied profile “${prof.displayName(false)}”."
                            )
                            recordEvent(
                                "PROFILE",
                                customBanner ?: UiText.get(
                                    isRu,
                                    "Активирован профиль среды: ${prof.displayName(true)}",
                                    "Activated environment profile: ${prof.displayName(false)}"
                                )
                            )
                        }

                        fun sampleEnvironmentContext(): EnvironmentContextSnapshot {
                            val wifiState = ConnectedWifiInspector.inspect(
                                context = context,
                                knownScanResults = wirelessState?.snapshot?.wifiNetworks.orEmpty()
                            )
                            val calmHistory = (acousticState?.spectrumHistory ?: monitorServiceState.spectrumHistory)
                                .takeLast(12)
                                .filter { !it.maskingActive && !it.ultrasonicDetected }
                            val calmHistorySamples = calmHistory.map { it.dbfs }
                            val instantDbfs = acousticState?.dbfs ?: monitorServiceState.lastDbfs
                            val ambientDbfs = AmbientNoiseEstimator.estimateFloorDbfs(
                                recentCalmSamples = calmHistorySamples,
                                fallbackDbfs = instantDbfs
                            )
                            val barkBandFloor = AmbientNoiseEstimator.estimateFloorDbfs(
                                recentCalmSamples = calmHistory.mapNotNull { it.barkBandDbfs },
                                fallbackDbfs = monitorServiceState.lastBarkBandDbfs ?: autoProfileConfig.lastBarkFloorDbfs
                            )
                            val hfFloor = AmbientNoiseEstimator.estimateFloorDbfs(
                                recentCalmSamples = calmHistory.mapNotNull { it.hfFloorDbfs },
                                fallbackDbfs = monitorServiceState.lastHfFloorDbfs ?: autoProfileConfig.lastHfFloorDbfs
                            )
                            val hfSpread = calmHistory.mapNotNull { it.hfSpreadDb }.sorted().let { list ->
                                if (list.isEmpty()) null else list[list.size / 2]
                            }
                            val nowMs = System.currentTimeMillis()
                            val cellChanges = CellTimelineWindowCounter.countRecentHandovers(
                                entries = cellularState?.timeline.orEmpty(),
                                nowMs = nowMs
                            )
                            val hour24 = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                            val liveUs = (acousticState?.beaconScan is BeaconScanResult.Detected) ||
                                (acousticState?.spectrumHistory?.lastOrNull()?.ultrasonicDetected == true)
                            val cellAnomaly = cellularState?.findings?.any {
                                it.severity != CellularRiskAnalyzer.Severity.INFO
                            } == true
                            val nearbyMics = nearbyDeviceReport?.micBearingCount ?: 0
                            return EnvironmentContextSnapshot(
                                onWifi = wifiState.onWifi,
                                openOrUnsecuredWifi = wifiState.connectedWifiOpen,
                                connectedWifiHash = wifiState.connectedWifiHash,
                                onCellularData = wifiState.onCellularData,
                                ambientDbfs = ambientDbfs,
                                barkBandFloorDbfs = barkBandFloor,
                                hfFloorDbfs = hfFloor,
                                hfSpreadDb = hfSpread,
                                peakAntiSpamLiftDb = monitorServiceState.peakAntiSpamLiftDb,
                                barkAntiSpamLiftDb = monitorServiceState.barkAntiSpamLiftDb,
                                recentCellChanges = cellChanges,
                                hourOfDay24 = hour24,
                                liveUltrasonicDetected = liveUs,
                                cellAnomalyActive = cellAnomaly,
                                nearbyMicDevicesCount = nearbyMics
                            )
                        }

                        fun runAutoProfileCalibration(
                            forceApply: Boolean,
                            overrideConfig: AutoProfileConfig = autoProfileConfig
                        ) {
                            val isRu = UiText.isRussian(context)
                            val nowMs = System.currentTimeMillis()
                            val effectiveCfg = if (forceApply && overrideConfig.isPaused(nowMs)) {
                                overrideConfig.copy(pausedUntilEpochMs = 0L)
                            } else {
                                overrideConfig
                            }
                            val rec = AutoAdaptiveProfileEngine.evaluate(
                                context = sampleEnvironmentContext(),
                                config = effectiveCfg,
                                currentDiscreet = discreetConfig,
                                nowEpochMs = nowMs
                            )
                            val reason = if (isRu) rec.reasonRu else rec.reasonEn
                            if (!forceApply && (rec.cooldownActive || rec.pausedActive)) return
                            if (forceApply || effectiveCfg.applyMode == AutoProfileApplyMode.AUTO_APPLY) {
                                val updatedAuto = effectiveCfg.copy(
                                    lastAutoSwitchEpochMs = nowMs,
                                    lastDetectedProfileId = rec.baseProfile.id,
                                    lastAmbientDbfs = rec.observedAmbientDbfs ?: effectiveCfg.lastAmbientDbfs,
                                    lastCalibratedThresholdDbfs = rec.calibratedThresholdDbfs,
                                    lastBarkFloorDbfs = rec.observedBarkFloorDbfs ?: effectiveCfg.lastBarkFloorDbfs,
                                    lastCalibratedBarkThresholdDbfs = rec.triggerPlan.barkThresholdDbfs,
                                    lastHfFloorDbfs = rec.observedHfFloorDbfs ?: effectiveCfg.lastHfFloorDbfs,
                                    lastCalibratedUsMinPeakDbfs = rec.triggerPlan.ultrasonicMinPeakDbfs,
                                    lastCalibratedUsMinSnrDb = rec.triggerPlan.ultrasonicMinSnrDb,
                                    antiSpamPeakLiftDb = rec.appliedPeakAntiSpamLiftDb,
                                    antiSpamBarkLiftDb = rec.appliedBarkAntiSpamLiftDb,
                                    lastAmbientCalibrationEpochMs = if (rec.observedAmbientDbfs != null || rec.observedHfFloorDbfs != null) nowMs else effectiveCfg.lastAmbientCalibrationEpochMs
                                )
                                autoProfileConfig = updatedAuto
                                appProfileStore.saveAutoConfig(updatedAuto)
                                applyEnvironmentProfile(
                                    prof = rec.calibratedProfile,
                                    triggerPlan = if (effectiveCfg.autoAdaptTriggers) rec.triggerPlan else null,
                                    customBanner = UiText.get(isRu, "Авто-профиль → $reason", "Auto profile → $reason"),
                                    preserveManualTuning = effectiveCfg.preserveManualReactionTuning,
                                    adaptUsQualification = effectiveCfg.adaptUltrasonicQualification,
                                    preserveNotificationPrefs = true,
                                    respectKeepDiscreet = effectiveCfg.keepDiscreetUntouched
                                )
                            } else {
                                profileApplyStatus = UiText.get(
                                    isRu,
                                    "Рекомендация авто-профиля: $reason",
                                    "Auto profile suggestion: $reason"
                                )
                            }
                        }

                        fun start10sRoomTriggerCalibration() {
                            if (roomCalibSecondsLeft > 0) return
                            val isRu = UiText.isRussian(context)
                            if (!micGranted) {
                                profileApplyStatus = UiText.get(
                                    isRu,
                                    "Для 10-секундной калибровки триггеров требуется разрешение микрофона.",
                                    "Microphone permission is required for 10s room trigger calibration."
                                )
                                return
                            }
                            roomCalibResult = null
                            roomCalibSecondsLeft = 10
                            val defenseLevel = autoProfileConfig.defenseLevel
                            val startedMonitorTemporarily = !monitorServiceState.isRunning
                            if (startedMonitorTemporarily) {
                                acousticHandle.ifInitialized { it.stopIfRunning(isRu) }
                                SentinelMonitorService.start(context)
                            }
                            scope.launch(Dispatchers.Default) {
                                val session = TriggerBandCalibrationSession(defenseLevel = defenseLevel)
                                val startElapsed = android.os.SystemClock.elapsedRealtime()
                                val durationMs = 10_000L
                                var lastSampleRef: AudioDiagnostics.Sample? = null
                                while (true) {
                                    val elapsed = android.os.SystemClock.elapsedRealtime() - startElapsed
                                    val remainSec = (((durationMs - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(0)
                                    withContext(Dispatchers.Main) {
                                        roomCalibSecondsLeft = remainSec
                                    }
                                    if (elapsed >= durationMs) break
                                    val latest = SentinelMonitorService.latestSampleFlow.value
                                    if (latest != null && latest !== lastSampleRef && !latest.isSilencedByOs && !TriggerActionExecutor.playbackState.value.isPlaying) {
                                        lastSampleRef = latest
                                        session.addSample(latest.dbfs, latest.normalized)
                                    }
                                    kotlinx.coroutines.delay(150L)
                                }
                                val result = session.finish()
                                val nowWall = System.currentTimeMillis()
                                withContext(Dispatchers.Main) {
                                    roomCalibSecondsLeft = 0
                                    roomCalibResult = result
                                    if (result.sampleCount > 0) {
                                        val nextMon = monitorConfig.copy(
                                            spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.copy(
                                                thresholdDbfs = result.recommendedPeakThresholdDbfs
                                            ),
                                            ultrasonicTrigger = monitorConfig.ultrasonicTrigger.copy(
                                                minPeakDbfs = result.recommendedUsMinPeakDbfs,
                                                minSnrDb = result.recommendedUsMinSnrDb
                                            )
                                        )
                                        monitorConfig = nextMon
                                        monitorConfigStore.saveMonitor(nextMon)

                                        val nextTrig = triggerConfig.copy(
                                            thresholdDbfs = result.recommendedBarkThresholdDbfs
                                        )
                                        triggerConfig = nextTrig
                                        monitorConfigStore.saveTrigger(nextTrig)

                                        val nextAuto = autoProfileConfig.copy(
                                            lastAmbientDbfs = result.broadbandFloorDbfs ?: autoProfileConfig.lastAmbientDbfs,
                                            lastCalibratedThresholdDbfs = result.recommendedPeakThresholdDbfs,
                                            lastBarkFloorDbfs = result.barkBandFloorDbfs ?: autoProfileConfig.lastBarkFloorDbfs,
                                            lastCalibratedBarkThresholdDbfs = result.recommendedBarkThresholdDbfs,
                                            lastHfFloorDbfs = result.hfFloorDbfs ?: autoProfileConfig.lastHfFloorDbfs,
                                            lastCalibratedUsMinPeakDbfs = result.recommendedUsMinPeakDbfs,
                                            lastCalibratedUsMinSnrDb = result.recommendedUsMinSnrDb,
                                            antiSpamPeakLiftDb = 0.0,
                                            antiSpamBarkLiftDb = 0.0,
                                            lastAmbientCalibrationEpochMs = nowWall
                                        )
                                        autoProfileConfig = nextAuto
                                        appProfileStore.saveAutoConfig(nextAuto)
                                        profileApplyStatus = UiText.get(
                                            isRu,
                                            "Калибровка 3 триггеров завершена: Пик ${result.recommendedPeakThresholdDbfs.roundToInt()} · Лай ${result.recommendedBarkThresholdDbfs.roundToInt()} · УЗ ${result.recommendedUsMinPeakDbfs.roundToInt()} dBFS / SNR ${result.recommendedUsMinSnrDb.roundToInt()} дБ.",
                                            "3-trigger calibration applied: Peak ${result.recommendedPeakThresholdDbfs.roundToInt()} · Bark ${result.recommendedBarkThresholdDbfs.roundToInt()} · US ${result.recommendedUsMinPeakDbfs.roundToInt()} dBFS / SNR ${result.recommendedUsMinSnrDb.roundToInt()} dB."
                                        )
                                        recordEvent(
                                            "PROFILE",
                                            profileApplyStatus ?: "3-trigger calibration completed"
                                        )
                                    } else {
                                        profileApplyStatus = UiText.get(
                                            isRu,
                                            "Не удалось получить кадры спектра за 10 с (проверьте, не занят ли микрофон другим приложением).",
                                            "No audio frames captured during 10s (check if another app holds the microphone)."
                                        )
                                    }
                                }
                            }
                        }

                        fun ignoreDetectedRoomHums(freqsHz: List<Double>) {
                            if (freqsHz.isEmpty()) return
                            val prefs = context.getSharedPreferences("sentinel_acoustic_rules", Context.MODE_PRIVATE)
                            var rules = BeaconRuleEngine.deserialize(prefs.getString("beacon_rules", null))
                            for (hz in freqsHz) {
                                rules = BeaconRuleEngine.addOrUpdate(
                                    rules,
                                    BeaconRule(frequencyHz = hz, toleranceHz = BeaconRule.DEFAULT_TOLERANCE_HZ, action = BeaconAction.IGNORE)
                                )
                            }
                            prefs.edit().putString("beacon_rules", BeaconRuleEngine.serialize(rules)).apply()
                            acousticHandle.ifInitialized { it.reloadBeaconRules() }
                            profileApplyStatus = UiText.get(
                                context,
                                "Добавлено помех комнаты в beacon_rules (IGNORE): ${freqsHz.size}.",
                                "Added ${freqsHz.size} room hum frequency rule(s) to IGNORE (beacon_rules)."
                            )
                        }

                        fun pauseAutoProfile1h() {
                            val nowMs = System.currentTimeMillis()
                            val next = autoProfileConfig.copy(
                                pausedUntilEpochMs = nowMs + AutoProfileConfig.DEFAULT_PAUSE_DURATION_MS
                            )
                            autoProfileConfig = next
                            appProfileStore.saveAutoConfig(next)
                            profileApplyStatus = UiText.get(
                                context,
                                "Авто-профиль поставлен на паузу на 1 час (ваши ручные настройки сохранятся).",
                                "Auto profile paused for 1 hour (manual settings preserved)."
                            )
                        }

                        fun resumeAutoProfile() {
                            val next = autoProfileConfig.copy(pausedUntilEpochMs = 0L)
                            autoProfileConfig = next
                            appProfileStore.saveAutoConfig(next)
                            if (next.enabled) {
                                runAutoProfileCalibration(forceApply = true, overrideConfig = next)
                            }
                        }

                        fun markCurrentWifiZone(zone: TrustedWifiZone) {
                            val isRu = UiText.isRussian(context)
                            val wifi = ConnectedWifiInspector.inspect(
                                context = context,
                                knownScanResults = wirelessState?.snapshot?.wifiNetworks.orEmpty()
                            )
                            val hash = wifi.connectedWifiHash
                            if (!wifi.onWifi || hash == null) {
                                profileApplyStatus = UiText.get(
                                    isRu,
                                    "Подключитесь к Wi-Fi и выдайте доступ к геолокации, чтобы вычислить локальный хэш сети.",
                                    "Connect to Wi-Fi and grant location permission so Sentinel can compute the local network hash."
                                )
                                return
                            }
                            val updatedZones = (autoProfileConfig.trustedWifiZones.filterNot {
                                it.hashHex.equals(hash, ignoreCase = true)
                            } + TrustedWifiEntry(hash, zone)).takeLast(TrustedWifiEntry.MAX_ENTRIES)
                            val next = autoProfileConfig.copy(trustedWifiZones = updatedZones)
                            autoProfileConfig = next
                            appProfileStore.saveAutoConfig(next)
                            profileApplyStatus = UiText.get(
                                isRu,
                                "Текущий Wi-Fi сохранён как «${zone.label(true)}» (#${hash.take(6)}, без имени сети).",
                                "Current Wi-Fi tagged as “${zone.label(false)}” (#${hash.take(6)}, zero plaintext)."
                            )
                            if (next.enabled) {
                                runAutoProfileCalibration(forceApply = true, overrideConfig = next)
                            }
                        }

                        fun removeTrustedWifiZone(hashHex: String) {
                            val updatedZones = autoProfileConfig.trustedWifiZones.filterNot {
                                it.hashHex.equals(hashHex, ignoreCase = true)
                            }
                            val next = autoProfileConfig.copy(trustedWifiZones = updatedZones)
                            autoProfileConfig = next
                            appProfileStore.saveAutoConfig(next)
                            profileApplyStatus = UiText.get(
                                context,
                                "Доверенная Wi-Fi зона удалена.",
                                "Trusted Wi-Fi zone removed."
                            )
                        }

                        fun runTriggerSelfTestNow() {
                            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
                            val notifPermOk = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                            } else true
                            val notificationsEnabledInOs = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                                nm?.areNotificationsEnabled() ?: true
                            } else true
                            val notificationsAllowed = notifPermOk && notificationsEnabledInOs
                            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                            val batteryIgnored = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                runCatching { pm?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false)
                            } else true
                            val rulesRaw = context.getSharedPreferences("sentinel_acoustic_rules", Context.MODE_PRIVATE)
                                .getString("beacon_rules", null)
                            val rules = BeaconRuleEngine.deserialize(rulesRaw)
                            val report = TriggerSelfTestRunner.run(
                                monitorConfig = monitorConfig,
                                barkConfig = triggerConfig,
                                beaconRules = rules,
                                env = TriggerSelfTestEnvironment(
                                    micPermissionGranted = micGranted,
                                    notificationsAllowed = notificationsAllowed,
                                    backgroundMonitorRunning = monitorServiceState.isRunning,
                                    batteryOptimizationIgnored = batteryIgnored,
                                    micSilencedByOs = monitorServiceState.micSilencedByOtherApp
                                ),
                                nowEpochMs = System.currentTimeMillis()
                            )
                            triggerSelfTestReport = report
                            recordEvent(
                                "TRIGGER",
                                UiText.get(
                                    context,
                                    "Самотест триггеров (Dry-Run): ${report.passedCount}/${report.items.size} ОК (${report.overallStatus.name})",
                                    "Trigger self-test (Dry-Run): ${report.passedCount}/${report.items.size} PASS (${report.overallStatus.name})"
                                )
                            )
                        }

                        LaunchedEffect(monitorServiceState.lastAutoProfileSyncEpochMs) {
                            if (monitorServiceState.lastAutoProfileSyncEpochMs > 0L) {
                                autoProfileConfig = appProfileStore.loadAutoConfig()
                                activeProfileId = appProfileStore.loadActiveProfileId()
                                monitorConfig = monitorConfigStore.loadMonitor()
                                triggerConfig = monitorConfigStore.loadTrigger()
                                discreetConfig = discreetModeStore.load()
                            }
                        }

                        LaunchedEffect(
                            unlocked,
                            deferredModulesReady,
                            autoProfileConfig.enabled,
                            autoProfileConfig.applyMode,
                            autoProfileConfig.autoAdaptTriggers,
                            autoProfileConfig.defenseLevel,
                            autoProfileConfig.ambientRecalibrateIntervalMinutes,
                            cellularState?.timeline?.size,
                            cellularState?.findings?.size,
                            wirelessState?.snapshot?.wifiNetworks?.size,
                            acousticState?.beaconScan is BeaconScanResult.Detected
                        ) {
                            if (unlocked && deferredModulesReady && autoProfileConfig.enabled) {
                                runAutoProfileCalibration(forceApply = false)
                                val periodMs = autoProfileConfig.safeAmbientRecalibrateIntervalMs
                                if (periodMs > 0L) {
                                    while (true) {
                                        kotlinx.coroutines.delay(periodMs)
                                        runAutoProfileCalibration(forceApply = false)
                                    }
                                }
                            }
                        }

                        fun isCrossTabCardVisible(id: String): Boolean = when (id) {
                            "acoustic" -> moduleConfig.acousticEnabled && acousticState != null
                            "masking" -> moduleConfig.audioMaskingEnabled && maskingState != null
                            "room_check" -> true
                            "map" -> moduleConfig.mapLayerEnabled && mapState != null
                            "cellular" -> moduleConfig.cellularEnabled && cellularState != null
                            "nearby_devices" -> moduleConfig.wirelessAuditEnabled
                            "network" -> moduleConfig.networkMetadataEnabled && netState != null
                            "wireless" -> moduleConfig.wirelessAuditEnabled && wirelessState != null
                            "radio" -> moduleConfig.radioPerimeterEnabled && radioState != null
                            else -> false
                        }

                        val allVisibleSettingsIds = cardOrder.forTab(ReorderableTab.SETTINGS).filter { id ->
                            when (id) {
                                "trigger" -> moduleConfig.acousticTriggerEnabled
                                "api_keys" -> !BuildConfig.OFFLINE_ONLY
                                "cell_blacklist" -> moduleConfig.cellularEnabled && cellularState != null
                                "profile" -> moduleConfig.profileEnabled && profileState != null
                                "hygiene" -> moduleConfig.hygieneEnabled && hygieneState != null
                                "app_audit" -> moduleConfig.appAuditEnabled
                                else -> true
                            }
                        }
                        val visibleCardIdsByTab = mapOf(
                            ReorderableTab.OVERVIEW to cardOrder.forTab(ReorderableTab.OVERVIEW),
                            ReorderableTab.AUDIO to cardOrder.forTab(ReorderableTab.AUDIO).filter(::isCrossTabCardVisible),
                            ReorderableTab.NETWORK to cardOrder.forTab(ReorderableTab.NETWORK).filter(::isCrossTabCardVisible),
                            ReorderableTab.SETTINGS to allVisibleSettingsIds
                        )

                        @Composable
                        fun RenderCrossTabCard(cardId: String) {
                            when (cardId) {
                                            "acoustic" -> if (moduleConfig.acousticEnabled && acousticState != null) {
                                                val acoustic = acousticHandle.get()
                                                AcousticScreen(
                                            state = acousticState,
                                            detailedView = detailedView,
                                            mainsHzHint = moduleConfig.resolveRegion(null)?.mainsHz,
                                            waterfallMaxFrames = storageLimits.waterfallMaxFrames,
                                            ambientMonitorDbfs = monitorServiceState.lastDbfs,
                                            onThresholdChanged = acoustic::onThresholdChanged,
                                            onApplyCalibratedTriggerThreshold = { calibratedDbfs ->
                                                val nextTrigger = triggerConfig.copy(thresholdDbfs = calibratedDbfs)
                                                triggerConfig = nextTrigger
                                                monitorConfigStore.saveTrigger(nextTrigger)
                                                val nextMonitor = monitorConfig.copy(
                                                    spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.copy(
                                                        thresholdDbfs = calibratedDbfs
                                                    )
                                                )
                                                monitorConfig = nextMonitor
                                                monitorConfigStore.saveMonitor(nextMonitor)
                                            },
                                            onPrimaryAction = triggerAcousticPrimary,
                                            onCycleCalibrationDuration = acoustic::cycleCalibrationDuration,
                                            onToggleNoiseCalibration = acoustic::toggleNoiseCalibration,
                                            onClearNoiseCalibration = acoustic::clearNoiseCalibration,
                                            onLogBeacon = { detection ->
                                                acoustic.logDetectedBeacon(
                                                    detection = detection,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onIgnoreBeacon = acoustic::ignoreDetectedBeacon,
                                            onRemoveBeaconRule = acoustic::removeBeaconRule,
                                            onClearBeaconRules = acoustic::clearBeaconRules,
                                            onTogglePeakHold = acoustic::togglePeakHold,
                                            onResetPeakHold = acoustic::resetPeakHold,
                                            onCycleFftWindow = acoustic::cycleFftWindow,
                                            onCycleUltrasonicBand = acoustic::cycleUltrasonicBand,
                                            onCycleCalibrationTone = acoustic::cycleCalibrationTone,
                                            onPlayCalibrationTone = {
                                                val isRussian = UiText.isRussian(context)
                                                val toneHz = acousticState.selectedTone.frequencyHz
                                                acoustic.stopIfRunning(isRussian)
                                                maskingHandle.ifInitialized { it.stopIfRunning(isRussian) }
                                                scope.launch(Dispatchers.Default) {
                                                    runCatching {
                                                        val sr = AndroidAudioTrackSink.SAMPLE_RATE_HZ
                                                        val toneBuf = ShortArray((sr * 0.8).toInt())
                                                        CalibrationToneGenerator.fillPcm16(toneBuf, sr, toneHz)
                                                        val sink = AndroidAudioTrackSink(sr)
                                                        try {
                                                            sink.write(toneBuf, toneBuf.size)
                                                        } finally {
                                                            sink.stop()
                                                            sink.release()
                                                        }
                                                    }
                                                }
                                            },
                                            onSaveSpectrogramSnapshot = {
                                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                                spectrogramExporter.launch("sentinel-spectrum-$stamp.md")
                                            },
                                            onCopySpectrogramSnapshot = {
                                                val isRussian = UiText.isRussian(context)
                                                val md = buildSpectrogramSnapshotMarkdown(isRussian)
                                                if (md != null) {
                                                    val ok = SensitiveClipboard.copySensitive(context, "Sentinel Spectrogram Snapshot", md)
                                                    acoustic.onSnapshotStatus(
                                                        if (ok) UiText.get(isRussian, "Снимок скопирован с EXTRA_IS_SENSITIVE.", "Snapshot copied with EXTRA_IS_SENSITIVE.")
                                                        else UiText.get(isRussian, "Не удалось скопировать снимок.", "Could not copy snapshot.")
                                                    )
                                                }
                                            },
                                            onToggleMicHold = {
                                                if (!acousticState.isMicHoldActive && !micGranted) {
                                                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                                } else {
                                                    if (!acousticState.isMicHoldActive) {
                                                        maskingHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                                                    }
                                                    acoustic.toggleMicHold(
                                                        unlocked = unlocked,
                                                        setupMode = setupMode,
                                                        isRussian = UiText.isRussian(context),
                                                        onEvent = EventSink(::recordEvent)
                                                    )
                                                }
                                            },
                                            onPreviewBeaconPitchDown = { detection ->
                                                scope.launch(Dispatchers.Default) {
                                                    runCatching {
                                                        val sr = AndroidAudioTrackSink.SAMPLE_RATE_HZ
                                                        val preview = ShortArray(sr / 2)
                                                        PitchDownPreviewGenerator.fillPreviewPcm16(
                                                            out = preview,
                                                            sampleRateHz = sr,
                                                            ultrasonicFrequencyHz = detection.frequencyHz,
                                                            modulated = detection.kind == BeaconSignalKind.MODULATED_BEACON
                                                        )
                                                        val sink = AndroidAudioTrackSink(sr)
                                                        try {
                                                            sink.write(preview, preview.size)
                                                        } finally {
                                                            sink.stop()
                                                            sink.release()
                                                        }
                                                    }
                                                }
                                            },
                                            onResetAcoustic = {
                                                acoustic.resetSettings(UiText.isRussian(context))
                                            }
                                        )
                                            }
                                            "masking" -> if (moduleConfig.audioMaskingEnabled && maskingState != null) {
                                                val masking = maskingHandle.get()
                                                AudioMaskingScreen(
                                            state = maskingState,
                                            onSelectProfile = masking::selectProfile,
                                            onCyclePreset = masking::cyclePreset,
                                            onSelectPreset = masking::selectPreset,
                                            onLevelChanged = masking::onLevelChanged,
                                            onToggleAdaptiveVolume = masking::setAdaptiveVolumeEnabled,
                                            onAdaptiveMaxGainChanged = masking::onAdaptiveMaxGainChanged,
                                            onNoiseMixChanged = masking::onNoiseMixChanged,
                                            onAddTracks = { maskingTrackPicker.launch(arrayOf("audio/*")) },
                                            onClearTracks = masking::clearTracks,
                                            onCyclePlaybackOrder = masking::cyclePlaybackOrder,
                                            onTogglePlayback = {
                                                masking.togglePlayback(
                                                    unlocked = unlocked,
                                                    isRussian = UiText.isRussian(context),
                                                    onStopMicrophoneFirst = {
                                                        acousticHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                                                    },
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onResetMasking = {
                                                masking.resetDefaults(UiText.isRussian(context))
                                            }
                                        )
                                            }
                                            "room_check" -> {
                                                val hygieneEvalForRoom = hygieneState?.snapshot?.let { DeviceHygieneEvaluator.evaluate(it, isRussianNow) }
                                                val radioEvalForRoom = radioState?.snapshot?.let { RadioPerimeterEvaluator.evaluate(it, isRussianNow) }
                                                val roomReport = RoomCheckEvaluator.evaluate(
                                                    RoomCheckInput(
                                                        noiseBaselineDbfs = acousticState?.noiseFloor?.baselineDbfs,
                                                        beaconScan = acousticState?.beaconScan,
                                                        hygieneWarningCount = hygieneEvalForRoom?.warningCount,
                                                        activeRecordingCount = hygieneState?.snapshot?.activeRecordingCount,
                                                        activeRadioCount = radioEvalForRoom?.activeRadioCount,
                                                        radioReady = radioEvalForRoom?.readyForPrivateMeeting
                                                    ),
                                                    isRussian = isRussianNow
                                                )
                                                RoomCheckCard(
                                                    report = roomReport,
                                                    onJumpToStep = { key ->
                                                        when (key) {
                                                            "hygiene" -> navigateTo(SentinelTab.SETTINGS, "hygiene")
                                                            "radio" -> navigateTo(SentinelTab.NETWORK, "radio")
                                                            else -> navigateTo(SentinelTab.AUDIO, "acoustic")
                                                        }
                                                    },
                                                    onMagneticAnomalyDetected = { magUt, deltaUt ->
                                                        recordEvent(
                                                            "HYGIENE",
                                                            UiText.get(
                                                                context,
                                                                String.format(Locale.US, "µT-радар: сильная магнитная аномалия %.1f µT (Δ%.1f µT)", magUt, deltaUt),
                                                                String.format(Locale.US, "µT radar: strong magnetic anomaly %.1f µT (Δ%.1f µT)", magUt, deltaUt)
                                                            )
                                                        )
                                                    }
                                                )
                                            }

                                            "map" -> if (moduleConfig.mapLayerEnabled && mapState != null) {
                                                val mapVm = mapHandle.get()
                                                val isRuNow = UiText.isRussian(context)
                                                var systemLocationEnabled by remember {
                                                    mutableStateOf(CellularDiagnostics.isSystemLocationEnabled(context))
                                                }
                                                val mapLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                                                DisposableEffect(mapLifecycleOwner, context) {
                                                    val obs = LifecycleEventObserver { _, event ->
                                                        if (event == Lifecycle.Event.ON_RESUME) {
                                                            val prev = systemLocationEnabled
                                                            val nowEnabled = CellularDiagnostics.isSystemLocationEnabled(context)
                                                            systemLocationEnabled = nowEnabled
                                                            if (!prev && nowEnabled && unlocked && cellGranted && moduleConfig.cellularEnabled) {
                                                                cellularHandle.get().refreshCells(
                                                                    unlocked = true,
                                                                    isRussian = UiText.isRussian(context),
                                                                    regionPreference = moduleConfig.regionPreference,
                                                                    onEvent = EventSink(::recordEvent)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    mapLifecycleOwner.lifecycle.addObserver(obs)
                                                    onDispose { mapLifecycleOwner.lifecycle.removeObserver(obs) }
                                                }
                                                LaunchedEffect(cellularState?.snapshot?.cells?.size, cellularState?.cellStatus) {
                                                    systemLocationEnabled = CellularDiagnostics.isSystemLocationEnabled(context)
                                                }
                                                val blKeysForMap = remember(cellularState?.blacklistedCells) {
                                                    cellularState?.blacklistedCells?.mapTo(HashSet()) { it.key } ?: emptySet()
                                                }
                                                val nearbyItemsForMap = remember(
                                                    cellularState?.snapshot?.cells,
                                                    cellularState?.cellCheckStatuses,
                                                    blKeysForMap,
                                                    isRuNow
                                                ) {
                                                    val cState = cellularState ?: return@remember emptyList()
                                                    cState.snapshot.cells.map { obs ->
                                                        val k = if (!obs.mcc.isNullOrBlank() && !obs.mnc.isNullOrBlank() && obs.areaCode != null && obs.cellId != null) {
                                                            dev.sentinel.android.cell.CellTowerKey(obs.technology, obs.mcc, obs.mnc, obs.areaCode, obs.cellId)
                                                        } else null
                                                        val check = k?.let { cState.cellCheckStatuses[it] }
                                                        val isBl = k != null && k in blKeysForMap
                                                        val is2g = obs.technology.equals("GSM", ignoreCase = true)
                                                        val isDanger = isBl || is2g ||
                                                            check?.state == dev.sentinel.android.cell.CellTowerCheckState.NOT_FOUND ||
                                                            check?.state == dev.sentinel.android.cell.CellTowerCheckState.DOWNGRADE_2G
                                                        val badge = check?.badgeLabel(isRuNow) ?: when {
                                                            isBl -> UiText.get(context, "⛔ В чёрном списке", "⛔ Blacklisted")
                                                            obs.cellId == null && obs.physicalCellId != null -> UiText.get(context, "Радио-сосед (только PCI, без CID)", "Radio neighbor (PCI only, no CID)")
                                                            cState.isBatchVerifyingCells -> UiText.get(context, "Проверка…", "Verifying…")
                                                            else -> UiText.get(context, "Наблюдается", "Observed")
                                                        }
                                                        val coordsStr = if (check?.latitude != null && check.longitude != null) {
                                                            String.format(Locale.US, "%.4f, %.4f", check.latitude, check.longitude) +
                                                                (check.providerLabel?.let { " ($it)" } ?: "")
                                                        } else null
                                                        MapNearbyTowerItem(
                                                            isServing = obs.registered,
                                                            technology = obs.technology,
                                                            mccMnc = "${obs.mcc ?: "?"}/${obs.mnc ?: "?"}",
                                                            areaCode = obs.areaCode,
                                                            cellId = obs.cellId,
                                                            physicalCellId = obs.physicalCellId,
                                                            signalDbm = obs.signalDbm,
                                                            statusBadge = badge,
                                                            isDangerous = isDanger,
                                                            isBlacklisted = isBl,
                                                            coordsText = coordsStr
                                                        )
                                                    }
                                                }
                                                MapLayerScreen(
                                            state = mapState,
                                            detailedView = detailedView,
                                            onlineTilesEnabled = monitorConfig.effectiveOnlineTiles(BuildConfig.OFFLINE_ONLY),
                                            initialFocusMode = offlineStorageConfig.mapInitialFocusMode,
                                            onOpenMapFocusSettings = { navigateTo(SentinelTab.SETTINGS, "offline_storage") },
                                            autoScanEnabled = cellularState?.autoVerifyConfig?.autoScanNearbyCells ?: true,
                                            autoScanIntervalSeconds = cellularState?.autoVerifyConfig?.safeAutoScanIntervalSeconds ?: 30,
                                            isScanningCells = (cellularState?.isReadingCells == true) || (cellularState?.isBatchVerifyingCells == true),
                                            cellScanStatusNotice = cellularState?.cellStatus?.takeIf {
                                                cellularState.snapshot.cells.isEmpty() && !cellularState.isReadingCells
                                            },
                                            systemLocationDisabled = !systemLocationEnabled,
                                            onOpenLocationSettings = {
                                                runCatching {
                                                    context.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                                }
                                            },
                                            isLoadingNearbyAreaTowers = cellularState?.isLoadingNearbyAreaTowers == true,
                                            nearbyAreaStatus = cellularState?.nearbyAreaStatus,
                                            onLoadNearbyAreaTowers = if (!BuildConfig.OFFLINE_ONLY && moduleConfig.cellularEnabled && moduleConfig.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID)) {
                                                {
                                                    val anchorPin = mapState.visiblePins.firstOrNull { !it.isEstimatedNeighbor }
                                                        ?: mapState.currentLocationPin
                                                    cellularHandle.get().loadNearbyAreaTowersIntoRoom(
                                                        unlocked = unlocked,
                                                        isRussian = UiText.isRussian(context),
                                                        fallbackCenterLat = anchorPin?.latitude,
                                                        fallbackCenterLon = anchorPin?.longitude,
                                                        onEvent = EventSink(::recordEvent),
                                                        onTowersLoaded = {
                                                            mapVm.loadCachedTowersFromRoom(
                                                                unlocked = unlocked,
                                                                isRussian = UiText.isRussian(context),
                                                                silent = false
                                                            )
                                                        }
                                                    )
                                                }
                                            } else null,
                                            cachedRoomTowerCount = cellularState?.cachedTowerCount ?: 0,
                                            nearbyTowers = nearbyItemsForMap,
                                            onScanNearbyTowersNow = if (moduleConfig.cellularEnabled) {
                                                {
                                                    if (!cellGranted) {
                                                        cellPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                                                    } else {
                                                        cellularHandle.get().refreshCells(
                                                            unlocked = unlocked,
                                                            isRussian = UiText.isRussian(context),
                                                            regionPreference = moduleConfig.regionPreference,
                                                            onEvent = EventSink(::recordEvent)
                                                        )
                                                    }
                                                }
                                            } else null,
                                            onOpenCellPolicySettings = if (moduleConfig.cellularEnabled) {
                                                { navigateTo(SentinelTab.SETTINGS, "cell_blacklist") }
                                            } else null,
                                            onCycleProvider = mapVm::cycleProvider,
                                            onSelectProvider = mapVm::selectProvider,
                                            onUserApiKeyChanged = mapVm::onUserProviderApiKeyChanged,
                                            onCycleMaxAnnotations = mapVm::cycleMaxAnnotations,
                                            onToggleSafeTowers = mapVm::setShowSafeTowers,
                                            onToggleDangerousTowers = mapVm::setShowDangerousTowers,
                                            onToggleUserAnnotations = mapVm::setShowUserAnnotations,
                                            onLoadRoomTowers = { mapVm.loadCachedTowersFromRoom(unlocked, UiText.isRussian(context)) },
                                            onRequestSingleFix = triggerMapFix,
                                            onAddAnnotation = {
                                                mapVm.addAnnotationAtCurrentFix(
                                                    label = UiText.get(context, "Метка Sentinel", "Sentinel pin"),
                                                    isRussian = UiText.isRussian(context)
                                                )
                                            },
                                            onImportGeoJson = {
                                                mapGeoJsonImporter.launch(arrayOf("application/json", "application/geo+json", "text/*"))
                                            },
                                            onExportGeoJson = {
                                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                                mapGeoJsonExporter.launch("sentinel-map-$stamp.geojson")
                                            },
                                            onOpenExternalMap = { url ->
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                            },
                                            onClearPins = {
                                                mapVm.clearPins(UiText.isRussian(context))
                                            },
                                            onResetMap = {
                                                mapVm.resetDefaults(UiText.isRussian(context))
                                            }
                                        )
                                            }
                                            "cellular" -> if (moduleConfig.cellularEnabled && cellularState != null) {
                                                val cellular = cellularHandle.get()
                                                CellularScreen(
                                            state = cellularState,
                                            detailedView = detailedView,
                                            openCellIdEnabled = moduleConfig.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID),
                                            neighborSpoilerThreshold = storageLimits.neighborCellSpoilerThreshold,
                                            onRequestPermissionOrRefresh = {
                                                if (!cellGranted) {
                                                    cellPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                                                } else {
                                                    cellular.refreshCells(
                                                        unlocked = unlocked,
                                                        isRussian = UiText.isRussian(context),
                                                        regionPreference = moduleConfig.regionPreference,
                                                        onEvent = EventSink(::recordEvent)
                                                    )
                                                }
                                            },
                                            onOpenCellIdKeyChanged = cellular::onOpenCellIdKeyChanged,
                                            onLookupOpenCellId = {
                                                cellular.lookupOpenCellId(
                                                    unlocked = unlocked,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onUnwiredLabsTokenChanged = cellular::onUnwiredLabsTokenChanged,
                                            onVerifyHybrid = { allowNetwork ->
                                                cellular.verifyServingTowerHybrid(
                                                    unlocked = unlocked,
                                                    isRussian = UiText.isRussian(context),
                                                    allowNetwork = allowNetwork,
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onVerifyAllCellsNow = {
                                                cellular.verifyAllObservedCellsNow(
                                                    unlocked = unlocked,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onAddCellToBlacklist = { key ->
                                                cellular.addCellToBlacklist(
                                                    key = key,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onRemoveCellFromBlacklist = { key ->
                                                cellular.removeCellFromBlacklist(
                                                    key = key,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onTrustCell = { key ->
                                                cellular.trustCell(
                                                    key = key,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onUntrustCell = { key ->
                                                cellular.untrustCell(
                                                    key = key,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onClearBlacklist = {
                                                cellular.clearBlacklist(
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onOpenCellPolicySettings = { navigateTo(SentinelTab.SETTINGS, "cell_blacklist") },
                                            onImportCellDump = {
                                                cellDumpImporter.launch(arrayOf("text/*", "application/octet-stream"))
                                            },
                                            onClearLocalCellCaches = {
                                                cellular.clearLocalCellCaches(
                                                    unlocked = unlocked,
                                                    isRussian = UiText.isRussian(context),
                                                    onEvent = EventSink(::recordEvent)
                                                )
                                            },
                                            onOpenNetworkModeSettings = {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS))
                                                }.onFailure {
                                                    runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                                                }
                                            },
                                            onOpenApiKeySettings = { navigateTo(SentinelTab.SETTINGS, "api_keys") }
                                        )
                                            }
                                            "nearby_devices" -> NearbyDeviceAuditCard(
                                                report = nearbyDeviceReport,
                                                onScanPassive = {
                                                    val liveUs = acousticState?.beaconScan is BeaconScanResult.Detected ||
                                                        monitorServiceState.ultrasonicAlerts > 0
                                                    val has2gRisk = cellularState?.findings?.any {
                                                        it.code == "RAT_DOWNGRADE_TO_2G" || it.code == "LEGACY_2G" || it.code == "BLACKLISTED_SERVING_CELL"
                                                    } == true
                                                    scope.launch {
                                                        nearbyDeviceReport = withContext(Dispatchers.IO) {
                                                            NearbyDeviceAuditInspector.inspectPassive(
                                                                context = context,
                                                                liveUltrasonicDetected = liveUs,
                                                                room2gAnomalyActive = has2gRisk
                                                            )
                                                        }
                                                    }
                                                }
                                            )
                                            "network" -> if (moduleConfig.networkMetadataEnabled && netState != null) {
                                                val netVm = networkHandle.get()
                                                NetworkDiagnosticsScreen(
                                            state = netState,
                                            detailedView = detailedView,
                                            onRefreshLink = netVm::refreshLink,
                                            onToggleDnsVpn = {
                                                if (netState.isVpnInspectorActive) {
                                                    runCatching {
                                                        context.startService(
                                                            Intent(context, LocalDnsVpnService::class.java).setAction(LocalDnsVpnService.ACTION_STOP)
                                                        )
                                                    }
                                                } else {
                                                    val prep = android.net.VpnService.prepare(context)
                                                    if (prep != null) {
                                                        vpnConsentLauncher.launch(prep)
                                                    } else {
                                                        startLocalDnsVpnService()
                                                        recordEvent("NETWORK", UiText.get(UiText.isRussian(context), "Пользователь включил локальный DNS-инспектор (VPN)", "User started local DNS inspector (VPN)"))
                                                    }
                                                }
                                            },
                                            onExportJson = {
                                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                                networkJsonExporter.launch("sentinel-dns-$stamp.json")
                                            },
                                            onExportPcap = {
                                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                                networkPcapExporter.launch("sentinel-dns-$stamp.pcap")
                                            },
                                            onCycleMaxEntries = netVm::cycleMaxEntries,
                                            onClearLog = { netVm.clearMetadataLog(UiText.isRussian(context)) }
                                        )
                                            }
                                            "wireless" -> if (moduleConfig.wirelessAuditEnabled && wirelessState != null) {
                                                val wireless = wirelessHandle.get()
                                                WirelessAuditScreen(
                                                    state = wirelessState,
                                                    detailedView = detailedView,
                                                    onRefresh = wireless::refresh
                                                )
                                            }
                                            "radio" -> if (moduleConfig.radioPerimeterEnabled && radioState != null) {
                                                val radio = radioHandle.get()
                                                RadioPerimeterScreen(
                                            state = radioState,
                                            detailedView = detailedView,
                                            onRefresh = radio::refresh,
                                            onOpenAirplaneSettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }
                                            },
                                            onOpenWifiSettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                                            },
                                            onOpenBluetoothSettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                                            },
                                            onOpenNfcSettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                                            },
                                            onOpenLocationSettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                                            }
                                        )
                                            }
                            }
                        }

                        when (activeTab) {
                            SentinelTab.OVERVIEW -> {
                                val hygieneEval = hygieneState?.snapshot?.let { DeviceHygieneEvaluator.evaluate(it, isRussianNow) }
                                val radioEval = radioState?.snapshot?.let { RadioPerimeterEvaluator.evaluate(it, isRussianNow) }
                                val tiles = buildList {
                                    if (moduleConfig.cellularEnabled) {
                                        val obs = cellularState?.snapshot?.cells.orEmpty()
                                        val srv = cellularState?.snapshot?.serving
                                        val hasAlert = cellularState?.findings?.any { it.severity == CellularRiskAnalyzer.Severity.MODERATE } == true
                                        add(
                                            DashboardTileItem(
                                                id = "cellular",
                                                title = UiText.get(context, "Сотовая сеть", "Cellular"),
                                                metric = srv?.technology ?: UiText.get(context, "Готово", "Ready"),
                                                subtitle = if (obs.isNotEmpty()) {
                                                    UiText.get(context, "Сот: ${obs.size} · Room ${cellularState?.cachedTowerCount ?: 0}", "Cells: ${obs.size} · Room ${cellularState?.cachedTowerCount ?: 0}")
                                                } else {
                                                    UiText.get(context, "Локальный снимок БС", "Local tower snapshot")
                                                },
                                                tone = when {
                                                    hasAlert -> StatusTone.ALERT
                                                    obs.isNotEmpty() -> StatusTone.OK
                                                    else -> StatusTone.NEUTRAL
                                                },
                                                targetTab = SentinelTab.NETWORK,
                                                targetSection = "cellular"
                                            )
                                        )
                                    }
                                    if (moduleConfig.networkMetadataEnabled) {
                                        val transport = netState?.snapshot?.activeTransport ?: UiText.get(context, "Сеть", "Link")
                                        val vpnOn = netState?.isVpnInspectorActive == true
                                        add(
                                            DashboardTileItem(
                                                id = "network",
                                                title = UiText.get(context, "Сеть и DNS", "Net & DNS"),
                                                metric = if (vpnOn) "DNS VPN ON" else transport,
                                                subtitle = UiText.get(
                                                    context,
                                                    "Private DNS: ${netState?.snapshot?.privateDnsMode ?: "—"}",
                                                    "Private DNS: ${netState?.snapshot?.privateDnsMode ?: "—"}"
                                                ),
                                                tone = if (vpnOn) StatusTone.OK else StatusTone.NEUTRAL,
                                                targetTab = SentinelTab.NETWORK,
                                                targetSection = "network"
                                            )
                                        )
                                    }
                                    if (moduleConfig.audioMaskingEnabled) {
                                        val playing = maskingState?.isPlaying == true
                                        add(
                                            DashboardTileItem(
                                                id = "masking",
                                                title = UiText.get(context, "Маскировка", "Masking"),
                                                metric = if (playing) UiText.get(context, "Активна", "Playing") else UiText.get(context, "Тихо", "Idle"),
                                                subtitle = UiText.get(context, "Шум + SAF-треки", "Noise + SAF tracks"),
                                                tone = if (playing) StatusTone.OK else StatusTone.NEUTRAL,
                                                targetTab = SentinelTab.AUDIO,
                                                targetSection = "masking"
                                            )
                                        )
                                    }
                                    if (moduleConfig.acousticTriggerEnabled) {
                                        val trigActive = monitorServiceState.isRunning && monitorConfig.monitorBarkTrigger
                                        add(
                                            DashboardTileItem(
                                                id = "trigger",
                                                title = UiText.get(context, "Триггер лая", "Bark trigger"),
                                                metric = if (trigActive) UiText.get(context, "В фоне", "Active") else UiText.get(context, "Выкл", "Off"),
                                                subtitle = UiText.get(
                                                    context,
                                                    "Срабатываний: ${monitorServiceState.barkTriggers}",
                                                    "Triggers: ${monitorServiceState.barkTriggers}"
                                                ),
                                                tone = if (trigActive) StatusTone.OK else StatusTone.NEUTRAL,
                                                targetTab = SentinelTab.SETTINGS,
                                                targetSection = "trigger"
                                            )
                                        )
                                    }
                                    if (moduleConfig.hygieneEnabled) {
                                        val warns = hygieneEval?.warningCount ?: 0
                                        val recs = hygieneState?.snapshot?.activeRecordingCount ?: 0
                                        add(
                                            DashboardTileItem(
                                                id = "hygiene",
                                                title = UiText.get(context, "Гигиена", "Hygiene"),
                                                metric = if (warns == 0) UiText.get(context, "Чисто", "Clean") else UiText.get(context, "Замечаний: $warns", "Warnings: $warns"),
                                                subtitle = UiText.get(context, "Аудиозаписей: $recs", "Recordings: $recs"),
                                                tone = when {
                                                    recs > 0 -> StatusTone.ALERT
                                                    warns > 0 -> StatusTone.WARN
                                                    else -> StatusTone.OK
                                                },
                                                targetTab = SentinelTab.SETTINGS,
                                                targetSection = "hygiene"
                                            )
                                        )
                                    }
                                    if (moduleConfig.radioPerimeterEnabled) {
                                        val activeRadios = radioEval?.activeRadioCount ?: 0
                                        add(
                                            DashboardTileItem(
                                                id = "radio",
                                                title = UiText.get(context, "Радио-эфир", "Radio"),
                                                metric = UiText.get(context, "Активно: $activeRadios", "Active: $activeRadios"),
                                                subtitle = UiText.get(context, "Чек-лист встречи", "Meeting checklist"),
                                                tone = if (activeRadios == 0) StatusTone.OK else StatusTone.WARN,
                                                targetTab = SentinelTab.NETWORK,
                                                targetSection = "radio"
                                            )
                                        )
                                    }
                                    if (moduleConfig.wirelessAuditEnabled) {
                                        val wSnap = wirelessState?.snapshot
                                        add(
                                            DashboardTileItem(
                                                id = "wireless",
                                                title = "Wi-Fi / BLE",
                                                metric = if (wSnap != null) {
                                                    UiText.get(context, "Проверено", "Scanned")
                                                } else {
                                                    UiText.get(context, "Пассивно", "Passive")
                                                },
                                                subtitle = UiText.get(context, "Трекеры и шифрование", "Trackers & ciphers"),
                                                tone = StatusTone.NEUTRAL,
                                                targetTab = SentinelTab.NETWORK,
                                                targetSection = "wireless"
                                            )
                                        )
                                    }
                                    if (moduleConfig.appAuditEnabled) {
                                        add(
                                            DashboardTileItem(
                                                id = "app_audit",
                                                title = UiText.get(context, "Аудит прав", "App audit"),
                                                metric = if (appAuditReport.elevatedRiskCount > 0) {
                                                    UiText.get(context, "Риск: ${appAuditReport.elevatedRiskCount}", "Risk: ${appAuditReport.elevatedRiskCount}")
                                                } else {
                                                    UiText.get(context, "ОК · ${appAuditReport.totalScanned}", "OK · ${appAuditReport.totalScanned}")
                                                },
                                                subtitle = UiText.get(context, "Сбор × каналы передачи", "Collection × exfiltration"),
                                                tone = if (appAuditReport.elevatedRiskCount > 0) StatusTone.WARN else StatusTone.OK,
                                                targetTab = SentinelTab.SETTINGS,
                                                targetSection = "app_audit"
                                            )
                                        )
                                    }
                                    if (moduleConfig.profileEnabled) {
                                        val p = profileState?.profile
                                        add(
                                            DashboardTileItem(
                                                id = "profile",
                                                title = UiText.get(context, "Устройство", "Device"),
                                                metric = p?.let { "API ${it.apiLevel}" } ?: "Android",
                                                subtitle = p?.deviceName ?: UiText.get(context, "Профиль железа", "Hardware profile"),
                                                tone = if (p?.androidKeystoreAvailable == true) StatusTone.OK else StatusTone.NEUTRAL,
                                                targetTab = SentinelTab.SETTINGS,
                                                targetSection = "profile"
                                            )
                                        )
                                    }
                                    val grantedCount = privacyState.permissions.count { it.requested && it.granted }
                                    val requestedCount = privacyState.permissions.count { it.requested }
                                    add(
                                        DashboardTileItem(
                                            id = "privacy",
                                            title = UiText.get(context, "Приватность", "Privacy"),
                                            metric = if (lockStore.isEnabled) UiText.get(context, "PIN включён", "PIN active") else UiText.get(context, "Без PIN", "No PIN"),
                                            subtitle = UiText.get(context, "Права: $grantedCount/$requestedCount · журнал", "Perms: $grantedCount/$requestedCount · vault"),
                                            tone = if (lockStore.isEnabled) StatusTone.OK else StatusTone.NEUTRAL,
                                            targetTab = SentinelTab.SETTINGS,
                                            targetSection = "privacy"
                                        )
                                    )
                                }

                                val cellModAlerts = (cellularState?.findings?.count { it.severity == CellularRiskAnalyzer.Severity.MODERATE } ?: 0) +
                                    monitorServiceState.cellModerateAlerts
                                val cellLowAlerts = cellularState?.findings?.count { it.severity == CellularRiskAnalyzer.Severity.LOW } ?: 0
                                val hygieneWarnings = hygieneState?.snapshot?.let {
                                    DeviceHygieneEvaluator.evaluate(it, UiText.isRussian(context)).warningCount
                                } ?: 0
                                val trafficLight = PrivacyTrafficLightEvaluator.evaluate(
                                    PrivacyTrafficLightInput(
                                        ultrasonicAlertActive = acousticState?.beaconScan is BeaconScanResult.Detected ||
                                            monitorServiceState.ultrasonicAlerts > 0,
                                        cameraInUseByOtherApp = monitorServiceState.activeCameraIds.isNotEmpty(),
                                        cellularModerateAlerts = cellModAlerts,
                                        cellularLowAlerts = cellLowAlerts,
                                        highRiskAppCount = if (moduleConfig.appAuditEnabled) appAuditReport.elevatedRiskCount else 0,
                                        hygieneWarningCount = hygieneWarnings,
                                        monitorRunning = monitorServiceState.isRunning,
                                        micGranted = micGranted
                                    ),
                                    isRussian = UiText.isRussian(context)
                                )

                                DashboardScreen(
                                    headingFocus = headingFocus,
                                    moduleConfig = moduleConfig,
                                    detailedView = detailedView,
                                    overviewHeaderStyle = overviewHeaderStyle,
                                    quickMaskingActive = (maskingState?.isPlaying == true) || playbackState.isPlaying,
                                    onlineTilesEnabled = monitorConfig.effectiveOnlineTiles(BuildConfig.OFFLINE_ONLY),
                                    monitorRunning = monitorServiceState.isRunning,
                                    trafficLight = trafficLight,
                                    acousticState = acousticState,
                                    mapState = mapState,
                                    tiles = tiles,
                                    onToggleDetailed = toggleDetail,
                                    onOpenSettings = { navigateTo(SentinelTab.SETTINGS) },
                                    activeProfileId = activeProfileId,
                                    autoProfileConfig = autoProfileConfig,
                                    customProfiles = customProfiles,
                                    profileStatusHint = profileApplyStatus,
                                    onApplyProfile = { prof -> applyEnvironmentProfile(prof) },
                                    onToggleAutoProfile = { enabled ->
                                        val next = autoProfileConfig.copy(enabled = enabled, pausedUntilEpochMs = 0L)
                                        autoProfileConfig = next
                                        appProfileStore.saveAutoConfig(next)
                                        if (enabled) {
                                            runAutoProfileCalibration(forceApply = true, overrideConfig = next)
                                        } else {
                                            profileApplyStatus = UiText.get(
                                                context,
                                                "Авто-профиль выключен (ручное управление).",
                                                "Auto profile disabled (manual mode)."
                                            )
                                        }
                                    },
                                    onPauseAutoProfile1h = { pauseAutoProfile1h() },
                                    onResumeAutoProfile = { resumeAutoProfile() },
                                    onSelectAutoDefenseLevel = { level ->
                                        val next = autoProfileConfig.copy(
                                            enabled = true,
                                            applyMode = AutoProfileApplyMode.AUTO_APPLY,
                                            autoAdaptTriggers = true,
                                            defenseLevel = level
                                        )
                                        autoProfileConfig = next
                                        appProfileStore.saveAutoConfig(next)
                                        runAutoProfileCalibration(forceApply = true, overrideConfig = next)
                                    },
                                    onCycleAutoDefenseLevel = {
                                        val nextLevel = if (autoProfileConfig.enabled && autoProfileConfig.autoAdaptTriggers) {
                                            autoProfileConfig.defenseLevel.next()
                                        } else {
                                            AutoTriggerDefenseLevel.BALANCED_MASKING
                                        }
                                        val next = autoProfileConfig.copy(
                                            enabled = true,
                                            applyMode = AutoProfileApplyMode.AUTO_APPLY,
                                            autoAdaptTriggers = true,
                                            defenseLevel = nextLevel
                                        )
                                        autoProfileConfig = next
                                        appProfileStore.saveAutoConfig(next)
                                        runAutoProfileCalibration(forceApply = true, overrideConfig = next)
                                    },
                                    onToggleQuickMasking = {
                                        val isRu = UiText.isRussian(context)
                                        when {
                                            playbackState.isPlaying -> {
                                                TriggerActionExecutor.stopActivePlayback()
                                                recordEvent("AUDIO", UiText.get(isRu, "Быстрая шум-защита остановлена", "Quick noise mask stopped"))
                                            }
                                            maskingState?.isPlaying == true -> {
                                                maskingHandle.ifInitialized { it.stopIfRunning(isRu) }
                                            }
                                            else -> {
                                                TriggerActionExecutor.startOrToggleContinuousNoise(
                                                    MaskingNoiseProfile.SPEECH_SHAPED,
                                                    0.55f,
                                                    UiText.get(isRu, "Речеподобный шум (Обзор)", "Speech-shaped noise (Overview)")
                                                )
                                                recordEvent("AUDIO", UiText.get(isRu, "Запущена быстрая шум-защита с Обзора", "Started quick noise mask from Overview"))
                                            }
                                        }
                                    },
                                    onCalibrateAutoProfileNow = {
                                        runAutoProfileCalibration(forceApply = true)
                                    },
                                    onOpenProfileSettings = {
                                        navigateTo(SentinelTab.SETTINGS, "app_profiles")
                                    },
                                    onOpenPrivacyDashboard = { AppPermissionAuditInspector.openPrivacyDashboard(context) },
                                    onOpenAppAudit = {
                                        navigateTo(SentinelTab.SETTINGS, if (moduleConfig.appAuditEnabled) "app_audit" else "modules")
                                    },
                                    onAcousticPrimaryAction = triggerAcousticPrimary,
                                    onOpenAcousticTab = { navigateTo(SentinelTab.AUDIO, "acoustic") },
                                    onOpenSpectrumJournal = {
                                        updateJournalPrefs(
                                            journalPrefs
                                                .toggleCategoryHidden(JournalCategoryFilter.SPECTRUM, hide = false)
                                                .copy(selectedCategory = JournalCategoryFilter.SPECTRUM)
                                        )
                                        navigateTo(SentinelTab.JOURNAL)
                                    },
                                    onMapRequestFix = triggerMapFix,
                                    onMapLoadRoom = {
                                        if (moduleConfig.mapLayerEnabled) {
                                            mapHandle.get().loadCachedTowersFromRoom(unlocked, UiText.isRussian(context))
                                        }
                                    },
                                    onOpenMapTab = { navigateTo(SentinelTab.NETWORK, "map") },
                                    onTileClick = { tile -> navigateTo(tile.targetTab, tile.targetSection) },
                                    cardOrder = cardOrder.forTab(ReorderableTab.OVERVIEW),
                                    showInlineReorderButtons = cardOrder.showInlineReorderButtons,
                                    onMoveCardUp = { id -> moveCardUp(ReorderableTab.OVERVIEW, id) },
                                    onMoveCardDown = { id -> moveCardDown(ReorderableTab.OVERVIEW, id) },
                                    movableTargetsForCard = { id -> cardOrder.movableTargetsFor(ReorderableTab.OVERVIEW, id) },
                                    onMoveCardToTab = { id, dest -> moveCardToTab(ReorderableTab.OVERVIEW, dest, id) },
                                    isCardCollapsed = { id -> cardOrder.isCollapsed(ReorderableTab.OVERVIEW, id) },
                                    onToggleCardCollapsed = { id -> toggleCardCollapsed(ReorderableTab.OVERVIEW, id) },
                                    searchQuery = overviewSearchQuery,
                                    onSearchQueryChange = { overviewSearchQuery = it },
                                    otherTabSearchHits = TabSearchEngine.searchOtherTabs(
                                        query = overviewSearchQuery,
                                        currentTab = ReorderableTab.OVERVIEW,
                                        config = cardOrder,
                                        visibleByTab = visibleCardIdsByTab
                                    ),
                                    onSelectOtherTabHit = jumpToSearchHit,
                                    extraCardVisible = ::isCrossTabCardVisible,
                                    extraCardContent = { id -> RenderCrossTabCard(id) }
                                )
                            }

                            SentinelTab.AUDIO -> {
                                if (!moduleConfig.acousticEnabled && !moduleConfig.audioMaskingEnabled && !moduleConfig.acousticTriggerEnabled) {
                                    Card(Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                UiText.get(context, "Аудиомодули выключены", "Audio modules disabled"),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Button(
                                                onClick = { navigateTo(SentinelTab.SETTINGS, "modules") },
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            ) {
                                                Text(UiText.get(context, "Включить в настройках", "Enable in Settings"))
                                            }
                                        }
                                    }
                                }
                                val allAudioOrder = cardOrder.forTab(ReorderableTab.AUDIO).filter(::isCrossTabCardVisible)
                                TabSearchBar(
                                    query = audioSearchQuery,
                                    onQueryChange = { audioSearchQuery = it },
                                    placeholder = UiText.get(
                                        context,
                                        "Поиск по Звуку (водопад, шум, лай, комната…)",
                                        "Search Audio (waterfall, noise, bark, room…)"
                                    )
                                )
                                val audioOrder = if (audioSearchQuery.isBlank()) {
                                    allAudioOrder
                                } else {
                                    allAudioOrder.filter { id ->
                                        TabSearchEngine.matchesCard(ReorderableTab.AUDIO, id, audioSearchQuery)
                                    }
                                }
                                TabSearchFeedbackSection(
                                    query = audioSearchQuery,
                                    currentTabHasMatches = audioOrder.isNotEmpty(),
                                    otherTabHits = TabSearchEngine.searchOtherTabs(
                                        query = audioSearchQuery,
                                        currentTab = ReorderableTab.AUDIO,
                                        config = cardOrder,
                                        visibleByTab = visibleCardIdsByTab
                                    ),
                                    onClearQuery = { audioSearchQuery = "" },
                                    onSelectOtherHit = jumpToSearchHit
                                )
                                audioOrder.forEachIndexed { idx, cardId ->
                                    ReorderableCardSlot(
                                        showControls = cardOrder.showInlineReorderButtons,
                                        title = CardOrderConfig.cardTitle(ReorderableTab.AUDIO, cardId, isRussianNow),
                                        canMoveUp = idx > 0,
                                        canMoveDown = idx < audioOrder.lastIndex,
                                        onMoveUp = { moveCardUp(ReorderableTab.AUDIO, cardId) },
                                        onMoveDown = { moveCardDown(ReorderableTab.AUDIO, cardId) },
                                        movableTargets = cardOrder.movableTargetsFor(ReorderableTab.AUDIO, cardId),
                                        onMoveToTab = { dest -> moveCardToTab(ReorderableTab.AUDIO, dest, cardId) },
                                        isCollapsed = cardOrder.isCollapsed(ReorderableTab.AUDIO, cardId),
                                        onToggleCollapse = { toggleCardCollapsed(ReorderableTab.AUDIO, cardId) },
                                        modifier = Modifier.onGloballyPositioned { sectionOffsets[cardId] = it.positionInParent().y.roundToInt() }
                                    ) {
                                        RenderCrossTabCard(cardId)
                                    }
                                }
                            }

                            SentinelTab.NETWORK -> {
                                if (netChips.isEmpty()) {
                                    Card(Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                UiText.get(context, "Сетевые модули и карта выключены", "Network & map modules disabled"),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Button(
                                                onClick = { navigateTo(SentinelTab.SETTINGS, "modules") },
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            ) {
                                                Text(UiText.get(context, "Включить в настройках", "Enable in Settings"))
                                            }
                                        }
                                    }
                                }
                                val allNetworkOrder = cardOrder.forTab(ReorderableTab.NETWORK).filter(::isCrossTabCardVisible)
                                if (!isLandscapeLayout || landscapeNetworkSearchExpanded || networkSearchQuery.isNotBlank()) {
                                    TabSearchBar(
                                        query = networkSearchQuery,
                                        onQueryChange = { networkSearchQuery = it },
                                        placeholder = UiText.get(
                                            context,
                                            "Поиск по Сети (карта, БС, роутер, VPN, Wi-Fi…)",
                                            "Search Network (map, cell, router, VPN, Wi-Fi…)"
                                        )
                                    )
                                }
                                val networkOrder = if (networkSearchQuery.isBlank()) {
                                    allNetworkOrder
                                } else {
                                    allNetworkOrder.filter { id ->
                                        TabSearchEngine.matchesCard(ReorderableTab.NETWORK, id, networkSearchQuery)
                                    }
                                }
                                TabSearchFeedbackSection(
                                    query = networkSearchQuery,
                                    currentTabHasMatches = networkOrder.isNotEmpty(),
                                    otherTabHits = TabSearchEngine.searchOtherTabs(
                                        query = networkSearchQuery,
                                        currentTab = ReorderableTab.NETWORK,
                                        config = cardOrder,
                                        visibleByTab = visibleCardIdsByTab
                                    ),
                                    onClearQuery = { networkSearchQuery = "" },
                                    onSelectOtherHit = jumpToSearchHit
                                )
                                networkOrder.forEachIndexed { idx, cardId ->
                                    ReorderableCardSlot(
                                        showControls = cardOrder.showInlineReorderButtons,
                                        title = CardOrderConfig.cardTitle(ReorderableTab.NETWORK, cardId, isRussianNow),
                                        canMoveUp = idx > 0,
                                        canMoveDown = idx < networkOrder.lastIndex,
                                        onMoveUp = { moveCardUp(ReorderableTab.NETWORK, cardId) },
                                        onMoveDown = { moveCardDown(ReorderableTab.NETWORK, cardId) },
                                        movableTargets = cardOrder.movableTargetsFor(ReorderableTab.NETWORK, cardId),
                                        onMoveToTab = { dest -> moveCardToTab(ReorderableTab.NETWORK, dest, cardId) },
                                        isCollapsed = cardOrder.isCollapsed(ReorderableTab.NETWORK, cardId),
                                        onToggleCollapse = { toggleCardCollapsed(ReorderableTab.NETWORK, cardId) },
                                        modifier = Modifier.onGloballyPositioned { sectionOffsets[cardId] = it.positionInParent().y.roundToInt() }
                                    ) {
                                        RenderCrossTabCard(cardId)
                                    }
                                }
                            }

                            SentinelTab.JOURNAL -> {
                                JournalScreen(
                                    events = privacyState.journalEvents,
                                    journalStatus = privacyState.journalStatus,
                                    pinBoundJournal = pinBoundJournal,
                                    journalPrefs = journalPrefs,
                                    exportStatus = exportStatus,
                                    onSelectCategory = { cat -> updateJournalPrefs(journalPrefs.copy(selectedCategory = cat)) },
                                    onOpenJournalSettings = { navigateTo(SentinelTab.SETTINGS, "journal_prefs") },
                                    onExportReport = {
                                        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                        reportExporter.launch("sentinel-report-$stamp.md")
                                    },
                                    onCopyReport = {
                                        if (unlocked) {
                                            val isRussian = UiText.isRussian(context)
                                            val markdown = buildRedactedReportMarkdown(isRussian)
                                            val copied = SensitiveClipboard.copySensitive(
                                                context = context,
                                                label = "Sentinel Redacted Report",
                                                text = markdown
                                            )
                                            exportStatus = if (copied) {
                                                UiText.get(isRussian, "Обезличенный отчёт скопирован с меткой EXTRA_IS_SENSITIVE.", "Redacted report copied with EXTRA_IS_SENSITIVE flag.")
                                            } else {
                                                UiText.get(isRussian, "Не удалось получить доступ к буферу обмена.", "Could not access clipboard.")
                                            }
                                            if (copied) {
                                                recordEvent("EXPORT", UiText.get(isRussian, "Обезличенный отчёт скопирован в защищённый буфер", "Redacted report copied to sensitive clipboard"))
                                            }
                                        }
                                    },
                                    onCopySingleEvent = { ev ->
                                        if (unlocked) {
                                            val isRu = UiText.isRussian(context)
                                            val parsed = JournalEventContextCodec.parse(ev.message)
                                            val locPart = parsed.geoPoint?.let { " | ${it.formatCoordinates()}" } ?: ""
                                            val cellPart = parsed.cellRef?.let { " | ${it.shortLabel()}" } ?: ""
                                            val text = "[${ev.category}] ${parsed.cleanMessage}$locPart$cellPart"
                                            val ok = SensitiveClipboard.copySensitive(context, "Sentinel Event", text)
                                            exportStatus = if (ok) {
                                                UiText.get(isRu, "Запись скопирована с EXTRA_IS_SENSITIVE.", "Entry copied with EXTRA_IS_SENSITIVE.")
                                            } else {
                                                UiText.get(isRu, "Не удалось скопировать запись.", "Could not copy entry.")
                                            }
                                        }
                                    },
                                    onJumpToEventSection = { target ->
                                        when (target) {
                                            "acoustic", "masking", "room_check" -> navigateTo(SentinelTab.AUDIO, target)
                                            "cellular", "network", "map", "radio", "wireless", "nearby_devices" -> navigateTo(SentinelTab.NETWORK, target)
                                            "trigger", "trigger_us", "trigger_peak", "monitoring", "hygiene", "modules", "api_keys", "cell_blacklist", "offline_storage", "app_audit", "privacy" -> navigateTo(SentinelTab.SETTINGS, target)
                                            else -> navigateTo(SentinelTab.SETTINGS, "privacy")
                                        }
                                    },
                                    onShowEventOnMap = { pin ->
                                        if (moduleConfig.mapLayerEnabled) {
                                            mapHandle.get().focusJournalEventPin(pin, UiText.isRussian(context))
                                        }
                                        navigateTo(SentinelTab.NETWORK, "map")
                                    },
                                    mapProvider = mapState?.provider ?: MapProvider.OPEN_STREET_MAP,
                                    onlineTilesEnabled = !BuildConfig.OFFLINE_ONLY,
                                    onClearJournalEntries = {
                                        if (unlocked) {
                                            val ticket = lockSession.ticket()
                                            val eventLogger = lockSession.logger(baseLogger)
                                            privacy.clearJournal(
                                                unlocked = unlocked,
                                                isRussian = UiText.isRussian(context),
                                                isSessionValid = { unlocked && lockSession.accepts(ticket) },
                                                clearEntries = { withContext(Dispatchers.IO) { eventLogger.clearEntries() } }
                                            )
                                        }
                                    },
                                    onResetJournalFilters = {
                                        journalPrefs = journalPrefsStore.resetDefaults()
                                    }
                                )
                            }

                            SentinelTab.SETTINGS -> {
                                LaunchedEffect(selectedSettingsCategory, cellularState?.cachedTowerCount) {
                                    offlineCacheStats = withContext(Dispatchers.IO) {
                                        offlineTileStore.computeStats(cellularState?.cachedTowerCount ?: 0)
                                    }
                                }
                                val allVisibleSettings = cardOrder.forTab(ReorderableTab.SETTINGS).filter { id ->
                                    when (id) {
                                        "trigger" -> moduleConfig.acousticTriggerEnabled
                                        "api_keys" -> !BuildConfig.OFFLINE_ONLY
                                        "cell_blacklist" -> moduleConfig.cellularEnabled && cellularState != null
                                        "profile" -> moduleConfig.profileEnabled && profileState != null
                                        "hygiene" -> moduleConfig.hygieneEnabled && hygieneState != null
                                        "app_audit" -> moduleConfig.appAuditEnabled
                                        else -> true
                                    }
                                }
                                SettingsCategoryDirectory(
                                    useCategorizedMode = useCategorizedSettings,
                                    selectedCategory = selectedSettingsCategory,
                                    availableCardIds = allVisibleSettings.toSet(),
                                    onToggleCategorizedMode = { catMode ->
                                        useCategorizedSettings = catMode
                                        if (!catMode) selectedSettingsCategory = null
                                    },
                                    onSelectCategory = { selectedSettingsCategory = it },
                                    onJumpToCard = { cardId -> navigateTo(SentinelTab.SETTINGS, cardId) }
                                )
                                val settingsOrder = if (useCategorizedSettings) {
                                    val cat = selectedSettingsCategory
                                    if (cat == null) emptyList() else allVisibleSettings.filter { it in cat.cardIds }
                                } else {
                                    allVisibleSettings
                                }
                                settingsOrder.forEachIndexed { idx, cardId ->
                                    ReorderableCardSlot(
                                        showControls = cardOrder.showInlineReorderButtons,
                                        title = CardOrderConfig.cardTitle(ReorderableTab.SETTINGS, cardId, isRussianNow),
                                        canMoveUp = idx > 0,
                                        canMoveDown = idx < settingsOrder.lastIndex,
                                        onMoveUp = { moveCardUp(ReorderableTab.SETTINGS, cardId) },
                                        onMoveDown = { moveCardDown(ReorderableTab.SETTINGS, cardId) },
                                        isCollapsed = cardOrder.isCollapsed(ReorderableTab.SETTINGS, cardId),
                                        onToggleCollapse = { toggleCardCollapsed(ReorderableTab.SETTINGS, cardId) },
                                        modifier = Modifier.onGloballyPositioned { sectionOffsets[cardId] = it.positionInParent().y.roundToInt() }
                                    ) {
                                        when (cardId) {
                                            "app_profiles" -> AppProfilesCard(
                                                activeProfileId = activeProfileId,
                                                customProfiles = customProfiles,
                                                autoProfileConfig = autoProfileConfig,
                                                statusMessage = profileApplyStatus,
                                                selfTestReport = triggerSelfTestReport,
                                                roomCalibSecondsLeft = roomCalibSecondsLeft,
                                                roomCalibResult = roomCalibResult,
                                                onApplyProfile = { prof ->
                                                    if (autoProfileConfig.enabled) {
                                                        val disabled = autoProfileConfig.copy(enabled = false, pausedUntilEpochMs = 0L)
                                                        autoProfileConfig = disabled
                                                        appProfileStore.saveAutoConfig(disabled)
                                                    }
                                                    applyEnvironmentProfile(prof)
                                                },
                                                onUpdateAutoProfileConfig = { next ->
                                                    val prev = autoProfileConfig
                                                    autoProfileConfig = next
                                                    appProfileStore.saveAutoConfig(next)
                                                    if (next.enabled && (
                                                            !prev.enabled ||
                                                                prev.defenseLevel != next.defenseLevel ||
                                                                prev.autoAdaptTriggers != next.autoAdaptTriggers ||
                                                                prev.preferredUltrasonicNoise != next.preferredUltrasonicNoise ||
                                                                prev.barkPolicy != next.barkPolicy ||
                                                                prev.preserveManualReactionTuning != next.preserveManualReactionTuning ||
                                                                prev.adaptUltrasonicQualification != next.adaptUltrasonicQualification ||
                                                                prev.autoAntiSpamLiftEnabled != next.autoAntiSpamLiftEnabled ||
                                                                prev.zeroTrustWifi != next.zeroTrustWifi ||
                                                                prev.nightStartHour != next.nightStartHour ||
                                                                prev.nightEndHour != next.nightEndHour ||
                                                                prev.nightReactionMode != next.nightReactionMode
                                                            )
                                                    ) {
                                                        runAutoProfileCalibration(forceApply = true, overrideConfig = next)
                                                    }
                                                },
                                                onCalibrateAutoProfileNow = {
                                                    runAutoProfileCalibration(forceApply = true)
                                                },
                                                onStart10sTriggerCalibration = {
                                                    start10sRoomTriggerCalibration()
                                                },
                                                onIgnoreDetectedRoomHums = { freqs ->
                                                    ignoreDetectedRoomHums(freqs)
                                                },
                                                onPauseAutoProfile1h = { pauseAutoProfile1h() },
                                                onResumeAutoProfile = { resumeAutoProfile() },
                                                onMarkCurrentWifiZone = { zone -> markCurrentWifiZone(zone) },
                                                onRemoveTrustedWifi = { hash -> removeTrustedWifiZone(hash) },
                                                onRunTriggerSelfTest = { runTriggerSelfTestNow() },
                                                onOpenBatterySettings = {
                                                    runCatching {
                                                        val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                                            Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                        } else {
                                                            Intent(android.provider.Settings.ACTION_SETTINGS)
                                                        }
                                                        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                                    }
                                                },
                                                onRequestExportProfileBackup = { passChars ->
                                                    pendingProfileExportPassphrase?.fill('\u0000')
                                                    pendingProfileExportPassphrase = passChars
                                                    profileBackupExporter.launch("sentinel-profiles.sprofile")
                                                },
                                                onRequestImportProfileBackup = {
                                                    profileBackupImporter.launch(arrayOf("*/*"))
                                                },
                                                onSaveCustomProfile = { customName ->
                                                    val isRu = UiText.isRussian(context)
                                                    val cellAuto = cellularState?.autoVerifyConfig
                                                        ?: CellVerificationPolicyStore(context).loadAutoVerify()
                                                    val cellBl = cellularState?.blacklistRules
                                                        ?: CellVerificationPolicyStore(context).loadBlacklistRules()
                                                    val saved = AppEnvironmentProfileCatalog.captureCustom(
                                                        id = "custom_${System.currentTimeMillis()}",
                                                        name = customName,
                                                        monitor = monitorConfig,
                                                        autoVerify = cellAuto,
                                                        blacklist = cellBl,
                                                        offlineStorage = offlineStorageConfig,
                                                        discreet = discreetConfig
                                                    )
                                                    customProfiles = appProfileStore.saveCustomProfile(saved)
                                                    activeProfileId = saved.id
                                                    profileApplyStatus = UiText.get(
                                                        isRu,
                                                        "Сохранён пользовательский профиль «$customName».",
                                                        "Saved custom profile “$customName”."
                                                    )
                                                },
                                                onDeleteCustomProfile = { id ->
                                                    customProfiles = appProfileStore.deleteCustomProfile(id)
                                                    activeProfileId = appProfileStore.loadActiveProfileId()
                                                }
                                            )
                                            "appearance" -> AppearanceAndBehaviorCard(
                                    themeMode = themeMode,
                                    palette = colorPalette,
                                    detailedView = detailedView,
                                    overviewHeaderStyle = overviewHeaderStyle,
                                    neighborSpoilerThreshold = storageLimits.neighborCellSpoilerThreshold,
                                    onSelectThemeMode = selectThemeMode,
                                    onSelectPalette = selectPalette,
                                    onDetailedViewChanged = setDetailed,
                                    onSelectOverviewHeaderStyle = selectOverviewHeaderStyle,
                                    onSelectNeighborSpoiler = { threshold ->
                                        val next = storageLimits.copy(neighborCellSpoilerThreshold = threshold)
                                        storageLimitsStore.save(next)
                                        storageLimits = next
                                    },
                                    onResetAppearance = {
                                        selectThemeMode(SentinelThemeMode.SYSTEM)
                                        selectPalette(SentinelPalette.AMOLED_COBALT)
                                        selectOverviewHeaderStyle(OverviewHeaderStyle.TACTICAL_BAR)
                                        setDetailed(false)
                                        val next = storageLimits.copy(
                                            neighborCellSpoilerThreshold = StorageBudgetCatalog.DEFAULT_NEIGHBOR_SPOILER_THRESHOLD
                                        )
                                        storageLimitsStore.save(next)
                                        storageLimits = next
                                    }
                                )
                                            "discreet_mode" -> DiscreetModeCard(
                                                config = discreetConfig,
                                                onUpdate = { next ->
                                                    discreetConfig = next
                                                    discreetModeStore.save(next)
                                                },
                                                onReset = {
                                                    discreetConfig = discreetModeStore.resetDefaults()
                                                }
                                            )
                                            "offline_storage" -> OfflineStorageAndPositioningCard(
                                                config = offlineStorageConfig,
                                                stats = offlineCacheStats,
                                                statusMessage = offlineStorageStatus,
                                                offlineOnly = BuildConfig.OFFLINE_ONLY,
                                                onUpdate = { next ->
                                                    offlineStorageConfig = next
                                                    offlineStorageStore.save(next)
                                                },
                                                onPreloadCurrentArea = {
                                                    val fix = mapState?.currentLocationPin
                                                        ?: mapState?.pins?.lastOrNull()
                                                    if (fix == null) {
                                                        offlineStorageStatus = UiText.get(
                                                            context,
                                                            "Сначала получите точку на карте (GPS или триангуляция БС).",
                                                            "Get a map position first (GPS or cell triangulation)."
                                                        )
                                                    } else {
                                                        offlineStorageStatus = UiText.get(context, "Сохранение тайлов района офлайн…", "Caching map area offline…")
                                                        scope.launch {
                                                            val saved = MapTileLoader.preloadArea(
                                                                lat = fix.latitude,
                                                                lon = fix.longitude,
                                                                minZoom = offlineStorageConfig.safePreloadMinZoom,
                                                                maxZoom = offlineStorageConfig.safePreloadMaxZoom,
                                                                darkTheme = darkTheme,
                                                                provider = mapState?.provider ?: MapProvider.OPEN_STREET_MAP,
                                                                onlineAllowed = monitorConfig.effectiveOnlineTiles(BuildConfig.OFFLINE_ONLY)
                                                            )
                                                            offlineCacheStats = withContext(Dispatchers.IO) {
                                                                offlineTileStore.computeStats(cellularState?.cachedTowerCount ?: 0)
                                                            }
                                                            offlineStorageStatus = UiText.get(
                                                                context,
                                                                "Сохранено тайлов района: $saved",
                                                                "Cached area tiles: $saved"
                                                            )
                                                        }
                                                    }
                                                },
                                                onImportMbtiles = {
                                                    mbtilesImporter.launch(arrayOf("application/octet-stream", "application/x-sqlite3", "*/*"))
                                                },
                                                onClearMapCache = {
                                                    scope.launch(Dispatchers.IO) {
                                                        offlineTileStore.clearAll()
                                                        MapTileLoader.clearCache()
                                                        val updated = offlineTileStore.computeStats(cellularState?.cachedTowerCount ?: 0)
                                                        withContext(Dispatchers.Main) {
                                                            offlineCacheStats = updated
                                                            offlineStorageStatus = UiText.get(context, "Дисковый кэш карт очищен.", "Offline map cache cleared.")
                                                        }
                                                    }
                                                },
                                                onReset = {
                                                    offlineStorageConfig = offlineStorageStore.resetDefaults()
                                                    offlineStorageStatus = UiText.get(context, "Настройки офлайн-кэша сброшены.", "Offline storage settings reset.")
                                                }
                                            )
                                            "monitoring" -> BackgroundMonitoringCard(
                                    monitorConfig = monitorConfig,
                                    serviceState = monitorServiceState,
                                    onUpdateConfig = { next ->
                                        val sourceChanged = monitorConfig.micCaptureSource != next.micCaptureSource
                                        if (monitorConfig.backgroundMonitoringEnabled && !next.backgroundMonitoringEnabled && monitorServiceState.isRunning) {
                                            SentinelMonitorService.stop(context)
                                        }
                                        if (!monitorConfig.backgroundMonitoringEnabled && next.backgroundMonitoringEnabled) {
                                            userPausedAudioInSession = false
                                        }
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                        if (sourceChanged && next.backgroundMonitoringEnabled && monitorServiceState.isRunning) {
                                            SentinelMonitorService.start(context)
                                        }
                                    },
                                    onRequestAllPermissions = requestAllAppPermissions,
                                    onToggleServiceRunning = toggleBackgroundMonitor,
                                    onOpenAirplaneSettings = {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }
                                    },
                                    onResetMonitoring = {
                                        userPausedAudioInSession = false
                                        val next = monitorConfig.copy(
                                            autoStartSpectrumOnMicGrant = true,
                                            backgroundMonitoringEnabled = true,
                                            spectrumJournalIntervalSeconds = 15,
                                            spectrumJournalTiming = FlexibleTimingSpec.fromSeconds(15),
                                            notificationsEnabled = true,
                                            cameraAlertsNotify = true,
                                            cellAlertsNotify = true,
                                            alertPopupMode = AlertPopupMode.BACKGROUND_ONLY,
                                            alertAirplaneShortcut = true,
                                            alertMusicShortcut = true,
                                            onlineMapTilesEnabled = true,
                                            micCaptureSource = AudioCaptureSourcePreference.AUTO_UNPROCESSED,
                                            startupPermissions = StartupPermissionConfig.Defaults
                                        )
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                        if (monitorServiceState.isRunning) {
                                            SentinelMonitorService.start(context)
                                        }
                                    }
                                )
                                            "trigger_us" -> ReactionTriggerCard(
                                    title = UiText.get(context, "Триггер: прослушка / УЗ-маяк (>= 17,5 кГц)", "Trigger: surveillance / US beacon (>= 17.5 kHz)"),
                                    subtitle = UiText.get(
                                        context,
                                        "Отдельный сценарий при обнаружении высокочастотного маяка или признака прослушки.",
                                        "Dedicated reaction when an ultrasonic beacon or surveillance signal is detected."
                                    ),
                                    helpTopicId = "trigger_us",
                                    enabled = monitorConfig.ultrasonicTrigger.enabled,
                                    notifyOnTrigger = monitorConfig.ultrasonicTrigger.notifyOnTrigger,
                                    alertCount = monitorServiceState.ultrasonicAlerts,
                                    cooldownTiming = monitorConfig.ultrasonicTrigger.cooldownTiming,
                                    ultrasonicFilterConfig = monitorConfig.ultrasonicTrigger,
                                    suppressedElectronicsHumCount = monitorServiceState.suppressedElectronicsHumCount,
                                    suppressedIgnoredBeaconCount = monitorServiceState.suppressedIgnoredBeaconCount,
                                    reaction = monitorConfig.ultrasonicTrigger.reaction,
                                    playbackState = playbackState,
                                    onEnabledChanged = { en ->
                                        val next = monitorConfig.copy(ultrasonicTrigger = monitorConfig.ultrasonicTrigger.copy(enabled = en))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onNotifyChanged = { notify ->
                                        val next = monitorConfig.copy(ultrasonicTrigger = monitorConfig.ultrasonicTrigger.copy(notifyOnTrigger = notify))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onUltrasonicFilterChanged = { updatedUs ->
                                        val next = monitorConfig.copy(ultrasonicTrigger = updatedUs)
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onCooldownTimingChanged = { spec ->
                                        val next = monitorConfig.copy(ultrasonicTrigger = monitorConfig.ultrasonicTrigger.withCooldownTiming(spec))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onReactionChanged = { r ->
                                        val next = monitorConfig.copy(ultrasonicTrigger = monitorConfig.ultrasonicTrigger.copy(reaction = r))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onTestReaction = { runReactionTest(monitorConfig.ultrasonicTrigger.reaction) },
                                    onToggleContinuousPlayback = { toggleContinuousReaction(monitorConfig.ultrasonicTrigger.reaction) },
                                    onResetCard = {
                                        TriggerActionExecutor.stopActivePlayback()
                                        val next = monitorConfig.copy(ultrasonicTrigger = UltrasonicTriggerConfig.Defaults)
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    }
                                )
                                            "trigger_peak" -> ReactionTriggerCard(
                                    title = UiText.get(context, "Триггер: пик шума / голоса (спектр)", "Trigger: noise / voice peak (spectrum)"),
                                    subtitle = UiText.get(
                                        context,
                                        "Отдельный сценарий при превышении общего порога громкости в комнате (не смешивается с лаем и УЗ).",
                                        "Dedicated reaction when broadband room sound exceeds threshold (independent from bark & US)."
                                    ),
                                    helpTopicId = "trigger_peak",
                                    enabled = monitorConfig.spectrumPeakTrigger.enabled,
                                    notifyOnTrigger = monitorConfig.spectrumPeakTrigger.notifyOnTrigger,
                                    alertCount = monitorServiceState.spectrumAlerts,
                                    cooldownTiming = monitorConfig.spectrumPeakTrigger.cooldownTiming,
                                    thresholdDbfs = monitorConfig.spectrumPeakTrigger.thresholdDbfs,
                                    reaction = monitorConfig.spectrumPeakTrigger.reaction,
                                    playbackState = playbackState,
                                    onEnabledChanged = { en ->
                                        val next = monitorConfig.copy(spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.copy(enabled = en))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onNotifyChanged = { notify ->
                                        val next = monitorConfig.copy(spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.copy(notifyOnTrigger = notify))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onThresholdChanged = { dbfs ->
                                        val next = monitorConfig.copy(spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.copy(thresholdDbfs = dbfs))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onCooldownTimingChanged = { spec ->
                                        val next = monitorConfig.copy(spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.withCooldownTiming(spec))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onReactionChanged = { r ->
                                        val next = monitorConfig.copy(spectrumPeakTrigger = monitorConfig.spectrumPeakTrigger.copy(reaction = r))
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    },
                                    onTestReaction = { runReactionTest(monitorConfig.spectrumPeakTrigger.reaction) },
                                    onToggleContinuousPlayback = { toggleContinuousReaction(monitorConfig.spectrumPeakTrigger.reaction) },
                                    onResetCard = {
                                        TriggerActionExecutor.stopActivePlayback()
                                        val next = monitorConfig.copy(spectrumPeakTrigger = SpectrumPeakTriggerConfig.Defaults)
                                        monitorConfig = next
                                        monitorConfigStore.saveMonitor(next)
                                    }
                                )
                                            "trigger" -> if (moduleConfig.acousticTriggerEnabled) {
                                                AcousticTriggerScreen(
                                                    config = triggerConfig,
                                                    monitorConfig = monitorConfig,
                                                    serviceState = monitorServiceState,
                                                    playbackState = playbackState,
                                                    onUpdateConfig = { next ->
                                                        triggerConfig = next
                                                        monitorConfigStore.saveTrigger(next)
                                                    },
                                                    onToggleMonitorBarkInBackground = { enabled ->
                                                        val next = monitorConfig.copy(monitorBarkTrigger = enabled)
                                                        monitorConfig = next
                                                        monitorConfigStore.saveMonitor(next)
                                                    },
                                                    onToggleServiceRunning = toggleBackgroundMonitor,
                                                    onTestResponseTone = {
                                                        if (playbackState.isPlaying) {
                                                            TriggerActionExecutor.stopActivePlayback()
                                                        } else {
                                                            val cfg = triggerConfig
                                                            val durMs = cfg.resolveDurationMs()
                                                            val lbl = cfg.responseMode.label(UiText.isRussian(context))
                                                            when (cfg.responseMode) {
                                                                TriggerResponseMode.NOTIFY_ONLY -> Unit
                                                                TriggerResponseMode.EXTERNAL_MEDIA_APP -> {
                                                                    scope.launch(Dispatchers.Default) {
                                                                        TriggerActionExecutor.launchMediaTarget(context, cfg.mediaTarget, focusApp = cfg.focusMediaApp)
                                                                    }
                                                                }
                                                                TriggerResponseMode.MASKING_PINK_NOISE -> {
                                                                    TriggerActionExecutor.launchManagedPlayback(isInfinite = durMs <= 0, label = lbl) {
                                                                        TriggerActionExecutor.playMaskingBurstBlocking(
                                                                            MaskingNoiseProfile.PINK,
                                                                            durMs,
                                                                            cfg.safeVolumeFraction
                                                                        )
                                                                    }
                                                                }
                                                                else -> {
                                                                    TriggerActionExecutor.launchManagedPlayback(isInfinite = durMs <= 0, label = lbl) {
                                                                        TriggerActionExecutor.playToneBlocking(
                                                                            mode = cfg.responseMode,
                                                                            highFreqHz = cfg.safeHighFreqHz,
                                                                            waveform = cfg.hfWaveform,
                                                                            durationMs = durMs,
                                                                            volumeFraction = cfg.safeVolumeFraction
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onToggleContinuousPlayback = {
                                                        val cfg = triggerConfig
                                                        val lbl = cfg.responseMode.label(UiText.isRussian(context))
                                                        when (cfg.responseMode) {
                                                            TriggerResponseMode.MASKING_PINK_NOISE ->
                                                                TriggerActionExecutor.startOrToggleContinuousNoise(MaskingNoiseProfile.PINK, cfg.safeVolumeFraction, lbl)
                                                            TriggerResponseMode.AUDIBLE_DETERRENT,
                                                            TriggerResponseMode.HIGH_FREQ_TONE ->
                                                                TriggerActionExecutor.startOrToggleContinuousTone(
                                                                    mode = cfg.responseMode,
                                                                    highFreqHz = cfg.safeHighFreqHz,
                                                                    waveform = cfg.hfWaveform,
                                                                    volumeFraction = cfg.safeVolumeFraction,
                                                                    label = lbl
                                                                )
                                                            else -> Unit
                                                        }
                                                    },
                                                    onResetTrigger = {
                                                        TriggerActionExecutor.stopActivePlayback()
                                                        triggerConfig = monitorConfigStore.resetTrigger()
                                                    }
                                                )
                                            }
                                            "api_keys" -> if (!BuildConfig.OFFLINE_ONLY) {
                                                val activeOcidKey = cellularState?.openCellIdKey ?: cachedPersistedApiKeys.openCellIdKey
                                                val activeUnwiredKey = cellularState?.unwiredLabsToken ?: cachedPersistedApiKeys.unwiredLabsToken
                                                val activeMapKey = mapState?.userProviderApiKey ?: cachedPersistedApiKeys.mapProviderApiKey
                                                ProviderKeysCard(
                                                    openCellIdKey = activeOcidKey,
                                                    unwiredLabsToken = activeUnwiredKey,
                                                    mapProviderApiKey = activeMapKey,
                                                    openCellIdEnabled = moduleConfig.isEffectivelyEnabled(SentinelModule.OPEN_CELL_ID),
                                                    retentionConfig = apiKeyRetention,
                                                    loadStatus = apiKeyLoadStatus,
                                                    backupStatus = apiKeyBackupStatus,
                                                    onOpenCellIdKeyChanged = { key ->
                                                        if (moduleConfig.cellularEnabled && cellularState != null) {
                                                            cellularHandle.get().onOpenCellIdKeyChanged(key)
                                                        } else if (apiKeyRetention.persistAcrossUpdates) {
                                                            asyncApiKeyStore.updateDebounced { it.copy(openCellIdKey = key) }
                                                        }
                                                    },
                                                    onUnwiredLabsTokenChanged = { token ->
                                                        if (moduleConfig.cellularEnabled && cellularState != null) {
                                                            cellularHandle.get().onUnwiredLabsTokenChanged(token)
                                                        } else if (apiKeyRetention.persistAcrossUpdates) {
                                                            asyncApiKeyStore.updateDebounced { it.copy(unwiredLabsToken = token) }
                                                        }
                                                    },
                                                    onMapProviderApiKeyChanged = { key ->
                                                        if (moduleConfig.mapLayerEnabled) {
                                                            mapHandle.get().onUserProviderApiKeyChanged(key)
                                                        } else if (apiKeyRetention.persistAcrossUpdates) {
                                                            asyncApiKeyStore.updateDebounced { it.copy(mapProviderApiKey = key) }
                                                        }
                                                    },
                                                    onRetentionConfigChanged = { updated ->
                                                        val wasPersist = apiKeyRetention.persistAcrossUpdates
                                                        apiKeyRetention = updated
                                                        apiKeyRetentionStore.save(updated)
                                                        if (wasPersist && !updated.persistAcrossUpdates) {
                                                            asyncApiKeyStore.clearAsync()
                                                            apiKeyBackupStatus = UiText.get(
                                                                context,
                                                                "Хранение на диске отключено: зашифрованный файл удалён, ключи только в ОЗУ.",
                                                                "Disk persistence disabled: encrypted file cleared, keys remain in RAM only."
                                                            )
                                                        } else if (!wasPersist && updated.persistAcrossUpdates) {
                                                            val snapshot = StoredApiKeys(
                                                                openCellIdKey = activeOcidKey,
                                                                unwiredLabsToken = activeUnwiredKey,
                                                                mapProviderApiKey = activeMapKey
                                                            )
                                                            if (!snapshot.isEmpty) {
                                                                asyncApiKeyStore.saveAsync(snapshot)
                                                            }
                                                            apiKeyBackupStatus = UiText.get(
                                                                context,
                                                                "Сохранение при обновлениях включено (AES-256-GCM).",
                                                                "Persistence across updates enabled (AES-256-GCM)."
                                                            )
                                                        }
                                                    },
                                                    onRequestExportBackup = { passChars ->
                                                        pendingExportPassphrase?.fill('\u0000')
                                                        pendingExportPassphrase = passChars
                                                        keyBackupExporter.launch("sentinel-api-keys.skeys")
                                                    },
                                                    onRequestImportBackup = {
                                                        keyBackupImporter.launch(arrayOf("*/*"))
                                                    },
                                                    onClearSavedKeys = {
                                                        asyncApiKeyStore.clearAsync()
                                                        cellularHandle.ifInitialized { it.clearSavedApiKeys() }
                                                        mapHandle.ifInitialized { it.onUserProviderApiKeyChanged("") }
                                                        apiKeyBackupStatus = UiText.get(
                                                            context,
                                                            "Сохранённые API-ключи очищены.",
                                                            "Saved API keys cleared."
                                                        )
                                                    }
                                                )
                                            }
                                            "cell_blacklist" -> if (moduleConfig.cellularEnabled && cellularState != null) {
                                                val cellular = cellularHandle.get()
                                                CellVerificationAndBlacklistCard(
                                                    autoVerify = cellularState.autoVerifyConfig,
                                                    blacklistRules = cellularState.blacklistRules,
                                                    blacklistedCount = cellularState.blacklistedCells.size,
                                                    trustedCount = cellularState.trustedCells.size,
                                                    offlineOnly = BuildConfig.OFFLINE_ONLY,
                                                    onUpdateAutoVerify = cellular::updateAutoVerifyConfig,
                                                    onUpdateBlacklistRules = cellular::updateBlacklistRules,
                                                    onClearBlacklist = {
                                                        cellular.clearBlacklist(
                                                            isRussian = UiText.isRussian(context),
                                                            onEvent = EventSink(::recordEvent)
                                                        )
                                                    },
                                                    onResetCellPolicies = cellular::resetVerificationAndBlacklistPolicies
                                                )
                                            }
                                            "modules" -> ModulePanel(
                                        config = moduleConfig,
                                        onModuleToggle = { module, enabled ->
                                            moduleConfig = moduleStore.setEnabled(module, enabled)
                                            if (!enabled) {
                                                when (module) {
                                                    SentinelModule.ACOUSTIC -> acousticHandle.ifInitialized { it.onLocked(UiText.isRussian(context)) }
                                                    SentinelModule.CELLULAR -> cellularHandle.ifInitialized { it.onLocked() }
                                                    SentinelModule.OPEN_CELL_ID -> cellularHandle.ifInitialized { it.onOpenCellIdDisabled() }
                                                    SentinelModule.HYGIENE -> hygieneHandle.ifInitialized { it.onLocked() }
                                                    SentinelModule.RADIO_PERIMETER -> radioHandle.ifInitialized { it.onLocked() }
                                                    SentinelModule.AUDIO_MASKING -> maskingHandle.ifInitialized { it.onLocked(UiText.isRussian(context)) }
                                                    SentinelModule.ACOUSTIC_TRIGGER -> SentinelMonitorService.stop(context)
                                                    SentinelModule.WIRELESS_AUDIT -> wirelessHandle.ifInitialized { it.onLocked() }
                                                    SentinelModule.MAP_LAYER -> mapHandle.ifInitialized { it.onLocked() }
                                                    SentinelModule.NETWORK_METADATA -> networkHandle.ifInitialized { it.onLocked() }
                                                    SentinelModule.APP_AUDIT -> appAuditReport = AppPermissionAuditReport()
                                                    SentinelModule.PROFILE -> Unit
                                                }
                                            }
                                        },
                                        onCycleRegion = {
                                            moduleConfig = moduleStore.cycleRegionPreference()
                                            cellularHandle.ifInitialized {
                                                it.onRegionPreferenceChanged(moduleConfig.regionPreference, UiText.isRussian(context))
                                            }
                                        },
                                        onSelectRegion = { code ->
                                            moduleConfig = moduleStore.setRegionPreference(code)
                                            cellularHandle.ifInitialized {
                                                it.onRegionPreferenceChanged(moduleConfig.regionPreference, UiText.isRussian(context))
                                            }
                                        },
                                        onEnableAll = {
                                            moduleConfig = moduleStore.enableAll()
                                        },
                                        onDisableAll = {
                                            moduleConfig = moduleStore.disableAll()
                                            SentinelMonitorService.stop(context)
                                            acousticHandle.ifInitialized { it.onLocked(UiText.isRussian(context)) }
                                            cellularHandle.ifInitialized { it.onLocked() }
                                            hygieneHandle.ifInitialized { it.onLocked() }
                                            radioHandle.ifInitialized { it.onLocked() }
                                            maskingHandle.ifInitialized { it.onLocked(UiText.isRussian(context)) }
                                            wirelessHandle.ifInitialized { it.onLocked() }
                                            mapHandle.ifInitialized { it.onLocked() }
                                            networkHandle.ifInitialized { it.onLocked() }
                                        },
                                        onResetModules = {
                                            moduleConfig = moduleStore.resetDefaults()
                                            cellularHandle.ifInitialized {
                                                it.onRegionPreferenceChanged(moduleConfig.regionPreference, UiText.isRussian(context))
                                            }
                                        }
                                    )
                                            "card_order" -> CardOrderEditorCard(
                                                config = cardOrder,
                                                onToggleInlineButtons = { show ->
                                                    val next = cardOrder.copy(showInlineReorderButtons = show)
                                                    cardOrder = next
                                                    cardOrderStore.save(next)
                                                },
                                                onMoveUp = moveCardUp,
                                                onMoveDown = moveCardDown,
                                                onMoveToTab = moveCardToTab,
                                                onToggleCollapsed = toggleCardCollapsed,
                                                onCollapseAllInTab = collapseAllInTab,
                                                onExpandAllInTab = expandAllInTab,
                                                onResetTab = { tab ->
                                                    val next = cardOrder.resetTab(tab)
                                                    cardOrder = next
                                                    cardOrderStore.save(next)
                                                },
                                                onResetAll = {
                                                    cardOrder = cardOrderStore.resetDefaults()
                                                }
                                            )
                                            "profile" -> if (moduleConfig.profileEnabled && profileState != null) {
                                                val profile = profileHandle.get()
                                                ProfileScreen(profileState, detailedView, profile::refresh)
                                            }
                                            "hygiene" -> if (moduleConfig.hygieneEnabled && hygieneState != null) {
                                                val hygiene = hygieneHandle.get()
                                                DeviceHygieneScreen(
                                            state = hygieneState,
                                            detailedView = detailedView,
                                            activeCameraIds = monitorServiceState.activeCameraIds,
                                            cameraAlerts = monitorServiceState.cameraAlerts,
                                            onRefresh = hygiene::refresh,
                                            onOpenSecuritySettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                                            },
                                            onOpenDeveloperSettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                                            },
                                            onOpenAccessibilitySettings = {
                                                runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                            },
                                            onOpenPrivacyDashboard = {
                                                AppPermissionAuditInspector.openPrivacyDashboard(context)
                                            },
                                            onRecordSecurityEvent = ::recordEvent,
                                            onAutoLockRequested = {
                                                if (lockStore.isEnabled) lockNow()
                                            }
                                        )
                                            }
                                            "app_audit" -> if (moduleConfig.appAuditEnabled) {
                                                AppAuditScreen(
                                            report = appAuditReport,
                                            detailedView = detailedView,
                                            includeSystemApps = includeSystemAppsInAudit,
                                            trustedAppCount = trustedAppCount,
                                            onRefresh = { auditRefreshNonce += 1 },
                                            onToggleIncludeSystemApps = { includeSystemAppsInAudit = it },
                                            onOpenAppPermissions = { pkg ->
                                                AppPermissionAuditInspector.openAppPermissions(context, pkg)
                                            },
                                            onUninstallApp = { pkg ->
                                                AppPermissionAuditInspector.openAppUninstall(context, pkg)
                                            },
                                            onTrustApp = { pkg ->
                                                AppPermissionAuditInspector.trustPackage(context, pkg)
                                                auditRefreshNonce += 1
                                            },
                                            onClearTrustedApps = {
                                                AppPermissionAuditInspector.clearTrusted(context)
                                                auditRefreshNonce += 1
                                            }
                                        )
                                            }
                                            "journal_prefs" -> JournalSettingsCard(
                                                prefs = journalPrefs,
                                                totalEventsCount = privacyState.journalEvents.size,
                                                onUpdatePrefs = ::updateJournalPrefs,
                                                onResetFilters = {
                                                    journalPrefs = journalPrefsStore.resetDefaults()
                                                },
                                                onClearJournalEntries = {
                                                    if (unlocked) {
                                                        val ticket = lockSession.ticket()
                                                        val eventLogger = lockSession.logger(baseLogger)
                                                        privacy.clearJournal(
                                                            unlocked = unlocked,
                                                            isRussian = UiText.isRussian(context),
                                                            isSessionValid = { unlocked && lockSession.accepts(ticket) },
                                                            clearEntries = { withContext(Dispatchers.IO) { eventLogger.clearEntries() } }
                                                        )
                                                    }
                                                }
                                            )
                                            "privacy" -> PrivacyScreen(
                                        state = privacyState,
                                        detailedView = detailedView,
                                        pinEnabled = lockStore.isEnabled,
                                        pinBoundJournal = pinBoundJournal,
                                        canDisablePin = canDisablePin,
                                        autoLockEnabled = autoLockEnabled,
                                        autoLockTimeoutMs = autoLockTimeoutMs,
                                        stopMicOnBackground = stopMicOnBackground,
                                        onOpenPrivacyDashboard = {
                                            val intent = Intent(Settings.ACTION_PRIVACY_SETTINGS)
                                            runCatching { context.startActivity(intent) }
                                        },
                                        onOpenAppSettings = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                            context.startActivity(intent)
                                        },
                                        onAutoLockEnabledChanged = { enabled ->
                                            autoLockEnabled = enabled
                                            lockStore.setAutoLockEnabled(enabled)
                                            if (!enabled) lockStore.clearBackgroundTimestamp()
                                        },
                                        onCycleAutoLockTimeout = {
                                            val options = AppLockStore.AUTO_LOCK_TIMEOUTS_MS
                                            val current = options.indexOf(autoLockTimeoutMs).coerceAtLeast(0)
                                            autoLockTimeoutMs = options[(current + 1) % options.size]
                                            lockStore.setAutoLockTimeoutMs(autoLockTimeoutMs)
                                        },
                                        onStopMicOnBackgroundChanged = { enabled ->
                                            stopMicOnBackground = enabled
                                            lockStore.setStopMicOnBackground(enabled)
                                        },
                                        onLockNow = ::lockNow,
                                        onChangePin = { requestPinAction(PinAction.Change) },
                                        onProtectJournalWithPin = {
                                            val persisted = lockStore.markManuallyLocked()
                                            lockInterface()
                                            enrollJournal = persisted
                                            message = if (persisted) "" else UiText.get(
                                                context,
                                                "Не удалось сохранить блокировку. Перенос отменён.",
                                                "Could not persist the lock. Migration cancelled."
                                            )
                                        },
                                        onDisablePin = { requestPinAction(PinAction.Disable) },
                                        onSetupPin = {
                                            acousticHandle.ifInitialized { it.stopIfRunning(UiText.isRussian(context)) }
                                            setupMode = true
                                        },
                                        duressPinConfigured = duressPinConfigured,
                                        guestPinConfigured = guestPinConfigured,
                                        emergencyContactConfig = emergencyContactCfg,
                                        secondaryPinStatus = secondaryPinStatus,
                                        onConfigureDuressPin = { currentPrimary, duress, confirm, accepted ->
                                            scope.launch {
                                                val ok = withContext(Dispatchers.Default) {
                                                    duressGuestStore.configureDuressPin(
                                                        currentPrimary.toCharArray(),
                                                        duress.toCharArray(),
                                                        confirm.toCharArray(),
                                                        accepted
                                                    )
                                                }
                                                duressPinConfigured = duressGuestStore.isDuressConfigured
                                                secondaryPinStatus = if (ok) {
                                                    UiText.get(context, "Duress PIN сохранён (данные не затронуты).", "Duress PIN saved (no data erased).")
                                                } else {
                                                    UiText.get(context, "Не удалось сохранить Duress PIN. Проверьте основной PIN, длину 6–12 цифр и отличие от основного/гостевого.", "Could not save Duress PIN. Check primary PIN, 6–12 digits, and distinctness.")
                                                }
                                            }
                                        },
                                        onDisableDuressPin = { currentPrimary ->
                                            scope.launch {
                                                val ok = withContext(Dispatchers.Default) {
                                                    duressGuestStore.disableDuressPin(currentPrimary.toCharArray())
                                                }
                                                duressPinConfigured = duressGuestStore.isDuressConfigured
                                                secondaryPinStatus = if (ok) {
                                                    UiText.get(context, "Duress PIN отключён.", "Duress PIN disabled.")
                                                } else {
                                                    UiText.get(context, "Неверный основной PIN — Duress PIN не отключён.", "Invalid primary PIN — Duress PIN kept.")
                                                }
                                            }
                                        },
                                        onConfigureGuestPin = { currentPrimary, guest, confirm ->
                                            scope.launch {
                                                val ok = withContext(Dispatchers.Default) {
                                                    duressGuestStore.configureGuestPin(
                                                        currentPrimary.toCharArray(),
                                                        guest.toCharArray(),
                                                        confirm.toCharArray()
                                                    )
                                                }
                                                guestPinConfigured = duressGuestStore.isGuestConfigured
                                                secondaryPinStatus = if (ok) {
                                                    UiText.get(context, "Гостевой PIN сохранён (без дублирования хранилища).", "Guest PIN saved (no duplicate vault).")
                                                } else {
                                                    UiText.get(context, "Не удалось сохранить Гостевой PIN.", "Could not save Guest PIN.")
                                                }
                                            }
                                        },
                                        onDisableGuestPin = { currentPrimary ->
                                            scope.launch {
                                                val ok = withContext(Dispatchers.Default) {
                                                    duressGuestStore.disableGuestPin(currentPrimary.toCharArray())
                                                }
                                                guestPinConfigured = duressGuestStore.isGuestConfigured
                                                secondaryPinStatus = if (ok) {
                                                    UiText.get(context, "Гостевой PIN отключён.", "Guest PIN disabled.")
                                                } else {
                                                    UiText.get(context, "Неверный основной PIN — Гостевой PIN не отключён.", "Invalid primary PIN — Guest PIN kept.")
                                                }
                                            }
                                        },
                                        onSaveEmergencyContact = { enabled, recipient, msg ->
                                            scope.launch {
                                                val savedCfg = withContext(Dispatchers.IO) {
                                                    emergencyNotifier.saveConfig(enabled, recipient, msg)
                                                }
                                                emergencyContactCfg = savedCfg
                                                secondaryPinStatus = UiText.get(context, "Настройки экстренного контакта сохранены.", "Emergency contact settings saved.")
                                            }
                                        },
                                        deviceWipeConfig = deviceWipeConfig,
                                        deviceAdminActive = deviceAdminActive,
                                        onUpdateDeviceWipeConfig = { next ->
                                            scope.launch {
                                                val savedCfg = withContext(Dispatchers.IO) {
                                                    deviceWipeCoordinator.saveConfig(next)
                                                }
                                                deviceWipeConfig = savedCfg
                                            }
                                        },
                                        onRequestDeviceAdmin = {
                                            runCatching {
                                                deviceAdminLauncher.launch(
                                                    deviceWipeCoordinator.buildActivationIntent(UiText.isRussian(context))
                                                )
                                            }
                                        },
                                        onRevokeDeviceAdmin = {
                                            deviceWipeCoordinator.revokeDeviceAdmin()
                                            deviceAdminActive = deviceWipeCoordinator.isDeviceAdminActive()
                                            deviceWipeConfig = deviceWipeCoordinator.loadConfig()
                                        },
                                        exportStatus = exportStatus,
                                        onExportRedactedReport = {
                                            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                            reportExporter.launch("sentinel-report-$stamp.md")
                                        },
                                        onCopyRedactedReport = {
                                            if (unlocked) {
                                                val isRussian = UiText.isRussian(context)
                                                val markdown = buildRedactedReportMarkdown(isRussian)
                                                val copied = SensitiveClipboard.copySensitive(
                                                    context = context,
                                                    label = "Sentinel Redacted Report",
                                                    text = markdown
                                                )
                                                exportStatus = if (copied) {
                                                    UiText.get(
                                                        isRussian,
                                                        "Обезличенный отчёт скопирован с меткой EXTRA_IS_SENSITIVE.",
                                                        "Redacted report copied with EXTRA_IS_SENSITIVE flag."
                                                    )
                                                } else {
                                                    UiText.get(isRussian, "Не удалось получить доступ к буферу обмена.", "Could not access clipboard.")
                                                }
                                                if (copied) {
                                                    recordEvent(
                                                        "EXPORT",
                                                        UiText.get(isRussian, "Обезличенный отчёт скопирован в защищённый буфер", "Redacted report copied to sensitive clipboard")
                                                    )
                                                }
                                            }
                                        },
                                        storageLimits = storageLimits,
                                        onCycleBaselineMaxEntries = {
                                            val next = storageLimits.cycleBaselineMaxEntries()
                                            storageLimitsStore.save(next)
                                            storageLimits = next
                                        },
                                        onCycleBaselineRetentionDays = {
                                            val next = storageLimits.cycleBaselineRetentionDays()
                                            storageLimitsStore.save(next)
                                            storageLimits = next
                                        },
                                        onCycleRoomImportMaxRows = {
                                            val next = storageLimits.cycleRoomImportMaxRows()
                                            storageLimitsStore.save(next)
                                            storageLimits = next
                                        },
                                        onCycleWaterfallMaxFrames = {
                                            val next = storageLimits.cycleWaterfallMaxFrames()
                                            storageLimitsStore.save(next)
                                            storageLimits = next
                                        },
                                        onCycleOpenCellIdCacheTtl = {
                                            val next = storageLimits.cycleOpenCellIdCacheTtlMinutes()
                                            storageLimitsStore.save(next)
                                            storageLimits = next
                                        },
                                        onResetStorageLimits = {
                                            storageLimits = storageLimitsStore.resetDefaults()
                                        },
                                        journalWindow = journalPrefs.retentionWindow,
                                        onCycleJournalWindow = {
                                            updateJournalPrefs(journalPrefs.copy(retentionWindow = journalPrefs.retentionWindow.next()))
                                        }
                                    )
                                            "reset_all" -> GlobalResetCard(
                                                preserveApiKeysOnReset = apiKeyRetention.preserveOnSettingsReset,
                                                onConfirmResetAll = {
                                                    val isRu = UiText.isRussian(context)
                                                    val shouldKeepApiKeys = apiKeyRetention.preserveOnSettingsReset
                                                    SentinelMonitorService.stop(context)
                                                    MapTileLoader.clearCache()
                                                    selectThemeMode(SentinelThemeMode.SYSTEM)
                                                    selectPalette(SentinelPalette.AMOLED_COBALT)
                                                    selectOverviewHeaderStyle(OverviewHeaderStyle.TACTICAL_BAR)
                                                    setDetailed(false)
                                                    moduleConfig = moduleStore.resetDefaults()
                                                    storageLimits = storageLimitsStore.resetDefaults()
                                                    monitorConfig = monitorConfigStore.resetMonitor()
                                                    triggerConfig = monitorConfigStore.resetTrigger()
                                                    cardOrder = cardOrderStore.resetDefaults()
                                                    discreetConfig = discreetModeStore.resetDefaults()
                                                    offlineStorageConfig = offlineStorageStore.resetDefaults()
                                                    appProfileStore.resetDefaults()
                                                    activeProfileId = null
                                                    autoProfileConfig = AutoProfileConfig.Defaults
                                                    selectedSettingsCategory = null
                                                    journalPrefs = journalPrefsStore.resetDefaults()
                                                    selectedNetKey = null
                                                    acousticHandle.ifInitialized { it.resetSettings(isRu) }
                                                    maskingHandle.ifInitialized { it.resetDefaults(isRu) }
                                                    mapHandle.ifInitialized { it.resetDefaults(isRu) }
                                                    cellularHandle.ifInitialized { it.resetVerificationAndBlacklistPolicies() }
                                                    if (!shouldKeepApiKeys) {
                                                        asyncApiKeyStore.clearAsync()
                                                        cellularHandle.ifInitialized { it.clearSavedApiKeys() }
                                                        mapHandle.ifInitialized { it.applySavedApiKey("") }
                                                    }
                                                    apiKeyRetention = apiKeyRetentionStore.resetDefaults()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            UiText.get(
                                context,
                                "Ограничение: диагностика показывает наблюдаемые сигналы устройства и не является доказательством прослушивания.",
                                "Limit: diagnostics reflect observable device signals and are not proof of surveillance."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        }
                    }
                    if (pendingImportPayload != null) {
                        ImportApiKeyBackupDialog(
                            errorText = importPassphraseError,
                            onConfirm = { passChars ->
                                val bytes = pendingImportPayload
                                if (bytes == null || passChars.isEmpty()) {
                                    passChars.fill('\u0000')
                                    importPassphraseError = UiText.get(context, "Введите пароль.", "Enter passphrase.")
                                } else {
                                    scope.launch(Dispatchers.IO) {
                                        val restored = try {
                                            ApiKeyBackupCrypto.decrypt(bytes, passChars)
                                        } catch (_: Exception) {
                                            null
                                        } finally {
                                            passChars.fill('\u0000')
                                        }
                                        if (restored != null && apiKeyRetention.persistAcrossUpdates) {
                                            asyncApiKeyStore.saveNowOnIo(restored)
                                        }
                                        withContext(Dispatchers.Main) {
                                            if (restored == null) {
                                                importPassphraseError = UiText.get(
                                                    context,
                                                    "Неверный пароль или повреждённый файл .skeys.",
                                                    "Wrong passphrase or corrupted .skeys file."
                                                )
                                            } else {
                                                bytes.fill(0)
                                                pendingImportPayload = null
                                                importPassphraseError = null
                                                cellularHandle.ifInitialized { it.applySavedApiKeys(restored) }
                                                mapHandle.ifInitialized { it.applySavedApiKey(restored.mapProviderApiKey) }
                                                apiKeyBackupStatus = UiText.get(
                                                    context,
                                                    "API-ключи успешно восстановлены из зашифрованного файла.",
                                                    "API keys restored from encrypted backup."
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            onDismiss = {
                                pendingImportPayload?.fill(0)
                                pendingImportPayload = null
                                importPassphraseError = null
                            }
                        )
                    }
                    if (pendingProfileImportPayload != null) {
                        ProfileBackupImportDialog(
                            errorText = profileImportPassError,
                            onConfirm = { passChars ->
                                val bytes = pendingProfileImportPayload
                                if (bytes == null || passChars.isEmpty()) {
                                    passChars.fill('\u0000')
                                    profileImportPassError = UiText.get(context, "Введите пароль.", "Enter passphrase.")
                                } else {
                                    scope.launch(Dispatchers.IO) {
                                        val restored = try {
                                            ProfileBackupCrypto.decrypt(bytes, passChars)
                                        } catch (_: Exception) {
                                            null
                                        } finally {
                                            passChars.fill('\u0000')
                                        }
                                        if (restored != null) {
                                            appProfileStore.replaceAllCustomProfiles(restored.customProfiles)
                                            appProfileStore.saveAutoConfig(restored.autoProfileConfig)
                                            appProfileStore.saveActiveProfileId(restored.activeProfileId)
                                            context.getSharedPreferences("sentinel_acoustic_rules", Context.MODE_PRIVATE)
                                                .edit()
                                                .putString("beacon_rules", BeaconRuleEngine.serialize(restored.beaconRules))
                                                .apply()
                                        }
                                        withContext(Dispatchers.Main) {
                                            if (restored == null) {
                                                profileImportPassError = UiText.get(
                                                    context,
                                                    "Неверный пароль или повреждённый файл .sprofile.",
                                                    "Wrong passphrase or corrupted .sprofile file."
                                                )
                                            } else {
                                                bytes.fill(0)
                                                pendingProfileImportPayload = null
                                                profileImportPassError = null
                                                customProfiles = appProfileStore.loadCustomProfiles()
                                                autoProfileConfig = appProfileStore.loadAutoConfig()
                                                activeProfileId = appProfileStore.loadActiveProfileId()
                                                acousticHandle.ifInitialized { it.reloadBeaconRules() }
                                                profileApplyStatus = UiText.get(
                                                    context,
                                                    "Восстановлено из .sprofile: профилей ${restored.customProfiles.size}, правил маяков ${restored.beaconRules.size}, Wi-Fi зон ${restored.autoProfileConfig.trustedWifiZones.size}.",
                                                    "Restored from .sprofile: ${restored.customProfiles.size} custom profiles, ${restored.beaconRules.size} beacon rules, ${restored.autoProfileConfig.trustedWifiZones.size} Wi-Fi zones."
                                                )
                                                recordEvent(
                                                    "PROFILE",
                                                    UiText.get(
                                                        context,
                                                        "Восстановлены профили и beacon_rules из зашифрованного .sprofile",
                                                        "Restored profiles and beacon_rules from encrypted .sprofile"
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            onDismiss = {
                                pendingProfileImportPayload?.fill(0)
                                pendingProfileImportPayload = null
                                profileImportPassError = null
                            }
                        )
                    }
                    if (showStartupPermDialog && missingStartupPerms.isNotEmpty()) {
                        StartupPermissionsDialog(
                            missingLabels = missingStartupPerms,
                            onGrantNow = { rememberChoice ->
                                showStartupPermDialog = false
                                if (rememberChoice) {
                                    val next = monitorConfig.copy(
                                        startupPermissions = monitorConfig.startupPermissions.copy(rememberChoice = true)
                                    )
                                    monitorConfig = next
                                    monitorConfigStore.saveMonitor(next)
                                }
                                requestAllAppPermissions()
                            },
                            onLater = { rememberChoice ->
                                showStartupPermDialog = false
                                if (rememberChoice) {
                                    val next = monitorConfig.copy(
                                        startupPermissions = monitorConfig.startupPermissions.copy(rememberChoice = true)
                                    )
                                    monitorConfig = next
                                    monitorConfigStore.saveMonitor(next)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
