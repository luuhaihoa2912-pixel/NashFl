cmake_minimum_required(VERSION 3.22.1)

project("nashflag_engine" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    nashflag_engine
    SHARED
    nashflag_engine.cpp
)

find_library(
    log-lib
    log
)

target_link_libraries(
    nashflag_engine
    ${log-lib}
)
