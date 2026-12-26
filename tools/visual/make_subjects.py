"""
Makes app/src/main/assets/visual/subjects-v1.bin, the text embeddings of subjects.py plus the prompts of
prompts.py as background ("other"), in the same "VSP1" format as prompts-v2.bin (see make_model.py),
and homes-v1.bin, the broad homes of subjects.py.
Runs the text half of TinyCLIP with numpy alone, so it needs no PyTorch:

  pip install numpy safetensors "tokenizers<0.23"
  python make_subjects.py <TinyCLIP-ViT-40M-32-Text-19M-LAION400M folder> <out folder>

The model folder needs model.safetensors and tokenizer.json (same commit as in make_model.py).
"""
import math, os, struct, sys
import numpy as np, safetensors.numpy
from tokenizers import Tokenizer
from prompts import P
from subjects import S, H, DROP

VERSION = 1
src, out = sys.argv[1], sys.argv[2]
W = safetensors.numpy.load_file(os.path.join(src, 'model.safetensors'))
tok = Tokenizer.from_file(os.path.join(src, 'tokenizer.json'))
erf = np.vectorize(math.erf)
w = lambda k: W['text_model.' + k].astype(np.float64)

def norm(x, p):
    return (x - x.mean(-1, keepdims=True)) / np.sqrt(x.var(-1, keepdims=True) + 1e-5) * w(p + '.weight') + w(p + '.bias')

def fc(x, p):
    return x @ w(p + '.weight').T + w(p + '.bias')

def embed(text):
    """L2-normalised 512-d embedding of one description (CLIP text transformer, 6 layers, 8 heads)."""
    ids = tok.encode(text).ids; n = len(ids)
    x = w('embeddings.token_embedding.weight')[ids] + w('embeddings.position_embedding.weight')[:n]
    mask = np.triu(np.full((n, n), -1e9), 1)
    for i in range(6):
        p = f'encoder.layers.{i}.'; y = norm(x, p + 'layer_norm1')
        q, k, v = [fc(y, p + f'self_attn.{a}_proj').reshape(n, 8, 64).transpose(1, 0, 2) for a in 'qkv']
        a = q @ k.transpose(0, 2, 1) / 8 + mask
        a = np.exp(a - a.max(-1, keepdims=True)); a /= a.sum(-1, keepdims=True)
        x = x + fc((a @ v).transpose(1, 0, 2).reshape(n, 512), p + 'self_attn.out_proj')
        y = fc(norm(x, p + 'layer_norm2'), p + 'mlp.fc1')
        x = x + fc(y * 0.5 * (1 + erf(y / math.sqrt(2))), p + 'mlp.fc2')
    e = norm(x, 'final_layer_norm')[-1] @ W['text_projection.weight'].astype(np.float64).T
    return e / np.linalg.norm(e)

def write(name, table):
    """Writes one prompt table: group name -> descriptions."""
    owner = [i for i, g in enumerate(table) for _ in table[g]]
    vec = np.stack([embed(t) for g in table for t in table[g]]).astype('<f4')
    b = bytearray(b'VSP1') + struct.pack('<iifi', VERSION, vec.shape[1], float(np.exp(W['logit_scale'])), len(table))
    for g in table: b += struct.pack('<h', len(g.encode())) + g.encode()
    b += struct.pack('<i', len(owner)) + struct.pack(f'<{len(owner)}i', *owner) + vec.tobytes()
    path = os.path.join(out, f'{name}-v{VERSION}.bin')
    open(path, 'wb').write(b)
    print(path, len(b), 'bytes,', len(table) - 1, 'groups,', len(owner), 'descriptions')

write('subjects', {**S, 'other': [t for g in P.values() for t in g if t not in DROP]})
write('homes', H)
