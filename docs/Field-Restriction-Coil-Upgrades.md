# 力场约束线圈升降级

版本：`0.9.75-field-coils.1`。目标为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183。

## 检测与等级

GoodGenerator 的力场约束线圈是 `FRF_Coil_1`～`FRF_Coil_4` 四种独立方块，各使用 metadata 0。原升级检测器没有将它们登记为同一系列，因此无法识别升级和降级。

新增适配直接读取 `MTEFuelRefineFactoryLegacy.getAllFieldCoilTiers()` 的真实方块与 metadata，并通过 `fieldCoilTierConverter()` 取得原机器认可的等级。四种方块共用一个独立系列，建立 T1 ⇄ T2 ⇄ T3 ⇄ T4 双向链。关系不依赖显示名、连续注册 ID、metadata 算术或返回列表的顺序。

只接纳已注册且可通过 `ItemBlock` 精确放置、无 TileEntity 的变体。未登记的 metadata、未知等级、不保留 metadata 的放置物品和有状态方块均不会成为目标。最低级降级、最高级升级分别报告等级边界。

## 执行与材料

复用现有指令工具、连锁范围、图标与数量预览、材料来源和替换事务。连锁按相同方块与型号扫描，生存模式按一个目标成品替换一个原部件，并回收原部件；创造模式无需材料，不消耗或生成库存部件。

生存模式沿操作方向选择足够支付整个连锁组的最近等级，允许跨越缺料等级；不同等级的不足数量不能合并支付一组。材料仍由全息投影仪共用的 `IItemSource.fromPlayer` 路径提供，保留已有来源配置。权限或放置事件拒绝时沿用现有回滚与精确退款。

只替换线圈结构方块。使用这些线圈的机器仍按自己的结构与等级规则重新检查，连锁范围以外的线圈需由玩家选择是否一起更换。

## 验证

新增回归检查四种独立方块的双向关系和边界、原生等级与 metadata 来源、列表顺序打乱、缺失等级，以及未知或不可安全放置的变体排除。

2026-10-29 使用 Java 25 执行 `scripts/build.ps1 -Tasks @('--offline','spotlessApply','test','build')` 成功。897 项主测试中 896 项通过、1 项跳过、0 失败；其中新增 3 项线圈适配回归。格式与 Checkstyle 检查通过，发行类保持 Java 8 字节码目标。

游戏验证使用独立 `modTest` 实例与新建超平坦世界 `FieldCoilProbe-1793258557172`，执行真实 `UpgradeService.preview/confirm`、世界方块替换、玩家库存取料和 Forge 放置事件。68 项检查全部通过，结果保存在 `build/verification/field-coil-20261029-152005/complete.txt`，同目录保存测试 JAR、源码快照和日志。

| 场景 | 结果 |
| --- | --- |
| 四级原生登记、上下边界、未登记 metadata | 正确识别 T1～T4，只接纳原生 metadata 0 |
| 创造模式相邻级升级与降级 | 六种方向逐一替换 3 块连通线圈，无材料也能执行，库存无扣除或回收 |
| 连锁范围 | 只替换 3 块相连同型号线圈，斜角、分离线圈与其他方块保持不变 |
| 生存普通升级 | 消耗 3 个 T2，回收 3 个 T1 |
| 生存跨级升级、降级 | T2 可用 3 个 T4 升级；T4 可用 3 个 T1 降级，不误扣不足一组的 2 个 T2 |
| 不同等级材料均不足 | 2 个 T2 与 1 个 T3 不能合付 3 块升级，世界与库存保持原状 |
| 放置事件取消 | 整组恢复 T1，精确退回 3 个 T2，无额外原线圈回收 |

探针单独编译，不打入发行 JAR。复现命令：先执行 `scripts/build.ps1 -Tasks @('--offline','-I','scripts/research/field-coil-game.init.gradle','fieldCoilGameJar','--no-configuration-cache')`，再执行 `scripts/research/RunFieldCoilGameProbe.ps1`。

测试结束已恢复测试实例原有 mod 和配置；临时关闭的 TST 巨型工作台配置已按原始字节恢复。本轮未操作日常游玩实例，未额外测试完整精炼厂重新成型、AE 远程取料或保存后重新载入。

发行 JAR：`build/libs/factoryautomation-0.9.75-field-coils.1.jar`。SHA256：`6F7E8ED607EC6D71325A8EC9DBFE3F697C64726AD454F317C440F3E19DF9F66C`。

## 对应版本源码

- [机器提供的线圈列表、等级转换与结构检查](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/blocks/tileEntity/MTEFuelRefineFactoryLegacy.java)
- [四种线圈方块定义与注册](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/loader/Loaders.java)
