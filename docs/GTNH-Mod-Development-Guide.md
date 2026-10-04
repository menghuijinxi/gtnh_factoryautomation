# GTNH 附属 Mod 开发调研与实践指南

调研日期：**2026-09-30（Asia/Hong_Kong）**

适用对象：想给自己的 Minecraft GT New Horizons（GTNH）实例增加功能，或向 GTNH 上游贡献代码的开发者。

本文重点是“怎样选路线、怎样搭建工程、怎样与 GTNH 正确集成”。不是面向新版 Minecraft 的通用 Forge 教程，也不是已经通过游戏测试的完整 mod 项目。

**本项目已确定的默认环境：Java 25。** 开发 JDK、Gradle 运行 JVM 和游戏验证运行时默认使用 Java 25；2026-10-02 复核的本机安装目录为 `D:/Game/PrismLauncher/java/java-runtime-epsilon`，已通过 `java.exe -version`、`javac.exe -version` 和安装目录的 `release` 文件确认版本为 Microsoft OpenJDK **25.0.1**。发行 JAR 的字节码目标尚未设定，见第 4 节。

**目标整合包已确定为 GTNH 2.9.0-RC-1。** 已从用户提供的本地实例核对 GregTech `5.09.54.183` 等核心版本；详见[目标实例与开发基线](GTNH-Instance-Baseline.md)。下文的官方模板调研快照与本地实例基线是两类不同记录，不能据前者自动升级后者。

## 阅读导航

1. [先看结论](#1-先看结论)
2. [范围、证据和版本基线](#2-范围证据和版本基线)
3. [选择开发路线](#3-选择开发路线)
4. [技术栈与 Java 的三层区别](#4-技术栈与-java-的三层区别)
5. [Windows 下创建工程](#5-windows-下创建工程)
6. [依赖、反混淆和版本固定](#6-依赖反混淆和版本固定)
7. [工程结构与加载生命周期](#7-工程结构与加载生命周期)
8. [第一个物品与 GT 机器配方](#8-第一个物品与-gt-机器配方)
9. [扩展到机器、材料和多方块](#9-扩展到机器材料和多方块)
10. [客户端、服务端与存档兼容](#10-客户端服务端与存档兼容)
11. [调试与验证流程](#11-调试与验证流程)
12. [常见问题排查](#12-常见问题排查)
13. [发布、维护和上游贡献](#13-发布维护和上游贡献)
14. [建议的首个开发迭代](#14-建议的首个开发迭代)
15. [值得阅读的源码](#15-值得阅读的源码)
16. [资料来源与调研限制](#16-资料来源与调研限制)

## 1. 先看结论

**默认推荐：使用 GTNH 官方 starter 创建一个独立的 Forge 1.7.10 附属 mod，按你的目标整合包版本依赖 GTNH 的 GregTech 分支。第一阶段只做一个物品和一条已有机器的配方。** 这是本文的工程建议，不是 GTNH 官方对所有需求的统一规定。

关键事实：

- GTNH 的游戏基础仍是 **Minecraft 1.7.10**；本次核对的官方模板目标为 **Forge 10.13.4.1614**。不能直接套用现代 Forge、NeoForge 或 Fabric 的注册方式。[^s02]
- GTNH 使用深度修改的 **GT5-Unofficial**，不能把 GTCE、GTCEu 或其他 Minecraft 版本的 GregTech API 当作兼容 API。[^s10]
- 新项目应下载官方发布的 **`starter.zip`**。ExampleMod 的 README 明确提醒不要通过直接 clone 或 fork 示例仓库来创建新 mod。修改已有上游 mod 则是另一回事，可以正常 fork 对应仓库。[^s01]
- 当前构建方案使用 **GTNHGradle + RetroFuturaGradle（RFG）**；构建 JVM、源码编译工具链、游戏运行 JVM 是三个不同层面。[^s04][^s20]
- 开发环境能启动，不代表完整 GTNH 实例也能启动；独立服务端能启动也必须单独验证。RFG 提供开发与重混淆环境的不同运行任务。[^s20]
- 只想改配方或配置时，先评估脚本或配置是否足够，不必从新建 Java mod 开始。GTNH 有维护中的 CraftTweaker/GT 脚本集成，以及负责整合包修改的 NewHorizonsCoreMod。[^s17][^s18][^s19]

## 2. 范围、证据和版本基线

### 2.1 本次实际核对了什么

本次读取了 GTNH 官方 GitHub 仓库的 README、模板配置、部分 Java 源码、RFG 任务说明和 Maven 元数据；同时读取了官方发布的 starter 压缩包，检查其构建配置。正文来源编号指向原始资料。

后续补充了目标本地实例的只读核对，包括 `instance.cfg`、`mmc-pack.json`、启动 patch 和部分 JAR 的 `mcmod.info`；记录见实例基线文档。

没有执行以下操作：

- 没有安装 JDK、Gradle、IDE 或游戏。
- 没有创建实际 mod 工程或修改游戏实例。
- 没有编译本文代码或启动客户端、服务端。
- 没有启动或验证本地目标实例及对应独立服务端。

所以：**本文示例经过 API/源码核对，但不是已通过编译和游戏验收的成品。**

### 2.2 调研快照

以下数值是 2026-09-30 核对到的模板和仓库状态，不是“所有 GTNH 版本都应该升级到这里”：

| 项目 | 核对结果 | 用途 |
| --- | --- | --- |
| Minecraft | `1.7.10` | 模板目标游戏版本 |
| Forge | `10.13.4.1614` | 模板目标 Forge |
| MCP 映射 | `stable` / `12` | 模板反混淆设置 |
| starter 的 `.java-version` | `25` | 新建工程的构建环境参考 |
| starter 的 Gradle Wrapper | `9.7.1` | 使用模板自带 Wrapper，不手工换版本 |
| starter 的 settings convention | `2.0.33` | 官方构建约定插件 |
| 模板的现代语法模式 | `jabel` | 默认保留 Java 8 字节码/API 兼容方向 |

依据：实际 starter 内容、ExampleMod 配置及 GTNHGradle 对应版本源码。[^s02][^s03][^s04]

为了后续复核，本次记录了这些 Git 提交：

| 仓库 | 调研时的提交 |
| --- | --- |
| ExampleMod1.7.10 | `6453dec5f5f534e604887d3505ddf7125889c6f9` |
| GTNHGradle `2.0.33` | `15c83faa7b086dba4b0efcf2212011b84dbade4c` |
| GTNHGradle `master` | `04d5d0f931b569497b00e493a0c9a9f606bd2f60` |
| GT5-Unofficial `master` | `5250820c5533582254f18f549503df1b9327e540` |
| GT-New-Horizons-Modpack `master` | `cb8bd74b9885e267bf41ebe9703112f1ce6466c4` |

**注意：`master`、nightly、RC 和正式版不能混为一谈。** 本次 GitHub 的 modpack `releases/latest` 接口指向了 `2.9.0-nightly-2026-09-30`，即使其 `prerelease` 字段为 `false`，名称仍表明它是 nightly。不能只凭这个接口替用户决定稳定版开发基线。[^s21]

### 2.3 当前兼容性记录

目标实例已提供；下表更新已确认内容，并保留仍待补充的部分：

| 字段 | 应记录的内容 |
| --- | --- |
| 目标整合包 | 已确定：`2.9.0-RC-1`，候选发布版 |
| 本地实例 | `D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26` |
| 默认开发 Java | 已确定为 Java 25；本机 JDK 为 Microsoft OpenJDK 25.0.1 |
| 游戏启动方式 | 实例配置指向该 Java 25 安装；OneSix 格式，已确认 PrismLauncher 程序存在 |
| 核心依赖 | 已核对 GT5-Unofficial `5.09.54.183`、GTNHLib `0.11.51`、StructureLib `1.4.45` 等，完整相关记录见实例基线文档 |
| mod 安装侧 | 仅客户端，或客户端和服务端均需安装 |
| 基线环境 | 本地游玩客户端已定位，需建立独立测试副本；对应服务端仍待补充 |
| 第一版功能 | 已确定先做交互方块及相连相同方块升级，优先自动推导下一等级；创造免材料、生存沿用全息投影仪取料；具体交互、用量、回收及状态迁移规则仍待补充 |

建议从实例的 mod 列表、JAR 元数据、启动日志以及对应发行版本资料交叉确认版本；不要只抄当前 modpack `master` 的列表。官方 README 也明确说明，mod 列表是参考资料，不是让玩家逐个下载、拼装整合包的安装清单。[^s19]

## 3. 选择开发路线

下表是结合现有项目能力给出的路线建议：

| 需求 | 优先路线 | 何时升级到 Java 开发 |
| --- | --- | --- |
| 调整配置、已有物品的简单配方 | 配置或该版本支持的脚本 | 脚本接口不足、逻辑需要状态或事件 |
| 新物品、方块、工具、命令、事件行为 | 独立 Forge 附属 mod | 这已经是 Java 开发路线 |
| 给现有 GT 机器增加配方 | 附属 mod 调用 GT 配方 API；简单情况也可评估脚本 | 需要复杂条件、联动或完整可维护的代码 |
| 新 GT 单方块机器、多方块、舱室 | 基于目标版本 GT5-Unofficial API 的附属 mod | 需要深入读同版本机器实现 |
| 修复某个现有 mod 的 bug | fork 对应 GTNH 维护仓库并提交 PR | 长期不宜用独立补丁掩盖可修复的上游问题 |
| 修改原版或依赖中无扩展点的行为 | 优先上游修复；必要时 Mixin/AT | 属于高风险路线，要额外测加载与兼容性 |
| 调整 GTNH 官方进度、任务、跨 mod 平衡 | 找到拥有该行为的仓库，再向上游提改动 | 不一定全部位于 GT5-Unofficial |

脚本路线对应的官方项目是 `CraftTweaker` 和 `Minetweaker-Gregtech-5-Addon`。具体 ZenScript 函数签名取决于该实例中的版本，不能把现代 CraftTweaker 文档直接搬到 1.7.10。[^s18][^s19]

整合包专用物品、配方和兼容处理，还可能位于 `NewHorizonsCoreMod`；它不仅是一个名字叫“CoreMod”的空壳仓库。判断修改位置应以实际代码所有权为准。[^s17]

## 4. 技术栈与 Java 的三层区别

### 4.1 推荐工具组合

以下组合以官方模板为中心，IDE 选择属于实践建议：

| 工具 | 建议 |
| --- | --- |
| 语言 | 先使用 Java，降低阅读 GTNH 源码的成本 |
| 默认 JDK | Java 25；优先使用本机已确认的 25.0.1 安装 |
| IDE | IntelliJ IDEA；通过 Gradle 导入项目 |
| 构建入口 | 模板自带的 `gradlew.bat` |
| 构建配置 | GTNHGradle，底层使用 RFG |
| 版本管理 | Git，固定依赖版本并保留构建配置 |
| 完整实例测试 | 克隆或复制一个目标 GTNH 实例；与日常游玩实例隔离 |

RFG 的目标是替代旧 ForgeGradle 的 1.7.10 工具链，包含开发环境、映射、反混淆和重混淆任务。不要把旧教程的 ForgeGradle 1.x 构建脚本与当前 GTNH starter 拼接使用。[^s20]

### 4.2 三种 Java 版本不要混淆

| 层面 | 负责什么 | 官方配置与本项目选择 |
| --- | --- | --- |
| Gradle 运行 JVM | 执行 Wrapper、构建插件和 Gradle daemon | 本项目默认 Java 25，与调研时 starter 的 `.java-version` 一致 |
| Java 编译工具链 | 编译 mod 源码、决定可用语法/API及字节码 | 模板自行管理；`jabel` 默认使用 JDK 17 工具链，并设置 `--release 8` |
| 游戏运行 JVM | 启动开发客户端、服务器或完整实例 | 本项目默认 Java 25；保留目标实例的现代 Java 启动支持 |

第二行不是猜测：GTNHGradle `2.0.33` 的 `ToolchainModule` 将 `jabel` 映射到 17，并限制到 Java 8 API。[^s04]

**默认开发环境使用 Java 25，不等于现在就启用 `enableModernJavaSyntax = modern`，也不等于强制所有内部编译任务使用 JDK 25。** 模板可能调用它自己的工具链。后续若需要原生 Java 25 语法/API，再明确选择编译模式并验证发行环境兼容性。

`.java-version` 是项目声明，不会自动替你切换 PowerShell 的 `JAVA_HOME`。当前工作区已记录 `25`，但尚未创建 mod 工程。后续构建时，可以只在当前 PowerShell 会话设置：

```powershell
$env:JAVA_HOME = "D:\Game\PrismLauncher\java\java-runtime-epsilon"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
java -version
javac -version
```

进入实际 mod 工程后，再检查 Gradle 使用的 JVM：

```powershell
.\gradlew.bat --version
```

IDEA 的 Gradle JVM 也默认选择上述 Java 25 安装；游戏验证优先使用工程提供的 `runClient25`、`runServer25`，前提是实际任务列表包含它们。本文没有修改 IDE 配置或系统全局环境变量。

### 4.3 现代语法模式

| `enableModernJavaSyntax` | 含义 | 初期建议 |
| --- | --- | --- |
| `false` | Java 8 语法与工具链 | 可用，但不是当前 starter 默认值 |
| `jabel` | 新语法支持，保持 Java 8 字节码和 API 约束 | 默认保留 |
| `jvmDowngrader` | 使用现代语法/API，再进行降级 | 有具体需求再启用 |
| `modern` | 原生现代 Java 字节码，不做降级 | 明确放弃旧 JVM 兼容时再考虑 |

以上模式及其编译配置来自官方模板和插件。现代语法不等于所有现代 Java API 都能直接使用；例如 Jabel 模式不能把 Java 9+ 才引入的标准库 API 当作 Java 8 API。[^s02][^s04]

### 4.4 现代 Java 游戏启动

GTNHGradle 的现代 Java 模块提供 `runClient17`、`runClient21`、`runClient25` 及相应服务端任务，并处理 lwjgl3ify 等运行支持；是否启用及实际可用任务，要通过工程的 `tasks --all` 确认。[^s05]

完整 GTNH 实例中的现代 Java 支持涉及 **lwjgl3ify、RetroFuturaBootstrap、Forge patches、UniMixins** 等，不是只把启动器中的 Java 路径改掉就能保证工作。lwjgl3ify 的说明还针对 GTNH `2.8.1` 及更早版本、`2.5.1` 及更早版本分别给出旧参数入口。必须匹配目标实例，而不是混用各代参数。[^s16]

## 5. Windows 下创建工程

本节是后续实施步骤，**本次没有替你执行**。下面假定将工程放到 `D:\Game\gtnhmod\my-addon`，而不是覆盖本调研文档所在目录。

### 5.1 获取官方 starter

官方入口是 ExampleMod README 中的 starter 下载链接；本次发布资产为 `master-packages/starter.zip`。该资产会更新，正式开工时建议保留下载日期和校验值。[^s01][^s03]

下面的 PowerShell 命令会下载文件并创建子目录。如果子目录已存在，应先检查其中的内容；解压步骤故意不使用覆盖参数：

```powershell
Set-Location D:\Game\gtnhmod
Invoke-WebRequest `
    -Uri "https://github.com/GTNewHorizons/ExampleMod1.7.10/releases/download/master-packages/starter.zip" `
    -OutFile ".\starter.zip"
Get-FileHash -LiteralPath ".\starter.zip" -Algorithm SHA256
Expand-Archive -LiteralPath ".\starter.zip" -DestinationPath ".\my-addon"
Set-Location ".\my-addon"
```

下载来自官方发布，不要把第三方视频教程附件当作默认构建模板。

### 5.2 设置项目身份

至少同步修改下面几处：

- `gradle.properties` 中的 `modName`、`modId`、`modGroup`。
- `generateGradleTokenClass` 对应的完整包名。
- Java 源码目录、`package` 声明、入口类、代理类全名。
- `@Mod` 的身份与依赖声明，以及 `mcmod.info` 中对应元数据。
- 资源目录中的 mod ID、语言键和纹理命名空间。
- `LICENSE-template`：选择项目许可证，按模板提示替换为真正的许可证文件。

示例身份配置：

```properties
modName = My GTNH Addon
modId = gtnhaddon
modGroup = com.yourname.gtnhaddon
generateGradleTokenClass = com.yourname.gtnhaddon.Tags
gradleTokenVersion = VERSION
enableModernJavaSyntax = jabel
```

`modId` 建议小写并保持长期稳定；`modGroup` 是 Java 包名/发布配置的一部分，不是运行时 mod ID。模板还会生成用于版本注入的 `Tags` 类。[^s02]

### 5.3 初始化 Git

官方 starter 说明要求工程处于版本控制下，且模板支持基于 Git 的版本识别。不要直接跳过 Git 再处理一堆版本检测异常。[^s01][^s07]

以下提交日志使用中文，说明本版本实际修改：

```powershell
git init
git add .
git commit -m "初始化 GTNH 附属模组工程，配置模组标识和官方构建模板"
```

这只是后续操作示例；本次没有初始化仓库或创建提交。

### 5.4 首次构建与导入 IDE

先只保留模板，确认构建可用，再逐步加依赖和功能：

```powershell
.\gradlew.bat --version
.\gradlew.bat setupDecompWorkspace
.\gradlew.bat build
.\gradlew.bat tasks --all
```

上述初始化顺序以 ExampleMod 的当前入门说明为依据。[^s01]

随后用 IDEA 打开工程根目录，按 Gradle 项目导入；Gradle 选用 Wrapper，Gradle JVM 对齐工程基线。IDEA 的项目 SDK、Gradle JVM 和游戏运行配置应分别检查。

**不要从旧文章粘贴大段 `build.gradle`。** 当前 starter 的根文件是 `build.gradle.kts` 和 `settings.gradle.kts`，而 `dependencies.gradle` 仍是单独的 Groovy 配置文件。应按各文件原本的 DSL 修改。官方模板把依赖、仓库和扩展逻辑拆开，便于构建系统更新。[^s01][^s03][^s06]

## 6. 依赖、反混淆和版本固定

### 6.1 分清两类依赖

| 类型 | 放在哪里 | 管什么 |
| --- | --- | --- |
| 构建依赖 | `dependencies.gradle` | 编译/开发运行时 classpath，以及 Maven 元数据 |
| 游戏加载依赖 | `@Mod(dependencies = "...")` | FML 的依赖检查与加载排序 |

二者不能互相替代。Gradle 能编译到 GT 类型，不代表 FML 会自动声明你的 mod 必须安装 GregTech；反过来，`required-after:gregtech` 也不会替 Gradle 下载开发依赖。[^s06][^s12]

### 6.2 接入 GT5-Unofficial

后续创建实际 mod 工程时，在 `gradle.properties` 新增目标版本。当前实例已核对为 `5.09.54.183`，不再使用待替换占位符：

```properties
gtnhGregTechVersion = 5.09.54.183
```

在模板的 `dependencies.gradle` 中使用：

```groovy
dependencies {
    implementation("com.github.GTNewHorizons:GT5-Unofficial:${gtnhGregTechVersion}:dev")
}
```

这里使用 `implementation` 的前提是你的公开 API 不暴露依赖的类型；如果你的 mod 对外 API 的签名含 GT 类型，应根据模板说明使用 `api`。[^s06]

先前调研已确认官方 Maven 存在 `GT5-Unofficial:5.09.54.183:dev`，对应开发 JAR 的 HTTP HEAD 返回 200。[^s22] 后续又从本地目标实例的 GregTech JAR 元数据确认其版本为 `5.09.54.183`，因此该值现在是当前工程计划采用的依赖基线；仍需验证传递依赖和实际构建运行。

GT5 本身有不少依赖。优先解析目标版本的发布元数据和对应 `dependencies.gradle`，不要从 GT5 当前 `master` 抄一整份最新版本清单，然后与旧整合包混装。[^s09]

### 6.3 依赖配置速查

以下含义按 ExampleMod 的当前说明整理：

| 配置 | 典型用途 |
| --- | --- |
| `implementation` | 内部使用，参与编译和运行 |
| `api` | 公开 API 暴露依赖类型 |
| `compileOnly` | 仅编译可见；运行时仍需自己处理缺失情况 |
| `runtimeOnlyNonPublishable` | 只加入本项目开发运行环境，不发布成 Maven 依赖 |
| `devOnlyNonPublishable` | 本项目编译和开发运行可见，不发布成 Maven 依赖 |
| `shadowImplementation` | 打入并通常重定位普通 Java 库；不是打包整套依赖 mod |

来源：模板对这些配置的定义。[^s06]

`compileOnly` 不会让联动自动安全：仍需 `Loader.isModLoaded(...)`、隔离联动类，并避免在通用类加载时就引用不存在的可选依赖类型。

### 6.4 开发 JAR 与发行 JAR

RFG 的开发 JAR 通常带 `dev` classifier，重混淆任务生成供普通游戏环境加载的 JAR。开发环境中的 Minecraft 方法名称与发行环境不同，这正是反混淆/重混淆工具链存在的原因。[^s20]

优先使用官方发布的 `:dev` 依赖。只有拿不到开发制品时，才考虑模板支持的 RFG 反混淆入口：

```groovy
dependencies {
    devOnlyNonPublishable(rfg.deobf(project.files("libs/some-mod.jar")))
}
```

本地文件名称是示意；实际 JAR 必须存在，并与目标游戏版本一致。模板也支持对 Maven 制品使用 `rfg.deobf(...)`。[^s06]

不要把 GregTech、NEI、GTNHLib 等整个 mod shadow 进你的 JAR；保留它们为独立游戏依赖，避免重复 mod、类冲突和升级困难。

### 6.5 查看实际解析结果

```powershell
.\gradlew.bat dependencies --configuration runtimeClasspath
.\gradlew.bat dependencyInsight --dependency GT5-Unofficial --configuration runtimeClasspath
.\gradlew.bat dependencyInsight --dependency GTNHLib --configuration runtimeClasspath
```

实践建议：每次升级依赖都检查“声明版本”和“最终解析版本”是否一致。尤其是传递依赖、构建插件约束或新增联动可能改变最终结果。

## 7. 工程结构与加载生命周期

### 7.1 适合小型附属 mod 的结构

以下是建议的组织方式，不是必须照抄的框架：

```text
my-addon/
  build.gradle.kts
  settings.gradle.kts
  gradle.properties
  dependencies.gradle
  repositories.gradle
  gradlew.bat
  src/main/java/com/yourname/gtnhaddon/
    GtnhAddon.java
    CommonProxy.java
    ClientProxy.java
    item/
    recipe/
    machine/
    compat/
  src/main/resources/
    mcmod.info
    assets/gtnhaddon/
      lang/en_US.lang
      lang/zh_CN.lang
      textures/items/
      textures/blocks/
```

保留入口、代理、物品、配方和联动的简单分离即可。第一版无需引入庞大的注册框架。

GTNH 示例入口使用 `cpw.mods.fml.common` 的 FML API；这不是新版教程中的 `net.minecraftforge.fml` 注册环境。[^s08][^s12]

### 7.2 生命周期安排

| 阶段 | 适合做什么 | GTNH 特别注意 |
| --- | --- | --- |
| `preInit` | 读取配置、创建并注册自己的物品和方块 | 不要过早访问其他 mod 尚未完成注册的数据 |
| `init` | 常规初始化、事件/网络设置 | GT MetaTileEntity 的注册按同版本 API 要求执行 |
| `postInit` | 跨 mod 配方和联动 | 确保目标物品、流体及 GT API 已就绪 |
| `loadComplete` | 仅在目标系统明确要求时处理最终收尾 | 不是所有配方问题都应靠“越晚越好”解决 |
| `serverStarting` | 注册服务端命令 | 不要把全局配方每次启动世界都重复注册 |

官方模板示例给出了 `preInit`、`init`、`postInit` 和 `serverStarting` 的基本用途。GT 的 `MetaTileEntity` 文档明确要求带 ID 的注册构造在 load 阶段调用，而不是 preload/postload。[^s08][^s13]

运行事件通常用 `@SubscribeEvent`；模组加载生命周期用 `@Mod.EventHandler`。事件处理类还需注册到事件所属的总线，不能只添加注解。应参考目标版本已有实现，而不是复制现代 Forge 的总线代码。

## 8. 第一个物品与 GT 机器配方

### 8.1 示例边界

目标：注册“测试零件”和“测试压板”，让 GT 压缩机用四个零件加工出一个压板。

这是**开发验证用内容**，不包含生产环境的进度平衡、真实材质、合成获取路线或完整配置。先用创造模式拿测试零件，可避免一开始就引入复杂材料与配方链。

前置条件：

- 已完成 starter 的包名和模组身份替换。
- 已添加与你目标实例匹配的 GT5-Unofficial 开发依赖。
- `generateGradleTokenClass` 为 `com.yourname.gtnhaddon.Tags`。
- `mcmod.info` 同步为新模组身份。
- 用下面入口替换模板旧入口，不能同时留下两个注册相同 `modId` 的入口类。

示例使用的 `GTValues.RA`、`RecipeMaps.compressorRecipes`、`TierEU.RECIPE_LV` 和配方 builder 在本次核对的 GT API 中存在；其中关键符号也核对到了 `5.09.54.183` tag。**这不是对更旧版本的承诺。**[^s11]

### 8.2 最小入口示例

文件位置：`src/main/java/com/yourname/gtnhaddon/GtnhAddon.java`。

```java
package com.yourname.gtnhaddon;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;

@Mod(
    modid = GtnhAddon.MODID,
    name = "My GTNH Addon",
    version = Tags.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech")
public class GtnhAddon {

    public static final String MODID = "gtnhaddon";
    public static Item samplePart;
    public static Item samplePlate;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        samplePart = new SampleItem("sample_part", "minecraft:iron_ingot");
        samplePlate = new SampleItem("sample_plate", "minecraft:paper");

        GameRegistry.registerItem(samplePart, "sample_part");
        GameRegistry.registerItem(samplePlate, "sample_plate");
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        GTValues.RA.stdBuilder()
            .itemInputs(new ItemStack(samplePart, 4))
            .itemOutputs(new ItemStack(samplePlate, 1))
            .duration(100)
            .eut(TierEU.RECIPE_LV)
            .addTo(RecipeMaps.compressorRecipes);
    }

    private static class SampleItem extends Item {

        private SampleItem(String name, String texture) {
            setUnlocalizedName(MODID + "." + name);
            setTextureName(texture);
            setCreativeTab(CreativeTabs.tabMaterials);
        }
    }
}
```

说明：

- 先复用原版铁锭和纸的纹理，避免最小验证被缺失材质阻断。
- 示例不使用客户端专用渲染类；以后添加 GUI/渲染时再使用 starter 的代理结构。
- `Tags.VERSION` 是构建生成的类字段；不要把 IDE 初次同步前的报红直接解释为手写代码缺类。[^s02]
- `duration(100)` 是 100 tick；GT builder 中 `SECONDS` 常量为 20，也可以写成 `5 * SECONDS`。[^s11]
- GT 的配方电压优先使用 `TierEU.RECIPE_*`。同文件说明，机器额定的 `TierEU.LV` 等值与配方用的常量不是一回事。[^s11]

### 8.3 语言文件

`src/main/resources/assets/gtnhaddon/lang/en_US.lang`：

```properties
item.gtnhaddon.sample_part.name=Sample Part
item.gtnhaddon.sample_plate.name=Sample Plate
```

`src/main/resources/assets/gtnhaddon/lang/zh_CN.lang`：

```properties
item.gtnhaddon.sample_part.name=测试零件
item.gtnhaddon.sample_plate.name=测试压板
```

后续使用自己的纹理时，将 `setTextureName` 改为 `gtnhaddon:sample_part`，对应放置 `assets/gtnhaddon/textures/items/sample_part.png`。不要直接改用新版 Minecraft 的模型 JSON/语言 JSON 教程；先以目标 1.7.10 工程的资源组织为准。

### 8.4 验收标准

1. 模组列表能看到新 mod，且没有重复 mod ID 或缺依赖提示。
2. 两个物品在创造模式中可找到；中英文名称正确，纹理可显示。
3. NEI 能查询到测试压板的 GT 压缩机配方。
4. 目标等级压缩机实际消耗四个零件并产出一个压板。
5. 正常游戏重启后不出现重复配方、注册异常。
6. 放入完整目标 GTNH 实例及对应独立服务端后仍能通过相同测试。

当前没有执行这些验收。只有全部完成后，才能把这个示例升级为该目标实例的“已验证最小工程”。

## 9. 扩展到机器、材料和多方块

### 9.1 已有机器配方

阅读目标版本中相应的 `RecipeMaps` 和配方 loader。除输入输出、时长、电压外，还可能涉及流体、概率、电路、特殊 metadata、温度或机器特有限制，不能把所有机器都当作普通压缩机。[^s11]

如果配方使用已有 GT 材料，优先评估 `Materials`、`OrePrefixes` 和 `GTOreDictUnificator` 的现有用法；例如官方压缩机配方通过矿辞统一接口取得粉末、板等物品。不要用未经核对的数字 metadata 指向某个 GT 材料。[^s11]

建议把配方注册集中到独立 loader；查不到必要的物品或流体时输出可定位的日志，不要悄悄加入带空输入的配方。

### 9.2 单方块机器

本次源码中可用于理解机器体系的类包括：

- `gregtech.api.metatileentity.MetaTileEntity`
- `gregtech.api.metatileentity.implementations.MTETieredMachineBlock`
- `gregtech.api.metatileentity.implementations.MTEBasicMachine`

具体基类应按“电力等级、输入输出、配方处理、GUI 和已有机器行为”选择，而不是从最顶层类开始重写所有逻辑。[^s13]

最低需要设计：注册与实例复制、固定机器身份、配方图、槽位、能量处理、朝向、GUI、NBT 和破坏/掉落行为。建议先阅读同版本相近机器，再做小范围改动。

### 9.3 MetaTileEntity ID 是兼容性契约

GT 的 MetaTileEntity 注册使用数字 ID。**不能随手选一个看起来空闲的数字，更不能在发布后每次按列表顺序自动重新分配。**

当前 `MetaTileEntityIDs` 源码明确说明：

- 枚举不包含所有已使用 ID。
- 可用 JVM 参数 `-Dgt.debug=true` 查看已使用 ID。
- 某些范围用于自动生成，禁止随意占用。[^s13]

实践建议：在完整目标实例里检查冲突，记录自己的 ID 分配，必要时与维护者协调。不要把网上给出的某个旧“空闲区间”视为当前整合包的永久保证。

### 9.4 多方块机器

GTNH 的多方块结构相关依赖包含 `StructureLib`。本次 GT5 源码中存在 `MTEExtendedPowerMultiBlockBase` 和 `MTEElectricBlastFurnace`，可作为理解基础设施和完整机器生命周期的阅读入口。[^s09][^s13][^s14]

建议先画结构和约束，再写代码：

| 设计项 | 必须回答的问题 |
| --- | --- |
| 结构 | 控制器在哪里？允许哪些朝向和替代方块？ |
| 舱室 | 能源、物品、流体、维护等输入输出要求是什么？ |
| 结构判定 | 少一块外壳、换错舱室或转向时应如何表现？ |
| 配方处理 | 电压、并行、超频、吞吐量和产物空间如何限制？ |
| 持久化 | 哪些状态写入 NBT，升级后怎样保留？ |
| 可观测性 | Tooltip、GUI、结构提示能否解释失败原因？ |
| 负载 | 结构多久重检一次？是否避免每 tick 全量扫描？ |

第一台多方块建议保持固定尺寸，复用标准能源舱和输入输出，不要同时加入新能量系统、新配方引擎和动态结构。

### 9.5 材料、GUI 与 NEI

新增 GT 材料可能牵连前缀生成、矿辞统一、加工链和进度平衡。建议在自己的普通物品与配方能工作后，再研究目标版本的材料扩展入口，避免直接修改或扩展核心枚举的假设。[^s11]

本次 GT5 依赖同时出现 **ModularUI** 和 **ModularUI2**。两套 API 不能因为名字相似就混用；GUI 方案以所选机器基类和目标版本源码为准。ModularUI2 支持同步 GUI 和 NEI 集成能力。[^s09][^s15]

标准 GT 配方图通常已有展示基础设施；新建特殊配方图或自定义工艺展示时，额外检查 NEI frontend/handler 是否完整。客户端展示代码必须与服务端逻辑隔离。

## 10. 客户端、服务端与存档兼容

本节主要是工程实践建议。即使功能在单人模式看起来正常，也必须检查这些边界。

### 10.1 客户端隔离

FML 1.7.10 的 `@SidedProxy` 可以按运行侧装配客户端或通用代理。渲染、键盘、客户端窗口及类似 `net.minecraft.client.*` 的引用，应放在明确的客户端路径，不要由通用入口静态初始化触发。[^s08][^s12]

新物品、方块或机器类型通常需要客户端和服务端都安装；纯客户端显示功能则另行判断。不要把“客户端可以启动”当作可连接未安装该 mod 的服务器的证明。

### 10.2 服务端权威与网络安全

- 物品增减、配方运行、能量消耗和权限检查应以服务端状态为准。
- GUI 发来的操作只是请求，服务端重新检查位置、容器、距离、参数范围和权限。
- 网络线程不应直接修改世界；按目标 FML 版本的机制切回游戏线程。
- 不信任客户端提供的任意物品、NBT、坐标或产出数量。
- 可选 mod 不存在时，只关闭相应联动；不要让无关核心功能崩溃。

### 10.3 存档与性能

实践上应把下面信息视为长期契约：mod ID、物品/方块注册名、机器 ID、NBT 键和版本标记。发布后重命名或重新分配前，需要明确的迁移方案。

避免每 tick 遍历全部方块、重复全表查配方或不停创建临时集合。缓存应有清晰失效规则；跨线程计算不能随意访问正在变化的游戏世界。

所有存档测试都使用副本。涉及删除物品、拆卸机器、改 ID 或改 NBT 的版本，先设计回滚方法，再接触真实游玩存档。

## 11. 调试与验证流程

2026-10-02 已补充针对本项目的 [HotSwap、自动搭建测试场景与首个升级功能验收方案](Upgrade-Detection-and-Test-Workflow.md)。已有方法体可在调试环境中尝试 HotSwap；替换发行 JAR、注册内容与类结构变更仍按重启验证。当前没有执行过游戏内热替换。

### 11.1 三层测试

| 层次 | 目的 | 不能替代什么 |
| --- | --- | --- |
| 最小开发环境 | 快速验证自己的代码和必要依赖 | 不能替代完整整合包的加载与配方环境 |
| 完整目标客户端 | 验证真实 mod、配置、脚本和资源组合 | 不能替代独立服务端 |
| 完整目标独立服务端 | 验证端隔离、网络、同步、持久化 | 不能只靠“服务端启动成功”，还需客户端连接测试 |

为纯 Java 的计算和解析写单元测试；机器行为、世界状态与其他 mod 的交互仍需集成测试。测试覆盖随功能风险扩大。

### 11.2 常用构建与运行命令

```powershell
.\gradlew.bat spotlessApply
.\gradlew.bat build
.\gradlew.bat runClient25
.\gradlew.bat runServer25
```

上述客户端和服务端任务体现本项目的 Java 25 默认选择，先通过 `tasks --all` 确认工程提供这些任务。按实际任务和验证目的，也可能使用：

```powershell
.\gradlew.bat runClient
.\gradlew.bat runServer
.\gradlew.bat runObfClient
.\gradlew.bat runObfServer
```

`runClient25` 等来自 GTNHGradle 现代 Java 模块；`runObfClient`/`runObfServer` 来自 RFG，用于重混淆环境验证。普通 `runClient`/`runServer` 或重混淆任务的实际 JVM 需要另行核对，不能只因 Gradle 在 Java 25 上运行就假定游戏也使用 Java 25。某些已有项目会覆盖任务行为，应先查它自己的配置。[^s05][^s20]

首次启动服务端时，按实际生成的 EULA 提示阅读并确认；不要将“端口已打开”当成所有验证通过。

### 11.3 放进完整实例

执行 `build` 后检查 `build/libs`，选择用于普通游戏环境的重混淆发行 JAR。**不要拿 `-dev.jar`、`-sources.jar` 或 API-only JAR 当正式 mod 安装包。**[^s20]

在关闭的测试实例中放入一个新版本，确保 `mods` 目录没有你的旧 JAR 副本；保留原始启动组件及配置。现代 Java 实例仍通过它本来的正确启动方式运行。[^s16]

建议验收清单：

- [ ] 干净构建成功，风格检查通过。
- [ ] 最小客户端与独立服务端启动成功。
- [ ] 完整目标客户端与独立服务端启动成功。
- [ ] 客户端可以连接目标服务器并操作功能。
- [ ] NEI 展示与机器实际输入输出一致。
- [ ] 配方耗时、功耗、满槽、缺电、错误材料行为符合设计。
- [ ] 区块卸载、重新加载、重进世界及重启服务器后状态正常。
- [ ] 拆卸和重放机器不复制物品、不丢失应保留的状态。
- [ ] 可选依赖缺失、配置关闭时不产生类加载异常。
- [ ] 新内容不会绕过预定 GTNH 科技等级和原料门槛。
- [ ] 旧版存档副本升级后没有注册身份或 NBT 问题。

## 12. 常见问题排查

下面是排查优先级建议，不是仅凭错误名称就能确定的唯一原因：

| 现象 | 优先检查 |
| --- | --- |
| Gradle 一启动就报 Java/插件版本错误 | `gradlew --version`、命令行 `JAVA_HOME`、IDE 的 Gradle JVM、starter 配套插件版本 |
| 找不到旧教程中的 `GT_Values`、`GT_RecipeBuilder` | API 重命名或版本不匹配；查实际目标 JAR/源码，不先改成任意最新写法 |
| 依赖下载不到 | 坐标、版本、classifier、官方 Maven 状态；先排除占位符未替换 |
| 代码可编译但普通游戏报 `NoSuchMethodError` | 开发依赖和实例版本不一致，或装入了开发 JAR |
| 重复 mod ID/重复类 | 旧版 JAR 没移出、同时保留模板入口、依赖重复装载、错误 shadow |
| 单人正常但服务端报客户端类缺失 | 通用类、静态字段、GUI 注册或网络处理引用了客户端类型 |
| `Tags` 找不到 | 生成类包名不一致，或尚未同步/运行构建的生成任务 |
| 配方没有出现 | 加载阶段、空输入/流体、错误配方图、注册条件、后续删除或替换 |
| NEI 有配方但机器不加工 | 电压、槽位、特殊 metadata、流体量、输出空间及结构约束 |
| 机器 ID 冲突 | 用完整目标实例检查 ID；枚举没有列出全部已用 ID |
| 现代 Java 启动时反射或类加载错误 | 目标实例的 lwjgl3ify/RFB/Forge patches/参数是否成套匹配 |
| 格式检查失败 | 按模板执行 `spotlessApply`，不要先禁用整个检查模块 |

API、依赖和机器 ID 的排查入口分别见第 6、8、9 节来源；现代 Java 启动边界见 lwjgl3ify 官方说明。[^s06][^s11][^s13][^s16]

遇到构建失败时优先保留首个有效异常：

```powershell
.\gradlew.bat build --stacktrace
```

实践建议：区分下载失败、构建配置失败、编译失败、资源处理失败、启动失败和游戏行为错误。不要默认把它们全部归因为缓存，也不要未经定位就删除整个 Gradle 缓存或替换所有依赖。

## 13. 发布、维护和上游贡献

### 13.1 发布内容

建议每版提供：

- 发行 JAR、版本号和清晰的中文变更说明。
- 支持的 GTNH 完整版本、实际测试过的游戏 Java、所需依赖。
- 客户端/服务端安装要求及可选联动。
- 配置默认值、存档迁移注意事项和已知问题。
- 可重复的构建方法、源码及许可证/第三方素材来源记录。

依赖库、代码和素材按其实际许可证核对；不要因为同属 GTNH 就假定全都采用同一个许可证。例如 GT5-Unofficial README 标明 LGPL，而 NewHorizonsCoreMod README 标明 GPL。这里仅记录源码声明，不替代发布时的合规审查。[^s10][^s17]

### 13.2 中文 Git 日志

提交信息应说明这一版本改了什么，而不是只写“更新”：

```powershell
git commit -m "新增测试零件和压板，接入 GregTech 压缩机配方"
git commit -m "修复独立服务端加载客户端渲染类导致的启动崩溃"
git commit -m "适配目标 GTNH 版本，更新依赖并验证机器存档兼容"
```

版本号可以采用 `0.1.0` 等语义化标识。模板带基于 Git tag 的版本和发布支持，但启用自动发布前，应先审查仓库工作流、令牌和触发规则；不要把推送 tag 视为纯本地操作。[^s01][^s07]

### 13.3 向 GTNH 上游贡献

1. 先确定需求属于 modpack 配置、NewHorizonsCoreMod、GT5-Unofficial，还是其他维护仓库。
2. 查看现有 issue，必要时先讨论功能、进度平衡和机器 ID。
3. fork 正确仓库，以它已有的构建和编码规范进行修改。
4. 运行该仓库要求的构建与测试。
5. PR 说明改了什么、为什么、测试环境、复现/验收步骤及存档影响。

GT5 README 提醒贡献者检查当前 issue，推荐先构建再导入 IDE；GTNH modpack README 提供开发资料和社区入口。[^s10][^s19]

### 13.4 何时使用 Mixin

只有正常 API、事件、配置、Access Transformer 或上游修改不能满足需求时，再选择 Mixin。

ExampleMod 提供普通 Mixin、GTNH IMixins、Early/Late Mixin 的配置示例，其中 IMixins 路线在当前 README 中被推荐。它们是需要明确处理加载时机的进阶能力，不是第一版必选项。[^s01]

Mixin 的额外测试至少包括：目标依赖的版本变化、客户端/服务端分支、其他优化或补丁 mod 共存、开发与重混淆环境、refmap/配置打包是否正确。优先局部注入，慎重使用覆盖整个方法的修改。

## 14. 建议的首个开发迭代

把第一版限制为一个可验证的小功能，按以下顺序推进：

| 阶段 | 交付物 | 完成判定 |
| --- | --- | --- |
| A：固定基线 | 实例版本、游戏 Java、依赖清单 | 原始客户端/服务端本来就能正常运行 |
| B：模板构建 | 自己身份的 starter 工程 | 干净构建成功，没有残留示例入口 |
| C：普通物品 | 一个新物品、语言和纹理 | 完整实例可加载，注册身份稳定 |
| D：GT 配方 | 一条已有机器的配方 | NEI 和机器加工均正常 |
| E：联机验证 | 完整客户端与独立服务端 | 登录、同步、重启和区块重载通过 |
| F：第一版发布 | `0.1.0` 和中文变更说明 | 标明已测试目标、依赖与已知限制 |

机器、多方块、自定义 GUI、新材料和 Mixin 留到后续迭代。这是控制调试变量的实践建议。

对当前工作区，**GTNH 完整版本和首个指令已经明确：先完成交互方块及相连相同方块的升级，尽量自动推导下一等级。** 本节是通用开发验证路线，不取代这一里程碑；具体源码依据、建议的支持顺序与测试方案见[升级自动检测与测试流程](Upgrade-Detection-and-Test-Workflow.md)，操作和材料规则仍待补充。

## 15. 值得阅读的源码

建议按下面顺序阅读，始终切换到与你目标实例匹配的 tag/commit：

| 顺序 | 项目或文件 | 关注点 |
| --- | --- | --- |
| 1 | ExampleMod 的 README、`gradle.properties`、`MyMod.java` | 身份配置、代理、加载阶段 |
| 2 | ExampleMod 的 `dependencies.gradle` | 配置含义、开发依赖与反混淆 |
| 3 | GT5 的 `RecipeMaps`、`GTRecipeBuilder`、`CompressorRecipes` | 先理解最简单机器的配方 |
| 4 | GT5 的 `Materials`、`OrePrefixes`、`GTOreDictUnificator` | 材料和统一接口，避免裸 metadata |
| 5 | GT5 的 `MetaTileEntityIDs`、`MetaTileEntity`、`MTEBasicMachine` | 身份、实例与单方块处理 |
| 6 | GT5 的 `MTEElectricBlastFurnace`、StructureLib | 结构、舱室和多方块完整流程 |
| 7 | 目标基类使用的 ModularUI 或 ModularUI2 | GUI 结构、数据同步与端隔离 |
| 8 | NewHorizonsCoreMod 的配方 loader | 整合包特有的配方和进度安排 |
| 9 | ExampleMod 的 Mixin 示例；Hodgepodge、Angelica | 最后再研究高级补丁方式 |

这些入口由本次官方 README、文件树和相关源码核对得出。[^s01][^s06][^s08][^s11][^s13][^s14][^s15][^s17]

## 16. 资料来源与调研限制

### 16.1 使用资料时的优先级

**目标实例的实际版本与发布元数据 > 对应 tag 的源码/配置 > 当前模板和维护中的官方源码 > README 里的旧迁移片段 > 第三方教程。**

这是本文的证据使用原则。例如某些官方 README 仍展示旧 Gradle/JitPack 写法或旧依赖版本，不能仅因它“来自官方”就覆盖当前 starter 的真实配置。StructureLib README 的历史依赖片段与当前 GT5 的依赖声明也不完全一样。[^s09][^s14][^s20]

### 16.2 已知限制

- 官方 Wiki 的 Development 页面本次访问受到 403/连接验证限制，**未把未读取的 Wiki 内容当作论据**。它仍可作为后续人工阅读入口。
- starter 的 `master-packages` 是可更新发布资产；本文记录的是调研当日实际内容。
- 开发工具任务存在与否，以项目自己的 `tasks --all` 为准，已有仓库可能覆盖默认行为。
- 已核对目标客户端与部分核心 mod 版本，但尚未创建工程解析完整依赖，也未验证独立服务端；实例快照不能直接视为完整依赖锁或兼容性验收。
- 代码示例没有实际编译/运行；本项目下一步应建立最小工程，按[首个升级里程碑](Upgrade-Detection-and-Test-Workflow.md#7-首个里程碑与验收)推进，并执行第 11 节的环境与集成验证。第 8 节仍是通用入门示例。

### 16.3 官方来源

以下来源于 2026-09-30 读取或检查；主要结论来自项目维护者的源码、配置或发布资料。固定提交链接用于保留调研证据，动态页面用于后续查更新。

[^s01]: [GTNH ExampleMod README，固定调研提交](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/README.md)。包含 starter 要求、入门步骤、文件职责、发布与 Mixin 入口。

[^s02]: [ExampleMod gradle.properties，固定调研提交](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/gradle.properties)。核对 MC、Forge、映射、身份、Java 模式和生成版本类配置。

[^s03]: [starter 发布页](https://github.com/GTNewHorizons/ExampleMod1.7.10/releases/tag/master-packages)、[settings.gradle.kts](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/settings.gradle.kts)、[build.gradle.kts](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/build.gradle.kts)、[Wrapper 配置](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/gradle/wrapper/gradle-wrapper.properties)、[.java-version](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/.java-version)。本次还直接检查了发布的 starter ZIP 内容。

[^s04]: [GTNHGradle 2.0.33 的 ToolchainModule](https://github.com/GTNewHorizons/GTNHGradle/blob/2.0.33/src/main/java/com/gtnewhorizons/gtnhgradle/modules/ToolchainModule.java)。核对 Jabel 工具链 17、`--release 8` 和其他编译模式。

[^s05]: [GTNHGradle ModernJavaModule，固定调研提交](https://github.com/GTNewHorizons/GTNHGradle/blob/04d5d0f931b569497b00e493a0c9a9f606bd2f60/src/main/java/com/gtnewhorizons/gtnhgradle/modules/ModernJavaModule.java)。核对现代 Java 运行任务和运行依赖支持。

[^s06]: [ExampleMod dependencies.gradle，固定调研提交](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/dependencies.gradle)。依赖配置及 `rfg.deobf(...)` 的定义。

[^s07]: [GTNHGradle README](https://github.com/GTNewHorizons/GTNHGradle/blob/04d5d0f931b569497b00e493a0c9a9f606bd2f60/README.MD)。构建模块、属性帮助、Git 版本模块说明。

[^s08]: [ExampleMod MyMod.java](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/6453dec5f5f534e604887d3505ddf7125889c6f9/src/main/java/com/myname/mymodid/MyMod.java)。官方 FML 入口、代理和生命周期示例。

[^s09]: [GT5-Unofficial dependencies.gradle，固定调研提交](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/dependencies.gradle)。实际 GTNH 依赖与 ModularUI 两套库；不应直接当作旧整合包的版本清单。

[^s10]: [GT5-Unofficial README，固定调研提交](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/README.md)。GTNH 分支说明、构建/贡献和许可证声明。

[^s11]: [GT5 5.09.54.183 的 RecipeMaps](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/recipe/RecipeMaps.java)、[GTRecipeBuilder](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/util/GTRecipeBuilder.java)、[GTValues](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/enums/GTValues.java)、[TierEU](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/enums/TierEU.java)，以及[调研提交的 CompressorRecipes](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/src/main/java/gregtech/loaders/postload/recipes/CompressorRecipes.java)。核对配方 API、时间单位、电压常量和材料统一用法。

[^s12]: [MinecraftForge FML 1.7.10 的 Mod 注解](https://github.com/MinecraftForge/FML/blob/1.7.10/src/main/java/cpw/mods/fml/common/Mod.java)、[SidedProxy](https://github.com/MinecraftForge/FML/blob/1.7.10/src/main/java/cpw/mods/fml/common/SidedProxy.java)。运行依赖和客户端/服务端代理原始 API。

[^s13]: [MetaTileEntity](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/src/main/java/gregtech/api/metatileentity/MetaTileEntity.java)、[MetaTileEntityIDs](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/src/main/java/gregtech/api/enums/MetaTileEntityIDs.java)、[MTEBasicMachine](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/src/main/java/gregtech/api/metatileentity/implementations/MTEBasicMachine.java)、[MTEExtendedPowerMultiBlockBase](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/src/main/java/gregtech/api/metatileentity/implementations/MTEExtendedPowerMultiBlockBase.java)、[MTEElectricBlastFurnace](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5250820c5533582254f18f549503df1b9327e540/src/main/java/gregtech/common/tileentities/machines/multi/MTEElectricBlastFurnace.java)。机器注册阶段、ID 约束及源码入口。

[^s14]: [StructureLib 官方仓库](https://github.com/GTNewHorizons/StructureLib)。结构库说明；README 中的历史依赖片段应与目标工程实际配置交叉核对。

[^s15]: [ModularUI2 官方仓库](https://github.com/GTNewHorizons/ModularUI2)。GUI、同步和 NEI 集成说明。

[^s16]: [lwjgl3ify README](https://github.com/GTNewHorizons/lwjgl3ify/blob/master/README.MD)。现代 Java/LWJGL3、RFB、客户端/服务端启动及不同代际参数说明。

[^s17]: [NewHorizonsCoreMod 官方仓库](https://github.com/GTNewHorizons/NewHorizonsCoreMod)。README 说明项目职责，配方代码位于 `src/main/java/com/dreammaster/gthandler/` 等路径。

[^s18]: [Minetweaker-Gregtech-5-Addon 官方仓库](https://github.com/GTNewHorizons/Minetweaker-Gregtech-5-Addon)、[该项目 Wiki 入口](https://github.com/GTNewHorizons/Minetweaker-Gregtech-5-Addon/wiki)。本文读取了 README；Wiki 仅提供延伸阅读入口，未以未读内容证明脚本函数签名。

[^s19]: [GTNH modpack README，固定调研提交](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack/blob/cb8bd74b9885e267bf41ebe9703112f1ce6466c4/README.md)。游戏版本、维护仓库列表、安装与贡献入口。

[^s20]: [RetroFuturaGradle 官方仓库](https://github.com/GTNewHorizons/RetroFuturaGradle)、[MCP/Forge 任务说明](https://github.com/GTNewHorizons/RetroFuturaGradle/blob/master/docs/mcp-forge.md)、[Minecraft 任务说明](https://github.com/GTNewHorizons/RetroFuturaGradle/blob/master/docs/minecraft.md)。开发/重混淆任务、JAR classifier、运行环境和旧 ForgeGradle 替代定位。

[^s21]: [2026-09-30 nightly 发布](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack/releases/tag/2.9.0-nightly-2026-09-30)。本次还读取了 GitHub `releases/latest` API 的 tag 和 prerelease 字段；此处不据其推断稳定版。

[^s22]: [GTNH 官方 Maven 浏览入口](https://nexus.gtnewhorizons.com/#browse/browse:releases)、[GT5-Unofficial Maven 元数据](https://nexus.gtnewhorizons.com/repository/releases/com/github/GTNewHorizons/GT5-Unofficial/maven-metadata.xml)。本次核对版本存在，并对 `5.09.54.183` 的 `-dev.jar` 执行 HEAD 请求。

延伸阅读：[GTNH Development Wiki](https://wiki.gtnewhorizons.com/wiki/Development)。本次访问受限，正文未引用其中未读取的内容。
