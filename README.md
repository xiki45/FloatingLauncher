# FloatingLauncher

面向 Android 16（API 36）的模块化悬浮窗应用启动器与效率工具基座。

## 核心特性

- **悬浮窗常驻基座**
  - 基于 `FOREGROUND_SERVICE_SPECIAL_USE` 与 `TYPE_APPLICATION_OVERLAY` 保持前台常驻，面板采用紧凑侧边抽屉布局与可横向滚动 Tab 栏。
  - 通过 `OverlayModule` + `ModuleRegistry` + `ModuleConfig` 解耦模块，支持首页自由开关与调整 Tab 排序并热重载。
- **首字母分类应用启动器**
  - 使用 Android 内置 ICU `Transliterator`（`Han-Latin; Latin-ASCII`）对中英文应用名及自定义别名提取首字母，按 `★`、`A–Z` 与 `#` 分组并组内排序。
  - 顶部 `★` 分组聚合置顶应用与高频常用 Top 6；支持监听系统应用安装/卸载广播自动刷新列表。
  - 支持右侧字母索引条滑动快速定位并松手启动，长按列表应用可弹出快捷操作菜单（置顶、设置别名、隐藏、打开应用详情）；首页支持一键恢复隐藏应用。
- **文本处理模块**
  - **正则处理**：支持正则替换（含 `$1`/`$2` 分组）、正则提取、`i/m/s` 标志位、内置常用预设，以及用户自定义正则规则（持久化保存、点击执行、长按删除）。
  - **Base64 编解码**：支持标准与 URL-Safe 编码，解码自动兼容标准/URL-Safe 及缺省 `=` 填充。
  - **URL 编解码**：UTF-8 编码与解码，支持“复用结果”链式处理并一键写回剪贴板。
  - 仅读取内存纯文本（自动跳过图片/URI 剪贴板防止跨进程卡顿），输入与结果框支持独立上下滚动。
- **常用文本（短语 & 剪贴板历史）模块**
  - **常用短语**：内置地址、邮箱、常用回复、Prompt 预设分类，支持自由新增/重命名/删除自定义分类，点击短语一键复制，长按置顶/编辑/删除。
  - **剪贴板历史**：切入模块自动安全采集剪贴板纯文本（跳过图片内容，保留最近 25 条并自动去重），支持点击写回、长按置顶/删除或一键存为常用短语。
- **快捷方式 / URL Scheme 面板**
  - 支持 `URL Scheme`、常用网页与 `Intent URI` 三类快捷动作，内置微信/支付宝扫一扫、付款码、乘车码、系统设置等预设，支持面板内新增、编辑、删除与一键重置。
- **触发条外观、开机自启与配置备份**
  - 屏幕边缘悬浮条支持按住滑动直达应用、轻点展开面板、长按上下拖动调整位置；首页支持左/右边缘、上下位置（`15% ~ 85%`）、透明度（`20% ~ 100%`）、高度（`64dp ~ 180dp`）、粗细（`5dp ~ 16dp`）与横屏自动隐藏防误触。
  - 支持 `BOOT_COMPLETED` 开机自启、`MY_PACKAGE_REPLACED` 覆盖安装恢复，以及可选的零事件无障碍服务（`OverlayAccessibilityService`，不读取屏幕内容，适配无障碍管理器自动拉起）；同时提供通知栏常驻快捷入口与下拉快捷设置磁贴（Quick Settings Tile）。
  - 支持通过系统文件选择器或剪贴板一键导出/导入全量 JSON 配置（触发条、模块排序、正则规则、应用置顶/隐藏/别名、常用文本分类与短语、快捷方式）。
- **Material You 莫奈动态取色**
  - 基于 Jetpack Compose Material 3：Android 12+ 通过 `dynamicLightColorScheme` / `dynamicDarkColorScheme` 跟随壁纸动态取色并支持深浅色模式自动切换；Android 12 以下回退到静态 `LightColors` / `DarkColors`。

## 项目结构

```text
app/src/main/java/com/ouo/launcher/
├── MainActivity.kt                  # 权限引导、服务开关、触发条外观、模块管理、隐藏应用与配置备份
├── core/
│   ├── OverlayModule.kt             # 悬浮窗模块扩展接口与宿主回调
│   ├── ModuleRegistry.kt            # 模块注册表与动态实例化
│   ├── ModuleConfig.kt              # 模块启用状态与排序持久化配置
│   ├── TriggerConfig.kt             # 触发条位置/外观/横屏隐藏/开机自启持久化配置
│   └── ConfigBackupManager.kt       # 全量配置 JSON 导出与导入
├── overlay/
│   ├── OverlayHostService.kt        # 前台常驻悬浮窗宿主服务
│   ├── EdgeTriggerHandleView.kt     # 边缘悬浮触发条
│   └── OverlayPanelView.kt          # 紧凑悬浮面板容器与可滚动 Tab 栏
├── module/
│   ├── launcher/                    # 首字母应用启动器、置顶/常用、隐藏/别名与安装监听
│   ├── clipboard/                   # 文本处理（正则/Base64/URL）与自定义正则规则存储
│   ├── snippets/                    # 常用文本（自定义分类短语 & 剪贴板历史）
│   └── quickactions/                # 快捷方式 / URL Scheme / Intent URI 面板与存储
├── theme/
│   └── MonetTheme.kt                # Jetpack Compose Material 3 莫奈动态主题
└── trigger/
    ├── LauncherTileService.kt       # 快捷设置磁贴入口
    ├── BootCompletedReceiver.kt     # 开机自启与覆盖安装恢复广播接收器
    └── OverlayAccessibilityService.kt # 可选零事件无障碍自动拉起服务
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
