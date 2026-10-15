# 蓝图复制后无线设备离线、原生 UI 无法打开

日期：2026-10-15。目标基线：GTNH 2.9.0-RC-1、GT 5.09.54.183，构建与测试 JVM 为 Java 25。

## 原因与修复

GT 的普通 ME 输入仓／总线会在空闲时调用 `tryDisableTicking()`，从世界 tick 列表中退出。
蓝图再次应用到同种方块时保留其 `BaseMetaTileEntity`，通过 `readFromNBT()` 重建内部机器。
目标 GT 的 `createNewMetatileEntity()` 把 `mTickTimer` 归零，却没有清除基座的 `mTickDisabled`。
新机器因此无法执行 `onFirstTick()`，无线绑定不能重新注册；原生 UI 要求 `mTickTimer > 1`，也一直无法打开。

`BlueprintState.apply()` 现在在重建前使旧 AE proxy 失效，避免旧节点和连接继续占用网络；
重建后调用 GT 原生 `enableTicking()`，由正常世界 tick 完成首帧初始化、无线注册和 UI 可用性检查。
不手工推进计时器，也不直接调用机器工作 tick。

旧蓝图数据格式不变。已受影响的同种方块再次应用蓝图时也会经过恢复 tick 的流程；
本次不对日常实例的存档执行扫描或批量修复。

## 自动回归

`BlueprintPlacementTest.reapplyingBlueprintWakesNativeGtHatchAfterIdleTickSuppression` 使用真实
`BaseMetaTileEntity`、GT 物品放置与 NBT 重建路径，先让目标仓室执行原生停 tick／卸载回调，
再通过实际生存模式蓝图事务恢复配置与库存。验证基座复用、原生 tick 列表重新登记、材料数量。
修复前在“重建后仍停 tick”的断言失败，修复后通过。

修复版完整 `test build --offline` 通过：主工程 757 项测试，756 项通过、1 项跳过，零失败和错误；
Spotless 与 Checkstyle 通过。发行 JAR 字节码版本仍为 52，临时游戏探针与测试类未打包。

## 完整游戏探针

`scripts/research/assembly-production/WirelessBlueprintAudit.java` 仅用于独立 `modTest` 测试副本，
由现有启动脚本创建新平坦世界，不进入发行 JAR。
覆盖八种已注册的 GT 无线仓室／总线与四种 AE 无线设备；实测首次生存复制、
对已实际停 tick 的设备再次应用蓝图、无线在线状态和真实玩家右键打开原生容器。

```powershell
./scripts/build.ps1 -ModVersion '0.9.35-wireless-blueprint.1' -Tasks @('--offline','-I','scripts/research/assembly-production.init.gradle','assemblyProductionJar','build')
./scripts/research/RunAssemblyDispatchProbe.ps1 -ModVersion '0.9.35-wireless-blueprint.1' -Production -WirelessBlueprintAudit
```

实测通过。证据目录：`build/verification/assembly-dispatch-20261015-221633/`，结果为 `complete.txt`。
首次生存复制及再次应用后，12 个目标均在线；对真实服务端玩家逐个调用原生右键处理器，
24 次均打开实际原生容器。两种基础 ME 输入仓／总线在再次应用前已由游戏正常 tick 停止运行，
再次应用后恢复 tick、重新注册并在线。八个旧 GT proxy 均已失效，原来的 12 个来源设备仍在线。
探针按多 tick 逐个打开 UI，遵守 ModularUI 同一玩家单 tick 只允许打开一次的原生限制；
未测试人工鼠标操作或逐个检查客户端窗口的绘制效果。

发行产物：`build/libs/factoryautomation-0.9.35-wireless-blueprint.1.jar`，SHA-256：
`7D9BE7511C41631C479F0DE21B065F43C002D8DDEC8576345F7A92CBEBEE6AAE`。
测试安装的副本与该产物哈希一致。测试脚本结束后恢复原测试 mod 与 TST 配置；日常实例未安装本次产物。
