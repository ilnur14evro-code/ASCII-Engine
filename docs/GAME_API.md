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

`ascii.stability(value)` adjusts history smoothing from 0 to 1. History is reprojected using camera transforms and scene depth, with depth rejection and resets after large camera changes. Moving objects can still leave artifacts. `entity.scale(id,value)` changes visual scale. Animation keys support optional pitch, scale and easing values linear, smooth or hermite. Physics trigger events can be read with `physics.triggers()`.

`particles.seed(seed)` sets the particle random seed. `particles.emitter(name,x,y,z,rate,speed,life)` creates a bounded emitter and `particles.stop(name)` stops it.

## Скелеты и морфы

Загрузите OBJ через `resources.mesh(path,x,y,z)`, затем вызовите
`resources.rig(id,rigJsonPath)`. Файл скелета содержит `schema: 1`,
массив `bones` и массив `weights` по одному элементу на вершину OBJ.
Кости перечисляются от родителя к детям. `parent` равен -1 для корня,
иначе это индекс кости с нуля. Поля преобразования `position`, `rotation`
и `scale` задаются массивами xyz, xyzw и xyz соответственно.

```json
{
  "schema": 1,
  "bones": [{"name": "root", "parent": -1}],
  "weights": [[[0, 1]], [[0, 1]], [[0, 1]]],
  "clips": {
    "move": {
      "duration": 1,
      "frames": [
        {"time": 0, "bones": {"root": {"position": [0, 0, 0]}}},
        {"time": 1, "bones": {"root": {"position": [1, 0, 0]}}}
      ]
    }
  },
  "morphs": {"lift": [[0, 0, 1, 0]]}
}
```

Вес каждой вершины содержит до четырёх пар индекс кости и вес. Морф
содержит записи индекс вершины, dx, dy, dz. Доступны
`animation.rigPlay(id,clip,loop,fadeSeconds)`, `rigLayer(id,clipOrNil,weight)`,
`rigMorph(id,name,weight)`, `rigSeek(id,seconds)`, `rigSpeed(id,speed)`,
`rigPause(id,bool)` и `rootMotion(id,bool)`. Скиннинг выполняется на CPU.

## Физика и графика

`physics.fixedDelta(seconds)` меняет фиксированный шаг, `physics.pause(bool)`
останавливает интеграцию, `physics.step(seconds)` выполняет ручной шаг при
паузе. `physics.interpolate(bool)` управляет интерполяцией отображения.
`physics.continuous(id,bool)` включает проверку движения сферы относительно
статических сфер. `physics.sweepSphere(x,y,z,r,dx,dy,dz,maxDistance,mask)`
возвращает попадание с id, distance и нормалью или nil.
`physics.collisionFilter(id,layer,mask)`, `physics.spring(a,b,rest,stiffness,damping)`,
`physics.removeJoint(id)` и `physics.moveCharacter(id,dx,dy,dz,maxSlope)`
настраивают фильтры, пружины и перемещение кинематического тела.

`resources.meshLod(id,path,distance)` добавляет до четырёх уровней OBJ.
`scene.pointLight(id,x,y,z,radius,r,g,b)` добавляет до четырёх источников,
`scene.removeLight(id)` удаляет источник, `scene.specular(strength,shininess)`
настраивает блики. GPU-замеры доступны в игровом меню при поддержке
GL_EXT_disjoint_timer_query. Трассировка Lua сохраняет последние 512 строк
исполнения и включается в том же меню.

Формы коллизий задаются отдельно от визуальной модели через
`physics.sphere(id,r)`, `physics.box(id,hx,hy,hz)` и
`physics.capsule(id,r,halfHeight)`. Коробки поворачиваются по yaw,
капсулы ориентированы вертикально. `physics.collisions()` возвращает и
очищает очередь событий с полями a, b и phase (enter, stay, exit).
