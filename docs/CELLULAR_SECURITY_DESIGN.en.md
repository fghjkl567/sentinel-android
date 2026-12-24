# Cellular Security — design and limits

Sentinel will include a dedicated cellular-security module for observing the device's own serving and neighbour-cell metadata and identifying patterns that may be consistent with a rogue base station (including IMSI-catcher-style equipment).

## Data sources

Use public Android telephony APIs only, subject to Android version, device firmware, carrier and permission restrictions. Depending on the device, available fields may include:
- MCC/MNC and country/network operator identifiers;
- Cell ID, TAC/LAC, PCI and channel/band identifiers;
- radio access technology (2G/3G/4G/5G) and registration state;
- signal measurements and changes over time;
- serving and neighbour-cell observations when the OS exposes them.

The app must explain which fields are unavailable and why. It must not imply that a missing field is evidence of an attack.

## Open cell databases

Plan adapters for OpenCellID and other databases whose terms permit the intended use. The implementation must:
- comply with API terms, attribution and licensing; OpenCellID data is published under CC BY-SA 4.0 and requires attribution when shared or displayed;
- use the documented `/cell/get` endpoint with MCC, MNC, LAC/TAC, Cell ID and radio type; parse the response body because a missing-cell response may still use HTTP 200;
- respect the documented per-user request allowance and apply local rate limiting/cache;
- keep API keys out of source control and APK constants;
- use rate limits and a local cache;
- show observation age, source and geographic uncertainty;
- treat crowdsourced records as approximate, incomplete and potentially stale.

Database mismatch is an investigative clue, not proof of a rogue BTS. Cell databases can contain stale or imprecise observations, and legitimate networks can reconfigure cells.

## Detection model

Use a transparent, explainable heuristic score, not a binary "IMSI catcher detected" verdict. Candidate indicators may include unusual downgrade to older radio technologies, unexpected identity/location changes, implausible cell movement, unusual neighbour-cell patterns and abrupt signal/registration changes. Each indicator must be weighted by device/network context and accompanied by its limitations.

A single indicator—such as 2G fallback, a new Cell ID, weak encryption availability, or a database mismatch—does not establish interception. Modern Android versions and modem vendors restrict access to some radio details; the app cannot bypass those restrictions without privileged/system-level access.

## Privacy and safety boundaries

- Observe only metadata exposed for the user's own device through permitted APIs.
- Do not intercept calls, SMS, cellular traffic or other subscribers' identifiers.
- Do not silently scan or transmit location/cell observations.
- Make any remote database lookup explicit, disclose the fields sent, and offer local-only mode where feasible.
- Do not promise forensic certainty or universal IMSI-catcher detection.

## Planned implementation stages

1. Capability probe and permission explanation by Android API level.
2. Local serving-cell snapshot and user-visible history.
3. Optional OpenCellID lookup with caching and source attribution.
4. Explainable anomaly indicators and confidence rationale.
5. Device/OS compatibility tests and documented false-positive cases.
