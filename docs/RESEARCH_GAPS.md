# ASCII Engine — аудит пробелов, математическое ядро и требования к завершению

**Ревизия:** \`main\`, коммит \`b4b9aad7b1fc5d5fe29903e0c83cadad0d8ee532\` (22.12.2026).  
**Тип:** инженерное исследование и backlog, не отчёт о прохождении тестов на устройстве.  
**Концепция:** один автономный Android APK, полноценная IDE + библиотека/установщик игр + общий движок; строго терминальная символьная матрица (один нерастянутый глиф на ячейку), независимый полноэкранный сенсорный интерфейс. Не превращать ASCII в текстуру на полигонах.

## 0. Как читать статусы

- **[ЕСТЬ]** Реализация обнаружена в исходниках. Это *не* гарантия её корректности.
- **[ЧАСТИЧНО]** Базовый алгоритм или UI существует, но недостаёт существенных возможностей.
- **[НЕТ]** Не обнаружена реализация требуемого уровня в обследованном дереве.
- **[НЕ ПРОВЕРЕНО]** Нужны сборка, воспроизводимый тест либо реальное устройство.
- **P0** — препятствует основному пользовательскому сценарию; **P1** — полноценная платформа; **P2** — расширенные возможности.

### Факты об инфраструктуре

- \`build.gradle\`: Java / Android Gradle Plugin 8.7.3, \`minSdk 26\`, \`compileSdk 35\`, LuaJ 3.0.1; C++20 и JNI используются главным образом в \`world.cpp\`.
- Сборка \`b4b9aad\` в GitHub Actions **успешна**: https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/50915797180 . Там выполнялись \`assembleDebug\`, \`testDebugUnitTest\`, \`lintDebug\`, тесты Python-пакетов и публикация артефакта. Это **не подтверждает** правильную работу интерфейса и графики на смартфоне.
- В \`src/test/.../IntegrationTest.java\` обнаружено **5** unit-тестов, в \`tools/tests/test_packages.py\` — **3** Python-теста. Покрытие сквозных сценариев очень ограничено.
- \`docs/ARCHITECTURE.md\`, \`docs/GAME_API.md\`, \`docs/PACKAGE_FORMAT.md\`, часть \`README.md\` описывают старую стадию проекта и **противоречат** текущему коду: они всё ещё заявляют, что пакетов нет или всё ограничено одним Lua-файлом. Исправить фактическую документацию, не переписывая концепцию.
- Пользовательские скриншоты: около **29 FPS и 121 чанка**, большую часть кадра занимает чёрное поле и узкая строка символов. Это **воспроизводимый симптом**, но ещё не определённая первопричина.

## 1. P0 — обязательные исправления

- [ ] **RENDER-001 [ПРОБЛЕМА НА УСТРОЙСТВЕ]** Исправить почти пустой экран: раздельно визуализировать scene-FBO, глубину, ячейки, яркость, ID глифов, атлас и конечный экран. Проверить viewport/scissor, orientation, UV Y-flip, depth state, blending, привязки texture units и состояние шейдеров после каждого прохода.
- [ ] **RENDER-002 [ЧАСТИЧНО]** Добиться распределения глифов по *всей* символьной матрице для тестовой сцены «небо + земля + объекты»; исключить полосу символов по одному ряду. Проверить экранную камеру, горизонт, clipping, near/far и соотношение сторон.
- [ ] **RENDER-003 [ЧАСТИЧНО]** Разделить быстрый рендер явных ASCII-команд Lua (без зависимости от depth/FBO) и автоматическую конверсию 3D-сцены. Проверить, что \`ascii.put\` и \`ascii.text\` гарантированно видны поверх сцены при предсказуемом порядке слоёв.
- [ ] **RENDER-004 [ЧАСТИЧНО]** \`GlyphSurface\` запрашивает **GLES 2** через \`setEGLContextClientVersion(2)\` при концептуальной цели GLES 3.0. Выбрать единый гарантированный профиль и явно тестировать реальные аппаратные ограничения/расширения, компиляцию шейдеров, FBO completeness и восстановление EGL.
- [ ] **RENDER-005 [ЧАСТИЧНО]** Отделить GPU-время 3D-прохода, теней, глифов и presentation; установить, почему сцена работает на 29 FPS, а не угадывать по одному счётчику. Обеспечить переключатель «сцена без ASCII / матрица / итоговый ASCII».
- [ ] **UI-001 [ПРОБЛЕМА UX]** Убрать 10 основных разделов из горизонтально прокручиваемой панели \`Main.java\`. Новая навигация: «Игры», «Студия», «Инструменты», отдельные «Настройки». Показывать главный сценарий без знания архитектуры движка.
- [ ] **UI-002 [ПРОБЛЕМА UX]** Видимые действия на карточках: «Играть», «Редактировать», «Собрать», «Обновить», «Удалить». Контекстное меню не должно быть единственным способом удаления или редактирования.
- [ ] **UI-003 [ЧАСТИЧНО]** Переход на полноценный экран редактора: строка названия и кнопка «Запуск», дерево файлов, вкладки, редактор на большую часть экрана, сворачиваемая консоль ошибок и нижняя строка «Проверить/Собрать». Сейчас много функций спрятано в нескольких горизонтальных рядах кнопок и AlertDialog.
- [ ] **UI-004 [НЕТ]** Первое знакомство: пустое состояние библиотеки со сценариями «Создать игру» и «Установить игру», короткий мастер первого проекта, пример «движущийся символ», экран пояснений «где находятся файлы».
- [ ] **FLOW-001 [НЕ ПРОВЕРЕНО]** Реальный офлайн end-to-end на телефоне: новый пустой проект → набрать Lua → скомпилировать → запустить → вернуться → собрать \`.agame\` → установить → запустить из библиотеки.
- [ ] **FLOW-002 [НЕ ПРОВЕРЕНО]** Игровое обновление \`.apatch\` с откатом, несоответствием исходной версии и сохранением прогресса; различные подписи/авторы; восстановление после завершения приложения посередине операции.
- [ ] **FLOW-003 [НЕ ПРОВЕРЕНО]** Импорт/экспорт \`.aproject\`, \`.asave\`, \`.amod\` через SAF и открытие из Android Files; права \`content://\`; тест после переустановки с экспортом сохранений.
- [ ] **SEC-001 [ЧАСТИЧНО]** LuaJ: лимит графа глобальных таблиц в \`LuaRuntime.checkHeap()\` **не ограничивает всю память VM** (upvalue/closures, стеки, служебные объекты, Java allocations). Создать изолированный исполняющий контекст с отменой и гарантированным лимитом CPU/памяти, не блокирующий UI.
- [ ] **SEC-002 [ЧАСТИЧНО]** \`Packages.unpack\` допускает неподписанные пакеты, если \`requireSignature=false\`. Разделить доверенный/недоверенный пакеты, обеспечить явное пользовательское решение, устойчивую привязку ключа к ID игры, политику смены/отзыва ключей, проверку всех файлов и защиту от zip-bomb/TOCTOU.
- [ ] **TEST-001 [ЧАСТИЧНО]** Дополнить unit и интеграционные тесты до покрытия форматов, IDE, runtime, renderer math, физики, апдейтов, UI-операций и восстановления. Android CI зелёный, но скриншоты показывают неправильную графику.
- [ ] **DOC-001 [ПРОТИВОРЕЧИЯ]** Привести \`README\` и \`docs/*\` в соответствие с кодом и реальными результатами, сохранив исходную философию.

## 2. Математическая библиотека: фундамент любого 2D/3D-движка (P0/P1)

**Текущее состояние:** \`World.java\` содержит несколько прямых формул для сфер, движения, трассировки луча и value-noise. Отдельная полноценная библиотека \`Vector/Matrix/Quaternion/Transform\` в дереве не обнаружена. Это следует оформить в самостоятельный модуль с тестами и Lua API, а не размножать формулы по разным классам.

### 2.1 Числа и функции скаляров

- [ ] \`clamp(x,a,b)=min(max(x,a),b)\`.
- [ ] \`saturate(x)=clamp(x,0,1)\`.
- [ ] \`lerp(a,b,t)=a+(b-a)t\`.
- [ ] \`inverseLerp(a,b,x)=(x-a)/(b-a)\`, защита при \`a=b\`.
- [ ] \`remap(x,a,b,c,d)=lerp(c,d,inverseLerp(a,b,x))\`.
- [ ] \`smoothstep(t)=3t²-2t³\`, \`smootherstep(t)=6t⁵-15t⁴+10t³\`.
- [ ] \`fract(x)=x-floor(x)\`; \`floorDiv\` и \`floorMod\` для отрицательных координат.
- [ ] \`sign\`, \`abs\`, \`min\`, \`max\`, \`sqrt\`, \`exp\`, \`log\`, \`pow\`, \`sin\`, \`cos\`, \`atan2\`, \`hypot\`.
- [ ] \`degToRad=degrees·π/180\`; \`radToDeg=radians·180/π\`.
- [ ] \`wrapAngle(θ)=atan2(sinθ,cosθ)\`, \`lerpAngle(a,b,t)=a+wrapAngle(b-a)t\`.
- [ ] \`approxEqual(a,b,absEps,relEps)\`; \`isFinite\`, защита от NaN/Inf, \`safeDivide\`, \`safeNormalize\`.
- [ ] Детерминированный PRNG, \`seed\`, равномерное и нормальное распределение, воспроизводимый stream per system.

### 2.2 Векторная алгебра

- [ ] \`Vec2\`, \`Vec3\`, \`Vec4\` (float для GPU, double для точных мировых координат).
- [ ] \`add\`, \`subtract\`, \`scale\`, \`divide\`, \`negate\`.
- [ ] Скалярное произведение: \(\mathbf a\cdot\mathbf b=a_x b_x+a_y b_y+a_z b_z\).
- [ ] Длина: \(\|\mathbf v\|=\sqrt{\mathbf v\cdot\mathbf v}\); нормализация \(\hat{\mathbf v}=\mathbf v/\|\mathbf v\|\).
- [ ] Векторное произведение: \(\mathbf a\times\mathbf b=(a_yb_z-a_zb_y,\ a_zb_x-a_xb_z,\ a_xb_y-a_yb_x)\).
- [ ] Расстояние: \(d(a,b)=\|b-a\|\); \`distanceSquared\` для дешёвых сравнений.
- [ ] Проекция на вектор: \(\operatorname{proj}_{b}(a)=b(a\cdot b)/(b\cdot b)\).
- [ ] Отражение: \(r=d-2(d\cdot n)n\) для нормированного \(n\).
- [ ] Преломление (опционально P2), поворот вектора, \`angleBetween\`, \`signedAngle\`, \`perpendicular\`.
- [ ] \`lerpVec\`, \`moveTowards\`, \`smoothDamp\`, Hermite и Catmull–Rom (см. анимации).

### 2.3 Матрицы, координаты и вращения

- [ ] \`Mat3\`, \`Mat4\`; умножение, транспонирование, определитель, обратная матрица.
- [ ] \`Transform\`: translation \(\mathbf T\), rotation \(\mathbf R\), scale \(\mathbf S\), согласованный порядок \(\mathbf M=T R S\).
- [ ] Однозначно документировать систему координат (право-/левосторонняя), оси, единицы, порядок матриц, угол в радианах и ориентацию текстур. Применить во **всех** модулях.
- [ ] Однородные координаты: \(\mathbf p_{clip}=P V M\,(\mathbf p,1)\).
- [ ] Перспективное деление: \(\mathbf p_{ndc}=(x_c,y_c,z_c)/w_c\) при \(w_c>0\).
- [ ] FOV и пропорции: \(f=1/\tan(\mathrm{fov}_y/2)\), \(a=W/H\). Проверить ось FOV и пиксельные пропорции глифа.
- [ ] Ортографическая матрица и \`lookAt(eye,target,up)\`.
- [ ] Преобразование нормали: \(\mathbf n'=\operatorname{normalize}((M^{-1})^T\mathbf n)\).
- [ ] \`Quaternion\`: нормализация, умножение, axis-angle, Euler conversion, \`slerp\`, \`nlerp\`, quaternion-to-matrix.
- [ ] \(\operatorname{slerp}(q_0,q_1,t)=\frac{\sin((1-t)\Omega)}{\sin\Omega}q_0+\frac{\sin(t\Omega)}{\sin\Omega}q_1\) для \(\Omega=\arccos(q_0\cdot q_1)\), с fallback при близких углах.
- [ ] Иерархия родителей/детей: \(\mathbf M_{world}=\mathbf M_{parent}\mathbf M_{local}\); dirty flags и защита от циклов.
- [ ] \`worldToScreen\`, \`screenToWorld\`, \`screenPointToRay\`; обратная проекция через \((PV)^{-1}\).

### 2.4 Геометрия и пересечения

- [ ] Примитивы \`Ray\`, \`Plane\`, \`AABB\`, \`OBB\`, \`Sphere\`, \`Capsule\`, \`Triangle\`, \`Frustum\`.
- [ ] Луч-плоскость: \(t=-(n\cdot o+d)/(n\cdot v)\), если знаменатель ненулевой.
- [ ] Луч-сфера: решить \(\|o+t v-c\|^2=r^2\); учитывать старт *внутри* сферы.
- [ ] Луч-AABB: slab-test по каждой оси, \([t_{min},t_{max}]\) и случай нулевой компоненты направления.
- [ ] Барицентрические координаты: \(p=\alpha a+\beta b+\gamma c,\ \alpha+\beta+\gamma=1\); ray-triangle, Möller–Trumbore.
- [ ] \`closestPointOnSegment\`, \`closestPointOnTriangle\`, \`distancePointSegment\`.
- [ ] \`sphereSphere\`, \`spherePlane\`, \`sphereAabb\`, \`capsuleCapsule\`, \`AABB-AABB\`, пересечение плоскостей.
- [ ] Нормали, tangent/bitangent, плоскость по 3 точкам, площадь и объём, ориентирование winding.
- [ ] Frustum plane extraction и sphere/AABB culling; защита на near-plane.
- [ ] По мере развития: SAT для OBB/выпуклых полигонов, GJK/EPA для выпуклых тел, continuous collision detection (CCD).

## 3. Графический конвейер и настоящая ASCII-математика (P0/P1)

**Обнаружено:** \`GlyphSurface.java\` (GPU glyph pass, история, atlas), \`GpuWorld.java\` (FBO, shadow, sky, материалы), \`GlyphDensity.java\` (измеренная плотность моноширинных знаков), \`ascii.frag\` (отдельный шейдер), \`GameView.java\` (2D команды + world submission). Это основа, но по скриншотам визуальная цель не достигнута.

### 3.1 Символьные координаты и отображение

- [ ] \`gridWidth\`, \`gridHeight\`, \`cellWidth\`, \`cellHeight\`, \`cellAspect\`, \`viewport\`, \`safeArea\`.
- [ ] Ячейка из пикселей: \(i=\lfloor x/c_w\rfloor,\ j=\lfloor y/c_h\rfloor\).
- [ ] Центр для выборки: \(uv=((i+0.5)/N_x,\ (j+0.5)/N_y)\); обязательная проверка происхождения координат FBO/Android View.
- [ ] Коррекция терминального аспекта: сравнивать projected dimensions с эффективными \((N_x c_w)/(N_y c_h)\), иначе сфера становится эллипсом.
- [ ] Выборка яркости из *площади* ячейки, а не одной точки: \(\bar L=(1/K)\sum_{k=1}^K L_k\); multi-sample/box filter на GPU.
- [ ] \`ascii.put\`, \`ascii.get\`, \`ascii.line\`, \`ascii.rect\`, \`ascii.fill\`, \`ascii.text\`, \`ascii.clear\`, \`ascii.blit\`, \`ascii.setPalette\`, \`ascii.setGradient\`, \`ascii.exportTxt\` — реальные Lua bindings.
- [ ] Чёткий порядок слоёв: background → 3D-derived glyphs → 2D ASCII glyphs → символьный HUD → независимый Android UI.
- [ ] Полный экран должен иметь символьное представление, включая небо/туман; чисто чёрное небо допустимо только когда этого требует сцена.

### 3.2 Цвет, яркость и плотность символов

- [ ] sRGB → linear: \(c_{lin}=c_{srgb}/12.92\) при \(c_{srgb}\le0.04045\), иначе \(((c_{srgb}+0.055)/1.055)^{2.4}\).
- [ ] Яркость в линейном свете: \(L=0.2126R+0.7152G+0.0722B\).
- [ ] Tone map, exposure: \(L_e=1-\exp(-E L)\) либо альтернативная документированная функция; отдельный гамма/контраст.
- [ ] Покрытие глифа: \(D(g)=\sum_{x,y}\alpha_g(x,y)/(W_gH_g)\); вычислять для **того же** атласа, размера и rasterizer, который используется в рендере.
- [ ] Подбор по плотности: \(g^*=\arg\min_g |\bar L-D(g)|\) после нормализации и калибровки \`D\`.
- [ ] Более точный шаблонный подбор: \(g^*=\arg\min_g\sum_{x,y}w_{xy}\big(I_{xy}-\alpha_g(x,y)\big)^2\); бюджетировать вычисления.
- [ ] Вычисление границ Sobel: \(G_x=K_x*L,\ G_y=K_y*L,\ M=\sqrt{G_x^2+G_y^2},\ \theta=\operatorname{atan2}(G_y,G_x)\).
- [ ] Контуры по depth/normals: \(|z_{x+1}-z_{x-1}|\), \(1-n_a\cdot n_b\). Не усиливать шум сильнее форм объектов.
- [ ] Цвет глифа и фон хранятся отдельно, по умолчанию фон чёрный. В цветном режиме цвет берётся из корректно освещённого буфера.
- [ ] \`GL_NEAREST\` на финальном атласе по требованию чёткого ретро-изображения; антиалиасинг шрифта — управляемая опция.
- [ ] Палитры: monochrome, grayscale, 16 colors, 256 colors, truecolor; \`Color.rgbToLab\` и perceptual nearest-palette — P2.

### 3.3 Временная стабильность

- [ ] Hysteresis на смену глифа: менять \`g_prev\` только если \(|L-D(g_prev)|-|L-D(g_new)|>\delta\).
- [ ] Экспоненциальное сглаживание: \(L_t=\alpha L_{new}+(1-\alpha)L_{prev}\), \(\alpha=1-\exp(-dt/\tau)\).
- [ ] При движении камеры применять reprojection по depth + матрице предыдущего кадра, иначе история смешивает разные поверхности.
- [ ] Отбрасывать историю на disocclusion, резких поворотах, смене сцены, resize, потере EGL и смене шрифта.
- [ ] Параметр «стабильнее / отзывчивее», диагностика ghosting и мерцания.

### 3.4 Оптимизация GPU

- [ ] Сохранить маленькое разрешение intermediate framebuffer, привязанное к \`gridWidth × gridHeight × samples\`.
- [ ] Избегать полного GPU → CPU чтения каждый кадр; TXT capture только по запросу.
- [ ] Снизить число текстурных проходов, лишние \`glTexImage2D\`, выделения \`ByteBuffer\` и буферов.
- [ ] Нормализовать атласы, обновлять только dirty resources, доступные sampler units проверять через \`GL_MAX_TEXTURE_IMAGE_UNITS\`.
- [ ] Shadow pass и FBO resize: completeness, boundary tests и правильные binding restoration.
- [ ] Проверить \`GLES20\` против цели GLES3: контекст, shader versions, fallback и сообщения об ошибках.
- [ ] Показать поимённые тайминги CPU update, Lua, physics, world, shadows, ASCII, swap; отладочные визуализации и скриншот.

## 4. Физика и динамика (P1; фундамент — P0)

**Обнаружено:** \`World.java\` реализует 2048 сфер, гравитацию, примитивные collision impulses, лучи и value noise. \`Vehicle.java\` содержит четыре точки подвески с делением на фиксированные **60**, из-за чего поведение привязано к предполагаемому шагу. Полноценного rigid-body solver, форм коллизий, joints и CCD не обнаружено.

### 4.1 Время и интеграция

- [ ] Фиксированный шаг \(h=1/60\,s\) (конфигурируемый): \`accumulator+=min(frameDt,maxFrameDt)\`, \`while(accumulator>=h){step(h); accumulator-=h}\`.
- [ ] Полунеявный Euler: \(\mathbf v_{t+h}=\mathbf v_t+\mathbf a_t h;\quad\mathbf x_{t+h}=\mathbf x_t+\mathbf v_{t+h}h\).
- [ ] Интерполяция отображения: \(\alpha=accumulator/h;\ \mathbf x_{render}=(1-\alpha)\mathbf x_{prev}+\alpha\mathbf x_{current}\).
- [ ] Макс. число substeps и сигнал slow-simulation вместо бесконечной «спирали смерти».
- [ ] \`physics.step(dt)\`, \`physics.pause\`, \`physics.gravity\`, \`physics.fixedDelta\`, \`physics.interpolate\`.

### 4.2 Силы и столкновения

- [ ] \(F=ma\), \(\mathbf a=(\sum \mathbf F)/m+\mathbf g\).
- [ ] Импульс столкновения: \(j=-(1+e)(v_{rel}\cdot n)/(m_a^{-1}+m_b^{-1})\) для не вращающихся сфер; \(v' = v \pm j n/m\).
- [ ] Для вращающихся твёрдых тел: мировая тензорная инерция \(\mathbf I\), \(\omega'=\omega+\mathbf I^{-1}(\mathbf r\times\mathbf J)\), скорость точки \(v_p=v_{cm}+\omega\times r\).
- [ ] Разделить broadphase (spatial hash/BVH/sweep-and-prune) и narrowphase (точные shape tests).
- [ ] \`contact manifold\`, tolerance, positional correction, warm starting, sleep/wake, friction impulses, triggers.
- [ ] Применять stable collision normals даже для совпадающих центров (текущий \`World.step\` пропускает случай \`d<1e-8\`).
- [ ] Плоскость/сфера/AABB/capsule/OBB; collision layers/masks, события \`onCollisionEnter/Stay/Exit\`.
- [ ] Continuous collision: sweep-test и время столкновения \`TOI\` для быстрых объектов.
- [ ] Joint constraints (hinge, slider, fixed, spring), character controller, slope limits, step height, ground snapping.
- [ ] \`physics.raycastAll\`, \`physics.overlapSphere\`, \`physics.sweepSphere\`, \`physics.addForce\`, \`physics.addImpulse\`, \`physics.setMaterial\`.

### 4.3 Подвеска и транспорт

- [ ] Spring-damper: \(F_s=k x-c\,\dot x\). В \`Vehicle.step\` заменить жёсткое \`/60\` на фактический \`dt\`.
- [ ] Управление скоростью колес: \(\tau=I\dot\omega\), \(\omega=\dot\theta\).
- [ ] Ackermann/упрощённая велосипедная модель: \(\dot\psi=v\tan\delta/L\).
- [ ] Сила сцепления и ограничения: \(|F_{tangent}|\le\mu F_{normal}\).
- [ ] Wheel raycast, suspension travel, tire lateral slip, тормоза, инерция кузова.
- [ ] Степень реализма должна быть доступна через компоненты; движение не должно требовать сложной физики, если игровому жанру она не нужна.

## 5. Генерация мира, пространственные структуры и LOD (P1)

**Обнаружено:** \`World.noise\`, \`World.height\`, \`Terrain.java\`, \`world.cpp\` с чанками. Для универсального движка недостаточно полного набора генераторов и стриминга.

- [ ] \`noise.value2\`, \`noise.perlin2/3\`, \`noise.simplex2/3\` (при допустимой лицензии реализации), \`noise.worley\`, \`noise.fbm\`, \`noise.ridged\`, \`noise.domainWarp\`, \`noise.random2/3\`.
- [ ] \(fBm(p)=\sum_{i=0}^{N-1}a_0 \rho^i\,noise(p\,f_0\lambda^i)\); нормализация по сумме амплитуд.
- [ ] Ridged: \(r(p)=(1-|noise(p)|)^2\), комбинация по октавам.
- [ ] Chunk index: \(c_x=\lfloor x/S\rfloor\), local \(x'=x-c_x S\) для положительных и отрицательных координат.
- [ ] Детерминированная генерация chunk/biome/objects по \`seed\`, координатам и версии алгоритма; не зависеть от порядка загрузки.
- [ ] Spatial hash: \(\operatorname{key}(x,y,z)=(\lfloor x/s\rfloor,\lfloor y/s\rfloor,\lfloor z/s\rfloor)\).
- [ ] Quadtree/octree/BVH, LOD rings, frustum/occlusion culling, hysteresis переключения LOD.
- [ ] Экранная ошибка LOD: \(\epsilon_{px}\approx f_{px}\,\epsilon_{world}/z\), порог по видимой ошибке.
- [ ] Async generation queues, отмена задач, фоновая загрузка, предвыборка по скорости камеры.
- [ ] Система координат больших миров: локальный origin rebasing, double для мирового положения и float для GPU.
- [ ] Persistence: seed + изменённые пользователем чанки, без дублирования всей процедурной сцены.
- [ ] Генерация не обязательна для всех игр; ручные карты и пустые сцены — полноправные сценарии.

## 6. Анимация, частицы, освещение, материалы, звук (P1/P2)

### 6.1 Анимация

**Обнаружено:** \`Animations.java\` интерполирует x/y/z/yaw и возвращает динамичность физического тела после клипа; нет полного skeletal/skin pipeline.

- [ ] Position/rotation/scale tracks, quaternion animation, easing curves, keyframe events.
- [ ] \`animation.play/pause/stop/seek/speed/loop/blend/state\`.
- [ ] Линейная интерполяция \(p(t)=(1-u)p_0+u p_1\).
- [ ] Кубическая Hermite: \(H(u)=(2u^3-3u^2+1)p_0+(u^3-2u^2+u)m_0+(-2u^3+3u^2)p_1+(u^3-u^2)m_1\).
- [ ] Blend trees, additive layers, root motion, skinning, morph targets — P2.
- [ ] Отдельно 2D sprite-sheet ASCII-animation, анимация палитры и глифов.

### 6.2 Частицы

- [ ] Emitters, lifetime, velocity, gravity, drag, color-over-life, collision, batching.
- [ ] \(x(t)=x_0+v_0t+\frac12at^2\), при необходимости интегратор fixed-step.
- [ ] Огонь, дым, дождь, снег отображаются через общую **фиксированную символьную сетку**, а не свободно вращающиеся world-space глифы.
- [ ] Детерминированный seed для визуальных тестов, LOD/лимит активных частиц.

### 6.3 Свет и материалы

- [ ] Lambert diffuse: \(I_d=k_d\,\max(0,n\cdot l)\).
- [ ] Blinn–Phong (экономичный режим): \(I_s=k_s\max(0,n\cdot h)^p\), \(h=\operatorname{normalize}(l+v)\).
- [ ] Distance attenuation: \(A(d)=1/(k_c+k_l d+k_q d^2)\); ограничивать радиус.
- [ ] Тени: depth bias, PCF, slope-scaled bias, устранение shadow acne и peter-panning.
- [ ] Normal maps, consistent gamma/linear workflow, alpha-tested surfaces, emissive materials, fog.
- [ ] Опционально P2 — PBR (GGX, Schlick Fresnel, Smith geometry); не тратить на него время до исправления основного ASCII-кадра.
- [ ] Общее правило: свет меняет промежуточную сцену, а затем плотность/цвет **глифа**, не выводится поверх как сплошной полигон.

### 6.4 Аудио

- [ ] Аудиомикшер каналов, регулировка музыки/эффектов, пауза/возобновление, кэширование.
- [ ] Пространственная громкость: \(g(d)=\operatorname{clamp}(1/(1+k d^2),0,1)\).
- [ ] Стереопанорама: \(p=\operatorname{clamp}(\hat r\cdot\widehat{s-l},-1,1)\), левый/правый каналы с equal-power panning.
- [ ] Audio streaming без полной загрузки длинных файлов, ограничение одновременно играющих источников.
- [ ] \`audio.play/stop/pause/setVolume/setPosition/setLoop\`; объявить поддерживаемые кодеки и размеры.

## 7. Мобильное управление, UI и ввод (P0/P1)

**Обнаружено:** \`TouchControls.java\` умеет button, floating, swipe, педаль и хранит экранный layout; в \`Main.java\` есть редактор расположения. Но единой системы действий, полноценной навигации и тестов мультитача нет.

- [ ] \`InputAction\`, \`InputAxis\`, \`InputMap\`, \`TouchPointer\`; независимые pointer IDs и жизненный цикл касаний (down/move/up/cancel).
- [ ] Перевод координат дисплея в нормализованные: \(u=(x-x_0)/W,\ v=(y-y_0)/H\); учитывать orientation/insets.
- [ ] Джойстик: \(\mathbf q=\operatorname{clampLength}((\mathbf p-\mathbf c)/r,1)\), dead zone \(d\): \(q'=\max(0,(\|q\|-d)/(1-d))\hat q\).
- [ ] Сглаживание движения \(\mathbf q_t=(1-\alpha)\mathbf q_{t-1}+\alpha\mathbf q_{new}\), \(\alpha=1-e^{-dt/\tau}\).
- [ ] Касания поверх интерфейса не должны одновременно управлять камерой; приоритет UI hit-test → game bindings → raw events.
- [ ] Виртуальный руль, педали, жесты pinch/drag/long press/double tap, акселерометр, гироскоп, vibration.
- [ ] Геймпад: карты осей, переназначение, hotplug, фокус и управление всеми меню.
- [ ] Доступность: минимальная область касания, масштаб шрифта, подсветка фокуса, screen reader labels, ориентации.
- [ ] Профили управления отдельно для каждой игры, экспорт/импорт пресета.
- [ ] UI state machine с явным Back-stack, понятными breadcrumbs и подтверждением необратимых действий.

## 8. IDE, компиляция, отладка, игровой API (P0/P1)

**Обнаружено:** \`Main.java\` объединяет навигацию, редактор, диалоги, консоль и управление пакетами (более 800 строк); \`CodeEditor.java\` существует; \`ProjectCompiler.java\` компилирует LuaJ Prototype и записывает \`.luac\` **в cache**, но \`LuaRuntime.compile\` загружает исходный \`.lua\` напрямую. Следовательно, кэш байткода сейчас не является используемым runtime-путём.

- [ ] Разделить \`Main\` на независимые controllers/screens/viewmodels, репозитории и сервисы. Редактор/лаунчер не должны работать только через длинные AlertDialog.
- [ ] Реально использовать или сознательно отказаться от bytecode cache, документировать LuaJ-совместимый формат и ключ кэша с версиями компилятора/API.
- [ ] \`CompilerResult\`: структурированные ошибки \`path,line,column,code,message,severity\`, а не только массив строк.
- [ ] Разрешение \`require\` без regex-псевдоанализа: runtime module resolver + явная диагностика импортов; версии API.
- [ ] Incremental build с зависимостями и инвалидацией кэша при обновлении API, модуля, настроек компиляции.
- [ ] Autosave/draft recovery, crash restore, undo/redo across files, tab lifecycle, persistent recent files.
- [ ] Debugger: stack/locals, breakpoints, step over/in/out, watch expressions, pause/resume, не блокируя UI-thread.
- [ ] Lua sandbox: instruction/time/memory quotas для main/update/module/console; отказ при бесконечном цикле и чрезмерных аллокациях.
- [ ] Встроенная API-docs: примеры *исполняемого* Lua, подсказки сигнатур, версии API, предупреждения об устаревших методах.
- [ ] Stable API names: \`mathx.*\`, \`vec2.*\`, \`vec3.*\`, \`quat.*\`, \`mat4.*\`, \`ascii.*\`, \`camera.*\`, \`entity.*\`, \`physics.*\`, \`world.*\`, \`noise.*\`, \`input.*\`, \`ui.*\`, \`audio.*\`, \`storage.*\`, \`debug.*\`. Не менять публичные имена без миграции.
- [ ] Проект без шаблона должен запускаться после написания минимальных \`init/update/draw\`, без обязательных внешних файлов.

## 9. Установка, обновления, сохранения и безопасность (P0/P1)

**Обнаружено:** \`EngineFiles.java\` безопасно нормализует относительные пути и использует временные файлы; \`Packages.java\` упаковка ZIP с hash и опциональным RSA SHA256withRSA; \`Patches.java\`, \`Saves.java\`, \`Mods.java\` существуют. Нельзя считать систему завершённой без сценариев восстановления и подписанных обновлений.

- [ ] Спецификация контейнера \`schema,api,type,id,version,files,digest,signature,keyId\` и строгие проверки связей.
- [ ] Hash каждого файла: \(h_i=\mathrm{SHA256}(\mathrm{bytes}_i)\). Если нужен tree digest: \(\mathrm{SHA256}(\mathrm{canonical}(path_i,size_i,h_i)_{sorted})\). Для подписи требуется фиксированный canonical serialization; сравнения не по произвольному JSON stringification.
- [ ] Проверка RSA-подписи или документированная миграция на Ed25519; pinned author key, explicit trust on first install, безопасная ротация ключей.
- [ ] Контроль ZIP entries, размера *распакованных* данных, числа файлов, максимальной глубины путей, дубликатов, symlinks, zip-bomb и race conditions.
- [ ] Transaction: validate → stage → verify → backup → atomic switch → journal commit → cleanup; recovery on process death.
- [ ] Политика идентификатора игры, semantic versioning, minimumEngine, API range, compatibility tests.
- [ ] Save schema migrations \`upgrade(from,to,data)\`, backup and reversible/explicitly irreversible migrations, dry-run.
- [ ] Независимые app-private директории для игр, проектов, сохранений, кэшей, модов. Удаление игры не уничтожает прогресс без выбора пользователя.
- [ ] Прямой импорт/экспорт SAF, Android Intent content URI, проверка доступности и отмены.
- [ ] Отдельная подпись APK для обновлений самого движка, не использовать \`.apatch\` для изменения нативного исполняемого ядра.
- [ ] Backup/restore должен сохранять данные при поломке пакета, отмене, переполнении диска и аварийной остановке.

## 10. Диагностика, тесты, количественные критерии (P0/P1)

- [ ] Минимальный CI: Android build + Android Lint + unit tests + Python pack tests — уже **PASS** на указанном коммите. Добавить проверку шейдеров, Android instrumented tests и smoke-test запуска.
- [ ] Автоматические тесты math: zero-vectors, infinities, extreme scales, negative chunk coords, inverse matrices, unit quaternion, near-plane crossing, ray starting inside sphere, coincident collisions.
- [ ] Render golden tests: 2D ASCII строка, градиент, кадр сферы, горизонт, лес, освещённая сцена, scene→glyph→TXT; pixel/character snapshots.
- [ ] Тест рендерера на устройстве: 80/120/160/240 столбцов, portrait/landscape, 30/60 FPS, остановка/возврат, 20 минут нагрузки, энергопотребление.
- [ ] Профиль с бюджетом: 60 FPS = **16.67 ms** на кадр; 30 FPS = **33.33 ms**. Сумма CPU stages и GPU critical path должна укладываться с запасом.
- [ ] \`p50/p95/p99\` frame time, jank, GPU/CPU time, allocation count, thermal throttling; не только усреднённое FPS.
- [ ] Проверка ввода: 2–5 одновременных пальцев, отпускание пальца вне элемента, ACTION_CANCEL, клавиатура и геймпад.
- [ ] Device acceptance: create → edit → compile → run → package → install → save → update → rollback → remove-with-keep-saves.
- [ ] UI usability: новичок без инструкции находит «Написать игру», «Удалить», «Обновить», «Где находится код».
- [ ] Security fuzz: corrupted ZIP, huge declared size, compression ratio, duplicate path, traversal, missing hash, wrong signature, stale patch, non-UTF8 metadata.
- [ ] Чётко разделять statuses \`IMPLEMENTED\` / \`TESTED\` / \`VERIFIED_ON_DEVICE\`; исходники ≠ готовый продукт.

## 11. Предлагаемые Lua функции и минимальные тестовые примеры

\`\`\`lua
-- Базовый терминальный экран: никаких моделей или внешних пакетов.
function init()
  x, y = 10, 5
end

function touchDown(id, u, v)
  local w, h = engine.size()
  x = math.floor(u * w)
  y = math.floor(v * h)
end

function draw()
  ascii.clear()
  ascii.put(x, y, "@")
  ascii.text(1, 1, "ASCII Engine")
end
\`\`\`

- [ ] Этот проект проходит \`check\`, запускается офлайн, рендерит как минимум заголовок и \`@\`, корректно реагирует на касания, экспортируется в \`.agame\` и запускается из библиотеки.
- [ ] \`physics.addForce\`, \`physics.raycastAll\`, \`vec3.dot\`, \`vec3.cross\`, \`mat4.inverse\`, \`quat.slerp\`, \`noise.fbm\`, \`camera.screenPointToRay\` должны иметь код, Lua-binding, документацию и тест. Название в этом списке пока не означает, что функция уже есть.
- [ ] Модуль \`mathx\` не должен дублировать \`math\` Lua без пользы; использовать Lua встроенную арифметику, а движок добавить геометрию, векторы, интерполяции, преобразования и шумы.

## 12. Порядок реализации (инженерная зависимость)

1. **P0-1: Видимая рабочая картинка и UI.** Диагностировать чёрный кадр; простой экран редактора и понятная навигация.
2. **P0-2: Вертикальный срез.** Пустой Lua-проект → работающий символ → multitouch → пакет → библиотека → сохранение → патч. Доказать на устройстве.
3. **P0-3: Runtime/security.** Memory/instruction bounds, доверенные подписи, backup/recovery, тесты и актуальные API docs.
4. **P1-1: Math core** (scalar, Vec2/3/4, Mat4, Quaternion, Transform, geometry). Это должно предшествовать расширенной физике и 3D.
5. **P1-2: Physics/world** (fixed-step, collision shapes, broadphase, vehicle, procedural noise/LOD).
6. **P1-3: Graphics** (материалы, свет, стабильные глифы, оптимизация).
7. **P1-4: Animation/audio/editor scene** (keyframes, контролируемые инструменты, профилирование).
8. **P2:** skeletal animation, сложные joints, PBR, expanded asset pipeline, сложные редакторы.

**Правило приёмки каждого пункта:** реальный код + API-интеграция + минимальный тест + пользовательский сценарий + документированный статус. Не засчитывать количество строк и отсутствие ошибок компилятора как доказательство готовности.

## 13. Источники и ориентиры

- Код репозитория: https://github.com/ilnur14evro-code/ASCII-Engine/tree/main/src/main/java/dev/ascii/engine
- Сборка: https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/50915797180
- Glenn Fiedler, *Fix Your Timestep!*: https://gafferongames.com/post/fix_your_timestep/
- Glenn Fiedler, *Physics in 3D*: https://gafferongames.com/post/physics_in_3d/
- Android Game Loops / Frame Pacing: https://developer.android.com/games/develop/gameloops и https://developer.android.com/games/sdk/frame-pacing/
- Android Performance / AGI: https://developer.android.com/games/optimize/gameperformance
- Khronos OpenGL Framebuffers: https://wikis.khronos.org/opengl/Framebuffer
- Android SAF: https://developer.android.com/training/data-storage/shared/documents-files
- OWASP Path Traversal Prevention: https://cheatsheetseries.owasp.org/cheatsheets/Path_Traversal_Prevention_Cheat_Sheet.html
- Lua official reference (для общих принципов, **но текущий runtime — LuaJ 3.0.1, не Lua 5.4**): https://www.lua.org/manual/5.4/manual.html
