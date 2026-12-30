# OrbisClone 设计组件登记表

> 新增或替换可复用 UI 组件时在本文件登记，避免同类界面重复实现和风格漂移。

## 通用组件（`app/src/main/java/com/wye/orbis/ui/components/`）

### GlassPopupMenu

- 文件：`GlassPopupMenu.kt`
- 用途：全软件统一的“液态玻璃”弹出菜单（影库详情三点、季/线路/选集下拉、分类筛选、音库播放页三点等）。
- 规格：
  - 圆角 16dp，半透明深色玻璃底 + 白色 12% 叠加层 + 1dp 白色 18% 描边 + 轻投影；
  - 菜单项文字 15sp 白色、项高 48dp、选中项系统蓝 + 勾选图标、项间 0.5dp 细分隔线；
  - 点按缩放 0.97 反馈；
  - 展开：`scale 0.9 → 1` + `alpha 0 → 1`，`tween(200)`；收起反向；
  - 位置：贴触发按钮下方、右对齐，距屏幕边至少 12dp，底部放不下时自动翻到上方；
  - 内容超过 `maxHeight`（默认 340dp）时内部可上下滑动。
- 用法：放进包住触发按钮的 `Box` 中，传 `expanded / onDismissRequest / List<GlassMenuEntry>`。
- 约束：不要用它替代页面转场；菜单展开期间如页面有自动轮播，应暂停自动翻页。


### PageGlassHost 和 OrbisGlassPage

- 每个内容页复用同一个玻璃采样层，悬浮底栏和迷你播放器通过 LocalPageOverlay 显示。
- 视频播放和阅读使用独立的沉浸布局。PlayerView 不放入采样层，简介从顶部片名或更多菜单打开。

### OrbisDialog

- 使用半透明深色面板、细描边、圆角和缩放动画。面板只合成静态背景，支持滚动和系统返回。
