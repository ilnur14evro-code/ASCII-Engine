# Development rules

- Preserve the existing Android Java, LuaJ, C++20, CMake, and OpenGL ES stack unless evidence requires a change.
- Keep game projects isolated under app-private storage; never expose shell access to scripts.
- Label work honestly with NOT_STARTED, IN_PROGRESS, IMPLEMENTED, TESTED, VERIFIED_ON_DEVICE, or BLOCKED.
- Run Android builds with Gradle and the configured SDK/NDK when available. Do not claim device behavior without device evidence.
- Keep diagnostic scenes out of the player game library.
