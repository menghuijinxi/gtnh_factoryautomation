# 首版升级目标检测

实现日期：2026-10-04。目标固定为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183。

本文记录 `0.1.0-dev` 只读检测版本（提交 `498c7b4`）。当前版本为 `0.5.8-dev`，道具与升级执行见[道具升级实现与测试](Upgrade-Execution-Implementation.md)。当前道具支持[按现有材料跨级选料](Stock-Aware-Upgrade-Selection.md)，只读命令仍显示相邻登记等级。下文的主玻璃限制是首版历史规则；新的完整登记玻璃与库存替代行为见[玻璃等级替代与自动选料](Glass-Alternatives-and-Material-Selection.md)。CropsNH 工业农场分级组件已通过各自结构变体和等级接口接入，见[CropsNH 适配说明](CropsNH-Tiered-Components.md)。普通及多安培无线能源仓已开放状态迁移，见[无线能源仓适配](Wireless-Energy-Hatch-Upgrades.md)。结构管道、物品管道和超导电磁线圈读取投影仪登记通道与电压接口，见[结构方块适配](Structural-Pipes-and-Solenoid-Upgrades.md)。有线、无线与激光输入仓支持按电压或额定安数生成关系，具体规则见[能源仓维度与激光靶仓适配](Energy-Hatch-Axes-and-Laser-Targets.md)。

## 当前入口

`/factoryupgrade`（或 `inspect`）检查看向的方块；`inspect x y z` 检查当前维度坐标；`held` 检查手持物品；`status` 显示索引统计。只读命令无需 OP，普通玩家可以使用；控制台使用坐标入口时读取其命令世界。

索引在 `FMLServerStartingEvent` 构建，晚于各 mod 的注册和 postInit；每次服务器会话重新建立，世界查询不重复扫描整个注册表。世界身份使用 Block 注册名 + metadata；GT 机器使用 MetaTileEntity ID，绝不将基础机器 Block 的世界 metadata 当作型号 ID。

状态包括：唯一目标、多个目标、该系列没有更高登记等级、未知系列、不支持的对象、区块未加载/位置无效。“唯一目标”只是检测结果；机器配置、库存和网络状态迁移尚未验证，不允许据此执行替换。

## 自动生成升级关系

| 适配器 | 数据来源与规则 | 边界 |
| --- | --- | --- |
| GT 标准线圈 | `IHeatingCoil` 温度 + `HeatingCoilLevel` + `BlockCasings5.getMetaFromCoilHeat`；反向映射必须往返一致 | 自动枚举全部真实线圈等级；None/ULV 的默认 meta 0 不会误收录；其他线圈只报告未知系列 |
| 分级机器外壳 | `CasingTier.getCasingList/getCasingBlockTier` | 自动跨 Block 连接登记的等级；外壳等级与电压索引相差 1，仅展示时转换 |
| 主硼硅玻璃 | 目标版本 `GlassTier.getGlassList` 前 `getMaxTierIndex()` 项是 API 明确声明的主玻璃链 | 不手写每块玻璃的 meta；最高玻璃在列表末尾重复时去重 |
| 其他登记玻璃 | 全部 GlassTier 条目按结构等级查询下一实际等级 | 保留所有候选但返回未知系列；结构等级相同不足以证明用途、颜色或保护特性相同 |
| GT 分级机器 | 扫描 `GregTechAPI.METATILEENTITIES`；`MTETieredMachineBlock.mTier` 与内部名称 `.tier.NN` 必须一致；保留精确 Java 类、名称其他型号字段和基本机器配方表 | 不按显示名或 ID 连续性推断；不同槽位/安培等名称后缀保持分组；没有可靠名称规范的型号明确返回未知系列 |

每个系列用排序索引查找下一**实际登记**的更高等级，而不是将 metadata、ID 或等级直接加一后尝试放置。存在等级空缺时返回实际候选并提示跨级。多个目标不自动选最低 ID；候选按稳定身份排序只是用于显示。

例如 HSS-G 线圈 meta 4 的下一档是 HSS-S meta 9，而不是 Naquadah meta 5。许多基础机器共用 `MTEBasicMachineWithRecipe`，仍会用内部系列名区分组装机和拆包机；只按 Java 类或配方表不能合并这些机器。

标准机器的内部名称若中途变更前缀、或下一档采用不同实现类，首版会中断该自动系列，报告“没有更高登记等级”，并不声称它是整个 GTNH 的最高等级。这类系列后续增加专门适配；不放宽规则猜测转换。特殊控制器、导线/线缆的电压与电流升级尚未适配。

核心排序、结果和系列识别类不依赖 MC，可以直接单元测试。GT 适配器只读已注册原型并复制目标 ItemStack，不调用注册构造函数，也不修改原型。

当前 0.4.5 对 GT / NH Utilities 1.7.0 多安培无线能源仓增加专用规则：从实际原型读取等级和额定安培，自动衔接同安培的电压链，包括跨实现类的 UMV → UXV → MAX；不依赖 `.tier.NN` 名称格式或固定 ID。仅限已核对的具体实现，多个同级目标和等级空缺仍保留，详见[无线能源仓适配](Wireless-Energy-Hatch-Upgrades.md)。

## 构建与环境

构建基础来自 GTNH 官方 [starter](https://github.com/GTNewHorizons/ExampleMod1.7.10/releases/tag/master-packages)，固定 settings convention 2.0.33、共享格式配置 0.2.2、Gradle 9.7.1。项目关闭自动更新构建脚本，整合包目标不随 starter 的更新切换。

`scripts/build.ps1` 使用已确认的 Java 25，默认构建版本 `0.1.0-dev`；可以通过 `-Tasks` 选择 `spotlessApply` 等任务，通过 `-ModVersion` 设置其他开发版本。所有环境变量仅限该调用并在结束后恢复。

保留官方模板的 `jabel`：编译器 Java 17、Java 8 API/字节码目标，不覆盖 `forceToolchainVersion`。Gradle 的工具链下载可能额外准备 JDK 8/17，用于 Minecraft 反编译与编译；这不会切换项目的 Gradle JVM 或日常游戏运行时。自动测试和要求 Java 21 以上的 JST 源码转换工具显式使用已选 Java 25。

编译依赖使用精确版本的开发 API，关闭它们的整包传递依赖；因此 `runClient` 并不提供完整 GTNH 开发实例。完整游戏验证使用 Prism 测试副本内现有依赖。首次尝试完整上游传递依赖时 `GTNHExtLib:1.0.4` 被 Windows 防护隔离；没有修改系统防护设置或日常实例。

本机还遇到旧 Mojang LWJGL 2 文件的 Java TLS 下载失败。`repositories.gradle` 仅在忽略目录 `.gradle/minecraft-libraries` 有 `.complete` 标记时启用本地缓存，并且只覆盖该旧 LWJGL 版本；缓存文件来自相同官方地址，无内容修改。其他机器默认仍用模板仓库。

## 验证与后续

14 项核心单元测试覆盖：非递增线圈 meta、非连续 MTE ID、跨 Block 外壳、同级不算升级、多目标保留、等级空缺、最高登记等级、未知身份、重复/冲突注册、候选不可修改，以及机器名称、类型、配方和型号后缀的隔离。

已在 Java 25 上直接编译并运行核心测试，14 项通过；随后完整 Gradle `spotlessApply test build` 成功，14 项 JUnit 测试、Spotless 和 Checkstyle 检查通过，发行 JAR 已完成重混淆。

产物为 `build/libs/factoryautomation-0.1.0-dev.jar`；`factoryautomation-0.1.0-dev-dev.jar` 是开发分类制品，`-sources.jar` 是源码，勿放入游戏。通过 `javap` 确认发行类 major version 52（Java 8），并确认世界 API 调用已转换为 SRG 方法名。构建成功不等于整包游戏内兼容性已验收。

用户已反馈游戏内能正确检测下一级方块；具体测试系列和场景未逐项记录，不能据此视为全部兼容性已验收。我们尚未自行启动游戏、生成测试存档或安装到日常实例。后续继续核对 HSS-G → HSS-S、标准玻璃链、外壳跨 Block 边界、同类不同基础机器、能源仓与变压器，以及专用服务端、无效/未加载坐标和最高登记等级；再实现相连相同方块扫描、预览和按全息投影仪规则取料的升级执行。
