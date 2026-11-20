cmake_minimum_required(VERSION 3.22.1)
project("stagereaper_audio")

find_package(oboe REQUIRED CONFIG)

add_library(
        stagereaper_audio
        SHARED
        AudioEngine.h
        AudioEngine.cpp
        jni_bridge.cpp
)

target_link_libraries(
        stagereaper_audio
        oboe::oboe
        log
        android
)

