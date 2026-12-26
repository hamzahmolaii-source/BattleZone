import io, json, os, re, subprocess, sys, tarfile, time, urllib.request, traceback
import numpy as np, soundfile as sf, sherpa_onnx, jiwer
from huggingface_hub import hf_hub_download, list_repo_files

N = 25
os.makedirs('result', exist_ok=True)
def note(*a):
    print(*a, flush=True)
    with open('result/report.txt', 'a') as f: print(*a, file=f)

tsv = hf_hub_download('google/fleurs', 'data/fa_ir/dev.tsv', repo_type='dataset')
tar = hf_hub_download('google/fleurs', 'data/fa_ir/audio/dev.tar.gz', repo_type='dataset')
refs = {}
for line in open(tsv, encoding='utf-8'):
    p = line.rstrip('\n').split('\t')
    refs.setdefault(p[1], p[3])
clips = []
rng = np.random.default_rng(1)
with tarfile.open(tar) as t:
    for m in t:
        name = os.path.basename(m.name)
        if name in refs and len(clips) < N:
            a, r = sf.read(io.BytesIO(t.extractfile(m).read()), dtype='float32')
            assert r == 16000
            clips.append((name, a, refs[name]))
# the same speech with background noise (10 dB below the voice)
noisy = []
for n, a, r in clips:
    noise = np.convolve(rng.standard_normal(len(a)), np.ones(4)/4, 'same').astype('float32')
    noise *= np.sqrt(np.mean(a**2) / 10) / np.sqrt(np.mean(noise**2))
    noisy.append((n, a + noise, r))

def norm(s):
    s = s.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ').replace('أ', 'ا').replace('ۀ', 'ه')
    s = re.sub('[\u064b-\u065f\u0670]', '', s)
    s = re.sub(r'[^\w\s]', ' ', s)
    return ' '.join(s.split())

def score(label, fn, size):
    for kind, data in (('clean', clips), ('noisy', noisy)):
        start = time.time()
        hyps = [norm(fn(a)) for _, a, _ in data]
        refs_ = [norm(r) for _, _, r in data]
        secs = sum(len(a) for _, a, _ in data) / 16000
        note(f'{label:28s} {kind}: WER {100*jiwer.wer(refs_, hyps):5.1f}%  CER {100*jiwer.cer(refs_, hyps):5.1f}%  speed x{secs/(time.time()-start):.1f}  size {size//1000000}MB')
        with open(f'result/{label}-{kind}.txt', 'w') as f:
            for h, r in list(zip(hyps, refs_))[:6]: f.write(f'REF {r}\nHYP {h}\n\n')

def sherpa(model, tokens):
    rec = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(model=model, tokens=tokens, num_threads=4)
    def run(a):
        s = rec.create_stream(); s.accept_waveform(16000, a); rec.decode_stream(s); return s.result.text
    return run

def quantize(src, dst, per_channel, signed):
    from onnxruntime.quantization import quantize_dynamic, QuantType
    quantize_dynamic(src, dst, op_types_to_quantize=['MatMul'], per_channel=per_channel,
                     weight_type=QuantType.QInt8 if signed else QuantType.QUInt8)

def nemo(repo, tag, quants):
    files = list_repo_files(repo)
    note(tag, 'files:', files)
    onnx = [f for f in files if f.endswith('.onnx')]
    model = hf_hub_download(repo, 'model.onnx' if 'model.onnx' in onnx else onnx[0])
    for f in files:
        if f.startswith('model') and f.endswith(('.data', '.weights')): hf_hub_download(repo, f)
    tokens = hf_hub_download(repo, 'tokens.txt')
    score(tag + '-full', sherpa(model, tokens), os.path.getsize(model))
    for q, pc, signed in quants:
        out = f'/tmp/{tag}-{q}.onnx'
        quantize(model, out, pc, signed)
        score(f'{tag}-{q}', sherpa(out, tokens), os.path.getsize(out))

def guarded(f):
    try: f()
    except Exception: note(traceback.format_exc()[-1500:])

def rizeh():
    repo = 'Reza2kn/Shenava-Rizeh-v1.5-sherpa-onnx'
    f = {n: hf_hub_download(repo, n) for n in ('encoder.int8.onnx', 'decoder.int8.onnx', 'joiner.int8.onnx', 'tokens.txt')}
    rec = sherpa_onnx.OfflineRecognizer.from_transducer(encoder=f['encoder.int8.onnx'], decoder=f['decoder.int8.onnx'],
        joiner=f['joiner.int8.onnx'], tokens=f['tokens.txt'], num_threads=4, model_type='nemo_transducer')
    def run(a):
        st = rec.create_stream(); st.accept_waveform(16000, a); rec.decode_stream(st); return st.result.text
    score('rizeh15', run, sum(os.path.getsize(x) for x in f.values()))
def whisper():
    import torch
    from transformers import pipeline
    p = pipeline('automatic-speech-recognition', model='givia/whisper-large-v3-turbo-persian', torch_dtype=torch.float32)
    score('whisper-turbo-fa', lambda a: p({'raw': a, 'sampling_rate': 16000}, return_timestamps=True, generate_kwargs={'language': 'persian', 'task': 'transcribe'})['text'], 1620000000)
def taraneh():
    import torch
    from transformers import pipeline
    p = pipeline('automatic-speech-recognition', model='areffarhadi/Taraneh-WMedium', torch_dtype=torch.float32)
    score('taraneh-medium', lambda a: p({'raw': a, 'sampling_rate': 16000}, return_timestamps=True, generate_kwargs={'language': 'persian', 'task': 'transcribe'})['text'], 1530000000)
def push():
    subprocess.run('cd result && rm -rf .git && git init -q -b asr-eval-result && git config user.name ci && git config user.email ci@users.noreply.github.com && git add . && git commit -qm partial && git push -qf https://x-access-token:%s@github.com/%s asr-eval-result' % (os.environ['GH_TOKEN'], os.environ['GITHUB_REPOSITORY']), shell=True)
for model in (rizeh, whisper, taraneh):
    guarded(model)
    push()
