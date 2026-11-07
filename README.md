<div align="center">

<img src="docs/images/logo.svg" alt="Vitrea logo" width="160">

# Vitrea

**Iris shader packs for Minecraft 1.12.2 on Cleanroom.**
The game and its mods draw through GLSM on a native OpenGL 3.3 core context, and Celeritas renders the terrain.

[![CI](https://github.com/daghotur/Vitrea/actions/workflows/ci.yml/badge.svg)](https://github.com/daghotur/Vitrea/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/daghotur/Vitrea?include_prereleases&sort=semver)](https://github.com/daghotur/Vitrea/releases)
[![License: LGPL-3.0](https://img.shields.io/badge/license-LGPL--3.0-blue)](LICENSE)
![Minecraft 1.12.2](https://img.shields.io/badge/Minecraft-1.12.2-62B47A)
![Cleanroom](https://img.shields.io/badge/Cleanroom-0.7.14--alpha-7B68EE)
![Java 25](https://img.shields.io/badge/Java-25-E76F00)
![OpenGL 3.3 core](https://img.shields.io/badge/OpenGL-3.3%20core-5586A4)

English · [Русский](README.ru.md)

![The overworld of Divine Journey 2 with Complementary Unbound r5.9.3 on Vitrea](docs/images/overworld.jpg)

</div>

## What it is

Vitrea brings the Iris shader pipeline to Forge 1.12.2 modpacks running on
[Cleanroom Loader](https://github.com/CleanroomMC/Cleanroom) and Java 25. It ports the Iris code of
[Angelica](https://github.com/GTNewHorizons/Angelica), the GTNH rendering mod for 1.7.10, and runs it on
the parts of Angelica built for this: **GLSM**, a GL state manager that emulates the fixed-function
pipeline, and its **native LWJGL 3 backend**. [Celeritas](https://git.taumc.org/embeddedt/celeritas) renders the terrain.

It ships as two jars:

| Jar | Mod | What it does |
|---|---|---|
| `vitrea-core` | Vitrea Core (`glsmspike`) | GLSM, the LWJGL 3 backend on an OpenGL 3.3 core context, and the redirector that routes GL calls of the game and of mods into GLSM |
| `vitrea` | Vitrea (`iriscr`) | Iris: shader packs, shadows, PBR, the Iris settings and the *Iris Extras* page |

## Highlights

- **Shader packs on 1.12.2:** OptiFine/Iris-format packs. Complementary Reimagined r5.8.1 passed the
  in-game checks on its default HIGH profile, and the screenshots show Complementary Unbound r5.9.3.
- **Full pipeline:** shadows, LabPBR textures, composite and final passes, hands, entities, particles
  and weather. Shader reload, window resize, dimension changes and world re-entry all work.
- **Celeritas terrain through Iris programs** in both of its meshing paths.
- **Modern GL only:** a 3.3 core context, legacy mod GLSL rewritten to `#version 330 core`. In the
  recorded Divine Journey 2 runs with Complementary, the GL debug output showed no errors and GLSM
  found no unmapped calls.
- **Runs Divine Journey 2** (263 mods) with shaders on in the overworld, the Nether, the End, the
  Twilight Forest and the Moon.
- **Iris Extras** in the Celeritas video settings: particle frustum culling, block breaking particles,
  an [EntityCulling](https://www.curseforge.com/minecraft/mc-mods/entityculling) toggle and the shadow
  render distance.

<table>
  <tr>
    <td width="33%"><img src="docs/images/mars.jpg" alt="Mars from Galacticraft with Complementary Unbound"></td>
    <td width="33%"><img src="docs/images/eden.jpg" alt="Eden from DivineRPG with Complementary Unbound"></td>
    <td width="33%"><img src="docs/images/twilight-forest-dusk.jpg" alt="The Twilight Forest at dusk with Complementary Unbound"></td>
  </tr>
  <tr>
    <td>Mars (Galacticraft)</td>
    <td>Eden (DivineRPG)</td>
    <td>The Twilight Forest at dusk</td>
  </tr>
</table>

All screenshots: Divine Journey 2 on Vitrea with Complementary Unbound r5.9.3.

## Requirements

| | Version |
|---|---|
| Minecraft | 1.12.2 |
| Loader | Cleanroom 0.7.14-alpha |
| Java | 25 (tested with Azul Zulu 25.0.3) |
| GPU | OpenGL 3.3 core profile |
| Celeritas | forge122 at commit [`c1a074a0`](https://git.taumc.org/embeddedt/celeritas/src/commit/c1a074a07f6fbf329c4aabc4a14488f6e05b2582), attached to every release |

The test machine: Linux (Arch, kernel 7.2), an NVIDIA GeForce RTX 3080 with driver 615.78.08 and an
Intel Core i5-14600KF. Nobody has tried other GPUs, drivers or systems yet. If you do, open an issue
and tell us how it went.

## Install

1. Create a Cleanroom instance on Java 25: in [Prism Launcher](https://prismlauncher.org/), import
   `cleanroom-0.7.14-alpha.zip` from the
   [Cleanroom 0.7.14-alpha release](https://github.com/CleanroomMC/Cleanroom/releases/tag/0.7.14-alpha)
   and pick a Java 25 runtime.
2. Download the three jars from the [latest release](https://github.com/daghotur/Vitrea/releases)
   into `mods/`: `vitrea-<version>.jar`, `vitrea-core-<version>.jar` and the Celeritas jar.
3. Turn off Forge's loading splash: `enabled=false` in `config/splash.properties`. The splash thread
   and GLSM's main-thread pump wait on each other and the game hangs while loading.
4. Put shader packs into `shaderpacks/` and open the shader pack screen with **O** (or from the video
   settings). **R** reloads the pack, **K** toggles shaders.

> [!NOTE]
> The Celeritas jar in the releases is an **unofficial build**. Celeritas has no official binaries,
> so this repository's CI builds the pinned commit from its source. Its author does not support
> third-party builds: report problems with it [here](https://github.com/daghotur/Vitrea/issues).

## Performance

One 60-second frame capture with Complementary Reimagined r5.8.1 (HIGH), 2560×1440, render distance
10, VSync off, on the test machine above. The instance held only the render stack and the pack.

| Average FPS | Frame time p50 | p99 | p99.9 | Max |
|---:|---:|---:|---:|---:|
| 205.6 | 4.84 ms | 5.90 ms | 6.56 ms | 10.1 ms |

The GPU ran at 96–100 % load, so this scene is GPU-bound. Take the numbers as a first data point:
they come from one run on Cleanroom 0.6.13-alpha with development builds (core 0.2.7 with its backend
adapted to that loader, iris-cr 0.1.9), and nobody has measured run-to-run spread yet. Release 0.1.0
has no benchmark of its own. On the same scene an OpenGL 4.6 core context ran 0.4 % faster than
3.3 core, so 3.3 core stays the default.

<details>
<summary>Side by side with Actinium</summary>

Same scene, settings and loader, one run each:

| Stack | OpenGL | Average FPS | p99 |
|---|---|---:|---:|
| Vitrea | 3.3 core | 205.6 | 5.90 ms |
| Actinium alpha-0.0.13 | 4.6 core | 203.9 | 6.60 ms |

Treat it as a rough comparison: the two stacks use different GL profiles. Their images came out
close, with the lit faces of the ground a little brighter in Actinium.

</details>

## Known issues

- **Loading splash:** the Forge splash must stay off, see [Install](#install).
- **Mouse look on Linux:** with the SDL 3.4.14 that comes with Cleanroom 0.7.14, the camera stopped
  turning with the mouse on our XWayland setup, while SDL 3.4.18 worked. If you hit this, point LWJGL
  at a newer system SDL: `-Dorg.lwjgl.sdl.libname=/usr/lib/libSDL3.so.0`.
- **Not included:** the Distant Horizons integration of Angelica and its SDL GPU path.

## How it works

```mermaid
flowchart TB
    mods["Minecraft 1.12.2 and mods"]
    celeritas["Celeritas forge122<br/>terrain"]
    iris["Vitrea: Iris pipeline<br/>shader packs, shadows, PBR"]
    glsm["Vitrea Core: GLSM<br/>state cache, fixed-function emulation,<br/>legacy GLSL to 330 core"]
    backend["Native LWJGL 3 backend"]
    gl["OpenGL 3.3 core context<br/>Cleanroom: LWJGL 3.4.3, SDL3"]

    mods -->|"GL calls, rewritten at class load"| glsm
    celeritas -->|"LWJGL3Service calls"| glsm
    iris -->|"Iris programs for terrain"| celeritas
    iris --> glsm
    glsm --> backend --> gl
```

At class load, Vitrea Core rewrites the OpenGL calls of Minecraft and the mods into calls to GLSM.
GLSM keeps the GL state on the CPU side, emulates the fixed-function pipeline that a core context
lacks, and rewrites legacy mod shaders. It sends the resulting work to the GPU through Angelica's
LWJGL 3 backend, which Vitrea patches to pump Cleanroom's window from the main thread. Vitrea's Iris
code hooks the 1.12.2 renderers and Celeritas, so the shader pack's programs draw the terrain, the
entities and the hand.

## Building from source

You need Python 3.10+, git, and four Azul Zulu JDKs: 8.0.492, 17.0.16, 21.0.11 and 25.0.3.
`build.py` finds them through `JAVA_HOME_<major>_X64` (the variables `actions/setup-java` sets),
`VITREA_JDK_<major>` or SDKMAN.

```bash
sdk install java 8.0.492-zulu && sdk install java 17.0.16-zulu && sdk install java 21.0.11-zulu && sdk install java 25.0.3-zulu
```

```bash
python3 build.py
```

The jars land in `dist/` with `SHA256SUMS`. The first build takes about ten minutes: it downloads
Gradle, Minecraft, the pinned upstream sources and 33 Maven artifacts, each checked against the
SHA-256 in [pins.json](pins.json), and builds Celeritas from source.

| Stage | What it does |
|---|---|
| `deps` | downloads the Maven artifacts in `pins.json` and checks their SHA-256 |
| `sources` | fetches Angelica and Celeritas at the pinned commits and applies [patches/](patches) |
| `glsm`, `backend` | rebuilds the patched GLSM classes over the released GLSM jar, then the LWJGL 3 backend |
| `celeritas` | builds Celeritas forge122 at its pin |
| `core`, `iris` | Gradle builds of both mods; `iris` also runs the port's data checks |
| `verify` | compares every jar entry with the in-game tested reference in [reference/](reference) |
| `dist` | writes reproducible jars, `SHA256SUMS` and `build-info.json` |

The build is reproducible: from the same commit, a clean Ubuntu 24.04 container and a development
machine produced byte-identical jars, Celeritas included. `python3 build.py core iris` reruns only the
named stages.

### Tested builds only

CI has no GPU and cannot run the game. Instead, `reference/` records every entry of the jars last
tested in game, and `verify` fails when a new build differs anywhere except the changes listed there
with a reason. After you test a new build in game, record it:

```bash
python3 build.py bless --note "Divine Journey 2, Complementary r5.8.1: overworld, Nether, reload"
```

## Releasing

1. Update `vitrea.properties`, the `VERSION` constants and `CHANGELOG.md`.
2. Build, test the jars from `dist/` in game, run `bless` and commit.
3. Push a tag `v<version>`. CI rebuilds, verifies, attests the build provenance and publishes the release.

## Credits

- [Iris](https://github.com/IrisShaders/Iris): coderbot, IMS and the Iris contributors
- [Angelica](https://github.com/GTNewHorizons/Angelica): mitchej123 and the GTNewHorizons contributors, for the Iris port, GLSM and the LWJGL 3 backend
- [Celeritas](https://git.taumc.org/embeddedt/celeritas): embeddedt, with Embeddium and Sodium before it
- [Cleanroom](https://github.com/CleanroomMC/Cleanroom): the CleanroomMC team
- [GTNHLib](https://github.com/GTNewHorizons/GTNHLib), [glsl-transformation-lib](https://github.com/TauMC/glsl-transformation-lib), [EventBus](https://github.com/MinecraftForge/EventBus), [ANTLR](https://www.antlr.org/), [JCPP](https://github.com/shevek/jcpp) and [JOML](https://github.com/JOML-CI/JOML), bundled in Vitrea Core
- [Complementary Reimagined and Unbound](https://www.complementary.dev/) by EminGT, used for testing and for the screenshots
- The logo takes its idea from the Vitreus aspect of [Thaumcraft](https://www.curseforge.com/minecraft/mc-mods/thaumcraft) by Azanor; the drawing is original

[NOTICE.md](NOTICE.md) lists every component with its license and the changes made to it.

## License

Vitrea uses the [GNU LGPL v3.0](LICENSE), the license of the Iris, Angelica and Celeritas code it is
built from. Bundled libraries keep their own licenses, listed in [NOTICE.md](NOTICE.md).
Vitrea is not affiliated with Mojang, Microsoft, the Iris project or GTNewHorizons.
