# 蓝图仪六向放置修复

版本：`0.9.76-blueprint-vertical.1`。基线：GTNH 2.9.0-RC-1、GT 5.09.54.183、StructureLib 1.4.45。

## 问题与修复

原有控制器吸附只尝试绕世界竖直轴的四次旋转，无法把水平蓝图转到朝上或朝下的控制器。
位置仍吸附到控制器，但结构沿旧方向展开，可能出现错误坐标或世界边界、权限提示。

现在按源蓝图控制器和目标控制器的原生 `ExtendedFacing` 计算空间变换，包含六向朝向、局部旋转与翻转。
结构坐标、三轴包围盒、控制器自身配置、仓口朝向、面板及 AE 部件面向共用该变换。
固定投影、关闭朝向跟随和确认界面保存完整变换；部分材料施工保留原面板时使用真正的逆变换恢复面板所在面。

保留旧的水平旋转编号和蓝图存储格式；已有蓝图可继续读取。
开启朝向跟随及控制器吸附，将目标同型号控制器转到需要的朝向，然后对准它使用蓝图即可。

## 自动测试

Java 25 执行完整构建及格式、Checkstyle 检查通过；902 项主测试中 901 项通过、1 项跳过、0 失败。

- 对 StructureLib 全部 96 种源朝向与 96 种目标朝向逐一比较原生坐标，覆盖 48 种不同空间变换。
- 检查控制器两个朝向字段、局部旋转和翻转，手动水平旋转组合及逆变换。
- 检查非立方体、负坐标、奇偶边长下的三轴边界和控制器锚点。
- 用实际投影操作覆盖六向控制器吸附、固定投影、关闭跟随与手动旋转。
- 覆盖全部空间变换下新面板扣料和缺料时保留旧面板的配置与朝向。

完整构建命令：

```powershell
scripts/build.ps1 -Tasks @('--offline','-I','scripts/research/blueprint-vertical-game.init.gradle','spotlessApply','test','build','blueprintVerticalGameJar','--no-configuration-cache')
```

## 游戏验证

使用独立 `modTest` 实例、新建超平坦世界和发行 JAR，测试同款原生硅岩燃料精炼厂。
验证真实机器捕获、玩家视线吸附、确认界面、生存取料、结构放置及 GT 原生重新成型。
2026-10-29 在世界 `BlueprintVerticalProbe-1793273117996` 中完成 230 项检查，全部通过。
原生登记机器 ID 为 `15536`；从完整、已成型精炼厂捕获蓝图，再对准同型号目标控制器施工。

| 场景 | 结果 |
| --- | --- |
| 六个朝向，各测试正常及顺时针旋转 | 12 种组合全部放置完成，并通过精炼厂原生结构检查 |
| 朝上与朝下的坐标 | 原生 StructureLib 计算与投影坐标逐方块一致，旧的水平变换不能匹配该结构 |
| 控制器吸附与确认 | 锚点精确落在目标控制器；固定和确认界面保留完整空间变换 |
| 实际部件朝向 | 每种组合逐一检查维护仓、物品输入总线、流体输入仓、流体输出仓、能源仓及动力仓 |
| 朝上放置的生存取料 | 背包支付整台结构需要的材料，逐种核对恰好扣除所需数量 |
| 竖直蓝图重新捕获 | 已成型朝上精炼厂捕获、序列化后转回水平放置，原生结构再次成型 |
| 原机器 | 复制完成后仍通过原生结构检查 |

结果保存在 `build/verification/blueprint-vertical-20261029-192358/complete.txt`，同目录保存源码快照、
完整主测试 XML、测试 JAR、哈希和游戏日志。验证的投影坐标来自实际玩家视线，未替换吸附逻辑；
本轮未做屏幕截图对比或存档重启后的再次施工。

探针独立于发行 JAR。执行上述构建后运行 `scripts/research/RunBlueprintVerticalGameProbe.ps1`。
脚本保存本次测试 JAR 和哈希，测试结束恢复测试实例原有 mod 及临时配置。

测试实例原有 `0.9.50-factory-terminal.1` 已恢复，原 mod 和 TST 配置均核对哈希一致；日常游玩实例未改动。
游戏启动时临时关闭 TST 巨型工作台以绕过其已有空配方启动异常，结束后按原始字节恢复。

发行产物：`build/libs/factoryautomation-0.9.76-blueprint-vertical.1.jar`，客户端与服务端同时替换主 mod 并重启。
SHA256：`D1728D7903BC1E96427B772346C1B7E807DDFEFD593C3D825681F3F4FA9E3ECC`。
发行类保持 Java 8 字节码，探针未打入发行 JAR。

## 对应版本源码

- [精炼厂结构与原生检查](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/multi/MTENaquadahFuelRefinery.java)
- [控制器朝向的保存、恢复及结构坐标](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTEEnhancedMultiBlockBase.java)
- [StructureLib 原生空间坐标系](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/alignment/enumerable/ExtendedFacing.java)
