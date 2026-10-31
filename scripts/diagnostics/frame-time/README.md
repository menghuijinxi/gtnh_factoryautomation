# 181 维度帧时间诊断

诊断探针不进入发行模组。所有运行只针对 `fpsInvestigation-20261019` 测试实例及存档副本。

## 记录内容

- `frames.csv`：完整 `Minecraft.runGameLoop` 返回边界间隔、方法内部墙钟计时、相机位置和实际帧缓冲尺寸。
- `gpu-timestamps.csv`：异步 OpenGL `GL_TIMESTAMP` 配对，涵盖场景、地形层、方块实体和最终帧缓冲绘制。只在 `GL_QUERY_RESULT_AVAILABLE` 后读取，没有 `glFinish`。
- `client-spans.bin` / `server-spans.bin`：大于等于 50 微秒的阶段跨度，28 字节大端记录 `long start, long duration, int metricId, long threadId`。细粒度 tile / GT 回调只累计，不逐个输出跨度。
- JFR：1 ms Java/原生采样、GC、线程 park/sleep 和 monitor 事件。采样不是逐调用跟踪。
- CSV、跨度和 GPU 数据均由后台线程写盘，采集期间不运行分析或周期性启动 `nvidia-smi`。

`Metrics.NAMES` 是指标编号表。多数 CPU 阶段互相嵌套，不能相加为占比；后台总时间也不能当成主线程停顿。GPU 时间戳跨度可能含 CPU 暂停造成的空隙，不能称为 GPU busy。Windows 逐帧 `ThreadMXBean` CPU 时间精度有限，保留原值但不用于计算“等待百分比”。

## 本机复现流程

默认 Java 25。先使用 `build-instrumentation.ps1`，然后运行：

```powershell
./scripts/build.ps1 -Tasks @('frameTimeProbeJar','--offline','--no-configuration-cache','-I','scripts/diagnostics/frame-time/probe.init.gradle')
```

`prepare-comparison.py` 只创建两个不存在的新存档副本；检测到目标已存在会拒绝覆盖。两份原始 181 维度 region 的 SHA256 写入 `world-comparison.json`。只把诊断玩家设为创造模式并启用飞行、单人指令权限。

先启动 `launch.ps1 -OutputDirectory build/diagnostics/frame-time-v3/dedicated -Width 2560 -Height 1440`，再运行 `run-comparison.py dedicated`。结束并确认进程退出后，启动 `launch.ps1 -ClientOnly -Mode integrated -OutputDirectory build/diagnostics/frame-time-v3/integrated -Width 2560 -Height 1440`，运行 `run-comparison.py integrated`。切勿同时测试两组。

这套启动脚本依赖已准备好的本机 Prism / GTNH 测试实例和其解析后的类路径，不是给任意机器直接运行的通用启动器。正式客户端、原 ZIP 和日常实例均不修改。

`run-comparison.py` 的每个阶段先服务端传送至路线起点，再执行基于实际时间的相机旋转或位置移动。每阶段前 5 秒剔除。记录的 `frame_ms` 是客户端主循环边界间隔，不是显示器实际扫描输出间隔。正式组包含只保留整帧计时的 `detail=false` 阶段，用于估计探针开销。

使用 `DetailedJfr.java` 导出 TSV，`ClockAnchor.java` 将 `System.nanoTime` 对齐 UTC。`analyze-comparison.py` 生成统计和可导入 Perfetto 的 `*-cpu-trace.json.gz`；`render-comparison.py` 生成曲线、慢帧时间线及内嵌交互图。原始 CSV 保留完整采样精度，图中按窗口显示最大值。

`LockEvidence.java` 从原始 JFR 提取超过 50 ms 的客户端监视器争用，保留 `monitorClass`、`previousOwner` 和该线程在等待区间内的采样。它确认了联机帧 56285 的 100.6208 ms Relocation 锁等待及网格工作线程的相关访问；采样不代表完整的锁所有权历史。

1% Low 定义为 `1000 / 最慢 ceil(帧数×1%) 帧的平均毫秒数`，P99 另列。固定路线短时间结果不等同长时间实际游玩的 1% Low。
