# 共用 mod 自动同步：安装与使用

当前版本：服务端 `singleport-http-probe-0.3.0.jar`，Windows x64 更新器 `gtnh-mod-sync-0.1.1.exe`。0.3.0 保留 0.2.0 的更新协议，新增可选同端口 HTTPS，测试方式见[探测说明](Single-Port-HTTP-Probe.md)。默认填写服务器地址、选择实例即可同步，无需填写公钥指纹。目标基线为 GTNH 2.9.0-RC-1 / Minecraft 1.7.10。更新器使用 C++20、原生 Win32 界面和 MSVC Release `/MT`，C/C++ 运行库、标准库、JSON 和 ZIP 库均静态链接；仅调用 Windows 10/11 自带系统 DLL，无需安装 VC 运行库、Qt 或其他依赖。

## 同步规则

- 服务端启动完成后，从 FML 实际加载的 JAR 和 coremod/tweaker 来源自动生成文件清单、版本、大小和 SHA-256，不需要填写固定版本表。
- 只下发两端共用 mod；HTTP 更新 mod 本身、JourneyMap Server 和已知客户端专用文件默认排除。新增服务端专用 mod 要加入排除配置。
- 缺少共用 mod 就安装；客户端版本较高、较低，或者版本文字相同但文件不同，都同步为服务器文件。文件摘要相同则跳过。
- 客户端额外 mod、客户端专用 mod 全部保留。服务器清单中删除了之前同步过的条目，也不会自动删除客户端文件。
- 按 JAR 内的 mod ID 匹配不同版本，兼容一个文件包含多个 mod、无 `mcmod.info` 的静态 `@Mod` 注解，以及 coremod/tweaker 身份。部分 ID 重叠但包含其他无关 mod 的文件会报告冲突，避免替换个人文件。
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
- **同步并启动**：同步成功后调用填写的 Prism 程序和实例 ID；失败时不发起启动。选择标准 Prism 实例目录时会尝试自动填入程序路径和目录名作为实例 ID。

设置保存在 EXE 旁的 `updater.json`。可以把随包的 `updater.example.json` 复制为这个名字再填写；JSON 路径使用 `/` 或转义的 `\\`。首次验证使用独立测试实例，游戏完全关闭后同步。

## Prism 每次启动前同步

在**目标实例**的“编辑 → 设置 → 自定义命令”启用覆盖设置。假定 EXE 放在 `D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.1.exe`，其旁 `updater.json` 已设置服务器地址，启动前命令填写：

```text
"D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.1.exe" --prelaunch --game-dir "$INST_MC_DIR"
```

包装命令填写：

```text
"D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.1.exe" --wrap --game-dir "$INST_MC_DIR" --
```

包装命令末尾的 `--` 要保留，Prism 会追加 Java 程序及参数。更新器传递 Java 的标准输入输出和退出码，并持有实例锁直到子进程结束；包装器被强制停止时，也会停止它启动的游戏进程。安装此包装命令后，同一个实例在游戏运行期间不能被第二个更新器修改。

`--prelaunch` 始终只同步并返回，即使配置文件里填了 Prism 路径，也不会递归启动另一个 Prism。返回 0 后等待中的 Prism 继续启动，非零退出码会停止本次启动。服务器离线、清单或文件校验失败、冲突或文件被占用都返回 1。网络检查失败时，本版本默认停止启动。

还会检查 JAR 和游戏日志的占用作为补充；通过其他启动入口绕开包装命令时，不能把文件占用检查当成完整的进程检测保证。

Prism 变量和包装机制依据：[官方自定义命令文档](https://prismlauncher.org/wiki/help-pages/custom-commands/)、[11.1.1 包装启动源码](https://github.com/PrismLauncher/PrismLauncher/blob/11.1.1/launcher/minecraft/launch/LauncherPartLaunch.cpp)。启动前命令在 Prism 读取启动元数据之后执行，首版适用于共用 mod 同步；完整整合包、Java 或 Forge 基线迁移应另行进行。

## 命令行

以下为 PowerShell 示例，用自己的测试实例替换路径：

```powershell
& 'D:/Tools/GTNHModSync/gtnh-mod-sync-0.1.1.exe' --check `
  --server 'http://vat-n68.mutong1.com:21134' `
  --instance 'D:/Game/PrismLauncher/instances/GTNH_SYNC_TEST'
```

将 `--check` 改成 `--sync` 执行同步。加上 `--prism 'D:/Game/PrismLauncher/prismlauncher.exe' --instance-id 'GTNH_SYNC_TEST'`，成功后请求 Prism 启动该实例。`--config <路径>` 可指定其他配置文件；`--inventory --instance <路径>` 只读输出本地 JAR 身份和摘要。

## 失败与恢复

所有下载先放入游戏目录 `.gtnh-mod-sync/stage/`，验证签名、文件大小、SHA-256 和 JAR 身份后才开始替换。下载中断或校验失败不改变已安装 mod；重试会复用完整且校验通过的暂存文件，未完成文件重新下载。

替换前把原 JAR 移入 `.gtnh-mod-sync/backup/`，记录 `transaction.json`。安装失败立即恢复；进程被杀后，下次同步先回滚未完成事务，再重新检查。包装命令遇到未完成事务会拒绝启动。备份保留最近一轮替换文件；后续同步可能覆盖旧备份。不要在游戏运行或事务未完成时手动删除这个工作目录。

清单签名和文件 SHA-256 由程序自动校验。默认信任填写的服务器地址，不核对发布者身份；需要严格身份校验时，可选择在配置文件填写 `fingerprint` 或使用 `--fingerprint <64位指纹>`，不影响默认使用流程。HTTP 上的文件是公开传输，不包含账号或世界数据；0.3.0 的 HTTPS 主页及状态已通过本地与公网测试证书校验，正式证书与 AE 网页操作仍待配置或实现。自签探测证书只用于测试，更新器继续使用原来的 HTTP 地址。

## 构建与验证

```powershell
./scripts/build-client-sync.ps1
```

先离线构建 C++ 更新器、运行 CTest 并检查 DLL 导入，再使用 Java 25 执行 Java 格式检查、协议测试、跨语言测试和服务端 JAR 构建。产物位于 `build/libs/`，交付包为 `gtnh-client-sync-0.1.1.zip`。编译需要 VS 2022 C++ 工具链；运行 EXE 不需要这个工具链。

已验证无需配置指纹的真实回环 TCP 同步、服务器重建密钥后自动继续同步、可选指纹校验、签名互通、缺失补齐、升降级、额外 mod 保留、清单删项保留、错误签名／文件摘要及同一发布者旧发布拒绝、事务回滚和恢复自身中断、包装命令管道与退出码、游戏运行锁、原 Minecraft TCP 管线，以及本机 246 个 GTNH JAR 的两端身份／摘要一致性。发行 EXE 导入只有 Windows 系统 DLL。

尚待安装新版后的托管服务器下载验收，以及独立 GTNH 实例完整启动和入服验证；本次没有更新日常实例、启动其游戏或修改世界。
