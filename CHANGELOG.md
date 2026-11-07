# Changelog

All notable changes to Vitrea. `vitrea` and `vitrea-core` always ship with the same version.

## [0.1.0] - unreleased

First public release. Apart from names, version strings and license files, every entry of both jars
equals the builds that run in the owner's Divine Journey 2 instance (`spike-cr 0.2.7-c3` and
`iris-cr 0.1.12` during development); `reference/` lists every entry and each intended difference.

### Added

- Iris shader packs on Minecraft 1.12.2 with Cleanroom: the Iris port of Angelica 2.2.44, adapted
  to 1.12.2 and Celeritas.
- Vitrea Core: GLSM with a native LWJGL 3 backend on an OpenGL 3.3 core context. GL calls of the
  game and of mods are redirected into GLSM.
- Celeritas terrain drawn through Iris programs in both meshing paths.
- Shadows, PBR textures, composite and final passes, hands, entities and particles; shader reload,
  window resize, dimension changes and world re-entry.
- *Iris Extras* page in the Celeritas video settings: particle frustum culling, block breaking
  particles, the EntityCulling toggle and the shadow render distance.

### Fixed (found while running Divine Journey 2)

- Twilight Forest shaders that use `gl_NormalScale` compile on the core profile (GLSM patch 0005).
- SmoothFont no longer aborts the JVM when its worker thread asks for `GL_MAX_TEXTURE_SIZE`
  (backend patch 0002), and its font atlases use core-profile texture formats.
- HammerLib and OpenMods: promoted ARB and EXT entry points and HammerLib's uniform enumeration
  go through GLSM.
