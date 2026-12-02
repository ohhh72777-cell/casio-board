#!/usr/bin/env bash
# Runs the real app on an Android emulator: types calculations with the emulator's keyboard,
# then reads the result the app saved. Fails on a wrong answer or any crash.
set -uo pipefail
APK="$1"
PKG=com.tarek.casioboard
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "Android API level: $SDK"

adb shell input keyevent 82 || true            # unlock the screen
adb install -r "$APK" || { echo "FAIL: install"; exit 1; }
adb logcat -c || true

saved_result() {
  adb shell run-as $PKG cat shared_prefs/calc_state.xml 2>/dev/null | tr -d '\r' \
    | grep -o 'name="result">[^<]*' | sed 's/.*>//' || true
}

start_app() {
  adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null
  sleep 2
  adb shell input keyevent KEYCODE_ESCAPE        # AC
}

leave_app() {                                     # onPause saves the calculator state
  adb shell input keyevent KEYCODE_HOME
  sleep 2
}

FAILS=0
check() {                                         # check "<what>" "<expected saved result>"
  local got; got=$(saved_result)
  if [ "$got" == "$2" ]; then echo "OK    $1 → $got"; else
    echo "FAIL  $1: expected '$2', got '$got'"; FAILS=$((FAILS+1))
    adb shell run-as $PKG cat shared_prefs/calc_state.xml 2>/dev/null | tr -d '\r' | grep -E 'elements|result|"cursor"' | head -5
  fi
}

calc() {                                          # calc "<typed text>" "<expected>"
  start_app
  adb shell input text "'$1'"
  adb shell input keyevent KEYCODE_ENTER
  sleep 1
  leave_app
  check "$1" "$2"
}

calc '2+3*4'      'Q|14|1'
calc '(2+3)*4'    'Q|20|1'
calc '1/3+1/3'    'Q|2|3'
calc '0.1+0.2'    'Q|3|10'
calc 'sin(30)'    'Q|1|2'
calc 'sqrt(8)'    'S|2|1|2'
calc '2^10'       'Q|1024|1'
calc '5!'         'Q|120|1'
calc '5/0'        ''                              # Math ERROR: no result, and no crash

# DEL (backspace): 12 ⌫ 3 = 13
start_app
adb shell input text '12'
adb shell input keyevent KEYCODE_DEL
adb shell input text '3'
adb shell input keyevent KEYCODE_ENTER
sleep 1; leave_app
check 'DEL key' 'Q|13|1'

# Rotation keeps what is being typed: 7*6, rotate to landscape and back, then =
adb shell settings put system accelerometer_rotation 0
start_app
adb shell input text '7*6'
adb shell settings put system user_rotation 1; sleep 3
adb shell settings put system user_rotation 0; sleep 3
adb shell input keyevent KEYCODE_ENTER
sleep 1; leave_app
check 'rotation keeps the expression' 'Q|42|1'

# State survives the app being stopped completely
adb shell am force-stop $PKG
start_app
leave_app
adb shell run-as $PKG cat shared_prefs/calc_state.xml | grep -q 'name="history"' \
  && echo "OK    state saved after force-stop" || { echo "FAIL  state lost"; FAILS=$((FAILS+1)); }

if adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG" ; then
  echo "FAIL  the app crashed or froze (see above)"; FAILS=$((FAILS+1))
else
  echo "OK    no crash, no freeze"
fi

# ---------- the floating calculator ----------
adb shell settings put system user_rotation 0
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell am force-stop $PKG
window_count() { adb shell dumpsys window windows 2>/dev/null | tr -d '\r' | grep -c "$1" || true; }
expect_window() {                                 # expect_window <title> <present|absent> <what>
  local n; n=$(window_count "$1")
  if [ "$2" == present ] && [ "$n" -gt 0 ]; then echo "OK    $3"
  elif [ "$2" == absent ] && [ "$n" -eq 0 ]; then echo "OK    $3"
  else echo "FAIL  $3 ($1 windows: $n)"; FAILS=$((FAILS+1)); fi
}
# the service is private to the app, so the test asks the app (test copy only) to start or open it
fg_service() {
  # no -W: the app goes to the background at once, and on Android 8 "am start -W" would wait for ever
  if [ "${1:-}" == "-a" ]; then timeout 30 adb shell am start -n $PKG/.ui.MainActivity --es float open >/dev/null
  else timeout 30 adb shell am start -n $PKG/.ui.MainActivity --es float start >/dev/null; fi
}
fg_service; sleep 3
expect_window CasioBubble present "floating button appears once the permission is given"
fg_service -a com.tarek.casioboard.OPEN; sleep 2
expect_window CasioPanel present "tapping it opens the floating calculator"
expect_window CasioBubble absent "the button hides while the calculator is open"
SIZE=$(adb shell wm size | tr -d '\r' | grep -o '[0-9]*x[0-9]*' | tail -1); SW=${SIZE%x*}; SH=${SIZE#*x}
adb shell input tap 3 $((SH/2)); sleep 2
expect_window CasioPanel absent "touching the board outside shrinks it back"
expect_window CasioBubble present "…to the round button"
# another app on screen (the home screen; Android's Settings app hides other apps' overlays on purpose)
adb shell input keyevent KEYCODE_HOME; sleep 3
expect_window CasioBubble present "the button stays on top of another app"
# tapping the round button opens the calculator
BX0=$(adb shell run-as $PKG cat shared_prefs/overlay.xml | tr -d '\r' | grep -o 'name="bubbleX" value="[0-9-]*"' | grep -o '[0-9-]*"$' | tr -d '"')
BY0=$(adb shell run-as $PKG cat shared_prefs/overlay.xml | tr -d '\r' | grep -o 'name="bubbleY" value="[0-9-]*"' | grep -o '[0-9-]*"$' | tr -d '"')
DENS0=$(adb shell wm density | tr -d '\r' | grep -o '[0-9]*' | tail -1); BS0=$((60*DENS0/160))
adb shell input tap $((BX0+BS0/2)) $((BY0+BS0/2)); sleep 2
expect_window CasioPanel present "tapping the round button opens the calculator"
adb shell input tap 3 $((SH/2)); sleep 2
# drag the button to the left side and lower: it snaps to the edge and remembers the place
DENS=$(adb shell wm density | tr -d '\r' | grep -o '[0-9]*' | tail -1); BS=$((60*DENS/160))
BX=$(adb shell run-as $PKG cat shared_prefs/overlay.xml | tr -d '\r' | grep -o 'name="bubbleX" value="[0-9-]*"' | grep -o '[0-9-]*"$' | tr -d '"')
BY=$(adb shell run-as $PKG cat shared_prefs/overlay.xml | tr -d '\r' | grep -o 'name="bubbleY" value="[0-9-]*"' | grep -o '[0-9-]*"$' | tr -d '"')
adb shell input swipe $((BX+BS/2)) $((BY+BS/2)) $((SW/4)) $((BY+BS/2+SH/5)) 600; sleep 2
NX=$(adb shell run-as $PKG cat shared_prefs/overlay.xml | tr -d '\r' | grep -o 'name="bubbleX" value="[0-9-]*"' | grep -o '[0-9-]*"$' | tr -d '"')
NY=$(adb shell run-as $PKG cat shared_prefs/overlay.xml | tr -d '\r' | grep -o 'name="bubbleY" value="[0-9-]*"' | grep -o '[0-9-]*"$' | tr -d '"')
if [ "$NX" == "0" ] && [ "$NY" != "$BY" ]; then echo "OK    dragging moves it, it sticks to the edge ($BX,$BY → $NX,$NY)"; else echo "FAIL  drag: ($BX,$BY → $NX,$NY)"; FAILS=$((FAILS+1)); fi
# the floating calculator and the app share the same calculator
adb shell input keyevent KEYCODE_HOME; sleep 2
fg_service -a com.tarek.casioboard.OPEN; sleep 3
adb exec-out screencap -p > "shots-floating-over-home.png" || true
adb shell am force-stop $PKG; sleep 2
expect_window CasioBubble absent "stopping the app removes it"
timeout 60 adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null; sleep 3
expect_window CasioBubble present "opening the app again brings it back (it was on)"
adb shell input keyevent KEYCODE_HOME; sleep 1

# Screenshots of the real screen, for a person to look at (Natural Display, menus, landscape size)
mkdir -p shots
[ -f shots-floating-over-home.png ] && mv shots-floating-over-home.png "shots/api$SDK-floating-over-home.png"
shot() {                                          # shot <name> <keys>
  adb shell am start -S -W -n $PKG/.ui.MainActivity --es keys "$2" >/dev/null   # -S: fresh start, so the keys arrive
  sleep 2
  adb exec-out screencap -p > "shots/api$SDK-$1.png" || true
}
adb shell settings put system user_rotation 0
shot portrait-fraction 'FRAC,D1,DOWN,D3,RIGHT,ADD,SQRT,D8,RIGHT,EQUALS'
shot portrait-integral 'INTEGRAL,ALPHA,RPAREN,SQUARE,RIGHT,D0,RIGHT,D3'
shot portrait-pi 'SHIFT,MODE,D4,SHIFT,SIN,D1,DIV,D2,EQUALS'
shot portrait-mode 'MODE'
adb shell settings put system user_rotation 1; sleep 3
shot landscape-sum 'SHIFT,LOGBASE,ALPHA,RPAREN,SQUARE,RIGHT,D1,RIGHT,D1,D0,EQUALS'
shot landscape-solve 'ALPHA,RPAREN,SQUARE,ALPHA,CALC,D2,SHIFT,CALC,D1,EQUALS'
adb shell input keyevent KEYCODE_HOME; sleep 2
fg_service -a com.tarek.casioboard.OPEN; sleep 3
adb exec-out screencap -p > "shots/api$SDK-landscape-floating.png" || true
adb shell settings put system user_rotation 0
ls -la shots || true

echo "Failures: $FAILS"
exit $FAILS
