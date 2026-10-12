# 客户端共用 mod 版本同步方案

调研日期：2026-10-12，Asia/Hong_Kong。目标：GTNH 2.9.0-RC-1、Minecraft 1.7.10、Forge 10.13.4.1614、Java 25。

2026-10-12 已实现首版：服务端 0.2.0 自动签名发布，C++ 静态运行库 EXE 0.1.6 支持检查、同步、调用 Prism 与启动前模式；默认无需填写或核对公钥指纹，直接按服务器地址同步。安装、包装命令和验收范围见[使用说明](Client-Mod-Sync.md)。

## 已确定的功能范围

**服务器自动收集自己实际使用的两端共用 mod，提供清单和文件；C++ 独立更新 EXE 在 Prism 启动前把这些 mod 同步为服务器的实际文件。客户端允许拥有额外 mod，客户端专用 mod 不参与同步，服务端专用 mod 不下发。**

用户已选择独立 EXE 和原版 Prism 启动前命令，不开发游戏内同步按钮或定制 Prism。更新发生在游戏 JVM 启动之前，成功后 Prism 继续启动，玩家只需启动一次 GTNH。

这里的“更新”是以服务器为准的版本对齐，包含升级、降级和缺失文件补齐。不会要求客户端完整 mod 集合与服务器相等，也不会自动升级到官方最新版本。

| 客户端状态 | 同步行为 |
| --- | --- |
| 缺少服务器要求的共用 mod | 下载并安装服务器文件 |
| 共用 mod 版本低于服务器 | 替换为服务器文件 |
| 共用 mod 版本高于服务器 | 同样替换为服务器文件 |
| 版本文本相同，但文件 SHA-256 不同 | 替换为服务器文件，覆盖不同构建或修改版本 |
| 文件摘要相同 | 跳过下载和替换 |
| 客户端专用 mod | 保留，不参与同步 |
| 客户端额外 mod，服务器清单中不存在 | 保留，不因此拒绝启动 |
| 服务器专用 mod | 排除，不下发客户端 |
| 服务器不再列出之前同步过的 mod | 保留客户端文件，不因清单缺项自动删除 |

## 已核对的本机启动器

- 程序：`D:/Game/PrismLauncher/prismlauncher.exe`。
- 文件版本：`11.1.1.0`；现有 `logs/PrismLauncher-0.log` 报告版本 `11.1.1`、平台 `official`、Windows-MinGW-w64-Qt6 构建。
- 便携安装：日志报告 Portable data path，安装目录有 `portable.txt`。
- 目标实例：`instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26`，`InstanceType=OneSix`；实例目前为 `OverrideCommands=false`。
- 本次只读查看程序元数据、有限启动日志和相关实例设置，没有读取账号文件或运行启动器、游戏。

原版 Prism 已提供需要的启动前命令和 CLI。更新 EXE 与 Prism 分开构建，复用已有实例、账户登录及 Java 25 启动环境。

## C++ 单 EXE 交付

用户要求 C++ 实现，C/C++ 运行库、标准库和使用的第三方库都静态链接，运行者无需安装任何额外运行依赖。目标为 Windows 单 EXE；系统 API 使用 Windows 自带组件。

建议使用 MSVC Release `/MT`，CMake 设置 `MSVC_RUNTIME_LIBRARY=MultiThreaded`；所有第三方目标也使用相同静态运行库。GUI 使用原生 Win32，HTTP 使用系统 WinHTTP，文件摘要与签名验证可使用系统 CNG；需要的 JSON 和 ZIP 处理代码直接编入程序或链接静态库。

发行验收必须检查 EXE 导入和延迟导入，确认不依赖 `VCRUNTIME`、`MSVCP` 或其他随程序分发的第三方 DLL，并在没有额外运行库的 Windows 环境运行。静态链接应用库不意味着把 Windows 内核和系统 DLL 装入 EXE；交付目标是 Windows 自带组件之外没有额外安装项。

依据：[微软运行库选项](https://learn.microsoft.com/en-us/cpp/build/reference/md-mt-ld-use-run-time-library?view=msvc-170)、[CMake 运行库属性](https://cmake.org/cmake/help/latest/prop_tgt/MSVC_RUNTIME_LIBRARY.html)。

## 服务器自动收集规则

1. 服务端启动完成后读取已加载 mod 的来源文件，扫描实际参与加载的 `mods` 和版本子目录，补充 coremod、tweaker 等源文件。
2. 按来源 JAR 去重，记录文件名、包含的 mod ID 和版本、大小、SHA-256。一个 JAR 包含多个 mod ID 时只发布一次。
3. 排除服务端专用文件和关闭的文件，形成两端共用文件清单。版本、文件名和摘要来自服务器实际文件，不来自固定发行版本表。
4. 将文件复制为按摘要索引的不可变对象；全部对象准备好后才发布完整清单。
5. 服务器增删或替换 mod 并重启后自动生成新清单。游戏仍运行时向磁盘上传新 JAR，不应立即把它宣称为当前已加载的服务器版本。

不要求管理员逐个填写完整 mod 或版本清单。端类型识别使用已有资料和少量例外规则：优先使用固定 GTNH 基线的端类型资料；已知服务端专用 mod 和更新服务自身自动排除；其他新增 mod 默认按共用文件收集，管理员可以按 mod ID 或文件身份设置服务端专用排除项。排除规则只解决端类型，不固定同步版本。

Forge 1.7.10 的 `mcmod.info` 没有对所有 mod 都可靠的统一端类型字段；`acceptableRemoteVersions="*"` 也不等于服务端专用。因此不能承诺仅靠通用反射或字符串判断就准确识别任意第三方 mod。自动扫描实际文件和维护少量端类型例外是两个不同问题。

本地依据：`build/rfg/minecraft-src/java/cpw/mods/fml/common/ModMetadata.java`、`MetadataCollection.java`、`Loader.java`、`discovery/ModDiscoverer.java`。

## GTNH 两端文件差异的核对

已读取官方 DreamAssemblerXXL 的 `2.9.0-RC-1` 发布清单。按 mod 项统计：213 项 `BOTH`、1 项 `BOTH_JAVA9`、27 项 `CLIENT`、1 项 `SERVER`。这是发布条目数量，不是实际服务器 JAR 审计。

两端共用例子包括 GregTech、AE2、GTNHLib、NewHorizonsCoreMod、StructureLib、Hodgepodge、ServerUtilities、NEI 和 Waila。界面型名称不意味着客户端专用，应按实际端类型处理。

客户端专用例子包括 Angelica、JourneyMap 客户端、BetterLoadingScreen、Custom Main Menu、MouseTweaks、Controlling 和 CraftPresence，它们不需要从服务器补齐或删除。官方清单还单独列出 JourneyMap Server 1.0.5 为服务端专用，不能拿它覆盖 JourneyMap 客户端 5.2.23-fairplay。当前 HTTP 更新服务自身也不需要客户端安装。

`lwjgl3ify` 的 mod JAR 列为现代 Java 两端共用，但两端的启动配置及附加启动组件需要分别处理。首版只同步可适用的 mod 文件，基线的 Prism `mmc-pack.json`、`patches/`、Java 配置与库仍由已有客户端实例提供。

官方组装器按端类型筛选后，从同一 mod 版本制品中取得源 JAR，所以大多数共用 mod 无需另做客户端制品。用户服务器后续升级到其他 mod 版本时，仍以服务器实际文件为准，不把官方清单中的版本号当成允许版本白名单。

依据：[固定快照的 RC-1 发布清单](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/c1d78cdc79ea97ef8ec0ffa1c63319830c6a326b/releases/manifests/2.9.0-RC-1.json)、[官方组装器](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/c1d78cdc79ea97ef8ec0ffa1c63319830c6a326b/src/daxxl/assembler/platforms/zip_assembler.py)。

## 原版 Prism 接入更新 EXE

官方已经提供实例自定义命令，含启动前命令、退出后命令及实例路径变量。当前 11.1.1 源码的启动顺序为：

```text
读取实例启动元数据、检查 Java
→ 执行并等待启动前命令
→ 准备启动依赖
→ 扫描 mod 目录
→ 启动游戏 JVM
```

启动前命令返回 `0` 时继续，非零退出码、崩溃或启动失败会令该步骤失败，停止本次启动。因此更新 EXE 可以提供两种模式：

- **启动前模式**：只检查和同步，完成后返回退出码。继续启动由已经等待的 Prism 负责，EXE 不再递归调用 Prism。
- **独立模式**：显示“检查更新／同步／同步并启动”，更新成功后通过 Prism CLI 启动选定实例。

实例可以覆盖自定义命令，以免让其他单人或测试实例意外同步到此服务器。路径应通过 Prism 提供的实例变量传递并正确引用，不能假定工作目录就是实例根目录；11.1.1 实际将该命令的工作目录设为游戏目录。

自动更新由启动前命令完成，包装命令可留空。可选包装器仅用于游戏运行期间持续持有实例锁。Windows 下 Prism 11.1.0 的包装命令先展开带反斜杠的实例路径变量，再解析引号内转义；这与启动前命令使用的解析器不同。因此可选包装命令使用手写的 `/` 绝对路径，具体说明见[使用说明](Client-Mod-Sync.md)。

首版启动前模式同步服务器清单中的 **两端共用 mod**。Prism 在该步骤之前已经读取启动元数据和检查 Java；直接在这里改写 `mmc-pack.json`、`patches/`、Java 路径或其他启动组件，不能保证本次启动重新读取。完整 GTNH 基线迁移需单独设计。

源码顺序已确认，但还没有把 EXE 接入目标实例执行。首个实现必须在独立测试实例验证退出码处理、新 JAR 扫描、Windows 文件锁、异常退出恢复及目标 GTNH 启动。

依据：[官方自定义命令说明](https://prismlauncher.org/wiki/help-pages/custom-commands/)、[11.1.1 MinecraftInstance](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/MinecraftInstance.cpp)、[11.1.1 PreLaunchCommand](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/launch/steps/PreLaunchCommand.cpp)、[官方 CLI](https://prismlauncher.org/wiki/getting-started/command-line-interface/)。

## 服务器与更新协议

已安装到公网的 Single Port HTTP Probe 0.1.0 只提供主页和状态；本次构建的 0.2.0 已增加自动更新服务，需要服主替换 JAR 并重启。上一轮公网测试已确认 `vat-n68.mutong1.com:21134` 同时正常返回 HTTP 页面、JSON 和 Minecraft 状态；客户端更新沿用这个端口。

0.2.0 已实现以下只读接口，公网下载仍需安装新版后验收：

| 接口 | 返回内容 |
| --- | --- |
| `GET /updates/v1/manifest` | 当前已发布客户端清单、发布序号和签名 |
| `GET /updates/v1/objects/{sha256}` | 清单引用的不可变文件对象 |
| `GET /updates/v1/key` | 发布公钥与指纹，仅供可选严格身份校验使用 |

服务器按上述规则自动生成清单和对象缓存，发布目录由服务端程序维护。发布对象只包含当前可同步的共用 JAR，客户端专用文件和服务端专用文件不作为本功能的目标。

清单至少记录服务器发布身份、固定启动基线、发布序号，以及各 JAR 的相对路径、mod 身份、版本文本、字节数和 SHA-256。首版既处理原有共用 mod，也处理服务器新增的共用 mod，不只同步本项目 JAR。

当前公网只验证了 HTTP。按用户要求，0.1.5 默认信任填写的服务器地址，无需人工公钥绑定；清单签名和文件摘要自动校验，同一服务器及密钥的发布序号用于拒绝旧清单。默认模式不保证发布者身份；严格身份校验可通过配置或命令行指纹启用。**发布序号检查不能变成“客户端 mod 版本只升不降”：当前服务器清单要求较低 mod 版本时，也必须同步。** 自动发布所需私钥由服务端本地保管，不通过 HTTP 暴露。HTTPS 后续仍需独立验证。

下载采用流式处理、限额及背压，不把整个整合包读入内存，不在服务器 tick 或 Netty 事件线程执行阻塞文件操作；共享端口会共享连接与带宽资源，需要限制并发和下载速率。正在下载的旧发布文件保留至连接结束。

## 本地安装规则与首个验收范围

更新器先读取本地 JAR 身份，与服务器共用清单匹配；不能只匹配完整文件名，因为不同版本通常有不同名字。版本文本用于显示，是否需要同步以文件 SHA-256 为准，不需要比较任意 mod 的版本号大小。

按稳定的 mod ID 或已知制品身份查找本地对应文件，按整个 JAR 替换。没有 `mcmod.info` 的文件可以继续识别静态 `@Mod` 注解、已知 coremod/tweaker 身份及官方制品映射；不能根据显示名称、相似文件名或依赖列表直接删除文件。多个 mod ID 合并在同一 JAR 时，记录完整集合并去重；无法确定替换边界的部分重叠情况应报告冲突，不猜测删除。

下载到暂存区并验证待安装文件后，确认游戏未运行，取得实例更新锁并记录事务，备份同一目标 mod 的本地不同版本 JAR，再安装服务器文件。只清理这次实际替换的版本，避免重复 mod ID；服务器没有列出的其他文件全部保留。失败恢复备份或恢复未完成事务。从 0.1.5 起，对 Windows 明确报告的杀毒拦截（225/226）只跳过该 mod、打印手动下载链接，并继续下载和安装剩余项；安装阶段拦截须先完整回滚，再排除该项重试。剩余项完成且没有未完成事务后返回 0，允许启动。状态记录发布序号以及跳过项，不将部分同步标为全部完成。其他同步错误仍阻止启动。

0.1.6 在游戏目录 `.gtnh-mod-sync/antivirus-cache.json` 即时保存按服务器地址和 SHA-256 区分的拦截记录。后续启动先验证清单，命中缓存后直接排除该项，避免重复下载；文件摘要变化时重新尝试。读取已有本地文件遇到明确拦截也可在下载前跳过。暂存文件改为按摘要命名，跳过项造成下载顺序变化后也不会读写另一个 mod 的旧拦截文件；事务恢复兼容旧版数字暂存路径。可从同服务器、同清单摘要的 0.1.5 状态迁移跳过记录；手动恢复并通过身份与摘要核对会清除对应缓存，`--retry-blocked` 清除当前服务器记录后主动重试。缓存损坏或写入失败仅报告警告，不把普通错误误判为杀毒拦截。

本功能以 mod JAR 同步为范围，配置同步另行明确，不默认扩展为整个配置或客户端包镜像。清单路径限制在选定实例的 mod 目录内，并处理路径穿越、Windows 文件名规则和链接绕出目录。

首个可交付版本支持单服务器、单实例、自动扫描共用 JAR、缺失补齐、版本双向对齐、按摘要跳过、同 mod 不同版本清理、额外文件保留、静态链接 EXE、失败恢复，以及启动前模式和独立模式。

本次已在临时客户端目录完成真实 TCP 下载联测，覆盖缺失补齐、升降级、额外 mod 和清单删项保留、签名及摘要校验、旧发布拒绝、事务恢复和包装命令锁；同时只读核对本机 246 个 GTNH JAR 的 C++／Java 身份与摘要一致。更新后完整 GTNH 启动、Forge 入服和托管服务器新版下载仍需在专用实例验收，日常游玩实例没有改动。
