# Third-party notices

## Included with the source

- [gcn-recomp](https://github.com/ethannicholas/gcn-recomp) by Ethan Nicholas, 2026. Based on revision 9e93f1bb7cc4a370af53c895e971fdcab55ed3fc. See the [MIT license](tools/gcn-recomp/LICENSE). This tree includes local changes to the runtime, including warm starts, memory card handling, rendering, input and mod support.
- [glad](https://github.com/Dav1dde/glad) generated OpenGL and OpenGL ES loaders in the runtime. The generated sources carry the expression **(WTFPL OR CC0-1.0) AND Apache-2.0**. See [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/legalcode) and the [Apache License 2.0](tools/gcn-recomp/LICENSE-APACHE).
- Khronos platform headers. Copyright 2008–2018 The Khronos Group Inc. See the permission notices in the [OpenGL](tools/gcn-recomp/runtime/gx/glad/include/KHR/khrplatform.h) and [OpenGL ES](tools/gcn-recomp/runtime/gx/glad_es/include/KHR/khrplatform.h) headers.

## Bundled with the Windows installer

The [installer notices](extra-large-recomp/packaging/windows/NOTICES.txt) list the sources and license locations for CPython, PyQt6, Qt, the Visual C++ runtime, LLVM-MinGW, CMake, Ninja, SDL2, 7-Zip and decomp-toolkit. The packaging scripts specify the dependency versions and file hashes.

## Desktop builds from source

The desktop launcher uses [Python](https://www.python.org/), [PyQt6](https://www.riverbankcomputing.com/software/pyqt/) and Qt. Desktop builds use [SDL2](https://github.com/libsdl-org/SDL) and platform graphics libraries. The optional compressed image importer uses [decomp-toolkit](https://github.com/encounter/decomp-toolkit). These dependencies retain their respective licenses.
