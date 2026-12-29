"""
The text half of TinyCLIP with numpy alone, many descriptions at a time (make_subjects.py has the same steps for one).
Used by make_search.py, which embeds thousands. Needs model.safetensors and tokenizer.json in the model folder.
"""
import collections, math, os
import numpy as np, safetensors.numpy
from tokenizers import Tokenizer

def gelu(x):
    return x * 0.5 * (1 + _erf(x / math.sqrt(2)))

def _erf(x):
    """erf to about 1e-7 (Abramowitz and Stegun 7.1.26), fast on large arrays."""
    t = 1 / (1 + 0.3275911 * np.abs(x))
    return np.sign(x) * (1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * np.exp(-x * x))

class Text:
    def __init__(self, folder):
        self.W = {k: v.astype(np.float32) for k, v in safetensors.numpy.load_file(os.path.join(folder, 'model.safetensors')).items() if k.startswith('text')}
        self.tok = Tokenizer.from_file(os.path.join(folder, 'tokenizer.json'))

    def w(self, k): return self.W['text_model.' + k]
    def norm(self, x, p): return (x - x.mean(-1, keepdims=True)) / np.sqrt(x.var(-1, keepdims=True) + 1e-5) * self.w(p + '.weight') + self.w(p + '.bias')
    def fc(self, x, p): return x @ self.w(p + '.weight').T + self.w(p + '.bias')

    def _same_length(self, ids):
        B, n = ids.shape
        x = self.w('embeddings.token_embedding.weight')[ids] + self.w('embeddings.position_embedding.weight')[:n]
        mask = np.triu(np.full((n, n), -1e9, np.float32), 1)
        for i in range(6):
            p = f'encoder.layers.{i}.'; y = self.norm(x, p + 'layer_norm1')
            q, k, v = [self.fc(y, p + f'self_attn.{a}_proj').reshape(B, n, 8, 64).transpose(0, 2, 1, 3) for a in 'qkv']
            a = q @ k.transpose(0, 1, 3, 2) / 8 + mask
            a = np.exp(a - a.max(-1, keepdims=True)); a /= a.sum(-1, keepdims=True)
            x = x + self.fc((a @ v).transpose(0, 2, 1, 3).reshape(B, n, 512), p + 'self_attn.out_proj')
            x = x + self.fc(gelu(self.fc(self.norm(x, p + 'layer_norm2'), p + 'mlp.fc1')), p + 'mlp.fc2')
        e = self.norm(x, 'final_layer_norm')[:, -1] @ self.W['text_projection.weight'].T
        return e / np.linalg.norm(e, axis=-1, keepdims=True)

    def embed(self, texts):
        """L2-normalised 512-d embeddings, one row per description."""
        ids = [self.tok.encode(t).ids for t in texts]; out = np.zeros((len(texts), 512), np.float32); by = collections.defaultdict(list)
        for i, e in enumerate(ids): by[len(e)].append(i)
        for rows in by.values():
            for s in range(0, len(rows), 256):
                c = rows[s:s + 256]; out[c] = self._same_length(np.array([ids[i] for i in c]))
        return out
