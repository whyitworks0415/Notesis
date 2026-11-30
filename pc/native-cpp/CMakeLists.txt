cmake_minimum_required(VERSION 3.16)
project(notesis_pc VERSION 0.99.38 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(notesis_core STATIC
    src/core.cpp
)
target_include_directories(notesis_core PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/include
)
if (WIN32)
    target_link_libraries(notesis_core PUBLIC ws2_32)
    target_compile_definitions(notesis_core PUBLIC NOMINMAX WIN32_LEAN_AND_MEAN)
else()
    find_package(Threads REQUIRED)
    target_link_libraries(notesis_core PUBLIC Threads::Threads)
endif()

if (WIN32)
    add_executable(notesis_pc WIN32 src/win_main.cpp)
    target_link_libraries(notesis_pc PRIVATE notesis_core comctl32 shell32)
else()
    add_executable(notesis_pc src/cli_main.cpp)
    target_link_libraries(notesis_pc PRIVATE notesis_core)
endif()

enable_testing()
add_executable(notesis_core_tests tests/core_tests.cpp)
target_link_libraries(notesis_core_tests PRIVATE notesis_core)
add_test(NAME notesis_core_tests COMMAND notesis_core_tests)
