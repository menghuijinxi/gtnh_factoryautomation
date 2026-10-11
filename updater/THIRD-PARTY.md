# Embedded dependencies

- JSON for Modern C++ v3.11.3: https://github.com/nlohmann/json/tree/v3.11.3 — MIT (`vendor/nlohmann/LICENSE.MIT`). Single header SHA-256: `9bea4c8066ef4a1c206b2be5a36302f8926f7fdc6087af5d20b417d0cf103ea6`.
- miniz 3.0.2: https://github.com/richgel999/miniz/tree/3.0.2 — MIT (`vendor/miniz/LICENSE`). The local `miniz_export.h` defines an empty export macro for static compilation.

Sources are embedded for offline builds. All C/C++ targets use MSVC's static runtime (`/MT` in Release). Win32, WinHTTP and CNG are Windows system components. No third-party DLLs are distributed.
