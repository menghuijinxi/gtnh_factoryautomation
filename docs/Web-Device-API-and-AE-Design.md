# 网页设备注册接口与 AE 网络访问设计

设计日期：2026-10-12。目标：GTNH 2.9.0-RC-1、AE2 rv3-beta-1073-GTNH、ServerUtilities 2.4.13、Java 25；发行 API 保持 Java 8 兼容。

**实现状态**：首版已接入两个现有 mod，实际 API、安装与验证边界见 [ME 网页接口首版](AE-Web-First-Version.md)。下文保留设计及后续目标，不表示所有拟定 DTO、恢复能力和通用界面都已实现；当前接口为 `WebDeviceProvider` / `WebPlatform`。

用户已确认服务器开启 `online-mode=true`，公网入口为 `vat-n68.mutong1.com:21134`。本文件确定下一阶段的接口和行为；已实现同端口 HTTP/HTTPS、客户端 mod 更新、DNS-01 自动签发与证书热替换，以及 0.5.1 的游戏绑定账号与自动入口识别。自有域名证书已签发，但商家域名访问仍有证书域名不匹配警告。账号已完成本机验证，网页设备与 AE 操作首版已实现，真实网络运行尚待联调。

## 1. 选定方案

在现有仅服务端更新 mod **Single Port HTTP Probe** 内增加通用网页设备平台和公开 Java API。其他 mod 注册设备类型、视图、操作和权限判断，并登记实际设备实例；平台统一负责登录、会话、团队判断、路由、主线程调度和前端展示。

部署选择：网页继续运行在游戏服务器上，避免额外托管成本。商家域名 `vat-n68.mutong1.com:21134` 的 HTTPS 已通过公网验证，主页及 API 正常返回，没有出现备案提示页；为自有域名申请的证书不能消除商家域名的证书警告。当前账号方案接受用户选择的现有 HTTPS 入口，不依赖外部网页、中转或微软回调。

首个设备为现有双端 mod **Factory Automation** 内新增的 **ME 网页接口方块**：用线缆接入 AE，网页展示库存、可合成目录、CPU 和合成进度，支持预览与确认下单。合成成品留在原 AE 网络。方块自动出现在有权限玩家的页面中，玩家无需逐个绑定网络。部署沿用这两个现有 mod。

浏览器通过本服独立账号登录，账号在游戏中注册并绑定服务器当前玩家 UUID，以该 UUID 作为权限主体。**AE 网页访问默认开启“仅同团队访问”，同时检查当前 AE 权限；只有玩家手动关闭该选项后才解除团队限制。** 其他设备可选仅本人、指定团队或所有已登录玩家可见。团队条件与设备自身权限同时满足才允许访问。

```mermaid
flowchart LR
    Browser[浏览器] --> Port
    Game[游戏客户端] --> Port[现有 Minecraft TCP 端口]
    Port --> MC[原 Minecraft 协议管线]
    Port --> Web[HTTP / HTTPS 网页平台]
    subgraph ServerMod[仅服务端更新 mod：Single Port HTTP Probe]
    Web --> Auth[游戏绑定账号与玩家 UUID]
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
| Single Port HTTP Probe，`singleporthttpprobe` | 仅服务器 | 同端口 HTTP/HTTPS 和更新服务；公开设备 API/DTO、登录与会话、通用权限策略、团队提供者注册、ServerUtilities 适配、设备目录、任务调度、通用订单日志与静态网页；通用物品目录、拼音检索、客户端物品资料需求、接收／持久化缓存与配方查询，包括普通工作台、矿辞工作台、熔炉及可选 GT 机器配方适配 |
| Factory Automation，`factoryautomation` | 客户端和服务器 | 客户端原生物品名称、描述与图标生成／上传、资料同步开关；ME 网页接口方块、物品、TileEntity、方块自身合成配方与游戏内界面；服务端 AE 提供者负责当前网格、AE 权限、库存、样板读写、合成规划/提交、CPU 状态、实际合成链及 crafting ID 恢复 |

API 是更新 mod 内的代码包，建议位置 `port-probe/src/main/java/dev/gtnh/portprobe/api/web/`；稳定接口和不可变 DTO 不依赖 AE、ServerUtilities、Netty 或前端框架。通用实现放在同一源码集的 `web/`、`auth/`、`teams/` 等包中，静态页面随原 JAR 发布，由游戏服务器提供。AE 方块和提供者放在现有 `src/main/java/dev/gtnh/factoryautomation/ae/web/`。游戏端部署制品沿用现有两个 JAR。

其他 mod 编译时以 `compileOnly` 引用现有更新 mod 的开发 JAR，运行时使用它提供的 API；API 类只打包到更新 mod。Factory Automation 可选地声明 `after:singleporthttpprobe`，在服务端确认更新 mod 存在后才加载 AE 网页注册适配类。方块本体、客户端入口、公共字段和方法签名不引用该服务端 API；客户端继续仅安装 Factory Automation，更新 mod 不加入客户端同步清单。缺少更新 mod 时方块保留但网页功能不可用。

更新 mod 的公共实现通过已注册的提供者调用设备，不直接引用 AE 类，因此单独安装时仍可提供更新及其他设备服务。通用订单持久化和玩家代理生命周期由它维护，AE 的 `PlayerSource`、规划对象和 crafting link 操作封装在 Factory Automation 的服务端适配中。ServerUtilities 适配在更新 mod 内按是否安装可选加载；其他团队 mod 也通过同一 API 注册。

**模块边界更新（2026-10-14）**：与 AE 网络无关的配方查询、物品身份、拼音搜索、资料需求与缓存仍由更新服务提供。名称／描述和图标统一由玩家客户端调用原生入口生成，客户端部分放 Factory Automation；此入口不依赖 AE 方块。GT 机器配方按是否安装 GT 可选注册，逐 mod 图标／名称适配器、纹理推测和软件渲染已删除。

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
| `AUTHENTICATED` | 有效本服网页账号会话，再满足提供者权限；AE 仅在玩家手动关闭团队限制后使用此模式 |
| `OWNER` | 设备创建者本人，再满足提供者权限 |
| `TEAM` | 所选真实团队的当前成员，再满足提供者权限；AE 有真实团队时默认使用此模式 |

`TEAM` 保存固定的 `TeamRef(providerId, worldId, teamKey)`；设备所属团队不会因为放置者退队、换队而自动转移。选择团队时验证设置者是成员且拥有设备配置权限；团队解散、成员退出或适配不可用后相应访问停止。没有团队时使用 `OWNER`，不把空团队、ID 0 或未知团队视为共同团队。

AE 方块持久化 `teamOnly`，新放置及缺失此字段的 NBT 均按 `true` 处理。开启时自动绑定放置者的真实团队；放置者无团队时仅本人可访问，选项仍保持开启，后续可手动关联真实团队。已绑定团队暂不可用时拒绝访问，不自动切换到开放模式。玩家在游戏内设置中明确关闭后才使用 `AUTHENTICATED`，重新开启则恢复团队判断；设置变化立即使相关授权结果和未提交预览失效。

首个团队提供者接入 **ServerUtilities 2.4.13**。已核对本地 JAR 的版本和 `ServerUtilitiesAPI`、`Universe`、`ForgePlayer`、`ForgeTeam` 签名。为真实团队在其扩展数据中持久保存一个平台团队实例 UUID，结合存档范围形成 `teamKey`，不只保存可重用的 short UID 或名称。只认当前成员，好友、盟友和邀请者不自动算同团队，也不自动混用 BetterQuesting 的队伍。成员查询直接按已验证 UUID 取得真实 `ForgePlayer`，不用 Web 玩家代理触发 ServerUtilities 的 fake-player 规则。

需要特别处理：该版本 `isPlayerInTeam(uuid, 0)` 可将无团队玩家判断为匹配，因此适配层先确认是真实存在的非空团队。其他团队 mod 可自行注册 `ITeamProvider`，同一设备明确选择一个提供者。

## 5. ME 网页接口方块

建议注册名 `factoryautomation:ae_web_interface`，中文名称“ME 网页接口”。采用独立有线 AE 节点，不建立额外无线网格；默认消耗 1 个频道及少量 AE 能量，具体能耗与正式配方在实现中定稿。游戏内界面提供名称、Web 启用状态、“仅同团队访问”（默认勾选）和所属团队；设置操作验证 AE `BUILD` 权限，只能选择设置者自己的真实身份或团队。关闭团队限制只解除团队条件，不能跳过网页登录或 AE 权限。

TileEntity 实现 `IGridProxyable` / `IActionHost`，沿用已实现接入点的 `AENetworkProxy` 生命周期和 NBT 模式。Web 目录读取节点当前的 `IGrid`，不能把现有无线编号、放置者 UUID 或保存的旧网格当成当前访问权限。

一个实际 AE 网络可连接多个网页接口。平台先过滤玩家可访问的接口，再按当前 `IGrid` 分组；列表显示一张网络卡片，可切换有效接入方块。同网格的快照和权限探测共用缓存。`IGrid.getId()` 仅用作当前运行期分组；稳定 URL 使用设备 UUID，并附当前网格修订号。拆线、合网、分网或重启后旧预览失效。

| 第一版视图或操作 | 对应 AE 能力 | 网页权限 |
| --- | --- | --- |
| 网络目录、库存、可合成目录 | `IStorageGrid`、物品 monitor、`getCraftingMultiPatterns()` | `EXTRACT` |
| CPU 与当前合成进度 | `ICraftingGrid.getCpus()`、`ICraftingCPU` | `EXTRACT` |
| 计算与确认合成 | `beginCraftingJob()`、`submitJob()` | `CRAFT`，该版本同时要求 `EXTRACT` |
| 修改网页接口的游戏内设置 | 当前网格安全缓存 | `BUILD` |

AE 没有 `VIEW` 权限；这里把 `EXTRACT` 明确作为网页读取权限，是本平台的第一版映射。不能用现有 `WirelessRuntime.permitted/visible` 的 `BUILD` 检查代替读取或合成权限。

AE 本身在未启用安全终端时默认允许访问；**网页仍默认受“仅同团队访问”限制，不会因此向其他已登录玩家开放。** 默认访问条件为“绑定游戏 UUID 的有效网页会话 + 同团队（无团队时仅本人）+ 对应 AE 权限”。玩家手动关闭团队限制后，访问条件变为“绑定游戏 UUID 的有效网页会话 + 对应 AE 权限”；此时无安全终端的网络可由其他已登录玩家访问。有安全终端时仍须满足 AE 权限，同团队不会授予缺失的 AE 权限。

节点、供电和频道不可用时拒绝实时读取与下单。网格启动及重连后等待安全缓存初始化，并检查安全提供者状态；存在但尚未就绪或冲突的安全提供者时返回“权限初始化中/安全配置异常”，不能把这些临时状态误判为故意不设安全终端。权限和团队变动立即影响下一次请求；缓存的数据快照不是授权凭证。

读取采用已验证 GameProfile 对应的 AE 玩家身份。执行来源使用 `PlayerSource`；其 `EntityPlayer` 身份同时用于 AE 原生权限判断，保留该版本 AE 全访问开关对 GameProfile 的处理。该开关通过 AE 的 `ToggleFullAccess` 命令登记，并非网站管理员身份或普通 OP 自动获得；网页不自行登记全访问权限。

## 6. 库存与合成流程

物品身份由服务端登记为不透明 `itemKey`，内部对应注册名、metadata 和规范化 NBT；搜索名称不参与身份判断。浏览器不能提交任意 NBT。库存、需求量、CPU 字节数等 long 字段使用十进制字符串，避免 JavaScript 数量精度丢失。

库存支持物品与流体。名称与图标使用主动开启同步的玩家客户端提供的原生资料，服务端保存并先返回已有缓存。自己开启且有缓存时优先使用自己，缺失或未开启时使用其他玩家资料；没有任何上传记录时显示游戏默认名称与占位图。名称／描述批量同步，图标按网页当前可见需求生成。同一连接不重复核对，重连仍先显示旧缓存并按需验证 PNG。详见 [客户端资料同步设计](Web-Client-Presentation-Upload-Design.md)。

首版配方查询确定为工作台与机器配方：读取普通工作台、矿辞工作台、熔炉注册表和 GT `RecipeMap`，展示输入输出、数量、流体、概率、耗时、EU/t 与服务端可取得的特殊条件。新增 mod 向这些已支持注册表加入的配方自动纳入索引；特殊 NEI 页面和仅客户端组织的配方留到后续兼容，不作为首版完成条件。其他 mod 的私有机器配方可通过配方适配接口接入，不承诺通用调用所有 NEI handler。网页样板操作以服务端实际配方验证为准。

1. 选择可合成物品及数量，提交 `craft.plan`。平台主线程重新检查设备、网格、`CRAFT` 权限和额度，调用 AE 异步规划，立即返回任务 ID。
2. 轮询任务，显示材料、缺料、所需 CPU 空间。Future 完成后才读取结果，主线程不等待计算。模拟/缺料结果不可直接提交；第一版不启用“忽略缺料强制合成”。
3. 玩家确认后提交 `craft.submit`，带预览 ID 和幂等键。重新检查身份、可见范围、权限、网格修订号、预览有效期和库存；预览不是材料预留。
4. 在主线程选择满足容量及玩家合成模式的空闲 CPU，再次检查并调用 `submitJob(job, null, cpu, ..., playerSource, false)`。返回 null 明确记为拒绝，不擅自重试。空闲 CPU 策略让不同网页订单不会自动合并到已有任务中。
5. 成功记录 AE crafting ID，网页显示运行状态、目标物品、剩余工作量、耗时及 CPU 暂停状态。完成品仍按原生玩家合成路径回到网络，不发送到浏览器或玩家背包。

显式指定 CPU 时，适配层也验证 `CraftingAllow`：该版本自动选 CPU 的过滤不能假定对指定 CPU 同样执行。网络工作进度使用 `getStartItemCount/getRemainingItemCount`，与最终成品数量分开展示；不把中间工作量解释为已经交付的成品。

合成进度页新增任务搜索与当前任务材料搜索，默认把未完成任务和未完成材料分别排在前面；搜索可使用名称、注册名、CPU 和已记录材料，排序分页基于完整快照。点击材料进入独立的合成链查看器，以该材料为中心展示上游原料和下游产品，帮助核对实际采用的样板、替代材料及数量。新任务在可取得完整规划树时保存本次实际方案；原方案不可取得时明确说明，不把当前网络所有候选样板拼成“实际合成链”。交互与验收细则见 [第二轮网页设计](design/AE-Web-UI-V2.md)。

订单日志包含存档、设备、玩家 UUID、预览、幂等键、物品、数量、CPU 定位、AE crafting ID 及结果。重复确认返回原订单；同一键对应不同内容返回冲突。先持久化提交意图，再执行主线程提交并记录结果。提交后连接超时，前端查原订单，不创建另一笔订单。

订单状态包含 `SUBMITTING / RUNNING / COMPLETED / CANCELLED / REJECTED / UNKNOWN`。游戏存档与订单日志无法构成共同的数据库事务；崩溃后若无法确认原任务是否接受或完成，标为 `UNKNOWN`，不自动补单。第一版展示网络所有当前合成和本人网页订单，不提供取消他人订单、库存提货或配送操作。

## 7. 玩家离线与订单恢复

网页身份独立于游戏在线状态。设计支持玩家退出游戏后查看和下单，但 AE 网络与合成机器仍需服务器运行、区块加载、供电和频道正常。

在线时使用真实服务器玩家的 `PlayerSource`。离线时由服务端以**在游戏注册时绑定的同一 GameProfile**创建受控的 Web 玩家代理，基于 Forge `FakePlayer`，再构造真正的 `PlayerSource`。代理不加入在线玩家列表、不中转游戏登录、不读取玩家背包文件，也不拥有额外 OP 或创造权限；聊天和统计输出只收集为网页任务信息。不能让任意 `BaseActionSource.isPlayer()` 返回 true 来替代，因为该版本多处直接转换为 `PlayerSource`。

第一版采用 **原生独立玩家合成**，`requestingMachine=null`；网页方块作为访问入口，不接收成品。不先实现 `ICraftingRequester`：该机制会将任务生命期绑定到请求机器，卸载或拆除接口时可能取消任务，而这里只需让原 AE 网络继续执行玩家已经接受的合成。

实时用返回的 crafting ID 和 CPU 完成/取消监听器跟踪；独立玩家 link 没有 requester nexus，不能只依赖 `ICraftingLink.isDone()` 判断完成。固定版本的 `CraftingCPUCluster.getLastCraftingLink()` 已通过本地 JAR `javap` 核对，可按 crafting ID 在加载后的 CPU 中恢复运行关联；版本特定调用封装在 AE 适配层。恢复找不到任务不等于已完成，保持未确认状态，等相关区块加载后再核对。方块卸载或权限撤销后停止新操作及数据访问，已接受合成遵循 AE 本身的执行规则。

Web 玩家代理、CPU 监听器和网格引用在世界卸载时清理。离线下单、OP 一致性、缺料消息和第三方存储兼容性必须在独立 GTNH 副本验证后才启用；目前的源码核对不能视作已经完成游戏验证。

## 8. 游戏绑定账号与同端口 HTTPS

已放弃微软 OAuth / Xbox / Minecraft 服务登录。当前方案不需要注册应用、等待审核、客户端密钥或固定回调地址。

玩家从 Factory Automation 的 ServerUtilities 背包侧栏“网页账号”按钮打开注册界面。服务器从当前连接的 EntityPlayerMP 取得 UUID 和名称，不接受客户端指定绑定身份。仅游戏连接可以注册；浏览器只能登录，不能注册、改绑或重置账号。支持 online-mode=true 和 false，权限主体是该服务器实际使用的 UUID。正版更名保留 UUID；离线服务器改名或切换验证模式需管理员迁移，不能按名称自动合并。

每存档创建一次随机 32 字节公开盐，保存为 `<存档>/data/singleport-web-accounts.json`。重启、升级和备份恢复保留此盐；复制整个存档也会复制同一账号域。需要独立账号域时应在停服后由管理员明确重新初始化，原账号需要重新注册。损坏的账号文件会禁用账号服务，不能静默生成新盐覆盖旧数据。

密码按 NFKC 规范化，8～128 个 UTF-16 字符，不接受控制字符或未配对代理字符。第一层是 PBKDF2-HMAC-SHA-256（存档盐、100000 次、32 字节），Base64 编码后作为本服派生密码。第二层采用 RFC 5802/7677 SCRAM-SHA-256（每账号随机 32 字节盐、600000 次）。算法版本 `world-scram-sha256-v1`，参数固定并校验，不能由网页挑战任意降级。

注册在游戏客户端后台线程计算 StoredKey、ServerKey，通过原游戏连接提交。服务端只保存这两个校验键、账号盐、绑定 UUID、玩家名和版本修订号，不保存原始密码、本服派生密码或 ClientKey。忘记密码时进入游戏，在自己的“网页账号”界面填写两次新密码即可重置，无需旧网页密码。新账号盐由服务器的一次性改密请求提供，请求绑定当前游戏玩家 UUID、两分钟有效并且只能使用一次；完成后撤销该 UUID 的全部网页会话与待处理登录。游戏内重置信任游戏登录身份；离线服务器的防冒名能力由其游戏认证提供。

网页登录使用带客户端和服务端随机 nonce 的 SCRAM 挑战应答，登录证明绑定完整对话；请求有效期两分钟、一次使用，并绑定浏览器 HttpOnly 临时 cookie 和来源地址。会话随机令牌存内存、绝对有效期 24 小时，Cookie 使用 `__Host-` 前缀、Secure、HttpOnly、SameSite=Strict。重启、登出或改密撤销会话。POST 的 Origin 必须与当前 HTTPS 请求 Host 的主机、端口一致；登出还校验会话 CSRF。账号与来源分别限速，待处理请求、会话、线程池和队列有上限。

网页脚本与密码计算库全部随服务器 JAR 提供，不访问 CDN。现代浏览器使用 WebCrypto；不可信证书导致 WebCrypto 不可用时，在 Worker 中使用内置 SJCL 1.0.8，保持相同的 UTF-8、PBKDF2 和 SCRAM 结果。世界独立盐隔离跨服派生凭据，一次性证明防止录制后重放；两者不能阻止原始密码泄露后的撞库，也不能阻止冒充网站并修改 JavaScript 的主动攻击。HTTPS 仍负责传输与会话保护。

入口仍为现有 Minecraft TCP 端口，不开新端口。游戏内按钮读取当前连接的域名/IP 和实际端口，切换服务器自动跟随；网页 API 使用当前页面的相对路径。服务器无需配置公网 URL，只有特殊代理入口才设置 `accounts.publicUrl`。旧 `accounts.origin` 已忽略，详见[自动识别网页入口](Game-Bound-Web-Accounts.md#自动识别网页入口)。自签证书需要玩家在浏览器中接受；当前证书、域名、备案与入口策略另见 HTTPS 文档，本版账号方案没有微软回调依赖。

## 9. HTTP 契约与前端

沿用 `/updates/v1/*` 更新服务；网页平台采用通用设备路由，其他 mod 不必创建自己的 HTTP 服务器。下表路径由游戏服务器同端口 HTTPS 入口接收，`/` 提供静态页面。

| 方法与路径 | 内容 |
| --- | --- |
| `GET /` | 登录入口与页面外壳，不内嵌设备数据 |
| `POST /api/v1/auth/start` | 创建一次性 SCRAM 登录挑战 |
| `POST /api/v1/auth/finish` | 校验客户端证明、返回服务器证明并创建会话 |
| `GET /api/v1/auth/me` | 当前绑定身份、会话状态及 CSRF |
| `POST /api/v1/auth/logout` | 校验 CSRF 并撤销当前会话 |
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

页面先显示本服账号登录，完成后进入“我的设备”。AE 面板提供网络库存、合成进度、接口终端、样板终端、增广样板终端、合成链和配方查询。物品搜索、库存/可合成筛选、数量输入、预览确认沿用前述规则；合成进度支持任务与任务内材料搜索、未完成优先，并可从材料进入独立的链页面。其他设备按 schema 显示表格、进度、状态和操作。团队选择属于设备设置，普通查看者不用自行配置团队。七张页面参考及提示词见 [第二轮网页设计](design/AE-Web-UI-V2.md)。

内容搜索栏统一支持中文、拼音全拼、拼音首字母及中文/拼音混合输入，例如用 `qingtongfen`、`qtf` 或 `qt粉` 查找“青铜粉”。检索使用当前账号可见的客户端上传名称，资料抵达后中文与拼音均可查询；拼音匹配与授权、筛选、未完成优先排序及全量分页规则一致，详细约定见 [通用拼音搜索](design/AE-Web-UI-V2.md#通用拼音搜索)。

第一版使用 HTTP 轮询，可见页面约每 2 秒请求变化，不为网页另开 WebSocket 端口。物品视图采用分页、固定快照版本和增量更新；游标绑定网格修订号、搜索及排序，版本变化时重新获取，不拼接不同版本的分页。未授权的数据不进入响应或浏览器缓存，私有响应设置 `Cache-Control: no-store`。

## 10. 实施顺序与验收

1. 在现有更新 mod 内实现 API、设备目录、主线程调度及 ServerUtilities 团队适配；用测试提供者验证第三方类型注册、实例卸载和团队权限。
2. 安装更新 mod 0.5.1 和 Factory Automation 0.8.12，验证商家域名、游戏端口 HTTPS、浏览器页面及原入服；使用游戏内注册账号核对绑定 UUID、自动取址、网页登录和忘记密码后的游戏内重置。当前不增加外部网站/中转，不新增游戏监听端口。
3. 在 Factory Automation 内增加 ME 网页接口方块、服务端注册适配及只读视图，验证默认团队限制、手动关闭与重新开启、不同安全卡、无安全终端、退队、多个接口、合网及分网。
4. 更新 mod 提供通用任务、玩家代理与订单日志，Factory Automation 完成 AE 预览、提交及状态恢复；在独立 GTNH 副本完成下列操作验收后发布第一版。

| 必须验证的行为 | 通过标准 |
| --- | --- |
| 两个现有 mod 的部署边界 | 服务器安装两个现有 JAR，客户端仅安装 Factory Automation；客户端缺少更新 mod 时正常加载；公共 API 只存在于更新 JAR；更新服务可独立于 AE 方块提供者启动 |
| 当前同端口 HTTPS | 商家域名的 HTTPS 状态与页面直接返回 0.5.1；HTTP 与游戏入服正常；证书信任与账号功能分别验收 |
| 多服务器与自动地址 | 无客户端 URL 配置，切换服务器跟随本次连接；当前服务器域名和 IP 均可网页登录；跨站 Origin 被拒绝，特殊入口才使用服主可选覆盖 |
| 游戏内注册与忘记密码 | 注册及重置只使用服务端当前玩家 UUID；无需旧网页密码即可重置本人账号；他人不能修改；重置后旧密码、网页会话和待完成登录失效，新密码重启后可用 |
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
- [SCRAM RFC 5802](https://www.rfc-editor.org/rfc/rfc5802)、[SCRAM-SHA-256 RFC 7677](https://www.rfc-editor.org/rfc/rfc7677)、[Let's Encrypt DNS-01](https://letsencrypt.org/docs/challenge-types/)。

已完成设计、固定版本源码与二进制签名核对、同端口 TLS/HTTP 测试、证书自动签发与热替换、游戏绑定账号及本机网页登录验证。新版本游戏侧栏、目标服务器公网账号登录、离线代理与 AE 下单仍分别验收；账号验证不代表设备接口与 AE 方块已经实现。


## 机器信息面板落地（2026-10-14）

Factory Automation `0.9.28-dev` 增加 GT 网页信息覆盖板，更新服务 `0.7.11` 增加 `gregtech:machine` 原生读取提供者和独立“机器信息”页面。机器列表支持拼音／描述／坐标搜索、状态筛选和分页；详情显示状态、进度、储能、平均输入输出、停机原因、原生机器信息和本机槽位／储罐。初版只读、仅已加载设备可见，不依赖 AE 网络。通用类型提供者增加可选 `overview(user, parameters)` 接口，在平台主线程队列中调用并由提供者复查权限。覆盖板与服务端读取、团队权限的模块边界保持独立。安装、数据边界与验证见 [机器信息面板与覆盖板](Web-Machine-Panel.md)。
