## FodAfterFace v1.3.6

HyperOS 4 / MIUI 的 LSPosed 模块：**人脸解锁成功并停留在锁屏时，自动隐藏屏下指纹图标，并恢复指纹区域的触摸操作**。

### 下载

从本页下载 `FodAfterFace-v1.3.6-hyperos4-release.apk`（约 23 MB），安装后按下面的步骤启用。

### 使用步骤

1. 安装 APK。
2. 打开 **LSPosed → 模块 → FodAfterFace**，启用模块，作用域只勾选 **「系统界面 / SystemUI」**（`com.android.systemui`）。
3. 重启系统界面：在模块设置页点「重启系统界面」（需 root），或直接重启手机。
4. 进入模块设置页，用「人脸解锁后移除指纹」开关控制启用/关闭，开关即时生效。

### 本版本包含

- **人脸解锁后移除指纹**（核心功能）：人脸解锁成功并停留在锁屏时隐藏屏下指纹图标与动画。
- **隐藏桌面图标**：隐藏后仍可从 LSPosed 管理器进入本设置页。
- **重启系统界面**：root 方式重启 SystemUI，让设置立即生效。
- miuix 风格单页设置界面，遵循 HyperOS 4 设计规范，状态栏图标随主题自动反色。

### 兼容性

- 需要有屏下指纹传感器的机型；无屏下指纹的机型本模块不产生效果。
- 需要 Root + LSPosed（现代 Xposed API 102）。
- 编译目标：compileSdk 37.2 / minSdk 35 / targetSdk 37，Java 17。

> 本项目整体以 AGPL-3.0-only 发布。功能源自 HyperMusicCover-Enhanced（Lewewe, AGPL-3.0），详见仓库中的 NOTICE。
