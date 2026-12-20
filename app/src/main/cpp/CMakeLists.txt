cmake_minimum_required(VERSION 3.22.1)
project(termos_pty C)

add_library(termos_pty SHARED termos_pty.c)
target_link_libraries(termos_pty log)
target_compile_options(termos_pty PRIVATE -fvisibility=hidden)
