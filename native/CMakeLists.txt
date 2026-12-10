# Two shared libraries from sources vendored at pinned commits (see THIRD_PARTY);
# nothing is fetched at build time, keeping the F-Droid build reproducible.
# The same lists build the desktop JVM libraries (:shared:buildNatives) with
# Clang on Linux and clang-cl on Windows.
cmake_minimum_required(VERSION 3.22.1)
project(xnotests C CXX)

# No build-id note: it hashes the pre-strip output (build paths included), so it
# varies across build hosts and breaks F-Droid's reproducible-build verification.
# max-page-size=16384 keeps the libs loadable on 16 KB page-size devices.
if(ANDROID)
  set(XNOTES_LINK_OPTIONS -Wl,--gc-sections -Wl,--build-id=none -Wl,-z,max-page-size=16384)
  set(XNOTES_SIZE_OPTIONS -Os -fvisibility=hidden -ffunction-sections -fdata-sections)
  set(XNOTES_JNI_LIBRARIES jnigraphics log)
else()
  # Headers only: the JVM that loads the libraries provides the JNI functions.
  find_package(JNI REQUIRED COMPONENTS JVM)
  include_directories(${JNI_INCLUDE_DIRS})
  if(MSVC)
    # Static C runtime: the DLLs then need no VC++ redistributable next to the JVM.
    set(CMAKE_MSVC_RUNTIME_LIBRARY MultiThreaded)
    set(XNOTES_LINK_OPTIONS /OPT:REF /OPT:ICF)
    set(XNOTES_SIZE_OPTIONS /O1 /Gy /Gw)
  else()
    # libstdc++ inside: the libraries then run on distributions older than the build host.
    set(XNOTES_LINK_OPTIONS -Wl,--gc-sections -Wl,--build-id=none -s -static-libstdc++ -static-libgcc)
    set(XNOTES_SIZE_OPTIONS -Os -fvisibility=hidden -ffunction-sections -fdata-sections)
  endif()
endif()

set(GRAMMAR_SOURCES
    grammars/asm/parser.c
    grammars/bash/parser.c
    grammars/bash/scanner.c
    grammars/c/parser.c
    grammars/cpp/parser.c
    grammars/cpp/scanner.c
    grammars/css/parser.c
    grammars/css/scanner.c
    grammars/diff/parser.c
    grammars/dockerfile/parser.c
    grammars/dockerfile/scanner.c
    grammars/go/parser.c
    grammars/html/parser.c
    grammars/html/scanner.c
    grammars/java/parser.c
    grammars/javascript/parser.c
    grammars/javascript/scanner.c
    grammars/json/parser.c
    grammars/kotlin/parser.c
    grammars/kotlin/scanner.c
    grammars/lua/parser.c
    grammars/lua/scanner.c
    grammars/php/parser.c
    grammars/php/scanner.c
    grammars/python/parser.c
    grammars/python/scanner.c
    grammars/rust/parser.c
    grammars/rust/scanner.c
    grammars/toml/parser.c
    grammars/toml/scanner.c
    grammars/typescript/parser.c
    grammars/typescript/scanner.c
    grammars/xml/parser.c
    grammars/xml/scanner.c
    grammars/yaml/parser.c
    grammars/yaml/scanner.c
)

# libxnotests: the tree-sitter runtime, the bundled grammars and a thin JNI bridge.
add_library(xnotests SHARED
    tree-sitter/lib/src/lib.c
    ${GRAMMAR_SOURCES}
    ts_jni.c
    $<$<BOOL:${WIN32}>:ts_regex_win.cpp>
)
set_target_properties(xnotests PROPERTIES C_STANDARD 11)
# Applied to every build type (AGP release uses RelWithDebInfo, not Release).
target_compile_options(xnotests PRIVATE ${XNOTES_SIZE_OPTIONS})

target_include_directories(xnotests PRIVATE
    tree-sitter/lib/include
    tree-sitter/lib/src
)

# Each grammar carries its own tree_sitter/parser.h; scope it to that grammar's
# sources so the copies never collide.
foreach(src ${GRAMMAR_SOURCES})
    get_filename_component(dir ${src} DIRECTORY)
    set_source_files_properties(${src} PROPERTIES
        INCLUDE_DIRECTORIES "${CMAKE_CURRENT_SOURCE_DIR}/${dir}")
endforeach()

target_link_options(xnotests PRIVATE ${XNOTES_LINK_OPTIONS})

# libxnotespdf: PDFium and its JNI bridge. pdfium.cmake (tools/pdfium-sync.sh)
# gives each PDFium library upstream's own flags, so none set here leak in.
set(PDFIUM_DIR ${CMAKE_CURRENT_SOURCE_DIR}/pdfium)
if(ANDROID)
  include(pdfium.cmake)
else()
  include(pdfium-desktop.cmake)
endif()

add_library(xnotespdf SHARED pdf_jni.cpp)
target_include_directories(xnotespdf PRIVATE ${PDFIUM_DIR})
target_compile_definitions(xnotespdf PRIVATE XNOTES_PDFIUM_REVISION="${PDFIUM_REVISION}")
if(MSVC)
  target_compile_options(xnotespdf PRIVATE /std:c++20 /GR- ${XNOTES_SIZE_OPTIONS}
      "/clang:-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}/=")
  target_compile_definitions(xnotespdf PRIVATE NOMINMAX _HAS_EXCEPTIONS=0)
  target_link_libraries(xnotespdf PRIVATE ${PDFIUM_LIBRARIES} ${PDFIUM_SYSTEM_LIBRARIES})
  # JNIEXPORT marks the only exports.
  # shortcut: refs from dead code the vendored lists pruned (ELF gc-sections drops them, lld-link does not); add the libs if a warning ever names a live path.
  target_link_options(xnotespdf PRIVATE ${XNOTES_LINK_OPTIONS} /FORCE:UNRESOLVED)
else()
  target_compile_options(xnotespdf PRIVATE -std=c++20 -fno-exceptions -fno-rtti
      ${XNOTES_SIZE_OPTIONS} "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}/=")
  target_link_libraries(xnotespdf PRIVATE ${PDFIUM_LIBRARIES} ${XNOTES_JNI_LIBRARIES})
  # Only the JNI entry points are exported; FreeType would export its whole API.
  set(XNOTESPDF_EXPORTS ${CMAKE_CURRENT_SOURCE_DIR}/pdf_jni.map)
  target_link_options(xnotespdf PRIVATE ${XNOTES_LINK_OPTIONS}
      "-Wl,--version-script=${XNOTESPDF_EXPORTS}")
  set_target_properties(xnotespdf PROPERTIES LINK_DEPENDS ${XNOTESPDF_EXPORTS})
endif()
