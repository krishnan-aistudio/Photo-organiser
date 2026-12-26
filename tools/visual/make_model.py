"""
Makes the files of "Smart sorting" from TinyCLIP (Microsoft, MIT licence):
  1. the picture half as a TFLite model with int8 weights (put in models/ of the
     krishnan-aistudio.github.io repository; its size and SHA-256 go in domain/VisualSort.kt), and
  2. the prompt table (text embeddings of prompts.py) in app/src/main/assets/visual/.

  pip install litert-torch litert-quantizer transformers==4.48.3
  python make_model.py <TinyCLIP-ViT-40M-32-Text-19M-LAION400M folder> <out folder>

The model folder is https://huggingface.co/wkcn/TinyCLIP-ViT-40M-32-Text-19M-LAION400M
(commit 95ec8197b3f2fe7f747865c61ca556cf0768b2f7).
"""
import hashlib, os, struct, sys
import numpy as np, torch
from transformers import CLIPModel, CLIPProcessor
import litert_torch
from litert_quantizer import quantizer, recipe
from prompts import P

src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
m = CLIPModel.from_pretrained(src).eval()
proc = CLIPProcessor.from_pretrained(src)
MEAN = torch.tensor([0.48145466, 0.4578275, 0.40821073]).view(1, 3, 1, 1)
STD = torch.tensor([0.26862954, 0.26130258, 0.27577711]).view(1, 3, 1, 1)

class Picture(torch.nn.Module):
    """Input 1x224x224x3 RGB 0..255 (as Android gives pixels); output the L2-normalised 512-d embedding."""
    def __init__(self, m):
        super().__init__(); self.v = m.vision_model; self.p = m.visual_projection
    def forward(self, x):
        x = (x.permute(0, 3, 1, 2) / 255.0 - MEAN) / STD
        e = self.p(self.v(pixel_values=x).pooler_output)
        return e / e.norm(dim=-1, keepdim=True)

f32 = os.path.join(out, 'tinyclip_vit40m32_f32.tflite')
litert_torch.convert(Picture(m).eval(), (torch.rand(1, 224, 224, 3) * 255,)).export(f32)
q = quantizer.Quantizer(f32); q.load_quantization_recipe(recipe.dynamic_wi8_afp32())
int8 = os.path.join(out, 'tinyclip_vit40m32_int8.tflite')
q.quantize().export_model(int8, overwrite=True)
os.remove(f32)
print(int8, os.path.getsize(int8), hashlib.sha256(open(int8, 'rb').read()).hexdigest())

# Prompt table: "VSP1", version, dim, scale, groups, owner per prompt, float vectors (little-endian).
groups = list(P.keys()); vecs = []; owner = []
with torch.no_grad():
    for i, g in enumerate(groups):
        t = m.get_text_features(**proc(text=P[g], return_tensors='pt', padding=True))
        vecs.append((t / t.norm(dim=-1, keepdim=True)).numpy()); owner += [i] * len(P[g])
vec = np.concatenate(vecs).astype('<f4')
b = bytearray(b'VSP1') + struct.pack('<iifi', 2, vec.shape[1], float(m.logit_scale.exp()), len(groups))
for g in groups: b += struct.pack('<h', len(g.encode())) + g.encode()
b += struct.pack('<i', len(owner)) + struct.pack(f'<{len(owner)}i', *owner) + vec.tobytes()
open(os.path.join(out, 'prompts-v2.bin'), 'wb').write(b)
print('prompts-v2.bin', len(b), 'bytes,', len(owner), 'prompts')
