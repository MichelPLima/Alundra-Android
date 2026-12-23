# Alundra para Android

Port do [Alundra-Recomp](https://github.com/Benexdrake/Alundra-Recomp) para Android (arm64, Android 10+). Roda o
**Alundra – Definitive Edition 4.1**, da Epix Digital Studio, em inglês (USA) ou português (PT-BR), e também o
**Alundra (USA) (Rev 1)** original. O app não leva disco, dado do jogo nem código
derivado dele: cada pessoa usa o próprio disco.

| Build | Como roda o jogo | Para quem |
|---|---|---|
| `release` | Interpreta o disco importado no app | Todo mundo: é o APK dos releases |
| `debug` | Código nativo gerado do seu disco, mais leve | Só para quem compilou |

## Usar

1. **Importar jogo**: escolha o `.bin` (ou `.zip`) do seu *Alundra (USA) (Rev 1)*.
2. **Importar jogo** de novo: escolha o `.xdelta` da Definitive Edition 4.1, USA ou PT-BR, extraído do `.rar` do
   [GitHub do projeto](https://github.com/Pixelplix93/Alundra-Definitive-Edition). O app monta e confere o disco.
3. **Jogar**.

Quem já tem o `.bin` da 4.1 pronto importa só ele. Para jogar o disco original, pule o passo 2.

O app guarda um disco por vez: importar outra edição troca a cópia dele, sem mexer no arquivo original. Cada edição tem os
seus saves (`saves/` para a PT-BR, `saves/de-usa/` para a 4.1 em inglês e `saves/usa/` para o disco original), que continuam lá
depois da troca. Para mudar de edição com o `.xdelta`, importe antes o disco USA. As outras línguas da Definitive Edition e o
disco europeu ainda não são aceitos.

- Menu do motor (vídeo, som, mods e trapaças): botão **Voltar**, **Select+L3** no controle ou **☰** na tela. Segurar
  Voltar ou ☰ pergunta se quer sair.
- Os controles de toque somem quando um controle físico é usado e voltam ao tocar na tela.
- As trapaças começam desligadas a cada vez que o jogo é aberto pelo app.
- Cartões de memória e opções: `Android/data/io.github.michelplima.alundra/files/`. **Desinstalar o app apaga essa pasta.**

## Atualização pelo app

Ao abrir, o launcher pergunta ao GitHub (`releases/latest`) se há versão nova e avisa. O download só começa quando a
pessoa escolhe **Atualizar agora**. O app confere o SHA-256 publicado pelo GitHub e entrega o APK ao instalador do Android,
que na primeira vez pede permissão para instalar por este app. Os saves ficam no lugar. Código: `Atualizacao.kt`.

Para publicar uma versão: suba `versionCode` e `versionName` em `app/build.gradle.kts` e crie um release normal (nem rascunho
nem pré-release), com a tag `v<versão>` e um único `.apk`. Para testar a busca, compile com uma versão menor:
`./gradlew assembleRelease -PversaoTeste=0.0.1`.

Atualizar pelo app troca um build `debug` pelo público, que roda interpretado.

## De onde vem cada parte

| Parte | Origem |
|---|---|
| Tela larga, HUD nos cantos, bordas de mapa, trapaças | `../mods/`, do Alundra-Recomp (MIT) |
| Motor, com fibras ARM64, OpenGL ES 3.2 e relançamento | [psxrecomp](https://github.com/RetroPortingToolKit/psxrecomp) (PolyForm Noncommercial) + `../patches/psxrecomp.patch`, a partir do [Saiyuki Remaster](https://github.com/LUUKASR1/saiyuki-journey-west-recomp) |
| Menu dentro do jogo | recomp-ui (MIT) + `../patches/recomp-ui.patch` |
| BIOS | OpenBIOS (MIT). Nenhuma BIOS da Sony é usada |
| Launcher, importação do disco e controles de toque | `app/`, daqui |

## Como o disco funciona

`SLUS_005.53` é só o menu da Definitive Edition. Ele carrega um programa por vez em `0x80020000`: `EASY_BRA`/`HARD_BRA`
(abertura e título), que carregam `EASY_CD`/`HARD_CD` (o jogo), `INTRO`, `END` e `CLOSING`.

O menu é o executável principal (`game.toml`); os outros são pré-compilados por `aot/overlays.json`. Fácil e Difícil
diferem em duas palavras de dados, então um só código serve aos dois. O que não estiver compilado roda no interpretador.

A 4.1 em inglês tem o mesmo menu e o mesmo jogo da PT-BR, byte a byte; mudam a abertura (`EASY_005.53`/`HARD_005.53`), os
dados de `CLOSING` e os textos. Por isso a configuração dela, `game-de-usa.toml`, é o `game.toml` com outra pasta de saves,
gravada por `tools/nativo.py`.

No disco USA original (`game-usa.toml`), `SLUS_005.53` já é a abertura, em `0x80020000`, e carrega o jogo de `ALUN_CD.EXE`. Esse
programa é o `EASY_CD` com duas palavras diferentes em 176.128, então os mods e o código nativo do build `debug` servem para
ele. A abertura não é compilada: roda no interpretador, e por isso o arquivo define `overlay_region_floor`.

## Compilar

Precisa de: Android SDK 36, NDK 28.2.13676358, CMake 3.31.6 (SDK Manager), JDK 17+, Python 3.11+ e o disco da 4.1 PT-BR
em `disc/alundra-de41-ptbr.bin` e `.cue`, com o `SLUS_005.53` extraído ao lado (tamanhos e hashes em `game.toml`).

1. Submódulos: `git submodule update --init --recursive`, depois os dois patches de `patches/`.
2. Emissores do motor (programas do PC), em `build/emissores`: CMake de `psxrecomp/recompiler`, alvos `psxrecomp-game` e
   `psxrecomp-bios`. No Windows, compile com o `clang-cl` do NDK e `/DFMT_CONSTEVAL=`: o MSVC 14.44 não aceita o código.
3. Código do jogo, cerca de um minuto: `python android/tools/gerar.py`
4. APK, nesta pasta: `./gradlew installDebug`

**Não distribua o APK de debug**: ele contém código derivado do disco. O motor também proíbe uso comercial.

### APK público

`./gradlew assembleRelease`, depois dos passos 1 a 3 (o 3 também gera o código da OpenBIOS, que os dois builds usam). O build
`release` compila uma cópia do projeto sem o código do jogo (`tools/nativo.py --publico`), com a tabela vazia de
`interpretado/game_dispatch.c`, e para com erro se sobrar alguma rotina do jogo na biblioteca.

Os dois builds usam a chave de debug deste PC (`~/.android/debug.keystore`). **Guarde uma cópia dela:** com outra chave, o
Android não atualiza o app já instalado, e desinstalar apaga os saves.

### Desempenho do interpretador

O patch do motor traz um caminho rápido para as instruções comuns, em `dirty_ram_interp.c`. Para conferir se ele dá o mesmo
resultado do caminho completo, compile esse arquivo com `-DPSX_INTERP_FAST_CHECK`: cada instrução roda pelos dois, e as
diferenças saem no `alundra.log`.

Medido no Odin 2 com o build `release`, disco 4.1 PT-BR, em rodadas seguidas (trabalho: ms por segundo, com
`PSX_RUNTIME_PERF_DIAG=1` em `env.txt`):

| Cena | 0.3.1 | 0.3.2 |
|---|---|---|
| Abertura no navio | 54 fps; trabalho 957; 12 falhas de som em 21 s | 60 fps; trabalho 544; nenhuma falha em 3 rodadas |
| Menu de itens | 47 fps; trabalho 960; 12 falhas em 12 s | 60 fps; trabalho 570; nenhuma falha em 2 rodadas |

Compare só rodadas feitas em seguida: horas antes, no mesmo aparelho, a 0.3.1 fez 59 fps no navio e 55 no menu.

A diferença é `PSX_DISPLAY_RING=0`, em `GameActivity.kt`. O motor guardava cada quadro mostrado, para depuração: esperava a
placa de vídeo a cada quadro e gastava 64 MB. `PSX_DISPLAY_RING=1` em `env.txt` liga de novo.

Quando o jogo se atrasa mais de um quadro, o motor deixa de apresentar um (no máximo um em três), mas só se apresentar estiver
custando mais de 1/8 do quadro. Se é o próprio jogo que não cabe no quadro, pular derruba a imagem sem acabar com as falhas: foi
o que aconteceu no menu de itens antes da 0.3.2. `PSX_LATE_PRESENT_SKIP=0` em `env.txt` desliga o pulo.

`PSX_FORCE_INTERP=1`, que ajudou no Arc the Lad, não muda nada aqui: o jogo roda fora da faixa do executável principal e já vai
direto para o interpretador.

O teste do aplicador de patch usa os arquivos reais, se `ALUNDRA_ORIGINAL` e `ALUNDRA_PATCH` apontarem para eles:
`./gradlew testDebugUnitTest`.
