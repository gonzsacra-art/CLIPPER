#!/usr/bin/env python3
"""
Voces en español de edge-tts (gratis).

  python voces.py listar --out=voces.json
  python voces.py muestra --voz=es-PE-AlexNeural --texto="Hola" --out=muestra.mp3
"""
import argparse
import asyncio
import json
import sys

PAISES = {
    "AR": "Argentina", "BO": "Bolivia", "CL": "Chile", "CO": "Colombia", "CR": "Costa Rica",
    "CU": "Cuba", "DO": "Rep. Dominicana", "EC": "Ecuador", "ES": "España", "GQ": "Guinea Ecuatorial",
    "GT": "Guatemala", "HN": "Honduras", "MX": "México", "NI": "Nicaragua", "PA": "Panamá",
    "PE": "Perú", "PR": "Puerto Rico", "PY": "Paraguay", "SV": "El Salvador", "US": "Estados Unidos",
    "UY": "Uruguay", "VE": "Venezuela",
}


def cargar_edge():
    try:
        import edge_tts
    except ImportError:
        raise RuntimeError("Falta edge-tts. Instálalo con: pip install edge-tts")
    return edge_tts


def listar(salida):
    edge_tts = cargar_edge()
    try:
        todas = asyncio.run(edge_tts.list_voices())
    except Exception as e:
        raise RuntimeError(f"No se pudo obtener la lista de voces (¿hay internet?): {e}")
    voces = []
    for v in todas:
        locale = v.get("Locale", "")
        if not locale.startswith("es-"):
            continue
        partes = v["ShortName"].split("-")  # es-PE-AlexNeural
        nombre = partes[2].removesuffix("Neural") if len(partes) > 2 else v["ShortName"]
        voces.append({
            "id": v["ShortName"],
            "nombre": nombre,
            "pais": PAISES.get(locale[3:], locale[3:]),
            "genero": "mujer" if v.get("Gender") == "Female" else "hombre",
        })
    if not voces:
        raise RuntimeError("No se encontraron voces en español.")
    voces.sort(key=lambda x: (x["pais"], x["nombre"]))
    with open(salida, "w", encoding="utf-8") as f:
        json.dump(voces, f, ensure_ascii=False)
    print(f"{len(voces)} voces guardadas")


def muestra(voz, texto, salida):
    edge_tts = cargar_edge()

    async def _go():
        await edge_tts.Communicate(texto, voz).save(salida)

    try:
        asyncio.run(_go())
    except Exception as e:
        raise RuntimeError(f"No se pudo generar la muestra de {voz}: {e}")
    print("muestra lista")


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    a = sub.add_parser("listar")
    a.add_argument("--out", required=True)
    b = sub.add_parser("muestra")
    b.add_argument("--voz", required=True)
    b.add_argument("--texto", required=True)
    b.add_argument("--out", required=True)
    args = ap.parse_args()
    if args.cmd == "listar":
        listar(args.out)
    else:
        muestra(args.voz, args.texto, args.out)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print(f"ERROR: {e}", flush=True)
        sys.exit(1)
