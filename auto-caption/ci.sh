# Emulator smoke test: transcribe a generated Persian video and burn the captions.
set -x
mkdir -p result
adb install ZirnevisMan.apk > result/lite.txt 2>&1
adb shell am start -W -n ir.hamzah.zirnevis.man/ir.hamzah.zirnevis.MainActivity >> result/lite.txt 2>&1
sleep 6
adb exec-out screencap -p > result/lite.png
adb logcat -d -s AndroidRuntime:E >> result/lite.txt
adb uninstall ir.hamzah.zirnevis.man
adb install -r test.apk
adb logcat -c
python3 auto-caption/mock.py > result/mock.txt 2>&1 &
adb reverse tcp:8808 tcp:8808
adb shell am start -n ir.hamzah.zirnevis/.MainActivity
for i in $(seq 1 120); do
  sleep 4
  adb logcat -d -s CAPTEST:* AndroidRuntime:E > result/log.txt
  if grep -q READY result/log.txt && [ ! -f result/screen.png ]; then adb exec-out screencap -p > result/screen.png; fi
  grep -qE "CAPTEST.*(DONE|ERROR)|FATAL EXCEPTION" result/log.txt && break
done
[ -f result/screen.png ] || adb exec-out screencap -p > result/screen.png
adb exec-out run-as ir.hamzah.zirnevis cat files/out.mp4 > out.mp4
ffmpeg -y -ss 1.2 -i out.mp4 -frames:v 1 result/frame.png || true
adb exec-out run-as ir.hamzah.zirnevis cat files/styles.png > result/styles.png
ffprobe -v error -show_entries stream=codec_type,width,height,duration -of compact out.mp4 > result/probe.txt 2>&1 || true
