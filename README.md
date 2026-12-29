# Orbis Android

Orbis（私人藏馆：书库 / 音库 / 影库 三合一）的安卓原生版，功能与设计对齐 iOS 版（SwiftUI），个人自用、不分发。

- 技术栈：Kotlin · Jetpack Compose · Material 3 · MVVM · Retrofit/OkHttp · Coil · Media3 ExoPlayer · Room / DataStore
- minSdk 31（Android 12 起，Glasmio 液态玻璃框架的最低要求），targetSdk / compileSdk 37
- 纯黑底、白字、系统蓝点缀，固定深色

## 进度

| 模块 | 状态 |
| --- | --- |
| 骨架：四 Tab 导航、空页面、主题、设置分组入口、CI 打包 | 已完成，待验收 |
| 底栏液态玻璃（Glasmio，MeiloX 同款） | 已完成，待验收 |
| 全局玻璃控件（顶栏按钮、搜索框统一走 Glasmio） | 已完成，待验收 |
| 影库（TMDB） | 待开始 |
| 音库 | 待开始 |
| 书库 | 待开始 |
| 主页 | 待开始 |

## 第三方

- 液态玻璃框架：[NEORUAA/Glasmio](https://github.com/NEORUAA/Glasmio)（`io.github.neoruaa.glasmio:glasmio-scaffold:0.1.7`，Apache-2.0），参考 [MeiloX/MeiloX](https://github.com/MeiloX/MeiloX) 的用法接入。
  - 底栏：`GlasmioNavigationBarWithTrailingItem`，四 Tab + 独立圆形搜索按钮，带选中透镜拖拽切换、按压缩放 / 高光形变、原生 spring 回落。
  - 全局面层：`GlasmioTheme` + `GlasmioBackdropHost`，页面里的玻璃控件（顶栏返回 / 搜索 / 设置按钮、搜索框）统一用 Glasmio 的 `GlasmioIconButton`、`GlasmioSearchBar`、`SfIcon`。
  - 注意：glasmio-icons 自带 SF Symbols 字形资源（约 72 MB），debug APK 体积会明显变大（与 MeiloX 一致）。

## 构建

CI：推送到 `main` 后由 GitHub Actions 自动 `assembleDebug`，产物在 Actions artifact 与 Releases（`build-N`）里，固定调试签名，可直接覆盖安装。

本地：

```bash
./gradlew assembleDebug
```

需要 JDK 17 与 Android SDK（platform 37、build-tools 37.0.0）。