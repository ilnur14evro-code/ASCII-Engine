# Game API (current prototype)

The current Lua runtime exposes `frame(t, dt)`, `sphere(x, y, z, radius)`, `label(column, row, text)`, `camera()`, and `screen()`. This surface is provisional and not yet a stable compatibility contract. Lua standard libraries are restricted; resource and storage APIs are not implemented. Scripts execute under an instruction budget, but interruption and memory behavior require runtime tests.
