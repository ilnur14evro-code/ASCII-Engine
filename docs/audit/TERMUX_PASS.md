# Контрольная точка 99fc5ad415c99100892071e5a8725d91d2c9a32f
Частичное чтение. Номера строк до патча, Java: src/main/java/dev/ascii/engine/.
|ID и место|Требование и изменение|Проверка|Осталось|
|---|---|---|---|
|P0 PK1 tools/ascii_package.py:61 write_package|запрет назначения внутри исходников, включая main.lua|VERIFIED на временном каталоге|Android Packages отдельно, гонки ссылок не исключены|
|P1 PK2 там же inspect:112|предел подписи 65536 байт до чтения|VERIFIED отказ на 65537|проверить ключи издателей|
|P2 TIME GameView.java:485–505|при 15 Гц терялось 16.67 мс каждого кадра; предел 100 мс, до 8 шагов, статистика реального интервала|PARTIAL FrameClock + модель|Android, пауза, нагрузка|
|P2 M1 EngineMath.java:13–25|устранено переполнение lerp и нормы|PARTIAL изолированные методы|LuaJ и сборка|
|P4 UI Main.java:332–352 projectPage|пояснения запуска и упаковки|IMPLEMENTED_UNTESTED|экран и доступность|
Контроль: python -B -m unittest discover -s tools/tests (до исправления 2 отказа, после 5/5).
Для часов: javac -d /tmp/cl src/main/java/dev/ascii/engine/FrameClock.java tools/ClockCheck.java && java -cp /tmp/cl dev.ascii.engine.ClockCheck

TIME: v+=gh, y+=vh (World.java:103–105), g=-9.81 м/с², h=1/60 с. Из покоя за n=600 шагов y=gh²n(n+1)/2=-491.3175 м без пола. Допуск 1e-8 м покрывает округление, но не пропуск шага. 15/30/60/90/120 Гц: по 600 шагов, не замер FPS. При h=5 мс лимит 8 шагов всё ещё теряет время при 15 Гц.
M1: s=max|x|, u=(x/s)/norm(x/s), O(n); нулевые и нечисловые дают нули. Для пары одинаковых максимальных чисел компоненты 1/sqrt(2). Lerp противоположных знаков (1-t)a+tb, t от 0 до 1, O(1). tools/MathEdgeCheck.java.
Источники: https://box2d.org/documentation/md_simulation.html и https://docs.python.org/3/library/pathlib.html
Далее: Android установка и откат, Lua, тёмный framebuffer, UI. Остальные системы UNKNOWN.
