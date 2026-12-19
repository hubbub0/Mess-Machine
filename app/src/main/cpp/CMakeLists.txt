cmake_minimum_required(VERSION 3.18)
project(mmaudio C)
add_library(mmaudio SHARED mmaudio.c)
target_compile_options(mmaudio PRIVATE -O2 -Wall)
# MM-P119: Android 10 calls (the live mic's preset) are looked up when the phone has them, so Android 8 still loads
target_compile_definitions(mmaudio PRIVATE __ANDROID_UNAVAILABLE_SYMBOLS_ARE_WEAK__)
target_link_libraries(mmaudio aaudio log)
