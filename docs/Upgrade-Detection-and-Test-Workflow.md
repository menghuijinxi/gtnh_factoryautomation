# 升级自动检测与测试流程

升级检测核对：2026-10-02；材料规则与全息投影仪取料核对：2026-10-04，Asia/Hong_Kong。

目标：GTNH **2.9.0-RC-1**，GregTech **5.09.54.183**，StructureLib **1.4.45**，StructureCompat **0.7.5**，Microsoft OpenJDK **25.0.1**。

状态：本文保留开发前的源码核对与完整里程碑建议。2026-10-04 已创建 mod 工程并实现首版只读升级目标检测，实际命令与边界见[实现说明](Upgrade-Detector-Implementation.md)。相连方块扫描、执行替换、取料、测试场景生成和规则热重载尚未实现，本文的命令草案不要当作现有命令。用户已确定创造模式免材料、生存模式沿用全息投影仪取料；目标材料用量、旧部件回收等仍待定。

## 1. 环境确认

| 用途 | 已确认位置 |
| --- | --- |
| JDK / Gradle JVM 的 JAVA_HOME | `D:/Game/PrismLauncher/java/java-runtime-epsilon` |
| 命令行 Java | 上述目录的 `bin/java.exe` |
| Java 编译器 | 上述目录的 `bin/javac.exe` |
| 游戏入口 | 上述目录的 `bin/javaw.exe` |
| 目标实例 | `D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26` |
| 游戏目录 | 实例下的 `.minecraft` |

实际执行结果：`java.exe -version` 为 Microsoft OpenJDK `25.0.1+8-LTS`，64 位；`javac.exe -version` 为 `25.0.1`。实例配置为 `OverrideJavaLocation=true`，`JavaPath` 指向上述 `javaw.exe`。JAVA_HOME 应指向 JDK 根目录；不修改系统全局环境，也不据此强制覆盖模板的源码工具链或发行字节码目标。

## 2. 是否每次修改都要重启

**可以减少重启，但不能把运行中的 GTNH 当成可以随时卸载、替换和重新加载任意 mod JAR 的系统。** 推荐同时使用配置重载、调试器 HotSwap 和正常重启验证。

| 修改内容 | 可采用的方式 | 限制 |
| --- | --- | --- |
| 本 mod 的升级规则、扫描上限等数据 | 实现专用重载命令，解析成功后整体替换规则快照 | 必须由本 mod 明确实现；GTNH 不会自动重读所有配置 |
| 已加载类的已有方法体 | 调试器 HotSwap，重新编译后替换类定义 | JVM 必须支持；编译产物不能发生不受支持的结构变化 |
| 新增/删除字段或方法、修改继承关系/签名 | 默认重启 | 标准 HotSwap 不承诺支持这些变更；lambda 等也可能生成新方法 |
| 修改静态初始化或 Forge 初始化流程 | 重启 | HotSwap 不重跑静态初始化，也不自动重跑 mod 生命周期 |
| 新物品、方块、注册 ID、网络消息注册、依赖、Mixin/coremod | 重启 | 涉及初始化与类变换，首版按重启流程验证 |
| 材质与语言资源 | 客户端资源重载，例如 F3+T | 不重载 Java 逻辑、机器注册或世界状态 |
| 把新 JAR 放入完整实例的 mods 目录 | 关闭游戏后部署并重启 | 仅替换磁盘 JAR 不改变已经加载的类 |

Java 25 的标准类重定义允许修改方法体，但不允许添加、删除或改名字段和方法等结构变更；已有实例与静态字段保留，正在执行的方法栈仍可继续执行旧代码。[Java 25 Instrumentation 文档](https://docs.oracle.com/en/java/javase/25/docs/api/java.instrument/java/lang/instrument/Instrumentation.html#redefineClasses(java.lang.instrument.ClassDefinition...))

建议流程：启动一次带调试器的开发客户端，反复执行场景生成/重置命令和升级；适合 HotSwap 的修改直接热替换，数据修改用本 mod 的命令重载。注册或结构变更后重启；里程碑完成时用发行 JAR 在完整测试副本中做一次正常启动与持久化验证。

Prism 完整测试副本可另配置仅监听本机的 JDWP，再由 IDE 附加；需要核对重混淆、源码映射及实际类加载行为。开发客户端更适合作为首个 HotSwap 验证环境。当前未配置调试端口，也未证明本实例的游戏类可成功热替换；不依赖替换 JDK 或非标准增强 HotSwap 工具作为首版前提。

## 3. 能否自动创建测试存档和场景

**可以自动化；不需要用户逐块摆放。** 建议由 Minecraft 创建合法世界，再让本 mod 在游戏内生成场景，正常保存为存档。这能复用该实例的方块注册、TileEntity 初始化与存档格式。

开发环境可实现首次进入专用测试世界时自动布置；完整实例先用独立副本创建一次创造模式超平坦世界，再运行场景生成命令。也可在后续开发脚本中接入新世界创建流程。首次进世界之后，搭建、重置、发放材料、验证和保存均可由工具自动处理。

不推荐现在离线拼装带 GT 机器的 `.mca`/NBT 存档作为主要路径：Forge 方块映射、机器 ID、初始化与连接状态都需要匹配实例。先正常生成世界更容易得到可复现的测试。

建议开发专用命令，**这些命令目前不存在**：

| 命令草案 | 行为 |
| --- | --- |
| `/factorytest build` | 在专用测试区生成分组、混合等级、最高等级等场景 |
| `/factorytest reset` | 清理并重新生成本工具标记的测试区 |
| `/factorytest inventory` | 发放指令工具和本次升级所需目标部件 |
| `/factorytest assert` | 检查方块、等级、数量、状态和资源，输出验收结果 |
| `/factoryupgrade reload` | 重读本 mod 的规则数据，校验成功后重建升级索引 |

命令仅在显式启用的测试模式和有权限的玩家上下文中运行。测试区写入标记和边界；重置只处理该区域。使用固定布局和真实注册表选择实例已存在的方块，每次可重复搭建。

GT 机器不能只用一个基础 Block 和普通 metadata 就假定放置完成。`ItemMachines.placeBlockAt` 按物品 damage 查 `METATILEENTITIES`，选择基础 TileEntity 类型，再调用 `setInitialValuesAsNBT` 初始化实际机器、所有者和朝向。场景构建应沿用正常放置/初始化路径，并显式设置需要测试的连接与状态。[对应版本 ItemMachines](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/blocks/ItemMachines.java)

本次没有创建测试副本或存档，也没有改动日常实例。

## 4. 现有逻辑能自动识别什么

**在已检查的 API 中没有覆盖所有 GTNH 方块、直接返回唯一下一升级目标的通用接口。存在多套可复用的等级数据，可按系列自动生成关系。** “知道等级”“确定属于同一升级系列”和“能够安全替换”需要分别检查。

| 对象 | 对应版本已有数据 | 自动识别能力与边界 |
| --- | --- | --- |
| 加热线圈 | `IHeatingCoil.getCoilHeat(meta)`、`HeatingCoilLevel`；`BlockCasings5.getMetaFromCoilHeat` | 能自动判断温度顺序，并取得 GT 标准线圈目标；其他线圈实现需枚举实际注册变体并检查歧义 |
| 分级玻璃 | `GlassTier.getGlassBlockTier`、`getGlassList` | 能列出登记过的等级和候选；同级多种玻璃不等于同系列升级关系，需保持系列或由用户选择目标 |
| 分级机器外壳 | `CasingTier.getCasingBlockTier`、`getCasingList` | 能生成该表覆盖的标准外壳链，包含跨 Block 的等级；不涵盖所有结构方块，数值也不能直接当电压索引 |
| GT 分级机器、舱室、变压器 | `GregTechAPI.METATILEENTITIES`、`MTETieredMachineBlock.mTier`、`getMetaName()` | 可以扫描已注册对象；确定同系列还需结合类型、内部名称规则、配方和型号属性 |
| GT 导线/线缆 | `MTECable` 的材料、耐压、电流、绝缘、线损、粗细字段 | 能自动生成满足目标电压/电流的候选；升耐压和升载流是不同操作，同等级可有多种材料 |
| 其他多方块结构部件 | 部分 `GTStructureChannels` / StructureLib indicator 登记 | 可辅助发现有分级的系列；channel 名称、值和指示物不是通用升级契约 |
| 特殊控制器或结构尺寸变化 | 各机器自身实现 | 未发现通用自动转换契约，需按机器系列适配 |

两个已确认的陷阱：

- `IUpgradableMachine.isUpgradable()` 对应锁定/消音器等附加升级及数量限制，不返回下一电压等级的机器，不能作为本功能判定条件。
- 标准加热线圈的 metadata 不按等级递增。HSS-G 是 meta `4`，下一温度等级 HSS-S 是 meta `9`；meta `5` 已是更高的 Naquadah。不能使用 `meta + 1`，也不能假定 `MetaTileEntity ID + 1` 是升级目标。

普通机器也不能仅按 Java 类分组：许多机器都使用 `MTEBasicMachineWithRecipe`。例如拆包机采用 `basicmachine.unboxinator.tier.01`、`.02` 等内部名，并设置对应 `mTier` 和同一个配方表；这些信息可以组合验证系列，但不是所有附属 mod 都必须遵守的规范。只比较配方表同样不足以区分所有型号。

StructureLib `ChannelDescription.getAll()/getItems()` 虽然可以读取 indicator 数据，但源码明确声明该类不是 API。GT 的多个系列还共用 `casing` 等 channel 名；玻璃 channel 列表也含同级不同类型。首版以专门等级 API 为主；通用 channel 扫描只做诊断候选或版本固定的兼容适配，不能自动把相邻 channel 值连成升级链。

## 5. 推荐的自动检测方案

以**少量系列适配器 + 运行时注册表索引**实现，避免维护“每个方块 ID 对应下一个 ID”的大全。

1. 在各 mod 注册完成后读取等级表和已注册 MetaTileEntity，记录方块/机器身份、系列、真实等级和属性。
2. 线圈按温度、玻璃和外壳按自己的等级数据排序；机器按验证过的系列和 `mTier` 分组。每组确定下一实际存在的更高等级。
3. 返回明确状态：唯一可升级、最高等级、目标不唯一、未知系列、当前状态不支持替换。等级有空缺时显示实际目标，是否允许跨级执行另行定稿。
4. 多个材料/型号都满足要求时列出候选；不根据显示名、注册顺序或最低 ID 静默替玩家选择。可记住玩家为一个系列选过的目标规则。
5. 世界交互时只查缓存和遍历目标组，不对每个方块重复扫描全注册表。重载规则后废弃旧预览并重新校验。

只读取现有注册原型，不为检测重新调用带 ID 的注册构造函数。发行存档中的型号身份需要保持稳定；规则重载不改变方块/物品注册表。

系列适配器负责理解一套接口及其属性，特殊系列再补少量规则。它可以自动覆盖该系列当前实际注册的等级；对于未知系列保留诊断信息，逐步扩展覆盖范围。NEI 可用作人工核对展示，执行侧不依赖客户端 NEI 列表充当升级映射。

## 6. 相连相同方块的处理

以下为首版建议，混合等级、是否跨机器和是否跨级仍需在实现时定稿。

| 概念 | 建议规则 |
| --- | --- |
| 普通方块身份 | 注册 Block + 归一化后的变体 metadata；朝向/显示状态由适配器处理 |
| GT 机器身份 | 同一 MetaTileEntity 型号 ID；不以共用的基础 Block 判定同型号 |
| GT 导线身份 | 相同型号，即材料、粗细、绝缘等一致 |
| 相连 | 六面邻接，用 BFS/DFS 找连通组；仅角接或边接不纳入 |
| 线缆相连 | 邻接之外检查双方实际连接面，尊重断连状态 |
| 同系列不同等级 | 默认不并入当前相同型号组；后续可增加混合等级统一升级模式 |
| 未加载区块与数量上限 | 不主动加载；遇到边界或超过上限时报告扫描不完整并拒绝执行截断结果 |

建议交互为：选中方块 -> 显示下一等级、目标物品、连通数量和范围 -> 确认升级。服务端重新校验原型号、世界状态、权限与材料，再开始替换；客户端负责显示。

识别和替换应分开：每个系列还需要自己的状态迁移检查。优先保证朝向、染色及支持的配置；库存、流体、覆盖板、工作进度、网络身份不能通过复制整份 NBT 就假定兼容。首版可从无内部资源的线圈/玻璃/外壳验证，机器系列未完成状态迁移时明确拒绝执行。

生存消耗建议按“一块目标成品换回一块原部件”先实现，不自动制造升级材料；目标用量、旧部件回收及退还规则仍待定。创造免材料及生存取料来源已确定，见下文。任何操作须先完整预检查，留下原状态快照，失败时停止并恢复；世界更新、掉落与网络副作用需要游戏内专项验证，不能宣称天然具有数据库式原子性。

### 6.1 已确认的升级材料规则

| 模式/功能 | 用户已确定的行为 |
| --- | --- |
| 创造模式 | 无需持有升级材料，不扣除玩家背包、AE 或其他来源的物品；没有升级材料也能执行受支持的升级 |
| 生存模式 | 沿用目标版本多方块机器全息投影仪的材料来源和配置顺序，正常取用所需物品 |
| 附近箱子 | 后续增加搜索附近容器取料，方便前期玩家；早期版本不实现，具体范围、权限和顺序以后确定 |

MC 提供 `player.capabilities.isCreativeMode`，不会自动替我们实现自定义批量升级的免材料规则。`InventoryUtility` 的取料方法没有自动创造免消耗分支；全息投影仪的 `ConstructableUtility` 在服务端主动判断创造模式，调用直接建造分支，生存模式才创建 `IItemSource.fromPlayer(playerMP)`。我们的升级同样应在缺料检查和提取前判断模式；创造模式仍检查目标、权限、连通范围和可迁移状态。[全息投影仪入口](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/alignment/constructable/ConstructableUtility.java)

### 6.2 全息投影仪的实际取料逻辑

**沿用实际源码行为，不额外规定固定 AE 优先级。** `IItemSource.fromPlayer` 委托 `InventoryUtility`，先按配置的 inventory provider 顺序选库存，再按该库存槽位顺序逐项处理：匹配的直接物品可被取走；遇到无线终端、便携存储等物品时，才调用配置的 stack extractor 查询其内容。因此，材料和终端的槽位位置也可能影响取料先后。[IItemSource](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/structure/IItemSource.java)、[InventoryUtility](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/util/InventoryUtility.java)

本地 `config/structurelib.cfg` 的 provider 顺序为主背包、Baubles、Adventure Backpack、末影库存；extractor 列表含 AE2FC、无线合成终端、AE 无线终端、便携存储单元和部分背包支持。实际可用性取决于对应 mod、物品、条件及玩家配置；例如末影库存还需符合启用条件。这不是扫描附近箱子的逻辑，也不代表任意附近 AE 网络都可直接访问。

AE 支持由本地 StructureCompat `0.7.5` 提供。普通无线终端通过绑定信息定位网络，并检查范围和视图过滤；无线合成终端对 booster 有自己的范围规则。正式提取使用玩家操作来源和带能量的提取路径，不能绕过该网络的访问条件。[无线终端实现](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/WirelessTerminalStackExtractor.java)、[无线合成终端适配](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/CompatWCT.java)、[ME 提取实现](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/MEInventoryStackExtractor.java)

### 6.3 实现时的材料处理

建议将材料处理作为独立组件：创造模式直接满足材料条件；生存模式复用全息投影仪的 `IItemSource.fromPlayer`。不修改全局 provider/extractor 顺序，也不通过另一套遍历强制优先消耗 AE。附近箱子扩展留到后续。

批量升级须汇总全部需求、模拟取料，正式执行时核对实际取得的数量。模拟不是材料预留；精确物品提取的模拟路径也不与正式路径完全等价，正式提取还可能受能量和库存变化影响。不能仅凭预览时库存充足就假定整批一定能完成。

`IItemSource` 只负责取料，不提供通用返还接口。旧部件回收和执行失败后的材料退还必须另行设计、验证；不能假定调用同一个接口就能把物品原路放回。目标物品匹配需要考虑 metadata 与适用的 NBT 规则，避免误用别的机器型号或有状态的物品。

## 7. 首个里程碑与验收

**产品里程碑：交互方块自动检测下一等级，并升级它及相连的相同方块。** 建议实施顺序：

1. 建工程并固定依赖，接入服务端升级检测及自动场景命令。
2. 用加热线圈完成第一条全流程：识别 -> 连通遍历 -> 预览 -> 替换 -> 验证。用全部实际线圈等级检验自动关系，包含 HSS-G -> HSS-S 的非连续 metadata。
3. 复用流程接入玻璃、外壳等级表，以及 GT 分级机器/舱室/变压器的系列索引和状态迁移。
4. 线缆按耐压/载流维度生成候选并处理实际连接；特殊系列记录未支持原因。
5. 完整测试副本中执行发行 JAR 验收，并验证保存、重启和区块重载。

场景构建根据自动检测结果生成受支持系列的测试，不要求用户手摆所有等级。至少覆盖：

| 场景 | 检查内容 |
| --- | --- |
| 同型号链、分叉、闭环 | 只升级连通组，各坐标只处理一次 |
| 斜角接触、隔一格、相邻不同型号/等级 | 保持不变，验证边界 |
| 最高等级、普通石头、未知系列、多候选 | 明确说明结果，不误改 |
| 线圈非连续 metadata、跨 Block 的外壳 | 使用实际等级和目标身份 |
| 线缆已断连、不同材料/粗细/绝缘 | 连接和型号判断正确 |
| 跨未加载区块、超数量上限、权限不足 | 拒绝执行不完整或无权限的计划 |
| 材料不足、取消、预览后方块变化 | 不执行旧计划或产生部分升级 |
| 创造模式空材料库存，或库存本来就有材料 | 两者均可升级；背包和其他材料来源物品数量保持不变 |
| 生存模式背包有材料、仅有效 AE 来源有材料、两者共同提供 | 沿用全息投影仪取料；来源及扣除总量正确 |
| 生存模式调换材料与终端槽位或修改来源配置 | 行为与同版本全息投影仪一致，不强制 AE 优先 |
| AE 断连、范围或权限不符、能量不足 | 遵守来源访问条件；复查正式提取数量，失败不丢失或复制物品 |
| 生存模式只有附近箱子有材料 | 早期版本不从箱子提取，按现有来源报告缺料 |
| 有朝向/配置/覆盖板/库存/流体的机器 | 支持的状态保留；不支持的明确拒绝，资源不丢失或复制 |
| 保存并重新进世界 | 等级、状态和连接持久化正确 |

## 8. 核对来源与限制

读取了精确 tag 源码，并用本地 JAR 的 `javap` 核对部分公开签名：

- GT5-Unofficial `5.09.54.183`，提交 `f8453bce28793713d314f6dcfa5ac551d700efd6`。
- StructureLib `1.4.45`，提交 `4fdea655379db43443223aa448255144b76d85ca`。
- 新实例 `instance.cfg`、`mmc-pack.json`、JAR 文件名，以及新 Java 的命令输出与 `release` 文件。
- 2026-10-04 补充 StructureCompat `0.7.5` 的 `mcmod.info`、本地 StructureLib 来源配置，以及 StructureCompat 对应 tag 的 AE 取料源码与本地 JAR 字节码；没有运行游戏验证取料。

主要源码：

- [线圈接口 IHeatingCoil](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/interfaces/IHeatingCoil.java)、[HeatingCoilLevel](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/enums/HeatingCoilLevel.java)、[线圈正反映射 BlockCasings5](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/blocks/BlockCasings5.java)。
- [GlassTier](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/util/GlassTier.java)、[CasingTier](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/util/CasingTier.java)。
- [GregTech 注册表](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/GregTechAPI.java)、[分级机器基类](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTETieredMachineBlock.java)、[机器注册](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/loaders/preload/LoaderMetaTileEntities.java)。
- [MTECable](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTECable.java)、[实际连接接口](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/interfaces/metatileentity/IConnectable.java)。
- [IUpgradableMachine](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/interfaces/tileentity/IUpgradableMachine.java)、[BaseMetaTileEntity](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/BaseMetaTileEntity.java)。
- [GTStructureChannels](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/misc/GTStructureChannels.java)、[StructureLib ChannelDescription](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/ChannelDescription.java)。
- [全息投影仪创造/生存分支](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/alignment/constructable/ConstructableUtility.java)、[IItemSource](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/structure/IItemSource.java)、[InventoryUtility](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/util/InventoryUtility.java)。
- [AE 终端注册](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/CompatAppliedEnergistics.java)、[无线访问](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/WirelessTerminalStackExtractor.java)、[无线合成终端](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/CompatWCT.java)、[ME 物品提取](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/MEInventoryStackExtractor.java)。

这是静态源码可行性核对，不是运行时覆盖率统计。尚未枚举实例启动后的全部注册对象、测定未知/歧义比例、编译 mod、创建测试世界、验证 HotSwap 或执行升级。可以据此设计自动检测框架，不能据此保证整合包内所有方块都能自动且无损地升级。
