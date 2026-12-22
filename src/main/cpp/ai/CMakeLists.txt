set(upstream "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/llama.cpp")
if(NOT EXISTS "${upstream}/CMakeLists.txt")
    message(FATAL_ERROR "Run git submodule update --init third_party/llama.cpp")
endif()
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
foreach(flag GGML_RPC GGML_NATIVE GGML_OPENMP GGML_LLAMAFILE GGML_BACKEND_DL
        GGML_CPU_ALL_VARIANTS GGML_VULKAN LLAMA_OPENSSL LLAMA_CURL
        LLAMA_BUILD_COMMON LLAMA_BUILD_TESTS LLAMA_BUILD_TOOLS LLAMA_BUILD_APP
        LLAMA_BUILD_EXAMPLES LLAMA_BUILD_SERVER LLAMA_BUILD_UI LLAMA_BUILD_MTMD
        GGML_BUILD_TESTS GGML_BUILD_EXAMPLES)
    set(${flag} OFF CACHE BOOL "" FORCE)
endforeach()
set(GGML_CPU ON CACHE BOOL "" FORCE)
set(GGML_CPU_REPACK ON CACHE BOOL "" FORCE)
add_subdirectory("${upstream}" llama-build)
if(NOT TARGET llama OR TARGET llama-server OR TARGET llama-cli OR TARGET ggml-rpc)
    message(FATAL_ERROR "Unexpected llama target configuration")
endif()

add_library(ascii_ai SHARED bridge.cpp)
target_compile_features(ascii_ai PRIVATE cxx_std_20)
target_link_libraries(ascii_ai PRIVATE llama ggml ggml-base)
