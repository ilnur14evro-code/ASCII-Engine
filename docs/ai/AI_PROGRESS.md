# Состояние AI
22.12.2026 · main · исходный срез 84b5917d0412c8a18a7ab66e6db38914d8f39f29
- AI-001 IMPLEMENTED (только документация): статический разбор сборки, манифеста, файлов, редактора, Lua и привязок; выбран SHA backend. Проверка исходников не означает запуск.
- AI-002…AI-028 NOT_STARTED. Следующий разрешаемый отдельно этап: AI-002. Код, зависимости, CI и веса не менялись. Сборка и тестирование устройства не проводились.
- Открыто: API 26 против примера 28, совместимость NDK/CMake и 16 КиБ (002); фактическая загрузка Q4_K_M и запас памяти (004/008); отсутствие INTERNET (007); конфликт отложенного сохранения (014/024); эвристики Lua не гарантируют изоляцию (023/027).
- При продолжении читать только нужные разделы и изменённые точки интеграции. Каждый этап отдельным коммитом; фиксировать статус, проверки, ограничения и ссылку на предыдущий коммит. Не начинать следующий без поручения.

## Уточнение AI-001 · 22.12.2026
Расширена AI_ROADMAP: 6 блоков, 28 этапов с критериями и проверками, сценарий из 14 шагов. Обязательные APK: 004, 008, 015, 021, 025, 028; сохранён также рубеж 010 из AI_TESTING. Приватный .ai/ привязан к ID проекта вне игрового дерева. Основное устройство — Samsung Galaxy S26. Изменена только документация; код, APK и физические тесты не выполнялись. AI-002…028 остаются NOT_STARTED.

## AI-002 · IMPLEMENTED, приёмка ожидает CI
База 3619e22138bc517741fc6ecffe400405fa101945. Gitlink third_party/llama.cpp @ c755a7284fb3ac631a8b8c551a269f5bfc195435; после клонирования выполнить git submodule update --init third_party/llama.cpp. Проверены опции upstream и MIT LICENSE; копия в assets/licenses. Выбраны NDK 28.2.13676358 и CMake 3.31.6 для проверки. CPU ARM64, базовый NEON без глобального -march, repack, отдельные shared targets. Другие ABI оставляют только ascii.
Локально NDK отсутствует. Маркер [ai-native] в сообщении push выбирает проверку native вместо APK и публикации. До приёмки подтвердить сборку API 26, ELF AArch64, выравнивание 16 КиБ, зависимости, уведомления безопасности и лицензии транзитивных компонентов. AI-003 не начат.

### AI-002 · повторная проверка
Run 51093969849 остановился до CMake: setup-android запросил отсутствующий пакет tools. Используем SDK runner и явные версии NDK/CMake с JDK 17. Запрещена цель ggml-rpc (см. https://github.com/ggml-org/llama.cpp/security/advisories). Наличие исправлений GGUF не подтверждено. До зелёного native и проверки лицензий этап не принят.

### AI-002 · проверка зависимостей a94e014
[Native 51095342321](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51095342321): checkout, Java и SDK успешны, статус native на момент записи: in_progress. Текст MIT в assets совпал с LICENSE закреплённого upstream (1078 символов). Проверены правила линковки CPU, см. AI_TESTING. До сверки фактических DT_NEEDED и уведомлений поставляемых библиотек приёмка открыта. Не перезапускать эту сборку из-за изменений документации. AI-003 не начат.

### AI-002 · TESTED (native) · 22.12.2026
[Run 51095342321](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51095342321/job/157775900301) SUCCESS на a94e014; f7ab0ab меняет только документацию. Все 81 шага Ninja завершены, пять ELF прошли ARM64 и 16 КиБ. DT_NEEDED сверены в AI_TESTING. NDK 28.2.13676358 и CMake 3.31.6 подтверждены для отдельной сборки API 26. APK и устройство не проверялись. На AI-004 сверить упаковку libc++_shared и уведомления NDK. Следующий AI-003 NOT_STARTED.

### AI-003 · IMPLEMENTED, ожидает проверок
База 6fceb8c. Приватный Messenger-сервис, JNI llama/ggml, последовательный worker, атомарная отмена и диагностика FP16. Native CI теперь сверяет javac -h с ELF. На Android проверить отмену CHECK(16384), отзывчивость UI, смерть клиента, повторное закрытие и устаревшие ID. APK не собирали. AI-004 не начат.

### AI-003 · проверка жизненного цикла
Добавлен отдельный host JNI CI с реальным llama.cpp, без APK и повторной ARM64-сборки. Статус ARM64 51096620505 при записи: in_progress. Результат host и отзывчивость Android UI пока не подтверждены. AI-004 не начат.

### AI-003 · TESTED (host + ARM64 build)
Run 51096620505: 83/83, javac Android 35, все пять экспортов JNI подтверждены. Run 51097001711 (add501e), lifecycle: SUCCESS — отмена, конфликт владения, двойное закрытие и устаревшие дескрипторы прошли JVM -Xcheck:jni. Не повторять ARM64 без изменения кода. Android UI и Binder требуют отдельной проверки на устройстве. AI-004 не начат.

### AI-004 · IMPLEMENTED, приёмка открыта
Приватный LOAD/UNLOAD, metadata no_alloc, оценка RAM, mmap, проверка тензоров и RAII. Контрольный push запускает APK и lifecycle. Внести SHA исходников и APK из Record checkpoint hashes. Требуются реальная модель, повторные циклы, пик PSS и проверки устройства. AI-005 не начат.

### AI-004 · CHECK_PENDING · цикл 1
Сбои 51097919622 и 51097975013: обращение к устаревшему use_mmap. Исправлен bridge под c755a728, без смены версий. Новый push [ai-checkpoint] проверяет APK и lifecycle. Требуется подтвердить оба задания, SHA APK и публикацию. AI-005 не начат.

### AI-004 · APK PASS, GGUF CHECK_PENDING
[51098964847](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51098964847): lifecycle, apk, publish SUCCESS. Исходники 9ef57bae811ee315c4b78aa0e85179634a2f6bc6. ASCIIEngine-debug.apk SHA-256 4d2b4b0e1b1cdd9d1862d9c9a4f229a0b5450ff11397511269c3d498fb61ea13. Предыдущий lifecycle запускался без аргумента, поэтому три открытия не выполнялись. Теперь обязательный файл в CI. Без повторной APK-сборки. Приёмка после результата lifecycle; Android PSS и Qwen отдельно.

### AI-004 · [51106979663](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51106979663)
CHECK_PENDING
Добавлен tools/jni/android_pss.py для замеров отдельного процесса. Android и Qwen не проверены. Не повторять APK для изменения инструментов. AI-005 не начат.

### AI-004 · CHECK_PENDING · разделение режимов GGUF
51106979663: отказ на обрезанном файле ожидаем; затем SIGABRT на валидной модели в llama-model.cpp:2103 (c755a728), mmap несовместим с no_alloc при отображении CPU-буферов. Для пробы установлен NONE, для весов после проверки бюджета восстановлен MMAP при поддержке. APK 9ef57ba содержит этот дефект. Повторный [ai-checkpoint]: проверить три пары PSS, JNI lifecycle OK, Gradle и новый SHA-256 APK. AI-005 не начат.

### AI-004 · TESTED · [51107847239](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51107847239)
Контрольные lifecycle, apk и publish успешны. Исходники 08dd5e66c479576908c7d96e7c725e57b507df17. ASCIIEngine-debug.apk SHA-256 0b4fa77a68c80fdc59cf238ba49184b21a164405dbb0e4f317173b93a3d85443. Загрузка и выгрузка GGUF приняты на host, не VERIFIED_ON_DEVICE. Следующий AI-005 не начат.

### AI-005 · IMPLEMENTED · CHECK_PENDING
Настройки → Импорт модели GGUF. Приватный процесс :modelimport, SAF, поток, SHA-256, native probe без загрузки весов. Проверить [jni-test] и реальный SAF. AI-006 не начат.

### AI-005 · TESTED (host) · [51109625392](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51109625392)
Версия 1c9b1832a6eb64956657b40ea28e4df599ec811f: lifecycle SUCCESS, транспорт и JNI проверены отдельно. Не VERIFIED_ON_DEVICE: нужен реальный SAF с GGUF >4 ГБ. AI-006 не начат.

### AI-006 · IMPLEMENTED · CHECK_PENDING
Настройки → Модели ИИ. Список GGUF, память, смена через UNLOAD → LOAD, DELETE=7 сериализован в сервисе с запретом активной модели. Выбор по умолчанию, псевдоним и подтверждение загрузки сохраняются. Сессия ограничена экраном. AI-007 не начат.

### AI-006 · TESTED (host) · [51111986294](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51111986294)
Версия e70a28dbbc8be0591f2b6651b0c45008d8c12366: компиляция менеджера и сервиса, MetadataTest и JNI lifecycle прошли. Проверка Android остаётся открытой. AI-007 не начат.

### AI-007 · IMPLEMENTED · CHECK_PENDING
Модели ИИ → Скачать GGUF. Прямой HTTPS или публичный Hub, один файл, приватный :download dataSync, пауза и ручное продолжение после обрыва. Без сильного ETag и эталона или при HTTP 200 вместо 206 загрузка начинается заново. Права INTERNET и foreground service, локальный запуск сети не требует. AI-008 не начат.

### AI-007 · TESTED (host) · [51114485928](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51114485928)
5d8cd38: Transfer checks OK, JNI lifecycle OK. Проверены отдельные функции, не весь сценарий скачивания. Проверка Android открыта. AI-008 не начат.

### AI-008 · IMPLEMENTED · CHECK_PENDING
JNI decode, поток UTF-8, остановка, метрики, Messenger. Контрольная сборка [ai-checkpoint] запрошена; SHA и результат внести после завершения. AI-009 не начат.

### AI-008 · контрольная сборка SUCCESS · EOS CHECK_PENDING
[51116444612](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51116444612): apk, publish, lifecycle SUCCESS. Исходники 5c69eb0b18c0632ffe16754b6e1271415ec91596. ASCIIEngine-debug.apk SHA-256 f7ba6d813b74fb37d21e9eb1d07ce895eef1cf70018a5f49edbff92b20bda793. Добавлена отдельная проверка EOS без повторной сборки APK. AI-009 не начат.

### AI-008 · CHECK_PENDING · расширена проверка отмены
[EOS 51119153792](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51119153792). Сверен однорепличный шаблон без thinking. Реальное устройство не проверено. AI-009 не начат.

### AI-008 · TESTED (host) · [51119489170](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51119489170)
d307bbe: EOS OK, JNI lifecycle OK. Отмена в ходе выдачи прошла. Контрольный APK 5c69eb0 не пересобирался: менялись тесты и документы. AI-009 не начат.

### AI-009 · IMPLEMENTED · CHECK_PENDING
Главная → ИИ-ассистент. SQLite по проектам, сохранение сессии при смене конфигурации, Markdown, Lua, копирование, отмена и повтор. Используется модель по умолчанию; история локальная, контекст AI-019 не включён. AI-010 не начат.

### AI-009 · TESTED (host) · [51121702068](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51121702068)
41a7684: Chat code extraction OK, JNI lifecycle OK. Отдельно проверены SQL-запросы истории. Пересоздание экрана на Android не подтверждено. AI-010 не начат.

### AI-010 · IMPLEMENTED · CHECK_PENDING
Главная → Настройки генерации ИИ. Четыре независимых профиля, снимок при входе в чат, настройки LOAD → JNI. CPU, GPU выключен. Контрольная сборка запрошена, SHA APK и результаты ожидаются. AI-011 не начат.

### AI-010 · CHECK_PENDING · исправление ABI вызова
51124381337: сборки остановились из-за пропущенного n_vocab. Передан размер словаря текущей модели. Повторный checkpoint запрошен. AI-011 не начат.

### AI-010 · CHECK_PENDING
[51125317503](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51125317503): Generation profiles OK, JNI lifecycle OK (включая configure и EOS). lintDebug: единственная ошибка WrongConstant в GenerationDialog исправлена именованной константой VERTICAL без отключения lint. 37 предупреждений. Требуется повторный результат APK и SHA-256; устройство не проверено. AI-011 не начат.

### AI-010 · CHECK_PENDING
[Контрольный запуск de5a1c3](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51126270958). Дополнены только тесты границ и восстановления профилей. APK повторно не запрашивался. AI-011 не начат.

### AI-010 · CHECK_PENDING · [51126270958](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51126270958)
Контрольный APK и публикация SUCCESS. Исходники de5a1c3f0426fc6e363a63746df733b930875bf0. SHA-256 APK 3a6980faf6cd5862d2f6e8a5d2e97b4a572c74cb629b4f25d6d70f8b7a4dfe05. lifecycle: in_progress. AI-011 не начат.

### AI-010 · TESTED (host) · [51126998717](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51126998717)
Контрольный запуск 51126270958 завершён: lifecycle, apk, publish SUCCESS. Повторный host-прогон 7331431 успешен. AI-011 не начат.

### AI-011 · IMPLEMENTED · CHECK_PENDING
ToolRegistry: два входа, схемы, права, журнал, защита от повтора, SHA-256. Ограничение генерации на уровне sampler пока не подключено. AI-012 не начат.

### AI-011 · IMPLEMENTED · CHECK_PENDING
Реестр проверен 51133639385. Подключены GBNF и явный /tool через чат, исполнение только после EOS. Проверка нового JNI ожидается. AI-012 не начат.

### AI-011 · CHECK_PENDING
51134789254: ToolRegistry OK. Lifecycle:94 вернул -1 после преждевременного unload на строке 89. Выгрузка перенесена после проверки GBNF, ожидания теста сохранены. Повторный host-прогон запрошен. AI-012 не начат.

### AI-011 · TESTED (host) · [51135950342](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51135950342)
45b509e: ToolRegistry OK, Tool grammar OK, JNI lifecycle OK. Готовность подтверждена на хосте. AI-012 не начат.

### AI-012 · IMPLEMENTED · CHECK_PENDING
Семь инструментов чтения в /tool, область пересоздаётся при выборе проекта. Локальный поиск без индекса. AI-013 не начат.

### AI-012 · TESTED (host) · [51137607639](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51137607639)
d9fa1a0: ToolRegistry OK, JNI lifecycle OK. Все семь операций чтения проверены на хосте. AI-013 не начат.

### AI-013 · IMPLEMENTED · CHECK_PENDING
ProjectHistory: полные точки, контроль SHA-256, восстановление файла и дерева, вытеснение по квоте. Тесты запрошены. AI-014 не начат.

### AI-013 · TESTED (ядро) · интеграция CHECK_PENDING
[51138790601](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51138790601): History OK. Main запускает фоновое восстановление до доступа к проектам. Проверка нового пути запуска ожидается. AI-014 не начат.

### AI-013 · TESTED (host) · [51140194906](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51140194906)
9927222: History OK. Подтверждена проверка recoverAll на JVM. AI-014 не начат.

### AI-014 · IMPLEMENTED · CHECK_PENDING
Семь операций через /tool, ручное разрешение каждой записи, контроль версии и ProjectHistory. AI-015 не начат.

### AI-014 · TESTED (host) · [51141522223](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51141522223)
8aa9644: Edit OK, History OK, ToolRegistry OK. Пройдены критерии JVM для семи операций. AI-015 не начат.

### AI-015 · CHECK_PENDING
apply_patch и undo_patch, цветной просмотр. Запрошен контрольный APK. AI-016 не начат.

### AI-015 · TESTED (host) · [51144282507](https://github.com/ilnur14evro-code/ASCII-Engine/actions/runs/51144282507)
Исходники 772aa08c8ee36811464026c8b996aa7e2d7c37fc. lifecycle: Patch OK, apk и publish успешны. ASCIIEngine-debug.apk SHA-256: 573e16a1b5c5e7003798667a49d5dcbbc984e02cf5652dbca04094b1a1d225d8.
AI-016 не начат.
