# GTNH 目标实例与开发基线

核对日期：2026-09-30，Asia/Hong_Kong。

## 1. 已确认的目标

| 项目 | 当前基线 |
| --- | --- |
| GTNH 整合包 | **2.9.0-RC-1**，候选发布版 |
| 实例根目录 | `D:/Game/MC/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26` |
| 游戏目录 | 实例根目录下的 `.minecraft` |
| 实例格式 | `instance.cfg` + `mmc-pack.json`，`InstanceType=OneSix` |
| Minecraft | `1.7.10` |
| Forge | `10.13.4.1614`，实例使用带 LWJGL3 支持的配置 |
| 开发与游戏 Java | **Microsoft OpenJDK 25.0.1**，64 位，`25.0.1+8-LTS` |
| 本机 JDK 目录 | `D:/Game/MC/java/java-runtime-epsilon` |
| 实例配置的 Java | `D:/Game/MC/java/java-runtime-epsilon/bin/javaw.exe` |

目标整合包版本由用户明确指定，并与实例名称及附带的 `changelog from 2.9.0-beta-3 to 2.9.0-RC-1.md` 文件名一致。游戏和 Forge 版本从 `mmc-pack.json` 与 `patches` 的 JSON 配置读取。

实例的 `OverrideJavaLocation=true`，`JavaPath` 指向上表路径；该 Java 安装此前已通过 `java.exe -version`、`javac.exe -version` 和 `release` 文件交叉确认。

目录名中的 `Java_17-26` 不代表当前使用 Java 17。本项目实际选择并默认使用的是 **Java 25**。

没有核对启动器可执行文件，因此仅记录实例格式，不推断实际使用的是哪个启动器。

## 2. 本地核心 mod 版本

下表记录当前实例中与开发和集成密切相关的制品。除 UniMixins 行外，版本均由对应 JAR 的 `mcmod.info` 核对；表内不是完整 mod 列表或完整构建依赖锁。

| 项目 | 已安装版本 | `.minecraft/mods` 中的文件 |
| --- | --- | --- |
| GT5-Unofficial / GregTech | **5.09.54.183** | `gregtech-5.09.54.183.jar` |
| NewHorizonsCoreMod | `2.9.76` | `GTNewHorizonsCoreMod-2.9.76.jar` |
| GTNHLib | `0.11.51` | `gtnhlib-0.11.51.jar` |
| StructureLib | `1.4.45` | `structurelib-1.4.45.jar` |
| ModularUI | `1.3.4` | `modularui-1.3.4.jar` |
| ModularUI2 | `2.3.91-1.7.10` | `modularui2-2.3.91-1.7.10.jar` |
| NotEnoughItems | `2.8.145-GTNH` | `NotEnoughItems-2.8.145-GTNH.jar` |
| IndustrialCraft 2 | `2.2.828-experimental` | `industrialcraft-2-2.2.828-experimental.jar` |
| Applied Energistics 2 | `rv3-beta-1073-GTNH` | `appliedenergistics2-rv3-beta-1073-GTNH.jar` |
| lwjgl3ify | `3.0.35` | `lwjgl3ify-3.0.35.jar` |
| Hodgepodge | `2.7.211` | `hodgepodge-2.7.211.jar` |
| UniMixins | 文件名标识 `0.3.1` | `+unimixins-all-1.7.10-0.3.1.jar` |

GregTech 的这个 JAR 同时列出 `gregtech`、`bartworks`、`miscutils`（GT++）、`tectech`、`GoodGenerator`、`gtnhintergalactic` 等多个 mod ID。后续定位机器和能源组件时，应先检查当前 JAR 与对应版本源码，不能仅凭旧模块名称假定它们必须来自单独的旧版 JAR。

## 3. 现代 Java 启动组件

实例配置中还核对到：

| 组件 | 配置版本 | 本地依据 |
| --- | --- | --- |
| LWJGL 3 | `3.4.2` | `mmc-pack.json`、`patches/org.lwjgl3.json` |
| lwjgl3ify Forge patches | `3.0.35` | `patches/me.eigenraven.lwjgl3ify.forgepatches.json` |
| lwjgl3ify 启动参数配置 | `3.0.35` | `patches/me.eigenraven.lwjgl3ify.launchargs.json` |
| RetroFuturaBootstrap 启动入口 | 配置引用 RFB 主类，未单独核对其制品版本 | Forge 和 launchargs patch 的 `mainClass` |

开发测试应保留完整实例配套的启动组件；本次没有改动 Java 参数、Forge patches、mod 或资源配置。

## 4. 对开发的约束

- 当前兼容性目标是 **GTNH 2.9.0-RC-1 + Java 25**，不是最新 nightly、2.9.0 最终正式版或其他 RC。
- 首次接入 GregTech 时，以 `GT5-Unofficial:5.09.54.183:dev` 为版本基线；源码优先查看对应 tag。
- 其他依赖按实际使用的 API 和该版本发布元数据配置，不直接把本表全部加入工程依赖。
- 构建工具能解析到开发 JAR，不代表所有传递依赖版本都自动与此实例一致；建工程后需要检查最终解析结果。
- 默认开发 JDK、Gradle JVM 和游戏验证运行时使用 Java 25；源码工具链与发行字节码目标仍按模板及兼容性要求单独决定。
- 先使用独立测试实例或当前实例的副本验证，不直接对日常游玩存档执行批量升级、剪切或删除。
- 客户端基线已记录；对应独立服务端的目录、配置及启动验证仍待补充。

## 5. 核对范围与限制

本次只读检查了实例配置、部分启动 patch、相关 JAR 元数据及文件名，没有启动游戏、操作存档、安装 mod 或创建实际 mod 工程。

这是一份**本地已安装实例快照**，不是对“全部文件与官方发行包完全一致”的审计，也没有证明这个组合已经通过我们未来 mod 的兼容性测试。实例配置、mod 或版本变化后，应重新核对并更新记录。

功能范围与待确认需求见[工厂自动化指令设计草案](Factory-Automation-Command-Design.md)；通用开发步骤见[开发调研指南](GTNH-Mod-Development-Guide.md)。
