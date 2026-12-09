#!/usr/bin/env bash
set -euo pipefail

readonly REQUIRED_JDK_MAJOR="21"
readonly REQUIRED_NDK_VERSION="29.0.14206865"
readonly DEFAULT_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-${HOME}/Library/Android/sdk}}"
readonly HOMEBREW_JDK_DIR="/opt/homebrew/opt/openjdk@21"

check_jdk() {
    local jdk_ok=0
    if [[ -d "$HOMEBREW_JDK_DIR" ]]; then
        export JAVA_HOME="$HOMEBREW_JDK_DIR/libexec/openjdk.jdk/Contents/Home"
        export PATH="$JAVA_HOME/bin:$PATH"
    fi

    if command -v java >/dev/null 2>&1; then
        local version_output
        version_output=$(java -version 2>&1 || true)
        if [[ "$version_output" =~ (version \"21|build 21) ]]; then
            jdk_ok=1
        fi
    fi

    if [[ "$jdk_ok" -eq 1 ]]; then
        echo "[OK] JDK 21 is available: $(java -version 2>&1 | head -n 1)"
        return 0
    else
        echo "[FAIL] JDK 21 is not available" >&2
        return 1
    fi
}

check_ndk() {
    local sdk_root="$DEFAULT_SDK_ROOT"
    local ndk_props="$sdk_root/ndk/$REQUIRED_NDK_VERSION/source.properties"

    if [[ -f "$ndk_props" ]]; then
        echo "[OK] NDK $REQUIRED_NDK_VERSION is installed at $sdk_root/ndk/$REQUIRED_NDK_VERSION"
        return 0
    else
        echo "[FAIL] Android NDK $REQUIRED_NDK_VERSION is missing (checked $ndk_props)" >&2
        return 1
    fi
}

verify_all() {
    local status=0
    echo "=== Verifying Build Environment ==="
    check_jdk || status=1
    check_ndk || status=1

    if [[ "$status" -eq 0 ]]; then
        echo "=== Verification SUCCESS: Host environment is ready ==="
        return 0
    else
        echo "=== Verification FAILED: Missing dependencies detected ===" >&2
        return 1
    fi
}

install_env() {
    echo "=== Setting up Host Build Environment ==="

    # 1. OpenJDK 21 via Homebrew
    if ! check_jdk >/dev/null 2>&1; then
        echo "Installing openjdk@21 via Homebrew..."
        brew install openjdk@21
    fi

    if [[ -d "$HOMEBREW_JDK_DIR" ]]; then
        export JAVA_HOME="$HOMEBREW_JDK_DIR/libexec/openjdk.jdk/Contents/Home"
        export PATH="$JAVA_HOME/bin:$PATH"
    fi

    # 2. Android SDK & cmdline-tools
    local sdk_root="$DEFAULT_SDK_ROOT"
    mkdir -p "$sdk_root"

    local sdkmanager_bin=""
    if [[ -x "$sdk_root/cmdline-tools/latest/bin/sdkmanager" ]]; then
        sdkmanager_bin="$sdk_root/cmdline-tools/latest/bin/sdkmanager"
    elif command -v sdkmanager >/dev/null 2>&1; then
        sdkmanager_bin=$(command -v sdkmanager)
    elif [[ -x "/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin/sdkmanager" ]]; then
        sdkmanager_bin="/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin/sdkmanager"
    fi

    if [[ -z "$sdkmanager_bin" ]]; then
        echo "Installing android-commandlinetools via Homebrew..."
        brew install --cask android-commandlinetools || true
        if [[ -x "/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin/sdkmanager" ]]; then
            sdkmanager_bin="/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin/sdkmanager"
        fi
    fi

    # 3. Android NDK r29
    if ! check_ndk >/dev/null 2>&1; then
        echo "Installing NDK $REQUIRED_NDK_VERSION via sdkmanager..."
        if [[ -n "$sdkmanager_bin" ]]; then
            yes | "$sdkmanager_bin" --sdk_root="$sdk_root" "ndk;$REQUIRED_NDK_VERSION" "platform-tools"
        else
            echo "Error: sdkmanager not found to install NDK" >&2
            return 1
        fi
    fi

    echo "=== Setup complete, verifying ==="
    verify_all
}

case "${1:-install}" in
    --verify|-v)
        verify_all
        ;;
    install|--install)
        install_env
        ;;
    *)
        echo "Usage: $0 [--verify | --install]" >&2
        exit 2
        ;;
esac
