#!/bin/sh
# whispered Persian lines; the game still works if this fails
set -x
out=app/src/main/assets
pip install -q edge-tts || exit 0
i=1
for t in "برگرد" "پشت سرت است" "کمکم کن" "اینجا نمان" "تو دیگر برنمی‌گردی" "نگاهش کن" "بیا پیش ما"; do
  edge-tts --voice fa-IR-DilaraNeural --rate=-25% --pitch=-12Hz --text "$t" --write-media /tmp/v.mp3 &&
  ffmpeg -y -loglevel error -i /tmp/v.mp3 -af "highpass=f=250,aecho=0.8:0.85:70|140:0.5|0.3,volume=1.4" $out/v$i.mp3
  i=$((i+1))
done
exit 0
