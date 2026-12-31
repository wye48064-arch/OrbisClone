# Third-party Attribution Notice — MeiloX

Orbis incorporates components adapted from **MeiloX** (`https://github.com/MeiloX/MeiloX`, version 2.0.2).

- **Copyright**: MeiloX contributors and respective original authors.
- **License**: GNU General Public License v3.0 (GPL-3.0-only). Full license text is included in `LICENSE-MEILOX-GPL3.txt` and in-app `assets/licenses/` / plugin package `LICENSE`/`NOTICE`.
- **Ported locations**:
  - `app/src/main/java/com/ljyh/mei/source/{api,core,platform,script,update}` and `source/shared/SourceFeatureData.kt`
  - `app/src/main/java/com/ljyh/mei/data/network/` (NetEase transport, security, URS, NCBL helpers)
  - `app/src/main/java/com/ljyh/mei/utils/encrypt/QRCUtils.kt`
  - `app/src/main/java/com/netease/` (JNI bridge declarations for NetEase SDK shared libraries)
  - `app/src/main/jniLibs/arm64-v8a/` (7 NetEase `.so` binaries shipped by MeiloX)
  - `app/src/main/aidl/com/ljyh/mei/source/script/` (QuickJS sandbox AIDL)
  - `app/src/main/assets/music-sources/netease.meisource` (bundled NetEase plugin by MeiloX contributors; its own `LICENSE` and `NOTICE` are inside the package)
- **Modifications made for Orbis**:
  - Removed Hilt/DI annotations and wired manual singleton DI in `OrbisPluginHost`.
  - Removed dependency on MeiloX's local provider and Room/QQ/social repositories; adapted artwork and quality helpers for Orbis.
  - Adapted encryption helpers to JCA/BouncyCastle equivalents available on Android; retained original MeiloX `zstd-jni` (`com.github.luben:zstd-jni:1.6.0-3`) for NCBL decompression.
  - Adapted `SourceArtworkRegistry` Coil3 interceptor to Coil2 (`coil.intercept.Interceptor`) registered via `ImageLoaderFactory`.
  - Added QuickJS isolated-process service declaration and Orbis `:source_sandbox` application guard.

Because Orbis now links and distributes GPL-3.0 MeiloX code and binary plugin components, this combined work is distributed under the terms of the GPL-3.0 license for the corresponding portions.
