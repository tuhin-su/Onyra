# Onyra — Project Plan

## 1. Objective
**Onyra** is a serverless, Tor-based, QR-paired native Android communication application (`io.github.tuhinsu.onyra`).
Devices operate embedded Tor clients, host independent Tor v3 onion services over private Unix domain sockets (UDS), pair via signed QR codes, communicate over an authenticated encrypted binary duplex protocol, and support **manual, contact-specific onion identity rotation** with **mandatory manual approval** and **non-destructive connection migration**.

## 2. Core Architecture & Technology Decisions
- **Language / UI**: Kotlin, Jetpack Compose (Material 3), Clean Architecture + MVVM, Hilt DI, Kotlin Coroutines & Flow.
- **Embedded Tor**: Guardian Project `info.guardianproject:tor-android` (`0.4.9.11` / C-Tor `0.4.9.14`) behind a swappable `TorEngine` / `TorManager` abstraction.
  - `SocksPort unix:<filesDir>/tor/sockets/tor-socks.sock IsolateSOCKSAuth`
  - `ControlPort unix:<filesDir>/tor/sockets/tor-control.sock`
  - `CookieAuthentication 1` with `0700` directory permissions.
  - Zero TCP `SocksPort` or `ControlPort` listeners.
- **Filesystem UDS Inbound Server**: `android.system.Os` (`AF_UNIX`, `SOCK_STREAM`) bound to a `FILESYSTEM` path wrapped in `LocalServerSocket(FileDescriptor)` so C-Tor can forward `ADD_ONION ... Port=9000,unix:<path>` directly without any local TCP port.
- **Cryptography & Storage**:
  - Permanent device identity: Ed25519 (Tink) + `device_id = SHA-256(pubKey)`.
  - Session key agreement: Ephemeral X25519 + HKDF-SHA256 + ChaCha20-Poly1305 AEAD.
  - Key wrapping at rest: Android Keystore `AES-256-GCM` (`QRMeshMasterKey`).
  - Zero plaintext private keys in Room SQLite or files.
- **Device Safety & Non-Traceability**:
  - Per-contact v3 onion services + ephemeral pairing onion service.
  - Per-peer SOCKS5 auth credentials (`IsolateSOCKSAuth`) for Tor circuit isolation.
  - Bundled on-device ML Kit barcode scanning + ZXing QR generation (zero cloud/DNS/STUN/FCM calls).
  - `android:allowBackup="false"`, `usesCleartextTraffic="false"`, `FLAG_SECURE` on sensitive screens, memory zeroization, redacted release logging.

## 3. Incremental Build Phases
1. **Phase 1**: Android project foundation (Gradle Kotlin DSL, dependencies, manifest, Hilt, Compose shell).
2. **Phase 2**: Room database, entities (`PeerEntity`, `OnionServiceEntity`, `KeyVersionEntity`, `SessionEntity`, `RotationEntity`), DAOs, migrations, repositories.
3. **Phase 3**: Cryptographic device identity (`KeystoreManager`, `IdentityCrypto`, `SessionCrypto`, `IdentityManager`).
4. **Phase 4**: Embedded Tor integration (`TorStorageLayout`, `TorManager`, `torrc` generator).
5. **Phase 5**: Unix domain socket IPC (`TorControlClient`, `Socks5UdsConnector`, `UdsInboundServer`).
6. **Phase 6**: Onion service creation (`OnionServiceManager` using `ADD_ONION` / `DEL_ONION` + encrypted key persistence).
7. **Phase 7**: QR pairing (`PairingInvitation`, `PairingManager`, ZXing + CameraX + bundled ML Kit UI).
8. **Phase 8**: Authenticated duplex communication (`BinaryFrameCodec`, `DuplexSession`, `ConnectionManager`).
9. **Phase 9**: Contact-specific manual identity rotation (`RotationManager`, `IdentityUpdatePayload`).
10. **Phase 10**: Signed updates and manual fingerprint approval (`ApprovalManager`, notification + UI).
11. **Phase 11**: Safe connection migration (verify new session before closing old connection).
12. **Phase 12**: Foreground service, network recovery, and full Compose UI screens.
13. **Phase 13**: Security testing, hardening, and two-device/emulator verification.
14. **Phase 14 (Mesh Extension — Opt-In)**: Serverless **WireGuard** (`com.wireguard.android:tunnel` + `VpnService`) virtual IP mesh for **USB / local-link service sharing** (Tailscale-like deterministic private virtual IPs derived from `device_id`, with WireGuard keys exchanged via QR or the authenticated Tor channel—zero central coordination server).
