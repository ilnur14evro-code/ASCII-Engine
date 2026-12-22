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

### AI-003 · транспорт
Явная привязка к InferenceService (:inference), Messenger, постоянный replyTo одного владельца до CLOSE. Bundle requestId: положительный long, для OPEN и CHECK строго возрастает. OPEN инициализирует llama без весов. CHECK arg1=1..16384 проверяет обратимость FP16 через ggml. CANCEL с тем же ID не создаёт второго ответа, прерывает CHECK между проходами; инициализация llama не прерываема внутри вызова, после отмены освобождается. CLOSE ставит освобождение после worker. Ответ what исходной команды, requestId и status; потеря Binder завершает задачу без повтора. Указатель или идентификатор native-сессии не пересекает IPC.

### AI-004
После OPEN: LOAD=5 с modelId (нижний hex SHA256, только уже доверенный файл files/ai/models/<id>), UNLOAD=6 без пути. Один контекст, до 2048 токенов, 2 CPU-потока. Прогноз: длина + 12,5% + 512 МиБ + 4 × слои × ширина × токены; резерв max(порог Android,384 МиБ). Это эвристика, не гарантия. LOW_MEMORY, UNSUPPORTED_MODEL либо CHECK_FAILED. AsciiMemory пишет PSS до и после, не пик. Импорт и установление доверия не входят в этап.

### AI-008
GENERATE=8: requestId, prompt (одна реплика UTF-8 до 32768 байт), arg1=лимит токенов 1..2048 в пределах контекста. CHUNK=9 text, METRICS=10 tokens, tokensPerSecond (включая prefill), reason EOS/LIMIT/CANCELLED/ERROR; затем статус 8. CANCEL с тем же id. Greedy, новый KV на каждый запрос, Qwen35 без thinking, остальные встроенный шаблон llama.cpp или сырой текст при отсутствии шаблона. Последовательность <| во входе запрещена.

### AI-009
ChatActivity: внутренний Intent projects (ArrayList<String> имён каталогов) и project (текущий или пустая строка). Таблицы assistant.db chats/turns приватны. Отправляется одна реплика, лимит 512. Повтор добавляет вариант ответа. Markdown: заголовки, жирный, строчный и блочный код. История не передаётся модели.

### AI-010
LOAD generation int[10]: temperature ×100, K, P %, Min-P %, repeat ×100 (64 последних выходных токена), контекст, лимит GENERATE.arg1, CPU, batch, thinking Qwen35. Значения проверяются Java и JNI. При нулевой температуре greedy после штрафа. По умолчанию Код. Верхняя граница контекста 2048 и не выше обученного, пакет ограничен контекстом. Настройки применяются в следующем сеансе чата.
