# GTNH Mod 开发调研

本目录保存针对 Minecraft GT New Horizons（GTNH）整合包的中文开发资料。

主文档：[GTNH 附属 Mod 开发调研与实践指南](docs/GTNH-Mod-Development-Guide.md)

调研日期：2026-09-30，Asia/Hong_Kong。

文档涵盖技术路线选择、Windows 开发环境、官方 starter、Java 与构建工具、依赖固定、物品和机器配方示例、GT 机器与多方块、兼容性测试、发布和常见问题，并附官方来源。

## 默认 Java 环境

开发 JDK、Gradle 运行 JVM 和游戏验证默认使用 **Java 25**。本机已确认的安装目录为 `D:/Game/MC/java/java-runtime-epsilon`，`java.exe` 和 `javac.exe` 均为 Microsoft OpenJDK **25.0.1**。

默认版本已记录在 `.java-version` 和 `AGENTS.md`。这不自动切换系统环境，也不代表已将发行 JAR 的目标字节码设为 Java 25；编译工具链与兼容性按实际 mod 工程配置单独确定。

当前仅完成资料调研与文档整理，尚未创建 mod 工程，也未执行示例的编译或游戏内测试。你的 GTNH 实例版本尚未提供，文档中的研究快照不能直接视为该实例的兼容性承诺。
