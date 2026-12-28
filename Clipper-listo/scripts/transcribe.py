import sys
from faster_whisper import WhisperModel

audio, salida, idioma, modelo = sys.argv[1:5]

model = WhisperModel(modelo, device="cpu", compute_type="int8")
segmentos, _ = model.transcribe(
    audio, language=idioma, word_timestamps=True, vad_filter=True
)

palabras = []
for seg in segmentos:
    for w in seg.words:
        palabras.append((w.start, w.end, w.word.strip()))

def t(s):
    ms = int(round(s * 1000))
    h, ms = divmod(ms, 3600000)
    m, ms = divmod(ms, 60000)
    sec, ms = divmod(ms, 1000)
    return f"{h:02}:{m:02}:{sec:02},{ms:03}"

# Frases cortas (máx. 3 palabras) estilo Shorts
grupos, actual = [], []
for p in palabras:
    if actual and (len(actual) >= 3 or p[0] - actual[-1][1] > 0.6):
        grupos.append(actual)
        actual = []
    actual.append(p)
    if p[2].endswith((".", "?", "!", ",")):
        grupos.append(actual)
        actual = []
if actual:
    grupos.append(actual)

with open(salida, "w", encoding="utf-8") as f:
    for i, g in enumerate(grupos, 1):
        texto = " ".join(x[2] for x in g)
        f.write(f"{i}\n{t(g[0][0])} --> {t(g[-1][1])}\n{texto}\n\n")