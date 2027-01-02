#!/usr/bin/env bash
# CLI helper for the usual App Groups build tasks.
#
# Usage: ./dev.sh <command> [version]
#
# Version selection (debug, release, bundle, ci, install):
#   v1.2.3          a tag: derives versionName and versionCode exactly like the release workflow
#   --code N        explicit versionCode
#   --name X.Y.Z    explicit versionName
#   --bump          versionCode higher than anything already installed: reads it from the
#                   connected device, or from the newest git tag when no device is attached
# Without them the build falls back to the Gradle defaults (versionCode 1, versionName 1.0),
# which Android refuses to install over any released build.
#
# Commands:
#   debug       assembleDebug (shows the APK path)
#   release     assembleRelease, signed when keys are available (shows the APK path)
#   bundle      bundleRelease (AAB)
#   test        unit tests
#   lint        Android lint on the debug variant
#   ci          what CI runs: test + lint + debug build
#   install     install the debug build on the connected device (accepts a version, e.g. --bump)
#   install-release  install the release build on the connected device (same signature as the published APK)
#   uninstall   uninstall the debug build from the connected device
#   status      what is installed on the device and what the local APKs are (version + signature)
#   clean       clean the build outputs
#   gradle      run any other Gradle task, e.g. ./dev.sh gradle dependencies
#   help        this message

set -euo pipefail
cd "$(dirname "$0")"

PACKAGE=it.armando.appgroups

# Gradle 8.x cannot run on Java 25+ (the system default here), so pin the local JDK 21 when available.
if [ -d /usr/lib/jvm/java-21-temurin-jdk ]; then
    export JAVA_HOME=/usr/lib/jvm/java-21-temurin-jdk
fi

sdk_dir() {
    grep '^sdk\.dir=' local.properties 2>/dev/null | cut -d= -f2-
}

adb_path() {
    local adb="$1/platform-tools/adb"
    [ -x "$adb" ] && echo "$adb"
}

# Reads the app's versionCode and versionName from the connected device. Prints "code name" or nothing.
installed_version() {
    local adb
    adb=$(adb_path "$(sdk_dir)") || return 0
    local out
    out=$("$adb" shell dumpsys package "$PACKAGE" 2>/dev/null) || return 0
    local code name
    code=$(sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' <<<"$out" | head -1)
    name=$(sed -n 's/.*versionName="*\(.*[^"]\)"*$/\1/p' <<<"$out" | head -1)
    if [ -n "$code" ]; then
        echo "$code ${name:-unknown}"
    fi
}

# versionCode from the newest vX.Y.Z tag, same formula as the release workflow. Prints "code name" or nothing.
tagged_version() {
    local tag
    tag=$(git tag -l 'v*' --sort=-v:refname | head -1) || return 0
    [ -n "$tag" ] || return 0
    if ! [[ "$tag" =~ ^v([0-9]{1,3})\.([0-9]{1,3})\.([0-9]{1,3})$ ]]; then
        return 0
    fi
    local major=${BASH_REMATCH[1]} minor=${BASH_REMATCH[2]} patch=${BASH_REMATCH[3]}
    echo "$((10#$major * 1000000 + 10#$minor * 1000 + 10#$patch)) ${tag#v}"
}

# Builds the -P flags for the requested version; with none, Gradle defaults apply.
VERSION_ARGS=()
version_flags() {
    while [ $# -gt 0 ]; do
        case "$1" in
            --bump)
                local source
                source=$(installed_version || true)
                if [ -z "$source" ]; then
                    source=$(tagged_version || true)
                fi
                if [ -z "$source" ]; then
                    echo "Nothing to bump from: no device attached and no v-tag in git. Pass --code N." >&2
                    exit 1
                fi
                local code name
                read -r code name <<<"$source"
                VERSION_ARGS+=("-PappVersionCode=$((code + 1))" "-PappVersionName=$name")
                echo "Version: code $((code + 1)) (bumped from $code), name $name"
                shift
                ;;
            v*)
                if ! [[ "$1" =~ ^v([0-9]{1,3})\.([0-9]{1,3})\.([0-9]{1,3})$ ]]; then
                    echo "Version '$1' must look like v1.2.3" >&2
                    exit 1
                fi
                local major=${BASH_REMATCH[1]} minor=${BASH_REMATCH[2]} patch=${BASH_REMATCH[3]}
                VERSION_ARGS+=("-PappVersionName=${1#v}")
                # 1.2.3 -> 1002003: strictly increasing as long as each part stays below 1000 (same formula as CI).
                VERSION_ARGS+=("-PappVersionCode=$((10#$major * 1000000 + 10#$minor * 1000 + 10#$patch))")
                shift
                ;;
            --code)
                [[ "${2:-}" =~ ^[0-9]+$ ]] || { echo "--code needs a number" >&2; exit 1; }
                VERSION_ARGS+=("-PappVersionCode=$2")
                shift 2
                ;;
            --name)
                [ -n "${2:-}" ] || { echo "--name needs a value" >&2; exit 1; }
                VERSION_ARGS+=("-PappVersionName=$2")
                shift 2
                ;;
            *)
                echo "Unknown option: $1 (supported: v1.2.3, --code N, --name X.Y.Z, --bump)" >&2
                exit 1
                ;;
        esac
    done
}

run() {
    echo "+ ./gradlew $*"
    ./gradlew "$@" --console=plain
}

show_apk() {
    local apk="$1"
    if [ -f "$apk" ]; then
        echo
        echo "APK: $apk ($(du -h "$apk" | cut -f1))"
    fi
}

case "${1:-help}" in
    debug)
        shift
        version_flags "$@"
        run assembleDebug "${VERSION_ARGS[@]}"
        show_apk app/build/outputs/apk/debug/app-debug.apk
        ;;
    release)
        shift
        version_flags "$@"
        run assembleRelease "${VERSION_ARGS[@]}"
        show_apk app/build/outputs/apk/release/app-release.apk
        ;;
    bundle)
        shift
        version_flags "$@"
        run bundleRelease "${VERSION_ARGS[@]}"
        if [ -f app/build/outputs/bundle/release/app-release.aab ]; then
            echo
            echo "AAB: app/build/outputs/bundle/release/app-release.aab"
        fi
        ;;
    ci)
        shift
        version_flags "$@"
        run testDebugUnitTest lintDebug assembleDebug "${VERSION_ARGS[@]}"
        show_apk app/build/outputs/apk/debug/app-debug.apk
        ;;
    test)
        run testDebugUnitTest
        ;;
    lint)
        run lintDebug
        ;;
    install)
        shift
        version_flags "$@"
        run installDebug "${VERSION_ARGS[@]}"
        ;;
    install-release)
        shift
        version_flags "$@"
        run installRelease "${VERSION_ARGS[@]}"
        ;;
    uninstall)
        run uninstallDebug
        ;;
    status)
        sdk=$(sdk_dir)
        bt=$(ls -d "$sdk"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
        echo "== device"
        installed=$(installed_version || true)
        if [ -n "$installed" ]; then
            echo "installed: versionCode/name $installed"
        else
            echo "no device attached, or the app is not installed on it"
        fi
        echo "== local APKs"
        for variant in debug release; do
            apk="app/build/outputs/apk/$variant/app-$variant.apk"
            if [ -f "$apk" ]; then
                info=$("$bt/aapt2" dump badging "$apk" 2>/dev/null | head -1 | grep -o "versionCode='[0-9]*' versionName='[^']*'" || true)
                signer=$("$bt/apksigner" verify --print-certs "$apk" 2>/dev/null | grep "certificate DN" | head -1 | sed 's/.*DN: //' || true)
                echo "$variant: ${info:-no version info} — signed: ${signer:-unknown}"
            else
                echo "$variant: not built"
            fi
        done
        ;;
    clean)
        run clean
        ;;
    gradle)
        shift
        run "$@"
        ;;
    help|-h|--help|*)
        grep '^#   ' "$0" | sed 's/^#   //'
        ;;
esac
