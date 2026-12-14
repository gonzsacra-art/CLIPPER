#!/usr/bin/env python3
"""
Genera un video vertical "sin cara" a partir de un tema o de un guion propio.

Flujo:
  1. Guion      -> Claude (API) o el texto que pegues tú
  2. Voz        -> edge-tts (gratis) | piper (local) | silencio (solo para pruebas)
  3. Visuales   -> clips de Pexels (si hay API key); si no, fondo animado
  4. Subtítulos -> se calculan con los tiempos de la voz (no hace falta Whisper)
  5. Montaje    -> FFmpeg: 1080x1920, voz, música opcional y subtítulos quemados

Uso (lo llama Java, pero también funciona solo):
  python faceless.py --work carpeta --out video.mp4 --tema "El océano profundo"
  python faceless.py --work carpeta --out video.mp4 --guion-file guion.txt

Variables de entorno:
  OPENROUTER_API_KEY  guion con un modelo gratis de OpenRouter (requiere CLIPPER_MODEL=...:free)
  ANTHROPIC_API_KEY   alternativa de pago: guion con Claude
  PIXABAY_API_KEY     clips/fotos de stock gratis (clave en pixabay.com/api/docs, al registrarte)
  PEXELS_API_KEY      opcional; Pexels tiene suspendida la emisión de claves nuevas
  CLIPPER_MODEL       modelo de Claude (por defecto claude-haiku-5-5)
"""
import argparse
import asyncio
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ANCHO, ALTO, FPS = 1080, 1920, 30
PALABRAS_POR_SEGUNDO = 2.5
STOPWORDS = set(
    "el la los las un una unos unas de del al y o u que en con por para es son fue "
    "se su sus lo le les mas pero como muy ya si no sin sobre entre este esta estos "
    "estas ese esa eso esto hay han ha ser era the a an of to in is are and or".split()
)


def log(msg):
    print(msg, flush=True)


def run(cmd, cwd=None):
    """Ejecuta un comando y, si falla, muestra el final de su salida."""
    p = subprocess.run(
        cmd, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True, encoding="utf-8", errors="replace",
    )
    if p.returncode != 0:
        cola = "\n".join(p.stdout.strip().splitlines()[-15:])
        raise RuntimeError(f"Falló: {' '.join(map(str, cmd[:3]))} ...\n{cola}")
    return p.stdout


def duracion_audio(ruta):
    out = run(["ffprobe", "-v", "error", "-show_entries", "format=duration",
               "-of", "default=nw=1:nk=1", str(ruta)])
    return float(out.strip())


# --------------------------------------------------------------------------
# 1. Guion
# --------------------------------------------------------------------------
def dividir_en_frases(texto):
    """Parte un guion pegado a mano en frases cortas (una por escena)."""
    texto = re.sub(r"\s+", " ", texto.strip())
    partes = re.split(r"(?<=[.!?…])\s+", texto)
    frases = []
    for p in partes:
        p = p.strip()
        if not p:
            continue
        # frases muy largas se parten por comas para que las escenas cambien rápido
        if len(p.split()) > 22:
            trozos = re.split(r"(?<=,)\s+", p)
            buf = ""
            for t in trozos:
                if buf and len((buf + " " + t).split()) > 18:
                    frases.append(buf)
                    buf = t
                else:
                    buf = (buf + " " + t).strip()
            if buf:
                frases.append(buf)
        else:
            frases.append(p)
    return frases


def repartir_en_escenas(texto, n_clips):
    """Con clips propios: los párrafos separados por una línea en blanco son escenas.
    Si no hay párrafos, las frases se reparten en grupos iguales, uno por clip."""
    bloques = [re.sub(r"\s+", " ", b).strip() for b in re.split(r"\n\s*\n", texto.strip())]
    bloques = [b for b in bloques if b]
    if len(bloques) != 1 or n_clips <= 1:
        return bloques
    frases = dividir_en_frases(texto)
    n = min(n_clips, len(frases))
    base, extra = divmod(len(frases), n)
    escenas, i = [], 0
    for k in range(n):
        tam = base + (1 if k < extra else 0)
        escenas.append(" ".join(frases[i:i + tam]))
        i += tam
    return escenas


def palabras_clave(texto, tema=""):
    """Búsqueda de respaldo cuando no hay palabras clave de Claude."""
    candidatas = [w for w in re.findall(r"[A-Za-zÁÉÍÓÚáéíóúñÑ]{5,}", texto)
                  if w.lower() not in STOPWORDS]
    candidatas.sort(key=len, reverse=True)
    base = tema.strip()
    return " ".join(([base] if base else []) + candidatas[:1]).strip() or "nature"


def generar_guion_con_claude(tema, estilo, duracion, idioma):
    clave_ant = os.environ.get("ANTHROPIC_API_KEY", "").strip()
    clave_or = os.environ.get("OPENROUTER_API_KEY", "").strip()
    if not clave_ant and not clave_or:
        raise RuntimeError(
            "Falta una clave para generar el guion (OPENROUTER_API_KEY o ANTHROPIC_API_KEY). "
            "Configúrala o pega tu propio guion.")
    usar_or = bool(clave_or) and not clave_ant
    modelo = os.environ.get("CLIPPER_MODEL", "").strip() or ("" if usar_or else "claude-haiku-5-5")
    if usar_or and not modelo:
        raise RuntimeError(
            "Con OpenRouter define CLIPPER_MODEL con el nombre de un modelo gratis "
            "(en openrouter.ai/models filtra por 'free'; el nombre termina en :free).")
    palabras = int(duracion * PALABRAS_POR_SEGUNDO)
    prompt = f"""Eres guionista de videos verticales (TikTok / YouTube Shorts) sin cara.
Tema: {tema}
Estilo/nicho: {estilo or 'datos curiosos'}
Idioma del guion: {idioma}
Duración objetivo: {duracion} segundos (unas {palabras} palabras en total).

Reglas:
- Empieza con un gancho fuerte en la primera frase (que dé ganas de seguir viendo).
- Frases cortas (máximo 18 palabras), una idea por frase, tono natural para ser hablado.
- Datos reales y verificables; si no estás seguro de algo, no lo incluyas.
- Cierra con una frase final que invite a comentar o seguir la cuenta.
- Para cada frase da "busqueda": 2-3 palabras EN INGLÉS para buscar un clip de stock
  que ilustre esa frase (cosas visibles y concretas, no conceptos abstractos).

Responde SOLO con JSON válido, sin texto extra ni bloques de código:
{{"titulo": "...", "descripcion": "...", "hashtags": ["#..", "#.."],
  "frases": [{{"texto": "...", "busqueda": "..."}}]}}"""
    cuerpo = json.dumps({
        "model": modelo,
        "max_tokens": 2000,
        "messages": [{"role": "user", "content": prompt}],
    }).encode("utf-8")
    if usar_or:
        req = urllib.request.Request(
            "https://openrouter.ai/api/v1/chat/completions", data=cuerpo, method="POST",
            headers={"content-type": "application/json", "User-Agent": "clipper/1.0",
                     "Authorization": f"Bearer {clave_or}"})
    else:
        req = urllib.request.Request(
            "https://api.anthropic.com/v1/messages", data=cuerpo, method="POST",
            headers={"content-type": "application/json", "x-api-key": clave_ant,
                     "anthropic-version": "2023-06-01"})
    data = None
    for intento in range(4):
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                data = json.load(r)
            break
        except urllib.error.HTTPError as e:
            detalle = e.read().decode("utf-8", "replace")[:300]
            if e.code in (429, 502, 503) and intento < 3:
                espera = 10 * (intento + 1)
                log(f"      el modelo está saturado ({e.code}); reintento en {espera}s...")
                time.sleep(espera)
                continue
            raise RuntimeError(f"La API de IA respondió {e.code}: {detalle}")
    if usar_or:
        try:
            texto = data["choices"][0]["message"]["content"] or ""
        except (KeyError, IndexError, TypeError):
            raise RuntimeError("OpenRouter no devolvió texto: " + json.dumps(data)[:300])
    else:
        texto = "".join(b.get("text", "") for b in data.get("content", []))
    m = re.search(r"\{.*\}", texto, re.S)
    if not m:
        raise RuntimeError("Claude no devolvió un guion en formato JSON.")
    guion = json.loads(m.group(0))
    if not guion.get("frases"):
        raise RuntimeError("El guion generado no tiene frases.")
    return guion


# --------------------------------------------------------------------------
# 2. Voz
# --------------------------------------------------------------------------
def tts_edge(texto, voz, velocidad, destino):
    try:
        import edge_tts
    except ImportError:
        raise RuntimeError("Falta edge-tts. Instálalo con: pip install edge-tts")

    async def _go():
        await edge_tts.Communicate(texto, voz, rate=velocidad).save(str(destino))

    asyncio.run(_go())


def tts_piper(texto, modelo, destino):
    if not modelo:
        raise RuntimeError("Con piper debes indicar el modelo .onnx (--piper-model).")
    p = subprocess.run(["piper", "--model", modelo, "--output_file", str(destino)],
                       input=texto, text=True, encoding="utf-8",
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    if p.returncode != 0:
        raise RuntimeError("Piper falló:\n" + p.stdout[-400:])


def tts_silencio(texto, destino):
    seg = max(1.2, len(texto) / 14.0)
    run(["ffmpeg", "-y", "-f", "lavfi", "-i", "anullsrc=r=44100:cl=mono",
         "-t", f"{seg:.2f}", str(destino)])


def generar_voz(texto, destino, args):
    if args.tts == "edge":
        tts_edge(texto, args.voz, args.velocidad, destino)
    elif args.tts == "piper":
        tts_piper(texto, args.piper_model, destino)
    else:
        tts_silencio(texto, destino)


# --------------------------------------------------------------------------
# 3. Visuales
# --------------------------------------------------------------------------
def pexels_get(url, clave):
    req = urllib.request.Request(url, headers={"Authorization": clave,
                                               "User-Agent": "clipper/1.0"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def descargar(url, destino):
    req = urllib.request.Request(url, headers={"User-Agent": "clipper/1.0"})
    with urllib.request.urlopen(req, timeout=90) as r, open(destino, "wb") as f:
        shutil.copyfileobj(r, f)


def buscar_clip_pexels(consulta, clave, usados, destino_base):
    """Devuelve (ruta, tipo) con tipo 'video' o 'imagen', o None si no hay nada."""
    q = urllib.parse.quote(consulta)
    try:
        data = pexels_get(
            f"https://api.pexels.com/videos/search?query={q}&orientation=portrait&per_page=8", clave)
        for v in data.get("videos", []):
            if v["id"] in usados:
                continue
            archivos = [f for f in v.get("video_files", [])
                        if f.get("file_type") == "video/mp4" and f.get("height", 0) >= 1080]
            if not archivos:
                archivos = [f for f in v.get("video_files", []) if f.get("file_type") == "video/mp4"]
            if not archivos:
                continue
            archivos.sort(key=lambda f: f.get("height", 0))
            elegido = archivos[0]
            ruta = destino_base.with_suffix(".mp4")
            descargar(elegido["link"], ruta)
            usados.add(v["id"])
            return ruta, "video"
        data = pexels_get(
            f"https://api.pexels.com/v1/search?query={q}&orientation=portrait&per_page=8", clave)
        for ph in data.get("photos", []):
            if ("f", ph["id"]) in usados:
                continue
            ruta = destino_base.with_suffix(".jpg")
            descargar(ph["src"]["portrait"], ruta)
            usados.add(("f", ph["id"]))
            return ruta, "imagen"
    except (urllib.error.URLError, OSError, KeyError, ValueError) as e:
        log(f"   aviso: Pexels falló para '{consulta}' ({e}); se usa fondo animado")
    return None


def buscar_clip_pixabay(consulta, clave, usados, destino_base):
    """Pixabay: clave gratis al registrarse, licencia libre para uso comercial."""
    q = urllib.parse.quote(consulta)
    k = urllib.parse.quote(clave)
    try:
        req = urllib.request.Request(
            f"https://pixabay.com/api/videos/?key={k}&q={q}&per_page=15&safesearch=true",
            headers={"User-Agent": "clipper/1.0"})
        with urllib.request.urlopen(req, timeout=30) as r:
            data = json.load(r)
        for v in data.get("hits", []):
            if ("v", v["id"]) in usados:
                continue
            for calidad in ("large", "medium", "small"):
                f = v.get("videos", {}).get(calidad, {})
                if f.get("url") and f.get("height", 0) >= 720:
                    ruta = destino_base.with_suffix(".mp4")
                    descargar(f["url"], ruta)
                    usados.add(("v", v["id"]))
                    return ruta, "video"
        req = urllib.request.Request(
            f"https://pixabay.com/api/?key={k}&q={q}&image_type=photo&orientation=vertical"
            f"&per_page=15&safesearch=true", headers={"User-Agent": "clipper/1.0"})
        with urllib.request.urlopen(req, timeout=30) as r:
            data = json.load(r)
        for ph in data.get("hits", []):
            if ("f", ph["id"]) in usados:
                continue
            ruta = destino_base.with_suffix(".jpg")
            descargar(ph["largeImageURL"], ruta)
            usados.add(("f", ph["id"]))
            return ruta, "imagen"
    except (urllib.error.URLError, OSError, KeyError, ValueError) as e:
        log(f"   aviso: Pixabay falló para '{consulta}' ({e}); se prueba otra fuente o fondo animado")
    return None


COLORES = [("0x1d2671", "0xc33764"), ("0x0f2027", "0x2c5364"), ("0x41295a", "0x2f0743"),
           ("0x134e5e", "0x71b280"), ("0x232526", "0x414345"), ("0x42275a", "0x734b6d")]


def crear_segmento(origen, tipo, dur, destino, indice, ajuste="llenar", oscurecer_stock=True):
    base = ["ffmpeg", "-y", "-hide_banner", "-loglevel", "error"]
    salida = ["-an", "-t", f"{dur:.3f}", "-r", str(FPS), "-c:v", "libx264", "-preset", "veryfast",
              "-crf", "20", "-pix_fmt", "yuv420p", str(destino)]
    oscurecer = "eq=brightness=-0.06" if oscurecer_stock else "null"
    if tipo == "video" and ajuste == "blur":
        # el video completo al centro y, detrás, el mismo video ampliado y difuminado
        vf = (f"split=2[bg][fg];[bg]scale={ANCHO}:{ALTO}:force_original_aspect_ratio=increase,"
              f"crop={ANCHO}:{ALTO},boxblur=25:5[bgb];"
              f"[fg]scale={ANCHO}:{ALTO}:force_original_aspect_ratio=decrease[fgs];"
              f"[bgb][fgs]overlay=(W-w)/2:(H-h)/2,setsar=1,fps={FPS},{oscurecer}")
        run(base + ["-stream_loop", "-1", "-i", str(origen), "-vf", vf] + salida)
    elif tipo == "video":
        vf = (f"scale={ANCHO}:{ALTO}:force_original_aspect_ratio=increase,"
              f"crop={ANCHO}:{ALTO},fps={FPS},setsar=1,{oscurecer}")
        run(base + ["-stream_loop", "-1", "-i", str(origen), "-vf", vf] + salida)
    elif tipo == "imagen":
        frames = int(dur * FPS) + 1
        # alterna acercar / alejar para que no se vea estático (efecto Ken Burns)
        z = ("min(zoom+0.0009,1.25)" if indice % 2 == 0
             else "if(eq(on,1),1.25,max(zoom-0.0009,1.0))")
        vf = (f"scale={ANCHO * 2}:{ALTO * 2}:force_original_aspect_ratio=increase,"
              f"crop={ANCHO * 2}:{ALTO * 2},"
              f"zoompan=z='{z}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d={frames}:s={ANCHO}x{ALTO}:fps={FPS},"
              f"setsar=1,{oscurecer}")
        run(base + ["-loop", "1", "-i", str(origen), "-vf", vf] + salida)
    else:  # fondo animado de respaldo
        c0, c1 = COLORES[indice % len(COLORES)]
        run(base + ["-f", "lavfi", "-i",
                    f"gradients=s={ANCHO}x{ALTO}:d={dur:.3f}:r={FPS}:c0={c0}:c1={c1}:speed=0.015",
                    "-vf", "setsar=1"] + salida)


# --------------------------------------------------------------------------
# 4. Subtítulos
# --------------------------------------------------------------------------
def fmt_t(s):
    ms = int(round(s * 1000))
    h, ms = divmod(ms, 3600000)
    m, ms = divmod(ms, 60000)
    sec, ms = divmod(ms, 1000)
    return f"{h:02}:{m:02}:{sec:02},{ms:03}"


def construir_srt(escenas, destino):
    """Grupos de hasta 3 palabras, repartiendo el tiempo según la longitud."""
    bloques, t0 = [], 0.0
    for esc in escenas:
        palabras = esc["texto"].split()
        grupos = [palabras[i:i + 3] for i in range(0, len(palabras), 3)]
        if not grupos:
            t0 += esc["dur"]
            continue
        pesos = [max(1, len(" ".join(g))) for g in grupos]
        total = sum(pesos)
        habla = esc["voz_dur"]
        t = t0
        for g, w in zip(grupos, pesos):
            d = habla * w / total
            bloques.append((t, t + d, " ".join(g)))
            t += d
        t0 += esc["dur"]
    with open(destino, "w", encoding="utf-8") as f:
        for i, (a, b, txt) in enumerate(bloques, 1):
            f.write(f"{i}\n{fmt_t(a)} --> {fmt_t(b)}\n{txt}\n\n")


# --------------------------------------------------------------------------
# Pipeline
# --------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--work", required=True, help="carpeta de trabajo del video")
    ap.add_argument("--out", required=True, help="ruta del mp4 final")
    ap.add_argument("--tema", default="")
    ap.add_argument("--estilo", default="")
    ap.add_argument("--guion-file", default="", help="guion propio (si se da, no se usa Claude)")
    ap.add_argument("--duracion", type=int, default=45, help="segundos objetivo")
    ap.add_argument("--idioma", default="es")
    ap.add_argument("--tts", choices=["edge", "piper", "silencio"], default="edge")
    ap.add_argument("--voz", default="es-PE-AlexNeural")
    ap.add_argument("--velocidad", default="+0%", help="edge-tts, ej. +10%%")
    ap.add_argument("--piper-model", default="")
    ap.add_argument("--musica", default="", help="mp3/wav opcional de fondo")
    ap.add_argument("--sin-stock", action="store_true", help="no usar Pexels (solo fondos animados)")
    ap.add_argument("--conservar", action="store_true", help="no borrar los archivos intermedios")
    ap.add_argument("--clip", action="append", default=[],
                    help="video o imagen propios, en orden (repetible); no se usa stock")
    ap.add_argument("--ajuste", choices=["llenar", "blur"], default="llenar",
                    help="clips propios que no son verticales: llenar (recorta) o blur (fondo difuminado)")
    args = ap.parse_args()

    work = Path(args.work).resolve()
    work.mkdir(parents=True, exist_ok=True)
    out = Path(args.out).resolve()

    # ---- 1. guion
    log("[1/5] Preparando el guion...")
    if args.guion_file:
        texto = Path(args.guion_file).read_text(encoding="utf-8")
        if args.clip:
            frases = [{"texto": f, "busqueda": ""} for f in repartir_en_escenas(texto, len(args.clip))]
        else:
            frases = [{"texto": f, "busqueda": palabras_clave(f, args.tema)}
                      for f in dividir_en_frases(texto)]
        meta = {"titulo": args.tema or "Mi video", "descripcion": "", "hashtags": []}
    else:
        if not args.tema.strip():
            raise RuntimeError("Escribe un tema o pega un guion.")
        # CLIPPER_MODEL puede traer varios modelos separados por coma: se prueba uno tras otro
        modelos = [x.strip() for x in os.environ.get("CLIPPER_MODEL", "").split(",") if x.strip()] or [""]
        g, ultimo_error = None, None
        for mod in modelos:
            os.environ["CLIPPER_MODEL"] = mod
            try:
                g = generar_guion_con_claude(args.tema, args.estilo, args.duracion, args.idioma)
                break
            except RuntimeError as e:
                ultimo_error = e
                log(f"      {mod or 'el modelo'} no respondió; se prueba el siguiente (si hay)...")
        if g is None:
            raise ultimo_error
        frases = [{"texto": f["texto"].strip(),
                   "busqueda": (f.get("busqueda") or palabras_clave(f["texto"], args.tema)).strip()}
                  for f in g["frases"] if f.get("texto", "").strip()]
        meta = {k: g.get(k, "") for k in ("titulo", "descripcion", "hashtags")}
    if not frases:
        raise RuntimeError("El guion quedó vacío.")
    if len(frases) > 40:
        raise RuntimeError("El guion tiene demasiadas frases (máximo 40).")
    log(f"      {len(frases)} escenas")

    # ---- 2. voz
    log("[2/5] Generando la voz...")
    escenas = []
    for i, fr in enumerate(frases):
        crudo = work / f"voz_{i:02}_raw"
        crudo = crudo.with_suffix(".mp3" if args.tts == "edge" else ".wav")
        generar_voz(fr["texto"], crudo, args)
        vd = duracion_audio(crudo)
        dur = vd + 0.25  # pequeña pausa entre frases
        wav = work / f"voz_{i:02}.wav"
        run(["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-i", str(crudo),
             "-af", f"apad=whole_dur={dur:.3f}", "-t", f"{dur:.3f}",
             "-ar", "44100", "-ac", "1", str(wav)])
        escenas.append({"texto": fr["texto"], "busqueda": fr["busqueda"],
                        "voz_dur": vd, "dur": dur, "wav": wav})

    # ---- 3. visuales
    log("[3/5] Buscando y preparando los visuales...")
    pixabay = "" if args.sin_stock else os.environ.get("PIXABAY_API_KEY", "").strip()
    pexels = "" if args.sin_stock else os.environ.get("PEXELS_API_KEY", "").strip()
    if not pixabay and not pexels and not args.clip:
        log("      (sin PIXABAY_API_KEY ni PEXELS_API_KEY: se usarán fondos animados)")
    usados, segmentos = set(), []
    for i, esc in enumerate(escenas):
        base = work / f"stock_{i:02}"
        encontrado = None
        propio = None
        if args.clip:
            ruta = Path(args.clip[i % len(args.clip)])
            propio = (ruta, "imagen" if ruta.suffix.lower() in (".png", ".jpg", ".jpeg", ".webp") else "video")
        if pixabay and not propio:
            encontrado = buscar_clip_pixabay(esc["busqueda"], pixabay, usados, base)
        if not propio and not encontrado and pexels:
            encontrado = buscar_clip_pexels(esc["busqueda"], pexels, usados, base)
        origen, tipo = propio or encontrado or (None, "fondo")
        seg = work / f"seg_{i:02}.mp4"
        crear_segmento(origen, tipo, esc["dur"], seg, i, args.ajuste, oscurecer_stock=not propio)
        segmentos.append(seg)
        log(f"      escena {i + 1}/{len(escenas)}: {tipo} ({esc['busqueda']})")

    # ---- 4. unir + subtítulos
    log("[4/5] Uniendo escenas y creando subtítulos...")
    lista_v = work / "lista_video.txt"
    lista_a = work / "lista_audio.txt"
    lista_v.write_text("".join(f"file '{s.name}'\n" for s in segmentos), encoding="utf-8")
    lista_a.write_text("".join(f"file '{e['wav'].name}'\n" for e in escenas), encoding="utf-8")
    run(["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-f", "concat", "-safe", "0",
         "-i", lista_v.name, "-c", "copy", "video_unido.mp4"], cwd=work)
    run(["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-f", "concat", "-safe", "0",
         "-i", lista_a.name, "-c", "copy", "voz_unida.wav"], cwd=work)
    construir_srt(escenas, work / "subs.srt")

    # ---- 5. montaje final
    log("[5/5] Montaje final...")
    estilo_sub = ("FontName=Arial,FontSize=14,Bold=1,PrimaryColour=&H00FFFFFF,"
                  "OutlineColour=&H00000000,BorderStyle=1,Outline=3,Shadow=1,Alignment=2,MarginV=70")
    vf = f"subtitles=subs.srt:charenc=UTF-8:force_style='{estilo_sub}'"
    cmd = ["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-i", "video_unido.mp4", "-i", "voz_unida.wav"]
    musica = Path(args.musica) if args.musica else None
    if musica and musica.exists():
        cmd += ["-stream_loop", "-1", "-i", str(musica.resolve()),
                "-filter_complex",
                "[2:a]volume=0.12[m];[1:a][m]amix=inputs=2:duration=first:dropout_transition=0[a]",
                "-map", "0:v", "-map", "[a]"]
    else:
        cmd += ["-map", "0:v", "-map", "1:a"]
    cmd += ["-vf", vf, "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "160k", "-shortest", "-movflags", "+faststart", str(out)]
    run(cmd, cwd=work)

    meta["duracion"] = round(sum(e["dur"] for e in escenas), 1)
    (work / "meta.json").write_text(json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8")
    if not args.conservar:
        # borra solo los archivos intermedios que creó este script; queda el video y meta.json
        patrones = ["seg_*.mp4", "stock_*.mp4", "stock_*.jpg", "voz_*", "lista_*.txt",
                    "video_unido.mp4", "subs.srt"]
        for patron in patrones:
            for f in work.glob(patron):
                if f.is_file() and f.resolve() != out:
                    try:
                        f.unlink()
                    except OSError:
                        pass
    log(f"LISTO {out}")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # el mensaje llega a la interfaz web
        print(f"ERROR: {e}", flush=True)
        sys.exit(1)
