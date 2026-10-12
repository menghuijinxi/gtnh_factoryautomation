# 共用 mod 自动同步：安装与使用

当前版本：服务端 `singleport-http-probe-0.3.0.jar`，Windows x64 更新器 `gtnh-mod-sync-0.1.6.exe`。0.3.0 保留 0.2.0 的更新协议，新增可选同端口 HTTPS，测试方式见[探测说明](Single-Port-HTTP-Probe.md)。默认填写服务器地址、选择实例即可同步，无需填写公钥指纹。目标基线为 GTNH 2.9.0-RC-1 / Minecraft 1.7.10。更新器使用 C++20、原生 Win32 界面和 MSVC Release `/MT`，C/C++ 运行库、标准库、JSON 和 ZIP 库均静态链接；仅调用 Windows 10/11 自带系统 DLL，无需安装 VC 运行库、Qt 或其他依赖。

## 同步规则

- 服务端启动完成后，从 FML 实际加载的 JAR 和 coremod/tweaker 来源自动生成文件清单、版本、大小和 SHA-256，不需要填写固定版本表。
- 只下发两端共用 mod；HTTP 更新 mod 本身、JourneyMap Server 和已知客户端专用文件默认排除。新增服务端专用 mod 要加入排除配置。
- 缺少共用 mod 就安装；客户端版本较高、较低，或者版本文字相同但文件不同，都同步为服务器文件。文件摘要相同则跳过。
- 客户端额外 mod、客户端专用 mod 全部保留。服务器清单中删除了之前同步过的条目，也不会自动删除客户端文件。
- 按 JAR 内的 mod ID 匹配不同版本，兼容一个文件包含多个 mod、无 `mcmod.info` 的静态 `@Mod` 注解，以及 coremod/tweaker 身份。部分 ID 重叠但包含其他无关 mod 的文件会报告冲突，避免替换个人文件。
- 0.1.2 修复 UniMixins 合包升级误报冲突：0.1.19 合包含 GasStation，0.3.1 合包不再包含它；[官方 0.2.0 发布说明](https://github.com/LegacyModdingMC/UniMixins/releases/tag/0.2.0)记录了 GasStation/GasMix 的移除。仅在旧 JAR 的 `AllCore` 插件及 `parent=unimixins` 元数据确认缺失 ID 属于这两个已停用子模块，且下载的新 JAR 仍是 `AllCore` 合包时，允许整包替换。其他不匹配 ID 继续报错，并显示目标文件及未匹配 ID；单独安装的 GasStation 仍作为额外 mod 保留。
- 本版本同步 `mods/` 和 `mods/1.7.10/` 中的 JAR，安装目标统一放入 `mods/`。配置、存档、资源包、Prism 启动组件和 Java 环境不在同步范围内；玩家需要已有的目标 GTNH 客户端。

## 服务端安装

1. 停服，将旧版本移出 `mods/`，放入新的 `singleport-http-probe-0.3.0.jar`。同一 mod ID 只保留一个版本，客户端不用安装它。
2. 启动服务器。日志应包含 `HTTP probe hook installed`、`HTTP probe attached to the existing Minecraft TCP listener`，随后出现 `Common-mod update snapshot ready. TRUSTED KEY FINGERPRINT: <64位十六进制>`。清单准备期间更新接口返回 503，失败则日志记录原因并拒绝发布不完整清单。
3. 已有地址继续使用 `http://vat-n68.mutong1.com:21134`，没有新增端口。EXE 使用 `/updates/v1/manifest` 和 `/updates/v1/objects/<sha256>`，无需向玩家分发公钥指纹。

服务器在 `singleport-updates/` 自动保存密钥、发布序号、清单和按摘要保存的文件快照。**保留并备份该目录；不要公开或交给客户端 `private-key.der`。** HTTP 路由只暴露公钥、已签名清单和当前清单引用的对象，不提供任意文件访问。默认模式下，服务器重建密钥后客户端会自动接受新清单；同一服务器和密钥的旧发布序号仍会被拒绝。

每次修改服务器 mod 后，重启会按实际加载文件自动重建清单。运行中上传新 JAR 不会立即发布，以免下载版本与运行版本不一致。发布序号增长与 mod 版本高低无关：服务器正常发布较低 mod 版本时，客户端照常降级。

`config/singleporthttpprobe.cfg` 的 `updates` 分类提供：

| 配置 | 用途 |
| --- | --- |
| `excludeModIds` | 按 mod ID 排除服务端或客户端专用 JAR；一个 JAR 含排除 ID 时整个文件不下发 |
| `excludeFilePrefixes` | 按文件名前缀补充端类型例外，忽略大小写 |
| `downloadBytesPerSecond` | 单个下载限速，默认 2 MiB/s，可设 64 KiB/s～16 MiB/s |

配置生成时已经带 GTNH 2.9.0-RC-1 的已知端类型例外，不固定版本号。Forge 1.7.10 无法可靠自动判断任意第三方 mod 的端类型，服主新增纯服务端 mod 时需要补充排除项。磁盘 IO 使用两个工作线程、长度为 8 的等待队列；满队列返回 503。文件流式下载，不占用服务器 tick 线程。快照对象暂不自动清理，长期多次发布需留意服务器磁盘空间。

## 客户端界面

把 EXE 放在可写目录中，双击打开；填写服务器地址，选择 Prism 实例目录或其中的 `.minecraft` 即可。

- **检查差异**：读取清单和本地身份，只报告待同步项，不替换 mod。
- **同步共用 mod**：下载、校验、备份和安装，完成后可手动启动 Prism。
- **同步并启动**：完成其他 mod 的同步后，即使个别 mod 因杀毒拦截被跳过，仍调用填写的 Prism 程序和实例 ID；其他失败不发起启动。选择标准 Prism 实例目录时会尝试自动填入程序路径和目录名作为实例 ID。

设置保存在 EXE 旁的 `updater.json`。可以把随包的 `updater.example.json` 复制为这个名字再填写；JSON 路径使用 `/` 或转义的 `\\`。首次验证使用独立测试实例，游戏完全关闭后同步。

## Prism 每次启动前同步

在**目标实例**的“编辑 → 设置 → 自定义命令”启用覆盖设置。假定 EXE 放在 `D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.6.exe`，其旁 `updater.json` 已设置服务器地址，启动前命令填写：

```text
"D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.6.exe" --prelaunch --game-dir "$INST_MC_DIR"
```

每次启动前自动更新只需上述启动前命令，**包装命令可以留空**；留空时 Prism 直接启动 Java，仍会执行启动前同步。

若希望游戏运行期间持续持有实例锁，可选填写包装命令。下面的测试实例路径须替换为实际游戏目录，Windows 手写路径统一使用 `/`：

```text
"D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.6.exe" --wrap --game-dir "D:/Game/PrismLauncher/instances/GTNH_SYNC_TEST/.minecraft" --
```

包装命令末尾的 `--` 要保留，Prism 会追加 Java 程序及参数。更新器传递 Java 的标准输入输出和退出码，并持有实例锁直到子进程结束；包装器被强制停止时，也会停止它启动的游戏进程。安装此包装命令后，同一个实例在游戏运行期间不能被第二个更新器修改。

Windows 下 Prism 11.1.0 把 `$INST_DIR` 和 `$INST_MC_DIR` 展开为带反斜杠的本地路径；包装命令先替换变量，再解析引号内的转义字符。因此即便填写 `"$INST_DIR/gtnh-mod-sync-0.1.6.exe"`、没有手写反斜杠，展开后也可能变成 `D:GameMC...` 并报告 `The wrapper command ... couldn't be found`。此版本的可选包装命令应使用上述手写绝对路径和 `/`，或者直接留空。启动前命令使用另一套解析器，可以保留引用后的实例变量。依据：[11.1.0 路径变量](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.0/launcher/minecraft/MinecraftInstance.cpp#L599)、[命令解析器](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.0/launcher/Commandline.cpp#L45)、[包装启动流程](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.0/launcher/minecraft/launch/LauncherPartLaunch.cpp#L122)、[启动前命令](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.0/launcher/launch/steps/PreLaunchCommand.cpp#L45)。

`--prelaunch` 始终只同步并返回，即使配置文件里填了 Prism 路径，也不会递归启动另一个 Prism。返回 0 后等待中的 Prism 继续启动，非零退出码会停止本次启动。从 0.1.5 起，对 Windows 明确报告的病毒拦截或删除（225/226）只跳过被拦截的 mod、记录警告并继续下载、校验和安装其他 mod；其余项完成且没有未完成安装事务后返回 0。0.1.6 会缓存这些拦截，后续启动直接跳过相同服务器、相同 SHA-256 的文件，避免反复下载。服务器离线、清单或文件校验失败、冲突或普通文件占用仍返回 1。

还会检查 JAR 和游戏日志的占用作为补充；通过其他启动入口绕开包装命令时，不能把文件占用检查当成完整的进程检测保证。

Prism 变量和包装机制依据：[官方自定义命令文档](https://prismlauncher.org/wiki/help-pages/custom-commands/)、[11.1.1 包装启动源码](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/launch/LauncherPartLaunch.cpp)。启动前命令在 Prism 读取启动元数据之后执行，首版适用于共用 mod 同步；完整整合包、Java 或 Forge 基线迁移应另行进行。

服务器清单声明的基线是 GTNH 2.9.0-RC-1。GTNH 2.7.3 实例即使完成共用 mod 同步，其客户端专用 mod、配置、Forge 和 lwjgl3ify 启动组件也不会随之迁移，不能据此认为已经升级成完整 RC-1 客户端。连接 RC-1 服务器应使用对应的 RC-1 客户端测试副本。命令中的服务器地址只填写普通 URL，例如 `http://vat-n68.mutong1.com:21134`，不要复制 Markdown 的 `[文字](链接)` 格式。

## 命令行

以下为 PowerShell 示例，用自己的测试实例替换路径：

```powershell
& 'D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.6.exe' --check `
  --server 'http://vat-n68.mutong1.com:21134' `
  --instance 'D:/Game/PrismLauncher/instances/GTNH_SYNC_TEST'
```

将 `--check` 改成 `--sync` 执行同步。加上 `--prism 'D:/Game/PrismLauncher/prismlauncher.exe' --instance-id 'GTNH_SYNC_TEST'`，成功后请求 Prism 启动该实例。`--config <路径>` 可指定其他配置文件；`--inventory --instance <路径>` 只读输出本地 JAR 身份和摘要。

`--retry-blocked` 配合 `--sync` 或 `--prelaunch` 使用，清除当前服务器的拦截缓存并重试。例如可在 Prism 启动前命令末尾临时添加一次该参数，重试后移除；若持续保留，每次启动都会再次尝试被拦截的文件。

## 失败与恢复

0.1.5 为每个待同步项打印原因、直接下载链接、手动保存路径和预期 SHA-256。`replaces 0 local JARs` 表示扫描没有发现提供对应 mod ID 的本地 JAR，可能原本缺失或已被隔离；同一版本文本不保证文件摘要相同，是否同步仍以 mod 身份及 SHA-256 为准。扫描范围是 `mods/` 与 `mods/1.7.10/` 中启用的 `.jar` 文件。

文件读取失败显示目标 mod、暂存文件路径、Windows 错误码和系统说明。哈希读取遇到短暂共享冲突会在两秒内重试；系统明确报告病毒拦截或删除（225/226）时，只把被拦截的 mod 从本轮安装列表中排除，继续处理其他 mod，并打印该项的手动下载信息。跳过项保留原有 JAR（若尚未被安全软件隔离）。其他待安装文件全部校验通过后才进入安装事务；若安装中才发生拦截，先完整回滚，再跳过该 mod 并重新安装剩余项。其他错误和未完成事务仍阻止启动。

剩余更新完成后返回 0，Prism 继续启动；日志汇总实际安装数和跳过数。发布序号与摘要仍记录用于防止重放，状态中的 `complete: false` 和 `skippedMods` 标明存在跳过项；用户可按打印链接自行下载处理。缺失或版本未对齐的 mod 仍可能导致 Forge 加载或入服失败。

0.1.6 在游戏目录的 `.gtnh-mod-sync/antivirus-cache.json` 中按服务器地址和 SHA-256 保存拦截记录，确认拦截后立即写入，即使其他更新随后失败也能保留。下次启动仍校验服务器清单，但命中缓存的文件不再下载，也不妨碍其他 mod 更新；日志会显示 `cached antivirus block` 并继续提供手动下载链接。服务器发布的新文件摘要发生变化时自动重新尝试，单纯改名或发布序号增加不会重下相同内容。普通权限、网络、文件占用和校验错误不会记为杀毒拦截。

升级后可以从 0.1.5 的 `state.json` 复用跳过记录，条件是服务器地址和本次已验证清单的摘要都相同。读取已有本地 JAR 时收到 225/226，也会在下载前排除可对应的 mod；对尚未下载且没有拦截记录的新文件，仍须在首次读取或安装时获得系统错误才能判断。

手动恢复的本地 JAR 若通过 mod 身份和服务器文件摘要校验，程序会自动清除对应缓存。需要主动重试时使用 `--retry-blocked`，或在游戏关闭后仅删除 `antivirus-cache.json`；不要为清理缓存删除整个 `.gtnh-mod-sync` 目录。缓存无法读取或保存时会打印警告，可能在下次启动重新尝试下载。

上述处理适用于更新器能够收到的文件拦截错误。如果安全软件直接终止或隔离更新器 EXE，进程无法执行异常处理，也无法自行返回成功退出码。

2026-10-12 在独立的 RC-1 mod 测试副本上复现 `Downloading gtnhextlib-1.0.4.jar...` 后的 `Cannot hash JAR`：Windows Defender 检测名为 `Trojan:Win32/Egairtigado!rfn`。服务器清单中该文件的大小为 25359661 字节、SHA-256 为 `6e045733f8c4ce89f8a3844470096cc800fd4b848d9e7e5c37e22866e5f61cb7`，与 [GTNHExtLib 官方 1.0.4 发行](https://github.com/GTNewHorizons/GTNHExtLib/releases/tag/1.0.4)的 GitHub 资产摘要一致；受拦截的本地暂存文件无法独立完成哈希核对。GTNH 维护者在 [#26655](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack/issues/26655)将该类检测认定为误报并提交微软。先在 Windows 安全中心的“病毒和威胁防护 → 保护更新”更新检测定义，再查看“保护历史记录”核对具体文件；若仍拦截，是否信任并允许这一已核对来源的文件由用户决定。更新器不修改安全软件设置，单纯重试同步可能再次被拦截。

所有下载先放入游戏目录 `.gtnh-mod-sync/stage/`，验证签名、文件大小、SHA-256 和 JAR 身份后才开始替换。0.1.6 的暂存文件按 SHA-256 命名，避免缓存跳过造成下载顺序变化后，把旧的拦截文件误用于另一个 mod；旧版未完成事务仍可恢复。普通下载中断或校验失败不改变已安装 mod；杀毒拦截仅跳过对应项，其他项继续安装。重试会复用完整且校验通过的暂存文件，未完成文件重新下载。

替换前把原 JAR 移入 `.gtnh-mod-sync/backup/`，记录 `transaction.json`。安装失败立即恢复；进程被杀后，下次同步先回滚未完成事务，再重新检查。包装命令遇到未完成事务会拒绝启动。备份保留最近一轮替换文件；后续同步可能覆盖旧备份。不要在游戏运行或事务未完成时手动删除这个工作目录。

清单签名和文件 SHA-256 由程序自动校验。默认信任填写的服务器地址，不核对发布者身份；需要严格身份校验时，可选择在配置文件填写 `fingerprint` 或使用 `--fingerprint <64位指纹>`，不影响默认使用流程。HTTP 上的文件是公开传输，不包含账号或世界数据；0.3.0 的 HTTPS 主页及状态已通过本地与公网测试证书校验，正式证书与 AE 网页操作仍待配置或实现。自签探测证书只用于测试，更新器继续使用原来的 HTTP 地址。

## 构建与验证

```powershell
./scripts/build-client-sync.ps1
```

先离线构建 C++ 更新器、运行 CTest 并检查交付 EXE 的 DLL 导入，再使用 Java 25 执行 Java 格式检查、协议测试、跨语言测试和服务端 JAR 构建。产物位于 `build/libs/`，交付包为 `gtnh-client-sync-0.1.6.zip`。编译需要 VS 2022 C++ 工具链；运行 EXE 不需要这个工具链。构建脚本核对交付文件与编译输出的 SHA-256，拒绝 VC/UCRT、其他外部 DLL 及延迟导入，仅允许已列出的 Windows 系统 DLL；审计证据保存在 `build/updater/dependencies.txt`、`pe-headers.txt` 和 `link-audit.json`。

已验证无需配置指纹的真实回环 TCP 同步、服务器重建密钥后自动继续同步、可选指纹校验、签名互通、缺失补齐、升降级、额外 mod 保留、清单删项保留、错误签名／文件摘要及同一发布者旧发布拒绝、事务回滚和恢复自身中断、包装命令管道与退出码、游戏运行锁、原 Minecraft TCP 管线，以及本机 246 个 GTNH JAR 的两端身份／摘要一致性。发行 EXE 导入只有 Windows 系统 DLL。

0.1.5 回归覆盖 225/226 只跳过单个 mod、普通文件错误仍失败、有未完成事务时拒绝跳过；暂存索引不连续时正确安装两侧文件、保留跳过项旧 JAR，以及安装中失败的回滚和剩余项重试。独立 RC-1 测试副本从公网下载时，Defender 实际拦截 GTNHExtLib 1.0.4（Windows 225），更新器跳过该项，安装 FactoryAutomation 0.8.5-dev 与 WorldEdit v0.0.10，两个文件摘要与清单一致，原有 JAR 路径和摘要保持一致，退出码为 0 且没有遗留事务；再次检查只剩 GTNHExtLib 待同步。CTest 与 5 项 Java/C++ 联测通过；交付 EXE 导入仍为 8 个系统 DLL，无 VC/UCRT 动态运行库和延迟导入。

0.1.6 的 CTest 和 6 项更新协议／Java-C++ 联测通过。新增回归让已缓存文件在服务器返回 404，确认两次启动均不请求该文件、其他 mod 仍安装；覆盖旧状态迁移、主动重试、手动恢复清缓存、摘要变化重新下载、不同服务器隔离及损坏缓存处理。还验证了旧暂存文件被独占时，新下载按摘要暂存仍正常安装，安装中断可回滚并复用文件。公网独立副本实测：从 0.1.5 迁移直接跳过下载，耗时 2.46 秒；强制重试遇到实际 Defender 225 后写入缓存，耗时 14.99 秒；随后一次命中缓存耗时 1.92 秒，未发生下载，三次均退出 0，原有 JAR 摘要不变且没有遗留事务。最终交付 EXE 再测缓存命中耗时 2.05 秒，无下载、退出 0。时间仅为本次测试结果。交付 EXE 再次通过系统 DLL 导入审计。

0.1.2 回归验证包含合包子模块退役、无父模块信息或混入其他 ID 时拒绝、单独 GasStation 保留、TCP 合包升级与降级、替换包缺少 AllCore 时保持旧文件，以及官方 UniMixins 0.1.19 JAR 对公网 0.3.1 清单的只读检查。没有将 2.7.3 日常实例迁移为 RC-1。

尚待安装新版后的托管服务器下载验收，以及独立 GTNH 实例完整启动和入服验证；本次没有更新日常实例、启动其游戏或修改世界。
