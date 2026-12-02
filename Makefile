# Onyra Makefile
# Usage examples:
#   make build
#   make release
#   make test
#   make devices
#   make run ADB=emulator-5554
#   make logcat ADB=emulator-5554
#   make check-ports ADB=emulator-5554

APP_ID       := io.github.tuhinsu.onyra
MAIN_ACT     := $(APP_ID)/.MainActivity
APK_DEBUG    := app/build/outputs/apk/debug/app-debug.apk
APK_RELEASE  := app/build/outputs/apk/release/app-release.apk
GRADLE       := $(if $(wildcard ./gradlew),./gradlew,gradle)
ADB_BIN      := adb
ADB_FLAGS    := $(if $(ADB),-s $(ADB),)

.PHONY: help build release test test-android clean devices install install-release run run-release logcat check-ports

help:
	@echo "Onyra Build & Device Targets:"
	@echo "  make build                 Build debug APK"
	@echo "  make release               Build release APK (minified)"
	@echo "  make test                  Run JVM unit tests"
	@echo "  make test-android          Run Android instrumentation tests"
	@echo "  make devices               List connected ADB devices/emulators"
	@echo "  make install [ADB=<id>]    Install debug APK on device"
	@echo "  make run [ADB=<id>]        Build, install, and launch debug app"
	@echo "  make run-release [ADB=<id>] Build, install, and launch release app"
	@echo "  make logcat [ADB=<id>]     Tail Onyra logcat output"
	@echo "  make check-ports [ADB=<id>] Verify no exposed TCP listening ports"
	@echo "  make clean                 Clean Gradle build outputs"

build:
	$(GRADLE) assembleDebug

release:
	$(GRADLE) assembleRelease

test:
	$(GRADLE) testDebugUnitTest

test-android:
	$(GRADLE) connectedDebugAndroidTest

clean:
	$(GRADLE) clean

devices:
	$(ADB_BIN) devices -l

install: build
	$(ADB_BIN) $(ADB_FLAGS) install -r $(APK_DEBUG)

install-release: release
	$(ADB_BIN) $(ADB_FLAGS) install -r $(APK_RELEASE)

run: install
	$(ADB_BIN) $(ADB_FLAGS) shell am start -n $(MAIN_ACT)

run-release: install-release
	$(ADB_BIN) $(ADB_FLAGS) shell am start -n $(MAIN_ACT)

logcat:
	$(ADB_BIN) $(ADB_FLAGS) logcat -s QRMesh:V TorManager:V ConnectionManager:V AndroidRuntime:E

check-ports:
	$(ADB_BIN) $(ADB_FLAGS) shell "ss -tulpn 2>/dev/null || netstat -tulpn 2>/dev/null"
