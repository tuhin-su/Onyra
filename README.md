<p align="center">
  <img src="logo.png" alt="Onyra Logo" width="240" />
</p>

<h1 align="center">Onyra</h1>

<p align="center">
  <strong>Serverless, Tor-Based, QR-Paired Android Communication — Zero Central Servers, Zero Metadata, No Surveillance or Government Tracking</strong>
</p>

<p align="center">
  Private by design. Connected by choice. No accounts, no phone numbers, no central servers, no cloud logs, and no third-party or government tracking—just direct, end-to-end encrypted Tor v3 onion channels paired in person via QR codes.
</p>

---

## Overview

**Onyra** is a native Android application built with Kotlin and Jetpack Compose that enables two or more Android devices to establish persistent, authenticated, encrypted, bidirectional communication channels directly over **Tor v3 onion services**—with **zero central servers**, **zero cloud databases**, **zero user accounts**, and **zero externally exposed listening ports**.

Devices discover and pair in person (or out-of-band) via signed **QR codes**, isolate each contact behind its own dedicated Tor v3 onion service and Tor circuit, and support **manually initiated, contact-specific onion identity rotation** with **mandatory manual approval** and **non-destructive connection migration**.

---

## Core Design & Non-Traceability Principles

1. **Zero Central Infrastructure**: No central application server, relay, cloud database, analytics, crash reporting, FCM, STUN/TURN, or external DNS lookups.
2. **Zero Exposed Ports**: Tor `SocksPort`, `ControlPort`, and app inbound listeners never bind to `0.0.0.0` or LAN interfaces. All local IPC runs over private **`FILESYSTEM` Unix Domain Sockets** inside `filesDir/tor/` (`0700` permissions) with `CookieAuthentication 1`.
3. **Per-Contact Onion & Circuit Isolation**:
    - Each trusted contact gets a **dedicated Tor v3 onion service** (`ADD_ONION`), and QR pairing uses a **dedicated/ephemeral pairing onion service** so contacts cannot correlate one another.
    - Outgoing SOCKS5 connections pass per-peer credentials (`IsolateSOCKSAuth`) so Tor never shares circuits across contacts.
4. **Separate Device & Onion Identities**:
    - **Permanent Device Identity**: Ed25519 keypair (`device_id = SHA-256(publicKey)`), never derived from Android ID, IMEI, MAC, or hardware serials.
    - **Rotating Onion Identity**: Per-contact Tor v3 service identity (`*.onion`) with versioned rotation history.
    - **Ephemeral Session Keys**: X25519 key agreement + HKDF-SHA256 + ChaCha20-Poly1305 AEAD.
5. **Contact-Specific Manual Rotation Only**: Identity rotation is never triggered automatically by timers, startup, or session creation—only explicitly by the user for a single selected contact.
6. **Mandatory Manual Approval**: Receiving devices never auto-trust a new `.onion` identity, even with a valid Ed25519 transition signature. Explicit user approval is required after inspecting old vs. new addresses and fingerprints.
7. **Non-Destructive Connection Migration**: Existing connections remain open until the replacement connection to the new `.onion` address is established, mutually authenticated, and confirmed.
8. **Device Safety**: `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, Android Keystore (`QRMeshMasterKey`) wrapping for all stored private keys, bundled on-device ML Kit QR scanning (no cloud calls), `FLAG_SECURE` on sensitive screens, and redacted logging.

---

## Architecture Concept

### 1. Clean Architecture + MVVM Layers

```text
Onyra (io.github.tuhinsu.onyra)
├── presentation/          # Jetpack Compose (Material 3) UI & StateFlow ViewModels
│   ├── dashboard/         # Tor bootstrap status, active peers, service controls
│   ├── contacts/          # Trusted peer list, online status, onion & fingerprint
│   ├── pairing/           # ZXing QR generator + CameraX & bundled ML Kit scanner
│   ├── contactdetail/     # Identity details, manual rotation trigger, revoked history
│   ├── rotation/          # Rotation status, manual approval prompt, migration progress
│   ├── monitor/           # Live duplex stream & frame diagnostics
│   └── security/          # Key info, verification, revoked fingerprints, recovery
├── domain/                # Use cases & managers (Identity, Peer, Pairing, Connection, Rotation, Approval)
├── data/                  # Room SQLite DB (5 entities), DAOs, Migrations, Repositories
├── core/                  # Crypto (Tink + Keystore), Tor (UDS + CookieAuth), Network, Binary Protocol, Security
└── service/               # ConnectionForegroundService (DATA_SYNC, network recovery)
```

### 2. Embedded Tor & Private Unix Domain Socket IPC

```text
/data/user/0/io.github.tuhinsu.onyra/files/tor/   (chmod 0700)
├── tor-data/
├── onion-services/
├── control/
│   └── control_auth_cookie
└── sockets/
    ├── tor-control.sock   <-- LocalSocket (Namespace.FILESYSTEM) + CookieAuth
    ├── tor-socks.sock     <-- LocalSocket (Namespace.FILESYSTEM) + IsolateSOCKSAuth
    └── inbound-<id>.sock  <-- Os AF_UNIX bind -> LocalServerSocket(fd)
```

- **Outgoing**: `ConnectionManager` dials `*.onion` targets through `tor-socks.sock` using per-peer SOCKS5 auth credentials.
- **Incoming**: Tor forwards `ADD_ONION ... Port=9000,unix:<inbound.sock>` directly into the app's `FILESYSTEM` Unix domain socket listener—no local TCP port is opened.

### 3. Duplex Framed Binary Protocol

All peer traffic runs over Tor TCP streams using an authenticated, length-delimited binary frame:

```text
+-------+---------+------+------------+----------+--------+---------+----------+
| MAGIC | VERSION | TYPE | SESSION_ID | SEQ_NUM  | LENGTH | PAYLOAD | AUTH_TAG |
|  4 B  |   2 B   | 1 B  |    16 B    |   8 B    |  4 B   |   N B   |   16 B   |
+-------+---------+------+------------+----------+--------+---------+----------+
```

Supports `HANDSHAKE`, `AUTHENTICATION`, `DATA` (text, binary, chunked file transfer with bucket padding), `ACK`, `HEARTBEAT`, `IDENTITY_UPDATE`, `ROTATION_APPROVAL`, `ROTATION_REJECTION`, `DISCONNECT`, and `ERROR`.

### 4. Safe Connection Migration Flow

```text
[Old Connection Active]
        │
        ▼  Receive IDENTITY_UPDATE
[Verify Ed25519 Signature, Nonce, Version]
        │
        ▼  Notify User (Never Auto-Trust)
[Manual Approval?] ──Reject──▶ [Keep Old Identity & Connection]
        │ Approve
        ▼
[Dial New .onion via Tor] ──Fail──▶ [Retain Old Connection (if uncompromised)]
        │ Success
        ▼
[Mutual Auth + New Session + ROTATION_APPROVAL]
        │
        ▼
[Persist New Onion + Revoke Old Fingerprint + DEL_ONION]
        │
        ▼
[Gracefully Close Old Connection]
```

---

## Technology Stack

| Component | Technology |
|---|---|
| Language & UI | Kotlin, Jetpack Compose (Material 3) |
| Architecture & DI | Clean Architecture + MVVM, Hilt |
| Database | Room / SQLite with migrations |
| Embedded Tor | `info.guardianproject:tor-android` (Tor v3 onion services) |
| Local IPC | Private `FILESYSTEM` Unix Domain Sockets (`LocalSocket` / `LocalServerSocket`) |
| Cryptography | Android Keystore (`AES-256-GCM` wrapper) + Google Tink (Ed25519, X25519, HKDF, ChaCha20-Poly1305) |
| QR Pairing | ZXing (generation) + CameraX + Bundled ML Kit (on-device scanning) |
| Serialization | Kotlin Serialization |
| Background | Android Foreground Service (`FOREGROUND_SERVICE_DATA_SYNC`) |
| Mesh Extension (Opt-In) | `com.wireguard.android:tunnel` (`VpnService`) for serverless USB / local virtual-IP service sharing |

---

## Build, Test & Run (`Makefile`)

A [Makefile](Makefile) is included for common build, test, and ADB device workflows:

```bash
# List all targets
make help

# Build debug / minified release APK
make build
make release

# Run JVM unit tests / Android instrumentation tests
make test
make test-android

# List connected ADB devices or emulators
make devices

# Build, install, and launch on a specific device
make run ADB=emulator-5554
make run-release ADB=emulator-5554

# Tail Onyra logs or verify zero exposed TCP listening ports
make logcat ADB=emulator-5554
make check-ports ADB=emulator-5554
```

### Requirements
- JDK 17 or JDK 21
- Android SDK (`compileSdk 35`, `minSdk 26`)
- Gradle `8.10.2` (or `./gradlew` wrapper)

---

## Project Documentation

- [PLAN.md](PLAN.md) — Architecture decisions and 13-phase build plan
- [TASKS.md](TASKS.md) — Phase checklist and 20-case end-to-end verification matrix
- [AGENTS.md](AGENTS.md) — Engineering and hard security/non-traceability rules
- [LICENSE](LICENSE) — Apache License 2.0 (open-source code; trademarks excluded per Section 6)
- [DISCLAIMER.md](DISCLAIMER.md) — Zero-liability usage disclaimer & trademark protection
- [PRIVACY.md](PRIVACY.md) — Zero-data-collection privacy policy
