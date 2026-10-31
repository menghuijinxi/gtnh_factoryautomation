# GTNH 后期基地 1% Low 帧时间调研

调研日期：2026-10-19，Asia/Hong_Kong。

> 本文保留最初的源码调研与待验证假设。最新实测已完成 2560×1440、联机 / 单人对照和逐帧时间线，见 [1440p 逐帧对照](GTNH-1440p-Client-Server-Frame-Timeline.md)；首轮 720p 诊断见 [181 维度实测](GTNH-Dimension-181-Performance-Investigation.md)。下文“尚未采样”等描述针对最初调研阶段，不代表后续实测状态。

## 1. 问题与结论

用户现场：**i9-12900K + RTX 4090，连接独立服务器，机器增多后 1% Low 下降到 30 多 FPS**。平均 FPS、分辨率、光影、帧时间曲线及视角依赖尚未提供。

目前证据最支持优先检查：**客户端区块网格反复重建、动态方块渲染，以及状态同步引发的集中工作**。这些路径能解释为何显卡很强、基地范围有限，慢帧仍然很多。尚未采集现场数据，不能把其中任何一项宣布为已确认主因。

服务器运行配方、物流和机器逻辑；客户端仍然需要处理同步、维护可视状态、生成或更新网格、执行动态渲染、提交 GPU 工作。独立服务器排除了“本地集成服务器直接抢占客户端资源”这条主要解释，但没有消除上述客户端工作。

1% Low 关注最慢一批帧。30 FPS 对应约 33.3 ms 的帧时间量级，不要求每一帧都慢；不同统计工具对 1% Low 的计算方法有所不同，也不应直接把它等同于 P99 帧时间的倒数。

## 2. 版本与本地只读核对

以本项目指定的 **GTNH 2.9.0-RC-1** 为研究基线，核对了对应版本公开源码：

| 组件 | 版本 | 核对内容 |
| --- | --- | --- |
| GregTech | 5.09.54.183 | 本地 JAR 元数据、机器状态同步、重绘入口、方块渲染器 |
| Angelica | 2.2.19 | 本地 JAR 元数据、配置、网格构建与线程回退路径 |
| Applied Energistics 2 | rv3-beta-1073-GTNH | 合成监视器渲染与缓存 |
| Hodgepodge | 2.7.211 | 本地配置、方块实体渲染耗时分析入口 |
| Java | 25.0.1 | 实例配置；本地具备 jcmd 和 jfr 工具 |

配置样本路径：`D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft`。

工作区宿主机实际为 13700H + RTX 4060 Laptop，与用户描述的 12900K + 4090 不同。因此，本地文件只能证明该实例样本的版本和配置，不能证明 4090 现场使用相同设置，也不能充当现场性能测量。

本地样本已有以下优化：

- Angelica 多线程区块构建开启，线程数自动选择。
- 区块多重绘制开启，使用 INDIRECT 模式；VAO、延迟批处理开启。
- 遮挡、实体、方块面、粒子剔除开启；方块实体采用区段剔除。
- 仅更新可见动态贴图开启。
- Hodgepodge 的方块实体渲染分析开启。

样本还设置了 12 区块视距、120 FPS 上限和垂直同步。`config/shaders.properties` 的 `shaderPack` 为空，不能把该样本当成已启用具体光影包的证据。本次没有改动日常实例、配置或存档，也没有启动游戏或对运行中的 Java 进程附加采样。

## 3. 为什么面数不足以推算帧率

面数描述了部分 GPU 工作，帧率还取决于 CPU 准备图形数据、绘制提交次数、状态切换、网格重建、上传与等待。静态网格可以生成一次后重复使用；具有相近面数的动态场景，可能不断重新生成数据并执行大量独立回调。

NVIDIA 的图形性能资料明确说明，每次绘制 API 调用都有 CPU 成本，应通过批量提交减少开销。[NVIDIA：Graphics Pipeline Performance](https://developer.nvidia.com/gpugems/gpugems/part-v-performance-and-practicalities/chapter-28-graphics-pipeline-performance)

例如，假设某次 GPU 工作只需 3 ms，而客户端关键线程处理这一帧需要 33 ms，这一帧仍然只能达到约 30 FPS 的节奏。这里是解释性举例，不是本次测量；CPU 与 GPU 可以重叠工作，不能把它们的耗时简单相加。

12900K 的总 CPU 占用也不能单独判断瓶颈：关键线程受限时，其他核心仍可能空闲；线程可能等待锁、工作队列或驱动，未必表现为某一个逻辑核心持续 100%。是否涉及 P/E 核调度，需要额外证据，不能凭 CPU 型号直接归因。

## 4. 当前源码中的具体机制

### 4.1 机器启停会使已有网格失效

当前 GregTech 的调用链为：

```text
setActive(...)
  → scheduleTexturePacket()
  → maybeSendTextureData() 检查同步数据是否变化
  → CHANGE_COMMON_DATA 方块事件
  → 客户端 receiveClientEvent(...)
  → issueTextureUpdate()
  → handleBlockUpdateClient()
  → markBlockForUpdate(...) 或 BlockUpdateHandler 队列
  → 相关渲染区段被标脏，后续重新构建网格并上传
```

因此，相同数量、相同外形的机器，持续稳定运行和反复开停可能产生很不同的客户端负担。供电不足、输入断续、输出堵塞或短周期加工，都值得观察是否伴随密集的视觉状态切换；不能仅凭这些生产条件就断言一定触发问题。

这里不是“一台机器变化就立即重建整个世界”，也不是“一条事件必定对应一次独立重建”。标脏请求可以合并，通常影响相应的 **16×16×16 渲染区段**，边界及光照变化还可能影响邻近区段。

依据：[BaseMetaTileEntity](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/BaseMetaTileEntity.java)、[CommonBaseMetaTileEntity](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/CommonBaseMetaTileEntity.java)、[Angelica 网格构建](https://github.com/GTNewHorizons/Angelica/blob/2.2.19/src/main/java/com/gtnewhorizons/angelica/rendering/celeritas/AngelicaChunkBuilderMeshingTask.java)。

官方问题单 #14625 曾报告：产线停止时约 140 FPS，机器频繁闪烁启停后约 20 FPS。该报告针对 **GTNH 2.4.0 / Java 8**，只作为类似症状的历史佐证，不能当成当前版本的复现或性能预期。[问题单](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack/issues/14625)

### 4.2 声音类事件也走统一重绘出口

在当前 `BaseMetaTileEntity.receiveClientEvent()` 中，`DO_SOUND`、`START_SOUND_LOOP`、`STOP_SOUND_LOOP` 与视觉状态事件共用方法；客户端分支在 switch 之后统一调用 `issueTextureUpdate()`。

额外通过 Java 25 `javap -c -p` 只读检查了本地发行 JAR：该入口使用混淆映射名 `func_145842_c(int, int)`，字节码中声音分支之后确有共同的 `issueTextureUpdate()` 调用，与对应 tag 源码一致。

这证明存在“声音类方块事件也设置重绘标记”的代码路径，值得统计其频率和最终形成的网格任务数。它不证明所有机器每 tick 都因此重建，也不证明声音事件在现场占主要比例。

只把音量调为零，不能可靠验证这条路径是否消失，因为客户端仍可能接收事件并执行后续重绘逻辑。若以后优化，需要逐项确认事件和具体机器的视觉语义，不能盲目删除全部自定义事件的重绘。

### 4.3 多线程构建有效，但仍存在串行阶段

当前 `GTRendererBlock` 已带 `@ThreadSafeISBRH(perThread = true)`，标准 GT 机器外壳走方块网格渲染。不能笼统声称“所有 GT 机器都每帧执行 TESR”或“GT 机器网格全部只能在主线程生成”。

Angelica 为线程安全的方块提供后台构建；不能安全后台渲染的方块被加入 deferred 列表，再交给渲染队列处理。重建结果仍需整合和上传，持续生成大量任务还会占用 CPU、缓存和内存带宽。

因此，多线程和批量绘制减少了成本，未消除高频更新，也没有把所有客户端工作变成并行任务。具体有哪些方块发生线程回退，需要采样或计数确认。

依据：[GTRendererBlock](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/render/GTRendererBlock.java)、[Angelica 构建与 deferred 处理](https://github.com/GTNewHorizons/Angelica/blob/2.2.19/src/main/java/com/gtnewhorizons/angelica/rendering/celeritas/AngelicaChunkBuilderMeshingTask.java)、[区段管理与上传](https://github.com/GTNewHorizons/Angelica/blob/2.2.19/src/main/java/com/gtnewhorizons/angelica/rendering/celeritas/AngelicaRenderSectionManager.java)。

### 4.4 少量面也可能有较高动态渲染开销

当前 AE2 的合成监视器 `RenderBlockCraftingCPUMonitor.renderTile()` 包含显示列表管理、矩阵与 GL 状态操作、物品绘制和数字文本绘制。它已有缓存：状态变化时更新显示列表，其余时间复用。

这说明显示器的成本不能由“一个方块只有几个面”概括，也不能反过来宣称它每帧都完整重新生成物品和文字。监视器、物品展示、特效、透明部件和其他 TESR 是应分别测量的对象，不能直接把整个 AE 网络判为帧率元凶。

依据：[AE2 合成监视器](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/client/render/blocks/RenderBlockCraftingCPUMonitor.java)。

### 4.5 集中发生的工作优先伤害 1% Low

如果同步事件、网格任务完成与上传、客户端 tick 或 GC 停顿集中落在少数帧，平均 FPS 可能仍然不错，1% Low 会明显下降。机器数量增加，既可能增加稳定负载，也可能增加此类长帧的频率。

这是机制推断，尚无现场时间线。GC、光影、驱动等待、音频处理都应保留为候选，不能仅凭 Java 或显卡型号排除，也不能预先认定是“垃圾回收导致一切”。

## 5. 最小验证方案

在同一个基地、固定站位和朝向、相同采样时长下比较。先预热区块和 JIT，再记录平均 FPS、1% Low、P99 帧时间、GPU 耗时和利用率。建议每种状态采样 60–120 秒，重复有差异的对照，避免把一次偶然停顿当成结论。

| 对照 | 结果能够支持什么 | 解释限制 |
| --- | --- | --- |
| 相同分辨率与生产状态，看向机器区和背向机器区 | 视角变化显著影响慢帧，优先检查可视渲染、透明排序与网格工作 | 转身不保证停止后台区块更新和状态包处理 |
| 相同视角，将分辨率明显降低；有光影时另做关闭光影的对照 | 帧时间明显改善，支持像素、阴影或 GPU 工作有较大贡献 | 需关闭或固定帧率上限、垂直同步等限制后判断 |
| 测试副本中，保留方块摆放，比较稳定运行、频繁启停与停止生产 | 区分静态场景成本与更新活动造成的成本 | 生产变化同时影响同步、声音、光照等多个变量 |
| 测试副本中，逐组关闭动态展示与特效 | 定位具体 renderer 或效果类别 | 关闭方式应确实停止相应工作，调低音量不能代替这项验证 |
| 记录客户端与服务器各自的耗时 | 分清客户端 FPS 与服务器 TPS/MSPT | 服务器 20 TPS 不等于客户端应该 20 FPS，也不保证客户端无卡顿 |
| 将慢帧时间点与 GC 停顿、包处理、网格任务及上传对齐 | 判断长帧由哪一类事件触发 | 平均 CPU 热点不能单独解释 1% Low |

本地样本开启垂直同步。诊断时应在可恢复的测试配置中关闭垂直同步并解除低帧率上限，排除等待呈现与限帧对结果的干扰；垂直同步的行为取决于具体呈现模式，不能一律解释成固定的 60→30 档位。

Hodgepodge 2.7.211 已提供 TESR 耗时分析：通过 Shift+F3 调试饼图逐层查看渲染分支，可识别具体渲染器类。这个入口适合初筛，不是 GPU 计时器，也不能替代慢帧时间线。[源码](https://github.com/GTNewHorizons/Hodgepodge/blob/2.7.211/src/main/java/com/mitchej123/hodgepodge/mixins/early/minecraft/profiler/TileEntityRendererDispatcherMixin.java)

Java 25 可使用 JFR，不需安装新的 Minecraft mod。确认现场使用的 JDK 路径和游戏进程 PID 后，可在 PowerShell 中采用如下命令；替换 PID 和输出目录，文件应使用新的名称：

```powershell
$gamePid = 12345 # 替换为已确认的游戏进程 PID
& 'D:/Game/PrismLauncher/java/java-runtime-epsilon/bin/jcmd.exe' $gamePid JFR.start name=gtnh-base settings=profile duration=120s filename=D:/gtnh-base-01.jfr
```

`profile` 配置有采样开销，适合短时定位；应另录未采样的帧时间基线。JFR 可检查客户端执行栈、GC、分配、锁及部分等待；不能直接提供完整 GPU 耗时和绘制调用成本。若热点位于 native GL 或交换缓冲等待，需要结合图形侧工具判断。[Java 25 jcmd 文档](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jcmd.html)

本次没有运行上述采样命令。

## 6. 如果后续做代码优化，应先改什么

1. **先计数和关联慢帧**：按事件类型统计 `receiveClientEvent`、重绘标记、实际区段重建、deferred 方块和上传耗时，避免用收到的事件数冒充实际重建次数。
2. **减少没有视觉变化的失效通知**：当前声音事件的统一重绘出口是可验证的切入点；先确认机器自定义行为，再评估跳过冗余标记。
3. **按渲染区段合并更新并控制突发工作**：尤其注意同一 X/Z 下不同高度的机器，不能只按二维区块粗略去重。
4. **缓存和批量处理明确的动态渲染热点**：按实际 renderer 处理，不把所有静态机器改成每帧动态渲染。
5. **仅在证据支持时调整 GC、线程和驱动路径**：配置取舍应以相同场景的帧时间改善为依据。

GregTech 已有 `BlockUpdateHandler`，本地样本的 `Client.cfg` 中 `B:"Use BlockUpdateHandler"=false`。其源码按 X/Z 区块合并请求，并采用 10–20 tick 的冷却。它是可在测试副本中评估的现成选项，但涉及外观更新延迟，而且与按高度划分的渲染区段存在粒度差异；本次没有证明它与当前基地和 Angelica 的组合能正确改善表现，因此不直接启用。[实现](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/objects/blockupdate/BlockUpdateHandler.java)、[配置定义](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/config/Client.java)

## 7. 研究边界

已完成对应版本源码与本地配置核对，并给出可证伪的候选机制和采样方案。**未取得 4090 现场的 profiler、帧时间、GPU 时间或事件计数，因而尚不能给出各项占比、确定元凶或承诺优化后的 FPS。**

公开源码缓存保存在 `.gradle/late-game-fps-research/`，不作为发行资源。核对的源码树 SHA：GregTech `f8453bce28793713d314f6dcfa5ac551d700efd6`；Angelica `53776684c8dd8cf1c915f24023f94fdc1b88ac56`；AE2 `151550f6d558a663eee792f0bfa22e12a53c0e54`；Hodgepodge `cb2c9451afad99bcd4fe7333ce4f1e5a3362bfee`。
