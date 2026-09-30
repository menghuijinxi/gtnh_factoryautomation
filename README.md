# GTNH 工厂自动化 Mod

本项目希望简化 Minecraft GT New Horizons（GTNH）中升级导线、机器、玻璃、能源仓，以及搭建和搬迁机器等繁琐操作。

第一阶段开发道具“工厂自动化指令”，先完善蓝图采集与编辑、升级扫描、复制、粘贴、剪切、删除和投影预览等功能；后续再演进为“自动无人机遥控”，由无人机执行玩家下达的指令。

蓝图可通过单台机器、多台机器加选或两点范围采集，在 UI 中预览并升降级舱室与方块、添加和删除方块。升级检查支持两点范围和当前世界所有已加载区域，结果由用户选择后再执行。

## 文档

- [工厂自动化指令：功能设计草案](docs/Factory-Automation-Command-Design.md)：依据功能路线与原始草稿整理，包含已提出需求、待确认规则与查漏补缺清单。
- [GTNH 目标实例与开发基线](docs/GTNH-Instance-Baseline.md)：目标整合包、本地实例路径、核心 mod 与启动组件版本。
- [GTNH 附属 Mod 开发调研与实践指南](docs/GTNH-Mod-Development-Guide.md)：环境搭建、API、开发与测试流程及官方来源。

调研日期：2026-09-30，Asia/Hong_Kong。

文档涵盖技术路线选择、Windows 开发环境、官方 starter、Java 与构建工具、依赖固定、物品和机器配方示例、GT 机器与多方块、兼容性测试、发布和常见问题，并附官方来源。

## 默认 Java 环境

开发 JDK、Gradle 运行 JVM 和游戏验证默认使用 **Java 25**。本机已确认的安装目录为 `D:/Game/MC/java/java-runtime-epsilon`，`java.exe` 和 `javac.exe` 均为 Microsoft OpenJDK **25.0.1**。

默认版本已记录在 `.java-version` 和 `AGENTS.md`。这不自动切换系统环境，也不代表已将发行 JAR 的目标字节码设为 Java 25；编译工具链与兼容性按实际 mod 工程配置单独确定。

## 目标整合包

已确定为 **GTNH 2.9.0-RC-1（候选发布版）**，本地实例为 `D:/Game/MC/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26`。实例实际配置使用上述 Java 25；已安装 GregTech 为 **5.09.54.183**，其他相关版本见实例基线文档。

当前仅完成技术调研、功能草案和实例基线整理，尚未创建 mod 工程或实现功能，也未执行示例的编译或游戏内测试。已记录版本不等于已通过兼容性验收；日常游玩实例和存档保持只读。
