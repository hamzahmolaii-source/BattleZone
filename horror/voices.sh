# Whispered lines for the game: spoken by a synthetic Persian voice, then made unearthly.
out=app/src/main/assets
pip install -q edge-tts || true
n=1
for text in "برگرد" "کجا میری؟" "پیدات کردم" "صدای نفست رو می‌شنوم" "بخواب عزیزم، امشب شب هفتمه" "تنهام نذار" "مامان اینجاست" "چرا در رو بستی؟" "عروسکم کو؟" "لالا لالا، گل لاله. بخواب امشب، که شب تاره"; do
  edge-tts --voice fa-IR-DilaraNeural --rate=-30% --pitch=-12Hz --text "$text" --write-media /tmp/v.mp3 \
    || espeak-ng -v fa+f3 -s 100 -w /tmp/v.mp3 "$text"
  ffmpeg -y -loglevel error -i /tmp/v.mp3 -filter_complex \
    "asplit[a][b];[b]asetrate=16000,aresample=24000,volume=0.6[low];[a][low]amix=inputs=2:duration=longest,aecho=0.8:0.85:90|170|310:0.5|0.35|0.2,highpass=f=120,volume=2.2" \
    -ac 1 -b:a 64k $out/v$n.mp3
  n=$((n+1))
done
ls -l $out
