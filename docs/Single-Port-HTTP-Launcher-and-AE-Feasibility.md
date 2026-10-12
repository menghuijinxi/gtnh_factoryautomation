# 同端口 HTTP、自动更新启动器与 AE 网页操作可行性报告

调研日期：2026-10-10，Asia/Hong_Kong。

目标基线：GTNH **2.9.0-RC-1**、Minecraft **1.7.10**、Forge **10.13.4.1614**、AE2 **rv3-beta-1073-GTNH**、Java **25**。

本报告针对三个需求：服务器沿用现有端口提供 HTTP 通讯；独立 Windows EXE 检查更新并启动整合包；浏览器访问页面，查询 AE 网络并提交合成订单。初次调研完成源码、二进制接口及官方资料核对，后续原型和验证进展见以下更新记录。

2026-10-11 更新：已按用户要求制作独立的 **Single Port HTTP Probe 0.1.0** 测试 mod，提供同端口 HTTP 页面和只读状态接口，见[安装与本地验证说明](Single-Port-HTTP-Probe.md)。用户安装后，公网主页与状态接口均返回 200，Minecraft 状态仍正常；同端口 HTTP 公网可达性已经验证，HTTPS、自动更新和 AE 网页功能尚未实现。

2026-10-12 更新：已构建 **Single Port HTTP Probe 0.2.0 + C++ 更新器 0.1.1**，实现服务器自动生成共用 mod 签名清单、同端口下载、客户端补齐与版本双向对齐、额外 mod 保留、事务恢复、Prism 启动前同步和运行锁。使用说明及已完成／待验收范围见[更新器安装与使用](Client-Mod-Sync.md)；托管服务器需安装新版后验证下载。HTTPS 和 AE 网页操作仍未实现。

0.1.1 按用户要求简化首次使用：默认直接按服务器地址同步，不再要求填写或核对公钥指纹；严格发布者身份校验保留为可选配置。

2026-10-12 补充：[客户端共用 mod 同步方案](Client-Update-Architecture.md) 核对了本机 Prism 11.1.1 和启动前命令。用户已选择服务器自动收集共用 mod、C++ 静态链接独立 EXE、Prism 启动前同步；客户端 mod 版本较低或较高都对齐服务器，额外和客户端专用 mod 保留，服务端专用 mod 排除。

用户补充的部署约束：使用购买的 Minecraft 托管服务器，不能自定义端口，只能复用已分配的 Minecraft TCP 端口。以下以 **mod 在现有游戏监听入口内分流**为主方案，不要求增加端口、改变游戏绑定或安装独立网关。

2026-10-12 网页方案更新：用户已确认正版验证，选择微软账户关联、通用设备注册 API、新 ME 网页接口及可注册团队范围。AE 网页访问默认开启“仅同团队访问”，同时检查 AE 权限；玩家手动关闭该选项后才解除团队限制，无安全终端也不会自动解除默认团队限制。具体契约与第一版行为以[网页设备 API 与 AE 访问设计](Web-Device-API-and-AE-Design.md)为准；下文的游戏内配对、在线玩家首版及独立网络路由属于早期候选，已由新方案调整。当前仍未实现 HTTPS、微软登录或 AE 网页操作。

2026-10-12 HTTPS 优先验证：用户要求网页继续运行在游戏服务器上，避免额外托管成本，先测试商家域名 `vat-n68.mutong1.com:21134`。已构建 **0.3.0**，新增可配置 PKCS12 与 TLS 1.2 分流，并制作含自签测试证书的上传包。Java 25 / Netty 4.0.10 的真实单端口 HTTP、HTTPS 和 Minecraft 分支测试通过；公网服务器仍报告旧版 0.1.0，需安装新版验收。商家域名 443 当前拒绝连接、21134 旧版 TLS 握手失败，不能据此断定新 TLS 分支不可达。自有未备案域名的提示页与商家域名分别验证；外部网页/中转保留为失败后的候选，不是当前部署要求。[安装与验收](Single-Port-HTTP-Probe.md)、[正式证书候选](Web-Device-API-and-AE-Design.md#81-阿里云-dns-自动签发与续签)。

2026-10-12 安装后验证：公网已运行 **0.3.0**。以测试包公开证书作为本次 curl 的信任依据，保留证书及主机名校验，HTTPS 主页与状态接口均返回 200；状态包含 `transport=https`、`tlsAvailable=true`，同端口 HTTP 也正常。页面未进入备案提示页；系统默认信任时错误为 `SEC_E_UNTRUSTED_ROOT`，证实“不安全”来自自签证书。网页留在游戏服务器的 HTTPS 通道已经成立，下一步取得正式可信证书，当前无需部署外部中转。

## 1. 结论

**技术上可行。Minecraft 与 HTTP/HTTPS 可以共用同一个对外 TCP 端口，例如 25565。关键是由同一个入口接收连接，再按起始数据识别协议。**

游戏客户端仍连接原游戏地址；EXE 使用已验证的同端口更新服务。浏览器访问 `https://服务器域名:已分配公网端口/`；商家域名的公网 HTTPS 页面及状态已通过测试证书验证，正式可信证书待配置。每条连接选择一种协议，浏览器不需要实现 Minecraft 协议。自有域名的备案跳转不能直接作为商家域名网页不可用的结论。

**当前选择：更新与网页均复用游戏 TCP 端口，由现有服务端更新 mod 提供 HTTP/HTTPS，先完成商家域名的公网 HTTPS 探测。** 游戏服务器不增加监听端口，当前不部署独立网页服务器；网页、下载和 AE 操作均随游戏进程启停。

托管平台限制“不能自定义端口”本身不妨碍这种实现。2026-10-11 已确认本次公网 HTTP 可达；2026-10-12 安装 0.3.0 后 HTTPS 页面及状态也正常，说明当前商家入口允许这些请求到达 mod。入口具体内部结构未确认，正式可信证书与身份功能仍待验收。

三个功能的可行性不同：

| 功能 | 判断 | 已找到的基础 | 待验证重点 |
| --- | --- | --- | --- |
| 同端口 HTTP 页面与 JSON API | 可行，需要网络入口适配 | Minecraft 已有 Netty TCP 管线；现有 Netty JAR 包含 HTTP 编解码器 | 分流注入位置、连接生命周期、与整合包其他网络修改的兼容性 |
| 同端口 HTTPS | 0.3.0 已实现，本地及公网测试证书验证通过 | TLS 1.2、PKCS12、旧 Netty `SslHandler(SSLEngine)` | 正式可信证书、微软登录及完整游戏入服分别验收 |
| EXE 检查并更新客户端文件 | 可行 | HTTP 清单、文件摘要、下载与本地安装 | 更新事务、文件锁、版本回滚、客户端与服务端文件区分 |
| EXE 启动整合包 | 可行，优先调用 Prism | Prism 官方支持 `--launch`，也提供 `--server` | 本机 Prism 的实际命令行行为与 1.7.10 自动入服效果 |
| 网页查询 AE 库存、可合成物品、CPU | 可行 | 固定版本 AE2 的存储、合成及 CPU 接口 | 权限、快照性能、网络及区块加载状态 |
| 网页提交 AE 合成订单 | 可行 | `ICraftingGrid.beginCraftingJob`、`submitJob` | 玩家动作来源、二次权限检查、防止重复提交 |
| 玩家退出游戏后仍可下单 | 可实现，但应作为单独阶段 | AE 有整数玩家 ID 权限检查；可设计机器请求端 | 离线动作来源、授权语义、订单持久化与输出归属 |

除后续已完成的同端口 HTTP 公网探测外，这些判断仍是静态调研结论，不代表已通过全部 GTNH 服务端验收。

## 2. 为什么能够复用端口

TCP 端口用于建立连接；收到的数据如何解释，由应用决定。一个监听器可以在收到起始数据后选择 Minecraft、HTTP 或 TLS 处理器。Netty 官方有动态切换协议管线的 [PortUnificationServerHandler 示例](https://netty.io/4.1/xref/io/netty/example/portunification/PortUnificationServerHandler.html)。它用于证明这种方式成立；其中的 4.1 API 不能直接照搬到本项目的 4.0.10。

```mermaid
flowchart LR
    MC[游戏客户端] --> PORT[同一个 TCP 端口 25565]
    EXE[更新启动器 EXE] --> PORT
    WEB[浏览器] --> PORT
    PORT --> DETECT[识别连接起始数据]
    DETECT -->|Minecraft| GAME[原有 Minecraft / Forge 管线]
    DETECT -->|HTTP| HTTP[页面 / 更新清单 / 文件 / JSON API]
    DETECT -->|TLS| TLS[TLS 解密后进入 HTTP 管线]
    HTTP --> QUEUE[有界请求队列]
    TLS --> HTTP
    QUEUE --> TICK[服务器主线程校验并操作 AE]
```

实现时要满足以下条件：

- **同一监听地址上的端口只有一个入口负责接收连接。** 不能让 Minecraft 和一个普通 Java HTTP Server 分别绑定同一个 `IP:端口`。另开 `HttpServer` 再填写 25565 不会自动获得复用能力。
- 识别器位于 Minecraft 分包器之前，保留原始字节。数据可能分多次到达，必须等待足够信息，不能假定第一次读取就是完整握手或 HTTP 请求。
- 不仅检查一个首字节。例如 Minecraft 包长度可能恰好是 ASCII `G`，不能看到 `G` 就判定为 HTTP。应结合方法前缀、TLS 记录结构及 Minecraft 握手包结构分流，并处理未收全的数据。
- 选择 Minecraft 分支后移除识别器，后续数据继续走原有登录、Forge 握手及加密流程；不能继续对已入服的数据逐包猜测 HTTP。
- 为未识别连接设置缓存上限和超时，已识别的正常游戏连接立即放行；保留旧版服务器列表 ping 的行为。

`SimpleNetworkWrapper` 适合游戏内客户端与服务器的数据包，不是浏览器 HTTP 入口。客户端尚未安装正确 mod 时，也不应该要求先完成 Forge 入服才能下载更新。

UDP Query 或 RCON 同样不是可供普通浏览器使用的 HTTP 服务，不能靠启用这些选项满足需求。

## 3. 本项目的实际接入位置

### 已核对事实

本地开发源码 `build/rfg/minecraft-src/java/net/minecraft/network/NetworkSystem.java` 中，`addLanEndpoint` 使用 `ServerBootstrap` 和 `NioServerSocketChannel`。其子连接初始化器创建以下管线：

```text
timeout → legacy_query → splitter → decoder → prepender → encoder → packet_handler
```

初始化器还会创建 `NetworkManager`、加入 `networkManagers` 列表，并设置 `NetHandlerHandshakeTCP`。Forge 的 [1.7.10 NetworkSystem 补丁](https://github.com/MinecraftForge/FML/blob/1.7.10/patches/minecraft/net/minecraft/network/NetworkSystem.java.patch) 保留了这一结构并调整读取超时。

本地 `MessageDeserializer2` 使用 VarInt 长度拆包；`EnumConnectionState.HANDSHAKING` 注册 packet ID 0 为 `C00Handshake`。这是分流器识别 Minecraft 起始连接时的版本依据。

开发缓存与目标实例 `patches/net.minecraft.json` 均指向 **`io.netty:netty-all:4.0.10.Final`**。使用项目规定的 Java 25 `javap` 已确认该 JAR 包含：

- `HttpServerCodec`；
- `HttpObjectAggregator(int)`；
- `ChunkedWriteHandler`；
- `SslHandler(SSLEngine)`。

这证明已有库具备基本 HTTP 处理组件；未证明公开服务的健壮性或 HTTPS 联机兼容性。实例的实际服务端类路径仍需在独立服务端确认。

### 建议实现

完全不新增端口时，围绕 `NetworkSystem.addLanEndpoint` 的子连接初始化过程增加一个小范围、可关闭的入口适配。具体 Mixin 目标及注入方式由原型验证确定。

**不能只往 `splitter` 前插一个 HTTP 解码器就认为完成。** HTTP 连接不能继续留在 Minecraft 的 `networkManagers` 处理列表中，也不能经过 Minecraft 的出站编码器。还必须正确处理 `channelActive`、连接关闭及停服清理。

优先研究在确定协议之后再创建对应的业务管线；若采用先建立原管线再切换的方式，必须证明 Minecraft 管理对象及处理器被完整清理。早期分流器应限制在服务器 TCP 入口，避免影响客户端出站连接和单人游戏的本地内存连接。

连接分流、HTTP 路由、更新文件服务、网页会话、通用设备 API、权限和团队等公共功能统一放入现有仅服务端更新 mod；ME 网页接口方块及 AE 提供者放入现有 Factory Automation，通过服务端 Java API 注册，部署沿用两个现有 mod。更新接口不依赖 AE 网络是否上线；AE 提供者按当前实际网格执行授权与操作。

本项目已有 `WirelessNetwork` 在 Netty 消息处理时入队、在 `ServerTickEvent` 执行世界操作的模式，适合沿用，但 Web 请求需要另设有界队列、超时和用户配额。

项目继续保留 Java 25 运行时与模板的 Java 8 API/字节码目标。新增 HTTP 功能不构成替换全局 Netty、改变 `forceToolchainVersion` 或引入现代字节码的理由。

## 4. 当前托管环境的部署方案

更新与网页继续采用方案 A：上传兼容目标 Forge 的现有服务器 mod，在商家分配的端口上提供 HTTP/HTTPS。游戏继续使用托管面板分配的绑定地址和端口，HTTP/TLS 分支不创建第二个监听器。使用 0.3.0 测试包验证商家域名，实测通过后再取得正式证书；方案 C 仅作为直连失败后的候选。

还需确认平台允许安装所需的 Forge/Mixin 组件，以及现有进程可以读取发布文件和 TLS 证书。这些属于当前游戏进程内部能力，不需要端口管理权限。

以下保留其他方案作条件比较；方案 B 不适合本次已明确的托管约束。

| 方案 | 服务器新增监听端口 | 浏览器直接可用 | 停服期间更新 | 适用情况 |
| --- | --- | --- | --- | --- |
| A：mod 内同端口分流，当前选择 | 无 | HTTP 已公网验证；0.3.0 HTTPS 待安装并验证商家域名、浏览器及正式证书 | 不可用，除非另有镜像 | 仅可使用游戏端口、希望网页留在游戏服务器上 |
| B：外部网关复用公网端口，当前不采用 | 有回环端口，无新增公网端口 | 是 | 静态内容可用，AE 返回离线 | 需要改变游戏绑定及管理独立进程，本次不以此为前提 |
| C：mod 主动连接外部 Web 服务，备用候选 | 无；需要出站连接 | 访问外部 HTTPS 网站，仍需验证玩家网络可达性 | 外部静态内容可用，AE 返回离线 | 直连已实测失败后再考虑；增加网页/中转托管依赖 |
| D：仅用 Minecraft 自定义通讯 | 无 | 普通浏览器不可用 | 通常不可用 | 只能满足专用客户端通讯，不满足完整需求 |

方案 B 的结构示例，仅供能管理服务器绑定及独立进程的其他部署环境参考：

```text
现有公网 25565 → 协议网关
                    ├─ Minecraft → 127.0.0.1:25566 游戏服务器
                    └─ HTTPS     → 127.0.0.1:8443 Web 服务
                                            └─ AE 请求 → 游戏内适配器
```

端口数字仅为示例。网关接管原公网端口后，游戏后端必须改变绑定位置；游戏与网关不能继续争抢同一监听地址。Web 到游戏适配器的内部通讯还需选择回环连接或其他 IPC，它不天然存在。

HAProxy 官方手册提供 [HTTP 识别与 TLS ClientHello 检查](https://docs.haproxy.org/3.2/configuration.html#7.3.5)，可作为这类网关的依据。入口应使用原始 TCP 识别，再按分支决定是否终止 TLS；不能给整个入口直接加 TLS 并期望普通 Minecraft 客户端仍能连接。现成配置也需要验证游戏握手不会等到完整的 HTTP 检查超时。

外部代理转发游戏流量还会影响真实客户端 IP；不能未经适配给 1.7.10 后端添加 PROXY protocol 前缀。封禁、日志与身份转发策略属于方案 B 的验收项目。

方案 C 满足的是“游戏服务器不再开放端口”。网站运行于外部服务，服务器通过出站长连接收取操作，因此不属于浏览器直接访问原游戏地址的同端口方案。

### 公网可达性边界

普通路由器 TCP 端口映射、透明 TCP 中转可以传输不同应用协议；Minecraft 专用代理、协议校验型中转或托管平台入口则可能拒绝 HTTP/TLS。后端 mod 本身无法绕过前面的拦截，需要调整入口或选择方案 C。

已有客户端能入服，并不证明浏览器到同一个地址的 HTTP 请求能到达后端。部署前必须从公网实际请求验证。

托管环境的首个验证目标是：在独立测试服务端或商家允许的测试实例安装最小同端口原型，提供 `/api/v1/status`，再从外网使用浏览器或 HTTP 客户端访问商家分配的游戏地址和端口，同时观察服务器分流日志。原服务器尚未安装 HTTP 分支时，请求失败是正常现象，不能据此断定商家拦截了 HTTP。

如果 HTTP/TLS 在到达游戏进程之前已被商家拦截，单靠后端 mod 无法让普通浏览器直接访问该端口。可以要求商家提供透明 TCP 转发；若商家不支持，则直接浏览器访问原游戏端口这一目标不可成立。此时方案 C 可在允许出站连接的前提下保留网页功能，但网站地址属于外部服务。

网页地址需要明确包含商家分配的公网端口。该端口可能与容器内的游戏监听端口不同，EXE 和浏览器使用公网端口，mod 复用游戏进程实际监听入口。Minecraft 的服务器地址发现配置不能自动替浏览器选端口；若游戏地址通过 SRV 记录省略端口，网页仍需获知实际公网端口。

### 用户提供地址的实际探测

2026-10-10 20:16–20:18，Asia/Hong_Kong，从当前开发机器对 **`vat-n68.mutong1.com:21134`** 进行低频连接检查。Minecraft 状态、HTTP 和 HTTPS 各使用一次连接，未登录游戏或执行世界操作。

| 检查 | 实际结果 | 能够说明什么 |
| --- | --- | --- |
| DNS A 记录 | `110.42.14.123` | 当前域名可以解析，不代表地址长期不变 |
| TCP 连接 | 成功；Minecraft 探测连接耗时约 80 ms | 从当前机器能够连接该公网端口 |
| Minecraft 状态查询 | 正常返回 Minecraft `1.7.10`、协议 `5`、Forge `10.13.4.1614` | 入口提供正常 Minecraft 状态服务 |
| 固定版本核对 | 状态中报告 GregTech `5.09.54.183`、AE2 `rv3-beta-1073-GTNH`、Factory Automation `0.7.9-dev` | 核心 mod 版本与调研目标吻合；状态响应不是完整实例或运行环境审计 |
| `GET http://vat-n68.mutong1.com:21134/` | TCP 建立并发出请求后收到空响应，curl 错误 `52` | 当前没有得到标准 HTTP 响应 |
| `https://vat-n68.mutong1.com:21134/` | TLS 握手未成功，curl 错误 `35` | 当前没有建立 HTTPS 会话 |

**仅有连接地址足以完成这些基础检查，不能确认商家是否透明转发 HTTP/TLS。** 当前结果同时符合“原游戏处理器不接受 HTTP/TLS”和“入口过滤非 Minecraft 流量”，也不能仅凭 Minecraft 状态响应识别是否存在代理。

确定性验证需要在独立测试实例安装同端口 HTTP 原型，或使用平台允许的方式临时启用该原型，外网请求 `/api/v1/status` 并查看服务端分流日志。如果原型本地工作而公网请求未到达，继续排查平台入口。直接在尚未提供 HTTP 的原服务器上重复请求不能补足这项证据。

复现探测使用本机 Java 25 发送标准 Minecraft 状态握手，以及 `curl.exe --noproxy '*' --http1.1` 请求同一个端口；每次连接与读取均设超时，没有端口扫描、登录或压测。原始状态响应仅保存在忽略的 `build/reference/single-port-probe/` 中，报告不收录玩家名单。

## 5. HTTP 与 HTTPS 的选择

HTTP/1.1 足够承载页面、JSON、更新清单、文件下载和订单轮询，不要求 HTTP/2、HTTP/3 或 WebSocket。使用现成编解码器并遵守 [HTTP/1.1 消息边界规则](https://www.rfc-editor.org/rfc/rfc9112.html#section-6.3)，不要自行用字符串切分实现完整 HTTP 解析。

纯 HTTP 可用于独立测试环境的原型。公网玩家身份、会话令牌和下单操作建议使用 HTTPS；Minecraft 的登录加密不会保护另一条 HTTP 连接。

同端口 HTTPS 的流程是识别 TLS ClientHello → TLS 握手与解密 → HTTP/1.1。识别 TLS 不等于取得访问权限，HTTP 分支仍需认证。

证书校验与服务端口不是同一件事。可以使用域名证书服务 `https://mc.example.com:25565`。如果不开放 80/443，可通过 [Let's Encrypt DNS-01](https://letsencrypt.org/docs/challenge-types/#dns-01-challenge) 证明域名控制权并签发证书；需要可管理的域名和证书续期流程，不能把 HTTP-01 改到 25565。

mod 内方案使用旧 Netty 与 Java 25 的 TLS 组合，必须实测。先选择浏览器兼容的 HTTP/1.1 和明确的 TLS 配置；若不满足要求，在同一监听入口内另行适配 TLS 实现，或重新评估外部服务。当前不能依赖新增内部端口或独立 Web 进程解决此问题，也不要直接升级 Minecraft 全局 Netty 来解决 Web 分支的问题。

页面和 API 尽量放在同一个协议、域名、端口下，简化浏览器访问。会话采用安全 Cookie 或合适的令牌方案；下单接口还需校验来源并防止跨站请求，不能开放任意 Origin 后把权限判断交给前端。

## 6. 自动更新 mod 与独立 EXE

### 职责与发布内容

服务器组件自动扫描实际使用的 mod 文件，排除服务端专用 mod 后发布共用文件清单和下载对象；C++ 静态链接 EXE 在游戏启动前完成同步，由等待中的 Prism 继续启动。独立打开 EXE 时，也可以在同步完成后调用 Prism。

首版使用现有 GTNH 2.9.0-RC-1 客户端启动基线，同步服务器实际要求的全部两端共用 mod。客户端版本偏低、偏高或同版本不同构建都对齐服务器文件；不自动切换 GTNH 基线或追随官方最新版本。

清单自动记录共用 JAR 的文件路径、mod 身份、版本文本、大小和 SHA-256。客户端专用及额外 mod 不参与同步，服务器清单缺项不触发本地删除；服务端专用 mod 不下发。端类型使用已知 GTNH 资料和少量排除规则，实际版本始终取自服务器文件，不维护固定完整版本清单。

服务器把可同步文件复制为专用对象缓存；HTTP 接口仅接受清单引用的对象标识。客户端按 mod 身份匹配并按整个 JAR 替换，只有被服务器目标文件取代的同 mod 不同版本才备份移走，其他本地文件保留。

### 更新流程

1. EXE 读取服务器地址、选定实例及可信发布身份，取得版本清单。
2. 验证清单签名及版本策略，再与本地清单和文件摘要比较。
3. 只下载发生变化的文件，放入临时目录，逐个验证大小和摘要。
4. 确认对应游戏实例没有运行，持有更新互斥锁，防止两个 EXE 同时修改实例。
5. 备份受管理旧文件，记录安装事务；替换完成后更新本地版本记录。失败或断电后的未完成事务可恢复，不能半更新状态启动游戏。
6. 备份移走本次被替换的同一 mod 的其他版本 JAR，避免重复加载；服务器清单中没有的客户端 mod 保留。
7. 更新成功后调用 Prism；更新失败时明确显示原因，根据策略继续使用仍完整的旧版本或停止启动。

配置采用逐文件策略：强制同步、首次安装默认值、保留玩家修改。不能默认覆盖整个 `config/`。

原调研建议 HTTPS 加签名清单并固定可信发布公钥。按用户选择，当前 0.1.1 默认信任填写的服务器地址，自动校验清单签名和文件 SHA-256；严格发布者身份校验作为可选配置。默认模式不核对发布者身份，同一服务器及密钥的发布序号仍用于拒绝旧清单。当前清单要求较低 mod 版本时正常降级，不能采用 mod 版本只升不降的规则。EXE 自身更新是独立问题。

完整整合包可下载已审核的官方发行文件或清单声明的来源；是否直接镜像第三方 mod 应根据其实际发布方式和许可确定。

### 复用 Prism 启动

Prism 官方 CLI 支持按实例 ID 启动，并提供入服参数；实例 ID 是实例目录名。依据：[Prism 命令行文档](https://prismlauncher.org/wiki/getting-started/command-line-interface/)。

针对当前本机路径，更新完成后的调用形式为：

```powershell
& 'D:/Game/PrismLauncher/prismlauncher.exe' `
  --dir 'D:/Game/PrismLauncher' `
  --launch 'GT_New_Horizons_2.9.0-RC-1_Java_17-26'
```

如需自动入服，可附加 `--server 'mc.example.com:25565'`；该参数在目标 Prism 版本及 1.7.10 上的效果列入验收。本次没有运行该命令，也没有更新日常实例。

用户得到的仍是一个独立 EXE，可提供检查更新、下载进度和启动按钮。首版依赖本机已安装的 Prism，复用它的登录、账户和 GTNH 启动配置；面向新玩家时再增加 Prism 安装或便携环境引导。

EXE 不读取或复制 Prism 账号令牌。实例继续按项目约定使用 Java 25 及配套的 lwjgl3ify/启动补丁，不能只把 `java -jar` 当作 GTNH 启动命令。

## 7. AE 网页查询与下单

### 固定版本中可复用的接口

已阅读本地对应版本源码，并交叉核对固定 tag 的 [ICraftingGrid](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/networking/crafting/ICraftingGrid.java)。不需要模拟点击 AE GUI：

| 能力 | 对应入口 | Web 适配方式 |
| --- | --- | --- |
| 库存查询 | `IStorageGrid`、`IMEMonitor.getStorageList()` | 主线程复制可见数据，生成按网络分隔的库存快照 |
| 可合成目录 | `ICraftingGrid.getCraftingMultiPatterns()` | 合并同物品的样板并分页展示 |
| CPU 查询 | `ICraftingGrid.getCpus()`、`ICraftingCPU` | 展示容量、忙碌状态、合成允许模式等 |
| 合成计算 | `ICraftingGrid.beginCraftingJob(...)` | 创建异步规划任务，HTTP 返回任务 ID |
| 确认下单 | `ICraftingGrid.submitJob(...)` | 主线程再次检查身份、网络及资源后提交；返回值为空表示提交失败 |

初版将“下单”定义为**请求 AE 合成，成品回到原 AE 网络**。从库存提货、送入玩家背包、自动配送到某个箱子是另外的功能，需要目的地、提取权限和事务规则。

物品身份采用注册名、metadata 与经过控制的 NBT 身份，不能用显示名称当唯一键。网页可使用服务端颁发的物品键，避免客户端提交任意 NBT；大数量字段注意 JavaScript 的整数精度。

### 请求流程与线程

```text
选择网络及物品、数量
    → 创建规划任务（202 + taskId）
    → 轮询规划结果：材料、缺料、所需合成空间
    → 玩家确认
    → 主线程重新校验并调用 submitJob
    → 展示接受、拒绝或运行状态
```

规划依照 AE 自带调度执行，主线程只在 Future 完成后读取结果；不能在主线程等待 `Future.get()`。原生 [ContainerCraftConfirm](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/container/implementations/ContainerCraftConfirm.java) 的完成检查及提交过程可作适配参考。

HTTP I/O 线程只处理协议、会话初步检查及排队。解析网格、读取 TileEntity、权限检查、提交合成和世界数据修改由服务器主线程执行；序列化和发送使用已复制的数据，不在网络线程遍历实时 AE 集合。

确认时重新检查权限和网格身份。合成预览不是库存预留，期间资源可能被其他终端消耗；提交失败应保留明确状态，不能未经同意重复下单。

每个订单使用幂等键，同一用户相同提交重复请求返回原结果。订单记录包含玩家 UUID、存档 UUID、网络身份、物品、数量、时间和结果；不得把 HTTP 重试当作新的合成订单。

### 身份与权限

建议游戏内执行配对操作，签发短时一次性配对码；浏览器兑换为可撤销、有限期限的会话。只有已认证玩家才能绑定身份，不能让网页输入一个用户名或 UUID 就获得该玩家权限。离线模式服务器依照其现有登录认证机制判断身份。

项目已有存档 UUID、逻辑网络 UUID、所有者及接入点目录，可作为定位基础；网络编号和名称仅用于展示。网页只显示授权网络，网络重新接线、拆分或安全配置变化后重新校验，不能把配对时的权限永久缓存。

权限需叠加“Web 访问授权”和当前 AE 权限。固定版本 [SecurityCache](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/me/cache/SecurityCache.java) 中，`CRAFT` 检查同时要求 `EXTRACT`；不存在可用安全提供者时，AE 权限检查可能返回允许。因此不能仅靠 `hasPermission` 把无安全终端的网络公开给所有网站用户。

现有 `WirelessRuntime.visible`/`permitted` 面向网络配置的 `BUILD` 权限，不能直接作为网页合成授权。下单采用对应的 `CRAFT`/`EXTRACT` 规则，查询另设访问策略，取消订单还需要验证订单归属。

首个下单版本建议要求对应玩家在线，使用真实玩家的 `PlayerSource`，行为接近原生终端。HTTP 会话本身不等于 Minecraft 在线玩家，玩家退出后已提交订单可以继续由 AE 执行，但新提交需要明确策略。

### 离线下单与订单持久化

浏览器在玩家退出后继续下单具有实际价值，但不能只换成 `MachineSource` 就宣称权限和行为等价。玩家来源和机器来源会影响权限路径与 CPU 的“仅玩家/仅自动化”模式。

可在后续增加明确授权的 Web 请求端：保存玩家授权，使用正确的 AE 玩家 ID 检查，并定义机器归属、撤销、离线权限及合成结果去向。若需要机器接收成品和跨重启关联任务，应实现 [ICraftingRequester](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/networking/crafting/ICraftingRequester.java)，管理合成链接及其 NBT 生命周期。

原生玩家式 `requestingMachine=null` 与持久请求机器是两种不同模型。网页接收到订单不意味着自动拥有可靠的跨重启进度关联；应单独设计订单日志、AE crafting ID、重启恢复与未知状态，不能用 CPU 名称当作订单 ID。

所有网页合成都需要服务器运行、网络有电且相关接入点和机器区块已加载。玩家离线可通过授权设计支持，服务器停机时合成不能继续执行；网页保持在线也不能改变这一点。

## 8. 建议的最小接口与服务边界

下表是设计草案，不是已存在的 API。AE 路由中的网络键由服务端解析为存档和逻辑网络身份。

| 方法与路径 | 用途 | 访问要求 |
| --- | --- | --- |
| `GET /` | 静态网页 | 页面外壳可公开，不内嵌库存或会话秘密 |
| `GET /api/v1/status` | 协议版本、服务就绪状态 | 可公开，控制返回内容 |
| `GET /updates/v1/manifest` | 指定发布渠道的客户端清单 | 可公开或设下载授权，与 AE 权限分离 |
| `GET /updates/v1/objects/{hash}` | 清单内文件 | 仅允许已发布对象 |
| `POST /api/v1/pair` | 兑换一次性配对码 | 限次、短时有效、一次使用 |
| `GET /api/v1/networks` | 可访问网络 | 已认证并过滤权限 |
| `GET /api/v1/networks/{id}/items` | 分页库存与可合成目录 | 网络访问授权、快照读取 |
| `POST /api/v1/craft-plans` | 创建合成预览 | 当前玩家及网络权限、数量和并发限额 |
| `GET /api/v1/craft-plans/{id}` | 查询预览结果 | 任务创建者 |
| `POST /api/v1/orders` | 确认订单 | 再次权限检查、预览有效性与幂等键 |
| `GET /api/v1/orders/{id}` | 查询订单状态 | 订单创建者或明确的管理权限 |

文件服务按流式传输设计，不把大 JAR 聚合到内存。发布目录使用不可变版本或摘要对象，避免下载时管理员正在覆盖文件。

主线程操作采用有界队列、每 tick 工作预算和每用户规划并发上限。库存快照可从秒级刷新起步，前端轮询读取缓存；具体周期和限额通过目标服务器测试确定。限流要计入所有来源的总量，不能只有每 IP 限制。

HTTP 解析需设置请求行、请求头、请求体及空闲时间上限；慢下载遵循背压，并限制总带宽及并发。共享端口仍共享网卡、TCP 连接及部分 I/O 资源，单纯分流并不会自动隔离下载对游戏的影响。

原型只开放固定路由与有限操作，不需要通过网站执行任意命令、上传任意 JAR 或浏览服务器文件系统。

## 9. 已有项目是否可直接使用

AutoModpack 是有价值的参考：其官方资料描述复用 Minecraft 端口的连接方式，以及按摘要发布更新内容。当前资料中的共享端口模式有自定义起始标识或 Minecraft 登录标记，**普通浏览器不能直接产生这些握手**。所以“某个更新 mod 共用游戏端口”不自动等于“浏览器可直接打开该端口的网页”。依据：[AutoModpack 连接与托管说明](https://github.com/Skidamek/AutoModpack/blob/main/docs/how-it-works/hosting.mdx)。

其当前 [支持版本表](https://github.com/Skidamek/AutoModpack/blob/main/docs/compatibility/game-versions.mdx) 没有 Minecraft 1.7.10，不能作为本 GTNH 基线可直接安装的解决方案。可参考更新清单、连接分流与代理兼容性设计，但本项目仍需要适配 1.7.10 和标准浏览器 HTTP 的实现。

本次没有发现并验证一个可直接满足“GTNH 1.7.10、零新增监听端口、EXE 启动、AE 网页下单”全部条件的现成组件组合。结论并不意味着不存在其他项目，而是不能以未验证的旧 mod 替代当前实现和验收工作。

## 10. 分阶段实施与验收

| 阶段 | 最小交付 | 必须通过的验收 | 相对工作量 |
| --- | --- | --- | --- |
| P0：同端口原型 | 同端口返回状态 JSON 和静态页面，具备功能开关 | 仅一个目标监听入口；原客户端入服、服务器列表 ping 正常；HTTP 分片及异常连接处理正确；托管平台实际公网 HTTP 请求到达分流器 | 中 |
| P1：公网通讯 | HTTPS、配对会话、请求限额 | 目标 Java 25 与浏览器握手；真实公网路由；认证失败不泄露网络数据；慢连接不阻塞游戏 | 中至大 |
| P2：更新与启动器 | 签名清单、增量文件、更新事务、调用 Prism 的 EXE | 清单/文件篡改拒绝；中断可恢复；旧 JAR 清理；保留个人文件；游戏运行时不更新；测试实例可启动 | 中 |
| P3：AE 只读网页 | 网络目录、库存、可合成物品、CPU | 未授权网络不可见；区块卸载及断电可解释；库存查询满足服务器性能预算 | 中 |
| P4：在线玩家下单 | 预览、确认、幂等订单、明确成品归属 | 缺料/CPU 不合适/权限撤销/玩家下线/网格变化正确拒绝；重复提交只执行一次 | 中至大 |
| P5：离线玩家下单 | 持久授权请求端、订单恢复、状态跟踪 | 玩家离线、服务器重启、区块卸载、安全终端变化后仍满足权限与数据一致性规则 | 大 |

各阶段工作量是实现复杂度判断，不是工期承诺。首版“简单操作”可以采用 P0–P4 的范围，离线下单与配送单独规划。

网络入口原型应在 **GTNH 2.9.0-RC-1 的独立服务端和独立客户端副本**进行。重点覆盖 Forge 握手、原版/旧版 ping、分片数据、长域名及 Forge 扩展握手、并发游戏和下载、停服重启及端口释放。HTTPS、下载和 AE 请求失败都不应破坏游戏分支。

更新验收采用专用受管理客户端副本，禁止把当前日常游玩实例作为自动更新和故障恢复实验对象。

当前端口约束已经明确：只复用商家分配的 Minecraft TCP 入口。进一步需要补充提供商及套餐、公网链路是否透明转发 TCP、平台对 Forge/Mixin 和文件上传的支持，以及实际服务端运行环境。网页是否必须在玩家离线后下单、停服时是否必须可下载更新，也会决定后续范围。

## 11. 核对记录与证据范围

- 本地依据：项目 `AGENTS.md`、`docs/GTNH-Instance-Baseline.md`、固定依赖配置和目标实例 `patches/net.minecraft.json`。
- Minecraft/Forge：本项目已生成的 `NetworkSystem`、`NetworkManager`、`MessageDeserializer2`、`C00Handshake`、`EnumConnectionState` 源码；对应 Forge 1.7.10 官方补丁。
- Netty：开发缓存 `netty-all-4.0.10.Final.jar` 的 Java 25 `javap` 接口核对；官方 4.1 端口复用示例仅用于原理参考。
- AE2：`build/reference/Applied-Energistics-2-Unofficial-rv3-beta-1073-GTNH` 中的存储、合成、CPU、安全、玩家数据和 crafting link 源码；报告链接均明确引用对应版本 tag。
- 当前项目接入基础：`TileNetworkAccessPoint`、`NetworkDirectory`、`WirelessRuntime`、`WirelessNetwork`；现有 BUILD 权限和线程队列可参考，但不能直接替代 Web 授权设计。
- 外部资料：Netty、Forge、GTNH AE2 固定版本、Prism、HAProxy、IETF、Let's Encrypt 和 AutoModpack 的官方文档或源码。动态项目资料按本报告调研日期理解。

2026-10-10 调研阶段完成上述基础连接与协议探测。2026-10-11 新增独立同端口 HTTP 测试 mod，在测试进程中通过目标 Forge TCP 初始化器的回环连接验证，交付 JAR。用户随后安装到托管服务器；从当前开发机器请求主页与状态接口均返回 200，HEAD 返回 200、未知路径返回 404，Minecraft 1.7.10 状态正常且报告 `singleporthttpprobe` 0.1.0，TCP 连接约 89 ms。此次没有登录玩家、执行世界操作或验证 HTTPS；完整入服兼容性及更新下载功能仍待后续验收。
