#!/usr/bin/env bash
set -euo pipefail
pkg=br.drael.hugo
component="$pkg/.MainActivity"
diagnostics() {
  adb logcat -b crash -d | tail -80
  adb logcat -d -s ActivityManager:E AndroidRuntime:E | tail -60
}
trap diagnostics ERR
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put global hide_error_dialogs 1
adb shell getprop ro.product.cpu.abilist
adb install -r anterior/*.apk
adb logcat -c
adb shell am start -W -n "$component" || true
sleep 4
echo "Logcat de referência v0.1.2"
diagnostics
adb shell am force-stop "$pkg"
adb shell input keyevent HOME
adb shell wm dismiss-keyguard
adb install -r Hugo-AI-v0.1.3.apk
adb logcat -c
adb shell am start -W -n "$component" | tee launch.log
grep -F 'Status: ok' launch.log
ui() {
  adb shell uiautomator dump /sdcard/window.xml >/dev/null
  adb exec-out cat /sdcard/window.xml > window.xml
}
wait_ui() {
  for attempt in {1..12}; do
    if ui && grep -Fq "$1" window.xml; then return 0; fi
    sleep 1
  done
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true
  cat window.xml
  return 1
}
for attempt in {1..8}; do
  ui
  if python3 - <<'CHECK'
import xml.etree.ElementTree as ET
nodes = list(ET.parse("window.xml").iter("node"))
ok = any("descreva o app/software" in n.get("text","") for n in nodes)
raise SystemExit(0 if ok else 1)
CHECK
  then break; fi
  if python3 - <<'PY' > tap.txt
import re, xml.etree.ElementTree as ET
nodes = list(ET.parse("window.xml").iter("node"))
n = next(n for n in nodes if n.get("text") == "Programação")
l,t,r,b = map(int,re.findall(r"\d+",n.get("bounds")))
print((l+r)//2,(t+b)//2)
PY
  then
    read -r x y < tap.txt
    echo "Toque no módulo Programação em $x $y"
    adb shell input tap "$x" "$y"
  elif python3 - <<'PY' > tap.txt
import re, xml.etree.ElementTree as ET
nodes = list(ET.parse("window.xml").iter("node"))
n = next(n for n in nodes if n.get("content-desc") == "Abrir menu de módulos")
l,t,r,b = map(int,re.findall(r"\d+",n.get("bounds")))
print((l+r)//2,(t+b)//2)
PY
  then
    read -r x y < tap.txt
    echo "Abre gaveta de módulos em $x $y"
    adb shell input tap "$x" "$y"
  fi
  sleep 2
done
wait_ui 'descreva o app/software'
sleep 5
adb shell pidof "$pkg"
if adb logcat -b crash -d | grep -F "Process: $pkg,"; then exit 1; fi
if adb logcat -b events -d -s am_anr | grep -F "$pkg"; then exit 1; fi
echo "PASS: atualização, primeira tela e navegação API 36"
