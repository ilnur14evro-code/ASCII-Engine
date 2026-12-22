# Контракты и источники API
## Существующие точки
GameView.java: graphics.pixel(x,y[,color]), scene.load(path), scene.ground(enabled[,seed]), scene.light(value), scene.fog(distance). Для fog нижняя граница 1, для light диапазон 0..2. Не выводить остальные сигнатуры из имён. AI-017 должен сопоставлять регистрации LuaRuntime.bind, включая делегированные, с тестовым реестром, версиями, аргументами и примерами; неизвестное помечать недоступным.
ProjectCompiler.check(root) → Result.errors, compiled, cached, ok(); build(root,output,packages). Пути подставляет приложение.

## Проект интерфейсов, ещё не реализовано
- Backend: capabilities → ABI, архитектуры и ограничения; load(modelId, config) → sessionId; generate(sessionId, requestId, messages, budget) → chunk(seq, UTF-8 bytes)* и ровно одно done/error/cancelled. cancel(requestId) и close(sessionId) идемпотентны. Не передавать указатели в UI. При отмене дождаться выхода decode до освобождения контекста и модели.
- Состояния: EMPTY → LOADING → READY → GENERATING → READY → CLOSING → EMPTY. Сбой освобождает частичные ресурсы; просроченные события отбрасываются по поколению сессии.
- Формат запроса модели v1: {"v":1,"id":"r1","tool":"read","args":{"path":"main.lua","line":1,"count":40}}. Результат: id, ok, data либо error.code, truncated, sha256 при чтении. Только завершённое структурированное сообщение, не фрагменты чата или рассуждений.
- Разрешения выдаёт хост: list/read/search; propose/create/patch; check/test/build. Подтверждение, применение и откат контролирует хост. Никаких shell, URL, произвольных URI, абсолютных путей, .., симлинков или доступа к соседним проектам. Проверять каждый компонент под блокировкой, неизвестные поля, повтор ID и превышение квот отклонять. Текст файлов не меняет политику.
- Изменение: относительный путь, ожидаемый SHA-256 либо MUST_NOT_EXIST, точный диапазон и текст. Валидация всех исходников и версии буфера → долговечный журнал PREPARED с оригиналами и отметками новых файлов → проверка копии → замена → COMMITTED. При сбое до COMMITTED восстановить весь набор до открытия проекта. Откат не затирает более поздние правки без разрешения. Индекс инвалидировать после обеих операций.
- Коды: DENIED, INVALID_REQUEST, CONFLICT, NO_SPACE, UNSUPPORTED_MODEL, LOW_MEMORY, THERMAL, CANCELLED, TIMEOUT, CHECK_FAILED. UI переводит коды на русский; не возвращать системные пути.
