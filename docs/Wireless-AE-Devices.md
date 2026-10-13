# 无线 AE 设备与编号信息框

更新日期：2026-10-13。当前开发版本：`0.9.14-dev`。
基线仍为 GTNH 2.9.0-RC-1，AE2 rv3-beta-1073-GTNH、AE2 Fluid Crafting 1.5.110-gtnh、Waila 1.19.34。

## 设备与使用

| 无线方块 | 原生处理逻辑 |
| --- | --- |
| 无线 ME 存储总线 | AE `PartStorageBus` 的优先级、过滤与外部存储 |
| 无线 ME 输入总线（AE） | AE `PartImportBus` 的自动输入、过滤与升级卡 |
| 无线 ME 输出总线（AE） | AE `PartExportBus` 的自动输出、合成请求、过滤与升级卡，包含本 mod 的类别卡 |
| 无线 ME 流体存储总线 | AE2FC `PartFluidStorageBus` 的流体过滤、优先级与外部储罐 |
| 无线 ME 流体输入总线 | AE2FC `PartFluidImportBus` 的储罐抽取、流体过滤、红石控制与升级卡 |
| 无线 ME 流体输出总线 | AE2FC `PartFluidExportBus` 的流体输出、红石控制、过滤与升级卡 |
| 无线 ME 接口 | AE `TileInterface` 的库存、样板、自动补货与合成 |
| 无线 ME 二合一接口 | AE2FC `TileFluidInterface` 的物品、流体、样板与切换页面 |
| 无线 ME 接口（薄片） | AE `PartInterface` 的薄片模型、库存、样板与自动合成 |
| 无线 ME 二合一接口（薄片） | AE2FC `PartFluidInterface` 的薄片模型、物品、流体、样板与切换页面 |
| 无线 ME 驱动器 | AE `TileDrive` 的十个元件槽、优先级与存储监视 |
| 无线 ME 箱子 | AE `TileChest` 的元件槽、投入槽及顶部存储终端 |
| 无线 ME IO 端口 | AE `TileIOPort` 的存储元件输入／输出、搬运模式、红石控制与升级卡 |

NEI 搜索上述名称，或在创造物品栏“红石”分类取得。临时配方为原设备 + 末影珍珠 + 红石粉。
这些是新物品，不把已有 AE 设备自动变为无线；原设备的库存与现有世界登记不改动。

普通右键打开设备自身配置，右侧“编号网络”按钮进入共用的编号选择界面；
空手潜行右键也能直接打开编号选择。编号页返回按钮重新打开设备配置。
原生 AE 内存卡潜行右键复制编号，普通右键粘贴编号；由服务器验证设备与目标 AE 网络的 BUILD 权限。
`0.7.5-dev` 默认在放置时使用玩家快捷栏／主背包中的第一张内存卡自动绑定，支持配置关闭。
第一张无有效编号时不继续找后面的卡，AE 网络中的卡不会被读取；详见[放置自动绑定规则](Wireless-ME-Networks.md#放置时自动绑定075-dev)。

六种总线和两种薄片接口使用原生部件的薄片模型、选择范围和碰撞箱，物品栏、手持与掉落物也使用原生模型。
它们仍是独立无线宿主，不是插到线缆上的新部件。贴着容器放置时，处理面朝向被点击的容器。
支持六个方向，可用扳手调整处理面，旋转时保留过滤与升级并重新建立无线连接。
薄片宿主内部只有一个原生部件，没有中心线缆，禁止再插入线缆或其他部件。
其原生侧面 GUI、红石控制、原型升级卡名额和过滤处理由 AE 负责。

## 无线流体输入总线（0.9.14-dev）

新增“无线 ME 流体输入总线”，以原生 ME 流体输入总线 + 末影珍珠 + 红石粉无序合成。
直接托管目标 AE2FC 的 `PartFluidImportBus`，沿用储罐抽取、过滤、红石控制、升级卡和原生调度，
接入已有编号绑定、信息框、薄片模型、六面放置、旋转及无线拆卸返还逻辑。
仅在 AE2FC 已注册原生流体输入总线时启用，遵守其流体 I/O 配置。

完整构建、Spotless 与 Checkstyle 通过；588 项自动测试通过，零失败、零错误。
已有几何与拆卸测试加入新总线，覆盖六向碰撞、选择和点击穿过、无线物品身份、配置与绑定保存、升级卡分离返还。
发行包的 292 个类均为 Java 8 字节码（52），未包含 AE、AE2FC 或 JUnit 的依赖类。
实际储罐输入、过滤和界面显示尚待游戏内验证；本次只生成 JAR，未安装到游戏实例。

## 薄片接口与样板容量卡（0.7.9-dev）

- 新物品保留独立登记；已有方块接口继续使用原登记和存档格式。
- 两种薄片接口直接托管原生 `PartInterface` / `PartFluidInterface`，沿用原生六面模型、配置界面、样板槽、流体页和升级卡槽。编号页返回正确的接口配置界面。
- 使用对应原生薄片接口 + 末影珍珠 + 红石粉无序合成。放置、编号绑定、扳手旋转和拆卸规则与无线薄片总线一致。
- 样板容量卡原先无法放入方块接口，是因为 `StackUpgradeInventory` 按代理代表物品查 `Upgrades.getSupported()`，我们的无线物品没有继承原设备的支持登记。
- 在 AE2 和 AE2FC 的 `postInit` 完成后，逐设备复制原生升级卡的种类和最大安装数量到无线物品。不会放开原设备不支持的卡；无线 IO 端口等使用自身代表物品的设备也获得对应的原生卡支持。
- 两种接口的样板容量卡上限均沿用原版 3 张；原生界面每张增加一行 9 个样板槽，最多 36 个。已有样板与升级卡继续由原生 NBT 持久化。
- 方块接口子类加入原生接口终端注册表；薄片接口使用原生部件类，已在原生注册表内。

自动测试覆盖原生升级卡槽的接受/拒绝、3 张上限、移除后重新安装、存档重读、metadata 区分，以及两种薄片的六面碰撞/选择与无线拆卸掉落。完整游戏验证由用户进行：分别搜索两个“薄片”接口，绑定编号后安装容量卡，确认样板行数、流体页及拆卸后的无线物品身份。

## 连接与存档

无线绑定改为共用 `WirelessEndpoint`，GT 原仓室通过适配器保持原所有者、代理与配置入口。
AE 设备加入同一服务端调度，不另建频道上限或额外扫描网络。
每台设备只保留一条虚拟 AE 连接，占用其原型需要的频道，供电、权限、重算和换接入点规则沿用已有实现。
没有自动区块加载；设备或接入点卸载后停止连接。正常 AE 设备继续按其原逻辑连接线缆。

五种原生完整设备使用对应 TileEntity 的子类；构造完成、代理启动前禁用物理连接方向，
后续朝向变更仍由已有代理 mixin 限制。总线宿主不对外暴露可供线缆连接的网格节点。
代理、库存、样板、升级与设备原生状态继续使用 AE 的 `TileEvent` NBT 处理。
新增所有者 UUID 和 `factoryWireless` 绑定字段；原有 GT 绑定字段格式保持兼容。

普通挖掘与潜行扳手拆卸掉落无线方块，携带配置、原所有者与编号绑定。
真实元件、库存、样板、升级卡按原设备逻辑单独掉落，方块配置中不复制这些真实库存。
重新放置时按实际放置玩家的 AE 权限恢复绑定，并写入该玩家的 AE 身份；不会继承前一个绑定者的权限。
创造模式直接删除方块。编号记录仍由用户在编号页手动删除。
AE 安全系统强制拆除无线总线时，以整台无线方块处理掉落，避免只拆出内部的普通 AE 部件。

## 方块信息框

Waila 信息框为所有新设备、原有六种无线 GT 仓室、编号接入点追加：

```text
网络编号：#42  主生产网络
无线状态：在线
```

未绑定与编号已删除分别显示“未绑定”“网络不存在”；离线、无权限、网络缺电、
控制器冲突、等待分配和频道不足沿用原状态翻译。改编号和中文名称后使用服务器当前目录值。
信息由 Waila 的服务器 NBT 请求同步；客户端不读取全局编号目录，也不逐帧扫描 AE 网络。

## 验证

使用 `scripts/build.ps1 -Tasks @('spotlessApply', 'test', 'build', '--offline')` 构建。
完整构建、Spotless 与 Checkstyle 通过；243 项自动测试通过，零失败、零错误、零跳过。
发行 JAR 的 136 个类均为 Java 8 字节码（版本 52），未包含 AE2FC 或其他编译接口依赖的类。
自动测试覆盖旧 GT 绑定格式的往返和库存字段保留、损坏绑定清理、信息框整数编号和中文名称、
未绑定与已删除状态，以及已有共享编号、频道预算、内存卡和升级功能的回归。
实际设备取料、合成和 UI 验收由用户在独立测试实例进行：

1. 同一编号下分别放置十种设备，普通右键打开原生配置，点击“编号网络”绑定，再返回原配置。
2. 输入／输出总线朝向箱子，验证过滤、加速与类别卡；存储总线验证优先级和外部库存变化。
3. 两种接口分别提交物品和流体样板，检查补货、执行合成、阻挡模式以及二合一的切换页面。
4. 驱动器插入元件，ME 箱子插入元件并从顶部访问；验证库存、投入槽、优先级与元件数据。
5. 看向每种新设备和原有无线仓室，确认编号、中文名称及状态；修改编号名称后信息更新。
6. 拆卸、重放、重进世界、区块卸载后绑定恢复，无元件／库存复制；其他玩家重放时按其 AE 权限恢复，并以该玩家身份检查权限。
7. 缺电、频道用尽、权限撤销和多个接入点失效时仍按共享编号规则显示并换点。
8. 两种流体总线朝向储罐，验证流体过滤、外部库存、输出、升级卡和红石控制；IO 端口验证元件搬运与模式切换。
9. 五种总线从六个方向放置，检查薄片模型、空白处点击穿过、点击部件打开界面、碰撞和扳手旋转。

### 测试实例安装

确认游戏进程已关闭后，已将 `0.7.0-dev` 安装到
`D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.0-dev.jar`。
文件大小 283907 字节，SHA-256：
`56A7ECC8790C8E722BD6AE9C49EBAE9E3E788BD22522012465895C0B0EC2D30D`。
旧 `0.6.4-dev` 完整备份至
`D:/Game/PrismLauncher/instances/modTest/.minecraft/factoryautomation-mod-backups/wireless-ae-devices-20261010-010005/`。
安装前后均核对文件哈希，mods 目录仅保留一个 Factory Automation JAR。
本次未启动游戏或修改存档，以上游戏内验收尚待用户完成。

## 源码依据

### 扳手拆卸返还无线总线（2026-10-10，0.7.7-dev）

AE `PartPlacement` 在客户端的右键事件中先调用 `wrenchLogic`，再通过 `PacketPartInteraction`
在服务端执行同一处理。原实现把宿主中的部件当作普通线缆部件，使用
`getItemStack(PartItemStack.Wrench)` 生成原版总线掉落并调用 `removePart`，绕过无线方块自身拆卸逻辑。

新增晚期 mixin，仅对 `TileWirelessBus` 拦截该扳手路径；客户端继续发送原生扳手请求，
服务端统一调用无线方块的整机拆卸方法。普通 AE 线缆部件仍走原处理。
在移除前生成无线方块掉落并保存原生过滤、优先级、名称和无线所有者／编号；
原升级卡继续由方块销毁时的原生部件掉落逻辑返还，避免原版总线或升级卡重复掉落。
保留 Forge `BreakEvent` 和 `canMineBlock` 检查，只在成功移除后放入背包，背包满则掉到地上。

280 项测试及完整构建、Spotless、Checkstyle 通过。新增测试覆盖五种总线的无线掉落身份、
原生配置和绑定数据、真实升级卡与配置分离，并检查 AE 扳手拦截调用和服务端保护／掉落顺序。
没有启动游戏，实际扳手交互仍待用户验证。

确认游戏已关闭后，已安装 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.7-dev.jar`。
大小 312213 字节，SHA-256：`290176EDFF57B1AF354D527B57BA82DB5245B749E441D43E1BCBDC5075E41DD8`。
旧 `0.7.6-dev` 备份至 `factoryautomation-mod-backups/wireless-bus-wrench-20261010-122325/`，
新旧包均核对哈希，mods 目录只保留一个版本。未修改存档。

### 薄片总线、流体总线与 IO 端口（2026-10-10，0.7.6-dev）

- 新增无线 ME 流体存储总线、无线 ME 流体输出总线、无线 ME IO 端口。搜索名称中的“流体存储”“流体输出”“IO”即可找到，配方继续使用对应原设备 + 末影珍珠 + 红石粉。
- 流体总线直接宿主 AE2FC 的原生部件，使用其流体存储类型、过滤和原生升级卡规则。流体输出总线跟随 AE2FC 的流体 I/O 配置；测试实例该配置已开启，无需修改整合包配置。
- 五种总线的场景渲染委托 AE `CableBusContainer.renderStatic`，物品渲染委托原部件的 `IItemRenderer`。选择、点击及碰撞读取部件 `getBoxes`，通过 `BusCollisionHelper` 处理六个方向；没有重写一套模型尺寸或渲染循环，也不画整块立方体。
- IO 端口继承 `TileIOPort`，保留原库存、元件搬运、模式和升级处理，渲染使用原生 `RenderIOPort`，仅追加无线所有者、编号绑定及物理线缆隔离。
- 保持三种旧无线总线的方块登记、宿主 TileEntity 登记和原生部件 NBT；已有过滤、升级卡和编号不需要迁移。
- 新增自动测试，直接使用 AE/AE2FC 五种部件，覆盖六向薄片范围、近处命中、空白处穿过、分段碰撞、负坐标偏移、部件尚未同步时的空碰撞及 IO 的原生继承关系。测试依赖固定目标版本的已有接口，不打包进发行 JAR。

完整构建、Spotless 和 Checkstyle 通过；277 项测试通过，零失败、零错误、零跳过。
发行包内 145 个类均为 Java 8 字节码（52），不含依赖 mod 的类。
确认 Minecraft 进程已关闭后，已更新测试实例：

```text
D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.6-dev.jar
```

文件大小 310253 字节，SHA-256：
`3E3E5DC4991D9B3E3D169E2669C847135BFD73DE5CC94AE2A8A7D96BC00EA3C9`。
旧 `0.7.5-dev` 备份至 `factoryautomation-mod-backups/wireless-thin-buses-io-20261010-115417/`，
备份与安装均验证哈希，mods 目录仅保留一个版本。本次未启动游戏或修改存档。

游戏内画面、实际流体输送及 IO 搬运由用户在独立实例验收。

### 驱动器透明与编号按钮修复（2026-10-10，0.7.4-dev）

用户报告无线 ME 驱动器前面的十个槽位透明，以及原生设备界面的“编号网络”按钮点击无响应。

- 无线驱动器原先只沿用原生 AE 贴图，使用普通方块渲染；原生前面贴图有透明槽位，需要 `RenderDrive` 输出槽位底面和元件/状态灯。新增客户端渲染适配，向已注册的 AE 渲染器传入原生 `BlockDrive`，保留当前世界中的无线 `TileDrive` 子类，让朝向、真实元件和状态仍来自当前设备。物品栏、手持与掉落物也委托已有的原生物品渲染器。没有复制 AE 渲染实现或新增依赖。
- Forge `OpenGuiHandler` 先 `player.openGui(...)` 初始化界面，然后才设置 `player.openContainer.windowId`。按钮原来在 `initGui` 中保存值，得到尚未赋值的 `0`；服务端窗口校验拒绝该请求。现在保存容器对象，在点击时读取实时编号。服务端窗口、距离、所有者和权限校验继续生效。
- 新增按钮回归测试，复现初始化后设置窗口编号的顺序，检查发送动作/编号，以及隐藏、禁用和范围外点击不会发送请求。264 项测试通过，零失败、零错误；Spotless、Checkstyle 与完整构建通过，新增客户端类仍为 Java 8 字节码。

确认 Minecraft 进程已关闭后，已更新独立测试实例：

```text
D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.4-dev.jar
```

大小 296616 字节，SHA-256 为 `1C80C0B5BCCD14A013B4286CEC36030143C5E225CDB8E7E722B0452AFC31E489`。
旧包备份在 `factoryautomation-mod-backups/wireless-drive-gui-20261010-103127/factoryautomation-0.7.3-dev.jar`，安装前后核对哈希，mods 目录只保留一个版本。未启动游戏或修改存档，实际画面及编号页切换待用户重启游戏后验收。

游戏内重点检查：空驱动器正面不再能透视背后的世界；插入物品/流体元件后对应图案和状态灯显示；不同朝向一致。打开无线设备的原生配置，点击“编号网络”进入选择页，再返回原配置；检查驱动器元件仍在，其他无线 AE 设备的同类按钮也可用。

已读取与目标版本匹配的源代码：

- [AE GUI 解析 TileEntity／部件](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/core/sync/GuiBridge.java)
- [AE 部件宿主与 NBT](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/tile/networking/TileCableBus.java)
- [原生 AE TileEvent 保存与继承](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/tile/AEBaseTile.java)
- [二合一接口](https://github.com/GTNewHorizons/AE2FluidCraft-Rework/blob/1.5.110-gtnh/src/main/java/com/glodblock/github/common/tile/TileFluidInterface.java)

编译依赖新增固定版本 AE2FC，以及 AE 原生 ME 箱子继承链引用的 Mekanism、RotaryCraft、CoFH 编译接口。
依赖不传递拉取完整整合包，不打包到本 mod，不额外安装到游戏。
