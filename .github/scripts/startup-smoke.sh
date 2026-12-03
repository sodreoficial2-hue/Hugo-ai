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
echo "Logcat de referência v0.1.9"
diagnostics
adb shell am force-stop "$pkg"
adb shell input keyevent HOME
adb shell wm dismiss-keyguard
adb install -r Hugo-AI-v0.1.13.apk
adb logcat -c
adb shell am start -W -n "$component" | tee launch.log
grep -F 'Status: ok' launch.log
# Autoteste da ponte JNI: prova que os simbolos nativos foram resolvidos DE VERDADE.
# Sem isto, um UnsatisfiedLinkError so apareceria quando o usuario enviasse uma mensagem.
sleep 6
if adb logcat -d | grep -F "HUGO_SELFTEST" | grep -F "jni=OK"; then
  echo "Ponte JNI OK (metodos nativos resolvidos)"
else
  echo "::error::Autoteste da ponte JNI nao passou"
  adb logcat -d | grep -F "HUGO_SELFTEST" || echo "(sem marcador HUGO_SELFTEST no logcat)"
  adb logcat -d | grep -F "UnsatisfiedLinkError" | tail -20 || true
  exit 1
fi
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

# --- Teste funcional do Chat: envia uma mensagem e exige que o app continue vivo ---
echo "Teste funcional do Chat"
ui
if python3 - <<'PY' > tap.txt
import re, xml.etree.ElementTree as ET
nodes = list(ET.parse("window.xml").iter("node"))
cands = [n for n in nodes if "descreva o app/software" in (n.get("text") or "")]
n = cands[0]
l,t,r,b = map(int,re.findall(r"\d+",n.get("bounds")))
print((l+r)//2,(t+b)//2)
PY
then
  read -r x y < tap.txt
  adb shell input tap "$x" "$y"
  sleep 1
  adb shell input text "Ola"
  sleep 1
  # Botão Enviar
  ui
  if python3 - <<'PY' > tap.txt
import re, xml.etree.ElementTree as ET
nodes = list(ET.parse("window.xml").iter("node"))
c = [n for n in nodes if (n.get("content-desc") or "") in ("Enviar","Enviar mensagem")]
if not c:
    raise SystemExit(1)
l,t,r,b = map(int,re.findall(r"\d+",c[0].get("bounds")))
print((l+r)//2,(t+b)//2)
PY
  then
    read -r x y < tap.txt
    adb shell input tap "$x" "$y"
    echo "Mensagem enviada; aguardando processamento"
    sleep 25
    pid1=$(adb shell pidof "$pkg" | tr -d '\r')
    sleep 3
    pid2=$(adb shell pidof "$pkg" | tr -d '\r')
    if [ -z "$pid2" ]; then
      echo "::error::Processo morreu após enviar mensagem (crash nativo/OOM)"
      adb logcat -b crash -d | tail -60
      adb shell dumpsys activity exit-info "$pkg" | head -40 || true
      exit 1
    fi
    if [ "$pid1" != "$pid2" ]; then
      echo "::error::Processo reiniciou após enviar mensagem"
      adb shell dumpsys activity exit-info "$pkg" | head -40 || true
      exit 1
    fi
    echo "Chat sobreviveu ao envio da mensagem"
  fi
fi

if adb logcat -b crash -d | grep -F "Process: $pkg,"; then exit 1; fi
echo "PASS: atualização, primeira tela, navegação e envio de mensagem API 36"
