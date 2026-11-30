> **Русская редакция.** Это снимок репозитория на момент перевода. Актуальная
> версия — английская [`main`](https://github.com/b1sted/java-below-bytecode).
> Issues и pull requests ведутся в `main`.

<h3 align="center">Java below bytecode</h3>

<p align="center">
    <strong>
    Насколько близко к процессору можно подобраться на OpenJDK 27:<br>
    off-heap, AVX2 и сырые опкоды x86-64.
    </strong>
</p>

<p align="center">
    <a href="https://github.com/b1sted/java-below-bytecode/actions/workflows/ci.yml">
        <img src="https://img.shields.io/github/actions/workflow/status/b1sted/java-below-bytecode/ci.yml?style=flat-square&label=CI" alt="CI">
    </a>
    <a href="https://basted.ru/blog/java-below-bytecode">
        <img src="https://img.shields.io/badge/Статья-basted.ru-3B82F6?style=flat-square" alt="Статья">
    </a>
    <a href="#лицензии">
        <img src="https://img.shields.io/badge/Код-PolyForm--Noncommercial--1.0.0-yellow?style=flat-square" alt="Лицензия кода">
    </a>
    <a href="LICENSE-CONTENT">
        <img src="https://img.shields.io/badge/Контент-CC%20BY--NC%204.0-lightgrey?style=flat-square" alt="Лицензия контента">
    </a>
</p>

<p align="center">
    <a href="#о-статье">О статье</a> •
    <a href="#ключевые-результаты">Ключевые результаты</a> •
    <a href="#что-измеряется">Что измеряется</a> •
    <a href="#структура-репозитория">Структура</a> •
    <a href="#сборка-и-тесты">Сборка</a> •
    <a href="#запуск-бенчмарков">Запуск</a> •
    <a href="#эталонные-измерения">Измерения</a> •
    <a href="#лицензии">Лицензии</a>
</p>

<hr>

Репозиторий с исходниками, эталонными замерами, JIT-ассемблером и графиками к статье
[«Java 27 на голом железе: off-heap, AVX2 и сырые опкоды x86-64»](https://basted.ru/blog/java-below-bytecode).

<p align="center">
  <img src="plots/fig3_vector_cosine.png" alt="Косинусное сходство на AVX2" width="760">
  <br>
  <em>Косинусное сходство для 1536 float: скалярный цикл C2 против Vector API на AVX2.</em>
</p>

## О статье

В статье последовательно снимаются три слоя абстракции, которые отделяют Java-код от процессора:

1. **Память** — управляемая куча и сборщик мусора.
2. **Вычисления** — байт-код и правила языка, ограничивающие SIMD.
3. **Исполнение** — виртуальная машина, изолирующая код от системных вызовов и машинных инструкций.

Каждый шаг измеряется на OpenJDK 27 (`27+35-2325`) с помощью JMH, а выводы проверяются по машинному коду, который генерирует JIT-компилятор C2. Репозиторий содержит всё необходимое для повторения эксперимента: исходники бенчмарков, конфигурацию сборки, сырые логи, дампы ассемблера и скрипты построения графиков.

## Ключевые результаты

- **«Медленная» запись через FFM API — это миф.** На полном цикле «выделить 32 МБ → записать → освободить» `Arena.ofConfined` проигрывает `sun.misc.Unsafe` в **1.83×**, потому что обязан занулить память. На записи в уже выделенный буфер скорость равна **1.00×**.
- **`Arena.ofShared()` на чтении не медленнее `ofConfined()` и `global()`.** Все три арены показали **~5.13 мс** на миллионе случайных 32-байтных структур против **3.47 мс** у `Unsafe`: **+48%** даёт обязательная проверка границ при непредсказуемом доступе.
- **Vector API на AVX2 ускоряет косинусное сходство в 10.70×** — и почти не теряет скорость (**10.29×**) при чтении напрямую из `MemorySegment` без копирования в `float[]`.
- **Сырые опкоды x86-64 исполняются из чистой Java** через `mmap` + `mprotect` + FFM `Linker`. Опция `Linker.Option.critical(false)` ускоряет переход через границу JVM в **3.12×**: с **5.40** до **1.73 нс**.
- **Java по умолчанию надёжно изолирует железо**, но при явном снятии предохранителей позволяет думать категориями C: от зануления страниц памяти до 4-тактовой задержки FMA-конвейера.

## Что измеряется

| Класс | Сценарий | Что проверяется |
| :--- | :--- | :--- |
| `OffHeapBenchmark` | Аллокация, линейная запись и случайное чтение 1 млн структур по 32 байта | Цена обязательного зануления в `Arena.allocate` и проверок границ `MemorySegment` против `sun.misc.Unsafe` |
| `VectorBenchmark` | Косинусное сходство векторов размерности 1536 `float` | Скалярный цикл C2, Vector API с одним и двумя аккумуляторами, heap и off-heap |
| `MachineCodeBenchmark` | Сложение двух `int` | Стоимость обычного Java-вызова и перехода в нативный код через FFM `Linker` |
| `MachineCodeDemo` | Мини-JIT на 5 байтах x86-64 | Выделение RW-страницы, запись опкодов, перевод в RX по правилу W^X и вызов как функции |

Все замеры сделаны в однопоточном режиме. Для каждого бенчмарка выполняются 5 прогревов по 1 с, 10 замеров по 1 с и 2 форка; фиксируется среднее время операции.

## Структура репозитория

```text
.
├── src/
│   ├── main/java/ru/b1sted/
│   │   ├── OffHeapBenchmark.java       # Unsafe против Arena.ofConfined / ofShared / global
│   │   ├── VectorBenchmark.java        # косинусное сходство: скаляр, AVX2, 2× развёртка
│   │   ├── MachineCodeBenchmark.java   # цена перехода JVM → нативный код
│   │   ├── MachineCodeDemo.java        # мини-JIT: mmap → W^X → вызов страницы
│   │   └── BenchmarkRunner.java        # точка входа JMH для запуска из IDE
│   └── test/java/ru/b1sted/            # дымовые проверки корректности
├── scripts/
│   ├── run-benchmarks.sh               # запуск JMH с нужными флагами
│   ├── plot_benchmarks.py              # графики в PDF, EPS, SVG и PNG 600 DPI
│   ├── jit_extract.py                  # вырезание C2-ассемблера из сырых логов
│   └── requirements.txt                # зафиксированные версии Python-зависимостей
├── results/
│   ├── hardware.txt                    # конфигурация стенда
│   ├── jmh/                            # сырые логи JMH
│   ├── jit/                            # полные и сокращённые дампы JIT-ассемблера
│   └── profiles/                       # вывод JMH perfasm
├── plots/                              # рисунки статьи в четырёх форматах
├── .github/
│   ├── workflows/ci.yml                # сборка, тесты и дымовой прогон JMH
│   └── dependabot.yml                  # обновление Maven- и GitHub Actions-зависимостей
├── pom.xml
├── mvnw, mvnw.cmd                      # Maven Wrapper 3.9.16
├── LICENSE                             # PolyForm Noncommercial 1.0.0 (код)
└── LICENSE-CONTENT                     # CC BY-NC 4.0 (тексты, графики, результаты)
```

## Требования

- **OpenJDK 27** или новее. Эталонные замеры получены на `27+35-2325`.
- **Linux x86-64** для `MachineCodeDemo` и `MachineCodeBenchmark`: мини-JIT использует System V AMD64 ABI и системные вызовы `mmap`/`mprotect`.
- **Maven 3.9+** или Maven Wrapper из репозитория. Отдельно устанавливать Maven не нужно.
- **Python 3.11+** для построения графиков. Версии `matplotlib` и `numpy` зафиксированы в `scripts/requirements.txt`.
- **Процессор с AVX2** для воспроизведения чисел векторного бенчмарка. Код соберётся и запустится и без AVX2: Vector API выберет доступный векторный вид, но абсолютные значения будут другими.

## Сборка и тесты

```bash
./mvnw verify
```

Команда собирает проект, запускает дымовые тесты и создаёт `target/benchmarks.jar` — исполняемый JMH-архив со всеми зависимостями. Maven Wrapper сам скачает Maven 3.9.16; нужен только активный JDK 27.

Проверить версию Java:

```bash
java -version
# openjdk version "27" 2026-09-15
```

Тесты проверяют три вещи: все векторные варианты косинусного сходства совпадают со скалярным, `Arena.ofConfined().allocate(...)` возвращает занулённую память, а мини-JIT действительно исполняет опкоды и возвращает `42`.

## Запуск бенчмарков

Скрипт `scripts/run-benchmarks.sh` подставляет флаги, без которых не работают отдельные бенчмарки:

- `--add-modules jdk.incubator.vector` — Vector API;
- `--enable-native-access=ALL-UNNAMED` — FFM `Linker`;
- `--sun-misc-unsafe-memory-access=allow` — сравнение с `sun.misc.Unsafe`.

Полный прогон:

```bash
./scripts/run-benchmarks.sh
```

Отдельные группы:

```bash
./scripts/run-benchmarks.sh OffHeapBenchmark
./scripts/run-benchmarks.sh VectorBenchmark
./scripts/run-benchmarks.sh MachineCodeBenchmark
```

Любые аргументы после имени бенчмарка передаются JMH:

```bash
./scripts/run-benchmarks.sh VectorBenchmark -f 1 -wi 3 -i 5
```

Без скрипта JMH-архив запускается так:

```bash
java --add-modules jdk.incubator.vector \
     --enable-native-access=ALL-UNNAMED \
     --sun-misc-unsafe-memory-access=allow \
     -jar target/benchmarks.jar
```

### Мини-JIT: сырые опкоды x86-64

```bash
java --enable-native-access=ALL-UNNAMED \
     -cp target/classes ru.b1sted.MachineCodeDemo
```

Ожидаемый вывод:

```text
Address: 0x7f368d3b0000 | Result from x86-64 opcodes: 42
```

Демонстрация выделяет страницу через `mmap` с правами RW, записывает пять байт `89 F8 01 F0 C3` (`mov eax, edi; add eax, esi; ret`), переводит страницу в RX через `mprotect` и вызывает её как нативную функцию через `Linker.downcallHandle`. На ARM64 и macOS потребовались бы явный сброс кэша инструкций, `MAP_JIT` и `pthread_jit_write_protect_np`; в жёстко настроенном SELinux/W^X-окружении `mprotect(..., PROT_EXEC)` на анонимную память может быть запрещён политикой `execmem`.

## Эталонные измерения

Эталонный стенд:

| Параметр | Значение |
| :--- | :--- |
| Процессор | Intel Core i5-14600KF (Raptor Lake, 14 ядер, P-ядра до 5.30 ГГц) |
| Векторные блоки | 2 × AVX2 (256 бит, FMA), без AVX-512 |
| Кэш | L1D 48 КиБ на ядро, L2 2 МиБ на ядро, L3 24 МиБ общий |
| Память | 32 ГиБ DDR4 3800 MT/s |
| ОС | Arch Linux x86_64, ядро 7.2.14-arch1-1 |
| JDK | OpenJDK 27+35-2325, 64-Bit Server VM |
| JMH | 1.37, `AverageTime`, 5 прогревов × 1 с, 10 замеров × 1 с, 2 форка |

Сводка по трём бенчмаркам:

| Бенчмарк | Лучший вариант | Результат | Базовая линия |
| :--- | :--- | :---: | :---: |
| Off-heap, случайное чтение | `sun.misc.Unsafe` | 3467.92 мкс | 1.00× |
| Off-heap, случайное чтение | `Arena.ofConfined` | 5129.00 мкс | 1.48× |
| Косинусное сходство | `vectorUnrolled2xCosine` (heap) | 76.94 нс | 10.70× к скаляру |
| Косинусное сходство | `vectorOffHeapUnrolled2xCosine` | 79.99 нс | 10.29× к скаляру |
| Переход в натив | `Linker.Option.critical(false)` | 1.73 нс | 3.12× к обычному downcall |

Сырые логи лежат в `results/jmh/`, конфигурация стенда — в `results/hardware.txt`. Абсолютные значения зависят от конкретного железа, версии JDK и фоновой нагрузки; ценность представляют относительные сравнения внутри одного прогона.

## Графики и JIT-дампы

Построение графиков:

```bash
python3 -m venv .venv
. .venv/bin/activate
python3 -m pip install -r scripts/requirements.txt
python3 scripts/plot_benchmarks.py
```

Скрипт сохраняет четыре рисунка в `plots/` сразу в PDF, EPS, SVG и PNG 600 DPI. Средние значения и погрешности зафиксированы в самом скрипте и соответствуют логам из `results/jmh/`: графики воспроизводят эталонный прогон, а не пересчитывают новый.

Сокращённые дампы C2-ассемблера собраны в `results/jit/extracted.txt`. Полные логи компиляции лежат в `results/jit/layer1.txt` и `results/jit/layer2.txt`, вывод `perfasm` — в `results/profiles/`. Пересобрать сокращённый дамп из полных логов:

```bash
python3 scripts/jit_extract.py
```

## CI и воспроизводимость

GitHub Actions выполняет три вещи:

1. собирает проект и прогоняет JUnit-тесты на JDK 27;
2. запускает `MachineCodeDemo`, проверяя путь `mmap` → `mprotect` → вызов;
3. делает короткий дымовой прогон JMH, чтобы поймать ошибки инициализации бенчмарков.

CI **не пытается воспроизвести числа статьи**. Раннеры GitHub Actions — общие виртуальные машины с непредсказуемым соседством, троттлингом и другой частотой; их тайминги не сопоставимы с замерами на выделенном стенде. Для содержательных результатов нужен собственный компьютер, зафиксированная частота и минимальная фоновая нагрузка. CI отвечает только за то, что код собирается, тесты проходят, нативная страница исполняется и бенчмарки запускаются.

Все GitHub Actions закреплены по полному SHA коммита, а не по плавающему тегу. Обновления Maven- и Actions-зависимостей приходят через Dependabot.

## Лицензии

- **Код** (`src/`, `scripts/`, `pom.xml`, `.github/`) — [PolyForm Noncommercial 1.0.0](LICENSE). SPDX: `PolyForm-Noncommercial-1.0.0`.
- **Контент** (README, графики, таблицы результатов, дампы JIT-ассемблера) — [CC BY-NC 4.0](LICENSE-CONTENT). SPDX: `CC-BY-NC-4.0`.

Коммерческое использование без отдельного разрешения автора не допускается.

Автор: **Никита Мандрыкин** · [basted.ru](https://basted.ru)
