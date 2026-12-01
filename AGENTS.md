# AGENTS.md — Onyra Engineering & Security Rules

This file guides all AI agents and contributors working in `/home/nic/Onyra`.

## Hard Security & Non-Traceability Rules
1. **No Central Infrastructure**: Never add any central server, relay, cloud database, analytics, crash reporting, FCM, STUN/TURN, or external DNS lookups.
2. **No Exposed Ports**: Never bind Tor `SocksPort`, `ControlPort`, or app servers to `0.0.0.0` or LAN interfaces. Use private `FILESYSTEM` Unix domain sockets inside `filesDir/tor/` (`0700` permissions) with `CookieAuthentication 1`.
3. **No Plaintext Secrets**: Never store Ed25519 private keys, Tor `ED25519-V3` service keys, or session keys in plaintext SQLite, `SharedPreferences`, or QR codes. Always wrap with Android Keystore (`QRMeshMasterKey`).
4. **No Secret Logging**: Never log private keys, session keys, `.onion` addresses, or peer fingerprints in release builds. Use `AuditLogger` with redaction.
5. **Contact-Specific Manual Rotation Only**: `RotationManager` must NEVER auto-rotate on a timer, startup, or session creation. Rotation is strictly manual per `peerId` and must never affect other contacts or the permanent device identity.
6. **Mandatory Manual Approval**: Receiving devices must NEVER auto-trust a new onion identity, even with a valid Ed25519 signature. Explicit user approval is required.
7. **Non-Destructive Migration**: Never close an existing peer connection until the replacement connection to the new `.onion` address is established, mutually authenticated, and confirmed.
8. **Device Safety**: Keep `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, bundled on-device ML Kit, and `FLAG_SECURE` on sensitive screens.
9. **WireGuard Opt-In Boundary**: Any WireGuard (`VpnService`) mesh mode for USB/local service sharing must remain **explicitly opt-in** per peer, exchange keys only via QR or authenticated Tor channels (never a central coordination server), and warn the user that direct/LAN/internet WireGuard exposes endpoint IPs unlike Tor-only mode.

## Build & Test Conventions
- Build system: Gradle Kotlin DSL (`./gradlew`).
- Architecture: Clean Architecture (`presentation/`, `domain/`, `data/`, `core/`, `service/`) + MVVM.
- Always run unit tests (`./gradlew testDebugUnitTest`) after each phase before moving on.
- Keep `PLAN.md` and `TASKS.md` updated as phases complete.
