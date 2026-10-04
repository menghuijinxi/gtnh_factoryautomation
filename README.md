# GTNH 工厂自动化 Mod

本项目希望简化 Minecraft GT New Horizons（GTNH）中升级导线、机器、玻璃、能源仓，以及搭建和搬迁机器等繁琐操作。

第一阶段开发道具“工厂自动化指令”，先完成**检测交互方块的下一升级等级，并升级该方块及相连的相同方块**；之后完善蓝图采集与编辑、升级扫描、复制、粘贴、剪切、删除和投影预览等功能。后续再演进为“自动无人机遥控”，由无人机执行玩家下达的指令。

蓝图可通过单台机器、多台机器加选或两点范围采集，在 UI 中预览并升降级舱室与方块、添加和删除方块。升级检查支持两点范围和当前世界所有已加载区域，结果由用户选择后再执行。

升级材料规则已确定：创造模式无需持有材料且不扣物品；生存模式沿用目标版本多方块机器全息投影仪的取料逻辑与配置顺序。搜索附近箱子取料保留为后续功能，早期版本不实现。

## 文档

- [工厂自动化指令：功能设计草案](docs/Factory-Automation-Command-Design.md)：依据功能路线与原始草稿整理，包含已提出需求、待确认规则与查漏补缺清单。
- [GTNH 目标实例与开发基线](docs/GTNH-Instance-Baseline.md)：目标整合包、本地实例路径、核心 mod 与启动组件版本。
- [GTNH 附属 Mod 开发调研与实践指南](docs/GTNH-Mod-Development-Guide.md)：环境搭建、API、开发与测试流程及官方来源。
- [升级自动检测与测试流程](docs/Upgrade-Detection-and-Test-Workflow.md)：对应版本的等级接口、自动推导边界、HotSwap 与自动搭建测试场景的方案。

调研日期：2026-09-30，Asia/Hong_Kong。

文档涵盖技术路线选择、Windows 开发环境、官方 starter、Java 与构建工具、依赖固定、物品和机器配方示例、GT 机器与多方块、兼容性测试、发布和常见问题，并附官方来源。

## 默认 Java 环境

开发 JDK、Gradle 运行 JVM 和游戏验证默认使用 **Java 25**。2026-10-02 重新核对的安装目录为 `D:/Game/PrismLauncher/java/java-runtime-epsilon`，`java.exe` 和 `javac.exe` 均为 Microsoft OpenJDK **25.0.1**；游戏入口为该目录下的 `bin/javaw.exe`。

默认版本已记录在 `.java-version` 和 `AGENTS.md`。这不自动切换系统环境，也不代表已将发行 JAR 的目标字节码设为 Java 25；编译工具链与兼容性按实际 mod 工程配置单独确定。

## 目标整合包

已确定为 **GTNH 2.9.0-RC-1（候选发布版）**，本地实例为 `D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26`。实例实际配置使用上述 Java 25；已安装 GregTech 为 **5.09.54.183**，其他相关版本见实例基线文档。

已使用 GTNH 官方 starter 创建 Forge 1.7.10 工程，首版实现**只读升级目标检测**。目前覆盖标准 GT 加热线圈、分级机器外壳、主硼硅玻璃升级链，以及可验证内部系列的 GT 分级机器/舱室/变压器；其他玻璃保留结构等级候选，系列无法确定时明确报告原因。

## 构建与检测

在项目根目录运行：

```powershell
./scripts/build.ps1
```

脚本仅为本次构建设置指定的 Java 25 和开发版本号 `0.1.0-dev`，运行 `test build` 后恢复环境变量。模板保留 `jabel` 模式：编译工具链 Java 17、Java 8 API 和字节码；自动测试使用 Java 25。首次构建需要网络下载 Gradle、编译工具链和依赖。

将 `build/libs` 中的发行 JAR（不带 `-dev` 分类后缀或 `-sources` 分类后缀）安装到 **GTNH 2.9.0-RC-1 独立测试副本** 后，可以使用：

| 命令 | 用途 |
| --- | --- |
| `/factoryupgrade` 或 `/factoryupgrade inspect` | 检测玩家看向的交互距离内方块 |
| `/factoryupgrade inspect x y z` | 检测当前维度指定坐标，不加载缺失区块 |
| `/factoryupgrade held` | 检测手持方块/GT 机器物品 |
| `/factoryupgrade status` | 查看运行时索引覆盖数量 |

返回当前型号、等级、下一实际登记等级的候选物品和诊断原因；多个候选全部保留，聊天最多显示 8 个并提示剩余数量，等级空缺会提示。检测唯一目标并不代表该机器已支持安全替换。当前没有执行升级、相连方块扫描、材料消耗、场景生成或规则热重载命令。

实现边界与验证记录见[首版升级检测说明](docs/Upgrade-Detector-Implementation.md)。游戏内验证、测试存档和后续替换功能仍需完成。
