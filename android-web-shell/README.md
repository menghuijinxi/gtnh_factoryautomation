# GTNH 网页端 Android 容器

独立 Android 工程，应用名 **GTNH 网页端**，包名 `dev.gtnh.webshell`。兼容 Android 8.0 及以上，使用系统 Android WebView 展示用户选择的网页端，不预置服务器地址、账号或网页副本。

## 使用

1. 安装发行 APK，首次打开点击“添加服务器”，填写名称和网页端网址。
2. 支持域名 / IP、端口和路径；未填写协议时补全 HTTPS，也可明确填写 HTTP。
3. 在网页里使用对应服务器的登录账号，原有库存、合成、接口、配方等功能继续由网页提供。
4. 顶部“服务器”按钮始终可用。在列表中点击卡片切换，通过卡片右侧菜单编辑或删除；底部可继续添加。
5. 下次启动会进入上次选择的服务器。删除当前服务器后返回列表，由用户选择下一个。

菜单提供刷新、回到配置的首页、在系统浏览器打开和清除全部网页登录数据。连接失败或 HTTP 错误时仍可重试或切换服务器。Android 返回键先返回当前服务器的网页历史，到入口后回到服务器列表。切换时销毁旧 WebView，不保留上一服务器的返回历史。

网址和选择状态只保存在本机。账号会话遵循 WebView 的 Cookie / 网页存储规则，Cookie 与浏览器一样按域名管理；同域名的不同端口可能共用 Cookie。清除全部网页登录数据会退出所有网站，保留服务器列表。网页文件选择使用系统选择器，普通文件下载交给系统浏览器，浏览器可能需要再次登录。不注入 JavaScript 原生接口、不开放本地文件读取。

`1.0.1` 按用户要求直接继续访问存在证书错误的 HTTPS 网页，包括自签名、过期和域名不匹配证书，并允许 HTTPS 页面中的 HTTP 资源。HTTPS 仍使用加密连接，但证书不再确认服务器身份；TLS 握手失败等底层连接错误仍会返回连接失败页面。该行为仅作用于本应用的 WebView，系统浏览器按自身规则处理证书。

## 构建

Gradle 使用项目约定的 Java 25，Java 源码 / 字节码目标为 17，由 Android 工具转换为 DEX。固定 AGP 9.1.1、Gradle 9.7.1、compile / target SDK 36、Build Tools 36.0.0；不加入 Minecraft 主工程的 Gradle 模块。

先安装 Android SDK 的 `platforms;android-36`、`build-tools;36.0.0`、`platform-tools`，默认 SDK 路径为当前进程 `%LOCALAPPDATA%/Android/Sdk`。在仓库根目录运行：

```powershell
./scripts/build-android-web-shell.ps1
# 指定其他 SDK 路径：
./scripts/build-android-web-shell.ps1 -AndroidSdkDirectory 'D:/Android/Sdk'
```

默认运行地址 / 服务器列表单元测试、Android Lint 和发行构建，校验 APK 签名后复制至 `build/android/gtnh-web-shell-1.0.1.apk`，同目录提供 SHA-256 文件。Android Studio 可直接打开本目录。

首次构建会创建独立的发行签名密钥，保存在忽略提交的 `.signing/release.jks`，密码 / 别名保存在忽略提交的 `signing.properties`。**请一起备份这两个文件，后续更新必须沿用同一签名**。分发时只发送 APK；不要发送签名文件、SDK、本地配置或测试 APK。更新时增加 `app/build.gradle.kts` 中的 `versionCode` 和 `versionName`。

## 验证

JVM 测试覆盖首次空列表、地址规范化、IP / IPv6 / 国际化域名、非法协议 / 凭据 / 端口、重复地址、切换与重启恢复、编辑 / 删除及损坏配置恢复。发布前运行 Lint、APK 签名和 manifest 检查。

2026-10-14 `1.0.1` 验证结果：20 项 JVM 测试通过，发行 Lint 为 0 错误（3 条平台兼容 / 新版本提示），发行 APK 的 v2 签名验证通过；Android 16 / API 36 模拟器完成 59 项检查，涵盖首次空配置、网页加载与返回、两个服务器切换、Cookie / 网页存储保留、编辑、Activity 重启恢复、HTTP 503 页面与切换、删除当前服务器，以及自签名 / 过期 / 域名不匹配证书下的 HTTPS 页面、HTTPS fetch 和从非 loopback 地址加载 HTTP 脚本。测试服务仅运行在独立模拟器内；测试页面与证书只存在于测试 APK，未打包进发行版。`1.0.0` 与 `1.0.1` 的签名证书一致。

如需复测，先启动独立 Android 模拟器，然后在仓库根目录执行：

```powershell
./scripts/test-android-web-shell.ps1 -EmulatorSerial emulator-5554
```

该脚本只允许模拟器，会重置测试 APK 内的服务器列表。报告和五张截图保存在 `build/android/device-test/`；正式发行仍使用不含测试代码的 release APK。TLS fixture 使用仅在测试 APK 中的自签名、过期、域名不匹配证书，不连接真实服务器。

完整网页功能取决于服务器可达性、服务器版本与手机 WebView 版本。手机端应安装最新版系统 WebView；实际网页登录和 AE 操作还需要在用户自己的服务器上验收。

构建版本依据 [Android 官方 AGP 9.1 兼容表](https://developer.android.com/build/releases/agp-9-1-0-release-notes) 与 [Gradle Java 兼容表](https://docs.gradle.org/current/userguide/compatibility.html)；WebView 文件选择依据 [WebChromeClient 官方接口](https://developer.android.com/reference/android/webkit/WebChromeClient)。
