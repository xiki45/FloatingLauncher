# FloatingLauncher

面向 Android 16（API 36）的模块化悬浮窗应用启动器与效率工具基座。

## 核心特性

- **悬浮窗常驻基座**
  - 基于 `FOREGROUND_SERVICE_SPECIAL_USE` 与 `TYPE_APPLICATION_OVERLAY` 保持前台常驻，面板采用紧凑侧边抽屉布局。
  - 通过 `OverlayModule` + `ModuleRegistry` 解耦模块，后续新增工具只需实现接口并注册即可挂载到顶部 Tab。
- **首字母分类应用启动器**
  - 使用 Android 内置 ICU `Transliterator`（`Han-Latin; Latin-ASCII`）对中英文应用名提取首字母，按 `A–Z` 与 `#` 分组并组内排序。
  - 支持在右侧字母索引条滑动快速定位分组（未选定具体应用松手即关闭面板），滑到或点选分组内具体应用松手后立即启动。
- **剪贴板文本处理模块**
  - **正则处理**：支持正则替换（含 `$1`/`$2` 分组）、正则提取、`i/m/s` 标志位、内置常用预设，以及用户自定义正则规则（持久化保存、点击执行、长按删除）。
  - **Base64 编解码**：支持标准与 URL-Safe 编码，解码自动兼容标准/URL-Safe 及缺省 `=` 填充。
  - **URL 编解码**：UTF-8 编码与解码，支持“复用结果”链式处理并一键写回剪贴板。
- **多种触发方式**
  - 屏幕边缘悬浮条：按住滑动直达应用、轻点展开面板、长按上下拖动调整位置；首页支持切换左/右边缘与滑块调节上下位置（`15% ~ 85%`）。
  - 通知栏常驻快捷入口、下拉快捷设置磁贴（Quick Settings Tile）。
- **Material You 莫奈动态取色**
  - 基于 Jetpack Compose Material 3：Android 12+ 通过 `dynamicLightColorScheme` / `dynamicDarkColorScheme` 跟随壁纸动态取色并支持深浅色模式自动切换；Android 12 以下回退到静态 `LightColors` / `DarkColors`。

## 项目结构

```text
app/src/main/java/com/ouo/launcher/
├── MainActivity.kt                  # 权限引导、服务开关、触发条左右侧与上下位置设置
├── core/
│   ├── OverlayModule.kt             # 悬浮窗模块扩展接口与宿主回调
│   ├── ModuleRegistry.kt            # 模块注册表
│   └── TriggerConfig.kt             # 触发条位置持久化配置
├── overlay/
│   ├── OverlayHostService.kt        # 前台常驻悬浮窗宿主服务
│   ├── EdgeTriggerHandleView.kt     # 边缘悬浮触发条
│   └── OverlayPanelView.kt          # 紧凑悬浮面板容器与 Tab 栏
├── module/
│   ├── launcher/                    # 首字母应用启动器模块
│   └── clipboard/                   # 剪贴板文本处理与自定义正则规则存储
├── theme/
│   └── MonetTheme.kt                # Jetpack Compose Material 3 莫奈动态主题
└── trigger/
    └── LauncherTileService.kt       # 快捷设置磁贴入口
```

## 环境与构建

- **JDK**: 17
- **Android SDK**: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 31`, `buildToolsVersion = 36.0.0`
- **Gradle**: Wrapper `8.11.1`（AGP `8.7.3` / Kotlin `2.1.0`）

```bash
# 编译 Debug APK
./gradlew assembleDebug

# 安装到已连接的 Android 设备
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 使用步骤

1. 安装并打开 **悬浮启动器**。
2. 点击 **授予悬浮窗权限** 并允许“显示在其他应用上层”。
3. 点击 **启动悬浮窗常驻服务**，即可在屏幕边缘使用悬浮条或在首页调整左右边缘及上下高度。
