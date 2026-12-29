"""
Makes app/src/main/assets/visual/search-v1.bin: the text embeddings of the words and word pairs that photo
search understands (search_words.py plus everyday nouns from WordNet), for domain/PhotoSearch.kt.

  pip install numpy safetensors "tokenizers<0.23" wordfreq
  python make_search.py <TinyCLIP-ViT-40M-32-Text-19M-LAION400M folder> <WordNet 3.0 folder> <out folder>

The model folder is the same as in make_subjects.py. WordNet is nltk_data's packages/corpora/wordnet.zip.

File (little-endian): "VSW1", int dim, int entries, each key as one length byte + UTF-8, then one row of
dim signed bytes per entry (each row scaled to its largest value; only its direction matters). Between them,
dim floats: the average photo (mean_picture.txt, base64 of little-endian float16, over 3,500 everyday photos
of Flickr8k and COCO), which is taken away before two photos are compared.
A key is a word or phrase in the singular ("red car"), or two of them joined by "|" ("dog|beach"). Small words
that the search drops are left out of keys ("cup tea").
"""
import base64, os, re, struct, sys
import numpy as np
from wordfreq import zipf_frequency
import search_words as sw

args = sys.argv[1:]

# Nouns are taken from these kinds only: no people (see search_words.PEOPLE), no ideas, no names.
KINDS = {5, 6, 8, 13, 17, 19, 20}  # animal, artifact, body, food, object, phenomenon, plant
COMMON = 3.3                       # Zipf frequency: about 1 in 500,000 words
SKIP = set('''ass cock tit tits boob boobs breast breasts penis vagina vulva anus butt buttocks buttock rump crotch genitals nipple nipples
bosom groin scrotum testicle testicles pussy prick dick shaft bitch hooker whore brothel dildo condom hell heaven paradise
way back front side end top bottom center centre middle inside outside left right line point base part whole piece thing
system device equipment product unit set series cover support track case hold stay stop run turn cut drop hit shot lead charge
strike pass press plant matter force power energy sound voice effect current spot range stand key square area region section
black white red blue green yellow brown pink purple grey gray golden silver
arse cum fanny rape nude semen sperm prostate uterus womb fetus embryo hormone lingerie bra abdomen abdominal crack cocaine heroin meth
morphine opium cannabis marijuana thc dope corpse stigma vibes douche hose stool felt female male human humans mankind serving eds
alexander ben benny bender billy blackburn brad brent clarence cisco colbert cole costa dale dell delta elvis eds erica garner gemma
hank heather holly iris ivy jimmy john jonathan kat kirk kris kylie laurel lily marc marcel margarita maria mark mart max melissa mike milo
milling molly murphy myrtle napa penny pepsi ridley robin rosa rosemary rue sam silva slater timothy toby tammy trump vanessa veronica
argentine afghan newfoundland roe hazel jasmine erica violet mack mac mina mei dash das dat des ala ans kernel must behind below
come dug gather shook stole leading narrow necessary helping entire permanent innovation reluctance consequence generic essential'''.split()) - {'plant'}

DROPPED = {'of', 'and', 'at', 'on', 'in', 'with', 'the', 'a', 'to', 'for'}  # part of QueryParser.STOP

def key(s): return ' '.join(w for w in s.split() if w not in DROPPED)
def split(s): return [' '.join(x.split()) for x in s.replace('\n', ' ').split(';') if x.strip()]
def article(w):
    return f'a photo of an {w}' if w[0] in 'aeiou' else f'a photo of a {w}'

def wordnet(folder):
    kind = {}
    for l in open(os.path.join(folder, 'data.noun'), encoding='latin1'):
        if l[0] != ' ':
            p = l.split(' ', 2); kind[p[0]] = (int(p[1]), ' @i ' in l)
    out = []
    for l in open(os.path.join(folder, 'index.noun'), encoding='latin1'):
        if l[0] == ' ': continue
        f = l.split(); w = f[0]; first = f[-int(f[2])]
        k, instance = kind[first]
        if re.fullmatch('[a-z]{3,}', w) and k in KINDS and not instance and w not in SKIP and zipf_frequency(w, 'en') >= COMMON:
            out.append(w)
    return out

def entries(folder):
    """key -> descriptions; what search_words.py says wins over WordNet."""
    e = {}
    for w in wordnet(folder): e[w] = [f'a photo of {w}', article(w)]
    for part in (sw.PEOPLE, sw.ACTIONS, sw.SCENES, sw.INDIAN, sw.THINGS):
        for x in split(part):
            k, _, own = x.partition('=')
            e[key(k)] = own.split('|') if own else [f'a photo of {k}', article(k)]
    for c in split(sw.COLOURS):
        e[c] = [f'a photo of something {c}', f'a {c} object']
        for t in split(sw.COLOURED): e[f'{c} {t}'] = [article(f'{c} {t}')]
    for a in split(sw.WHO):
        for b in split(sw.WITH):
            if a == b: continue
            who = a if a in ('people',) else ('an ' if a[0] in 'aeiou' else 'a ') + a
            e[f'{a}|{b}'] = [f'a photo of {who} {b}'] if b.endswith('ing') and b != 'swing' else [f'a photo of {who} and {b}', f'a photo of {who} with a {b}', f'a photo of {who} {b}']
    return e

if __name__ == '__main__':
    from embed_text import Text
    text = Text(args[0]); e = entries(args[1]); keys = sorted(e)
    flat = [d for k in keys for d in e[k]]
    v = text.embed(flat); rows = []; i = 0
    for k in keys:
        m = v[i:i + len(e[k])].mean(0); i += len(e[k]); rows.append(np.round(m / np.abs(m).max() * 127).astype(np.int8))
    b = bytearray(b'VSW1') + struct.pack('<ii', len(rows[0]), len(keys))
    for k in keys: b += struct.pack('<B', len(k.encode())) + k.encode()
    mean = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'mean_picture.txt')).read()
    b += np.frombuffer(base64.b64decode(mean), '<f2').astype('<f4').tobytes() + np.stack(rows).tobytes()
    path = os.path.join(args[2], 'search-v1.bin'); open(path, 'wb').write(b)
    print(path, len(b), 'bytes,', len(keys), 'entries,', sum('|' in k for k in keys), 'pairs')
