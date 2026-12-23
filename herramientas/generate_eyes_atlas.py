#!/usr/bin/env python3
"""
Genera una PLANTILLA de atlas de ojos a partir de la cara de una skin.

Uso:
    python herramientas/generate_eyes_atlas.py herrero.png            ->  herrero_eyes.png
    python herramientas/generate_eyes_atlas.py herrero.png salida.png

Requiere Pillow:  pip install pillow

El atlas tiene 7 cuadros de 8x8 en fila (con skins de mas resolucion, proporcionalmente mas grandes):
    0 abiertos | 1 entornados | 2 cerrados | 3 pupilas a la izquierda | 4 a la derecha | 5 arriba | 6 abajo
(izquierda y derecha son las de la imagen, como se ve la cara de frente)

Es solo un punto de partida: detecta los ojos por color y desplaza las pupilas un pixel. Abri el resultado en
Blockbench o en tu editor de pixel art y retocalo (sobre todo los cuadros 1 y 2, los parpados).
Guardalo junto a la skin: assets/enzoland-5-mod/textures/npc/<skin>_eyes.png
"""
import sys
from collections import Counter
from pathlib import Path

from PIL import Image

FRAMES = 7


def lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def dist(a, b):
    return sum(abs(a[i] - b[i]) for i in range(3))


def darken(c, f):
    return (int(c[0] * f), int(c[1] * f), int(c[2] * f), 255)


def clusters_of(points):
    remaining = set(points)
    result = []
    while remaining:
        stack = [remaining.pop()]
        group = set(stack)
        while stack:
            x, y = stack.pop()
            for n in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                if n in remaining:
                    remaining.remove(n)
                    group.add(n)
                    stack.append(n)
        result.append(group)
    return result


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 1
    skin_path = Path(sys.argv[1])
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else skin_path.with_name(skin_path.stem + "_eyes.png")

    img = Image.open(skin_path).convert("RGBA")
    s = max(1, img.width // 64)
    face = [[img.getpixel(((8 + x) * s, (8 + y) * s)) for x in range(8)] for y in range(8)]

    skin = Counter(face[y][x] for y in range(4, 8) for x in range(8)).most_common(1)[0][0]
    eye_pixels = {(x, y) for y in range(3, 6) for x in range(8)
                  if face[y][x][3] > 0 and dist(face[y][x], skin) > 90}
    clusters = clusters_of(eye_pixels)
    if not clusters:
        print("No se detectaron ojos en la cara (filas 3 a 5). Los cuadros salen iguales: dibujalos a mano.")

    def copy_face():
        return [row[:] for row in face]

    def closed_lid(frame, cluster, strength):
        ys = [p[1] for p in cluster]
        for (x, y) in cluster:
            frame[y][x] = skin
        lash_row = max(ys)
        for (x, y) in cluster:
            if y == lash_row:
                frame[y][x] = darken(skin, strength)

    def half_lid(frame, cluster):
        ys = [p[1] for p in cluster]
        top = min(ys)
        if max(ys) == top:  # ojo de una sola fila: queda una linea oscura
            for (x, y) in cluster:
                frame[y][x] = darken(skin, 0.7)
            return
        for (x, y) in cluster:
            if y == top:
                frame[y][x] = darken(skin, 0.85)

    def shifted(dx, dy):
        frame = copy_face()
        for cluster in clusters:
            lums = [lum(face[y][x]) for (x, y) in cluster]
            if max(lums) - min(lums) < 40:
                continue  # sin contraste entre blanco y pupila: no hay nada que mover
            threshold = (max(lums) + min(lums)) / 2
            pupils = [(x, y) for (x, y) in cluster if lum(face[y][x]) <= threshold]
            for (x, y) in pupils:
                target = (x + dx, y + dy)
                if target in cluster and target not in pupils:
                    frame[y][x], frame[target[1]][target[0]] = face[target[1]][target[0]], face[y][x]
        return frame

    frames = [copy_face()]

    half = copy_face()
    for cluster in clusters:
        half_lid(half, cluster)
    frames.append(half)

    closed = copy_face()
    for cluster in clusters:
        closed_lid(closed, cluster, 0.6)
    frames.append(closed)

    frames.append(shifted(-1, 0))
    frames.append(shifted(1, 0))
    frames.append(shifted(0, -1))
    frames.append(shifted(0, 1))

    atlas = Image.new("RGBA", (8 * FRAMES, 8))
    for f, frame in enumerate(frames):
        for y in range(8):
            for x in range(8):
                atlas.putpixel((f * 8 + x, y), frame[y][x])
    if s > 1:
        atlas = atlas.resize((8 * FRAMES * s, 8 * s), Image.NEAREST)
    atlas.save(out)
    print(f"Atlas guardado en {out} ({len(clusters)} ojo(s) detectado(s)). Retocalo antes de usarlo.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
