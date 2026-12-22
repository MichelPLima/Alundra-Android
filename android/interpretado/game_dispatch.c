/* Tabela vazia de rotinas do jogo, escrita a mao: o APK publico nao leva codigo derivado do disco.
 *
 * Faz o papel do SLUS_005.53_dispatch.c que o emissor do psxrecomp gera (android/tools/gerar.py). Nenhum endereco tem
 * rotina compilada, entao o motor roda tudo no interpretador, direto do disco que cada pessoa importou. */
#include "psx_runtime.h"
#include "psx_static_calls.h"

/* Onde o executavel do disco e carregado: [recompiler] em game.toml. */
int psx_game_address_in_text(uint32_t addr) {
    const uint32_t phys = addr & 0x1FFFFFFFu;
    return phys >= 0x00010000u && phys < 0x0001A800u;
}

int psx_game_text_native_ok(uint32_t addr) { (void)addr; return 0; }

int psx_game_text_native_ok_full(uint32_t addr) { (void)addr; return 0; }

int psx_dispatch_game_compiled(CPUState* cpu, uint32_t addr) { (void)cpu; (void)addr; return 0; }

#if defined(PSX_NATIVE_TAIL_CHAINS) && PSX_NATIVE_TAIL_CHAINS
int psx_game_native_tail_enter(CPUState* cpu, uint32_t addr, PsxNativeTailBody body) {
    (void)cpu; (void)addr; (void)body;
    return 0;
}
#endif

int psx_game_is_function_entry(uint32_t addr) { (void)addr; return 0; }

/* O mesmo modo de execucao do codigo gerado, que a OpenBIOS compilada tambem usa. */
__attribute__((constructor)) static void psx_cps_mark_game_ctor(void) {
    extern int g_psx_cps_mode;
    g_psx_cps_mode = 1;
}
