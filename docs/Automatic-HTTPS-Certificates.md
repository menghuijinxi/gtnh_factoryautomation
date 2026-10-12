# 同游戏端口 HTTPS 自动证书

0.4.4 在现有仅服务端 `singleporthttpprobe` mod 中提供 Let's Encrypt ACME v2、阿里云 DNS-01 自动签发与续签。网站仍位于 Minecraft 服务器的 21134 端口，没有额外监听端口、外部网页服务器、额外 mod 或服主需要安装的申请工具。0.4.1 修正阿里云查询每页最大 100 条的接口限制，0.4.2 显式传入 DNS 区域并补充权限错误诊断日志，0.4.3 修正 Forge 环境中的 JDK DNS 组件加载问题，0.4.4 增加公开 DNS 的 HTTPS 查询备用方式和直接 DNS 查询错误分类日志。

## 本次安装

单独上传以下两个文件，不需要压缩包：

| 本地文件 | 服务端位置 |
| --- | --- |
| `build/libs/singleport-http-probe-0.4.4.jar` | `mods/`，停服后替换旧版同 mod JAR |
| `build/libs/singleporthttpprobe-tls.cfg` | `config/singleporthttpprobe-tls.cfg`，替换自签测试配置 |

配置预填 `ae.menghuijinxi.com` / `menghuijinxi.com`，只需填写 `S:accessKeyId=` 和 `S:accessKeySecret=` 两项。可选联系邮箱可以留空。`acceptTerms=true` 表示服主接受 Let's Encrypt 证书订阅协议；模板已注明[协议入口](https://letsencrypt.org/repository/)。

从已配置的 0.4.x 升级到 0.4.4 时只需替换 JAR，保留已经填写密钥的配置及 `singleport-acme-private` 目录，无需重新上传配置。

已有 CNAME `ae.menghuijinxi.com → vat-n68.mutong1.com` 保留；mod 不修改它。临时 TXT `_acme-challenge.ae` 由 mod 自动创建和删除，不需要每次续签手动填写。

启动后查看 `SinglePortHttpProbe` 日志中的证书请求与成功信息，再访问 `https://ae.menghuijinxi.com:21134/`。首次证书尚未取得时 HTTPS 暂不可用；原 Minecraft 和 HTTP 更新分支继续运行。申请成功后自动启用 HTTPS，无需为了加载首次申请的证书再次重启。

`/api/v1/status` 的 `certificateState` 只显示简短状态，不公开配置或 DNS 验证内容：

| 状态 | 含义 |
| --- | --- |
| `manual` | 使用原手工 PKCS12 方式 |
| `configuration_required` | 尚未填写密钥或未接受订阅协议 |
| `awaiting_certificate` | 自动模式尚无可用证书 |
| `issuing` | 后台申请或续签中 |
| `ready` | 正式证书已加载 |
| `staging_ready` | 测试 CA 证书已加载，浏览器不会信任 |
| `retry_pending` | DNS、网络或签发失败，等待重试 |

## 阿里云与运行条件

RAM 用户需要 `alidns:AddDomainRecord`、`alidns:DeleteDomainRecord`、`alidns:DescribeSubDomainRecords` 三项权限，均限定到 `menghuijinxi.com`。AccessKey 继承所属 RAM 用户的权限。

创建专用用户的步骤：

1. 使用主账号或 RAM 管理员进入 RAM 控制台，选择“身份管理 → 用户 → 创建用户”，名称可用 `gtnh-acme`。访问方式仅选择“使用永久 AccessKey 访问”，保存生成的 ID 和 Secret。
2. 在“权限管理 → 权限策略 → 创建权限策略”选择 JSON/脚本编辑，粘贴 [策略模板](../examples/gtnh-acme-alidns-policy.json)。将 `ACCOUNT_ID` 替换为域名所属阿里云主账号的 UID，策略名可用 `GtnhAcmeDns`。
3. 回到用户列表，为 `gtnh-acme` 添加权限：授权范围选择“整个云账号”，策略选择上一步的自定义策略。这里的授权范围仍受 JSON 中的域名资源限制。只绑定这份策略，也不加入具有其他权限的用户组。
4. 将该用户的 ID 和 Secret 填入服务端配置的 `S:accessKeyId=` / `S:accessKeySecret=`。Secret 仅在创建时显示，保存于服主管理的配置中，不提交 Git 或发布给客户端。

遇到 `alidns:Forbidden.RAM` 时，先检查策略中的 `ACCOUNT_ID` 已换成域名所属主账号的数字 UID，且策略已绑定到配置所用 AccessKey 的 RAM 用户；创建策略本身不会自动给用户授权。更新策略后需将新版本设为默认。只修改云端策略时无需重启游戏服务器，后台会按当前退避周期重试（1 分钟、10 分钟、100 分钟、12 小时）。不要为了排查把整个 DNS 服务权限放开。

0.4.2 的拒绝日志包含接口名、DNS 区域、阿里云 `RequestId`，以及响应提供的 `NoPermissionType` / `PolicyType`。`ImplicitDeny` 表示没有匹配的允许，`ExplicitDeny` 表示有拒绝规则；请求编号可供账号管理员进行阿里云权限诊断。日志只读取这些诊断字段，不输出原始响应、密钥、签名或记录值。查询显式指定配置中的 `dnsZone`，支持明确选择独立管理的子区域。

2026-10-12 的服务器日志显示 11:01:14 开始申请，截至 11:07:13 没有后续证书结果，状态接口仍为 `issuing`。公网两个阿里云权威服务器已返回相同的验证 TXT。已在本地使用真实 `LaunchClassLoader` 复现：证书线程继承游戏的上下文类加载器，JNDI 无法加载 JDK 的 `com.sun.jndi.dns.DnsContextFactory`，抛出 `NoInitialContextException`；旧代码将它误判为尚未传播，等待直至超时。0.4.3 在 DNS 查询期间临时使用系统类加载器，并在成功或异常时恢复游戏类加载器。组件无法加载时立即报告 `dns_provider_unavailable`，不再等待传播。验证 TXT 写入、权威查询成功及 ACME 验证成功分别记录进度；只记录域名和阶段，不记录 TXT 值或密钥。

随后上传的 `fml-server-latest (1).log` 确认服务器运行 0.4.3：11:34:10 已准备 TXT，但截至日志末尾 11:37:52 未通过传播检查，公网状态仍为 `issuing` / `tlsAvailable=false`。本地可从两个权威服务器及阿里公共 DNS 的 HTTPS 接口读到 TXT，不能据此确定托管容器是解析器配置错误还是出站 DNS 受限。0.4.4 保留直接权威查询；未准备好或查询失败时，使用 `https://dns.alidns.com/resolve` 的公开 JSON 接口检查同名 TXT 的精确值。该查询不带 RAM 凭据，不需要增加 RAM 权限；最终域名控制权仍由 Let's Encrypt 自行验证。直接查询最多每分钟重试，HTTPS 查询按传播等待周期重试，诊断日志最多每分钟记录一次，传播总等待仍限 15 分钟。

该策略只允许三个 DNS 操作，资源为主账号下 `menghuijinxi.com` 的 DNS 区域。阿里云这些接口的授权粒度到域名，不能进一步限定为 TXT 类型或单条 `_acme-challenge.ae` 记录，因此凭据仍具有新增、删除同区域其他记录的能力。

依据：[创建 RAM 用户](https://help.aliyun.com/zh/ram/user-guide/create-a-ram-user)、[AccessKey 继承 RAM 用户权限](https://help.aliyun.com/zh/ram/user-guide/create-an-accesskey-pair)、[域名粒度权限](https://help.aliyun.com/zh/dns/alibaba-cloud-dns-custom-permission-policy-reference-dns)、[子域记录查询授权与分页限制](https://help.aliyun.com/zh/dns/api-alidns-2015-01-09-describesubdomainrecords)。

游戏进程需要正常的出站 HTTPS，能访问 `alidns.aliyuncs.com` 和 Let's Encrypt；直接 DNS 查询不可用时还需访问 `dns.alidns.com` 的 HTTPS 接口。Java 标准运行时提供 JCA/JDK HTTPS 和 JNDI DNS，不新增第三方运行库；构建与测试使用 Java 25，发行代码仍使用 Java 8 API/字节码。出站请求保留标准证书和主机名校验，有连接/读取超时与响应大小上限，不跟随重定向传递签名请求。公开 DNS 接口依据：[阿里公共 DNS API 参考](https://static-aliyun-doc.oss-cn-hangzhou.aliyuncs.com/download%2Fpdf%2F171662%2FAPI_Reference_intl_en-US.pdf)。

## 持久保存、续签与恢复

私有数据保存于 `config/singleport-acme-private/ae.menghuijinxi.com/production/`。目录包含 ACME 账户私钥、证书私钥、自动生成的 PKCS12 密码、`https.p12`、当前订单及本次 TXT 的恢复记录。不要清空该目录；备份服务器配置时一起保留，也不要发布给客户端。配置和证书路径不属于更新文件路由，JAR 中只有空密钥模板。支持 POSIX 的文件系统将私有目录设为 0700、文件设为 0600；Windows 沿用服务进程目录的 ACL。

已取得的证书在启动时直接加载，不在每次启动时重签。后台至少每 12 小时检查 ACME Renewal Information（ARI），在 CA 建议窗口内分散续签；兜底按实际有效期，在剩余约三分之一时续签，不足 10 天的证书在有效期过半时续签，不固定为每 60 天。

续签在单独后台线程进行，不读取世界或阻塞游戏主线程。直接传播检查核对该 DNS 区域的所有权威服务器，无法完成时使用公开 DNS 的 HTTPS 查询作为预检查；任一预检查通过后再请求 CA 独立验证。DNS-01 不使用服务器的 80/443 监听端口。只删除本次记录的精确 ID/值，保留其他同名 TXT。DNS 添加成功但网络响应丢失时，恢复记录可找回对应记录并清理；重启会继续清理遗留记录及恢复已保存的 ACME 订单。

新证书先验证 SAN 域名、有效期、公私钥匹配、用途及证书链；正式模式还使用 JVM 信任根验证 CA 链。完整 PKCS12 原子写入后切换 TLS 上下文，新连接使用新证书，已建立的 TLS 和 Minecraft 连接继续运行。原子替换失败时保留旧文件和上下文。失败按 1 分钟、10 分钟、100 分钟、12 小时退避，遵守服务端 `Retry-After`；日志不输出密钥、签名请求或响应正文。

证书管理随游戏服务器启停，长期停服期间不会续签。过期后浏览器会拒绝 HTTPS，启服时会恢复申请；正式登录功能未来需同时拒绝尚无有效证书的入口。`staging=true` 使用独立目录及 Let's Encrypt 测试 CA，不会覆盖 production 证书，也不用于正式登录。

## 验证边界

实现使用本地 CA 和模拟 ACME/阿里云服务验证签名、CSR、DNS 记录清理、续签、中断恢复及失败保留旧证书。0.4.4 另验证解析器/权威 DNS 查询失败时转用 HTTPS 并完成 CA 验证，错误 TXT、DNS 错误、截断响应、HTTP 错误和非法 JSON 不通过预检查，以及中断停止和错误后恢复。31 项服务端测试全部通过，无失败或跳过；格式检查与 JAR 构建通过。另用实际 Java HTTPS 传输和备用解析代码进行只读公网查询，返回的 TXT 与阿里云权威 DNS 一致。旧版 0.4.3 的随后公网复测为 `retry_pending` / `tlsAvailable=false`，默认信任的 HTTPS 握手仍失败。测试不持有真实阿里云密钥，不等于已申请该域名的公网正式证书。安装后仍需检查真实 DNS/API 权限、托管服务器的出站网络、浏览器默认信任和游戏入服。

2026-10-12 已查到该子域名 CNAME 生效，以当前自签测试入口执行 HTTPS GET 时状态返回 200、版本 0.3.0。该次跳过证书校验仅用于只读连通性探测；正式证书成功验收必须使用默认信任校验，不跳过证书错误。

2026-10-12 12:26:58，用户提供的 0.4.4 日志确认生产 DNS-01 验证成功并加载正式证书，有效期至 `2027-01-10T03:28:23Z`。直接 DNS 查询报告 `dns_lookup_CommunicationException`，公开 DNS 的 HTTPS 备用查询通过，避免了旧版等待传播超时。12:28 公网复测商家域名的 HTTP 状态为 `version=0.4.4`、`certificateState=ready`、`tlsAvailable=true`；同端口 Minecraft 状态正常返回 1.7.10 / protocol 5。

但普通浏览器使用的自有域名入口尚未通过：`http://ae.menghuijinxi.com:21134/api/v1/status` 返回外部 `404 NOTOK` 页面，内容提示未备案及其他可能原因；常规 `https://ae.menghuijinxi.com:21134/` 在接收证书前被重置。CNAME 仍解析到商家入口 `110.42.14.123`。诊断连接仅关闭 SNI 发送，仍通过默认 JVM 根证书验证和 `ae.menghuijinxi.com` 的 HTTPS 主机名验证，读到 Let's Encrypt `YR1` 签发的正式证书；使用商家 Host 的 HTTPS 状态返回 200 / `transport=https` / `ready`。此诊断确认游戏 mod 的 TLS 服务和证书可用，不代表普通浏览器的自有域名入口可用，也不作为部署访问方式。服务商需进一步确认该域名的入口拦截情况；不能把首次签发成功视为网页入口已验收。自动续签已启用，真实到期前续签尚未发生。

后续进一步对照保持目标 IP、端口、TLS 1.2、默认 CA 信任校验、证书验证域名及 HTTP Host 均相同，仅改变客户端 SNI：发送 `ae.menghuijinxi.com` 被重置；发送商家域名或不发送 SNI，均通过 `ae.menghuijinxi.com` 的证书校验，HTTPS 状态返回 200 / `ready`。故当前差异与握手域名有关，不能归因于证书由自签换为正式。结合 HTTP 外部提示页，推断网络路径存在按域名处理，但尚不能定位设备归属或策略生效时间。旧版自有域名也曾有成功探测记录，缺少当时完整握手及同条件对照，不能以当前结果否定旧记录。HTTPS 一直由 mod 提供；向服务商了解的是网络入口限制，无需其代办或终止 HTTPS。SNI 位于客户端 ClientHello 中，参见 [RFC 6066 第 3 节](https://www.rfc-editor.org/rfc/rfc6066#section-3)。

依据：[ACME v2 RFC 8555](https://www.rfc-editor.org/rfc/rfc8555)、[ARI RFC 9773](https://www.rfc-editor.org/rfc/rfc9773)、[Let's Encrypt 集成建议](https://letsencrypt.org/docs/integration-guide/)、[阿里云添加记录](https://help.aliyun.com/zh/dns/api-alidns-2015-01-09-adddomainrecord)、[阿里云按 ID 删除记录](https://help.aliyun.com/zh/dns/api-alidns-2015-01-09-deletedomainrecord)。
