#!/usr/bin/env bash
# Hosted CI only. Never point this gate at an existing/local or physical device.
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${GITHUB_REF:-} == refs/heads/review/core-12-candidate ]]
[[ ${RUNNER_ENVIRONMENT:-} == github-hosted && ${ANDROID_SERIAL:-} == emulator-5554 ]]
repo=$PWD
pkg=org.graphdesk.android
runner=$pkg.test/androidx.test.runner.AndroidJUnitRunner
checks=(python3 -B "$repo/tests/core12_emulator_checks.py")
base=b8eb11a227f40f51ec133d44c400cf7ca5c3b6a9
work=$(mktemp -d "${RUNNER_TEMP:?}/core12.XXXXXX")
old="$work/historical"
export ANDROID_USER_HOME="$work/android-user" ANDROID_AVD_HOME="$work/avd"
mkdir "$ANDROID_USER_HOME" "$ANDROID_AVD_HOME"
emulator_pid=
stage=initialization
cleanup() {
    code=$?
    trap - EXIT
    if (( code != 0 )); then
        printf '::error::CORE-12 %s failed during %s (exit %s).\n' "$CASE" "$stage" "$code"
    fi
    if [[ -n "$emulator_pid" ]]; then
        if (( code != 0 )); then
            tail -n 50 "$work/emulator.log" >&2 || true
            timeout 10 adb logcat -b crash -d -t 150 >&2 || true
        fi
        timeout 10 adb emu kill || true
        kill "$emulator_pid" 2>/dev/null || true
        wait "$emulator_pid" || true
    fi
    if [[ -d "$old" ]]; then git worktree remove --force "$old" || true; fi
    rm -rf -- "$work"
    exit "$code"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

printf '### CORE-12 %s (%s)\n\n' "$CASE" "$GITHUB_SHA" >> "$GITHUB_STEP_SUMMARY"
build() {
    local src=$1
    shift
    if ! (cd "$src/apps/android"; ./gradlew --no-daemon --no-build-cache --console=plain \
        -PgraphdeskEmulatorAbi=x86_64 "$@") 2>&1 | tee "$work/gradle.log"; then
        awk '/^e: |^error(\[E[0-9]+\])?: |^Execution failed for task |^> Could not |^> Process / {
            gsub(/%/, "%25"); gsub(/\r/, ""); print "::error::" substr($0,1,400); if (++n == 5) exit
        }' "$work/gradle.log"
        return 1
    fi
}
apk_path=apps/android/app/build/emulator-x86_64/outputs/apk
app="$repo/$apk_path/debug/app-debug.apk"
test_apk="$repo/$apk_path/androidTest/debug/app-debug-androidTest.apk"
tools="$ANDROID_HOME/build-tools/35.0.0"
fingerprint() {
    "$tools/apksigner" verify --print-certs "$1" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p'
}
check_app() {
    local apk=$1 version=$2 badging
    "${checks[@]}" native "$apk"
    badging=$("$tools/aapt2" dump badging "$apk")
    grep -E '^package: |^native-code: ' <<< "$badging"
    if ! grep -Fq "package: name='$pkg' versionCode='$version' " <<< "$badging" || \
       ! grep -Fxq "native-code: 'x86_64'" <<< "$badging"; then
        echo '::error::Unexpected app package, versionCode or native ABI in aapt2 badging.'
        return 1
    fi
}
stage='candidate Gradle assembly'
build "$repo" :app:assembleDebug :app:assembleDebugAndroidTest
stage='candidate APK verification'
check_app "$app" 25
signer=$(fingerprint "$app")
[[ $signer =~ ^[0-9a-f]{64}$ && $signer == "$(fingerprint "$test_apk")" ]]
echo '::notice::Candidate and instrumentation APKs assembled; app verified x86_64 with both native libraries and both APKs share the Debug signer.'

if [[ $CASE != suite ]]; then
    stage='historical checkout and ABI patch'
    case "$CASE" in
        b6de9c8) sha=b6de9c8d072821cfd12c56bc9cce4633ea19d981; version=1; todo=false ;;
        e4c62c0) sha=e4c62c020fd9ae925181448629fedb8c4f73962b; version=25; todo=true ;;
        *) echo "Unknown gate case: $CASE" >&2; exit 1 ;;
    esac
    git worktree add --detach "$old" "$sha"
    # Apply only the reviewed Debug ABI opt-in, not candidate app/core code.
    git diff "$base" HEAD -- apps/android/app/build.gradle.kts > "$work/abi.patch"
    git -C "$old" apply --check "$work/abi.patch"
    git -C "$old" apply "$work/abi.patch"
    stage='historical Gradle assembly'
    build "$old" :app:assembleDebug
    stage='historical APK verification'
    old_apk="$old/$apk_path/debug/app-debug.apk"
    check_app "$old_apk" "$version"
    [[ $signer == "$(fingerprint "$old_apk")" ]]
    stage='historical fixture generation'
    mkdir "$work/original"
    graph_id=$("${checks[@]}" seed "$old" "$sha" "$work/original")
    printf 'Historical build: `%s` (versionCode `%s`); candidate versionCode `25`; matching disposable Debug signer `%s`.\n\n' \
        "$sha" "$version" "$signer" >> "$GITHUB_STEP_SUMMARY"
fi

stage='emulator creation and boot'
printf 'no\n' | avdmanager create avd --name core12 --package "$SYSTEM_IMAGE" --abi x86_64
"$ANDROID_HOME/emulator/emulator" @core12 -port 5554 -accel on -no-window -no-audio \
    -gpu swiftshader_indirect -no-snapshot -no-boot-anim > "$work/emulator.log" 2>&1 &
emulator_pid=$!
timeout 240 bash -euc '
    adb wait-for-device
    until [[ $(adb shell getprop sys.boot_completed | tr -d "\r") == 1 ]]; do sleep 2; done
'
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(adb shell getprop ro.product.cpu.abi | tr -d '\r') == x86_64 ]]
[[ $(adb shell getprop ro.build.version.sdk | tr -d '\r') == 35 ]]
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell ime list -s

instrument() {
    local phase=$1 code=0
    shift
    stage="instrumentation ($phase)"
    timeout 900 adb shell am instrument -w -r "$@" "$runner" \
        | tee "$work/$phase.log" || code=$?
    "${checks[@]}" results "$phase" "$work/$phase.log" "$code"
}

if [[ $CASE == suite ]]; then
    stage='suite APK installation'
    adb install "$app"
    adb install -t "$test_apk"
    instrument suite -e notClass "$pkg.Core12UpgradeTest"
    exit
fi

snapshot() {
    local name=$1
    adb shell am force-stop "$pkg"
    mkdir "$work/$name"
    adb exec-out run-as "$pkg" tar -cf - no_backup | tar -xf - -C "$work/$name"
}
launch() {
    local label=$1 ui=/data/local/tmp/core12-window.xml
    adb shell am start -W -n "$pkg/.MainActivity"
    for ((attempt=1; attempt<=10; attempt++)); do
        adb shell rm -f "$ui"
        if timeout 12 adb shell uiautomator dump "$ui" && \
            adb exec-out cat "$ui" > "$work/window.xml"; then
            if "${checks[@]}" window "$work/window.xml"; then
                echo "$label: MainActivity exposed the historical graph title or note"
                adb shell rm -f "$ui"
                return 0
            fi
        fi
    done
    echo "::error::$label: MainActivity did not expose the historical graph title or note" >&2
    if [[ -s "$work/window.xml" ]]; then "${checks[@]}" window "$work/window.xml" --diagnose || true; fi
    return 1
}

stage='historical APK installation and fixture load'
adb install "$old_apk"
adb shell run-as "$pkg" mkdir -p no_backup/recovery
graph=graphdesk-foundation.sqlite3
recovery="recovery/$graph_id.sqlite3"
for file in "$graph" "$recovery"; do
    # Binary data goes through stdin, not an external/shared Android directory.
    adb shell -T "run-as $pkg sh -c 'cat > no_backup/$file'" < "$work/original/$file"
done
printf '%s\n' "$graph_id" | adb shell -T "run-as $pkg sh -c 'cat > no_backup/core12-emulator-fixture'"
stage='historical app launch and database comparison'
launch historical
snapshot historical
"${checks[@]}" compare historical "$work/original" "$work/historical/no_backup" "$graph_id"

# Real Package Manager update. Never uninstall, clear data, or allow a downgrade.
stage='in-place Android package update and sandbox retention'
adb install -r "$app"
snapshot retained
for file in "$graph" "$recovery" graph-library.json core12-emulator-fixture; do
    cmp "$work/historical/no_backup/$file" "$work/retained/no_backup/$file"
done
echo 'Package Manager in-place update retained graph, recovery store and catalog bytes before first candidate open.' \
    >> "$GITHUB_STEP_SUMMARY"
echo '::notice::Package Manager in-place update retained graph, recovery and catalog bytes before candidate open.'
stage='candidate app launch after update'
adb install -t "$test_apk"
launch candidate
adb shell am force-stop "$pkg"
for phase in upgrade reopen; do
    instrument "$phase" -e class "$pkg.Core12UpgradeTest#inspectHistoricalUpgrade" \
        -e graphId "$graph_id" -e todo "$todo"
    stage="database comparison ($phase)"
    snapshot "$phase"
    "${checks[@]}" compare "$phase" "$work/original" "$work/$phase/no_backup" "$graph_id"
done
instrument recovery -e class "$pkg.Core12UpgradeTest#exerciseHistoricalUpgrade" \
    -e graphId "$graph_id" -e todo "$todo"
stage='post-recovery integrity and search verification'
snapshot post-recovery
"${checks[@]}" compare post-recovery "$work/original" "$work/post-recovery/no_backup" "$graph_id"
