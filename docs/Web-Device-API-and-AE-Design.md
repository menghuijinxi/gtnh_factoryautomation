# 网页设备注册接口与 AE 网络访问设计

设计日期：2026-10-12。目标：GTNH 2.9.0-RC-1、AE2 rv3-beta-1073-GTNH、ServerUtilities 2.4.13、Java 25；发行 API 保持 Java 8 兼容。

用户已确认服务器开启 `online-mode=true`，公网入口为 `vat-n68.mutong1.com:21134`。本文件确定下一阶段的接口和行为；已实现同端口 HTTP、客户端 mod 更新和 0.3.0 的可配置 TLS 分支，公网 HTTPS 主页与状态接口已使用测试证书校验通过。正式可信证书尚未配置；以下网页设备、微软登录和 AE 操作尚未实现。

## 1. 选定方案

在现有仅服务端更新 mod **Single Port HTTP Probe** 内增加通用网页设备平台和公开 Java API。其他 mod 注册设备类型、视图、操作和权限判断，并登记实际设备实例；平台统一负责登录、会话、团队判断、路由、主线程调度和前端展示。

部署选择：网页继续运行在游戏服务器上，避免额外托管成本。商家域名 `vat-n68.mutong1.com:21134` 的 HTTPS 已通过公网验证，主页及 API 正常返回，没有出现备案提示页。当前警告来自自签测试证书，下一步确定正式证书来源；商家域名能传输 TLS 不代表商家已为该端口配置证书。自有域名的接入仍须单独实测。当前不部署外部网页或中转，第 8.2 节仅保留为备用候选。

首个设备为现有双端 mod **Factory Automation** 内新增的 **ME 网页接口方块**：用线缆接入 AE，网页展示库存、可合成目录、CPU 和合成进度，支持预览与确认下单。合成成品留在原 AE 网络。方块自动出现在有权限玩家的页面中，玩家无需逐个绑定网络。部署沿用这两个现有 mod。

浏览器通过微软登录证明 Minecraft Java 身份，取得的正版 UUID 作为唯一权限主体。**AE 网页访问默认开启“仅同团队访问”，同时检查当前 AE 权限；只有玩家手动关闭该选项后才解除团队限制。** 其他设备可选仅本人、指定团队或所有已登录玩家可见。团队条件与设备自身权限同时满足才允许访问。

```mermaid
flowchart LR
    Browser[浏览器] --> Port
    Game[游戏客户端] --> Port[现有 Minecraft TCP 端口]
    Port --> MC[原 Minecraft 协议管线]
    Port --> Web[HTTP / HTTPS 网页平台]
    subgraph ServerMod[仅服务端更新 mod：Single Port HTTP Probe]
    Web --> Auth[微软登录与 Minecraft UUID]
    Web --> Queue[有界主线程任务队列]
    Queue --> Registry[设备注册与访问策略]
    Registry --> Teams[可注册的团队提供者]
    end
    subgraph SharedMod[现有双端 mod：Factory Automation]
    AE[ME 网页接口方块与 AE 适配]
    end
    Registry --> AE
    Registry --> Other[其他 mod 的设备提供者]
    AE --> Grid[当前连接的 AE 网络]
```

## 2. 代码与制品边界

| 现有 mod | 安装位置 | 职责 |
| --- | --- | --- |
| Single Port HTTP Probe，`singleporthttpprobe` | 仅服务器 | 同端口 HTTP/HTTPS 和更新服务；公开设备 API/DTO、登录与会话、通用权限策略、团队提供者注册、ServerUtilities 适配、设备目录、任务调度、通用订单日志与静态网页 |
| Factory Automation，`factoryautomation` | 客户端和服务器 | ME 网页接口方块、物品、TileEntity、配方与游戏内界面；服务端 AE 提供者负责当前网格、AE 权限、库存、合成规划/提交、CPU 状态及 crafting ID 恢复 |

API 是更新 mod 内的代码包，建议位置 `port-probe/src/main/java/dev/gtnh/portprobe/api/web/`；稳定接口和不可变 DTO 不依赖 AE、ServerUtilities、Netty 或前端框架。通用实现放在同一源码集的 `web/`、`auth/`、`teams/` 等包中，静态页面随原 JAR 发布，由游戏服务器提供。AE 方块和提供者放在现有 `src/main/java/dev/gtnh/factoryautomation/ae/web/`。游戏端部署制品沿用现有两个 JAR。

其他 mod 编译时以 `compileOnly` 引用现有更新 mod 的开发 JAR，运行时使用它提供的 API；API 类只打包到更新 mod。Factory Automation 可选地声明 `after:singleporthttpprobe`，在服务端确认更新 mod 存在后才加载 AE 网页注册适配类。方块本体、客户端入口、公共字段和方法签名不引用该服务端 API；客户端继续仅安装 Factory Automation，更新 mod 不加入客户端同步清单。缺少更新 mod 时方块保留但网页功能不可用。

更新 mod 的公共实现通过已注册的提供者调用设备，不直接引用 AE 类，因此单独安装时仍可提供更新及其他设备服务。通用订单持久化和玩家代理生命周期由它维护，AE 的 `PlayerSource`、规划对象和 crafting link 操作封装在 Factory Automation 的服务端适配中。ServerUtilities 适配在更新 mod 内按是否安装可选加载；其他团队 mod 也通过同一 API 注册。

构建继续使用现有 `portProbe` 与 `main` 源码集及各自 JAR 任务。增加实际 Minecraft 类或成员访问后，为服务端源码集配置相应重混淆发布流程；当前 HTTP 探测 JAR 无这些成员引用，不能以原构建假定新增世界功能已可在正式环境运行。

设备提供者作为服务端受信任的 mod 代码运行，注册权限判断不能替代平台的会话检查。第一版不向其他 mod 开放任意网页脚本执行；通用视图覆盖表格、字段、状态、进度和表单，AE 使用平台自带的专用面板。

## 3. 对其他 mod 提供的接口

以下为拟定契约，尚不是可调用的已发布类。DTO 使用普通 Java 8 类；示例省略包名及 DTO 实现。

```java
public interface IWebDeviceRegistry {
    <T> void registerType(IWebDeviceProvider<T> provider);
    void registerTeamProvider(ITeamProvider provider);
    <T> DeviceRegistration attach(String typeId, T target, DeviceIdentity identity);
}

public interface IWebDeviceProvider<T> {
    String typeId(); // 例如 factoryautomation:ae_web_interface
    int schemaVersion();
    DeviceSchema schema(); // 视图、字段、操作、参数和展示方式
    DeviceDescriptor describe(T target);
    AccessDecision authorize(T target, WebPrincipal principal, WebOperation operation);
    WebDocument read(T target, WebRequestContext context, String viewId, WebQuery query);
    WebActionResult invoke(T target, WebRequestContext context, String actionId, WebInput input);
}

public interface ITeamProvider {
    String providerId();
    TeamRef findTeam(UUID worldId, UUID playerId); // 没有真实团队时返回 null
    boolean isMember(TeamRef team, UUID playerId);
}

public interface DeviceRegistration extends AutoCloseable {
    void changed(); // 通知元数据、权限或数据版本变化
    void close();   // 卸载实例；目录保留离线记录
    void removed(); // 实际拆除设备；删除目录记录和失效引用
}
```

`WebPrincipal` 由平台构造，只包含已验证的 Minecraft UUID、当前名称及会话信息。查询参数、请求体和提供者的展示字段不能指定或覆盖请求者身份。`WebRequestContext` 提供操作 ID、截止时间和有界异步任务登记能力，不直接提供网络连接。

`DeviceIdentity` 包含存档 UUID、设备 UUID、位置、创建者及选定的可见策略。`DeviceDescriptor` 是名称、类别、状态和分组键等元数据；有权限后才返回给浏览器。`AccessDecision` 区分目录可见、视图可读、操作可执行，并给出可展示的拒绝原因。

平台依次检查有效会话、设备可见策略、提供者授权、设备就绪状态和参数约束。提供者无法通过返回 `allow` 跳过前面的检查。目录先执行 `DISCOVER`，各视图和操作再分别调用授权；按钮是否显示以实际能力列表为准，执行时再次检查。

所有涉及设备对象的方法在服务器主线程调用，包括 `describe` 和 `authorize`。返回值必须是复制后的不可变数据，不能包含 TileEntity、ItemStack、实时网格集合或其他世界对象。异步操作返回 `202 + taskId`，后续结果继续由平台调度；提供者不得在调用中等待 Future、执行网络请求或进行长时间磁盘操作。

注册类型在 FML 初始化阶段完成，服务器启动前冻结类型目录。类型键必须含所属 mod 的命名空间；重复键或不兼容 schema 拒绝注册并报告来源，不覆盖已有类型。次版本允许增加可选字段；不兼容变更提升 API 或 schema 主版本。

设备实例在服务端 TileEntity 与世界、AE 节点就绪后登记；区块卸载时关闭登记，实际破坏时删除目录记录。提供者也可适配未实现本接口的第三方方块：由服务端适配代码扫描已加载区块并调用 `attach`，不要求原方块继承平台基类。

## 4. 设备身份、加载和团队范围

设备 UUID 写入 TileEntity NBT，并与存档 UUID 组合定位；位置用于重新定位，不充当权限证明。重启保留 UUID；复制放置、蓝图生成的新设备重新分配 UUID。加载时发现重复 ID 必须分配新 ID 并更新目录，避免复制的 NBT 接管旧设备。

设备目录持久化名称、位置、类型和权限策略。区块卸载后不发送旧库存或继续执行操作；能够独立确认权限的设备可显示“未加载”，AE 权限无法实时判断时隐藏设备，不能沿用上次授权。查询不强制加载区块。确实需要离线持续合成的网络，由玩家已有区块加载设施保持相关区块加载。

| 可见策略 | 规则 |
| --- | --- |
| `AUTHENTICATED` | 有效微软/Minecraft 会话，再满足提供者权限；AE 仅在玩家手动关闭团队限制后使用此模式 |
| `OWNER` | 设备创建者本人，再满足提供者权限 |
| `TEAM` | 所选真实团队的当前成员，再满足提供者权限；AE 有真实团队时默认使用此模式 |

`TEAM` 保存固定的 `TeamRef(providerId, worldId, teamKey)`；设备所属团队不会因为放置者退队、换队而自动转移。选择团队时验证设置者是成员且拥有设备配置权限；团队解散、成员退出或适配不可用后相应访问停止。没有团队时使用 `OWNER`，不把空团队、ID 0 或未知团队视为共同团队。

AE 方块持久化 `teamOnly`，新放置及缺失此字段的 NBT 均按 `true` 处理。开启时自动绑定放置者的真实团队；放置者无团队时仅本人可访问，选项仍保持开启，后续可手动关联真实团队。已绑定团队暂不可用时拒绝访问，不自动切换到开放模式。玩家在游戏内设置中明确关闭后才使用 `AUTHENTICATED`，重新开启则恢复团队判断；设置变化立即使相关授权结果和未提交预览失效。

首个团队提供者接入 **ServerUtilities 2.4.13**。已核对本地 JAR 的版本和 `ServerUtilitiesAPI`、`Universe`、`ForgePlayer`、`ForgeTeam` 签名。为真实团队在其扩展数据中持久保存一个平台团队实例 UUID，结合存档范围形成 `teamKey`，不只保存可重用的 short UID 或名称。只认当前成员，好友、盟友和邀请者不自动算同团队，也不自动混用 BetterQuesting 的队伍。成员查询直接按已验证 UUID 取得真实 `ForgePlayer`，不用 Web 玩家代理触发 ServerUtilities 的 fake-player 规则。

需要特别处理：该版本 `isPlayerInTeam(uuid, 0)` 可将无团队玩家判断为匹配，因此适配层先确认是真实存在的非空团队。其他团队 mod 可自行注册 `ITeamProvider`，同一设备明确选择一个提供者。

## 5. ME 网页接口方块

建议注册名 `factoryautomation:ae_web_interface`，中文名称“ME 网页接口”。采用独立有线 AE 节点，不建立额外无线网格；默认消耗 1 个频道及少量 AE 能量，具体能耗与正式配方在实现中定稿。游戏内界面提供名称、Web 启用状态、“仅同团队访问”（默认勾选）和所属团队；设置操作验证 AE `BUILD` 权限，只能选择设置者自己的真实身份或团队。关闭团队限制只解除团队条件，不能跳过微软登录或 AE 权限。

TileEntity 实现 `IGridProxyable` / `IActionHost`，沿用已实现接入点的 `AENetworkProxy` 生命周期和 NBT 模式。Web 目录读取节点当前的 `IGrid`，不能把现有无线编号、放置者 UUID 或保存的旧网格当成当前访问权限。

一个实际 AE 网络可连接多个网页接口。平台先过滤玩家可访问的接口，再按当前 `IGrid` 分组；列表显示一张网络卡片，可切换有效接入方块。同网格的快照和权限探测共用缓存。`IGrid.getId()` 仅用作当前运行期分组；稳定 URL 使用设备 UUID，并附当前网格修订号。拆线、合网、分网或重启后旧预览失效。

| 第一版视图或操作 | 对应 AE 能力 | 网页权限 |
| --- | --- | --- |
| 网络目录、库存、可合成目录 | `IStorageGrid`、物品 monitor、`getCraftingMultiPatterns()` | `EXTRACT` |
| CPU 与当前合成进度 | `ICraftingGrid.getCpus()`、`ICraftingCPU` | `EXTRACT` |
| 计算与确认合成 | `beginCraftingJob()`、`submitJob()` | `CRAFT`，该版本同时要求 `EXTRACT` |
| 修改网页接口的游戏内设置 | 当前网格安全缓存 | `BUILD` |

AE 没有 `VIEW` 权限；这里把 `EXTRACT` 明确作为网页读取权限，是本平台的第一版映射。不能用现有 `WirelessRuntime.permitted/visible` 的 `BUILD` 检查代替读取或合成权限。

AE 本身在未启用安全终端时默认允许访问；**网页仍默认受“仅同团队访问”限制，不会因此向其他已登录玩家开放。** 默认访问条件为“有效微软/Minecraft 身份 + 同团队（无团队时仅本人）+ 对应 AE 权限”。玩家手动关闭团队限制后，访问条件变为“有效微软/Minecraft 身份 + 对应 AE 权限”；此时无安全终端的网络可由其他已登录玩家访问。有安全终端时仍须满足 AE 权限，同团队不会授予缺失的 AE 权限。

节点、供电和频道不可用时拒绝实时读取与下单。网格启动及重连后等待安全缓存初始化，并检查安全提供者状态；存在但尚未就绪或冲突的安全提供者时返回“权限初始化中/安全配置异常”，不能把这些临时状态误判为故意不设安全终端。权限和团队变动立即影响下一次请求；缓存的数据快照不是授权凭证。

读取采用已验证 GameProfile 对应的 AE 玩家身份。执行来源使用 `PlayerSource`；其 `EntityPlayer` 身份同时用于 AE 原生权限判断，保留该版本 AE 全访问开关对 GameProfile 的处理。该开关通过 AE 的 `ToggleFullAccess` 命令登记，并非网站管理员身份或普通 OP 自动获得；网页不自行登记全访问权限。

## 6. 库存与合成流程

物品身份由服务端登记为不透明 `itemKey`，内部对应注册名、metadata 和规范化 NBT；搜索名称不参与身份判断。浏览器不能提交任意 NBT。库存、需求量、CPU 字节数等 long 字段使用十进制字符串，避免 JavaScript 数量精度丢失。

第一版只提供物品库存与物品合成；流体、源质等其他存储类型以后通过视图能力扩展。显示名称从服务端可用数据生成；无名称时退回注册名和 metadata。图标先使用占位或已有安全静态资源，不要求服务端加载客户端渲染类。

1. 选择可合成物品及数量，提交 `craft.plan`。平台主线程重新检查设备、网格、`CRAFT` 权限和额度，调用 AE 异步规划，立即返回任务 ID。
2. 轮询任务，显示材料、缺料、所需 CPU 空间。Future 完成后才读取结果，主线程不等待计算。模拟/缺料结果不可直接提交；第一版不启用“忽略缺料强制合成”。
3. 玩家确认后提交 `craft.submit`，带预览 ID 和幂等键。重新检查身份、可见范围、权限、网格修订号、预览有效期和库存；预览不是材料预留。
4. 在主线程选择满足容量及玩家合成模式的空闲 CPU，再次检查并调用 `submitJob(job, null, cpu, ..., playerSource, false)`。返回 null 明确记为拒绝，不擅自重试。空闲 CPU 策略让不同网页订单不会自动合并到已有任务中。
5. 成功记录 AE crafting ID，网页显示运行状态、目标物品、剩余工作量、耗时及 CPU 暂停状态。完成品仍按原生玩家合成路径回到网络，不发送到浏览器或玩家背包。

显式指定 CPU 时，适配层也验证 `CraftingAllow`：该版本自动选 CPU 的过滤不能假定对指定 CPU 同样执行。网络工作进度使用 `getStartItemCount/getRemainingItemCount`，与最终成品数量分开展示；不把中间工作量解释为已经交付的成品。

订单日志包含存档、设备、玩家 UUID、预览、幂等键、物品、数量、CPU 定位、AE crafting ID 及结果。重复确认返回原订单；同一键对应不同内容返回冲突。先持久化提交意图，再执行主线程提交并记录结果。提交后连接超时，前端查原订单，不创建另一笔订单。

订单状态包含 `SUBMITTING / RUNNING / COMPLETED / CANCELLED / REJECTED / UNKNOWN`。游戏存档与订单日志无法构成共同的数据库事务；崩溃后若无法确认原任务是否接受或完成，标为 `UNKNOWN`，不自动补单。第一版展示网络所有当前合成和本人网页订单，不提供取消他人订单、库存提货或配送操作。

## 7. 玩家离线与订单恢复

网页身份独立于游戏在线状态。设计支持玩家退出游戏后查看和下单，但 AE 网络与合成机器仍需服务器运行、区块加载、供电和频道正常。

在线时使用真实服务器玩家的 `PlayerSource`。离线时由服务端以**已经微软/Minecraft 验证的同一 GameProfile**创建受控的 Web 玩家代理，基于 Forge `FakePlayer`，再构造真正的 `PlayerSource`。代理不加入在线玩家列表、不中转游戏登录、不读取玩家背包文件，也不拥有额外 OP 或创造权限；聊天和统计输出只收集为网页任务信息。不能让任意 `BaseActionSource.isPlayer()` 返回 true 来替代，因为该版本多处直接转换为 `PlayerSource`。

第一版采用 **原生独立玩家合成**，`requestingMachine=null`；网页方块作为访问入口，不接收成品。不先实现 `ICraftingRequester`：该机制会将任务生命期绑定到请求机器，卸载或拆除接口时可能取消任务，而这里只需让原 AE 网络继续执行玩家已经接受的合成。

实时用返回的 crafting ID 和 CPU 完成/取消监听器跟踪；独立玩家 link 没有 requester nexus，不能只依赖 `ICraftingLink.isDone()` 判断完成。固定版本的 `CraftingCPUCluster.getLastCraftingLink()` 已通过本地 JAR `javap` 核对，可按 crafting ID 在加载后的 CPU 中恢复运行关联；版本特定调用封装在 AE 适配层。恢复找不到任务不等于已完成，保持未确认状态，等相关区块加载后再核对。方块卸载或权限撤销后停止新操作及数据访问，已接受合成遵循 AE 本身的执行规则。

Web 玩家代理、CPU 监听器和网格引用在世界卸载时清理。离线下单、OP 一致性、缺料消息和第三方存储兼容性必须在独立 GTNH 副本验证后才启用；目前的源码核对不能视作已经完成游戏验证。

## 8. 微软登录与同端口 HTTPS

用户只需点击“微软登录”，在微软页面完成登录；服务器取得 Minecraft Java profile 的 UUID 和名称，与 `online-mode=true` 的游戏身份直接一致。邮箱、微软对象 ID、Xbox 用户 ID 都不作为 AE 玩家 UUID；没有 Java profile 的账号不能获得 AE 身份。

鉴权链为微软个人账户 OAuth → Xbox 用户认证 → 面向 Minecraft 的 XSTS → Minecraft 服务令牌 → 使用该令牌读取 `/minecraft/profile`。这与已核对的 Prism 11.1.1 认证链一致。网页登录需注册本项目自己的微软应用并验证 Xbox/Minecraft 服务访问，不能借用 Prism 客户端 ID 或读取其账号文件。

标准网页方案为游戏服务端 OAuth 授权码流程，使用 state、PKCE 和固定回调。身份验证与向外部服务请求在独立 I/O 线程池执行，取得的 UUID 回到主线程用于权限判断。浏览器只持有网站入口的随机会话 cookie，设置 `HttpOnly`、`Secure`、`SameSite=Lax`，默认绝对有效期 24 小时，支持登出和撤销；会话由更新 mod 创建和校验。微软/Xbox/Minecraft 令牌不发送给前端、不写入访问日志，完成身份验证后无需持续保存游戏令牌。回调与写操作采用配置中固定的外部 origin（含端口）、state/CSRF 校验；不从未经验证的 Host 或跳转参数生成回调。

**同端口 HTTPS 复用 21134。** 0.3.0 已加入 Minecraft、明文 HTTP 和 TLS 分流；TLS 分支通过 JDK `SSLEngine` 与现有 Netty `SslHandler` 解密后进入 HTTP/1.1，检查 TLS 记录版本、长度与 ClientHello 前缀，并处理 TCP 分片及 Minecraft 首字节碰撞。当前先验证 Java 25 / Netty 4.0.10 的 TLS 1.2，不替换整合包 Netty。测试安装与验收见[同端口探测说明](Single-Port-HTTP-Probe.md)。

微软正式网页回调要求 HTTPS，localhost 开发回调属于例外。游戏入口的浏览器访问与正式证书确认正常后，使用 `https://有证书的游戏域名:21134/auth/microsoft/callback`，完整地址需登记到应用。`http://vat-n68.mutong1.com:21134/...` 和此次自签测试证书均不能作为正式登录方案已验收的依据。

正式证书需要域名控制权或商家配合。不能假定用户能为 `mutong1.com` 的子域名签发证书；商家可提供该主机名的证书及私钥、协助域名验证或提供实际 TLS 终止服务。自有域名则可指向同一个游戏入口，以 DNS-01 验证申请证书，不占用新的服务器监听端口；该自有域名的网页接入仍单独验证。

2026-10-12 安装前公网旧版 0.1.0 的 TLS 握手失败；安装 0.3.0 后，以测试包公开证书校验的 HTTPS 主页与 `/api/v1/status` 均返回 200，状态报告 `transport=https`、`tlsAvailable=true`。同端口 HTTP 状态仍返回 200。系统默认信任库拒绝该自签证书，错误为 `SEC_E_UNTRUSTED_ROOT`；此结果证明当前 TLS/页面可达，同时明确正式证书信任尚未解决。

若需要避免 OAuth 回调，可选微软 device code 流程：页面显示短码与微软验证地址，服务端按规定间隔轮询；短码只属于创建它的浏览器登录尝试，device code 和结果令牌留在服务端。它省去回调地址，不保护明文 HTTP 上的网站会话和订单，也不能解决被拦截的浏览器 API 请求；正式账户及 AE 操作入口仍采用 HTTPS。默认授权码方案，device code 作为同一身份接口的可选实现。

### 8.1 阿里云 DNS 自动签发与续签

0.3.0 自签测试证书已验证商家域名与游戏端口的 TLS 可达性，接下来确认正式证书来源。当前公网使用的是 mod 的测试证书，商家其他网站的证书不能直接用于此入口，也不代表可以取得证书私钥。若商家可提供本主机名的正式证书及私钥，mod 可使用 PKCS12 配置加载；其续签与交付方式需商家确认。若商家不提供，则本节保留自有域名 DNS-01 方案，并单独实测该域名接入。

用户已确认拥有自己的域名，未备案，DNS 由阿里云管理。若后续启用同端口 HTTPS，可选 **Let's Encrypt ACME + 阿里云 DNS-01**：签发与续签只验证域名的 DNS 控制权，不依赖网页入口的端口；HTTP-01 要求 80，TLS-ALPN-01 要求 443，均不适合当前只有 21134 的入口。[验证方式依据](https://letsencrypt.org/docs/challenge-types/)

只有确认此域名在游戏入口可用时，才可选择一个自有子域名，例如 `api.example.com`，添加 CNAME 指向 `vat-n68.mutong1.com`，API 地址为 `https://api.example.com:21134/`。CNAME 值不包含端口；证书签给自有域名，请求也必须通过该域名访问。当前被拦截的域名不因增加 CNAME 或证书而变得可用。域名、DNS 区域及微软回调 origin 由服主固定配置，不能根据 HTTP Host 自动申请证书。

证书管理作为现有仅服务端更新 mod 的公共功能实现，随原 JAR 发布。后台 ACME 客户端和阿里云 DNS 适配器在独立 I/O 线程运行；无需服主安装 shell 脚本或额外 mod。服务器需要能向证书服务及阿里云 API 发起出站 HTTPS 请求，并进行 DNS 查询；不新增游戏服务器的监听端口，权威 DNS 的 53 端口由阿里云提供。

服主只需首次配置域名、ACME 联系邮箱及阿里云 RAM 用户的 DNS API 凭据。RAM 授权限定到指定域名的必要操作：添加验证记录、按记录 ID 删除及所需查询；不用阿里云主账号密钥。阿里云目前的 DNS 写权限粒度是域名，不能声称一个普通域名授权能被限制为仅修改某条 TXT；需要更细隔离时再采用独立子域管理。凭据、证书私钥和 ACME 账户密钥仅保存在服务端受保护目录，排除在网页、更新发布目录和日志之外。[RAM 权限依据](https://help.aliyun.com/zh/dns/alibaba-cloud-dns-custom-permission-policy-reference-dns)

拟定自动流程：

1. 启动时读取并复用持久保存的证书、私钥和 ACME 账户；已有有效证书立即供 TLS 使用，不在每次重启时重新签发。
2. 首次无证书或进入续签窗口时创建 ACME 订单，通过阿里云 API 在 `_acme-challenge.api.example.com` 添加 TXT，并保存此次创建的记录 ID。等待 DNS 传播、核对权威查询结果后再请求验证；所有等待有超时，不阻塞游戏主线程。
3. 取得证书及中间证书链，确认配置域名、有效期、私钥匹配并成功构建新的 JDK TLS 上下文。以一个完整的 PKCS12 文件原子替换持久证书，避免私钥与证书分步更新导致重启时不匹配。
4. 原子切换供新连接使用的 TLS 上下文，新 `SSLEngine` 使用新证书；已有 TLS 连接和 Minecraft 连接继续运行，正常续签无需重启服务器。
5. 按记录 ID 清理此次创建的 TXT；不能清空同名的其他验证记录。记录签发、清理和重试状态，重启后继续处理自身遗留记录。

启动时检查续签状态，运行期间至少每天两次查询 ACME Renewal Information（ARI），按 CA 建议窗口选择续签时间。兜底规则按证书实际有效期计算：剩余约三分之一时续签；不足十天的短期证书在有效期过半时续签。不写死“每 60 天续一次”。Let's Encrypt 已宣布默认有效期在 2027-02-10 从 90 天缩为 64 天，因此周期应随实际证书变化。[续签与重试建议](https://letsencrypt.org/docs/integration-guide/)、[有效期调整](https://letsencrypt.org/2026/10/07/64-day-certs)

DNS/API 或签发失败时继续使用尚未过期的旧证书，保留状态并退避重试，在服务端日志报告原因和剩余有效期。证书确已过期或首次签发尚未成功时，账户登录与 AE 操作入口暂不可用，不降级到明文 HTTP；原游戏连接独立运行。服务随游戏进程启停，长期停服期间不会续签，重新启动时先恢复签发流程。

**未备案不妨碍上述 DNS-01 域名验证，但证书不能代替网站备案，也不能取消备案提示页。** 用户已报告当前网页入口受此限制；不得把 JSON API、Git 通信或 21134 端口视为备案豁免依据。仅使用阿里云 DNS 并不意味着网页托管在阿里云；域名解析至中国内地服务器与非中国内地服务器的网页访问规则不同，网页入口应按实际托管地区和服务规则选型。[阿里云访问规则](https://help.aliyun.com/zh/icp-filing/not-for-the-record-dns-can-access-to-different-areas)

本节是待实现方案；尚未配置 DNS、创建 RAM 凭据或申请证书。实施时先用 ACME staging 验证签发、失败恢复和热替换，再使用生产证书验证同端口浏览器握手；staging 证书不用于正式账户登录。ACME 与 DNS 依赖须按项目工具链和运行时要求选型，不因加入证书功能更改既有字节码目标。

### 8.2 网页入口受限时的部署分支

以下是同端口直连实测失败后的候选，当前不部署。先完成商家域名 HTTPS 测试，不能把自有域名被拦截直接推广到商家域名。

Git 可使用 SSH、HTTP 或 Git 协议；目前未核对用户 Git 地址使用的协议、端口及网页拦截范围。Git 正常只能证明该通信路径可用，不能证明浏览器中的 `fetch` 可以读 API。JSON API 仍可能经过同一 HTTP/HTTPS 接入限制；不能把“API 可用”直接当成浏览器、POST 或微软回调均可用。[Git 协议依据](https://git-scm.com/book/en/v2/Git-on-the-Server-The-Protocols)

| 部署分支 | 前提 | 网页与证书 | 游戏侧变化 |
| --- | --- | --- | --- |
| 外部静态页面直接调用游戏 API | 从实际网页 origin 测试 HTTPS API、OPTIONS 和 POST 均正常，无备案提示或重定向 | 页面由允许该域名的外部静态托管提供 HTTPS；游戏 API 仍需有效 TLS 证书 | 更新 mod 增加 CORS 与跨域会话，保持 21134；微软登录可用 device code |
| 外部网页与中转，失败后的候选 | 商家域名及同端口 HTTPS 已实测不可用，且用户重新选择外部托管；mod 可出站连接外部服务 | 外部入口提供页面、API 转发和微软回调，统一管理网站证书 | 更新 mod 主动建立出站 HTTPS 通道；无需游戏 TLS 服务端、浏览器到游戏的 CORS 或新增监听端口 |

第一分支不能仅凭 EXE/curl 成功而启用。HTTPS 页面直接请求目前的明文 HTTP API 会被浏览器按混合内容阻止；CORS 不会解除这一限制。需要允许固定网页 origin、OPTIONS 预检和必要请求头；跨站 cookie 还受浏览器限制，因此此分支应另行设计短期、可撤销的 API 会话凭据，并在实际浏览器验证后启用。不能通过 `mode:no-cors`、伪装 Git 请求或关闭证书校验作为实现。[CORS](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/CORS)、[混合内容](https://developer.mozilla.org/en-US/docs/Web/Security/Defenses/Mixed_content)

第二分支的请求路径为“浏览器 → 外部 HTTPS 网站 → mod 已主动建立的出站通道 → 现有设备调度器 → AE 提供者”。先验证有界 HTTPS 长轮询，可在兼容性核对后选用 WSS；保持请求 ID、截止时间、消息大小、重连退避及游戏主线程预算。外部服务断开时页面明确显示服务器离线，不积压或重放过期下单；订单沿用原有幂等键与恢复规则。

中转负责服务器接入鉴权、路由和 HTTP 请求/响应转发，不能自行提交玩家 UUID 作为授权结果。微软身份链、会话校验、团队与 AE 权限仍由更新 mod 执行；AE 方块及提供者仍在 Factory Automation。每个通道绑定服务器实例和凭据，请求带对应会话；中转重连不能切换到其他服务器或沿用其他实例的会话。浏览器请求页面同一 origin 的 `/api/*` 和 `/auth/*`，由外部服务转发，会话 cookie 不设置为游戏服务器域名。

该分支增加了外部网页/中转的运行依赖，延迟与带宽取决于部署地点；不能只用一个静态 Pages 网站替代中转后端。优先选具备托管 HTTPS 与自动证书续签的入口，避免在游戏 mod 内管理网站证书。实际服务、费用和用户网络可达性尚未选定或验证；本次只修正设计，没有创建或发布外部服务。现有 EXE 更新仍使用已验证的游戏端口服务，网页部署不自动改变其更新地址。

## 9. HTTP 契约与前端

沿用 `/updates/v1/*` 更新服务；网页平台采用通用设备路由，其他 mod 不必创建自己的 HTTP 服务器。下表路径由游戏服务器同端口 HTTPS 入口接收，`/` 提供静态页面。

| 方法与路径 | 内容 |
| --- | --- |
| `GET /` | 登录入口与页面外壳，不内嵌设备数据 |
| `GET /auth/microsoft/start` | 创建登录尝试并跳转微软 |
| `GET /auth/microsoft/callback` | 校验登录尝试、取得 Minecraft 身份并创建会话 |
| `GET /api/v1/me` | 当前已验证身份、会话状态 |
| `POST /api/v1/logout` | 撤销当前会话 |
| `GET /api/v1/devices` | 已授权的设备目录，AE 设备按实际网格合并展示 |
| `GET /api/v1/device-types` | 当前可见设备使用的视图与动作描述 |
| `GET /api/v1/devices/{id}/views/{viewId}` | 提供者的视图，支持分页与版本游标 |
| `POST /api/v1/devices/{id}/actions/{actionId}` | 执行允许的动作或开始异步任务 |
| `GET /api/v1/tasks/{id}` | 本人任务结果，并重新校验当前设备访问权限 |
| `GET /api/v1/orders/{id}` | 本人订单，并重新校验当前网络访问权限 |

AE 注册 `items`、`craftables`、`cpus`、`crafting` 视图以及 `craft.plan`、`craft.submit` 动作。确认输入示例：

```json
{
  "planId": "plan-opaque-id",
  "idempotencyKey": "browser-generated-unique-key"
}
```

物品、数量、设备和玩家已绑定在服务端预览中，确认时不允许替换。设备 ID 不接受坐标拼接或任意世界路径。未登录返回 401；无目录可见权限时按不存在处理；已可见但无动作权限返回 403；过期预览或网格变化返回 409；设备未就绪返回 503；限流返回 429。错误体提供稳定错误码和简短中文说明。

页面先显示微软登录，完成后进入“我的设备”。AE 面板提供物品搜索、库存/可合成筛选、数量输入、预览确认和合成列表；其他设备按 schema 显示表格、进度、状态和操作。团队选择属于设备设置，普通查看者不用自行配置团队。

第一版使用 HTTP 轮询，可见页面约每 2 秒请求变化，不为网页另开 WebSocket 端口。物品视图采用分页、固定快照版本和增量更新；游标绑定网格修订号、搜索及排序，版本变化时重新获取，不拼接不同版本的分页。未授权的数据不进入响应或浏览器缓存，私有响应设置 `Cache-Control: no-store`。

## 10. 实施顺序与验收

1. 在现有更新 mod 内实现 API、设备目录、主线程调度及 ServerUtilities 团队适配；用测试提供者验证第三方类型注册、实例卸载和团队权限。
2. 先安装 0.3.0 测试包，验证商家域名、游戏端口 HTTPS、浏览器页面及原入服；再确定正式证书和续签来源。随后在更新 mod 内实现微软 Minecraft 身份验证，用真实正版账号核对 UUID。当前不增加外部网站/中转，不新增游戏监听端口。
3. 在 Factory Automation 内增加 ME 网页接口方块、服务端注册适配及只读视图，验证默认团队限制、手动关闭与重新开启、不同安全卡、无安全终端、退队、多个接口、合网及分网。
4. 更新 mod 提供通用任务、玩家代理与订单日志，Factory Automation 完成 AE 预览、提交及状态恢复；在独立 GTNH 副本完成下列操作验收后发布第一版。

| 必须验证的行为 | 通过标准 |
| --- | --- |
| 两个现有 mod 的部署边界 | 服务器安装两个现有 JAR，客户端仅安装 Factory Automation；客户端缺少更新 mod 时正常加载；公共 API 只存在于更新 JAR；更新服务可独立于 AE 方块提供者启动 |
| 当前同端口 HTTPS | 商家域名的 HTTPS 状态与页面直接返回 0.3.0；HTTP 与游戏入服正常；测试证书与正式可信证书分阶段验收 |
| 候选外部网页与中转（若另行选择） | 实际玩家网络可访问网站及微软回调；游戏 mod 仅出站连接且验证外部 TLS；中转不能用任意 UUID 代替会话；断线不重放过期下单或泄漏旧库存 |
| 可选浏览器 API 直连 | 从实际网页 origin 验证 HTTPS GET、OPTIONS、鉴权 POST 和会话；无备案提示或重定向；不依赖 curl、Git 成功或浏览器关闭安全检查 |
| 可选 DNS-01 与证书持久化 | 无新增监听端口；自动创建/清理自身 TXT，其他记录不变；重启复用账户和有效证书；DNS 传播延迟、API 失败和签发限流正确重试 |
| 可选游戏 TLS 证书热替换 | 新连接呈现新证书；旧连接及 Minecraft 连接正常；加载错误不覆盖旧有效证书；过期时账户及 AE 入口不可用且不降级明文 |
| 本人、其他玩家与同团队 | 每个视图与操作权限正确；知道设备/任务 ID 也不能越权 |
| 默认团队限制与开关 | 新设备和缺失 NBT 字段时默认开启；关闭后解除团队条件但保留 AE 检查；重新开启或退队后未授权访问及预览立即失效 |
| 无安全终端及安全缓存启动 | 无终端时仍默认拒绝非同团队玩家；手动关闭团队限制后遵循 AE 开放规则；初始化期间不短暂泄漏 |
| 合成权限 | 有 EXTRACT 无 CRAFT 能查看不能下单；撤销权限后新提交拒绝 |
| CPU 模式、缺料与资源竞争 | 仅玩家 CPU 可用、仅自动化 CPU 拒绝；预览后库存变化正确失败 |
| 离线玩家 | 同一已验证 UUID，离线仍按 AE 权限执行；无聊天处理异常或额外权限 |
| 重复请求与崩溃恢复 | 正常重试只得到原订单；无法确认时 UNKNOWN，不自动再次合成 |
| 区块卸载、拆接口及存档重启 | 不发送旧库存或访问失效对象；原生合成与订单关联按实际状态处理 |
| 设备复制与团队变动 | 无重复设备接管、空团队共享或设备跟随放置者自动转队 |
| 游戏与网页并发 | 快照和规划受总量、用户并发及每 tick 预算限制，不阻塞游戏主线程 |

初始配置采用秒级快照、单玩家单个未完成规划、有界全服队列及数据条目/响应大小上限；实际时间和容量预算依据目标服务器测试调整。HTTP 超时之前取消尚未执行的排队动作；已提交动作保留订单记录并允许查询。身份验证和更新下载共用入口但使用各自的请求、并发和 I/O 预算。

## 11. 核对依据与当前限制

- AE 固定版本：[安全枚举](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/config/SecurityPermissions.java)、[SecurityCache](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/me/cache/SecurityCache.java)、[ICraftingGrid](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/networking/crafting/ICraftingGrid.java)、[ICraftingCPU](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/networking/crafting/ICraftingCPU.java)。
- AE 实现：[PlayerSource](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/networking/security/PlayerSource.java)、[库存权限路径](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/me/storage/NetworkInventoryHandler.java)、[CPU 提交与持久化](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/me/cluster/implementations/CraftingCPUCluster.java)、[CraftingLinkNexus](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/crafting/CraftingLinkNexus.java)；本地对应 JAR 核对了 `getLastCraftingLink()`。
- [ServerUtilities 2.4.13 团队 API](https://github.com/GTNewHorizons/ServerUtilities/blob/2.4.13/src/main/java/serverutils/lib/data/ServerUtilitiesAPI.java)与本地安装 JAR；[Forge 1.7.10 FakePlayer](https://github.com/MinecraftForge/MinecraftForge/blob/1.7.10/src/main/java/net/minecraftforge/common/util/FakePlayer.java)。
- [微软 OAuth 回调规则](https://learn.microsoft.com/en-us/entra/identity-platform/reply-url)、[device code 流程](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-device-code)、[Let's Encrypt DNS-01](https://letsencrypt.org/docs/challenge-types/)。
- Prism 11.1.1 官方源码：[认证流程](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/auth/AuthFlow.cpp)、[微软认证](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/auth/steps/MSAStep.cpp)、[Minecraft token](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/auth/steps/LauncherLoginStep.cpp)、[profile 查询](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/auth/steps/MinecraftProfileStep.cpp)。这些是集成参考，不能证明本项目新应用已取得实际服务访问。

已完成设计、固定版本源码与二进制签名核对、0.3.0 本地 TLS/HTTP 测试及公网 HTTPS 页面/状态测试；没有注册微软应用、申请正式域名证书、执行真实账号登录或安装新 AE 方块。正式证书信任、完整游戏入服、离线代理与 AE 下单仍分别验收；自签测试证书不覆盖正式登录的验收。
