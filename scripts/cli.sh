#!/bin/sh
set -eu

root_dir=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd -P)
android_dir="$root_dir/android"
rust_dir="$root_dir/rust"
apk="$android_dir/app/build/outputs/apk/debug/app-debug.apk"
application_id=com.desir.music

. "$root_dir/scripts/environment.sh"

gradle() (
    cd "$android_dir"
    export GRADLE_USER_HOME="${GRADLE_USER_HOME:-"$root_dir/.gradle-user-home"}"
    exec ./gradlew "$@"
)

cargo_workspace() (
    cd "$rust_dir"
    cargo "$@"
)

build_debug() {
    validate_android
    validate_rust
    require_command python3
    gradle :app:assembleDebug :app:verifyDebugNative
    [ -s "$apk" ] || die "Gradle did not produce the expected debug APK at $apk."
    printf 'Debug APK: %s\n' "$apk"
}

case "${1:-}" in
    doctor)
        validate_android
        validate_rust
        validate_native_tools arm64-v8a armeabi-v7a x86_64
        require_command python3
        find_adb
        uname -sm
        printf '%s\n%s\n' "$java_version" "$rust_version"
        cargo_workspace --version
        printf 'Android SDK: %s (Platform 35, Build Tools 35.0.0)\n' "$sdk_dir"
        printf 'Android NDK: %s (%s)\n' "$ndk_dir" "$ndk_version"
        printf '%s\nRust targets:\n%s\n' "$ndk_cargo_version" "$installed_targets"
        "$adb" version
        "$adb" devices -l
        gradle --version
        ;;
    bindings)
        validate_android
        validate_rust
        gradle :app:generateDesirBindings
        printf 'Generated Kotlin: %s/app/build/generated/uniffi/kotlin\n' "$android_dir"
        ;;
    build)
        build_debug
        ;;
    test)
        validate_android
        validate_rust
        cargo_workspace test --workspace --locked
        gradle :app:testDebugUnitTest
        ;;
    lint)
        validate_android
        validate_rust
        cargo_workspace fmt --version >/dev/null 2>&1 || die "Rustfmt is required for make lint."
        cargo_workspace fmt --all -- --check
        if cargo_workspace clippy --version >/dev/null 2>&1; then
            cargo_workspace clippy --workspace --locked --all-targets --all-features -- -D warnings
        else
            printf 'Clippy is unavailable; skipped Rust lint.\n' >&2
        fi
        gradle :app:lintDebug
        ;;
    install)
        select_device
        device_api=$("$adb" -s "$serial" shell getprop ro.build.version.sdk)
        device_abis=$("$adb" -s "$serial" shell getprop ro.product.cpu.abilist)
        device_pages=$("$adb" -s "$serial" shell getconf PAGE_SIZE) ||
            die "Could not determine the selected device's memory page size."
        case "$device_api" in
            ''|*[!0-9]*) die "ADB did not report a valid Android API level." ;;
        esac
        [ "$device_api" -ge 26 ] || die "Desir requires Android API 26 or newer."
        case ",$device_abis," in
            *,arm64-v8a,*|*,armeabi-v7a,*|*,x86_64,*) ;;
            *) die "None of the packaged Desir ABIs is available on this device ($device_abis)." ;;
        esac
        printf 'Device: Android API %s; ABIs %s; page size %s bytes.\n' \
            "$device_api" "$device_abis" "$device_pages"
        build_debug
        "$adb" -s "$serial" install -r "$apk"
        ;;
    run)
        select_device
        installed=$("$adb" -s "$serial" shell pm path "$application_id") ||
            die "Cannot find Desir on the selected device. Run make install."
        case "$installed" in
            package:*) ;;
            *) die "Desir is not installed. Run make install for this device." ;;
        esac
        launch=$("$adb" -s "$serial" shell am start -W -n "$application_id/.MainActivity") ||
            die "ADB could not start MainActivity. Check adb logcat."
        printf '%s\n' "$launch"
        case "$launch" in
            *'Status: ok'*) ;;
            *) die "Android did not report a successful launch. Check make logs or adb logcat." ;;
        esac
        ;;
    logs)
        select_device
        app_pid=$("$adb" -s "$serial" shell pidof -s "$application_id") ||
            die "Desir is not running. Run make run for this device."
        case "$app_pid" in
            ''|*[!0-9]*) die "ADB did not return a valid Desir process ID." ;;
        esac
        "$adb" -s "$serial" logcat -d --pid="$app_pid"
        ;;
    *)
        die "Usage: $0 {doctor|bindings|build|test|lint|install|run|logs}"
        ;;
esac
