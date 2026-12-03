# Готовые компоненты Java

## Этап 1. Расписание и проверка

| Компонент | Как использовать |
|---|---|
| [Gen.java](../student-java/tools/Gen.java) | Команда `student-java/gen.sh` из `lab3` создаёт расписание на восемь дней, включая день 7 для пересадок. [Контрольная сумма расписания](../README.md) |
| [Schedule.java](../student-java/src/lab3/Schedule.java) | Откройте расписание один раз через `Schedule.open(path)`. Метод `flight(id)` возвращает рейс, а `from(id)`, `dep(id)` и `price(id)` позволяют читать поля по отдельности. Индексы для поиска постройте до обработки запросов. |
| [queries.txt](../data/queries.txt) | Читайте по одному запросу из строки. Например, `DYX CDG 1` задаёт аэропорты вылета и назначения и день вылета первого рейса. |
| [Stage1Check.java](../student-java/tools/Stage1Check.java) | Сохраните вывод своей программы в `my-output.txt` в корне проекта. Оттуда запустите `student-java/check.sh my-output.txt`. Проверка сравнит число маршрутов и топ-10 с [эталоном](../data/expected-stage1.txt). Поле времени `ms` на оценку не влияет. |

## Этап 2. От вызова стенда до ответа

| Компонент | Как использовать |
|---|---|
| [Harness.java](../student-java/src/lab3/Harness.java) | Стенд запускает поиски из [searches.txt](../data/searches.txt) с заданной частотой, проверяет ответы и печатает метрики. Выберите свою реализацию параметром `--impl`. |
| [Aggregator.java](../student-java/src/lab3/Aggregator.java) и [StudentAggregator.java](../student-java/src/lab3/StudentAggregator.java) | Первый файл задаёт контракт, второй содержит заготовку реализации. Стенд создаёт агрегатор через публичный конструктор с `Kit`. В `search` запустите работу и сразу верните future, чтобы стенд мог начать следующий поиск. В `close()` остановите свои потоки. |
| [Kit.java](../student-java/src/lab3/Kit.java) | Получите клиент через `kit.client()`, лимит авиакомпании через `kit.limit(airline)`, а настройки из `--opt` через методы вроде `kit.intOption("pool", 200)`. |
| [Search.java](../student-java/src/lab3/Search.java) | Возьмите маршруты из `routes()`. Передавайте `id()` в каждый запрос цен. Метод `remaining()` возвращает оставшееся время до дедлайна как `Duration`. |
| [Flight.java](../student-java/src/lab3/Flight.java) и [PriceKey.java](../student-java/src/lab3/PriceKey.java) | Для каждого рейса получите ключ через `flight.priceKey()`. Если несколько рейсов одного поиска дали одинаковый ключ, используйте для них один ответ клиента. |
| [AirlineClient.java](../student-java/src/lab3/AirlineClient.java), [PriceCall.java](../student-java/src/lab3/PriceCall.java) и [PriceResult.java](../student-java/src/lab3/PriceResult.java) | Клиент запрашивает цены, `PriceResult` содержит результат вызова, а `PriceCall` позволяет дождаться или отменить асинхронный запрос. Порядок вызовов разобран в [описании мока](airline-mock.md). |
| [Answer.java](../student-java/src/lab3/Answer.java) | Передайте в `Answer.of(search, results)` по одному результату на маршрут в исходном порядке. Метод сохранит порядок в `routes()`, а в `top()` вернёт индексы до десяти самых дешёвых доступных маршрутов. |

Когда реализация готова, [запустите сервер и стенд](stage-2.md#как-запустить-стенд).
