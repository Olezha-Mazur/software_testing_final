# Проверки выпуска «Учебного магазина»

В `starter/` находятся магазин 1.0.0 и тесты итоговой работы. Контракт и отчёт находятся на уровень выше.

## Подготовка

На macOS при нескольких JDK сначала выберите JDK 21 и сверьте обе команды.

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
java -version
mvn -version
```

Из этой папки выполните:

```bash
mvn -B -ntp test-compile
mvn -B -ntp exec:java -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"
java tools/RunChecks.java preflight
```

## Приложение

```bash
mvn compile exec:java -Dexec.mainClass=ru.mts.itmo.finalwork.App
```

Откройте http://127.0.0.1:8080. Для другого порта добавьте
`-Dapp.port=8090`.

## Тесты

В `src/test/java/ru/mts/itmo/finalwork/` реализованы десять обязательных
сценариев и пять дополнительных. API-запросы идут по HTTP, DB-тесты используют
prepared statements к H2, UI-тесты работают в Chromium. TestSupport создаёт
изолированный стенд для каждого исполнения интеграционного сценария.

```bash
mvn test -Dtest=UnitStudentTest
java tools/RunChecks.java full
java tools/RunChecks.java full
java tools/RunChecks.java smoke
java tools/RunChecks.java failure
```

Запускайте два `full` и `smoke` последовательно в одной среде. Ожидается 36
исполнений в каждом `full` с учётом параметризации и трёх проверок среды. В
`smoke` входят API03, DB02 и UI01, всего четыре исполнения. Успешный результат
для этих режимов — код выхода 0, `failed=0`, `skipped=0`, `allure_exit=0`.
Для локальной диагностики `failure` ожидается ненулевой код выхода и ровно одна
ошибка в `EnvironmentTest.pipelineSignal` через свойство `demo.fail`.

RunChecks делает clean, запускает тесты, проверяет ID/пропуски/ошибки, строит
Allure даже после падения, копирует исходные результаты в отдельный каталог
artifacts и возвращает ненулевой код при любой неуспешной проверке. Смотрите
maven.log, allure.log и summary.properties. При ошибке загрузки Allure тестовый
результат сохраняется, а общий прогон не помечается успешным. Bare `mvn test`
полезен для отладки, но сам по себе не проверяет полноту сдачи.

Если Allure HTML отсутствует, проверьте `maven.log`, `allure.log` и
`summary.properties`. Для очистки временных файлов сборки используется `mvn clean`.

## Нагрузка — второй терминал при запущенном приложении

```bash
java tools/LoadProbe.java http://127.0.0.1:8080 100 2
```

Пять прогревочных GET /api/orders исключены из результатов. Затем два пользователя
делают до 100 запросов с паузой 100 мс после каждого ответа. Допустимо 10–200
запросов и 1–4 пользователя; окно измерения ограничено 30 сек, запрос — 3 сек.
Это закрытый профиль, не фиксированные RPS. Исходные длительности/статусы и
summary сохраняются в `artifacts/load_...`. p95 считается nearest-rank по всем
измеренным запросам, включая ошибки. Нарастания нагрузки нет — это один небольшой
уровень. Не используйте для вывода о production-ёмкости или пределе H2.
