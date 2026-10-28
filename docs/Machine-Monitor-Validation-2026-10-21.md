# 工厂监视电脑首版验证记录

实机验证日期：2026-10-21；版本编号于 2026-10-22 更正为 `0.9.62-machine-monitor-block.1`。下方 2026-10-21 记录中的 `0.10.0`／`0.10.1` 是当时实际测试包的误编号，保留原文件名及哈希用于追溯。使用说明：[Machine-Monitor-First-Version.md](Machine-Monitor-First-Version.md)。范围与待办：[实施清单](Machine-Monitor-and-Production-Implementation-Plan.md)。

## 2026-10-22 版本编号更正

项目上一版为 `0.9.60-compressor-routing.1`，监视电脑初版与方块补充应继续使用 `0.9.61`、`0.9.62`，此前自行改用 `0.10.x` 未沿用现有序列。构建脚本、游戏验证脚本默认值和当前使用说明现已统一为 `0.9.62-machine-monitor-block.1`。

更正后的发行包：[factoryautomation-0.9.62-machine-monitor-block.1.jar](../build/libs/factoryautomation-0.9.62-machine-monitor-block.1.jar)，1,508,884 字节。SHA-256：`04DDD2F99774802A85CF928DD9AE417C9EB8FBEBEF221E53864274A95DCDB506`。

重新执行 `./scripts/build.ps1 -Tasks @('build', '--offline')`，并将新旧发行 JAR 的 588 个条目逐项比对。只有 `mcmod.info`、`Tags.class` 和 `FactoryAutomation.class` 的版本字符串变化；其余代码和资源完全一致。`mcmod.info` 与生成版本常量均为 `0.9.62-machine-monitor-block.1`，484 个 class 仍为 major 52。比对证据：[artifact-verification.json](../build/verification/monitor-version-correction-20261022/artifact-verification.json)。本次编号修正复用下方 66 项实机结果，未重新运行完整游戏。

## 2026-10-21 方块版实机基线（原误编号）

发行文件：[factoryautomation-0.10.1-machine-monitor-block.1.jar](../build/libs/factoryautomation-0.10.1-machine-monitor-block.1.jar)，1,508,874 字节。SHA-256：`A1279A221012D0EA41C0190BBD5D88DA171A8A3D2292449A57D14753A0E2D6CD`。主 JAR 内 484 个 class 全部为 Java 8 字节码（major 52）。

沿用下方完整构建命令，构建、Spotless、Checkstyle、主模块 876 项及网页侧 110 项回归测试全部通过。新增 `MonitorBlock` 与不 ticking 的 `TileMonitor`，原生容器按入口绑定手持栈或实际放置实体，查询仍按当前查看者授权。

完整整合包再次运行：[machine-monitor-20261021-123944](../build/verification/machine-monitor-20261021-123944)，[66 项全部通过](../build/verification/machine-monitor-20261021-123944/complete.txt)。在原 49 项基础上，增加 17 项检查：

- 原生合成管理器一比一双向转换手持版与方块版。
- 真实 `ItemBlock` 放置、朝向、非 ticking 实体及原生 NBT 注册恢复。
- 空手右键打开服务端容器，实际客户端空手接收原有机器目录。
- 方块界面允许更换手中物品；手持界面仍校验原物品栏槽位。
- 超过八格后容器失效、服务端拒绝远程打开、原生玩家 tick 自动关闭界面。
- 普通掉落列表为一个可转换的方块版；原地拆除并放回新电脑后，旧会话失效且自动关闭。

已检查实际方块入口截图，复用界面的布局和数据正常。测试 JAR 副本与发行产物 SHA-256 一致；原测试 mod、TST 配置字节已恢复，临时探针已移出 mods。日常游玩实例未修改。上述检查不扩大后文的机器加工兼容范围。

![空手打开方块监视电脑](../build/verification/machine-monitor-20261021-123944/screenshots/03-block-monitor.png)

## 初版构建结果

```powershell
./scripts/build.ps1 -Tasks @('spotlessApply', 'testPortProbe', 'build', 'monitorGameJar', '-I', 'scripts/research/monitor-game.init.gradle', '--offline')
```

构建、格式与 Checkstyle 均通过。Gradle 和测试运行时为 Microsoft OpenJDK 25.0.1；编译保留模板 Jabel／Java 17 工具链及 Java 8 API 和字节码目标。发行 JAR 内 482 个 class 的 major version 全部为 52。确认原生 GUI、本地名称搜索和拼音词典实际包含在主 JAR 中。

| 测试集合 | 数量 | 失败／错误 |
| --- | ---: | ---: |
| 主模块 `test` | 876 | 0／0 |
| 网页侧 `testPortProbe` | 110 | 0／0 |
| 其中新增监控测试 | 12 | 0／0 |

新增测试覆盖个人／团队目录索引、休眠保存、替换与原地类型变化、个人迁入和原团队资产保留、生产与消耗独立、完整分钟边界、资源 metadata／NBT／流体身份、超出 long 的累计及恢复、历史保留、未知归属、损坏数量及未知版本禁止覆盖原检查点。

## 真实整合包结果

执行 `scripts/research/RunMonitorGameProbe.ps1`。使用独立 `modTest` 实例、Java 25、已固定的 GT `5.09.54.183` 和全套本地 GTNH 模组，启动新的 `MachineMonitorProbe-*` 测试世界；未修改日常游玩实例。主 JAR 无需可选 HTTP Probe 即可工作。

最终运行输出：[build/verification/machine-monitor-20261021-122055](../build/verification/machine-monitor-20261021-122055)。[完整 49 项通过记录](../build/verification/machine-monitor-20261021-122055/complete.txt)。

| 场景 | 结果 |
| --- | --- |
| 自动发现已经初始化的 GT 方块实体 | 通过 |
| 原生电力单方块真实扣料，准备产物不记生产，完成输出只计一次 | 通过 |
| 蒸汽研磨机重写配方由自动 tick 调用时的扣料 | 通过 |
| 共同多方块真实输入总线扣料与输出事务提交，并核对真实输出库存 | 通过 |
| `ParallelHelper` 不消耗模拟排除，`SingleRecipeCheck` 锁定路径计入真实扣料 | 通过 |
| 输出总线满仓，未接收的余量不产生可用产量 | 通过 |
| 真实输入仓流体扣量、共同完成方法向输出仓提交流体，与 1,000 mB 库存变化逐项核对 | 通过 |
| 实际 GT 实体 NBT 保存 UUID，同坐标读取保留，复制到新坐标重新分配 | 通过 |
| 原生查询按个人／团队范围隔离 | 通过 |
| ServerUtilities 真正退队后立即使用个人权限；加入另一队仅迁入个人资产；原队机器及历史不进入新队 | 通过 |
| 真实容器与客户端数据包打开机器目录、选中详情、切换统计页 | 通过 |
| 库存明确标为未覆盖；原生保存恢复账本、资产身份和初始休眠状态 | 通过 |

这些场景中监控诊断失败数为 0。多方块测试使用临时注册的结构夹具，输入总线、输入／输出仓、配方、共同完成与输出事务来自真实 GT。该夹具不用于证明所有多方块子类及实际结构都已覆盖。

测试脚本复用了现有验证流程中的 MCLib 同版本包顺序修正，并临时关闭测试副本的 TST Mega Crafting Center，避开既有空配方启动问题。最终确认原 TST 配置的 SHA-256 完全恢复、临时探针已移出 mods、原 `factoryautomation-0.9.50-factory-terminal.1.jar` 已恢复。

## 界面检查

在真实 960×540 窗口、实际 GUI 缩放下检查两页：名称、状态、数量、详情和按钮布局正常。小窗口以同行摘要显示状态／计数，悬停提供完整坐标或精确数量；统计不足一分钟时显示“等待完整分钟数据”。

![机器目录](../build/verification/machine-monitor-20261021-122055/screenshots/01-machines.png)

![生产统计](../build/verification/machine-monitor-20261021-122055/screenshots/02-production.png)

## 发行产物

- 文件：[factoryautomation-0.10.0-machine-monitor.1.jar](../build/libs/factoryautomation-0.10.0-machine-monitor.1.jar)。
- SHA-256：`730100BCF92C6F9E9413444F82CD03D5492D1A95A1BF60936C7C5A1AF0C0C986`。
- 最终游戏测试保存的 JAR 副本与当前构建产物哈希一致。

## 仍需后续验收

完整区块真实卸载／重载与不 ticking、存档切换、各种蓝图回滚和移动工具、离线改队与打开界面时延迟包、实际 AE 网络输入的部分失败／回滚、二合一／镜像／共享输入、特殊机器子类、概率／大并行／批处理、多团队多人压力及慢详情，均不由上述 49 项检查替代。分钟／小时／长期分层历史、任意秒边界、异步分段持久化、独立库存和其他模组加工接入尚未完成。
