#!/usr/bin/env python3
"""Gera, a partir do disco em disc/, o codigo que o app compila. Nada daqui vai para o git.

  build/generated/game   menu da Definitive Edition e, em overlays_static*.c, os programas do jogo
  build/generated/bios   OpenBIOS (livre) recompilada

Uso: python android/tools/gerar.py [--emissores PASTA] [--processos N]
Os emissores (psxrecomp-game e psxrecomp-bios) saem de psxrecomp/recompiler; veja android/README.md.
"""
import argparse, pathlib, shutil, subprocess, sys

RAIZ = pathlib.Path(__file__).resolve().parents[2]
MOTOR = RAIZ / "psxrecomp"
GERADO = RAIZ / "build/generated"
CUE = RAIZ / "disc/alundra-de41-ptbr.cue"


def rodar(*cmd, pasta=RAIZ):
    print(">", " ".join(map(str, cmd)), flush=True)
    subprocess.run([str(c) for c in cmd], cwd=pasta, check=True)


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("--emissores", type=pathlib.Path, default=RAIZ / "build/emissores")
    a.add_argument("--processos", type=int, default=6)
    a = a.parse_args()
    exe = ".exe" if sys.platform == "win32" else ""
    jogo, bios = a.emissores / f"psxrecomp-game{exe}", a.emissores / f"psxrecomp-bios{exe}"
    if not CUE.is_file():
        sys.exit(f"Falta {CUE}: rode android/tools/preparar_disco.py")

    # OpenBIOS: o carimbo diz ao CMake que esta em dia (senao ele tentaria compilar o emissor para o Android)
    saida = GERADO / "bios"
    saida.mkdir(parents=True, exist_ok=True)
    rodar(bios, "--config", "bios/OpenBIOS.toml", "--out-dir", saida, pasta=MOTOR)

    rodar(jogo, "--config", "game.toml")

    cps = "psx_cps_mark_game" in (GERADO / "game/SLUS_005.53_dispatch.c").read_text(encoding="utf-8", errors="ignore")
    trabalho = RAIZ / "build/aot"
    shutil.rmtree(trabalho, ignore_errors=True)
    rodar(sys.executable, "-X", "utf8", MOTOR / "tools/aot_overlay_pipeline.py", "static",
          "--profile", "aot/overlays.json", "--game-toml", "game.toml", "--disc", CUE, "--recompiler", jogo,
          "--work-dir", trabalho, "--workers", a.processos, "--out-dir", GERADO / "game", *(["--cps"] if cps else []))


if __name__ == "__main__":
    main()
