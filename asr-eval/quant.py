import io, os, re, subprocess, tarfile, time, glob
import numpy as np, soundfile as sf, jiwer
from huggingface_hub import hf_hub_download

def note(*a):
    print(*a, flush=True)
    with open('result/quant.txt', 'a') as f: print(*a, file=f)
os.makedirs('result', exist_ok=True); os.makedirs('wav', exist_ok=True)

tsv = hf_hub_download('google/fleurs', 'data/fa_ir/dev.tsv', repo_type='dataset')
tar = hf_hub_download('google/fleurs', 'data/fa_ir/audio/dev.tar.gz', repo_type='dataset')
refs = {}
for line in open(tsv, encoding='utf-8'):
    p = line.rstrip('\n').split('\t'); refs.setdefault(p[1], p[3])
rng = np.random.default_rng(1)
sets = {'clean': [], 'noisy': []}
with tarfile.open(tar) as t:
    for m in t:
        name = os.path.basename(m.name)
        if name in refs and len(sets['clean']) < 25:
            a, r = sf.read(io.BytesIO(t.extractfile(m).read()), dtype='float32')
            noise = np.convolve(rng.standard_normal(len(a)), np.ones(4)/4, 'same').astype('float32')
            noise *= np.sqrt(np.mean(a**2) / 10) / np.sqrt(np.mean(noise**2))
            for kind, data in (('clean', a), ('noisy', a + noise)):
                path = f'wav/{kind}_{len(sets[kind])}.wav'
                sf.write(path, data, 16000, subtype='PCM_16')
                sets[kind].append((path, refs[name], len(a) / 16000))

def norm(s):
    s = s.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ').replace('أ', 'ا').replace('ۀ', 'ه')
    s = re.sub('[\u064b-\u065f\u0670]', '', s)
    return ' '.join(re.sub(r'[^\w\s]', ' ', s).split())

for q in ('q5_0', 'q8_0'):
    model = f'model-{q}.bin'
    subprocess.run([(glob.glob('whisper.cpp/build/bin/*quantize*') or ['whisper.cpp/build/bin/quantize'])[0], 'model-f16.bin', model, q], check=True, stdout=subprocess.DEVNULL)
    size = os.path.getsize(model)
    for kind, items in sets.items():
        start = time.time()
        args = ['whisper.cpp/build/bin/whisper-cli', '-m', model, '-l', 'fa', '-t', '4', '-bs', '1', '-bo', '1', '-nt', '-otxt']
        subprocess.run(args + [i[0] for i in items], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        took = time.time() - start
        hyps = [norm(open(i[0] + '.txt', encoding='utf-8').read()) for i in items]
        r = [norm(i[1]) for i in items]
        note(f'{q} {kind}: WER {100*jiwer.wer(r, hyps):.1f}%  CER {100*jiwer.cer(r, hyps):.1f}%  {took/len(items):.1f}s per 30s window (arm runner)  size {size//1000000}MB')
