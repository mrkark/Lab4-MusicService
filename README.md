# Лабораторная работа №9: Автоматизированное тестирование надежности Java-приложения и обработка сбоев

**Дисциплина:** ИППРПО  
**Предметная область:** Музыкальный сервис (Music Service)  
**Вариант:** 11  

## Индивидуальное задание (Вариант 11)
- Проверить надежность приложения управления плейлистами и демонстрационного прослушивания.
- Добавить тесты на добавление несуществующего/недоступного трека, превышение максимального количества треков в плейлисте и превышение установленного лимита прослушивания.
- Смоделировать ошибку при получении информации о треке (`FailingTrackMetadataService` / `TrackMetadataException`) и проверить ее регистрацию в логах и метриках.

## Анализ потенциальных точек отказа

| № | Возможная проблема | Причина | Ожидаемая реакция приложения |
|---|--------------------|---------|------------------------------|
| 1 | Некорректные входные данные | `playlistId <= 0`, `trackId <= 0`, `durationMinutes <= 0`, `null` трек/владелец | Отказ до изменения состояния (`IllegalArgumentException` / `false`), лог `WARN`/`ERROR`, рост метрик ошибок |
| 2 | Превышение лимитов | Превышен `music.playlist.max-tracks` или `music.demo.max-listening-minutes` | Операция отклоняется, состояние плейлиста и счетчик минут не меняются |
| 3 | Отсутствующий/недоступный ресурс | Несуществующий плейлист/трек или `available == false` | Понятный отказ, лог `WARN`, рост `music_service_rejections_total{reason="missing_resource"\|"unavailable"}` |
| 4 | Ошибка конфигурации | Отсутствует параметр, нечисловое значение или лимит `<= 0` | `ConfigurationException`, лог `ERROR`, остановка запуска с кодом `1` |
| 5 | Отказ внешней зависимости | Сбой службы получения информации о треке (`TrackMetadataException`) | Исключение перехватывается, логируется `ERROR`, растет `music_service_track_info_errors_total` и `application_errors_total`, состояние сохраняется, последующие операции продолжают работать |

## Реализация проверок и метрик

- **Негативные тесты и анализ граничных значений:** [PlaylistReliabilityTest.java](src/test/java/by/ipprpo/music/service/PlaylistReliabilityTest.java)
- **Моделирование сбоев и восстановления:** [FailureSimulationReliabilityTest.java](src/test/java/by/ipprpo/music/service/FailureSimulationReliabilityTest.java)
- **Моделирование отказа зависимости метаданных трека:** `TrackMetadataService`, `DefaultTrackMetadataService`, `FailingTrackMetadataService`, `TrackMetadataException`
- **Расширенные метрики Micrometer (`/metrics`):**
  - `application_operations_total` — всего операций;
  - `application_operations_success_total` / `application_operations_error_total` — успешные и неуспешные операции;
  - `application_errors_total` — общее число обнаруженных ошибок/исключений;
  - `application_reliability_operations_total{result="success"|"error"}` — счетчик операций по результату;
  - `music_service_track_info_errors_total` — ошибки при получении информации о треке (Вариант 11);
  - `music_service_rejections_total{reason="..."}` — отказы по причинам (`invalid_input`, `limit_exceeded`, `missing_resource`, `duplicate`, `unavailable`, `dependency_failure`, `auth_failed`).
- **Grafana Dashboard:** обновлен файл `grafana_dashboard.json` (добавлены панели №8–10 для ошибок, метаданных трека, соотношения `success`/`error` и причин отказов).

## Этапы Jenkins Pipeline (`Jenkinsfile`)

`Validate Environment` → `Build` → `Static Analysis` → `Test` → **`Reliability Testing` (`mvn test -Preliability-tests`)** → `Package` → `Deploy` → `Run and Verify`.

Если любой тест надежности на этапе `Reliability Testing` завершается с ошибкой, Jenkins останавливает Pipeline и не переходит к `Package`, `Deploy` и `Run and Verify`.

## Ответы на контрольные вопросы

1. **Что такое Reliability и какие характеристики ПО связаны с надежностью?** — Способность ПО стабильно выполнять заданные функции в течение времени. Связанные характеристики: Reliability, Availability, Fault Tolerance, Recoverability, Maintainability.
2. **Чем отличаются Fault, Error и Failure?** — Fault — дефект в коде/настройке; Error — некорректное внутреннее состояние из-за дефекта; Failure — наблюдаемый отказ функции/неверный результат.
3. **Что такое Negative Testing и для чего оно используется?** — Проверка поведения на некорректных, отсутствующих или недопустимых входных данных, чтобы гарантировать отказ без порчи состояния.
4. **Что такое Boundary Value Analysis?** — Тестирование значений на границах допустимого диапазона (`-1`, `0`, `1`, `max`, `max + 1`), где чаще всего скрываются ошибки условий.
5. **Что такое Exception Handling?** — Механизм обнаружения и контролируемой обработки исключительных ситуаций (`try`/`catch`/`throw`) с сохранением целостности данных.
6. **Почему не рекомендуется использовать пустые блоки `catch`?** — Они молча скрывают ошибки и маскируют сбои, затрудняя диагностику и приводя к повреждению состояния.
7. **Что такое Failure Simulation и для чего это используется?** — Контролируемое воспроизведение сбоев (плохая конфигурация, неверные входы, недоступность зависимости) для проверки реакции, логов, метрик и восстановления.
8. **Для чего используется Logging и какие основные уровни логирования существуют?** — Регистрация событий выполнения для диагностики; уровни: `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`.
9. **Чем Metrics отличаются от Logging?** — Логи фиксируют конкретные события и причины, а метрики — агрегированные числовые показатели динамики работы системы.
10. **Для чего используются Micrometer, Prometheus и Grafana?** — Micrometer формирует метрики в Java и отдает их на `/metrics`, Prometheus собирает и хранит временные ряды, Grafana визуализирует их на дашбордах.
11. **Для чего в Jenkins Pipeline добавляется этап Reliability Testing?** — Для автоматического запуска негативных, граничных и отказоустойчивых тестов перед упаковкой и развертыванием, блокируя выпуск дефектной сборки.
