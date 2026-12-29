# Orbis Android

Orbis（私人藏馆：书库 / 音库 / 影库 三合一）的安卓原生版，功能与设计对齐 iOS 版（SwiftUI），个人自用、不分发。

- 技术栈：Kotlin · Jetpack Compose · Material 3 · MVVM · Retrofit/OkHttp · Coil · Media3 ExoPlayer · Room / DataStore
- minSdk 26，targetSdk / compileSdk 37
- 纯黑底、白字、系统蓝点缀，固定深色

## 进度

| 模块 | 状态 |
| --- | --- |
| 骨架：四 Tab 导航、空页面、主题、设置分组入口、CI 打包 | 已完成，待验收 |
| 底栏液态玻璃效果（iOS 26 风格悬浮胶囊 + 独立圆形搜索按钮） | 已完成，待验收 |
| 影库（TMDB） | 待开始 |
| 音库 | 待开始 |
| 书库 | 待开始 |
| 主页 | 待开始 |

## 第三方

- 液态玻璃底栏：[Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（`io.github.kyant0:backdrop`、`io.github.kyant0:shapes`，Apache-2.0）。底栏的拖拽 / 按压缩放动效移植自该仓库示例工程，见 `ui/components/liquid/`。

## 构建

CI：推送到 `main` 后由 GitHub Actions 自动 `assembleDebug`，产物在 Actions artifact 与 Releases（`build-N`）里，固定调试签名，可直接覆盖安装。

本地：

```bash
./gradlew assembleDebug
```

需要 JDK 17 与 Android SDK（platform 37、build-tools 37.0.0）。