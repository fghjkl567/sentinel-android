# Device, network and map diagnostics contract — M29–M36

[Russian](DEVICE_NETWORK_CONTRACT.md) · [Roadmap](ACOUSTIC_ROADMAP.en.md)

[ADDED] Proposed implementation/acceptance contract; not implementation or a claim that tests passed. Recheck actual SHA before code changes.

## Baseline and limits

e5bbb19: DeviceCapabilityProfile checks getMinBufferSize candidates, features, permissions and Keystore load; PrivacyInspector own permissions; CellularDiagnostics cached CellInfo, NR/TD-SCDMA API guards and timestamps; CellularRiskAnalyzer conservative INFO/LOW/MODERATE; CellularCipherAssessment UNKNOWN without trusted source; OpenCellIdLookup explicit HTTPS, 8 s connect/read timeout, 3 s throttle, session cache. PR #6 adds bounds (not assumed merged). feature/wireless-status separate branch, do not overwrite. No-root, public APIs and own device only; no interception of others' communications.

## M29 [MODIFIED] Capability Profile

Separate feature present, permission granted, API supported, probe successful, calibrated, UNKNOWN. Explicit probe, no excess permissions/network or second AudioRecord. Keystore load is not proof of hardware-backed key; SecurityLevel only through available APIs. Own permissions and Settings links; installed-app inventory only with allowed package visibility/store policy, no QUERY_ALL_PACKAGES by default. No IMEI/IMSI/MAC or persistent fingerprint collection.

## M30 [MODIFIED] Cellular Watch

Snapshot own serving/neighbor metadata with RAT, subscription context where available, source, timestamp/age, unknown fields. getAllCellInfo is not necessarily fresh: API29+ optional explicit requestCellInfoUpdate, rate-limited/not guaranteed; show stale. Precise location per actual API requirements, denial/approximate/no SIM/offline without crash. RAT-aware baseline, comparable observations, mobility/handover/roaming, dual SIM and stale cache; one indicator is not rogue BTS proof. No IMSI capture, calls/SMS interception or downgrade. OpenCellID: preserve explicit request preview MCC/MNC/TAC/LAC/Cell ID/RAT, per-request key, redact URL/logs, no cleartext, disallow untrusted redirects, bounded response/cache/TTL, finite timeout, HTTP200 error body, coordinate validation and CC BY-SA attribution. Review/integrate PR #6 before expansion; other databases separate license/privacy review. Persistent cache only opt-in encrypted and bounded.

## M31 [MODIFIED] Mobile Cipher

Reuse CellularCipherAssessment. A5/0 no GSM air-interface ciphering, A5/1 and A5/2 legacy/weak, A5/3 KASUMI, A5/4 128-bit key variant; not equivalent to LTE/5G or end-to-end encryption. Negotiated cipher only if public trusted source explicitly exposes algorithm, timestamp/source/confidence; otherwise UNKNOWN/not exposed. No inference from RAT, RSSI or Cell ID; no privileged modem access or interception.

## M32 [MODIFIED] Wireless privacy

Review feature/wireless-status; show observed airplane/Wi-Fi/Bluetooth/mobile/location, distinguish observed from requested; unknown when permission/API/OEM limits. Link to system panels/Settings; no silent protected toggles or promised 2G–5G RAT changes. Runtime permission matrix API 23/29/31/33/34/35/36, Bluetooth nearby and Wi-Fi scan requirements per API, no neverForLocation if data is used for location. Checklist/profile explicit action, no hidden scan.

## M33 [MODIFIED] Network Watch

Separate optional local VpnService, system consent prepare before starting, BIND_VPN_SERVICE, current API FGS/notification, explicit Stop and onRevoke cleanup. One VPN per user/profile: explain corporate VPN conflict; no replacement without consent. MVP opt out of always-on API27+, no lockdown/boot auto-start. TUN does not forward traffic by itself: do not enable before bounded correct IPv4/IPv6 forwarding, DNS/TCP/UDP, protected upstream sockets (protect), loop prevention, MTU, reconnect, failure cleanup and connectivity tests. On failure close own TUN and report actual state; not a kill switch. Metadata of own authorized traffic: aggregate counts, transport/destination only separate opt-in, DNS only observable plaintext protocol; DoH/DoT/ECH/TLS/QUIC limit visibility, no TLS MITM, CA installation, content capture, hidden upload or guessed attribution. No persistent raw domains/IP/packet payload by default; M23 and privacy review; check Play VpnService policy before distribution.

## M34 [MODIFIED] Location fusion

GNSS/network location only after explicit action, coarse/precise status, timestamps/age and source-reported accuracy. Cell database estimate and Wi-Fi observation are not device coordinates; no RSSI triangulation claim without known geometry/calibration. Wi-Fi scans subject to permissions/throttling/cached results, optional RTT only supported hardware/API/permissions and known anchor positions. Do not average correlated estimates as independent or fabricate confidence radius. Show multiple sources/UNKNOWN on conflict. No background location or automatic BSSID/cell ID upload; external geolocation provider only opt-in and review.

## M35 [MODIFIED] Maps

Provider-neutral map model (coordinates, source, timestamp, uncertainty, annotation), separate Google/Yandex/OSM adapters, one selected provider; avoid SDK initialization before consent/choice where feasible. Rendering does not automatically collect location. Before provider request explain network data (viewport/tiles, IP, SDK telemetry), attribution, terms, regional availability and key restrictions. No private server keys in APK; restricted public client key only if provider requires. Offline only licensed download/self-hosted or provider-approved; standard OSM public raster tiles prohibit offline bulk/prefetch. Quotas, eviction, no silent downloads; offline fallback local table.

## M36 [MODIFIED] Incident reports

Explicit user-requested report from allowlisted metadata; observation/source/time/quality/alternative explanations, no surveillance verdict. User chooses interval/fields, preview/redaction, M24 export policy. No automatic precise coordinates, identifiers, private DNS/URLs, secrets or raw PCM. No auto-send or forensic/legal certainty. Version schema and respect retention.

## Acceptance criteria

| ID | Test | New criterion status |
|---|---|---|
| N01 | No SIM/dual SIM/airplane/permission denial/API guards | NOT RUN |
| N02 | Stale cell timestamps, handover/roaming/RAT, false positives | NOT RUN |
| N03 | OpenCellID bounds/TTL/HTTP200 error/redirect/key redaction | NOT RUN |
| N04 | Cipher UNKNOWN and no inference | NOT RUN |
| N05 | Wireless read-only, Settings intents, denied permission | NOT RUN |
| N06 | VPN consent/revoke/conflict/IPv4/IPv6/DNS/MTU/network loss | NOT RUN |
| N07 | VPN no payload/MITM, encrypted DNS limits | NOT RUN |
| N08 | Location source age/accuracy, no fabricated coordinates | NOT RUN |
| N09 | Map consent, provider error/offline/attribution/quota | NOT RUN |
| N10 | Incident export redaction, no automatic network | NOT RUN |

These are prospective criteria; preserve existing regression tests. Report exact SHA/run, actual result and test environment; existing partial evidence is not a pass of a new criterion.

## References

- https://developer.android.com/reference/android/telephony/TelephonyManager
- https://developer.android.com/develop/connectivity/wifi/wifi-scan
- https://developer.android.com/develop/connectivity/wifi/wifi-rtt
- https://developer.android.com/develop/connectivity/vpn
- https://operations.osmfoundation.org/policies/tiles/
