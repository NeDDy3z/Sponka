# PDFium for the desktop JVM builds (Linux, Windows; macOS still to come).
#
# pdfium.cmake is generated for Android only, so this includes its lists for the
# Android ABI with the same CPU and swaps the platform parts that GN would pick
# for the desktop OS: the font/system backend in core/fxge, file access in
# core/fxcrt, zlib's CPU feature probe and the toolchain flags. The extra sources
# are vendored by tools/pdfium-sync.sh along with the rest.

# GN writes clang flags, and upstream builds with nothing else.
if(NOT CMAKE_CXX_COMPILER_ID MATCHES "Clang")
  message(FATAL_ERROR "PDFium builds with Clang (clang-cl on Windows), not ${CMAKE_CXX_COMPILER_ID}")
endif()

string(TOLOWER "${CMAKE_SYSTEM_PROCESSOR}" _pdfium_cpu)
if(_pdfium_cpu MATCHES "^(x86_64|amd64|x64)$")
  set(ANDROID_ABI x86_64)
elseif(_pdfium_cpu MATCHES "^(aarch64|arm64)$")
  set(ANDROID_ABI arm64-v8a)
else()
  message(FATAL_ERROR "No PDFium lists for ${CMAKE_SYSTEM_PROCESSOR}")
endif()
# pdfium.cmake maps the NDK path out of the binary; point it at the tree itself.
set(ANDROID_NDK "${PDFIUM_DIR}")
include(${CMAKE_CURRENT_LIST_DIR}/pdfium.cmake)
unset(ANDROID_ABI)
unset(ANDROID_NDK)

# zlib reads the CPU features itself on desktop (getauxval, IsProcessorFeaturePresent).
list(REMOVE_ITEM PDFIUM_LIBRARIES pdfium_third_party_cpu_features_cpuinfo pdfium_third_party_cpu_features_ndk_compat)

# Replaces the sources of pdfium_<target>: REMOVE and ADD take PDFium-relative paths.
function(pdfium_swap_sources target)
  cmake_parse_arguments(A "" "" "REMOVE;ADD" ${ARGN})
  get_target_property(srcs pdfium_${target} SOURCES)
  list(TRANSFORM A_REMOVE PREPEND "${PDFIUM_DIR}/")
  list(TRANSFORM A_ADD PREPEND "${PDFIUM_DIR}/")
  list(REMOVE_ITEM srcs ${A_REMOVE})
  set_property(TARGET pdfium_${target} PROPERTY SOURCES ${srcs} ${A_ADD})
endfunction()

if(CMAKE_SYSTEM_NAME STREQUAL "Linux")
  set(_pdfium_zlib_os ARMV8_OS_LINUX X86_NOT_WINDOWS)
  pdfium_swap_sources(core_fxge
    REMOVE core/fxge/android/cfx_androidfontinfo.cpp core/fxge/android/fx_android_impl.cpp
    ADD core/fxge/linux/fx_linux_impl.cpp)
elseif(WIN32)
  set(_pdfium_zlib_os ARMV8_OS_WINDOWS X86_WINDOWS)
  # What GN's win configs define, and the POSIX-only ones of the Android lists dropped.
  set(_pdfium_os_defines NOMINMAX UNICODE _UNICODE _CRT_SECURE_NO_WARNINGS _CRT_NONSTDC_NO_WARNINGS
    _HAS_EXCEPTIONS=0 _WIN32_WINNT=0x0A00 WINVER=0x0A00)
  set(_pdfium_drop_defines _GNU_SOURCE HAVE_SYS_UIO_H _FORTIFY_SOURCE=2)
  pdfium_swap_sources(core_fxge
    REMOVE core/fxge/android/cfx_androidfontinfo.cpp core/fxge/android/fx_android_impl.cpp
    ADD core/fxge/win32/cfx_psfonttracker.cpp core/fxge/win32/cfx_psrenderer.cpp
        core/fxge/win32/cgdi_device_driver.cpp core/fxge/win32/cgdi_display_driver.cpp
        core/fxge/win32/cgdi_plus_ext.cpp core/fxge/win32/cgdi_printer_driver.cpp
        core/fxge/win32/cps_printer_driver.cpp core/fxge/win32/cpsoutput.cpp
        core/fxge/win32/ctext_only_printer_driver.cpp core/fxge/win32/cwin32_platform.cpp)
  pdfium_swap_sources(core_fxcrt
    REMOVE core/fxcrt/cfx_fileaccess_posix.cpp core/fxcrt/fx_folder_posix.cpp
    ADD core/fxcrt/cfx_fileaccess_windows.cpp core/fxcrt/fx_folder_windows.cpp
        core/fxcrt/code_point_view.cpp core/fxcrt/win/win_util.cc)
  pdfium_swap_sources(core_fpdfapi_render ADD core/fpdfapi/render/cpdf_scaledrenderbuffer.cpp)
  set(PDFIUM_SYSTEM_LIBRARIES advapi32 gdi32 user32)
else()
  # macOS: vendor core/fxge/apple (see GN's is_mac branch in core/fxge/BUILD.gn), add it
  # here with ARMV8_OS_MACOS, and link CoreGraphics, AppKit and CoreFoundation.
  message(FATAL_ERROR "PDFium has no desktop lists for ${CMAKE_SYSTEM_NAME} yet")
endif()

list(GET _pdfium_zlib_os 0 _pdfium_zlib_arm)
list(GET _pdfium_zlib_os 1 _pdfium_zlib_x86)
foreach(lib ${PDFIUM_LIBRARIES})
  get_target_property(defines ${lib} COMPILE_DEFINITIONS)
  list(REMOVE_ITEM defines ANDROID __ANDROID_UNAVAILABLE_SYMBOLS_ARE_WEAK__ ${_pdfium_drop_defines})
  list(TRANSFORM defines REPLACE "^ARMV8_OS_ANDROID$" "${_pdfium_zlib_arm}")
  list(TRANSFORM defines REPLACE "^X86_NOT_WINDOWS$" "${_pdfium_zlib_x86}")
  set_property(TARGET ${lib} PROPERTY COMPILE_DEFINITIONS ${defines} ${_pdfium_os_defines})
  if(MSVC)
    get_target_property(options ${lib} COMPILE_OPTIONS)
    # clang-cl: hand GN's clang flags straight to the clang driver.
    string(REGEX REPLACE "(^|;|>:)-" "\\1/clang:-" options "${options}")
    list(APPEND options /utf-8)
    set_property(TARGET ${lib} PROPERTY COMPILE_OPTIONS ${options})
  endif()
endforeach()
