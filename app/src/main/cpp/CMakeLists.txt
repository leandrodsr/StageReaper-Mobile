cmake_minimum_required(VERSION 3.22.1)
project("stagereaper_audio")

# SmartBeatFlywheel.hpp usa std::clamp (C++17); NDKs antigos assumem C++14 por padrao.
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(
        stagereaper_audio
        SHARED
        AudioEngine.cpp
        jni_bridge.cpp
        StudioSynth.cpp
        StudioTranscribe.cpp
        jni_studio_transcribe.cpp
)

# v7.0 Estúdio: TinySoundFont (MIT), Signalsmith Stretch + Linear (MIT) — headers de terceiros como SYSTEM
# (avisos de código de terceiros não poluem o build do app)
target_include_directories(stagereaper_audio SYSTEM PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/third_party)

# v7.0 (7.5): avisos ligados e tratados como erro nas fontes do app (terceiros entram como SYSTEM e ficam de fora)
target_compile_options(stagereaper_audio PRIVATE -Wall -Wextra -Werror)

# v7.8b-4: páginas de 16 KB (exigência do Google Play). O NDK r26 ainda alinha em 4 KB; a partir do r28 isto é o padrão.
target_link_options(stagereaper_audio PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,-z,common-page-size=16384")

target_link_libraries(
        stagereaper_audio
        oboe::oboe
        log
        android
)
