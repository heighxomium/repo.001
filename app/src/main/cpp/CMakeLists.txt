# Native integrity sentinel (libsentinel.so) — see support/docs/main/hardening.md §5.
#
# Intentionally tiny and dependency-free: one source file, libc only, so the
# build has nothing to fetch and the library has nothing to narrate. The define
# values come from app/build.gradle.kts (and there from the EXPECTED_CERT_SHA256
# environment variable); nothing here is secret — the pin is a public
# certificate fingerprint that ships inside every APK anyway. Its value as a
# check comes from where it is verified (native, at load time), not from being
# hidden.
cmake_minimum_required(VERSION 3.22.1)
project(mlbb_sentinel LANGUAGES CXX)

add_library(sentinel SHARED sentinel.cpp)

set_target_properties(sentinel PROPERTIES
  CXX_STANDARD 17
  CXX_STANDARD_REQUIRED ON
)

target_compile_definitions(sentinel PRIVATE
  SENTINEL_PIN_HEX="${SENTINEL_PIN_HEX}"
  SENTINEL_TEST_KEY_HEX="${SENTINEL_TEST_KEY_HEX}"
  SENTINEL_APP_PACKAGE="${SENTINEL_APP_PACKAGE}"
  SENTINEL_SALT=${SENTINEL_SALT}u
  SENTINEL_HAS_PIN=${SENTINEL_HAS_PIN}
)

# -fvisibility=hidden: JNI_OnLoad exports itself via JNIEXPORT, nothing else
# leaks. 16 KB max page size keeps the library loadable on Android 15+ devices
# with 16 KB-page kernels (same requirement RootBeer 0.1.2 satisfies).
target_compile_options(sentinel PRIVATE
  -fvisibility=hidden -fstack-protector-strong -O2 -Wall -Wextra
)
target_link_options(sentinel PRIVATE
  -Wl,-z,max-page-size=16384 -Wl,-z,relro -Wl,-z,now
)
