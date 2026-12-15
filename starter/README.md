# Проверки выпуска «Учебного магазина»

В `starter/` находятся магазин 1.0.0 и тесты итоговой работы. Контракт,
задание и отчёт находятся на уровень выше.

## Подготовка — до начала 6–8 часов

Нужны JDK 21 и Maven 3.9+ (`java -version`, `mvn -version`). Python, Node.js,
Docker и внешний сервер БД для локальной работы не нужны. Интернет требуется
при первой загрузке зависимостей, Chromium и генератора Allure.

Штатные прогоны подтверждены на macOS 15.7.9 arm64 и Microsoft OpenJDK
21.0.8. В начальной диагностике использовался Maven 3.10.0. В POM закреплены
Playwright Java 1.56.0, H2 2.3.232 и Allure 2.29.0. Комплект содержит успешные
preflight, два full, smoke и CSV нагрузочного эксперимента. Ссылки на результаты
приведены в итоговом отчёте. Запускайте команды ниже в среде с доступом к
зависимостям и localhost.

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

Linux: вместо `install chromium` используется `install --with-deps chromium`;
системные пакеты устанавливает преподаватель/администратор заранее. CLI берётся
из закреплённого Playwright 1.56.0 в pom.xml. Не устанавливайте произвольную
другую версию через npm. Версии остальных библиотек также закреплены в POM.

Preflight должен выполнить три технические проверки без пропусков и построить
Allure. Откройте `artifacts/preflight_.../summary.properties`, а отчёт — командой
`mvn allure:serve` (остановка Ctrl+C). HTML-артефакт также сохраняется в
`artifacts/preflight_.../site/allure-maven-plugin/`. Просмотр отчёта может требовать
локального HTTP-сервера; готовая команда serve предусмотрена плагином.

## Приложение

```bash
mvn compile exec:java -Dexec.mainClass=ru.mts.itmo.finalwork.App
```

Откройте http://127.0.0.1:8080. Остановка — Ctrl+C. Для другого порта добавьте
`-Dapp.port=8090`. Приложение доступно только с этого компьютера. H2 находится
в памяти: перезапуск очищает заказы. В каждой автоматической проверке TestSupport
поднимает собственный сервер на случайном порту и новую БД; ручной процесс не нужен.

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

## CI

Поместите содержимое starter в корень своего учебного репозитория GitLab,
включая `.gitlab-ci.yml`. Преподаватель должен заранее выдать рабочий runner,
поддерживающий контейнер Maven/JDK 21 и установку Chromium в job. Pipeline
использует тот же RunChecks. Для сдачи выполните на одном SHA отдельные pipeline
с `CHECK_MODE=failure` и `CHECK_MODE=full`, завершив обычный прогон успешно.
В GitLab откройте **Build → Pipelines → New pipeline**, выберите ветку со
сдаваемым SHA и задайте `CHECK_MODE`. Сохраните полный SHA, URL job `checks`
и скачанный архив артефактов каждого запуска. Для красного прогона подтвердите
по JUnit XML, что падение произошло в `EnvironmentTest.pipelineSignal`.

Локальный RunChecks подтверждает команды и сохранение файлов, а не факт работы
GitLab runner. При timeout/отмене загрузка артефактов не гарантируется. Если
ошибка произошла в before_script, до тестов, это проблема подготовки среды,
а не демонстрация падения теста.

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

## Источники и особенности среды

- [Playwright Java: установка](https://playwright.dev/java/docs/intro)
- [Playwright: CI](https://playwright.dev/java/docs/ci)
- [GitLab: artifacts](https://docs.gitlab.com/ci/yaml/#artifactswhen)

Необязательные переменные для администратора: PLAYWRIGHT_BROWSERS_PATH — место
установки браузера; WORKSHOP_MAVEN_REPO — изолированный Maven-кэш для RunChecks;
WORKSHOP_BROWSER — явный executable только для диагностики совместимости.
Стандартный проверяемый маршрут использует браузер закреплённой версии без
WORKSHOP_BROWSER. Не применяйте настройки этих переменных глобально.
