"""Write the measured comparison report after both modes finish."""
import json
from pathlib import Path

base=Path('docs/research/dimension-181-1440-comparison-20261019/final')
all_results=json.loads((base/'results.json').read_text(encoding='utf-8'))
labels={'spin_1440_a':'1440p 旋转 A','orbit_1440_a':'1440p 绕厂 A','traverse_1440':'1440p 横穿','spin_720':'720p 旋转','orbit_720':'720p 绕厂','spin_1440_b':'1440p 旋转 B','orbit_1440_b':'1440p 绕厂 B','orbit_1440_minimal':'1440p 绕厂，精简探针'}
lines=['# GTNH 181 维度：1440p、联机与单人的逐帧对照','',
'测试日期：2026-10-19。本文使用完整客户端主循环边界，替代上一份报告仅在 RenderTick END 采样的测量口径。', '',
'本次已经取得逐帧 CPU 阶段、异步 GPU 时间区间、GC 和调用栈，并完成实际 2560×1440 的独立服务端 / 单人对照。联机横穿路线的 1% Low 为 35.2，单人为 93.2；但旋转重复段中单人也有更差的结果，因此不能认定联机模式本身始终更慢。', '',
'最严重的一帧为 406.35 ms，其中画面更新路径占 402.47 ms，世界渲染仅 2.22 ms。另在 720p 联机控制段抓到 100.62 ms 的 Relocation 监视器争用：主线程阻塞，JFR 记录的前一个持锁者是网格构建线程。场景重建确实存在间接拖慢主线程的具体路径，但当前尖峰还涉及呈现、补跑 tick 和 GC，不能用单一原因解释。', '',
'## 测试对象与可比范围','',
'用户现场是 12900K + RTX 4090、2560×1440、独立服务器。本机实测硬件是 i7-13700H + RTX 4060 Laptop、64 GB 内存，因此不能把绝对帧率外推为用户现场结果。', '',
'- 固定 GTNH 2.9.0-RC-1、GregTech 5.09.54.183、Angelica 2.2.19、lwjgl3ify 3.0.35、Microsoft OpenJDK 25.0.1。',
'- 两份世界从用户原 ZIP 独立解出；181 维度 region 初始 SHA256 相同：`064fa7410cb13b7ccbf9f424838983cc5c154011f4d6924c2de7283b6c8c4fd5`。',
'- 测试模式：独立服务端 JVM + 客户端 JVM，通过 127.0.0.1:25581 TCP 连接；单人模式使用游戏内置服务器和本地内存通道。',
'- 两组依次运行；12 区块视距、无光影包、垂直同步关闭、无限帧上限、相同图形配置。实际帧缓冲由每帧宽高和截图验证。',
'- 2560×1440 是 1280×720 的 4 倍像素数，宽高分别为 2 倍。像素数不直接等于帧时间倍率。',
'- 旋转：(-48,32,-72)，90°/s；绕厂：同中心、半径 40 格、25°/s；横穿：X 方向 ±75 格，同时转动相机。每段 35–45 秒，前 5 秒剔除。',
'- 每份世界先预热 60 秒；换段传送、分辨率调整与截图都放在剔除区间或预热期。旋转和绕厂各重复一次。',
'- 原 ZIP 与日常游玩实例保持只读。仅独立测试副本安装诊断探针；未安装任何禁用方块实体或冻结更新的产品补丁。','',
'## 完整帧时间结果','',
'1% Low = 1000 / 最慢 ceil(N×1%) 帧的平均毫秒数；P99 单独列出。帧时间是主循环边界间隔，不是显示器扫描输出时间。','',
'| 路线 | 联机平均 FPS | 联机 1% Low | 单人平均 FPS | 单人 1% Low | 联机 / 单人 P99 ms |',
'|---|---:|---:|---:|---:|---:|']
for phase,label in labels.items():
    a=all_results['dedicated'][phase];b=all_results['integrated'][phase]
    lines.append(f"| {label} | {a['average_fps']:.1f} | {a['one_percent_low']:.1f} | {b['average_fps']:.1f} | {b['one_percent_low']:.1f} | {a['p99_ms']:.2f} / {b['p99_ms']:.2f} |")
lines += ['', '![完整曲线](research/dimension-181-1440-comparison-20261019/final/frame-time-curves.png)', '',
'这些是短路线的实际记录，包含尖峰。A/B 重复间若差距较大，应把变化范围和慢帧事件一起看，不能用两个时段的平均值直接宣称网络或分辨率导致全部差异。','',
'合并两次 1440p 重复段后：','',
'| 路线 | 联机合并 1% Low | 单人合并 1% Low |','|---|---:|---:|']
for phase,label in [('spin_1440','原地旋转'),('orbit_1440','绕厂移动')]:
    vals=[json.loads((base/(mode+'-pooled.json')).read_text())[phase]['one_percent_low'] for mode in ['dedicated','integrated']]
    lines.append(f'| {label} | {vals[0]:.1f} | {vals[1]:.1f} |')
lines += ['',
'## 具体慢帧证据','',
'下面的时间均为含嵌套的墙钟时间，同一帧的各行不能相加；CPU 与 GPU 也并行。','',
'| 模式 / 路线 / 帧号 | 整帧 ms | 客户端 tick | 世界渲染 | 画面更新 | GPU 场景区间 | GC 暂停 |',
'|---|---:|---:|---:|---:|---:|---:|']
chosen={}
for mode,mode_label in [('dedicated','联机'),('integrated','单人')]:
    cases=[(p,c) for p in labels if p!='orbit_1440_minimal' for c in all_results[mode][p]['slow_frames']]
    selected=[max(cases,key=lambda pc:pc[1]['metrics']['game_loop']),max(cases,key=lambda pc:pc[1]['metrics']['client_tick'])]
    chosen[mode]=selected
    for phase,c in selected:
        m=c['metrics'];gc=sum(g['duration_ms'] for g in c['gc'])
        lines.append(f"| {mode_label} / {labels[phase]} / {c['frame_id']} | {c['frame_ms']:.2f} | {m['client_tick']:.2f} | {m['world_render']:.2f} | {m['display_update']:.2f} | {c['gpu_ms'][0]:.2f} | {gc:.2f} |")
lines += ['', '![慢帧内部](research/dimension-181-1440-comparison-20261019/final/slow-frame-timelines.png)', '',
'### 换帧与呈现路径','',
'联机正式组横穿路线帧 47272 为 406.35 ms，其中 `Minecraft.func_147120_f` 画面更新路径 402.47 ms，世界渲染 2.22 ms，GPU 场景区间 1.49 ms，没有客户端 GC。该计时覆盖画面交换及窗口消息/尺寸检查。探索组另一帧 307.73 ms 中同一路径 303.80 ms，JFR 栈直接落在 `SDLVideo.SDL_GL_SwapWindow → Display.swapBuffers → GLStateManager.updateDisplay`。', '',
'这把问题定位到了呈现调用附近，不能继续解释为“这一帧重新生成了整座工厂”。但现有数据不能在 NVIDIA 驱动、Windows 合成/窗口环境、线程调度之间再做唯一归因。406 ms 那一帧本身的 JFR 采样不足以把整个 402 ms 都定性为 GPU 执行或某一个原生函数。', '',
'### 客户端 tick、光照与区块维护','',
'紧随联机长换帧后的帧 47273 为 58.98 ms，`client_tick_count=9`，客户端 tick 合计 52.35 ms；光照传播方法累计 11.12 ms。JFR 中出现 `LightingEngine.fetchNeighborDataFromCursor / calculateNewLightFromCursor`、区块加入/光照更新、动画纹理等栈。这里观测到的是一次长停顿后的集中补跑，不能把 52.35 ms 当作每一次客户端 tick 都有的成本。', '',
'应区分：方块实体渲染时的逐次亮度查询，以及移动/区块更新引起的光照传播。本次同时记录了两条路径。光照传播方法的墙钟区间还可能包含锁等待，不能全算作光照计算。','',
'### 确认的网格线程与主线程锁争用','',
'联机 720p 绕厂控制段帧 56285 为 149.24 ms，客户端 tick 合计 113.39 ms。其中 JFR `jdk.JavaMonitorEnter` 直接记录了 **100.6208 ms** 的监视器进入等待：`WorldStructsMap.foreach → MovementManager2$.onTick → RelocationClientEventHandler$.clientTick`，监视器类型为 `mrtjp.relocation.WorldStructsMap`。这段是等待，不是 100 ms 的三角形绘制或 Java 光照计算。','',
'该事件的 `previousOwner` 为 **Chunk Render Task Executor #1**。等待区间内，这个线程的 8 个采样均经过 `mrtjp.relocation.ASMHacks$.getRenderType → RenderBlocks.func_147805_b → AngelicaChunkBuilderMeshingTask.renderBlock/execute`。这提供了场景重建与慢帧相连的具体证据：异步构网格线程访问 Relocation 共享状态时，主线程 tick 也需要同一监视器。`previousOwner` 与离散采样不是完整持锁历史，仍不能据此断言某一个连续方法独占了整整 100.62 ms。','',
'原始事件时间是 2026-10-19T08:21:08.082010800Z。可用 `LockEvidence.java` 从原始 JFR 重新提取；输出保存在 `dedicated/lock-evidence.txt`。交互图选择“720p 绕厂移动”可展开这帧的等待区间及完整等待栈。','',
'### 方块实体与场景重建','',
'机器密度增加仍然增加常态 CPU 工作。方块实体路径包含筛选、距离检查、亮度查询、渲染器回调，不只由三角形数量决定。静态 GT 外壳的区段网格已有内存缓存；转头不等于整座工厂每帧重建。', '',
'区块接收、透明排序、网格构建、主线程 deferred 队列和上传分别记录在 CSV 中。重建既可能增加构建/上传成本，也可能通过共享锁拖慢 tick；只有画面更新大幅增长的帧则需要沿呈现路径继续排查。上一轮冻结/跳过诊断对照保留在旧报告，当前联机/单人比较采用正常渲染。','',
'## CPU 与 GPU 的阶段统计','',
'以下取绕厂 B 的平均值 / 最慢 1% 帧平均值（ms）。','',
'| 阶段 | 联机 | 单人 |','|---|---:|---:|']
for metric,label in [('client_tick_ms','客户端 tick'),('world_render_ms','世界渲染'),('tile_render_ms','方块实体'),('main_queue_ms','主线程 deferred 队列'),('mesh_upload_ms','网格上传 CPU 侧'),('display_update_ms','画面更新'),('hud_ms','HUD')]:
    vals=[all_results[m]['orbit_1440_b'] for m in ['dedicated','integrated']]
    lines.append('| '+label+' | '+' | '.join(f"{r['average_ms'][metric]:.3f} / {r['tail_ms'][metric]:.3f}" for r in vals)+' |')
lines += ['| GPU 场景计时间隔 | '+' | '.join(f"{all_results[m]['orbit_1440_b']['gpu_average_ms']['scene']:.3f} / {all_results[m]['orbit_1440_b']['gpu_tail_ms']['scene']:.3f}" for m in ['dedicated','integrated'])+' |','',
'GPU 数据使用 `GL_TIMESTAMP` 配对，并延后到 AVAILABLE 后读取；没有调用 glFinish。**这是 GPU 命令时间区间，不是 GPU busy 百分比**：CPU 在两个标记之间暂停，或提交命令不及时，也会让 GPU 时间区间变长。不能把一段包含 GC 的长区间直接当作显卡计算耗时。依据：[Khronos QueryCounter](https://wikis.khronos.org/opengl/GlQueryCounter)、[查询结果可用性](https://wikis.khronos.org/opengl/GlGetQueryObject)。','',
'横穿阶段服务端 tick 的平均 / P99 / 最大值：独立服务端 24.21 / 47.70 / 304.75 ms，单人内置服务端 13.56 / 32.92 / 124.70 ms。JFR 的整机 CPU 负载采样平均值分别为 10.84% 和 4.77%。两段的世界运行与机器负载并非完全相等；这些统计不证明客户端在等待服务端，也不足以把两组帧率差全部算到 TCP 上。','',
'## 测量质量与限制','',
'- 初版 1440p 试验发现同步写 CSV 影响少数慢帧。正式 v3 把 CSV、GPU 时间戳和二进制跨度落盘全部移到后台，并增加 `detail=false` 的整帧记录对照。探索组不与正式组混成统计。',
'- 精简探针段仍启用 JFR 和整帧记录，用于排查细粒度计数的影响；它不是完全零开销基准。两段分时运行，若本身存在随机长停顿，不能拿差值直接当探针固定开销。',
'- 正式采集中没有运行离线分析或周期性启动 nvidia-smi。联机横穿期间有一次线程栈检查，可能影响邻近帧；具体最大帧的归因以阶段跨度、GC 和采样栈为依据。',
'- JVM 内 ThreadMXBean 的 Windows 逐帧 CPU 时间精度有限，未据此计算“CPU 忙 / 等待百分比”。',
'- 阶段图覆盖已插桩的范围，并非所有函数的完整执行跟踪。例如单人帧 90294 尚有约 60 ms 位于图上阶段之外；JFR 中出现 Thread.yield，但无法据此分配整个间隙的成本。图中空隙不能自动归入渲染、网络或 GC。',
'- 本机两个 JVM 共享 CPU、内存、磁盘；不能模拟远程服务器的 RTT、抖动、突发包和服务器本身负载。单人模式也有服务器线程，但使用 LocalChannel，绕过 TCP 编解码通道。',
'- 存档初始区块相同，运行后机器状态会演化。JIT、缓存、分配/GC、窗口呈现及其他系统负载也会变化；短路线对照不能消除这些因素。',
'- 保留服务端与客户端日志中的自定义 mod 兼容异常，生产活动不保证与原服务器完全一致。没有据此声称复现了用户 4090 上的唯一根因。',
'- PresentMon 下载与 ETW 采集尝试被自动审批以 `blocked by policy` 拒绝，未取得操作系统实际呈现队列时间。没有修改安全设置或继续绕过。','',
'## 数据与复现','',
'- `docs/research/dimension-181-1440-comparison-20261019/final/results.json`：各阶段统计、最慢帧、JFR 栈、服务端 tick。',
'- 同目录 `dedicated-cpu-trace.json.gz` / `integrated-cpu-trace.json.gz`：Perfetto / Chrome trace 格式，包含阶段标记和 GC。解压后可在本地 trace 查看器导入。',
'- 客户端与服务端 `.jfr` 原件可在 Java Mission Control 中查看采样热点、分配、GC 和线程事件；CPU 阶段 trace 与原始 CSV 可以按帧号和时间对齐。',
'- `frame-time-curves.png` 与 `slow-frame-timelines.png`：完整曲线与具体慢帧。内嵌图可切换路线、模式并展开慢帧。',
'- 原始 v3 CSV、JFR、二进制跨度、截图和日志位于 `build/diagnostics/frame-time-v3/`；另归档到独立测试实例的 `measurements/`，避免 Gradle 清理时丢失。',
'- 探针、启动、路线、分析和图表源码：`scripts/diagnostics/frame-time/README.md`。','']
Path('docs/GTNH-1440p-Client-Server-Frame-Timeline.md').write_text('\n'.join(lines),encoding='utf-8')
