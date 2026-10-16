# 项目约定

## 当前已确认长任务

- 网页性能与客户端图标同步优化已获用户确认，执行清单和进度见 `docs/Web-Performance-Optimization-Plan.md`。继续相关工作时先读该文件，完成阶段后更新进度与验证记录。

## Git 日志

- Git 提交日志使用中文，写清楚这个版本实际改了什么。

## Java 环境

- 默认开发 JDK、Gradle 运行 JVM 和游戏验证运行时使用 Java 25。
- 本机已验证的安装目录：`D:/Game/PrismLauncher/java/java-runtime-epsilon`。
- 该安装的 `java.exe` 和 `javac.exe` 均为 Microsoft OpenJDK 25.0.1。
- 命令行构建使用 `bin/java.exe`；游戏启动可以使用 `bin/javaw.exe`。
- 优先通过项目配置或当前进程的 `JAVA_HOME` 配置，不自动修改系统全局环境变量。
- Java 25 开发环境不等于强制发行 JAR 使用 Java 25 字节码。源码编译工具链、标准库 API 和目标字节码按所选 GTNH 模板及兼容性要求单独确定，不自动覆盖模板的 `forceToolchainVersion` 或现代语法模式。
- 已使用 GTNH 官方 starter 创建 Forge 1.7.10 工程，首版实现只读升级目标检测。
- Gradle 使用 Java 25；保留模板的 `jabel` 模式（编译器工具链 Java 17、Java 8 API/字节码目标），单元测试使用 Java 25。
- 使用 `scripts/build.ps1` 构建；完整游戏验证使用独立的 GTNH 测试副本。编译依赖显式固定 API 版本，不自动拉取完整整合包运行依赖。

## GTNH 目标基线

- 目标整合包为 `GTNH 2.9.0-RC-1`，是候选发布版，不自动切换到其他 RC、正式版或 nightly。
- 本地实例目录：`D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26`；游戏目录为其中的 `.minecraft`。
- 已安装 GregTech 版本为 `5.09.54.183`；开发依赖与源码优先匹配该版本。
- 其他已核对的核心 mod 和启动组件见 `docs/GTNH-Instance-Baseline.md`。
- 日常游玩实例与存档默认只读；安装测试 mod 或执行批量世界修改前使用独立测试实例或副本。

## 首个功能

- 首个开发里程碑为：检测交互方块的可升级目标，并升级该方块及与其相连的相同方块。
- 优先读取目标版本已有的等级接口和注册表，按方块系列生成升级关系，避免逐个手工枚举方块。
- 无法确定系列或存在多个目标时，保留候选并说明原因，不按显示名称、连续 ID 或 metadata 加一直接替换。
- 创造模式升级不要求持有升级材料，也不扣除背包或其他材料来源的物品；服务端必须显式判断创造模式。
- 生存模式沿用目标版本多方块机器全息投影仪的取料逻辑，优先复用 `IItemSource.fromPlayer` 及 StructureLib/StructureCompat 的来源配置，不另设固定 AE 优先顺序。
- 搜索附近箱子取料仅记录为后续功能，早期版本不实现；目的是方便尚未建立 AE 网络的玩家。
- 调试、自动测试场景及源码核对结果见 `docs/Upgrade-Detection-and-Test-Workflow.md`；交互、目标材料用量和旧部件回收规则尚未全部定稿。
