#!/usr/bin/env python3
"""
Genera assets/enzoland-5-mod/sounds.json a partir de los archivos .ogg del mod.

Carpetas (dentro de src/main/resources/assets/enzoland-5-mod/sounds/):
    music/   -> musica de fondo (se reproduce en streaming)        evento: music.<nombre>
    fx/      -> efectos de sonido                                    evento: fx.<nombre>
    dialog/  -> voces de dialogos                                    evento: dialog.<nombre>

Uso (desde la carpeta raiz del proyecto del mod):
    python herramientas/generate_sounds.py

Los eventos que no empiezan con music. / fx. / dialog. (los que escribas a mano) se conservan.
Los nombres de archivo solo pueden tener letras minusculas, numeros, _ y -.
"""
import json
import re
import sys
from pathlib import Path

NAMESPACE = "enzoland-5-mod"
FOLDERS = {"music": True, "fx": True, "dialog": True}  # carpeta -> reproducir en streaming (el reverb de las cinematicas lo necesita)
GENERATED_PREFIXES = tuple(f"{folder}." for folder in FOLDERS)
VALID = re.compile(r"^[a-z0-9_\-/]+$")


def main() -> int:
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("src/main/resources/assets") / NAMESPACE
    sounds_dir = root / "sounds"
    out = root / "sounds.json"

    existing = {}
    if out.exists():
        existing = json.loads(out.read_text(encoding="utf-8"))
    result = {key: value for key, value in existing.items() if not key.startswith(GENERATED_PREFIXES)}

    count = 0
    for folder, stream in FOLDERS.items():
        directory = sounds_dir / folder
        directory.mkdir(parents=True, exist_ok=True)
        for file in sorted(directory.rglob("*.ogg")):
            rel = file.relative_to(sounds_dir).with_suffix("").as_posix()  # ej. music/tema_principal
            if not VALID.match(rel):
                print(f"  OMITIDO (nombre invalido, usa minusculas, numeros, _ y -): {file.name}")
                continue
            name = rel[len(folder) + 1:].replace("/", "_")
            result[f"{folder}.{name}"] = {"sounds": [{"name": f"{NAMESPACE}:{rel}", "stream": stream}]}
            count += 1
            print(f"  {folder}.{name}  <-  {file.name}")

    out.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Listo: {count} sonido(s) en {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
