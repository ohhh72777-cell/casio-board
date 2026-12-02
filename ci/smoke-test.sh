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

# Screenshots of the real screen, for a person to look at (Natural Display, menus, landscape size)
mkdir -p shots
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
adb shell settings put system user_rotation 0
ls -la shots || true

echo "Failures: $FAILS"
exit $FAILS
