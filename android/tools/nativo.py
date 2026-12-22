#!/usr/bin/env python3
"""Compila libmain.so para arm64 e junta o que vai no APK. Chamado pelo Gradle.

Sem --publico (debug): motor + jogo recompilado a partir do disco de quem compila. So para uso proprio.
Com --publico (release): motor + tabelas vazias (android/interpretado). Compila uma copia do projeto que so tem arquivos
do git, entao nada derivado do disco pode entrar, e confere isso no fim.

  SAIDA/jniLibs/arm64-v8a/libmain.so
  SAIDA/assets/dados/                 pasta de dados do motor: game.toml, mods/, bios/ (OpenBIOS), assets/
  SAIDA/assets/licencas/
"""
import argparse, pathlib, re, shutil, subprocess, sys

RAIZ = pathlib.Path(__file__).resolve().parents[2]
MOTOR = RAIZ / "psxrecomp"
PUBLICO = RAIZ / "build/publico"


def rodar(*cmd, **k):
    return subprocess.run([str(c) for c in cmd], check=True, **k)


def copiar(origem, destino):
    """So o que mudou, para o CMake nao recompilar tudo."""
    if not destino.is_file() or destino.read_bytes() != origem:
        destino.parent.mkdir(parents=True, exist_ok=True)
        destino.write_bytes(origem)


def copia_publica():
    """O projeto sem disco, sem build/generated e sem a lista de programas do disco (aot/)."""
    arquivos = subprocess.run(["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", "CMakeLists.txt",
                               "game.toml", "game_options.toml", "title.toml", "VERSION", "assets", "mods"],
                              cwd=RAIZ, check=True, capture_output=True).stdout.decode().split("\0")
    for nome in filter(None, arquivos):
        dados = (RAIZ / nome).read_bytes()
        if nome == "title.toml":
            assert dados.count(b"static_overlays = true") == 1
            dados = dados.replace(b"static_overlays = true", b"static_overlays = false")
        copiar(dados, PUBLICO / nome)
    jogo = PUBLICO / "build/generated/game"
    copiar((RAIZ / "android/interpretado/game_dispatch.c").read_bytes(), jogo / "SLUS_005.53_dispatch.c")
    # O motor le estas marcas para saber que o emissor era o atual
    copiar(b"/* Vazio de proposito: veja android/interpretado/game_dispatch.c. psx-direct-memory-v1 psx-observation-edge-v1 */\n"
           b'#include "psx_runtime.h"\n#include "psx_native_span.h"\n', jogo / "SLUS_005.53_full_00.c")
    return PUBLICO


def conferir(build, nm):
    """O APK publico depende disto: nenhuma rotina do jogo entre os simbolos (func_8001xxxx, ov_...)."""
    simbolos = subprocess.run([nm, build / "libAlundra.so"], check=True, capture_output=True, text=True).stdout
    achados = re.findall(r"\b(?:ov_[0-9A-F]{8}_\S+|func_8[0-9A-F]{7})\b", simbolos)
    if achados:
        sys.exit(f"A biblioteca publica tem {len(achados)} rotinas do jogo, como {achados[0]}. Nada foi gerado.")
    print("Conferido: nenhuma rotina do jogo na biblioteca publica")


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--sdk", type=pathlib.Path, required=True)
    a.add_argument("--ndk", required=True)
    a.add_argument("--sdl", type=pathlib.Path, required=True)
    a.add_argument("--saida", type=pathlib.Path, required=True)
    a.add_argument("--publico", action="store_true")
    a = a.parse_args()
    ext = ".exe" if sys.platform == "win32" else ""
    ferramentas = a.sdk / "cmake/3.31.6/bin"
    cmake, ninja = ferramentas / f"cmake{ext}", ferramentas / f"ninja{ext}"
    ndk = a.sdk / "ndk" / a.ndk
    gerado = RAIZ / "build/generated"
    a.sdl = a.sdl.resolve()
    BUILD = RAIZ / ("build/android-arm64-publico" if a.publico else "build/android-arm64")
    if not (gerado / "bios/OpenBIOS_full.c").is_file() or not (a.publico or (gerado / "game/overlays_static.c").is_file()):
        sys.exit("Falta o codigo do jogo: rode python android/tools/gerar.py (veja android/README.md)")

    # O emissor da BIOS e um programa do PC. Com o carimbo certo, o CMake usa o que gerar.py fez em vez de compila-lo
    bios = BUILD / "generated/bios"
    bios.mkdir(parents=True, exist_ok=True)
    for f in (gerado / "bios").glob("OpenBIOS*"):
        if not (bios / f.name).is_file() or (bios / f.name).read_bytes() != f.read_bytes():
            shutil.copy2(f, bios / f.name)
    carimbo = rodar(cmake, f"-DROOT={MOTOR.as_posix()}", f"-DPROFILE={(MOTOR / 'bios/OpenBIOS.toml').as_posix()}",
                    "-P", MOTOR / "tools/bios_emitter_fingerprint.cmake", capture_output=True, text=True).stdout
    (bios / "OpenBIOS.emitter.sha").write_text(carimbo)

    projeto = copia_publica() if a.publico else RAIZ
    if not (BUILD / "build.ninja").is_file():
        rodar(cmake, "-S", projeto, f"-DPSXRECOMP_ROOT={MOTOR.as_posix()}", f"-DRECOMP_UI_ROOT={(RAIZ / 'recomp-ui').as_posix()}",
              "-B", BUILD, "-G", "Ninja", f"-DCMAKE_MAKE_PROGRAM={ninja.as_posix()}",
              f"-DCMAKE_TOOLCHAIN_FILE={(ndk / 'build/cmake/android.toolchain.cmake').as_posix()}",
              "-DANDROID_ABI=arm64-v8a", "-DANDROID_PLATFORM=android-29", "-DANDROID_STL=c++_static",
              "-DCMAKE_BUILD_TYPE=Release", "-DPSX_ENABLE_VULKAN=OFF",
              f"-DFETCHCONTENT_SOURCE_DIR_SDL3={a.sdl.as_posix()}",
              # O interpretador chama funcoes curtas de outros arquivos a cada instrucao: com IPO elas entram nele
              f"-DPSX_RUNTIME_IPO={'ON' if a.publico else 'OFF'}")
    rodar(cmake, "--build", BUILD, "--target", "psx-runtime")
    if a.publico:
        conferir(BUILD, next((ndk / "toolchains/llvm/prebuilt").glob(f"*/bin/llvm-nm{ext}")))

    shutil.rmtree(a.saida, ignore_errors=True)
    lib = a.saida / "jniLibs/arm64-v8a"
    lib.mkdir(parents=True)
    strip = next((ndk / "toolchains/llvm/prebuilt").glob(f"*/bin/llvm-strip{ext}"))
    rodar(strip, "--strip-unneeded", "-o", lib / "libmain.so", BUILD / "libAlundra.so")

    dados = a.saida / "assets/dados"
    dados.mkdir(parents=True)
    shutil.copy2(BUILD / "game.toml", dados)
    shutil.copy2(RAIZ / "game-usa.toml", dados)
    # A Definitive Edition em ingles tem o mesmo menu e o mesmo jogo da PT-BR; muda so a pasta dos cartoes de memoria
    config, trocas = re.subn(r'(?m)^memcard_dir = "saves"$', 'memcard_dir = "saves/de-usa"',
                             (BUILD / "game.toml").read_text(encoding="utf-8"))
    if trocas != 1:
        sys.exit("game.toml: memcard_dir nao encontrado")
    (dados / "game-de-usa.toml").write_text(config, encoding="utf-8", newline="\n")
    for pasta in ("bios", "assets"):
        if (BUILD / pasta).is_dir():
            shutil.copytree(BUILD / pasta, dados / pasta)
    # O CMake so copia as fontes do menu quando compila o launcher do PC
    fontes = dados / "assets/fonts"
    fontes.mkdir(parents=True, exist_ok=True)
    for f in (RAIZ / "recomp-ui/assets/common/fonts").glob("*.ttf"):
        shutil.copy2(f, fontes)
    shutil.copytree(BUILD / "mods/bundled", dados / "mods/bundled")
    shutil.copy2(RAIZ / "android/mods_padrao.toml", dados / "mods/state.toml")

    licencas = a.saida / "assets/licencas"
    for origem, nome in ((RAIZ / "LICENSE", "Alundra-Recomp.txt"), (RAIZ / "THIRD_PARTY_NOTICES.md", "THIRD_PARTY_NOTICES.md"),
                         (MOTOR / "LICENSE", "psxrecomp.txt"), (RAIZ / "android/licencas/saiyuki-recomp.txt", "saiyuki-recomp.txt"), (MOTOR / "PERMISSIONS.md", "psxrecomp-PERMISSIONS.md"),
                         (MOTOR / "bios/OpenBIOS.LICENSE", "OpenBIOS.txt"), (RAIZ / "recomp-ui/LICENSE", "recomp-ui.txt"),
                         (a.sdl / "LICENSE.txt", "SDL3.txt")):
        licencas.mkdir(parents=True, exist_ok=True)
        shutil.copy2(origem, licencas / nome)


if __name__ == "__main__":
    main()
