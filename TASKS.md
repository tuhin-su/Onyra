# Onyra — Implementation & Verification Tasks

## Build Phases
- [x] **Phase 1**: Android project foundation (`settings.gradle.kts`, `build.gradle.kts`, `libs.versions.toml`, `AndroidManifest.xml`, `QRMeshApplication`, `MainActivity`, Compose theme)
- [x] **Phase 2**: Room database & peer models (5 entities, DAOs, migrations, repositories)
- [x] **Phase 3**: Cryptographic device identity (Keystore AES-GCM wrapper, Tink Ed25519, X25519 + HKDF + ChaCha20-Poly1305, `IdentityManager`, unit tests)
- [x] **Phase 4**: Embedded Tor integration (`TorStorageLayout`, `torrc`, `TorManager` lifecycle & bootstrap state)
- [x] **Phase 5**: Unix domain socket IPC (`TorControlClient` with cookie auth, `Socks5UdsConnector` with `IsolateSOCKSAuth`, `UdsInboundServer` via `Os` + `LocalServerSocket(fd)`)
- [x] **Phase 6**: Onion service creation (`OnionServiceManager` per-contact & ephemeral pairing `ADD_ONION` / `DEL_ONION`, encrypted key persistence)
- [x] **Phase 7**: QR pairing (`PairingInvitation` JSON + signature, replay cache, mutual auth, ZXing + CameraX + bundled ML Kit UI)
- [x] **Phase 8**: Authenticated duplex communication (`BinaryFrameCodec`, `DuplexSession`, ack/heartbeat/backpressure/reconnect, `ConnectionManager`)
- [x] **Phase 9**: Contact-specific manual identity rotation (`RotationManager`, strictly manual trigger, `IDENTITY_UPDATE`)
- [x] **Phase 10**: Signed updates & manual fingerprint approval (`ApprovalManager`, notification + UI prompt, `ROTATION_APPROVAL` / `ROTATION_REJECTION`)
- [x] **Phase 11**: Safe connection migration (establish & verify new session before closing old connection; retain old on failure)
- [x] **Phase 12**: Background `ConnectionForegroundService` & Compose UI (`Dashboard`, `Contacts`, `QrPairing`, `ContactDetails`, `Rotation`, `SecuritySettings`)
- [ ] **Phase 13**: Run `./gradlew testDebugUnitTest` & two-device security verification (requires Android SDK + JDK 17/21 + Gradle)
- [x] **Phase 14**: Serverless WireGuard mesh helper (`WireGuardMeshManager`) for opt-in USB / local-link virtual IP service sharing

## 20-Case End-to-End Verification Matrix (Section 17)
1. [ ] Start Tor on both devices
2. [ ] Create an onion service
3. [ ] Generate and scan QR
4. [ ] Pair devices
5. [ ] Establish a duplex connection
6. [ ] Send messages in both directions simultaneously
7. [ ] Transfer binary data
8. [ ] Disconnect and reconnect
9. [ ] Rotate identity for one selected contact
10. [ ] Verify unrelated contacts are unaffected
11. [ ] Deliver a signed identity update
12. [ ] Reject a rotation
13. [ ] Approve a rotation
14. [ ] Verify old fingerprint revocation
15. [ ] Attempt an invalid identity transition
16. [ ] Test offline receiving devices
17. [ ] Test network changes
18. [ ] Test Android process termination and recovery
19. [ ] Verify no externally exposed local service ports
20. [ ] Verify private IPC cannot be accessed by unrelated applications
