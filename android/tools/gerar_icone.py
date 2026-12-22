#!/usr/bin/env python3
"""Gera o icone do app: um A de pedra com clarao vermelho, no estilo do titulo do jogo (nenhuma arte dele). Usa Pillow."""
import pathlib, random
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops

RES = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/res"
N = 768


def main():
    mascara = Image.new("L", (N, N))
    d = ImageDraw.Draw(mascara)
    fonte = ImageFont.truetype("C:/Windows/Fonts/timesbd.ttf", 640)
    c = d.textbbox((0, 0), "A", font=fonte)
    d.text(((N - c[2] - c[0]) / 2, (N - c[3] - c[1]) / 2 - 20), "A", font=fonte, fill=255)
    mascara = mascara.transform((N, N), Image.AFFINE, (1, .2, -.2 * N / 2, 0, 1, 0), Image.BICUBIC)
    d = ImageDraw.Draw(mascara)
    d.polygon([(70, 640), (420, 676), (715, 560), (430, 640)], fill=255)  # o risco de espada

    fundo = Image.new("RGB", (N, N), (10, 8, 12))
    for raio, largura, cor in ((58, 41, (150, 14, 8)), (26, 23, (225, 40, 20)), (9, 9, (255, 96, 56))):
        brilho = mascara.filter(ImageFilter.MaxFilter(largura)).filter(ImageFilter.GaussianBlur(raio))
        fundo.paste(Image.new("RGB", (N, N), cor), mask=brilho)

    pedra = Image.new("RGB", (N, N))
    p = ImageDraw.Draw(pedra)
    for y in range(N):
        t = y / N
        p.line([(0, y), (N, y)], fill=tuple(int(a + (b - a) * t) for a, b in ((168, 58), (174, 62), (172, 66))))
    sorte = random.Random(1997)
    manchas = Image.new("RGBA", (N, N))
    m = ImageDraw.Draw(manchas)
    for _ in range(1500):
        x, y, r = sorte.random() * N, sorte.random() * N, 3 + sorte.random() * 15
        m.ellipse([x - r * 1.7, y - r, x + r * 1.7, y + r], fill=(255, 255, 250, 20) if sorte.random() < .5 else (0, 0, 0, 34))
    manchas = manchas.filter(ImageFilter.GaussianBlur(5))
    pedra.paste(manchas, mask=manchas)
    borda = ImageChops.subtract(mascara, mascara.filter(ImageFilter.MinFilter(9)))
    pedra.paste(Image.new("RGB", (N, N), (222, 226, 216)), mask=borda.point(lambda v: v * 3 // 5))
    fundo.paste(pedra, mask=mascara)

    canto = Image.new("L", (N, N))
    ImageDraw.Draw(canto).rounded_rectangle([0, 0, N - 1, N - 1], 150, fill=255)
    fundo.putalpha(canto)
    for pasta, lado in (("mipmap-xhdpi", 96), ("mipmap-xxxhdpi", 192)):
        (RES / pasta).mkdir(parents=True, exist_ok=True)
        fundo.resize((lado, lado), Image.LANCZOS).save(RES / pasta / "ic_launcher.png")
    return fundo


if __name__ == "__main__":
    main()
