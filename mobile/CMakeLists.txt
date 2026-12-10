cmake_minimum_required(VERSION 3.22.1)
project(vortexnode)

add_library(libnode SHARED IMPORTED)
set_target_properties(libnode
        PROPERTIES IMPORTED_LOCATION
        ${CMAKE_SOURCE_DIR}/src/main/jniLibs/${ANDROID_ABI}/libnode.so)

find_library(log-lib log)

add_library(vortexnode SHARED native-lib.cpp)

target_include_directories(vortexnode PRIVATE ${CMAKE_SOURCE_DIR}/src/main/cpp/node-headers)

target_link_libraries(vortexnode libnode ${log-lib})
