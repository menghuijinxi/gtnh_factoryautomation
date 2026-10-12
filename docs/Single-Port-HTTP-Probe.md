# 同端口 HTTP / HTTPS 测试 mod

日期：2026-10-12。目标：GTNH 2.9.0-RC-1、Forge 10.13.4.1614、Minecraft 1.7.10、Java 25。

当前发行文件：`build/libs/singleport-http-probe-0.4.4.jar`。0.4.4 提供阿里云 DNS-01 自动签发、续签与证书热替换，安装时单独上传 JAR 与预填域名的 `singleporthttpprobe-tls.cfg`，只需填写两项 RAM 密钥，见[自动 HTTPS 证书](Automatic-HTTPS-Certificates.md)。下文 0.3.0 自签测试包是历史探测步骤，正式部署使用 0.4.4 自动证书配置。

2026-10-12 12:26 正式证书已签发并加载，公网状态报告 `ready` / `tlsAvailable=true`。12:28 复测自有域名仍返回未备案提示页，常规 HTTPS 握手被重置；诊断确认 TLS 服务、默认 CA 信任、证书域名及同端口游戏状态正常。当前证书功能已完成，普通浏览器的自有域名入口仍待服务商确认，详见[验收记录](Automatic-HTTPS-Certificates.md#验证边界)。

这是现有仅服务端更新 mod，mod ID 为 `singleporthttpprobe`。客户端不需要安装，可以与 Factory Automation 一起使用。0.3.0 在原有 Minecraft TCP 监听入口识别 HTTP、TLS ClientHello 和 Minecraft，提供页面、只读状态 JSON 与共用 mod 更新服务；不创建新的监听端口。更新功能及 C++ EXE 见[安装与使用](Client-Mod-Sync.md)。HTTPS 使用 JDK TLS 1.2 和目标实例已有的 Netty 4.0.10，不新增运行库依赖。

## 先验证公网 HTTPS

用户选择网页继续运行在游戏服务器上，使用商家域名与 21134 端口，不部署独立网页服务器。2026-10-12 安装前复测：商家域名 443 连接被拒绝；21134 的旧版 0.1.0 不提供 TLS，因此该次 HTTPS 握手失败不说明入口过滤 TLS。

**2026-10-12 安装 0.3.0 后公网 HTTPS 已验证通过。** 使用测试包的公开证书作为此次 curl 请求的信任依据，未关闭证书或主机名校验：主页返回 200 和“同端口 HTTPS 访问成功”，状态接口返回 200、`version=0.3.0`、`transport=https`、`tlsAvailable=true`；同端口明文 HTTP 状态接口也返回 200。此次主页及 API 未进入备案提示页。

使用系统默认信任库则返回 curl 错误 60，具体为 `SEC_E_UNTRUSTED_ROOT`。测试证书的签发者与持有者相同、SAN 包含 `vat-n68.mutong1.com`，所以用户看到的“不安全”对应自签证书不受信任；当前已验证的 HTTPS 由游戏 mod 和测试证书提供，不是商家替游戏端口提供了正式证书。正式浏览器信任、微软登录、AE 操作及完整客户端入服仍分别验收。

1. 停服，移出旧的 `singleporthttpprobe` JAR，同一 mod ID 仅保留测试包中的 0.3.0。先在独立测试环境验证后用于公网测试。
2. 解压 HTTPS 测试包，将其中 `mods/` 和 `config/` 文件上传到服务端游戏根目录对应文件夹。包内包含 mod、独立的 `singleporthttpprobe-tls.cfg` 与测试 `singleporthttpprobe-tls.p12`。原有更新配置使用 `singleporthttpprobe.cfg`。
3. 启服。日志应同时出现入口 `hook installed` / `attached` 和 `TLS 1.2 ready`；测试包的 TLS 配置已开启，无需更改端口。
4. 访问 **[HTTPS 状态接口](https://vat-n68.mutong1.com:21134/api/v1/status)** 或 **[HTTPS 页面](https://vat-n68.mutong1.com:21134/)**。测试证书是 30 天有效的自签证书，浏览器会提示不受信任；仅本次状态页测试临时继续访问，不导入系统信任库。受浏览器策略限制无法继续时，用下述 curl 校验测试证书。
5. 成功响应应含 `"version":"0.3.0"`、`"transport":"https"`、`"tlsAvailable":true`。同时检查原 HTTP、服务器列表及客户端入服。

本地测试可显式信任该测试证书，保留域名与证书校验：

```powershell
curl.exe --noproxy '*' --http1.1 --connect-timeout 5 --max-time 15 `
  --cacert 'D:/CMakeProject/gtnh_mod/build/libs/singleport-https-test-certificate.pem' `
  'https://vat-n68.mutong1.com:21134/api/v1/status'
```

此测试包包含一次性测试私钥，只用于公网 TLS/HTTP 探测，不是正式身份服务的证书。**测试通过只证明同端口 HTTPS 可达，不证明已取得浏览器信任的正式证书或微软登录已可用。** 下一步再确认商家能否提供适用于该主机名的证书与私钥、域名验证协作或已有 TLS 终止服务；商家网站展示的公开证书不能当作本 mod 的服务端私钥。若商家不提供，则再实测自有域名及 DNS-01 正式证书方案。

测试后将独立 TLS 配置的 `tls.enabled` 关闭，或替换为正式证书。默认安装单独 JAR 时 TLS 关闭，不自动生成或申请证书；加载失败时日志给出原因，HTTPS 不可用，HTTP 与原游戏分支继续工作。

## 安装与访问

1. 停止服务器，移出旧版本，在服务端 `mods/` 目录放入 `singleport-http-probe-0.3.0.jar`，再启动服务器。先使用独立测试实例验证安装；不要在游戏运行时替换 JAR。
2. 查看启动日志，应出现 `HTTP probe hook installed` 和 `HTTP probe attached to the existing Minecraft TCP listener`。如果提示 `hook was NOT installed`，连接入口不匹配，需要提供该段日志排查。
3. 浏览器明确输入 **[http://vat-n68.mutong1.com:21134/](http://vat-n68.mutong1.com:21134/)**，应显示“同端口 HTTP 访问成功”。默认单独安装 JAR 时未配置 TLS；要测试 HTTPS，请按上节安装测试包或提供自己的 PKCS12 证书。
4. 状态接口：**[http://vat-n68.mutong1.com:21134/api/v1/status](http://vat-n68.mutong1.com:21134/api/v1/status)**。

状态成功示例：

```json
{"ok":true,"mod":"singleporthttpprobe","version":"0.3.0","minecraft":"1.7.10","transport":"http","tlsAvailable":false,"sharedMinecraftPort":true}
```

服务器停止后页面与接口也会停止。0.1.0 已验证公网 HTTP 可达性；0.2.0 新增签名清单和下载；0.3.0 的公网 HTTPS 主页及状态已通过测试证书校验，正式可信证书尚未配置。身份认证、自动续签及 AE 功能仍见[设计文档](Web-Device-API-and-AE-Design.md)。

## 如何判断结果

| 现象 | 判断与下一步 |
| --- | --- |
| 页面或 JSON 正常返回 | 该次 HTTP 请求已通过公网入口并到达 mod，普通浏览器的同端口方案得到验证 |
| HTTPS 返回 0.3.0 且 transport=https | TLS 与解密后的 HTTP 均到达游戏 mod；继续单独验证正式证书和浏览器访问 |
| 只有证书不受信任提示，curl 指定测试证书后成功 | TLS 通道成立；当前是自签测试身份，尚非正式证书 |
| 日志有 TLS handshake_succeeded 但页面异常 | TLS 已到达 mod；排查 HTTP 响应、页面及浏览器行为 |
| 启动日志 TLS ready，但访问时无 TLS 日志 | 检查公网地址与入口透传；与配置加载失败、客户端证书拒绝分别判断 |
| 浏览器失败，日志有 `HTTP connection detected` | 数据已到达 mod；结合 `HTTP request received` 及响应码排查 HTTP 处理或浏览器行为 |
| 浏览器失败，启动日志有 attached，但没有 HTTP 检测日志 | 可能被商家入口过滤，也可能是请求地址、浏览器 HTTPS 升级或网络问题；进一步在服务端本机或商家测试环境确认 |
| 没有 hook installed 或 attached 日志 | 优先确认 JAR 放在正确的服务端 `mods/`、已重启，以及是否为目标 Forge 版本 |
| 玩家入服或服务器列表 ping 异常 | 移除测试 JAR 并重启，记录服务端错误日志，修复兼容性后再测试 |

HTTP 日志每种类型最多每秒一条，因此短时间重复访问不保证每次都产生记录。本机复测可以使用：

```powershell
curl.exe --noproxy '*' --http1.1 --connect-timeout 5 --max-time 10 `
  'http://vat-n68.mutong1.com:21134/api/v1/status'
```

GET/HEAD 支持页面与状态接口；未知路径返回 404。0.5.0 的 HTTPS 账号路由还支持 POST，见[游戏绑定网页账号](Game-Bound-Web-Accounts.md)。每次响应后关闭 HTTP 连接，设有请求大小和读取超时限制；更新与状态接口不访问库存。

## 关闭与卸载

首次启动生成 `config/singleporthttpprobe.cfg`。`general.enabled=false` 后重启可关闭分流；`logRequests=false` 可关闭请求日志。

完全卸载：停止服务器，移除测试 JAR，再启动。mod 不注册方块、物品；0.5.0 增加存档内网页账号文件，卸载时保留该文件以便重新安装。

## 实现与构建

源码独立放在 `port-probe/`，通过根项目的固定 Forge/Netty 编译环境构建。发行 JAR 仅包含本测试 mod 的类和资源，不包含 Factory Automation、Minecraft、Netty 或其他 mod。

```powershell
./scripts/build-port-probe.ps1
./scripts/package-https-probe.ps1
```

运行 JVM 与测试使用 Java 25，测试 mod 编译为 Java 8 API/字节码。测试 mod 不直接引用需要混淆映射的 Minecraft 类或成员，因此不需要重混淆；核心转换器使用目标类的名称及稳定的 JDK/Netty 调用描述符，在游戏进程中替换 TCP 子连接初始化器。

协议判断完成后才运行原 Minecraft 初始化器，保留握手字节并补发一次连接激活事件。HTTP/HTTPS 分支不创建 Minecraft `NetworkManager`。TLS 识别检查记录版本、长度和 ClientHello 前缀，兼容 TCP 分片；Minecraft 包长恰为 22 时仍按原协议处理，不只凭首字节决定。转换器排除单人游戏的本地内存连接，对入口不匹配的情况保留原类并明确记录错误。

## 验证范围

0.3.0 的 13 项测试已通过，覆盖 HTTP 分片、Minecraft 分片及数据保留、旧版 ping、连接激活次数、HTTP 状态/HEAD/错误路由、配置关闭、目标 Forge 入口字节码转换、自动签名快照、实际 C++ EXE 下载与版本同步、Prism 包装命令和 246 个实际 GTNH JAR 的身份校验，并新增 TLS ClientHello 分片、Minecraft/TLS 首字节碰撞，以及真实 TCP 的证书校验、TLS 1.2、HTTPS 页面/状态/HEAD 和错误证书加载测试。格式检查及 JAR 构建通过，发行 JAR 的 14 个类均为 Java 8 字节码。更新器 CTest 另验证匹配、冲突、路径安全、摘要和中断恢复。

测试进程加载经过转换的实际 Forge `NetworkSystem` 和其 TCP 初始化器，使用真实回环 TCP 连接验证同一监听端口的 HTTP、HTTPS 和游戏分支；TLS 客户端显式信任此次生成的测试证书并核对主机名，未关闭证书校验。该测试不启动整合包或加载存档，不能替代目标托管服务器的 Forge 入服、其他 coremod 兼容性及公网验收。
