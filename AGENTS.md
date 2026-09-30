# 项目约定

## Git 日志

- Git 提交日志使用中文，写清楚这个版本实际改了什么。

## Java 环境

- 默认开发 JDK、Gradle 运行 JVM 和游戏验证运行时使用 Java 25。
- 本机已验证的安装目录：`D:/Game/MC/java/java-runtime-epsilon`。
- 该安装的 `java.exe` 和 `javac.exe` 均为 Microsoft OpenJDK 25.0.1。
- 命令行构建使用 `bin/java.exe`；游戏启动可以使用 `bin/javaw.exe`。
- 优先通过项目配置或当前进程的 `JAVA_HOME` 配置，不自动修改系统全局环境变量。
- Java 25 开发环境不等于强制发行 JAR 使用 Java 25 字节码。源码编译工具链、标准库 API 和目标字节码按所选 GTNH 模板及兼容性要求单独确定，不自动覆盖模板的 `forceToolchainVersion` 或现代语法模式。
- 当前只有调研与需求文档，尚未创建实际 mod 工程。

## GTNH 目标基线

- 目标整合包为 `GTNH 2.9.0-RC-1`，是候选发布版，不自动切换到其他 RC、正式版或 nightly。
- 本地实例目录：`D:/Game/MC/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26`；游戏目录为其中的 `.minecraft`。
- 已安装 GregTech 版本为 `5.09.54.183`；开发依赖与源码优先匹配该版本。
- 其他已核对的核心 mod 和启动组件见 `docs/GTNH-Instance-Baseline.md`。
- 日常游玩实例与存档默认只读；安装测试 mod 或执行批量世界修改前使用独立测试实例或副本。
