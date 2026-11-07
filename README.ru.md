<div align="center">

<img src="docs/images/logo.svg" alt="Лого Vitrea" width="160">

# Vitrea

**Шейдерпаки Iris для Minecraft 1.12.2 на Cleanroom.**
Игра и моды рисуют через GLSM в нативном контексте OpenGL 3.3 core, а ландшафт рендерит Celeritas.

[![CI](https://github.com/daghotur/Vitrea/actions/workflows/ci.yml/badge.svg)](https://github.com/daghotur/Vitrea/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/daghotur/Vitrea?include_prereleases&sort=semver)](https://github.com/daghotur/Vitrea/releases)
[![License: LGPL-3.0](https://img.shields.io/badge/license-LGPL--3.0-blue)](LICENSE)
![Minecraft 1.12.2](https://img.shields.io/badge/Minecraft-1.12.2-62B47A)
![Cleanroom](https://img.shields.io/badge/Cleanroom-0.7.14--alpha-7B68EE)
![Java 25](https://img.shields.io/badge/Java-25-E76F00)
![OpenGL 3.3 core](https://img.shields.io/badge/OpenGL-3.3%20core-5586A4)

[English](README.md) · Русский

![Верхний мир Divine Journey 2 с Complementary Unbound r5.9.3 на Vitrea](docs/images/overworld.jpg)

</div>

## Что это

Vitrea переносит шейдерный конвейер Iris в сборки Forge 1.12.2, которые работают на
[Cleanroom Loader](https://github.com/CleanroomMC/Cleanroom) и Java 25. Мод портирует код Iris из
[Angelica](https://github.com/GTNewHorizons/Angelica), рендер-мода GTNH для 1.7.10, и запускает его на
частях Angelica, созданных ровно для этого: **GLSM**, менеджере состояния GL с эмуляцией
фиксированного конвейера, и его **нативном бэкенде LWJGL 3**. Ландшафт рисует
[Celeritas](https://git.taumc.org/embeddedt/celeritas).

Мод состоит из двух jar:

| Jar | Мод | Что делает |
|---|---|---|
| `vitrea-core` | Vitrea Core (`glsmspike`) | GLSM, бэкенд LWJGL 3 на контексте OpenGL 3.3 core и редиректор, который направляет GL-вызовы игры и модов в GLSM |
| `vitrea` | Vitrea (`iriscr`) | Iris: шейдерпаки, тени, PBR, настройки Iris и страница *Iris Extras* |

## Возможности

- **Шейдерпаки на 1.12.2** в формате OptiFine/Iris. Complementary Reimagined r5.8.1 прошёл проверки
  в игре на своём профиле HIGH по умолчанию, а на скриншотах Complementary Unbound r5.9.3.
- **Полный конвейер:** тени, текстуры LabPBR, проходы composite и final, руки, сущности, частицы и
  погода. Перезагрузка шейдеров, изменение размера окна, смена измерений и повторный вход в мир работают.
- **Ландшафт Celeritas через программы Iris** в обеих ветвях мешинга.
- **Только современный GL:** контекст 3.3 core, старый GLSL модов переписывается в `#version 330 core`.
  В записанных прогонах Divine Journey 2 с Complementary отладочный вывод GL не показал ни одной
  ошибки, а GLSM не нашёл ни одного неперенаправленного вызова.
- **Divine Journey 2** (263 мода) с включёнными шейдерами: верхний мир, Незер, Энд, Сумеречный лес и Луна.
- **Iris Extras** в видеонастройках Celeritas: отсечение частиц по пирамиде видимости, частицы
  разрушения блоков, переключатель [EntityCulling](https://www.curseforge.com/minecraft/mc-mods/entityculling)
  и дальность теней.

<table>
  <tr>
    <td width="33%"><img src="docs/images/mars.jpg" alt="Марс из Galacticraft с Complementary Unbound"></td>
    <td width="33%"><img src="docs/images/eden.jpg" alt="Эдем из DivineRPG с Complementary Unbound"></td>
    <td width="33%"><img src="docs/images/twilight-forest-dusk.jpg" alt="Сумеречный лес на закате с Complementary Unbound"></td>
  </tr>
  <tr>
    <td>Марс (Galacticraft)</td>
    <td>Эдем (DivineRPG)</td>
    <td>Сумеречный лес на закате</td>
  </tr>
</table>

Все скриншоты: Divine Journey 2 на Vitrea с Complementary Unbound r5.9.3.

## Требования

| | Версия |
|---|---|
| Minecraft | 1.12.2 |
| Загрузчик | Cleanroom 0.7.14-alpha |
| Java | 25 (проверено на Azul Zulu 25.0.3) |
| Видеокарта | OpenGL 3.3 core profile |
| Celeritas | forge122 на коммите [`c1a074a0`](https://git.taumc.org/embeddedt/celeritas/src/commit/c1a074a07f6fbf329c4aabc4a14488f6e05b2582), лежит в каждом релизе |

Тестовая машина: Linux (Arch, ядро 7.2), NVIDIA GeForce RTX 3080 с драйвером 615.78.08 и Intel Core
i5-14600KF. На других видеокартах, драйверах и системах мод ещё никто не запускал. Если попробуете,
откройте issue и расскажите, как прошло.

## Установка

1. Создайте инстанс Cleanroom на Java 25: в [Prism Launcher](https://prismlauncher.org/) импортируйте
   `cleanroom-0.7.14-alpha.zip` из
   [релиза Cleanroom 0.7.14-alpha](https://github.com/CleanroomMC/Cleanroom/releases/tag/0.7.14-alpha)
   и выберите Java 25.
2. Скачайте три jar из [последнего релиза](https://github.com/daghotur/Vitrea/releases) в `mods/`:
   `vitrea-<версия>.jar`, `vitrea-core-<версия>.jar` и jar Celeritas.
3. Выключите заставку загрузки Forge: `enabled=false` в `config/splash.properties`. Поток заставки и
   прокачка главного потока GLSM ждут друг друга, и игра зависает на загрузке.
4. Положите шейдерпаки в `shaderpacks/` и откройте экран шейдерпаков клавишей **O** (или из
   видеонастроек). **R** перезагружает пак, **K** включает и выключает шейдеры.

> [!NOTE]
> В релизах лежит **неофициальная сборка** Celeritas. У Celeritas нет официальных бинарников, поэтому
> CI этого репозитория собирает закреплённый коммит из исходников. Автор Celeritas сторонние сборки не
> поддерживает: о проблемах с ней пишите [сюда](https://github.com/daghotur/Vitrea/issues).

## Производительность

Одна 60-секундная запись кадров с Complementary Reimagined r5.8.1 (HIGH), 2560×1440, дальность
прорисовки 10, VSync выключен, на тестовой машине выше. В инстансе были только рендер-стек и пак.

| Средний FPS | Время кадра p50 | p99 | p99.9 | Максимум |
|---:|---:|---:|---:|---:|
| 205,6 | 4,84 мс | 5,90 мс | 6,56 мс | 10,1 мс |

Видеокарта работала на 96–100 %, то есть сцена упирается в GPU. Это первая точка: одна запись на
Cleanroom 0.6.13-alpha с dev-сборками (ядро 0.2.7 с бэкендом, адаптированным под этот загрузчик,
iris-cr 0.1.9), разброс между прогонами пока никто не мерил. Для релиза 0.1.0 своего замера ещё нет.
На той же сцене контекст OpenGL 4.6 core оказался быстрее 3.3 core на 0,4 %, поэтому по умолчанию
остаётся 3.3 core.

<details>
<summary>Рядом с Actinium</summary>

Та же сцена, настройки и загрузчик, по одной записи:

| Стек | OpenGL | Средний FPS | p99 |
|---|---|---:|---:|
| Vitrea | 3.3 core | 205,6 | 5,90 мс |
| Actinium alpha-0.0.13 | 4.6 core | 203,9 | 6,60 мс |

Сравнение грубое: у стеков разные GL-профили. Картинка вышла близкой, только освещённые грани земли
у Actinium немного светлее.

</details>

## Известные проблемы

- **Заставка загрузки:** заставку Forge нужно держать выключенной, см. [Установку](#установка).
- **Обзор мышью на Linux:** с SDL 3.4.14, который идёт с Cleanroom 0.7.14, в нашей связке с XWayland
  камера перестала поворачиваться мышью, а с SDL 3.4.18 всё работало. Если столкнётесь с этим,
  укажите LWJGL более новую системную SDL: `-Dorg.lwjgl.sdl.libname=/usr/lib/libSDL3.so.0`.
- **Не входит в мод:** интеграция Angelica с Distant Horizons и её путь через SDL GPU.

## Как это работает

```mermaid
flowchart TB
    mods["Minecraft 1.12.2 и моды"]
    celeritas["Celeritas forge122<br/>ландшафт"]
    iris["Vitrea: конвейер Iris<br/>шейдерпаки, тени, PBR"]
    glsm["Vitrea Core: GLSM<br/>кэш состояния, эмуляция фиксированного конвейера,<br/>старый GLSL в 330 core"]
    backend["Нативный бэкенд LWJGL 3"]
    gl["Контекст OpenGL 3.3 core<br/>Cleanroom: LWJGL 3.4.3, SDL3"]

    mods -->|"GL-вызовы, переписанные при загрузке классов"| glsm
    celeritas -->|"вызовы LWJGL3Service"| glsm
    iris -->|"программы Iris для ландшафта"| celeritas
    iris --> glsm
    glsm --> backend --> gl
```

При загрузке классов Vitrea Core переписывает OpenGL-вызовы Minecraft и модов в вызовы GLSM. GLSM
хранит состояние GL на стороне CPU, эмулирует фиксированный конвейер, которого нет в core-контексте, и
переписывает старые шейдеры модов. Работу он отдаёт видеокарте через бэкенд LWJGL 3 из Angelica:
Vitrea патчит его, чтобы окно Cleanroom прокачивалось из главного потока. Код Iris в Vitrea цепляется
к рендерерам 1.12.2 и к Celeritas, и ландшафт, сущности и руку рисуют программы шейдерпака.

## Сборка из исходников

Нужны Python 3.10+, git и четыре JDK Azul Zulu: 8.0.492, 17.0.16, 21.0.11 и 25.0.3. `build.py`
находит их через `JAVA_HOME_<major>_X64` (эти переменные задаёт `actions/setup-java`),
`VITREA_JDK_<major>` или SDKMAN.

```bash
sdk install java 8.0.492-zulu && sdk install java 17.0.16-zulu && sdk install java 21.0.11-zulu && sdk install java 25.0.3-zulu
```

```bash
python3 build.py
```

Jar появятся в `dist/` вместе с `SHA256SUMS`. Первая сборка занимает около десяти минут: она скачивает
Gradle, Minecraft, закреплённые исходники и 33 артефакта Maven, сверяя каждый с SHA-256 из
[pins.json](pins.json), и собирает Celeritas из исходников.

| Стадия | Что делает |
|---|---|
| `deps` | скачивает артефакты Maven из `pins.json` и сверяет их SHA-256 |
| `sources` | забирает Angelica и Celeritas на закреплённых коммитах и накладывает [patches/](patches) |
| `glsm`, `backend` | пересобирает пропатченные классы GLSM поверх релизного jar GLSM, затем бэкенд LWJGL 3 |
| `celeritas` | собирает Celeritas forge122 на его пине |
| `core`, `iris` | сборки Gradle обоих модов; `iris` ещё и прогоняет проверки данных порта |
| `verify` | сравнивает каждую запись jar с эталоном из игры в [reference/](reference) |
| `dist` | пишет воспроизводимые jar, `SHA256SUMS` и `build-info.json` |

Сборка воспроизводима: из одного коммита чистый контейнер Ubuntu 24.04 и машина разработчика дали
побайтно одинаковые jar, включая Celeritas. `python3 build.py core iris` запускает только названные
стадии.

### Только проверенные сборки

В CI нет видеокарты, и игру там не запустить. Поэтому `reference/` хранит каждую запись jar, которые
последними проверили в игре, а `verify` падает, если новая сборка отличается хоть в чём-то, кроме
изменений, перечисленных там с причиной. Проверив новую сборку в игре, зафиксируйте её:

```bash
python3 build.py bless --note "Divine Journey 2, Complementary r5.8.1: верхний мир, Незер, перезагрузка"
```

## Выпуск релиза

1. Обновите `vitrea.properties`, константы `VERSION` и `CHANGELOG.md`.
2. Соберите, проверьте jar из `dist/` в игре, выполните `bless` и закоммитьте.
3. Запушьте тег `v<версия>`. CI пересоберёт, проверит, подпишет происхождение сборки и опубликует релиз.

## Благодарности

- [Iris](https://github.com/IrisShaders/Iris): coderbot, IMS и участники проекта Iris
- [Angelica](https://github.com/GTNewHorizons/Angelica): mitchej123 и участники GTNewHorizons, за порт Iris, GLSM и бэкенд LWJGL 3
- [Celeritas](https://git.taumc.org/embeddedt/celeritas): embeddedt, а до него Embeddium и Sodium
- [Cleanroom](https://github.com/CleanroomMC/Cleanroom): команда CleanroomMC
- [GTNHLib](https://github.com/GTNewHorizons/GTNHLib), [glsl-transformation-lib](https://github.com/TauMC/glsl-transformation-lib), [EventBus](https://github.com/MinecraftForge/EventBus), [ANTLR](https://www.antlr.org/), [JCPP](https://github.com/shevek/jcpp) и [JOML](https://github.com/JOML-CI/JOML), встроенные в Vitrea Core
- [Complementary Reimagined и Unbound](https://www.complementary.dev/) от EminGT, паки для тестов и скриншотов
- Идея лого взята у аспекта Vitreus из [Thaumcraft](https://www.curseforge.com/minecraft/mc-mods/thaumcraft) от Azanor, рисунок свой

[NOTICE.md](NOTICE.md) перечисляет каждый компонент, его лицензию и внесённые изменения.

## Лицензия

Vitrea распространяется по [GNU LGPL v3.0](LICENSE), лицензии кода Iris, Angelica и Celeritas, из
которого он собран. Встроенные библиотеки сохраняют свои лицензии, они перечислены в
[NOTICE.md](NOTICE.md). Vitrea не связан с Mojang, Microsoft, проектом Iris или GTNewHorizons.
