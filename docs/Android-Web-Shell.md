# 安卓网页端 APK

2026-12-05 新增独立原生 Android 应用“GTNH 掌上工厂”，包名 `dev.gtnh.nativeae`，不使用本页描述的 WebView 壳。登录页参考手机 QQ，原生控件对接服务端接口并内置公共物品资料/纹理。工程、发行包和验证范围见 [原生 Android 说明](../native-android/README.md)。旧壳工程保留，未覆盖其签名或版本。

实现日期：2026-10-14。应用名 **GTNH 网页端**，包名 `dev.gtnh.webshell`，当前版 `1.0.1`，支持 Android 8.0 及以上。

发行文件：`build/android/gtnh-web-shell-1.0.1.apk`。首次安装没有预设服务器，由用户填写网页端 URL。可保存多个服务器，顶部随时进入列表切换、编辑、删除和新增；下次启动恢复上次选择。

`1.0.1` 取消应用内 HTTPS 证书错误拦截，接受自签名、过期和域名不匹配证书，并允许 HTTPS 页面加载 HTTP 资源。HTTPS 仍加密，但不再用证书验证服务器身份。沿用首版签名，支持覆盖安装更新。

工程、构建方法、签名密钥备份要求、会话规则和验证边界见 [Android 工程说明](../android-web-shell/README.md)。该工程独立构建，不改动 GTNH 实例或 Minecraft mod 的构建配置。
