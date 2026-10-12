# 部件装配线外壳升降级

版本：`0.8.10-dev`。目标固定为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183。

## 原因与修复

部件装配线外壳使用独立的 StructureLib 通道 `GTStructureChannels.COMPONENT_ASSEMBLYLINE_CASING`，此前升级索引未读取该通道。这些外壳也不属于标准 `CasingTier` 外壳，因此不会被原有外壳接口检测到。

现在由 `StructureChannelUpgradeAdapter` 读取全息投影仪共用的通道指示物品登记，限定 `goodgenerator.loader.Loaders.componentAssemblylineCasing` 方块，建立独立的双向等级链。目标版本登记了 LV 至 MAX 共 14 档：metadata 为 0..13，登记通道值为 1..14。等级关系来自登记表，显示名称使用对应的 GT 电压名称；不根据中文名称或 metadata 加一推测升级关系。

## 使用规则

使用已有“工厂自动化指令”即可。连锁范围、穿透检测、影响数量、图标、确认界面与旧方块回收沿用现有流程。生存模式按方向从近到远寻找能够供给整组数量的等级，可跳过缺料等级跨级替换，材料来源沿用全息投影仪的 `IItemSource.fromPlayer` 配置。不同等级的库存不合并计算。创造模式无需材料，使用最近的登记等级。LV 无法继续降级，MAX 无法继续升级。

## 验证

新增回归测试覆盖 14 档完整双向链、LV/MAX 边界、无效变体，以及提供全部升降级候选的行为。现有库存选择测试继续覆盖跨级选择、整组数量不足、不同等级不可合并和创造模式免材料。游戏内预览与替换效果待实测。

Java 25 执行 `scripts/build.ps1 -Tasks @('spotlessApply', 'test', 'build', '--offline')` 成功，448 项测试零失败、零错误，Spotless 与 Checkstyle 通过。发行 JAR 为 `build/libs/factoryautomation-0.8.10-dev.jar`，保持 Java 8 字节码；本次尚未安装到游戏实例。

## 对应版本源码

- [Loaders：外壳定义与 14 档指示物品登记](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/loader/Loaders.java)
- [MTEComponentAssemblyLine：结构中使用的外壳等级通道](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/blocks/tileEntity/MTEComponentAssemblyLine.java)
