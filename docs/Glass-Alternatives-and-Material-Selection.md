# 玻璃等级替代与自动选料

版本：`0.4.0-dev`。核对日期：2026-10-06。目标仍为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183 / StructureLib 1.4.45。

本文保留同级替代初次实现的记录。当前 `0.5.6-dev` 支持按现有材料跨级选料，HUD 会同步服务端实际目标；下文中的仅相邻等级、跨级拒绝和仅本地示例描述已被[按库存选择目标](Stock-Aware-Upgrade-Selection.md)更新。

## 原因与投影仪规则

此前检测器读取全部 `GlassTier` 条目，但仅开放主硼硅玻璃升级链；其他条目被 `requireFamilyChoice` 标记为未知系列。生存取料也只匹配主链的唯一目标，因此不能使用现有同级替代品。

GT 的 [`chainAllGlasses`](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/util/GTStructureUtility.java) 将 `GlassTier.getGlassBlockTier` 和完整 `getGlassList` 交给 StructureLib 的 [`ofBlocksTiered`](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/structure/StructureUtility.java)。结构检查允许同等级不同玻璃，整组玻璃保持同一等级。投影和生存建造取用频道指定的具体 Block/meta，并不自动搜索库存中的同级替代品。本次复用该等级规则和 `IItemSource.fromPlayer`，补充自动选料。

目标版本 [`GlassTier`](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/util/GlassTier.java) 已登记的例子：

| 结构等级 | 主玻璃及部分替代品 |
| --- | --- |
| HV / 3 | 基础硼硅、原版玻璃、Ender IO 熔融石英、神秘时代防护玻璃 |
| EV / 4 | 钛硼硅、GT 强化及发光玻璃、AE 石英玻璃、魔法玻璃、GT 彩色玻璃 |
| IV / 5 | 钨钢硼硅、钍钇玻璃、精灵玻璃、彩虹桥方块 |

代码没有手工枚举这些方块。未安装、未登记的变体不会被推测为替代品。

## 本次行为

所有登记玻璃按 `glass:grade` 分组。升降级选择相邻实际登记等级；空缺仍拒绝跨级。`EQUIVALENT` 状态表示目标等级确定且允许同级替代；机器等其他系列的多目标仍为 `AMBIGUOUS` 并拒绝执行。

生存预览将所有安全目标组成精确 Item/meta/NBT 谓词，向 `IItemSource.fromPlayer` 一次模拟所需总数。来源顺序沿用 StructureLib/StructureCompat 与玩家配置，不强制 AE 或背包优先，不搜索附近箱子。没有钨钢玻璃而有精灵玻璃时选择精灵玻璃；同级多种材料可以合计满足整组需求。模拟返回的材料按固定候选顺序分配到坐标，使重扫结果稳定。

每个坐标保存具体目标。确认时重新模拟并比较整个选料计划；任何次要材料类型或数量改变也要求重扫。实际提取前检查全部材料，再逐件记录支付。实际放置使用对应支付类型，不能消耗精灵玻璃却生成钨钢玻璃。失败退还原物品；某个位置回滚失败时仅保留该位置的支付类型。

创造模式绕过材料来源，使用主玻璃代表，无需部件、不扣物品、不返还旧块。相连组仍按六面相连的相同 Block/meta 扫描，不自动把同级不同玻璃并入范围。

确认页面显示目标、合计可用数量及材料种数，悬停目标图标查看材料清单。只读槽同步单位图标，单独数量属性同步真实数量，避免原版物品包 byte 字段截断；最多展示 32 种材料，超过时显示省略提示。HUD 只能读取本地已同步背包，因此玻璃图标标为“目标示例”，远程 AE 材料的实际选择以确认页为准。

## 适用边界

提供 GT 通用结构玻璃等级替代；尚不读取所处控制器的完整结构定义。专用硼硅规则、指定唯一方块或特殊防护要求不能仅由等级相同推断兼容。替换也不承诺保留颜色、照明、抗爆或防护特性，确认页会提示核对机器要求。

带 TileEntity 的目标不参与自动选料，原位置含 TileEntity 时仍拒绝替换；NBT 不同的材料不作为普通玻璃消耗。

## 验证

新增测试覆盖特殊玻璃双向候选、同级变体不增加升级步数、机器歧义隔离、未知条目和空缺；以及替代品库存、混合材料、来源顺序、缺料、创造免来源、meta/NBT 隔离、库存变动、取料异常、精确退款和回滚失败保留对应材料。

完整 `spotlessApply test build --offline` 通过，66 项测试无失败，发行字节码 major version 52。已将 `factoryautomation-0.4.0-dev.jar` 安装到独立 `modTest`，新 JAR 哈希与构建一致；旧 `0.3.4-dev` 备份在测试实例的 `factoryautomation-mod-backups/glass-alternatives-20261006-203003`。完整游戏验证交由用户进行。建议先测生存模式“EV 玻璃升到 IV，库存只放精灵玻璃”，再测混合 IV 材料、精灵玻璃降级及缺料拒绝。本次不自动操作游戏存档。
