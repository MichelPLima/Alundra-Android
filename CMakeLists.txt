cmake_minimum_required(VERSION 3.20)
project(PSXTitle C CXX)

# Tudo o que e do jogo vem de title.toml, game.toml e mods/; o resto e o motor.
set(PSXRECOMP_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/psxrecomp" CACHE PATH "Shared engine")
include("${PSXRECOMP_ROOT}/cmake/PsxTitle.cmake")
psxrecomp_add_title()
if(TARGET psx-runtime AND COMMAND recomp_target_launcher_language)
    recomp_target_launcher_language(psx-runtime "pt-BR")
endif()
