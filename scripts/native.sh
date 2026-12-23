#!/bin/sh
set -eu

root_dir=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd -P)
android_dir="$root_dir/android"
rust_dir="$root_dir/rust"
. "$root_dir/scripts/environment.sh"
cd "$rust_dir"

stage=$1
output=$2
shift 2

case "$(uname -s)" in
    Darwin) host_library=libdesir_core.dylib ;;
    Linux) host_library=libdesir_core.so ;;
    *) die "Unsupported native build host." ;;
esac

generate_kotlin() {
    "$1/desir-bindgen" generate "$2" --language kotlin --no-format \
        --metadata-no-deps --out-dir "$3"
}

case "$stage" in
    host)
        validate_rust
        host_target=$(rustc -vV | sed -n 's/^host: //p')
        cargo build --locked --target "$host_target" --target-dir target/desir-host \
            -p music-ffi --features bindgen --lib --bin desir-bindgen
        cp "target/desir-host/$host_target/debug/$host_library" \
            "target/desir-host/$host_target/debug/desir-bindgen" "$output/"
        ;;
    bindings)
        host_dir=$1
        generate_kotlin "$host_dir" "$host_dir/$host_library" "$output"
        ;;
    jni)
        profile=$1
        host_dir=$2
        bindings_dir=$3
        api=$4
        shift 4
        [ "$#" -gt 0 ] || die "At least one Android ABI is required."
        validate_rust
        find_sdk
        find_ndk
        validate_native_tools "$@"
        ANDROID_NDK_HOME=$ndk_dir
        export ANDROID_NDK_HOME
        case "$profile" in
            dev) profile_dir=debug ;;
            release) profile_dir=release ;;
            *) die "Unknown Cargo profile: $profile." ;;
        esac

        # Reserve a separate, disposable directory for target-generated bindings.
        check_dir=$(mktemp -d "${output}.interfaces.XXXXXX")
        trap 'rm -rf -- "$check_dir"' 0
        for abi in "$@"; do
            cargo ndk -t "$abi" -P "$api" -o "$output" \
                build --locked --lib -p music-ffi --profile "$profile" \
                --target-dir target/desir-android
            library="$output/$abi/libdesir_core.so"
            [ -s "$library" ] || die "cargo-ndk did not produce $library."

            target=$(rust_target_for_abi "$abi")
            unstripped="target/desir-android/$target/$profile_dir/libdesir_core.so"
            generate_kotlin "$host_dir" "$unstripped" "$check_dir/$abi"
            diff -qr "$bindings_dir" "$check_dir/$abi" ||
                die "UniFFI interface differs between host and $abi ($profile)."
            printf 'UniFFI bindings match %s (%s).\n' "$abi" "$profile"
        done
        ;;
    *) die "Unknown native build stage: $stage." ;;
esac
