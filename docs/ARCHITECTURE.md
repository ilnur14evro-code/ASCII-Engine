# Architecture

Current code is an Android Java app (`Main`, `Landscape`) with LuaJ for scripts and a C++20/CMake native landscape renderer. `Main.Stage` currently draws its ray scene through Android Canvas; it is not a GPU ASCII pipeline. Projects are currently Lua files in app-private storage. Keep platform UI, game runtime, graphics, and persistence boundaries explicit as these evolve. Avoid placeholder subsystem shells.
