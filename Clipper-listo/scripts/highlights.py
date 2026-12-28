"""
Descarga un video de YouTube y encuentra sus mejores momentos.

Uso:
    python highlights.py <url> <carpeta> <cantidad> <duracion_seg> <salida.txt>

Escribe en <salida.txt>:
    linea 1:  ruta del video descargado
    linea 2:  titulo del video
    lineas 3+: inicio<TAB>duracion<TAB>puntaje<TAB>metodo   (metodo = heatmap | audio)

Como se eligen los momentos:
  1) "Most replayed" de YouTube (heatmap): las partes que mas repite la gente.
     Es la mejor señal, pero YouTube solo la muestra en videos con suficientes vistas.
  2) Si no hay heatmap: se analiza el audio (las partes con mas energia/emocion).
"""
import array
import glob
import os
import shutil
import subprocess
import sys

import yt_dlp

MAX_SEG = 60


def descargar(url, carpeta):
    opciones = {
        "format": "bv*[height<=1080]+ba/b[height<=1080]/b",
        "merge_output_format": "mp4",
        "outtmpl": os.path.join(carpeta, "fuente.%(ext)s"),
        "noplaylist": True,
        "quiet": True,
        "no_warnings": True,
        "retries": 5,
    }
    # YouTube ahora exige un programa de JavaScript para resolver su reto anti-bots
    for runtime in ("deno", "node"):
        if shutil.which(runtime):
            opciones["js_runtimes"] = {runtime: {}}
            break
    # Último recurso si YouTube da 403: usar las cookies del navegador (chrome, firefox, edge...)
    navegador = os.environ.get("CLIPPER_COOKIES")
    if navegador:
        opciones["cookiesfrombrowser"] = (navegador,)
    with yt_dlp.YoutubeDL(opciones) as ydl:
        info = ydl.extract_info(url, download=True)
    archivos = glob.glob(os.path.join(carpeta, "fuente.*"))
    mp4 = [a for a in archivos if a.endswith(".mp4")]
    if not (mp4 or archivos):
        raise RuntimeError("No se pudo descargar el video")
    return (mp4 or archivos)[0], info


def heat_por_segundo(info, duracion):
    """Convierte el heatmap de YouTube en un valor por segundo."""
    mapa = info.get("heatmap")
    if not mapa:
        return None
    seg = [0.0] * int(duracion + 1)
    for h in mapa:
        a, b, v = int(h["start_time"]), int(h["end_time"]) + 1, h["value"]
        for s in range(a, min(b, len(seg))):
            seg[s] = v
    return seg


def audio_por_segundo(video):
    """Energia (RMS) por segundo, solo con la libreria estandar."""
    cmd = ["ffmpeg", "-v", "error", "-i", video, "-vn", "-ac", "1", "-ar", "8000",
           "-f", "s16le", "-"]
    datos = subprocess.run(cmd, capture_output=True, check=True).stdout
    muestras = array.array("h")
    muestras.frombytes(datos[: len(datos) // 2 * 2])
    n = 8000
    valores = []
    for i in range(0, len(muestras), n):
        bloque = muestras[i:i + n]
        if not bloque:
            break
        valores.append((sum(x * x for x in bloque) / len(bloque)) ** 0.5)
    return valores


def suavizar(v, k=3):
    out = []
    for i in range(len(v)):
        a, b = max(0, i - k), min(len(v), i + k + 1)
        out.append(sum(v[a:b]) / (b - a))
    return out


def mejores_ventanas(puntaje, largo, cantidad):
    """Elige las `cantidad` ventanas de `largo` s con mayor promedio y sin solaparse."""
    n = len(puntaje)
    if n <= largo:
        return [(0, n, sum(puntaje) / max(n, 1))]
    pref = [0.0]
    for x in puntaje:
        pref.append(pref[-1] + x)
    candidatas = sorted(
        ((pref[i + largo] - pref[i]) / largo, i) for i in range(n - largo + 1)
    )[::-1]
    elegidas = []
    mejor = candidatas[0][0]
    for score, ini in candidatas:
        # no vale la pena sacar un "mejor momento" que es mucho más flojo que el mejor
        if elegidas and score < mejor * 0.4:
            break
        if all(ini + largo <= e[0] or ini >= e[0] + largo for e in elegidas):
            elegidas.append((ini, largo, score))
        if len(elegidas) == cantidad:
            break
    return sorted(elegidas)


def main():
    url, carpeta, cantidad, largo, salida = sys.argv[1:6]
    cantidad, largo = int(cantidad), min(int(largo), MAX_SEG)
    os.makedirs(carpeta, exist_ok=True)

    video, info = descargar(url, carpeta)
    duracion = float(info.get("duration") or 0)
    if duracion <= 0:
        raise RuntimeError("No se pudo leer la duracion del video")

    metodo = "heatmap"
    puntaje = heat_por_segundo(info, duracion)
    if puntaje is None:
        metodo = "audio"
        puntaje = audio_por_segundo(video)
    puntaje = suavizar(puntaje)
    mayor = max(puntaje) or 1.0
    puntaje = [p / mayor for p in puntaje]

    ventanas = mejores_ventanas(puntaje, largo, cantidad)
    with open(salida, "w", encoding="utf-8") as f:
        f.write(video + "\n")
        f.write((info.get("title") or "video").replace("\n", " ") + "\n")
        for ini, dur, score in ventanas:
            dur = min(dur, duracion - ini)
            f.write(f"{ini}\t{int(dur)}\t{score:.3f}\t{metodo}\n")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # el runner de Java muestra la linea "ERROR: ..."
        print(f"ERROR: {e}")
        sys.exit(1)
