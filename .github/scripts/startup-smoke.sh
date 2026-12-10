#!/usr/bin/env bash
set -euo pipefail
pkg=br.drael.hugo
component="$pkg/.MainActivity"
diagnostics() {
  adb logcat -b crash -d | tail -80
  adb logcat -d -s ActivityManager:E AndroidRuntime:E | tail -60
}
trap diagnostics ERR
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
tap_control() {
  ui
  read -r x y < <(python3 - "$1" <<'PY'
import sys,re,xml.etree.ElementTree as ET
key=sys.argv[1]
n=next(n for n in ET.parse('window.xml').iter('node') if key in (n.get('class'),n.get('content-desc'),n.get('text')))
l,t,r,b=map(int,re.findall(r'\d+',n.get('bounds')))
print((l+r)//2,(t+b)//2)
PY
)
  adb shell input tap "$x" "$y"
}

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put global hide_error_dialogs 1
adb shell getprop ro.product.cpu.abilist
adb install -r anterior/*.apk
adb install -r anexos-test.apk
instrumentar() {
  adb shell am instrument -w -e fase "$1" -e class "br.drael.hugo.MigracaoNuvemTest#$2" br.drael.hugo.test/androidx.test.runner.AndroidJUnitRunner | tee consentimento.txt
  grep -Eq '^OK [(]1 test[)]' consentimento.txt
}
instrumentar legado prepararLegado
adb logcat -c
adb shell am start -W -n "$component" || true
sleep 4
echo "Logcat de referência v0.1.9"
diagnostics
adb shell am force-stop "$pkg"
adb shell input keyevent HOME
adb shell wm dismiss-keyguard
adb shell run-as "$pkg" mkdir -p files/modelos
for size in 1.7 4; do
  name="Qwen3-${size}B"
  dest="qwen3-${size/./-}b-q4_k_m.gguf"
  curl -fsSL --retry 3 "https://huggingface.co/ggml-org/$name-GGUF/resolve/main/$name-Q4_K_M.gguf" -o model.gguf
  expected=$(stat -c %s model.gguf)
  test "$expected" -gt 1000000000
  adb push model.gguf /data/local/tmp/hugo-test.gguf
  adb shell "cat /data/local/tmp/hugo-test.gguf | run-as $pkg sh -c 'cat > files/modelos/$dest'"
  adb shell rm /data/local/tmp/hugo-test.gguf
  actual=$(adb shell run-as "$pkg" stat -c %s "files/modelos/$dest" | tr -d '\r')
  echo "$dest: $actual bytes"
  test "$expected" = "$actual"
  rm model.gguf
done
adb root
adb wait-for-device
adb shell restorecon -RF /data/user/0/br.drael.hugo/files
adb shell run-as "$pkg" ls -lZ files/modelos
adb install --no-incremental -r Hugo-AI-v0.1.27.apk
adb shell am force-stop "$pkg"
adb shell am start -W -n "$component"
wait_ui 'Autorizar envio à nuvem'
tap_control 'Autorizar envio à nuvem'
wait_ui 'Processamento: Somente nuvem'
instrumentar atualizado confirmarAtualizacao
adb shell am force-stop "$pkg"
# Marcadores do dispositivo descartável do CI.
adb shell run-as "$pkg" rm -f files/autoteste_inferencia.txt files/autoteste_versao.txt
adb logcat -c
adb shell am start -W -n "$component" | tee launch.log
grep -F 'Status: ok' launch.log
# Autoteste da ponte JNI: prova que os simbolos nativos foram resolvidos DE VERDADE.
# Sem isto, um UnsatisfiedLinkError so apareceria quando o usuario enviasse uma mensagem.
for attempt in {1..90}; do
  adb logcat -d > jni.log
  grep -F "HUGO_SELFTEST" jni.log | grep -Fq "jni=OK" && break
  sleep 1
done
if adb logcat -d | grep -F "HUGO_SELFTEST" | grep -F "jni=OK"; then
  echo "Ponte JNI OK (metodos nativos resolvidos)"
else
  echo "::error::Autoteste da ponte JNI nao passou"
  adb logcat -d | grep -F "HUGO_SELFTEST" || echo "(sem marcador HUGO_SELFTEST no logcat)"
  adb logcat -d | grep -F "UnsatisfiedLinkError" | tail -20 || true
  exit 1
fi
# O autoteste abre de proposito um arquivo inexistente. Esse erro NAO pode sobrar
# no diagnostico do motor, senao o usuario ve uma falha que nunca aconteceu.
if adb logcat -d | grep -F "HUGO_SELFTEST" | grep -F "erroLimpo=true"; then
  echo "Diagnostico limpo (erro proposital do autoteste descartado)"
else
  echo "::error::O erro do autoteste JNI contaminou o diagnostico do motor"
  adb logcat -d | grep -F "HUGO_SELFTEST" || true
  exit 1
fi
for attempt in {1..420}; do
  if ! adb shell pidof "$pkg" >/dev/null; then
    adb logcat -b crash -d | tail -75
    adb shell dumpsys activity exit-info "$pkg" | head -30
    break
  fi
  if (( attempt % 12 == 1 )); then adb logcat -d -s HugoInfer:I HugoMotor:I | tail -12; fi
  if adb shell run-as "$pkg" cat files/autoteste_inferencia.txt > infer.txt 2>/dev/null && grep -q 'Tempo total' infer.txt; then break; fi
  sleep 4
done
adb logcat -d -s HugoInfer:I HugoMotor:I | tail -35
cat infer.txt
test "$(grep -c '^OK:' infer.txt)" = 2
adb shell svc wifi disable
adb shell svc data disable
tap_control android.widget.EditText
adb shell input text 'Explique%spasso%sa%spasso%scomo%sfunciona%sum%scomputador.'
adb shell input keyevent 4
tap_control 'Enviar mensagem'
for tentativa in {1..120}; do
  adb logcat -d -s HugoRota:I > rota.log
  if grep -Fq 'primeiro texto: qwen3-4b' rota.log; then break; fi
  sleep 1
done
grep -F 'primeiro texto: qwen3-4b' rota.log
wait_ui 'Interromper'
tap_control 'Interromper'
wait_ui 'Enviar mensagem'
for pair in 'Qual%se%sa%scapital%sfederal%sdo%sBrasil?%sResponda%sem%suma%spalavra. Brasília' 'Qual%se%sa%scapital%sda%sFranca?%sResponda%sem%suma%spalavra. Paris'; do
  read -r question expected <<< "$pair"
  tap_control android.widget.EditText
  adb shell input text "$question"
  adb shell input keyevent 4
  tap_control 'Enviar mensagem'
  for attempt in {1..180}; do
    ui
    if python3 - "$expected" <<'PY'
import sys,xml.etree.ElementTree as ET
expected=sys.argv[1].casefold()
texts=[n.get('text','') for n in ET.parse('window.xml').iter('node')]
found=any(expected in s.casefold() for s in texts)
if found: print("Chat:",[s for s in texts if expected in s.casefold()][:2])
raise SystemExit(0 if found else 1)
PY
    then break; fi
    if [ "$attempt" = 180 ]; then exit 1; fi
    sleep 2
  done
done
adb logcat -d -s HugoRota:I > rota.log
grep -E 'modelo=qwen3-4b.*interrompido=true' rota.log
grep -E 'modelo=qwen3-1-7b.*interrompido=false' rota.log
wait_ui 'Enviar mensagem'
tap_control android.widget.EditText
adb shell input text 'Escreva%sa%slista%scompleta%sdos%snumeros%sde%s1%sate%s120,%sem%sordem,%sseparados%sob%svirgulas,%ssem%spular%snenhum.'
adb shell input keyevent 4
tap_control 'Enviar mensagem'
for tentativa in {1..240}; do
  adb logcat -d -s HugoRota:I > longa.log
  if grep -Eq 'tokens=[0-9]+ interrompido=false continuou=true etapas=[2-4]' longa.log; then break; fi
  sleep 2
done
python3 - <<'PY'
import re
rows = open('longa.log').read().splitlines()
row = next(x for x in rows if re.search(r'interrompido=false continuou=true etapas=[2-4]', x))
assert int(re.search(r'tokens=(\d+)', row)[1]) > 192, row
print('Resposta longa offline:', row)
PY
wait_ui 'Enviar mensagem'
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



adb install -r anexos-test.apk
adb shell am instrument -w br.drael.hugo.test/androidx.test.runner.AndroidJUnitRunner | tee anexos-result.txt
grep -Eq '^OK [(][1-9][0-9]* tests?[)]' anexos-result.txt