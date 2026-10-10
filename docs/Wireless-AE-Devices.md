# 无线 AE 设备与编号信息框

日期：2026-10-10。开发版本：`0.7.0-dev`。
基线仍为 GTNH 2.9.0-RC-1，AE2 rv3-beta-1073-GTNH、AE2 Fluid Crafting 1.5.110-gtnh、Waila 1.19.34。

## 设备与使用

| 无线方块 | 原生处理逻辑 |
| --- | --- |
| 无线 ME 存储总线 | AE `PartStorageBus` 的优先级、过滤与外部存储 |
| 无线 ME 输入总线（AE） | AE `PartImportBus` 的自动输入、过滤与升级卡 |
| 无线 ME 输出总线（AE） | AE `PartExportBus` 的自动输出、合成请求、过滤与升级卡，包含本 mod 的类别卡 |
| 无线 ME 接口 | AE `TileInterface` 的库存、样板、自动补货与合成 |
| 无线 ME 二合一接口 | AE2FC `TileFluidInterface` 的物品、流体、样板与切换页面 |
| 无线 ME 驱动器 | AE `TileDrive` 的十个元件槽、优先级与存储监视 |
| 无线 ME 箱子 | AE `TileChest` 的元件槽、投入槽及顶部存储终端 |

NEI 搜索上述名称，或在创造物品栏“红石”分类取得。临时配方为原设备 + 末影珍珠 + 红石粉。
这些是新物品，不把已有 AE 设备自动变为无线；原设备的库存与现有世界登记不改动。

普通右键打开设备自身配置，右侧“编号网络”按钮进入共用的编号选择界面；
空手潜行右键也能直接打开编号选择。编号页返回按钮重新打开设备配置。
原生 AE 内存卡潜行右键复制编号，普通右键粘贴编号；仍由服务器验证设备所有者和网络权限。
`0.7.5-dev` 默认在放置时使用玩家快捷栏／主背包中的第一张内存卡自动绑定，支持配置关闭。
第一张无有效编号时不继续找后面的卡，AE 网络中的卡不会被读取；详见[放置自动绑定规则](Wireless-ME-Networks.md#放置时自动绑定075-dev)。

三种总线为独立整块方块，不是插到线缆上的新部件。贴着容器放置时，处理面朝向被点击的容器。
支持六个方向，可用扳手调整处理面，旋转时保留过滤与升级并重新建立无线连接。
总线内部只有一个原生部件，没有中心线缆，禁止再插入线缆或其他部件。
其原生侧面 GUI、红石控制、原型升级卡名额和过滤处理由 AE 负责。

## 连接与存档

无线绑定改为共用 `WirelessEndpoint`，GT 原仓室通过适配器保持原所有者、代理与配置入口。
七种 AE 设备加入同一服务端调度，不另建频道上限或额外扫描网络。
每台设备只保留一条虚拟 AE 连接，占用其原型需要的频道，供电、权限、重算和换接入点规则沿用已有实现。
没有自动区块加载；设备或接入点卸载后停止连接。正常 AE 设备继续按其原逻辑连接线缆。

四种原生完整设备使用对应 TileEntity 的子类；构造完成、代理启动前禁用物理连接方向，
后续朝向变更仍由已有代理 mixin 限制。总线宿主不对外暴露可供线缆连接的网格节点。
代理、库存、样板、升级与设备原生状态继续使用 AE 的 `TileEvent` NBT 处理。
新增所有者 UUID 和 `factoryWireless` 绑定字段；原有 GT 绑定字段格式保持兼容。

普通挖掘与潜行扳手拆卸掉落无线方块，携带配置、原所有者与编号绑定。
真实元件、库存、样板、升级卡按原设备逻辑单独掉落，方块配置中不复制这些真实库存。
同一所有者重新放置时恢复绑定；其他玩家放置时不继承前一个所有者的无线绑定。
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

1. 同一编号下分别放置七种设备，普通右键打开原生配置，点击“编号网络”绑定，再返回原配置。
2. 输入／输出总线朝向箱子，验证过滤、加速与类别卡；存储总线验证优先级和外部库存变化。
3. 两种接口分别提交物品和流体样板，检查补货、执行合成、阻挡模式以及二合一的切换页面。
4. 驱动器插入元件，ME 箱子插入元件并从顶部访问；验证库存、投入槽、优先级与元件数据。
5. 看向每种新设备和原有无线仓室，确认编号、中文名称及状态；修改编号名称后信息更新。
6. 拆卸、重放、重进世界、区块卸载后绑定恢复，无元件／库存复制；其他所有者放置时绑定清空。
7. 缺电、频道用尽、权限撤销和多个接入点失效时仍按共享编号规则显示并换点。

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
