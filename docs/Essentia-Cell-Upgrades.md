# 源质扩散单元升降级

版本：`0.7.13-dev`。目标保持 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183。

## 检测来源

GoodGenerator 大型源质冶炼厂使用新手、学徒、大师、宗师四级源质扩散单元。原检测依赖的 `CasingTier` 不包含它们；`GTStructureChannels.LES_ESSENTIA_CELL` 虽有投影通道，但对应版本未登记指示物，无法仅从 `ChannelDescription` 读取目标。

新增适配读取原模组 `ItemRefer.Essentia_Cell_T1`～`T4` 的真实物品，按照其明确等级顺序建立独立系列。这个顺序与 `MTELargeEssentiaSmeltery` 的结构列表和 `pTier` 0～3 一致，显示为 T1～T4。metadata 由原物品提供，不以显示名、相邻 ID 或 metadata 加一猜测目标；未登记的第五级不生成目标。

只接受 `Loaders.essentiaCell` 的精确、无 NBT、无 TileEntity 放置物品；缺少 Thaumcraft 或实际物品未注册时跳过。适配仍在进入世界后的检测器初始化阶段运行，不在主菜单初始化 GoodGenerator 物品和结构控制器。

## 取料与执行

支持升级、降级、相连同型号方块、连锁半径、目标物品图标与材料数量预览。生存模式沿操作方向寻找足够支付整个连锁组的最近等级，可跨越缺料等级；不同等级数量不能合计支付同一组。创造模式使用相邻等级，无需持有或扣除材料。

继续复用投影仪的 `IItemSource.fromPlayer` 来源配置和现有替换事务，成功回收原部件，失败回滚。扩散单元本身不存储源质或机器运行数据；只替换这些结构方块，不改写控制器。大型源质冶炼厂仍要求结构中的扩散单元等级一致，连锁范围未包含的其他单元需一并升级后才能重新成型。

## 验证范围

回归覆盖四级双向链与边界、原物品顺序而非 metadata 算术、缺失登记、创造免材料、整组跨级选料与实际扣料、不同等级不足数量不能合计，以及错误 Block、NBT、通配 metadata、失真放置和 TileEntity 排除。完整游戏内交互及大型源质冶炼厂重新成型仍需在独立测试实例验收。

Java 25 执行 `scripts/build.ps1 -Tasks spotlessApply,test,build,--offline` 成功，352 项测试全部通过，其中新增 8 项源质扩散单元回归；格式与 Checkstyle 检查通过，发行 JAR 内 172 个本项目类保持 Java 8 字节码。

已替换独立测试实例 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.13-dev.jar`，与构建产物 SHA256 一致：`78AB97FB9A5D5D6C004FD8A13D017A62D77D845CC4FC6289B847161CD82A0E62`。旧版移入 `.minecraft/factoryautomation-mod-backups/essentia-cells-20261011-124740/` 并核对哈希；mods 中只保留一个本 mod JAR。本次未启动游戏。

## 对应版本源码

- [原物品等级登记](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/util/ItemRefer.java)
- [扩散单元方块定义与注册](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/loader/Loaders.java)
- [大型源质冶炼厂结构及等级一致性检查](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/blocks/tileEntity/MTELargeEssentiaSmeltery.java)
