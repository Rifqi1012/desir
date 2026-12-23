# Shared environment discovery for the CLI. Source from scripts/cli.sh.

die() {
    printf 'Desir: %s\n' "$*" >&2
    exit 1
}

require_command() {
    command -v "$1" >/dev/null 2>&1 || die "$1 is not on PATH."
}

absolute_dir() {
    (CDPATH= cd -- "$1" && pwd -P)
}

package_revision() {
    sed -n 's/^Pkg\.Revision[[:blank:]]*=[[:blank:]]*//p' "$1/source.properties"
}

find_sdk() {
    sdk_property=
    if [ -f "$android_dir/local.properties" ]; then
        sdk_property=$(sed -n \
            -e 's/^[[:blank:]]*sdk\.dir[[:blank:]]*=[[:blank:]]*//p' \
            "$android_dir/local.properties")
        sdk_property=$(printf '%s' "$sdk_property" | sed 's/\\ / /g')
    fi

    sdk_dir=
    for candidate in "$sdk_property" "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
        [ -n "$candidate" ] || continue
        case "$candidate" in
            /*) ;;
            *) die "Android SDK paths must be absolute: $candidate" ;;
        esac
        candidate=$(absolute_dir "$candidate") || die "Android SDK directory not found."
        if [ -n "$sdk_dir" ] && [ "$sdk_dir" != "$candidate" ]; then
            die "Android SDK paths disagree. Check sdk.dir, ANDROID_HOME and ANDROID_SDK_ROOT."
        fi
        sdk_dir=$candidate
    done

    [ -n "$sdk_dir" ] || die "Set ANDROID_HOME or sdk.dir in android/local.properties."
    ANDROID_HOME=$sdk_dir
    export ANDROID_HOME
}

find_java() {
    if [ -z "${JAVA_HOME:-}" ] && [ -x /usr/libexec/java_home ]; then
        JAVA_HOME=$(/usr/libexec/java_home -F -v 17 2>/dev/null) ||
            die "JDK 17 was not found. Set JAVA_HOME to an existing JDK 17."
    fi
    [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ] ||
        die "Set JAVA_HOME to an existing JDK 17 with javac."
    java_version=$("$JAVA_HOME/bin/javac" -version 2>&1)
    case "$java_version" in
        'javac 17'|'javac 17.'*) ;;
        *) die "JDK 17 is required; JAVA_HOME reports $java_version." ;;
    esac
    export JAVA_HOME
}

find_ndk() {
    ndk_dir=${ANDROID_NDK_HOME:-"$sdk_dir/ndk/27.2.12479018"}
    case "$ndk_dir" in
        /*) ;;
        *) die "ANDROID_NDK_HOME must be an absolute path." ;;
    esac
    [ -r "$ndk_dir/source.properties" ] && [ -d "$ndk_dir/toolchains/llvm/prebuilt" ] ||
        die "NDK 27.2.12479018 not found. Check ANDROID_NDK_HOME and SDK side-by-side packages."
    ndk_version=$(package_revision "$ndk_dir")
    [ "$ndk_version" = "27.2.12479018" ] ||
        die "NDK 27.2.12479018 is required; found $ndk_version at $ndk_dir."
}

validate_android() {
    find_java
    find_sdk
    [ -r "$sdk_dir/platforms/android-35/android.jar" ] ||
        die "SDK Platform android-35 is required in $sdk_dir."
    [ -x "$sdk_dir/build-tools/35.0.0/apksigner" ] ||
        die "Android Build Tools 35.0.0 are required in $sdk_dir."
    find_ndk
    [ -x "$android_dir/gradlew" ] && [ -r "$android_dir/gradle/wrapper/gradle-wrapper.jar" ] ||
        die "Gradle Wrapper files are missing or gradlew is not executable."
}

rust_target_for_abi() {
    case "$1" in
        arm64-v8a) printf '%s\n' aarch64-linux-android ;;
        armeabi-v7a) printf '%s\n' armv7-linux-androideabi ;;
        x86_64) printf '%s\n' x86_64-linux-android ;;
        *) die "Unsupported Desir ABI: $1." ;;
    esac
}

validate_native_tools() {
    require_command rustup
    ndk_cargo_version=$(cargo ndk --version) || die "Existing cargo-ndk 4.1.2 is required."
    [ "$ndk_cargo_version" = 'cargo-ndk 4.1.2' ] ||
        die "cargo-ndk 4.1.2 is required; found $ndk_cargo_version."
    installed_targets=$(CDPATH= cd -- "$rust_dir" && rustup target list --installed)
    for abi in "$@"; do
        target=$(rust_target_for_abi "$abi") || exit 1
        printf '%s\n' "$installed_targets" | grep -Fxq "$target" ||
            die "Rust target $target ($abi) is missing from the selected toolchain."
    done
}

validate_rust() {
    require_command rustc
    require_command cargo
    rust_version=$(CDPATH= cd -- "$rust_dir" && rustc --version)
    case "$rust_version" in
        'rustc 1.100.1'|'rustc 1.100.1 '*) ;;
        *) die "Rust 1.100.1 is required. Select the installed toolchain reporting that version." ;;
    esac
}

find_adb() {
    adb="$sdk_dir/platform-tools/adb"
    [ -x "$adb" ] || die "ADB was not found in $sdk_dir/platform-tools."
}

select_device() {
    find_sdk
    find_adb
    devices=$("$adb" devices) || die "ADB could not list devices."
    if [ -n "${ANDROID_SERIAL:-}" ]; then
        serial=$ANDROID_SERIAL
    else
        attached=$(printf '%s\n' "$devices" | awk 'NR > 1 && NF >= 2 { print $1 }')
        case "$attached" in
            '') die "No Android device attached. Enable USB/wireless debugging and run adb devices -l." ;;
            *'
'*) die "Multiple ADB devices attached. Set ANDROID_SERIAL to a device from adb devices -l." ;;
            *) serial=$attached ;;
        esac
    fi

    device_state=$(printf '%s\n' "$devices" |
        awk -v selected="$serial" 'NR > 1 && $1 == selected { print $2 }')
    [ "$device_state" = "device" ] ||
        die "Selected ADB device is ${device_state:-not attached}. Check adb devices -l and authorize debugging."
}
