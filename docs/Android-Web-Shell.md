# 安卓网页端 APK

实现日期：2026-10-14。应用名 **GTNH 网页端**，包名 `dev.gtnh.webshell`，当前版 `1.0.1`，支持 Android 8.0 及以上。

发行文件：`build/android/gtnh-web-shell-1.0.1.apk`。首次安装没有预设服务器，由用户填写网页端 URL。可保存多个服务器，顶部随时进入列表切换、编辑、删除和新增；下次启动恢复上次选择。

`1.0.1` 取消应用内 HTTPS 证书错误拦截，接受自签名、过期和域名不匹配证书，并允许 HTTPS 页面加载 HTTP 资源。HTTPS 仍加密，但不再用证书验证服务器身份。沿用首版签名，支持覆盖安装更新。

工程、构建方法、签名密钥备份要求、会话规则和验证边界见 [Android 工程说明](../android-web-shell/README.md)。该工程独立构建，不改动 GTNH 实例或 Minecraft mod 的构建配置。
