# 无线装配调度游戏测试

## 按实际流水容量集中加工（2026-10-28）

`0.9.74-assembly-concentration.1` 在余料共享归还的基础上增加现有流水线补料优先权。
补测 32 台全部联网、同时启用时的开工台数，避免把上一版双机回归当作几十台接入时的保证。
具体规则与结果见 [集中加工游戏测试](Assembly-Dispatch-Concentration-Game-Test.md)。
8 组全部通过：7 组完成实际生产，1 组完成限时观察及精确退料核对。
32 台全部在线且同时启用时，100 份 UXV 生物主机最多同时加工 2 台，200 份最多 3 台；
电动机每批 5 份、5 段时，10 份仅用 1 台、50 份用 2 台，16 段配方继续跑满流水。

## 多机分料、超频并行与流水线复核（2026-10-28）

通过真实 AE CPU 与两台进阶装配线复现批处理下材料被单线大量预留、其他线空等的问题，
并在 `0.9.73-assembly-distribution.1` 修复未开工材料的共享归还。
修复版实测开启批处理的 100 份生物主机订单分为 51/49，200 份分为 102/98，
超频每批多份与完整 16 段流水线继续正常工作。具体环境、逐场景结果和证据见
[分料、超频并行与流水线游戏验证](Assembly-Dispatch-Distribution-Game-Test.md)。
本轮 11 组游戏回归通过，其中 9 组完成实际生产、2 组完成限时观察及真实退料核对；
旧版预留 NBT 恢复、原生断电/断网/手动禁用/结构失效清理亦通过。

## 普通装配线兼容验收（2026-10-17）

产品：`factoryautomation-0.9.41-assembly.1.jar`，目标基线仍为 GTNH 2.9.0-RC-1 / GT 5.09.54.183，Java 25。
完整构建、Spotless、Checkstyle 与项目测试通过：809 项中 808 项通过、1 项跳过、0 项失败；装配线 25 项全部通过。

实际启动探针：`build/verification/assembly-dispatch-20261017-132745/complete.txt`。
普通和进阶装配线的晚期 Mixin 均成功加载，普通装配线专用输入断网时禁止开工；
进阶装配线既有断电、断网、手动禁用与结构失效清理入口继续通过。

普通装配线生产：`build/verification/assembly-dispatch-20261017-133423/complete.txt`。
使用独立 `modTest` 副本和新建测试世界，放置 2 台真实普通装配线，共用原有无线总控、样板总成和发料口；
每条 16 个专用输入总线、2 个专用流体仓及原生 2A UXV 能源仓，启用原生批处理。
通过真实 AE CPU 下单 16 份 `Energy_Cluster`，513 tick 完成，两台各产出 8 个；实际观察到每批 2 份。
成品全部进入真实 AE 存储，CPU 空闲、使用存储和剩余工作为零；样板物品/流体缓存、托管及待退记录全空。

生产前调用真实原生 `checkProcessing`，分别核对空缓存、缺研究数据棒、功率不足及输出总线填满时无法开工。
失败探测后无孤立托管、材料仍构成一份完整真实配方，不进入 AE 待退队列。普通装配线 NBT 保存包含调度身份，
其调度状态可读回；这不等同于整个游戏退出重进。

重跑：

```powershell
./scripts/build.ps1
./scripts/build.ps1 -Tasks @('-I', 'scripts/research/assembly-production.init.gradle', 'assemblyProductionJar', '--no-configuration-cache')
./scripts/research/RunAssemblyDispatchProbe.ps1 -Production -StandardLine -Cpu -Batch -Lines 2 -Crafts 8
```

测试供电与维护由探针每 tick 补充，输出总线成品由探针交回 AE，使用真实配方与原生运行代码。
加工中断网/掉电/拆除、完整存档退出重进、普通与进阶装配线同时混合生产尚未进行游戏验收。
此前一轮 UMV 供电完成相同 16 份订单且 CPU 空闲，但未触发每批多份，故未通过新增批处理覆盖断言；
后续改用 UXV 补验，未改变发行实现以强制并行。

## 进阶装配线既有验收

测试日期：2026-10-15，GTNH 2.9.0-RC-1、GT 5.09.54.183、AE2 rv3-beta-1073-GTNH，Java 25。
正常生产测试产品：`factoryautomation-0.9.30-assembly.4.jar`（第一轮实际生产使用 `.3`）。
信息框与拆除退料测试产品：`factoryautomation-0.9.30-assembly.5.jar`。

## 方法

使用独立的 `modTest` 副本，新建 `AssemblyDispatchProbe-*` 超平坦测试存档。
临时 Forge 测试 mod 使用原生建造与结构检查，放置一个总控、一个专用样板输入总成、一个发料口、
32 台原生进阶装配线；每台装配线 16 个专用物品输入总线、配方所需数量的专用流体输入仓，
原生 64A UHV 能源仓及普通输出总线。全部专用部件使用同一个编号无线 AE 网络。

原料、流体、数据存储介质和处理样板来自已加载整合包的实际配方。
默认目标为 `ItemList.Energy_Cluster`：11 段、2 种流体、200000 EU/t、2000 tick 原始时长。
测试不替换原生配方检查、超频、流水段推进、输出检查和扣电代码。
测试脚本每 tick 补充能源仓电量、保持维护状态，并收集普通输出总线中的实际成品。
AE 使用创造能源控制器和真实物品、流体存储盘。

`-Cpu` 模式把原料放入 AE 存储盘，通过原生 `beginCraftingJob`、`submitJob` 下单，
由真实 AE CPU 调用样板输入总成的原生接收协议，成品收集后通过 AE 存储接口交回网络。
仅当实际成品数达到订单数量、CPU 结束任务且使用存储/剩余工作均为零、
全部成品进入 AE 存储、托管记录与缓存全部清空时才通过。
使用玩家式独立订单：其合成链接没有 requester nexus，不能用链接的 `isDone()` 判断完成；
直接检查原生 CPU 状态。
不带 `-Cpu` 的协议模式直接调用原生 `pushPattern`，结果必须明确标注未覆盖 AE CPU 下单。

网络建立及分配频道属于准备阶段。材料正式下单前的环境启动或建场失败不计入卡料概率。
正式生产每 100 tick 记录输出、托管数、无线状态及原生各段进度；
2400 tick 无任何成品视为需要调查的停滞，不能直接等同于用户原来的概率性 bug。

## 环境调整

- CropsNH 与 Et Futurum 内嵌 MCLib 的版本相同，前者副本缺少重定位后的 cglib `NoOp`。
  临时测试 mod 在构造阶段优先选择已安装的完整 `makamys.mclib` 副本，只影响当前进程。
- 测试副本 TST 的“大合成中心”注册配方时遇到空物品，阻止服务端启动。
  运行脚本临时关闭 `Enable_MegaCraftingCenter`，在 `finally` 中逐字节恢复原配置。
- GTNH 禁止通过任意方块查询隐式生成区块，建场脚本显式加载自己的测试区块。
- 使用原生多流体存储盘，避免单流体盘拒收第二种液体导致测试下单失败。
- 使用 16 MiB 合成 CPU：512 份任务实际占用 123843 字节，64 KiB CPU 不足以接受订单。
- 测试脚本按 AE2FC 当前使用的带类型输入格式生成流体样板，并通过原生样板读取及完整配方匹配检查。

未修改 GTNH 源码及任何已安装 GTNH mod 的 JAR，未操作日常游玩实例或存档。
每轮结束移除临时测试 mod，并恢复 `modTest` 原有 Factory Automation JAR。

## 结果记录

完整客户端接入检查通过：
`build/verification/assembly-dispatch-20261015-114552/complete.txt`。
包括五个部件注册、原生 AAL/Slice 接入、断电停机清理、断网只退已开工余料、
保留未开工预留及自动重试状态、手动禁用保持禁用、结构失效清理和重复调用不重复退料。
这部分使用内存托管数据，不能代替实际生产测试。

实际生产通过记录：`build/verification/assembly-dispatch-20261015-123208/complete.txt`。

| 项目 | 结果 |
| --- | --- |
| 配方 | 兰波顿能量球簇 `Energy_Cluster` |
| 装配线 | 32 台原生 AAL，共享一个样板输入总成和编号无线网络 |
| 供电 | 每台原生 64A UHV 能源仓，脚本持续补充电量 |
| 原生批处理 | 关闭 |
| 订单 | 由真实 AE CPU 下单 512 份 |
| 实际产出 | 512/512，每台恰好 16 份 |
| 生产时长 | 从下单至全部完成 1170 tick |
| 成品回网 | AE 实际存储中 512 个 |
| CPU 收尾 | 空闲，使用合成存储 0，剩余工作 0 |
| 材料收尾 | 托管记录 0，待退记录 0，样板物品和流体缓存为空 |
| 卡住 | 本轮未出现生产停滞 |

第一轮 `.3` 也产出了 512 个，但结束后残留 32 条已经消耗全部材料的空托管记录，
未通过完整验收。原因是原生最后一批在主机进度结束时由基础机器输出路径产出，
随后配方被清空，最后一个 Slice 没有机会再推进并清账。
`.4` 在原生 `outputAfterRecipe` 入口补上最后一段托管结算，仍使用原生输出代码。
本轮实际生产同时验证这处修正；没有将空记录当作用户原来的随机卡料根因。

第一轮中对独立合成链接 `isDone()` 的断言也不适用，已经改成检查实际 CPU 状态和成品存储数量。
其他准备阶段失败包括 CPU 容量不足、测试流体样板格式、单人暂停；这些不计入生产卡料概率。

完整构建、Spotless 和 Checkstyle 通过；单元测试 689 项中 688 项通过、0 失败、1 项既有 GUI 测试跳过。
发行 JAR SHA-256：`90FF12946F6AB4254228564028EE561C0FE80C52FF5A751828583801E5F5E987`。

上述 `.4` 生产测试只验收持续供电、网络保持在线、输出及时收集的正常生产。

## .5 信息框与实际拆除验收

通过记录：`build/verification/assembly-dispatch-20261015-145756/complete.txt`。
测试使用一台真实 AAL、64A UHV、真实 AE 物品和流体存储，以及原生兰波顿能量球簇配方。
通过原生 `pushPattern` 接入 8 轮材料，等到 3 轮开工、5 轮仍在样板缓存后进行破坏操作。

- 总控及样板总成的实际 Waila 数据包含有等待缓存、加工中未消耗余料；客户端格式化路径正确显示中文物品名、流体和数量。
- 普通 `inventories()` 接口仍然为空，没有为显示信息而重新暴露缓存给普通机器取料。
- 实际拆除总控：等待缓存和全部加工中未消耗材料准确进入真实 AE 存储盘。
- 重建总控并再次接料后，先断开样板总成的网络，再实际拆除它：材料进入持久化待退队列。
- 对世界级待退数据执行 NBT 保存/读取，再放置新的专用样板总成连接原编号，待退材料准确进入真实 AE 存储。
- 两项拆除均比较物品、流体、NBT 和数量，并重复调用移除回调，确认无重复退料、无旧批次继续产出。

测试通过原生接料协议供料，未覆盖 AE CPU 下单；数据保存/读取未执行整个客户端退出再进存档。
Waila 验证覆盖实际服务器数据包与客户端格式化代码，未做屏幕像素级检查。
首轮测试在总控退料通过后，因探针重建时未等待原生首 tick 初始化而失败；
修正探针等待结构初始化后，上述完整流程通过。此准备步骤失败未计入生产卡料概率。

`.5` 完整构建、Spotless 和 Checkstyle 通过；单元测试 708 项中 707 项通过、0 失败、1 项既有 GUI 测试跳过，
其中 22 项装配线测试全部通过。
发行 JAR SHA-256：`2E6F7F14897A66DBD1CBE1C0E10E99A8DA78DD0849D25635B4C46AD61E3E5849`。

真实存档中的批处理、保持机器完整的断网恢复、掉电和加工中完整存档重载尚未完成生产级验收；
先前的材料单元测试和原生入口探针覆盖其中部分状态，但不能替代这些游戏场景。

## 全部拆除后，仅放回总成退料

通过记录：`build/verification/assembly-dispatch-20261015-151740/complete.txt`。
本轮使用 `.5` 的装配线实现，一台真实 AAL、64A UHV 和 8 轮兰波顿能量球簇原料。
在已有批次推进到第 3 段、样板缓存仍有等待材料时开始拆除。

1. 先实际拆掉 16 个 AE 创造能源控制器、32 个无线接入点和 1 个存储驱动器，共 49 个网络方块。
2. 等待正常无线断连，确认全部端点离线，等待缓存及托管/待退材料总量保持准确。
3. 再实际拆掉总控、样板总成、发料口、完整装配线、所有仓/总线及结构外壳，共 186 个方块。
   逐坐标确认整个测试设备区域只剩空气，原编号也没有任何接入点。
4. 保持全部方块缺失 100 tick，确认完整未消耗余料仍在世界级待退队列。
   通过原生世界保存将数据写入实际 `data/factoryautomation_assembly_dispatch.dat`，
   从该压缩文件读回并重新加载待退账目，物品、流体、NBT 和数量一致。
5. 只放回一个 AE 创造能源控制器、一个驱动器（装入全空物品/流体盘）、一个无线接入点及一个全新的专用样板总成。
   通过正常恢复接口将接入点连接原编号，再绑定新总成；新总成未放样板。
6. 原来的 7 种物品、2 种流体全部准确进入真实 AE 存储；加工中已消耗材料未返还。
   待退队列与托管记录归零，总控和装配线始终未重建。继续观察 100 tick，数量不变，没有重复返还。

本轮证明整套设备拆光后，恢复原编号 AE 网络和一个空的专用总成可以退回余料。
仅放一个总成、没有任何可接收材料的 AE 网络时，仍只能保存在待退队列。
测试通过原生 `pushPattern` 供料，没有提交 AE CPU 订单；实际存档文件保存/读取发生在同一客户端进程，未执行完整退出重进。

构建探针时 Gradle 同时重打包了主 mod；本轮没有修改装配线实现，
装配线、其 Mixin 及无线来源与原 `.5` 源码存档一致（仅 `AssemblyWaila` 有空白格式差异）。
本轮实际测试的重打包文件单独保存为
`build/verification/assembly-dispatch-20261015-151740/tested-factoryautomation-0.9.30-assembly.5.jar`，
SHA-256：`E7F5271AFE9F1D590C3B09DBC2A9704F348BEE230D93E3B249FAC2E9054FAC77`，
与上一节原始 `.5` 构建的整体哈希不同。测试脚本现在会归档每轮实际使用的产品及哈希。

## 重跑

```powershell
./scripts/build.ps1 -ModVersion '0.9.30-assembly.4' -Tasks @(
    '--offline', '-I', 'scripts/research/assembly-production.init.gradle', 'assemblyProductionJar')
./scripts/research/RunAssemblyDispatchProbe.ps1 -ModVersion '0.9.30-assembly.4' -Production -Lines 32 -Crafts 16 -Cpu
```

`.5` 的信息框、总控拆除及离线总成拆除退料：

```powershell
./scripts/build.ps1 -ModVersion '0.9.30-assembly.5' -Tasks @(
    '--offline', '-I', 'scripts/research/assembly-production.init.gradle', 'assemblyProductionJar')
./scripts/research/RunAssemblyDispatchProbe.ps1 -ModVersion '0.9.30-assembly.5' -Production -Lines 1 -Crafts 8 -RemovalAudit
```

在构建好探针后，全拆重建总成测试：

```powershell
./scripts/research/RunAssemblyDispatchProbe.ps1 -ModVersion '0.9.30-assembly.5' -Production -Lines 1 -Crafts 8 -AllRemovalAudit
```

可通过 `-Recipe Energy_Module` 等选择其他真实装配线配方，`-Batch` 开启原生批处理。
测试脚本仅放在 `scripts/research`，不会打入发行 JAR。

本测试评估新调度方案。未证明旧发料室的现场随机卡料已被稳定复现，也不能用有限轮数的通过证明卡料概率为零。
