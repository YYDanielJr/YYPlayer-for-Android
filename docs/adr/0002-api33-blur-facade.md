# ADR 0002：API33 磨砂与 API26 UI 隔离

## 2026-12-01，HyperOS 4 玻璃

`dev-glass` 采用 Miuix 0.9.5-rc03。玻璃、描边与明暗材质由官方组件绘制。应用通过受 API 33 保护的 `Api33Glass` 访问 `miuix-glass`、`miuix-material` 和 `LayerBackdrop`。SDK 26–32 使用实色页头、分页、工具栏和窗口弹窗。上游仍只有 blur 模块需要现有的 manifest override。Miuix AAR 要求 compileSdk 37.2，应用 minSdk 26、targetSdk 37。

页头与分类栏分别采样下方滚动内容，悬浮播放栏采样页面，歌曲详情顶部分页采样封面配色背景。底部播放和歌词操作直接绘制在背景上。平板侧栏位于页面采样层之外。弹窗只在弹出层占用窗口时录制下方页面，选择行使用透明底色。[rc03 官方 GlassPage](https://github.com/compose-miuix-ui/miuix/blob/v0.9.5-rc03/example/shared/src/commonMain/kotlin/GlassPage.kt)

U30 的横屏视频抽屉在入场至退出期间录制 VideoSurface 的硬件绘制层。API 33 及以上优先使用 Miuix glassPanel，API 31 及以上缺少折射着色器时用 Compose GraphicsLayer 和平台 BlurEffect 做局部高斯模糊。两个绘制层共用唯一的 TextureView 和解码输出。文字和点击区域最后绘制。API 26–30 沿用高对比半透明抽屉。[验证与素材](../validation/glass-u30/README.md)

U31 在小米平板复现了 U30 全高折射面板顶部的清晰带。横屏抽屉现统一使用按窗口坐标对齐的 GPU 高斯采样。背景独占整个抽屉并在外轮廓裁剪，安全区只作用于前景控件。API 33 及以上使用 36dp 模糊与玻璃描边，Android 12／12L 使用 20dp 模糊。遮罩与文字均在视频采样之外。[分区像素验证](../validation/glass-u31/README.md)

U31 的悬浮播放栏使用 60dp 背景模糊、独立的半透明烟灰面色和边缘高光。圆角取自原 GlassFloatingToolbar 的形状参数。歌曲行在 API 33 及以上把图标和触控区分别登记到同一个 GlassPopupAnchor，在根弹层绘制 GlassIconDropdownMenu，折叠结束后释放弹层。API 26–32 继续使用 WindowIconDropdownMenu。[Miuix 玻璃指南](https://compose-miuix-ui.github.io/miuix/zh_CN/guide/glass)

U32 将主页和二级页共用的悬浮播放栏改为桌面 Dock 风格的液态玻璃。玻璃从页面取样，启用折射与光照，主体透出当前位置的底色，边缘沿原 50dp 圆角绘制。另一个仅覆盖播放栏的图层记录玻璃本身，标题、副标题和播放图标根据各自位置的玻璃亮度选择黑白前景。封面和主题色进度弧独立绘制。API 26–32 仍使用原实色工具栏。[折射与对比度实测](../validation/glass-u32/README.md)

U34 将竖屏视频弹层接入横屏抽屉的同一个视频采样源。Miuix 的 OverlayDialog 提供弹层尺寸、圆角与动画，VideoBlurBackdrop 为每个可见面板创建独立的模糊层，按面板在窗口中的位置取样。主菜单和子菜单交接时各自绘制，最后一个面板退出后停止采样。两个方向在 API 33 及以上共用 36dp 模糊、色调和描边，在 API 31–32 共用 20dp 模糊，在 API 26–30 共用半透明底色。

## 0.9.4 历史方案

状态：U01 前端重写采用；API26–32 的实体/模拟器启动仍待验证，不宣称兼容资格通过。

用户提供 HyperOS 4 的磨砂悬浮导航参考。Miuix 0.9.4 的 `miuix-blur-android` 声明 minSdk33，而 app 的 minSdk26 是已有产品边界。构建 manifest merger 验证了冲突。读取 Maven Central 0.9.4 sources jar 的 LayerBackdrop、RuntimeShader 和 RenderEffectCompat.android 源码，确认实际磨砂需要 Android RuntimeShader/createRuntimeShaderEffect，不能在 API26–32 调用。

决定保留 app minSdk26；对单独 blur 包添加窄 `tools:overrideLibrary`，所有 blur 入口、类型和 composable 都限定在单独的 `@RequiresApi(33) @Keep Api33MiuixBlur` 类。普通 UI 只见 `HyperBackdrop`（Modifier、Boolean、Composable 函数），API26–32 分支创建无效果 facade 和不透明表面，既不创建 shader/记录图层，也不执行能力探测类。API33+再检查 RuntimeShader 支持。@Keep 防止 release 优化把高版本入口内联进低版本 facade。

这项 manifest override 只是让可选、受版本保护的依赖被打包，不能作为低版本兼容的验收证据。MuMu API35 做实际磨砂/滚动检查；发布前必须在 API26/32 做冷启动、主题/导航/列表/播放器 classloading，以及 release/R8 路径验收。若失败，移除 blur 依赖并使用不透明回退，或单独拆分高版本发行变体；不擅自提高产品 minSdk。更多布局规则见 UI_REWRITE.md。
