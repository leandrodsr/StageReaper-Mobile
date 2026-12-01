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
)

target_link_libraries(
        stagereaper_audio
        oboe::oboe
        log
        android
)
