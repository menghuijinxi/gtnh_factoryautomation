# 电子单元机械方块升降级

版本：`0.7.11-dev`。目标保持 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183。

精密组装机使用的电子单元机械方块已接入“工厂自动化指令”：普通电子单元（`impreciseUnitCasing`）→ 精密电子单元 Mk-I → Mk-II → Mk-III → Mk-IV。支持升级、降级、相连同型号方块、连锁半径、目标图标与材料数量预览。

## 检测依据

该系列由 GoodGenerator 提供，位于固定版本 GregTech JAR 内。原检测器读取的 `CasingTier` 不包含这组部件；投影仪的 `GTStructureChannels.PRASS_UNIT_CASING`（`unit_casing`）才是其登记来源。普通电子单元与精密型号是两个不同的 Block，必须放进同一个经过核对的系列，才能跨越普通与 Mk-I 的边界。

适配器读取 `ChannelDescription.getAll()` 中已有的投影登记，以通道值确定等级，保留登记的实际方块与 metadata。只接受这两个部件的准确、无 NBT、无 TileEntity 的放置物品。等级显示为 T0～T4；目标名称与图标使用原物品。

固定版本的 `Loaders` 额外登记了 `preciseUnitCasing:4` 指示物，但实际方块只提供 meta 0～3，`MTEPreciseAssembler.getStructureDefinition()` 的结构列表也仅包含普通电子单元和 Mk-I～Mk-IV。因此过滤这个不存在的 Mk-V，最高边界停在 Mk-IV。这个范围来自对应版本的原方块与机器结构定义；更新 GregTech 基线时需重新核对。

## 取料和替换

使用现有统一选料与替换事务。生存模式沿方向寻找能支付整个连锁组的最近等级，可以跳过未持有或数量不足的中间等级，例如只有 Mk-IV 时可从普通电子单元直接升级至 Mk-IV。不同等级的数量不能合并充足；需要 72 个 Mk-I、只有 50 个时显示缺料。创造模式选择相邻登记等级，无需持有材料也不访问取料来源。

生存模式继续沿用投影仪的 `IItemSource.fromPlayer` 及 StructureCompat 来源配置，每次替换消耗目标部件并回收旧部件。扫描仍只纳入相同方块与相同 metadata，不将混合等级误当成同一组。是否满足精密组装机其他结构与供电要求，仍由原机器检查。

## 验证

新增回归覆盖两个 Block 之间的完整双向等级链、最高与最低边界、无效 Mk-V 排除、创造免材料、跨级库存选料、生存跨 Block 降级、不同等级不能合计数量，以及缺失登记不生成目标。完整游戏内的结构成型和实际交互由独立测试实例验收。

Java 25 执行 `scripts/build.ps1 -Tasks spotlessApply,test,build` 成功，334 项测试全部通过，其中新增 7 项系列适配回归；格式与 Checkstyle 检查通过，发行类仍为 Java 8 字节码。

已替换独立测试实例 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.11-dev.jar`，与构建产物 SHA256 一致：`0D4F45D86803D3ADDAF8B014D8361E008CAECA1A0806A05072F120C80A188F1B`。旧版移入 `.minecraft/factoryautomation-mod-backups/precise-assembler-casings-20261011-122802/` 并验证哈希；mods 中只保留一个本 mod JAR。本次未启动游戏。

## 对应版本源码

- [Loaders：部件定义与投影通道登记](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/loader/Loaders.java)
- [MTEPreciseAssembler：结构部件列表与等级检查](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/blocks/tileEntity/MTEPreciseAssembler.java)
- [GGItemBlocks：原物品的放置 metadata](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/items/GGItemBlocks.java)
