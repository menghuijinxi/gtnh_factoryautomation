# 同端口 HTTP 测试 mod

日期：2026-10-12。目标：GTNH 2.9.0-RC-1、Forge 10.13.4.1614、Minecraft 1.7.10、Java 25。

发行文件：`build/libs/singleport-http-probe-0.2.0.jar`。

这是单独的服务端 mod，mod ID 为 `singleporthttpprobe`。客户端不需要安装，可以与 Factory Automation 一起使用。它在原有 Minecraft TCP 监听入口识别 HTTP，然后提供页面、只读状态 JSON 和共用 mod 更新服务；没有端口配置，也不创建新的监听端口。0.2.0 的更新功能及 C++ EXE 见[安装与使用](Client-Mod-Sync.md)。

## 安装与访问

1. 停止服务器，移出旧的 0.1.0，在服务端 `mods/` 目录放入 `singleport-http-probe-0.2.0.jar`，再启动服务器。先使用独立测试实例验证安装；不要在游戏运行时替换 JAR。
2. 查看启动日志，应出现 `HTTP probe hook installed` 和 `HTTP probe attached to the existing Minecraft TCP listener`。如果提示 `hook was NOT installed`，连接入口不匹配，需要提供该段日志排查。
3. 浏览器明确输入 **[http://vat-n68.mutong1.com:21134/](http://vat-n68.mutong1.com:21134/)**，应显示“同端口 HTTP 访问成功”。本测试版只提供 HTTP，地址不要写成 HTTPS；浏览器自动升级为 HTTPS 时，需要允许该地址使用 HTTP。
4. 状态接口：**[http://vat-n68.mutong1.com:21134/api/v1/status](http://vat-n68.mutong1.com:21134/api/v1/status)**。

状态成功示例：

```json
{"ok":true,"mod":"singleporthttpprobe","version":"0.2.0","minecraft":"1.7.10","transport":"http","sharedMinecraftPort":true}
```

服务器停止后页面与接口也会停止。0.1.0 已验证公网 HTTP 可达性；0.2.0 新增签名清单和下载，HTTPS、身份认证及 AE 功能仍见[可行性报告](Single-Port-HTTP-Launcher-and-AE-Feasibility.md)。

## 如何判断结果

| 现象 | 判断与下一步 |
| --- | --- |
| 页面或 JSON 正常返回 | 该次 HTTP 请求已通过公网入口并到达 mod，普通浏览器的同端口方案得到验证 |
| 浏览器失败，日志有 `HTTP connection detected` | 数据已到达 mod；结合 `HTTP request received` 及响应码排查 HTTP 处理或浏览器行为 |
| 浏览器失败，启动日志有 attached，但没有 HTTP 检测日志 | 可能被商家入口过滤，也可能是请求地址、浏览器 HTTPS 升级或网络问题；进一步在服务端本机或商家测试环境确认 |
| 没有 hook installed 或 attached 日志 | 优先确认 JAR 放在正确的服务端 `mods/`、已重启，以及是否为目标 Forge 版本 |
| 玩家入服或服务器列表 ping 异常 | 移除测试 JAR 并重启，记录服务端错误日志，修复兼容性后再测试 |

HTTP 日志每种类型最多每秒一条，因此短时间重复访问不保证每次都产生记录。本机复测可以使用：

```powershell
curl.exe --noproxy '*' --http1.1 --connect-timeout 5 --max-time 10 `
  'http://vat-n68.mutong1.com:21134/api/v1/status'
```

GET/HEAD 支持页面与状态接口；未知路径返回 404，其他方法返回 405。每次响应后关闭 HTTP 连接，设有请求大小和读取超时限制。接口不访问世界、库存或玩家身份。

## 关闭与卸载

首次启动生成 `config/singleporthttpprobe.cfg`。`general.enabled=false` 后重启可关闭分流；`logRequests=false` 可关闭请求日志。

完全卸载：停止服务器，移除测试 JAR，再启动。mod 不注册方块、物品或存档数据。

## 实现与构建

源码独立放在 `port-probe/`，通过根项目的固定 Forge/Netty 编译环境构建。发行 JAR 仅包含本测试 mod 的类和资源，不包含 Factory Automation、Minecraft、Netty 或其他 mod。

```powershell
./scripts/build-port-probe.ps1
```

运行 JVM 与测试使用 Java 25，测试 mod 编译为 Java 8 API/字节码。测试 mod 不直接引用需要混淆映射的 Minecraft 类或成员，因此不需要重混淆；核心转换器使用目标类的名称及稳定的 JDK/Netty 调用描述符，在游戏进程中替换 TCP 子连接初始化器。

协议判断完成后才运行原 Minecraft 初始化器，保留握手字节并补发一次连接激活事件。HTTP 分支不创建 Minecraft `NetworkManager`。转换器排除单人游戏的本地内存连接，对入口不匹配的情况保留原类并明确记录错误。

## 验证范围

Java 25 运行的 11 项测试已通过，覆盖 HTTP 分片、Minecraft 分片及数据保留、旧版 ping、连接激活次数、HTTP 状态/HEAD/错误路由、配置关闭、目标 Forge 入口字节码转换、自动签名快照、实际 C++ EXE 下载与版本同步、Prism 包装命令和 246 个实际 GTNH JAR 的身份校验。更新器 CTest 另验证匹配、冲突、路径安全、摘要和中断恢复。

另在测试进程中加载经过转换的实际 Forge `NetworkSystem` 和其 TCP 初始化器，使用真实回环 TCP 连接确认：同一个监听端口返回状态 JSON；HTTP 不创建 `NetworkManager`；游戏分支正确进入 `HANDSHAKING` 并保留原分包器和连接管理器。该测试不启动整合包或加载存档，不能替代目标托管服务器的 Forge 入服、其他 coremod 兼容性及公网验收。
