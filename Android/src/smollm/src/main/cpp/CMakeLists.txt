cmake_minimum_required(VERSION 3.22.1)
project("smollm")

# Prefer Atomic's TurboQuant llama.cpp fork (turbo3/turbo4 KV cache + Flash Attention + KleidiAI)
# Fetched cleanly into build dir so CI builds TurboQuant without requiring gitlink edits.
set(ATOMIC_LLAMA_DIR "${CMAKE_BINARY_DIR}/atomic-llama-cpp")
if (NOT EXISTS "${ATOMIC_LLAMA_DIR}/CMakeLists.txt")
    find_package(Git QUIET)
    if (GIT_FOUND)
        message(STATUS "Fetching AtomicBot-ai/atomic-llama-cpp-turboquant-nightly (feature/turboquant-kv-cache)...")
        execute_process(
            COMMAND ${GIT_EXECUTABLE} clone --depth 1 --branch feature/turboquant-kv-cache
                    https://github.com/AtomicBot-ai/atomic-llama-cpp-turboquant-nightly.git
                    "${ATOMIC_LLAMA_DIR}"
            RESULT_VARIABLE ATOMIC_CLONE_RESULT
        )
        if (NOT ATOMIC_CLONE_RESULT EQUAL 0)
            message(WARNING "TurboQuant clone failed (${ATOMIC_CLONE_RESULT}); falling back to local llama.cpp submodule.")
            file(REMOVE_RECURSE "${ATOMIC_LLAMA_DIR}")
        endif()
    endif()
endif()

if (EXISTS "${ATOMIC_LLAMA_DIR}/CMakeLists.txt")
    set(LLAMA_DIR "${ATOMIC_LLAMA_DIR}")
    message(STATUS "Using Atomic TurboQuant llama.cpp at ${LLAMA_DIR}")
else()
    set(LLAMA_DIR_RELATIVE "../../../../llama.cpp")
    get_filename_component(LLAMA_DIR ${LLAMA_DIR_RELATIVE} ABSOLUTE)
    message(STATUS "Using fallback llama.cpp submodule at ${LLAMA_DIR}")
endif()

# Enable portable Android cross-compile flags + Arm KleidiAI + online weight repacking (skip llama-common)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
# Keep GGML_CPU_REPACK ON alongside GGML_CPU_KLEIDIAI (matches working v1.8.0-test.7; memory is bounded via n_batch=512/128, RAM-aware ctx cap, and onTrimMemory auto-unload)
set(GGML_CPU_REPACK ON CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)

# minSdk = 35 guarantees ARMv8.2-A + FP16 + DotProd on every arm64-v8a device.
# Apply to ggml-cpu/llama directly (not just smollm wrapper .so) for 1.5x-2x faster CPU decode/prefill.
if (${ANDROID_ABI} STREQUAL "arm64-v8a")
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -march=armv8.2-a+fp16+dotprod -mtune=cortex-a78 -O3")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -march=armv8.2-a+fp16+dotprod -mtune=cortex-a78 -O3")
endif()

# Auto-enable Vulkan GPU backend when both NDK glslc and vulkan.hpp are present on host
set(NDK_GLSLC "${ANDROID_NDK}/shader-tools/linux-x86_64/glslc")
if (EXISTS "${NDK_GLSLC}" AND EXISTS "/usr/include/vulkan/vulkan.hpp")
    # ggml-vulkan requires SPIRV-Headers CONFIG package; fetch header-only repo if missing on host
    set(SPIRV_CFG_DIR "")
    if (EXISTS "/usr/share/cmake/SPIRV-Headers/SPIRV-HeadersConfig.cmake")
        set(SPIRV_CFG_DIR "/usr/share/cmake/SPIRV-Headers")
        list(APPEND CMAKE_FIND_ROOT_PATH "/usr")
    else()
        find_package(Git QUIET)
        set(SPIRV_SRC_DIR "${CMAKE_BINARY_DIR}/spirv-headers")
        set(SPIRV_INST_DIR "${CMAKE_BINARY_DIR}/spirv-headers-install")
        if (GIT_FOUND AND NOT EXISTS "${SPIRV_SRC_DIR}/CMakeLists.txt")
            message(STATUS "Fetching KhronosGroup/SPIRV-Headers for GGML_VULKAN...")
            execute_process(
                COMMAND ${GIT_EXECUTABLE} clone --depth 1
                        https://github.com/KhronosGroup/SPIRV-Headers.git
                        "${SPIRV_SRC_DIR}"
                RESULT_VARIABLE SPIRV_CLONE_RES
            )
            if (NOT SPIRV_CLONE_RES EQUAL 0)
                file(REMOVE_RECURSE "${SPIRV_SRC_DIR}")
            endif()
        endif()
        if (EXISTS "${SPIRV_SRC_DIR}/CMakeLists.txt" AND NOT EXISTS "${SPIRV_INST_DIR}/share/cmake/SPIRV-Headers/SPIRV-HeadersConfig.cmake")
            execute_process(
                COMMAND ${CMAKE_COMMAND} -S "${SPIRV_SRC_DIR}" -B "${CMAKE_BINARY_DIR}/spirv-headers-build"
                        -DCMAKE_INSTALL_PREFIX=${SPIRV_INST_DIR}
                        -DSPIRV_HEADERS_ENABLE_TESTS=OFF
                        -DSPIRV_HEADERS_ENABLE_INSTALL=ON
            )
            execute_process(
                COMMAND ${CMAKE_COMMAND} --install "${CMAKE_BINARY_DIR}/spirv-headers-build"
            )
        endif()
        if (EXISTS "${SPIRV_INST_DIR}/share/cmake/SPIRV-Headers/SPIRV-HeadersConfig.cmake")
            set(SPIRV_CFG_DIR "${SPIRV_INST_DIR}/share/cmake/SPIRV-Headers")
            list(APPEND CMAKE_FIND_ROOT_PATH "${SPIRV_INST_DIR}")
        endif()
    endif()

    if (NOT "${SPIRV_CFG_DIR}" STREQUAL "")
        message(STATUS "Enabling GGML_VULKAN with glslc=${NDK_GLSLC} and SPIRV-Headers=${SPIRV_CFG_DIR}")
        if (EXISTS "/tmp/vulkan-headers/vulkan/vulkan.hpp")
            include_directories(SYSTEM "/tmp/vulkan-headers")
        endif()
        set(SPIRV-Headers_DIR "${SPIRV_CFG_DIR}" CACHE PATH "" FORCE)
        set(Vulkan_GLSLC_EXECUTABLE "${NDK_GLSLC}" CACHE FILEPATH "" FORCE)
        set(GGML_VULKAN ON CACHE BOOL "" FORCE)
    else()
        message(WARNING "SPIRV-Headers unavailable; falling back to optimized Arm64 CPU + KleidiAI + TurboQuant backend")
        set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
    endif()
else()
    message(STATUS "Vulkan host headers not present; building optimized Arm64 CPU + TurboQuant backend")
    set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
endif()

add_subdirectory("${LLAMA_DIR}" llama.cpp)

set(GGML_DIR ${LLAMA_DIR}/ggml)

target_compile_options(
        llama
        PUBLIC
        -fvisibility=hidden -fvisibility-inlines-hidden
)
target_compile_options(
        llama
        PUBLIC
        -ffunction-sections -fdata-sections
)
target_link_options(
        llama
        PRIVATE
        -Wl,--gc-sections -flto
        -Wl,--exclude-libs,ALL
)

function(build_library target_name)
    add_library(
            ${target_name}
            SHARED
            LLMInference.cpp
            smollm.cpp
    )
    target_include_directories(
            ${target_name}
            PUBLIC
            ${GGML_DIR}/include
            ${GGML_DIR}/src
            ${GGML_DIR}/src/ggml-cpu
            ${LLAMA_DIR}/include
    )
    target_compile_options(
            ${target_name}
            PUBLIC
            -fvisibility=hidden -fvisibility-inlines-hidden
    )
    target_compile_options(
            ${target_name}
            PUBLIC
            -ffunction-sections -fdata-sections
    )
    target_link_libraries(
            ${target_name}
            android log llama
    )
    target_link_options(
            ${target_name}
            PRIVATE
            -Wl,--gc-sections -flto
            -Wl,--exclude-libs,ALL
    )
endfunction()

function(build_library_arm64 target_name cpu_flags)
    build_library(${target_name})
    target_compile_options(
            ${target_name}
            PUBLIC
            -DGGML_USE_CPU -DGGML_USE_CPU_AARCH64 ${cpu_flags} -O3
    )
endfunction()

function(build_library_universal target_name)
    build_library(${target_name})
    target_compile_options(
            ${target_name}
            PUBLIC
            -DGGML_USE_CPU -O3
    )
endfunction()

build_library_universal("smollm")
if (${ANDROID_ABI} STREQUAL "arm64-v8a")
    build_library_arm64("smollm_v8" "-march=armv8-a")
    build_library_arm64("smollm_v8_2_fp16" "-march=armv8.2-a+fp16")
    build_library_arm64("smollm_v8_2_fp16_dotprod" "-march=armv8.2-a+fp16+dotprod")
    build_library_arm64("smollm_v8_4_fp16_dotprod" "-march=armv8.4-a+fp16+dotprod")
    build_library_arm64("smollm_v8_4_fp16_dotprod_sve" "-march=armv8.4-a+fp16+dotprod+sve")
    build_library_arm64("smollm_v8_4_fp16_dotprod_i8mm" "-march=armv8.4-a+fp16+dotprod+i8mm")
    build_library_arm64("smollm_v8_4_fp16_dotprod_i8mm_sve" "-march=armv8.4-a+fp16+dotprod+i8mm+sve")
endif()

# GGUFReader library
set(TARGET_NAME_GGUF_READER ggufreader)
add_library(${TARGET_NAME_GGUF_READER} SHARED GGUFReader.cpp)
target_include_directories(
        ${TARGET_NAME_GGUF_READER}
        PUBLIC
        ${GGML_DIR}/include
)
target_compile_options(
        ${TARGET_NAME_GGUF_READER}
        PUBLIC
        -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections
)
target_link_libraries(
        ${TARGET_NAME_GGUF_READER}
        ggml
)
target_link_options(
        ${TARGET_NAME_GGUF_READER}
        PRIVATE
        -Wl,--gc-sections -flto
        -Wl,--exclude-libs,ALL
)
