# Native front end for Automix: whole-track tempo/key/structure analysis and the log-mel
# spectrogram the Beat This! beat model reads. The models themselves run through ONNX Runtime
# on the Kotlin side. Ported from BitChord (see NOTICE.md in this folder).

cmake_minimum_required(VERSION 3.22.1)
project(automix_analysis LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(automix_analysis SHARED
    analyzer/audio_analysis.cpp
    analyzer/tempo_analysis.cpp
    analyzer/resampler.cpp
    analyzer/mel_spectrogram.cpp
    jni/analysis_jni.cpp
    jni/mel_jni.cpp
)

target_include_directories(automix_analysis PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

# -ffast-math is deliberately NOT enabled: the analyzer's arithmetic is tuned against exact IEEE behaviour.
target_compile_options(automix_analysis PRIVATE -O3 -fvisibility=hidden)

find_library(log-lib log)
target_link_libraries(automix_analysis ${log-lib})

# 16 KB page-size support (Android 15+ devices, Play requirement).
target_link_options(automix_analysis PRIVATE "-Wl,-z,max-page-size=16384")
