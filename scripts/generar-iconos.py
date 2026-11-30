#!/usr/bin/env python3
"""
Genera los iconos de lanzamiento de GLP CR.

Por qué un script y no archivos a mano: los iconos son 5 densidades + una capa
de foreground adaptativa, y regenerarlos a mano es tedioso y fácil de equivocar.

Uso:
    python3 scripts/generar-iconos.py

Produce (relativo a app/src/main/res):
    mipmap-mdpi/ic_launcher.png        48x48
    mipmap-hdpi/ic_launcher.png        72x72
    mipmap-xhdpi/ic_launcher.png       96x96
    mipmap-xxhdpi/ic_launcher.png     144x144
    mipmap-xxxhdpi/ic_launcher.png    192x192
    mipmap-xxxhdpi/ic_launcher_foreground.png  432x432 (capa adaptativa)

Diseño: una gota blanca sobre verde. La gota representa el GLP.
"""

from pathlib import Path

from PIL import Image, ImageDraw

# Verde del tema (verde oscuro, buen contraste con blanco).
VERDE = (11, 110, 79, 255)
VERDE_CLARO = (16, 141, 102, 255)
BLANCO = (255, 255, 255, 255)

RES = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res"
SUPER = 4  # se dibuja al cuádruple y se reduce: bordes suaves sin antialias manual


def _gota(draw: ImageDraw.ImageDraw, s: int, cx: float, cy: float, escala: float) -> None:
    """Dibuja una gota (círculo + triángulo) centrada en (cx, cy)."""
    r = 0.30 * s * escala
    # Cuerpo redondo de la gota.
    draw.ellipse(
        [cx - r, cy - r, cx + r, cy + r],
        fill=BLANCO,
    )
    # Punta superior. Se solapa con el círculo para que la unión no se note.
    draw.polygon(
        [
            (cx - 0.80 * r, cy - 0.26 * r),
            (cx + 0.80 * r, cy - 0.26 * r),
            (cx, cy - 2.10 * r),
        ],
        fill=BLANCO,
    )


def dibujar(s: int, *, con_fondo: bool, escala_gota: float) -> Image.Image:
    """Dibuja el icono a tamaño s*SUPER y lo reduce."""
    n = s * SUPER
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    if con_fondo:
        # Fondo con degradado vertical suave, esquinas apenas redondeadas
        # (el lanzador recorta la forma; no hace falta máscara).
        for y in range(n):
            t = y / max(n - 1, 1)
            r = round(VERDE_CLARO[0] * (1 - t) + VERDE[0] * t)
            g = round(VERDE_CLARO[1] * (1 - t) + VERDE[1] * t)
            b = round(VERDE_CLARO[2] * (1 - t) + VERDE[2] * t)
            d.line([(0, y), (n, y)], fill=(r, g, b, 255))

    _gota(d, n, n / 2, n / 2 * 1.06, escala_gota)

    return img.resize((s, s), Image.LANCZOS)


def main() -> None:
    densidades = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }

    for carpeta, tam in densidades.items():
        destino = RES / carpeta
        destino.mkdir(parents=True, exist_ok=True)
        # Icono "legacy" (Android 7 y anteriores): gota sobre fondo verde.
        dibujar(tam, con_fondo=True, escala_gota=1.0).save(destino / "ic_launcher.png")
        print(f"  {carpeta}/ic_launcher.png  {tam}x{tam}")

    # Capa de foreground adaptativa (Android 8+).
    # 108dp de lienzo, pero solo los 72dp centrales son zona segura:
    # por eso la gota va más pequeña y centrada.
    destino = RES / "mipmap-xxxhdpi"
    destino.mkdir(parents=True, exist_ok=True)
    dibujar(432, con_fondo=False, escala_gota=0.62).save(
        destino / "ic_launcher_foreground.png"
    )
    print("  mipmap-xxxhdpi/ic_launcher_foreground.png  432x432")

    # Play Store / documentación: un PNG grande a color.
    extra = RES.parent.parent.parent.parent / "docs"
    extra.mkdir(parents=True, exist_ok=True)
    dibujar(512, con_fondo=True, escala_gota=1.0).save(extra / "icono-512.png")
    print("  docs/icono-512.png  512x512")


if __name__ == "__main__":
    main()
