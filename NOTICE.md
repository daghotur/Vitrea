# Notices

Vitrea is free software under the GNU Lesser General Public License, version 3 only (`LGPL-3.0-only`).
[LICENSE](LICENSE) holds the LGPL text and [COPYING](COPYING) the GPL text it builds on.
Both mod jars carry these two files and this notice in `META-INF/`.

Most of the code in Vitrea was written by the projects below. Their copyright stays with their
authors; Vitrea adds the Cleanroom 1.12.2 port, the adapters and the build.

## Code inside the Vitrea jars

| Component | Authors | License | Where it is used |
|---|---|---|---|
| [Iris](https://github.com/IrisShaders/Iris) | coderbot, IMS and the Iris contributors | LGPL-3.0 | shader pipeline of `vitrea`, taken from the Angelica port |
| [Angelica](https://github.com/GTNewHorizons/Angelica) 2.2.44, commit `e46eb463` | mitchej123 and the GTNewHorizons contributors | LGPL-3.0 | the Iris port in `vitrea`; GLSM and the LWJGL 3 backend in `vitrea-core` |
| Sodium, portions inside Iris | JellySquid and CaffeineMC | LGPL-3.0 | marked in the source headers |
| Canvas, portions inside Iris | Grondag | LGPL-3.0 | marked in the source headers |
| ShadersMod, portions inside Angelica | daxnitro, id_miner, karyonix | relicensed under the LGPL by GTNewHorizons, see below | marked in the source headers |
| [GTNHLib](https://github.com/GTNewHorizons/GTNHLib) 0.11.36 | GTNewHorizons contributors | LGPL-3.0 | the 111 classes GLSM needs, bundled in `vitrea-core` |
| [glsl-transformation-lib](https://github.com/TauMC/glsl-transformation-lib) 0.2.0-33.g3ec381e | TauMC | LGPL-3.0 | bundled in `vitrea-core` |
| [EventBus](https://github.com/MinecraftForge/EventBus) 7.0-beta.15 | Forge Development LLC | LGPL-2.1-only | bundled in `vitrea-core` |
| [ANTLR 4 runtime](https://github.com/antlr/antlr4) 4.13.2 | The ANTLR Project | BSD-3-Clause | bundled in `vitrea-core` |
| [JCPP](https://github.com/shevek/jcpp) 1.4.14 | Shevek and the Anarres contributors | Apache-2.0 | bundled in `vitrea-core` |
| [JOML](https://github.com/JOML-CI/JOML) 1.10.8 | JOML authors | MIT | bundled in `vitrea-core` |

Changes to upstream code are public. `patches/` holds the patches applied to Angelica's GLSM and
LWJGL 3 backend, and `iris/upstream-manifest.json` lists every ported Angelica file with the SHA-256
of its original.

The texts of the licenses other than LGPL-3.0 are in [licenses/](licenses); `vitrea-core` carries them
in `META-INF/licenses/`.

### ShadersMod notice

Angelica's license file opens with this notice, which asks for credit. It is reproduced as written:

> Original license from java/shadersmodcore/client/Shaders.java, we (as GTNH developers) relicense it under LGPL.
>
> // Code written by daxnitro modified by id_miner and karyonix.
> // Do what you want with it but give us some credit if you use it in whole or in part.

## Used but not shipped in the mod jars

| Component | License | Relation to Vitrea |
|---|---|---|
| [Celeritas](https://git.taumc.org/embeddedt/celeritas) forge122, commit `c1a074a0` | LGPL-3.0, embeddedt | required at runtime. Celeritas has no official binaries, so each Vitrea release attaches an **unofficial** build of that commit made by this repository's CI. Its author does not support third-party builds: report problems with it here, not upstream |
| [Cleanroom Loader](https://github.com/CleanroomMC/Cleanroom) | CleanroomMC License (source-available) | the mod loader Vitrea runs on; Vitrea only compiles against its LWJGLY, Foundation and MixinExtras APIs |
| Minecraft 1.12.2 | Mojang EULA | not distributed |
| [Complementary Reimagined](https://www.complementary.dev/) | EminGT, own license | shader pack used for testing; not distributed |

## Corresponding source

Every release jar is built by `build.py` from the tagged commit of this repository, the upstream
commits pinned in `pins.json` and the Maven artifacts pinned there by SHA-256. Running
`python3 build.py` on that commit rebuilds the same jars, and the `verify` stage compares each jar,
entry by entry, with the reference recorded after in-game testing (`reference/`).
