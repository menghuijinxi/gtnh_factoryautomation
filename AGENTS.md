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
- 当前只有调研文档，尚未创建实际 mod 工程；目标 GTNH 整合包版本仍待确认。
