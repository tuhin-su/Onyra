# Privacy Policy — Onyra

**Effective Date:** 2026-12-01

## Zero Data Collection
**Onyra** is a serverless, peer-to-peer Android application. The developers **do not operate any servers** and **do not collect, store, track, or transmit any personal data, telemetry, analytics, crash logs, IP addresses, or usage metrics**.

## Data Stored Locally on Your Device
All application data remains strictly on your device inside private app storage (`android:allowBackup="false"`):
- **Cryptographic Keys**: Your permanent Ed25519 identity key and Tor service keys are wrapped with Android Keystore (`AES-256-GCM`) and stored locally.
- **Trusted Contacts & Rotation History**: Stored locally in an on-device Room SQLite database.
- **QR Code Camera Access**: `CAMERA` permission is used solely on-device via CameraX and bundled on-device ML Kit to scan peer pairing QR codes. No images or video frames are saved or sent to any server.

## Network Communication
- All peer-to-peer network traffic is routed exclusively through the embedded **Tor** client over **Tor v3 onion services**.
- No data is ever sent to the developers or any central server.

## Contact & Source Code
You can inspect the complete source code and verify these guarantees in this repository.
