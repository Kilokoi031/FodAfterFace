# FodAfterFace（人脸解锁后移除指纹）

[![Release](https://img.shields.io/github/v/release/Kilokoi031/FodAfterFace?label=Release)](https://github.com/Kilokoi031/FodAfterFace/releases/latest)
[![Build](https://github.com/Kilokoi031/FodAfterFace/actions/workflows/release.yml/badge.svg)](https://github.com/Kilokoi031/FodAfterFace/actions/workflows/release.yml)

一个独立的 LSPosed 模块：**当人脸解锁成功并停留在锁屏界面时，自动移除屏下指纹图标与动画**。

它是从 [HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced)（作者 Lewewe，AGPL-3.0）中把 `fodface` 这个功能单独抽取出来做成的独立模块，去掉了音乐锁屏等所有其他功能，只保留这一个开关。

## 功能原理

原项目里这个功能叫 **fodface**（"fingerprint after face unlock"），实现位于 `Main.java`。核心机制：

1. Hook `MiuiGxzwManager.updateGxzwState()`。当检测到"人脸解锁成功且停留在锁屏"时，临时把厂商自己的 `mDisableLockScreenFod` 字段置为 `true`，让系统自己 dismiss 掉锁屏上的指纹窗口，调用结束后立即恢复原值——不会覆盖锁屏主题自身设置的值，也不会影响支付、密码管理器等应用自己的指纹验证弹窗。
2. Hook `MiuiGxzwManager.dismissGxzwIconView()`，在息屏（doze）开始的瞬间把指纹的显示改成隐藏，避免指纹图标在屏幕静止的约 1 秒里闪回。
3. Hook `BiometricUnlockControllerInjector.onBiometricAuthenticated()` 和 `BiometricUnlockController.resetMode()` 的 lambda，在人脸状态变化时重新触发 `updateGxzwState()`。

"人脸解锁成功且停留锁屏"通过系统接口 `IMiuiFaceUnlockManager.isFaceUnlockSuccessAndStayScreen()` 判断——这是厂商自己的答案，拿不到时保持指纹不隐藏（宁可看到指纹，也不误藏）。

## 环境要求

- HyperOS（需有屏下指纹传感器；没有屏下指纹的机型本模块不起作用）
- 已 Root，并安装 LSPosed（现代 Xposed API，API 102）
- 作用域：仅勾选「系统界面 / SystemUI」（`com.android.systemui`）

## 下载安装

从 [Releases](https://github.com/Kilokoi031/FodAfterFace/releases) 页面下载最新的 `FodAfterFace-vX.Y.Z-hyperos4-release.apk`：

1. 安装 APK。
2. 在 LSPosed 中启用本模块，作用域只勾选「系统界面 / SystemUI」（`com.android.systemui`）。
3. 重启系统界面（可在模块设置页用「重启系统界面」按钮，需 root；或直接重启手机）。
4. 打开模块设置页，用开关控制启用/关闭；开关即时生效。

> 仓库不包含发布签名密钥（`.gitignore` 已排除）。自行编译时会自动回退到 debug 签名，产物同样可安装，只是与 Release 的签名不同，无法覆盖升级。

## 设置界面

设置页使用 **miuix**（`top.yukonga.miuix.kmp`，MIUI/HyperOS 风格的 Compose 组件库）编写，按 HyperOS 4 设计规范实现，布局仿照系统「更多电池功能」页面：

- 顶部大标题（`title1` 文本 token，32sp），一个白色 Card（16dp 圆角）内是标准 preference 列表项（`SwitchPreference` / `ArrowPreference`，整行可点、带系统按压反馈），项间内缩分隔线，底部是 `footnote1` token 的灰色脚注。字体、字号、间距、颜色均走 miuix 的 token，与系统设置页保持一致。
- **人脸解锁后移除指纹**：写入模块的 `module` SharedPreferences，Hook 侧即时生效。
- **隐藏桌面图标**：桌面入口被放在 `activity-alias` 上，关闭时只禁用该别名，`SettingsActivity` 本身始终保留 LSPosed 的 `MODULE_SETTINGS` 入口——图标藏起来后，仍可从 LSPosed 管理器进入本设置页。
- **重启系统界面**：`ArrowPreference` 整行可点（右侧箭头），通过 `su -c "kill $(pidof com.android.systemui)"` 杀掉 SystemUI 进程，由 Android 自动拉起，使模块设置重新载入；无 root / 授权被拒会给出 Toast 提示。

> 说明：HyperOS 4 的「柔光玻璃」材质有硬件门槛（骁龙 8 至尊版 / 天玑 9500 / 玄戒 O1 及以上），且需要 backdrop 采样；本模块用的是与系统设置页一致的常规卡片样式，不依赖玻璃材质，兼容性更好。

## 编译

工程使用 Gradle 9.7.1 + Android Gradle Plugin 9.4.0（内置 Kotlin 支持）+ Jetpack Compose + miuix 0.9.5-rc06，compileSdk 37.2、minSdk 35、Java 17、现代 Xposed API 102。用 Android Studio 打开本目录，或命令行：

```bash
./gradlew :app:assembleRelease
```

产物在 `app/build/outputs/apk/release/`。`io.github.libxposed:api` 是 `compileOnly`，由框架在运行时提供，不会打进 APK。

### 自动发布（GitHub Actions）

仓库内置 `.github/workflows/release.yml`：推送 `v*` 标签即可由 CI 自动构建 APK 并创建 GitHub Release（附件名 `FodAfterFace-vX.Y.Z-hyperos4-release.apk`，说明取 `RELEASE_NOTES.md`）。

签名密钥**不入库**，以仓库级 Secret `RELEASE_KEYSTORE_BASE64`（密钥文件的 base64）提供；CI 会把它还原成 `app/fodafterface.jks`，`build.gradle.kts` 检测到该文件即自动使用 release 签名，因此 Release 产物的签名与本地构建完全一致，可直接覆盖升级。Secret 缺失时回退 debug 签名。

## 来源与许可证

- 本项目整体以 **AGPL-3.0-only** 发布，全文见 [LICENSE](LICENSE)。
- 代码来源、改编说明与第三方致谢见 [NOTICE](NOTICE)。
- 原始项目：HyperMusicCover-Enhanced（Lewewe, AGPL-3.0）→ 基于 HyperMusicCover（zyl6932, AGPL-3.0）；指纹机制参考 HyperTweak（TakeKazeX, GPL-3.0）。

## 工程结构

```
FodAfterFace/
├── app/src/main/java/com/kilokoi/fodafterface/
│   ├── Main.java            模块入口 + 指纹移除核心逻辑
│   ├── Xp.java              反射 / Hook 工具（原项目的精简版）
│   ├── SettingsActivity.kt  miuix 风格设置页（开关 + 隐藏图标 + 重启系统界面）
│   └── RootShell.kt         root 命令执行（su -c）
├── app/src/main/resources/META-INF/xposed/
│   ├── java_init.list       入口类声明（API 102）
│   ├── module.prop          模块元数据（API 102）
│   └── scope.list           作用域：com.android.systemui
├── app/src/main/AndroidManifest.xml
└── .gitignore               排除签名密钥与本地配置
```
