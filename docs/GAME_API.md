# Lua API

Scripts run in LuaJ with project-local `require`. System shell, Java interop and direct filesystem access are unavailable. Coordinates in the ASCII grid start at zero. World angles are radians, while camera FOV is in degrees.

## Lifecycle

Define `init()`, `update(dt)`, `fixedUpdate(dt)`, `draw()`, `touchDown(id,u,v)`, `touchMove(id,u,v)`, `touchUp(id,u,v)`, `keyDown(code)`, `keyUp(code)`, `onSave()`, `onLoad(data)` and `shutdown()` as needed. Touch coordinates are normalized to the view. Fixed updates run at 60 Hz. Return a string from `onSave` to persist it.

## Terminal

`engine.size()` returns columns and rows. `ascii.put(x,y,char[,paletteIndex])` and `ascii.text(x,y,text[,paletteIndex])` draw over the scene. `ascii.line(x1,y1,x2,y2,char)`, `ascii.rect(x,y,w,h,char)`, `ascii.fill(x,y,w,h,char)`, `ascii.blit(x,y,rows)` and `ascii.clear()` operate on the explicit overlay. `ascii.get(x,y)` may return the previous GPU capture for scene cells. `ascii.setPalette({0xffffff,0x33cc88})` sets 1-based RGB colors. `ascii.setGradient(chars)` sets the scene ramp from dark to bright. `ascii.exportTxt(name)` queues a capture into the app's exports directory.

`graphics.paletteMode(mode)` accepts 0 monochrome, 1 sixteen colors, 2 256 colors, 3 truecolor and 4 grayscale. `graphics.colorMode(bool)` enables scene color.

## Math and geometry

Vectors are tables with numeric components or x/y/z/w fields. `vec3.new(x,y,z)`, `vec3.dot(a,b)`, `vec3.cross(a,b)`, `vec3.normalize(a)`, `vec3.add(a,b)`, `vec3.scale(a,s)`, `vec3.length(a)`, `vec3.distance(a,b)` also have corresponding 2D and 4D variants except cross. Matrices are 16-element column-major tables. `mat4.inverse(m)`, `mat4.multiply(a,b)`, `mat4.transform(position,quaternion,scale)` use column vectors. Quaternions are x/y/z/w. Use `quat.axisAngle(axis,radians)`, `quat.multiply(a,b)`, `quat.slerp(a,b,t)`.

`mathx` includes clamp, lerp, inverseLerp, remap, smoothstep, smootherstep, wrapAngle, lerpAngle, safeDivide, approxEqual and isFinite. `random.seed(name,seed)` creates an independent stream for `random.uniform(name)` and `random.normal(name)`.

`geometry.rayPlane(origin,direction,normal,offset)`, `raySphere(origin,direction,center,radius)`, `rayAabb(origin,direction,min,max)` and `rayTriangle(origin,direction,a,b,c)` return a distance or nil. `geometry.closestSegment(point,a,b)` returns a vector.

## World and physics

`camera.set(x,y,z,yaw,pitch)`, `camera.fov(degrees)` and `camera.screenPointToRay(u,v)` are available. The ray returns origin xyz followed by normalized direction xyz. `entity.sphere(x,y,z,r)` returns an ID. `physics.addForce(id,x,y,z)` applies force for the next fixed step. `physics.addImpulse(id,x,y,z)` applies an immediate impulse. `physics.raycastAll(x,y,z,dx,dy,dz,maxDistance)` returns a distance-sorted array of tables with id and distance. `physics.overlapSphere(x,y,z,r)` returns IDs.

`noise.value2`, `perlin2`, `simplex2` take x, y and optional seed. The 3D variants and `worley` take x, y, z and optional seed. `noise.fbm(x,y,seed,octaves)` and `noise.ridged` use up to 16 octaves. `noise.domainWarp(x,y,seed,strength)` returns two coordinates.

## Animation and diagnostics

`animation.play(id,path,loop,speed)` loads a JSON transform track. Use `animation.pause(id)`, `resume(id)`, `seek(id,seconds)`, `speed(id,value)`, `state(id)` and `stop(id)`. `debug.timings()` returns recent CPU times in milliseconds. These timings do not measure GPU execution.

## Storage

`storage.save(slot,text)` and `storage.load(slot)` use the running game's save area. `resources.read(path)` reads a project-local text file. `audio.play(path,loop)` and `audio.stop(path)` control playback.

`ascii.stability(value)` adjusts history smoothing from 0 to 1. History is reset after significant camera movement; the current implementation does not reproject moving surfaces. `entity.scale(id,value)` changes visual scale. Animation keys support optional pitch, scale and easing values linear, smooth or hermite. Physics trigger events can be read with `physics.triggers()`.

`particles.seed(seed)` sets the particle random seed. `particles.emitter(name,x,y,z,rate,speed,life)` creates a bounded emitter and `particles.stop(name)` stops it.
