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
b6=b6de9c8d072821cfd12c56bc9cce4633ea19d981
v25=12d5a9931cbda094ee23014cee2f7fd70b58731b
e4=e4c62c020fd9ae925181448629fedb8c4f73962b
work=$(mktemp -d "${RUNNER_TEMP:?}/core12.XXXXXX")
old="$work/historical"
baseline_src="$work/baseline-src"
export ANDROID_USER_HOME="$work/android-user" ANDROID_AVD_HOME="$work/avd"
mkdir "$ANDROID_USER_HOME" "$ANDROID_AVD_HOME"
emulator_pid=
stage=initialization
annotate() {
    local level=$1 title=$2 text=${3-}
    "${checks[@]}" announce "$level" "$title" <<<"$text" || \
        printf '::%s title=%s::%s\n' "$level" "${title//[:\r\n]/ }" "${text:0:800}"
}
cleanup() {
    code=$?
    trap - EXIT
    if (( code != 0 )); then
        printf '::error::CORE-12 %s failed during %s (exit %s).\n' "${CASE:-unknown}" "$stage" "$code"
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
    for tree in "$old" "$baseline_src"; do
        if [[ -d "$tree" ]]; then
            git worktree remove --force "$tree" || true
        fi
    done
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
    local apk=$1 version=$2 badging summary
    "${checks[@]}" native "$apk"
    badging=$("$tools/aapt2" dump badging "$apk")
    summary=$(grep -E '^package: |^native-code: ' <<< "$badging")
    printf '%s\n' "$summary"
    if ! grep -Fq "package: name='$pkg' versionCode='$version' " <<< "$badging" || \
       ! grep -Fxq "native-code: 'x86_64'" <<< "$badging"; then
        annotate error "CORE-12 APK verification" "Unexpected app package, versionCode or native ABI for $apk (expected $pkg versionCode=$version x86_64): $summary"
        return 1
    fi
}
install_apk() {
    local label=$1 rc=0 out
    shift
    out=$(timeout 120 adb install "$@" 2>&1) || rc=$?
    if (( rc != 0 )) || grep -Eq '^(Failure|Error)' <<<"$out"; then
        annotate error "CORE-12 install" "$label: adb install failed (exit $rc): $out"
        return $(( rc != 0 ? rc : 1 ))
    fi
}
stage='candidate Gradle assembly'
build "$repo" :app:assembleDebug :app:assembleDebugAndroidTest
stage='candidate APK verification'
check_app "$app" 25
signer=$(fingerprint "$app")
[[ $signer =~ ^[0-9a-f]{64}$ && $signer == "$(fingerprint "$test_apk")" ]]
echo '::notice::Candidate and instrumentation APKs assembled; app verified x86_64 with both native libraries and both APKs share the Debug signer.'

baseline_sha=
fixture_sha=
fixture_mode=rich
fixture_todo=false
fixture_recovery=
app_version=
if [[ $CASE != suite ]]; then
    stage='baseline and fixture checkout preparation'
    case "$CASE" in
        v25-b6) baseline_sha=$v25; fixture_sha=$b6; fixture_todo=false; fixture_recovery=2; app_version=25 ;;
        v25-e4) baseline_sha=$v25; fixture_sha=$e4; fixture_todo=true; fixture_recovery=3; app_version=25 ;;
        b6-open) fixture_sha=$b6; fixture_mode=compatible; fixture_todo=false; fixture_recovery=2; app_version=1 ;;
        b6-incompatible) fixture_sha=$b6; fixture_todo=false; fixture_recovery=2; app_version=1 ;;
        *) echo "Unknown gate case: $CASE" >&2; exit 1 ;;
    esac
    git worktree add --detach "$old" "$fixture_sha"
    if [[ -n "$baseline_sha" ]]; then
        git worktree add --detach "$baseline_src" "$baseline_sha"
        app_src=$baseline_src
    else
        app_src=$old
    fi
    # Apply only the reviewed Debug ABI opt-in, not candidate app/core code.
    git diff "$base" HEAD -- apps/android/app/build.gradle.kts > "$work/abi.patch"
    git -C "$app_src" apply --check "$work/abi.patch"
    git -C "$app_src" apply "$work/abi.patch"
    stage='baseline or historical Gradle assembly'
    build "$app_src" :app:assembleDebug
    stage='baseline or historical APK verification'
    old_apk="$app_src/$apk_path/debug/app-debug.apk"
    check_app "$old_apk" "$app_version"
    [[ $signer == "$(fingerprint "$old_apk")" ]]
    stage='fixture generation'
    mkdir "$work/original"
    if [[ $fixture_mode == compatible ]]; then
        graph_id=$("${checks[@]}" seed-compatible "$old" "$fixture_sha" "$work/original")
    else
        graph_id=$("${checks[@]}" seed "$old" "$fixture_sha" "$work/original")
    fi
    if [[ -n "$baseline_sha" ]]; then
        printf 'Executed shipped v25 baseline `%s` (versionCode `%s`); exact historical fixture source `%s` (plain/TODO `%s`, recovery v%s); candidate versionCode `25`; matching disposable Debug signer `%s`.\n\n' \
            "$baseline_sha" "$app_version" "$fixture_sha" "$fixture_todo" "$fixture_recovery" "$signer" >> "$GITHUB_STEP_SUMMARY"
    else
        printf 'Historical b6de9c8 APK `%s` (versionCode `1`); %s fixture injection from exact source `%s` (recovery v%s); candidate versionCode `25`; matching disposable Debug signer `%s`.\n\n' \
            "$fixture_sha" "$fixture_mode" "$fixture_sha" "$fixture_recovery" "$signer" >> "$GITHUB_STEP_SUMMARY"
    fi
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

if [[ $CASE == suite ]]; then
    stage='suite APK installation'
    install_apk "suite app APK" "$app"
    install_apk "suite test APK" -t "$test_apk"
    stage='focused suite instrumentation'
    suite_dir="$work/suite"
    mkdir "$suite_dir"
    manifest="$suite_dir/manifest.tsv"
    : > "$manifest"
    mapfile -t suite_tests < <("${checks[@]}" suite-tests)
    for test in "${suite_tests[@]}"; do
        safe=${test//#/.}
        log="$suite_dir/$safe.log"
        logcat="$suite_dir/$safe.logcat"
        stage="suite method $test"
        adb logcat -c >/dev/null 2>&1 || true
        code=0
        timeout 240 adb shell am instrument -w -r -e class "$pkg.$test" "$runner" >"$log" 2>&1 || code=$?
        if (( code != 0 )) || grep -q 'FAILURES!!!' "$log"; then
            adb shell am force-stop "$pkg" >/dev/null 2>&1 || true
            adb logcat -d -v brief -t 300 >"$logcat" 2>&1 || true
        else
            : > "$logcat"
        fi
        printf '%s\t%s\t%s\t%s\n' "$test" "$code" "$safe.log" "$safe.logcat" >> "$manifest"
        adb shell am force-stop "$pkg" >/dev/null 2>&1 || true
    done
    stage='focused suite report'
    "${checks[@]}" suite-results "$suite_dir"
    exit
fi

instrument() {
    local phase=$1 code=0
    shift
    stage="instrumentation ($phase)"
    adb logcat -c >/dev/null 2>&1 || true
    timeout 300 adb shell am instrument -w -r "$@" "$runner" > "$work/$phase.log" 2>&1 || code=$?
    if (( code != 0 )); then
        adb shell am force-stop "$pkg" >/dev/null 2>&1 || true
        adb logcat -d -v brief -t 300 > "$work/$phase.logcat" 2>&1 || true
        "${checks[@]}" results "$phase" "$work/$phase.log" "$code" "$work/$phase.logcat"
    else
        "${checks[@]}" results "$phase" "$work/$phase.log" "$code"
    fi
}
snapshot() {
    local name=$1 attempt rc=0 out
    for attempt in 1 2 3; do
        out=$(timeout 30 adb shell am force-stop "$pkg" 2>&1) || rc=$?
        if (( rc != 0 )); then
            annotate error "CORE-12 snapshot" "$name: am force-stop failed during $stage (exit $rc): $out"
            return 1
        fi
        rm -rf -- "$work/$name"
        if ! mkdir "$work/$name"; then
            annotate error "CORE-12 snapshot" "$name: could not create snapshot directory $work/$name during $stage"
            return 1
        fi
        : > "$work/snapshot.tar"
        : > "$work/snapshot.err"
        rc=0
        timeout 60 adb exec-out run-as "$pkg" tar -cf - no_backup > "$work/snapshot.tar" 2>"$work/snapshot.err" || rc=$?
        if (( rc == 0 )) && [[ -s "$work/snapshot.tar" ]] && \
           tar -xf "$work/snapshot.tar" -C "$work/$name" 2>>"$work/snapshot.err"; then
            return 0
        fi
        annotate notice "CORE-12 snapshot retry" "$name attempt $attempt/3 during $stage: adb exit $rc, bytes $(wc -c < "$work/snapshot.tar" | tr -d ' '), $(head -c 1200 "$work/snapshot.err")"
    done
    annotate error "CORE-12 snapshot" "$name: app sandbox snapshot failed during $stage after 3 attempts (last exit $rc): $(head -c 2000 "$work/snapshot.err")"
    return 1
}
last_dump=
dump_window() {
    local ui=/data/local/tmp/core12-window.xml dump_out cat_err rc=0 cat_rc=0
    timeout 10 adb shell rm -f "$ui" >/dev/null 2>&1 || true
    dump_out=$(timeout 12 adb shell uiautomator dump "$ui" 2>&1 | tr -d '\r') || rc=$?
    : > "$work/window.xml"
    if (( rc == 0 )); then
        cat_err=$(timeout 12 adb exec-out cat "$ui" 2>&1 > "$work/window.xml") || cat_rc=$?
    else
        cat_err="skipped because uiautomator dump failed"
    fi
    last_dump="uiautomator dump exit $rc: ${dump_out:-<no output>}; cat exit $cat_rc: ${cat_err:-<no error>}; window.xml bytes $(wc -c < "$work/window.xml" | tr -d ' ')"
    (( rc == 0 && cat_rc == 0 ))
}
diagnose_window() {
    local label=$1
    shift
    if [[ -s "$work/window.xml" ]]; then
        "${checks[@]}" window "$work/window.xml" "$@" --diagnose || true
    else
        annotate notice "CORE-12 MainActivity window" "$label: window.xml is empty after dump/cat. Last dump: ${last_dump:-none}"
    fi
}
start_activity() {
    local label=$1 rc=0 start
    start=$(timeout 60 adb shell am start -W -n "$pkg/.MainActivity" 2>&1 | tr -d '\r') || rc=$?
    if (( rc != 0 )) || grep -Eq '^(Error|Exception)|^Status: (error|timeout)' <<<"$start"; then
        annotate error "CORE-12 launch" "$label: am start -W failed (exit $rc): $start"
        return 1
    fi
    printf '%s\n' "$start"
    LAST_START_STATUS="exit $rc: $start"
}
launch() {
    local label=$1 attempt dump_log="" ui=/data/local/tmp/core12-window.xml
    start_activity "$label" >/dev/null || return 1
    for ((attempt=1; attempt<=10; attempt++)); do
        if dump_window; then
            if "${checks[@]}" window "$work/window.xml"; then
                echo "$label: MainActivity exposed the historical graph title or note"
                timeout 10 adb shell rm -f "$ui" >/dev/null 2>&1 || true
                return 0
            fi
        fi
        dump_log+="attempt $attempt: $last_dump"$'\n'
    done
    annotate error "CORE-12 launch" "$label: MainActivity did not expose the historical graph title or note; am start -W ${LAST_START_STATUS:-unavailable}; $dump_log"
    diagnose_window "$label"
    return 1
}
launch_failure() {
    local label=$1 attempt dump_log="" ui=/data/local/tmp/core12-window.xml
    start_activity "$label" >/dev/null || return 1
    for ((attempt=1; attempt<=10; attempt++)); do
        if dump_window; then
            if "${checks[@]}" window "$work/window.xml" --failure; then
                echo "$label: exact OpenFailed/Conflict labels observed"
                timeout 10 adb shell rm -f "$ui" >/dev/null 2>&1 || true
                return 0
            fi
        fi
        dump_log+="attempt $attempt: $last_dump"$'\n'
    done
    annotate error "CORE-12 launch" "$label: expected exact b6de9c8 OpenFailed/Conflict labels were not observed; am start -W ${LAST_START_STATUS:-unavailable}; $dump_log"
    diagnose_window "$label" --failure
    return 1
}
inject_fixture() {
    local out rc=0
    out=$(timeout 30 adb shell run-as "$pkg" mkdir -p no_backup/recovery 2>&1) || rc=$?
    if (( rc != 0 )); then
        annotate error "CORE-12 fixture" "Could not create the app-private fixture directory during $stage (exit $rc): $out"
        return 1
    fi
    local graph=graphdesk-foundation.sqlite3 recovery="recovery/$graph_id.sqlite3"
    for file in "$graph" "$recovery"; do
        # Binary data goes through stdin, not an external/shared Android directory.
        rc=0
        out=$(timeout 30 adb shell -T "run-as $pkg sh -c 'cat > no_backup/$file'" < "$work/original/$file" 2>&1) || rc=$?
        if (( rc != 0 )); then
            annotate error "CORE-12 fixture" "Could not inject $file into the app sandbox during $stage (exit $rc): $out"
            return 1
        fi
    done
    rc=0
    out=$(printf '%s\n' "$graph_id" | timeout 30 adb shell -T "run-as $pkg sh -c 'cat > no_backup/core12-emulator-fixture'" 2>&1) || rc=$?
    if (( rc != 0 )); then
        annotate error "CORE-12 fixture" "Could not record the fixture graph ID in the app sandbox during $stage (exit $rc): $out"
        return 1
    fi
    rc=0
    out=$(timeout 30 adb shell run-as "$pkg" chmod 600 "no_backup/$graph" "no_backup/$recovery" "no_backup/core12-emulator-fixture" 2>&1) || rc=$?
    if (( rc != 0 )); then
        annotate error "CORE-12 fixture" "Could not enforce private fixture file modes during $stage (exit $rc): $out"
        return 1
    fi
}

if [[ $CASE == b6-incompatible ]]; then
    stage='b6de9c8 incompatible fixture installation'
    install_apk "historical b6de9c8 APK" "$old_apk"
    inject_fixture
    stage='b6de9c8 rich fixture activation failure proof'
    launch_failure "b6de9c8 rich fixture"
    snapshot incompatible
    stage='historical incompatible database comparison'
    "${checks[@]}" compare incompatible "$work/original" "$work/incompatible/no_backup" "$graph_id"
    exit
fi

if [[ $CASE == b6-open ]]; then
    stage='b6de9c8 compatible fixture installation'
    install_apk "historical b6de9c8 APK" "$old_apk"
    inject_fixture
    stage='b6de9c8 compatible fixture open proof'
    launch "b6de9c8 compatible fixture"
    snapshot historical-open
    stage='compatible historical database comparison'
    "${checks[@]}" compare historical-open "$work/original" "$work/historical-open/no_backup" "$graph_id"
    exit
fi

stage='baseline APK installation'
install_apk "baseline APK" "$old_apk"
stage='baseline fixture injection'
inject_fixture
stage='baseline app launch'
launch baseline
stage='baseline snapshot'
snapshot baseline
stage='baseline database comparison'
"${checks[@]}" compare baseline "$work/original" "$work/baseline/no_backup" "$graph_id"

# Real Package Manager update. Never uninstall, clear data, or allow a downgrade.
stage='in-place Android package update'
install_apk "candidate update APK" -r "$app"
stage='in-place package update sandbox retention'
snapshot retained
for file in graphdesk-foundation.sqlite3 "recovery/$graph_id.sqlite3" graph-library.json core12-emulator-fixture; do
    cmp "$work/baseline/no_backup/$file" "$work/retained/no_backup/$file"
done
echo 'Package Manager in-place update retained graph, recovery store and catalog bytes before first candidate open.' \
    >> "$GITHUB_STEP_SUMMARY"
echo '::notice::Package Manager in-place update retained graph, recovery and catalog bytes before candidate open.'
stage='candidate test APK installation'
install_apk "candidate test APK" -t "$test_apk"
stage='candidate app launch after update'
launch candidate
timeout 30 adb shell am force-stop "$pkg" || true
for phase in upgrade reopen; do
    instrument "$phase" -e class "$pkg.Core12UpgradeTest#inspectHistoricalUpgrade" \
        -e graphId "$graph_id" -e todo "$fixture_todo"
    stage="snapshot ($phase)"
    snapshot "$phase"
    stage="database comparison ($phase)"
    "${checks[@]}" compare "$phase" "$work/original" "$work/$phase/no_backup" "$graph_id"
done
instrument recovery -e class "$pkg.Core12UpgradeTest#exerciseHistoricalUpgrade" \
    -e graphId "$graph_id" -e todo "$fixture_todo"
stage='post-recovery snapshot'
snapshot post-recovery
stage='post-recovery integrity and search verification'
"${checks[@]}" compare post-recovery "$work/original" "$work/post-recovery/no_backup" "$graph_id"
