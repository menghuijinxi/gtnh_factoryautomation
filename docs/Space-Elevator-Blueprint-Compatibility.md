# 太空电梯模块与蓝图仪兼容性调研

日期：2026-10-22。目标版本：GTNH 2.9.0-RC-1、GregTech 5.09.54.183。

状态：已实现第一阶段模块兼容，版本 `0.9.63-elevator-blueprint.1`。包含装配、采矿、泵采三个等级的用户参数与过滤保存，以及已有电梯上的模块重配置、替换、回滚、撤销后的主体重检。整台电梯与隐藏的项目模块仍在后续范围。

## 结论

可以兼容，但太空电梯不能按普通 GT 多方块直接处理。模块的结构捕获路径基本可复用，配置保存、太空电梯连接运行时、线缆和扩展结构需要专门适配。

## 调研时发现的问题与当前处理

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 模块结构 | 可捕获 | 模块的 `main` 片段是 1×5×2，包含控制器和 9 个结构位置。隔离探针捕获装配模块共 10 个位置。 |
| 模块独立成型 | 可通过 | 原生模块 `checkMachine` 只检查自己的结构和对应仓室，不要求已经连接太空电梯。 |
| 电梯连接 | 不能复制运行时状态 | 太空电梯重检时重新收集模块；服务端 tick 再按电机等级调用 `connect` 并分配能量。蓝图只需放回正确方块，不能保存旧的 `parent`、连接标记或电量。 |
| 现代 TecTech 参数 | 已补齐 | 原先只复制旧的 `eParamsInD`、`ePass`、`eVoid`。现在按原生 `IParametrized` 的可见用户参数保存 `parameters`，递归处理泵采复合参数，排除采矿扫描游标。 |
| 采矿过滤 | 已补齐 | 保存 `isWhitelisted`、`whitelist`、`filter`，作为配置恢复，不收取实体过滤物品。 |
| 太空电梯线缆 | 当前会拒绝 | 线缆是独立的 `TileEntitySpaceElevatorCable`，当前蓝图没有该 TileEntity 适配器，整台电梯捕获会在这里失败。线缆的高度和动画属于运行时状态，不能从旧机器直接复制。 |
| 扩展结构 | 当前未保存 | 太空电梯通过 `isExtensionEnabled` 决定是否检查扩展片段；该开关目前也不在蓝图配置白名单内。 |

## 实现与后续范围

1. 已为 `IParametrized` 增加受控的参数适配器，保存装配、采矿、泵采等模块的用户设置；采矿的当前扫描游标、已计算缓存和运行进度不保存。恢复后重新捕获校验，参数或过滤丢失会触发事务回滚。
2. 已为采矿过滤增加配置适配，区分白名单开关、过滤物品和运行时缓存。原生幽灵过滤槽不进入材料账目。
3. 已在放置与一步撤销的统一收尾阶段刷新受影响电梯，失败回滚后也执行。仅遍历已加载的电梯控制器；用原生主体片段的实际位置判定关联，断开旧模块并重新检查主体，让原生 tick 建立连接和供电，不在蓝图恢复 `parent` 或 `isConnected`。主体范围按固定基线的 `main` / `extended` 片段及原生朝向计算。模块结构与电梯结构有重叠，只操作模块原生片段中的位置，不扩展成任意周边区域。
4. 后续整台电梯支持需要为控制器保存并恢复 `isExtensionEnabled`，同时增加线缆的安全结构 TileEntity 适配器；只恢复方块，渲染由原生结构检查重新设置，高度、动画等运行时数据重新初始化。目的位置仍需满足原生的线缆上方露天要求。
5. 后续隐藏管理模块的项目选择需要在目标玩家的 SpaceProjectManager 中重新校验。不要复制正在执行的项目、队伍所有权或项目与升级进度。

旧蓝图仍可读取；原先漏掉的模块设置需要重新捕获才能获得。本阶段不把电梯项目进度带到另一台机器。

## 验证记录

探针源码：`scripts/research/space-elevator-blueprint/ElevatorBlueprintAudit.java`。运行方式：

```powershell
./scripts/build.ps1 -Tasks @('-I', 'scripts/research/space-elevator-blueprint.init.gradle', 'elevatorBlueprintAudit', '--offline')
```

默认只读使用基线实例中的 Galacticraft 3.4.34-GTNH JAR；可用 Gradle 属性 `-PelevatorAuditGalacticraft=<path>` 指定同版文件。

隔离探针使用本项目现有 `BlueprintPlacementTest` 的内存世界和替代材料方块、目标版本的原生 GT 模块类以及 Galacticraft 依赖，未启动游戏实例。原生结构检查保持运行；普通 JVM 不加载 Mixin，因此探针对装配模块手工包裹了同一组结构捕获回调。配置验证使用真实捕获结果与目标原生存档合并，再调用原生加载方法；没有覆盖整套放置事务、客户端界面、实际配方和 tick 供电。结果：

```text
GEOMETRY native assembler capture cells=10 connected=false
RESTORE AuditAssembler parameters={parallels:2,}
RESTORE_FILTER miner whitelist=true configuredSlotEmpty=false
RESTORE TileEntityModuleMinerT1 parameters={distance:2,parallel:2,range:0,step:0,cycle:0b,}
RESTORE TileEntityModulePumpT1 parameters={recipe0:{planetType:1,parallel:4,gasType:1,},batch:2,}
CABLE rejected=factoryautomation.blueprint.reason.tile
PASS: native module geometry, player parameters and miner filters preserved; whole-elevator cable remains unsupported
```

Java 25 下完整 `test build --offline` 已通过：主工程 880 项测试，879 通过、1 跳过；HTTP 110 项，105 通过、5 跳过；代码格式与 Checkstyle 通过。新增四项回归覆盖九种原生模块参数往返、采矿过滤与扫描游标排除、嵌套参数丢失校验、旧蓝图兼容。原有 AE CPU 备料读档测试在按类筛选运行时出现过一次历史上已有的偶发断言，随后完整构建通过，未改动该实现。

完整游戏探针：`scripts/research/elevator-game/ElevatorBlueprintGameProbe.java`，构建 `elevatorGameJar` 后运行 `scripts/research/RunElevatorBlueprintProbe.ps1`，使用独立 `modTest` 副本和新建一次性世界。主体扩展开关、线缆露天要求以及隐藏项目模块的跨队伍行为属于下一阶段验收范围。

2026-10-22 完整 GTNH 游戏验证通过，共 **155 项检查**。记录：
`build/verification/elevator-blueprint-20261022-183300/complete.txt`。验证包括：

- 九种注册原生模块逐个捕获、压缩存档往返、生存扣料、四个方向的旋转放置及原生结构重检。
- 装配、采矿、泵采用户参数恢复；采矿过滤模式和槽位恢复，幽灵过滤物品不收取材料。
- 新复制的独立模块不会继承源电量或连接状态。
- 在原生太空电梯上重配置已连接模块，旧对象立即断开，主体列表指向新模块；后续原生 tick 恢复连接和供电。
- 已供电但未加工模块的一步撤销；Forge 放置事件拒绝后的失败回滚，两者都恢复配置与主体引用。
- 将模块替换成外壳后断开旧引用，再向空槽加入模块后重新发现。
- 主体停机时重配置不强制连接，重新开机后正常供电；电机等级不足时不连接、不供电，撤销后恢复原等级模块。

完整游戏验证没有运行具体生产配方或操作模块 GUI。首次两次探针分别修正了测试区块加载和旋转后控制器坐标的测试脚本问题；第三次全流程通过。测试脚本退出后恢复测试实例原有 mod 与 TST 配置，日常游玩实例和存档未改动。

发行产物：`build/libs/factoryautomation-0.9.63-elevator-blueprint.1.jar`。验证快照与该产物的 SHA256 一致：
`73CE0A6423B80EE9F243D77879FF645ECA90B24F1E985D9BF443D390501E86B6`。

## 原生源码依据

- [TileEntityModuleBase](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gtnhintergalactic/tile/multi/elevatormodules/TileEntityModuleBase.java)：模块结构、独立结构检查和连接状态。
- [TileEntityModuleMiner](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gtnhintergalactic/tile/multi/elevatormodules/TileEntityModuleMiner.java)：现代参数和矿石过滤保存字段。
- [TileEntityModulePump](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gtnhintergalactic/tile/multi/elevatormodules/TileEntityModulePump.java)：批量、星球和气体参数。
- [TileEntitySpaceElevator](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gtnhintergalactic/tile/multi/elevator/TileEntitySpaceElevator.java)：模块收集、扩展片段、线缆和重新连接逻辑。
- [TileEntitySpaceElevatorCable](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gtnhintergalactic/tile/TileEntitySpaceElevatorCable.java)：线缆的运行时动画实体。
