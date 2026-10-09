# 无线 ME 总线与编号网络

日期：2026-10-09。目标：GTNH 2.9.0-RC-1、GregTech 5.09.54.183、AE2 rv3-beta-1073-GTNH。
开发版本：Factory Automation `0.6.0-dev`。

## 需求与首版范围

减少“放无线接入器、放 ME 仓室、手工连线、拆装后重新绑定”的重复操作。
在有线 AE 网络上放置一个编号接入点，机器端直接放无线 ME 仓室并选择编号网络。
大量网络时可以搜索，也可以使用原生 AE 内存卡复制绑定。

首版按 **GT 多方块机器的 ME 仓室**实现：

| 无线变体 | 复用原型 |
| --- | --- |
| 无线 ME 输入总线 | 普通 ME 物品输入总线 |
| 高级无线 ME 输入总线 | 自动拉取型 ME 物品输入总线 |
| 无线 ME 流体输入仓 | 普通 ME 流体输入仓 |
| 高级无线 ME 流体输入仓 | 自动拉取型 ME 流体输入仓 |
| 无线 ME 输出总线 | ME 物品输出总线 |
| 无线 ME 流体输出仓 | ME 流体输出仓 |

这六种是新增 GT 仓室，不把所有现有仓室自动改成无线。
暂不包含合成输入仓、各种第三方特殊仓室，以及贴在容器侧面的 AE 原生物品／流体输入、输出部件。
若实际需求主要是后者，需要另加 AE 部件的无线变体；不要把两种“总线”视作同一种实现。

## 使用流程

1. 放置“编号 ME 网络接入点”，用 AE 线缆接入目标网络。
2. 接入点自动获得正整数编号。右击打开界面，可修改编号和名称；编号不得重复。
3. 放置对应无线仓室，直接普通右击打开仓室自身界面，保留 GT 原有的物品样板、自动拉取或输出缓存配置。
4. 点击界面右侧的服务器图标，悬停提示“编号网络”，进入六种仓室共用的网络编辑界面，无需指令道具，也无需潜行。
5. 在列表中选一个网络。搜索框匹配编号或名称，名称不区分大小写，列表分页并显示离线状态。
6. 需要取消绑定时点击“断开连接”。未绑定、离线、权限不足与无电力／频道分别显示。左上角返回箭头重新打开同一个仓室的原有配置界面。

所有无线变体强制使用已有的 GT ModularUI2 仓室界面，并统一添加网络页入口，不受全局旧版 GUI 开关影响。
这个入口只改变配置页面，不改变存储、取料和输出。AE 内存卡仍作为可选的批量复制方式，不是编辑网络的必需道具。

普通玩家只看见自己持有的编号；有 AE 安全终端且授予 BUILD 权限时，也能看见相应共享网络。
离线共享网络暂不列出给非所有者，以免在无法核实安全终端时放宽权限。
仓室设置界面和内存卡操作只允许仓室所有者，并校验同世界、已加载及八格内的距离。

临时合成：原 GT 仓室 + 末影珍珠 + 红石，无序合成为无线对应物。
接入点临时配方为 `铁-红石-铁 / 珍珠-比较器-珍珠 / 铁-红石-铁`。
这些配方只用于开发体验，不代表已确定 GTNH 最终科技阶段与成本。
不要用此合成步骤迁移一个已经装有物品或复杂设置的仓室；合成不会复制原物品 NBT。

## AE 内存卡

- 潜行右击接入点或已绑定无线仓室：保存网络绑定到原生 AE 内存卡。
- 普通右击无线仓室：读取绑定，不复制或改动原仓室的物品样板、流体样板、缓存。
- 普通右击一个新接入点：可恢复卡中原有编号的身份；原接入点必须不在已加载状态，且操作者是编号所有者。
- 空卡、其他机器的设置卡、其他存档的卡、不可访问的编号均拒绝使用。
- 保存使用 AE 的标准设置槽，会覆盖卡上原有的其他机器设置，符合原生卡的单份配置行为。

首版没有“所有新放仓室默认绑定上一次网络”；批量放置后用同一张卡逐个普通右击即可。
以后可增加玩家常用网络／默认绑定，但应明确开关，避免误接生产网络。

## 编号与重连

显示编号和网络身份分离：编号可修改，仓室和卡实际保存固定 UUID。
修改编号或名称不需要重绑仓室或重写内存卡。
一个编号对应一个接入点身份，而不是某个暂时的 AE IGrid 对象，也不是方块坐标。
多个接入点连在同一个物理 AE 网络上时，仍是不同编号入口，不强制合并编号。

接入点的普通掉落物保留身份；由原所有者重新放置后，保持原编号。
创造模式删除无掉落时，可使用事先保存的内存卡在新接入点上恢复旧身份。
随便新放一个空接入点会分配新编号，不按名称或位置猜测它要替代哪一个旧网络。
同一身份不能同时启用两个已加载接入点；复制带 NBT 的物品时第二个显示身份重复。

断电、区块卸载、接入点被拆除不会删除仓室的目标 UUID。
服务端每秒检查已登记的无线仓室，目标恢复后尝试重连。
只访问已加载方块，不强制加载区块；两端至少要由游戏或已有区块加载器保持加载。
范围／维度没有额外人为限制，底层使用 AE 虚拟连接；跨维度实际使用仍需游戏验收。
破坏接入点与区块卸载均销毁原节点，重连只连接新节点，不复用失效的 AE 引用。

## 网络边界与权限

**一个无线仓室同时只绑定一个编号。**
AE 普通连接会将节点加入同一网格，多选网络直接建立连接可能意外合并两套网络。
用户所说“接入哪些编号”在首版解释为选择当前目标网络，不实现跨多个网络同时取料。
后续若要多网络路由，应设计独立代理与明确的选料规则，不以多条普通连接冒充隔离路由。

无线不绕过 AE 频道、电力、存储权限及原 GT 取料／输出流程。
接入点使用密集节点容量；容量受 AE 频道系统约束，不是无限频道。
无线仓室物理线缆侧关闭，线剪、旋转及配置复制不会重新打开有线侧，避免桥接另一个网络。
连接前与自动重连时检查 AE BUILD 权限，创建连接仍接受 AE 本身的安全检查。
绑定者的 AE 玩家 ID 随仓室保存；别人取得旧仓室后必须重新获得权限并绑定，不能继承原玩家权限。

接入点基础待机消耗暂设为 4 AE/t，仓室沿用原代理消耗。
尚未引入距离附加耗能、专门的无线供电成本或跨维度升级材料；这些是平衡待定项。

## 保存与注册

网络目录保存于主世界 `factoryautomation_wireless_networks` 的 WorldSavedData。
每份存档有单独世界 UUID；完整复制的测试存档会同时复制此 UUID，这属于存档副本，不是独立新世界。
离线编号暂不自动回收，避免其他网络占用编号导致误连；编号清理／删除界面留作后续。

新增 GT MetaTileEntity 默认占用 `31900` 至 `31905`。
配置文件：`config/factoryautomation-wireless.cfg`，字段 `registration.firstMetaTileId`。
启动时检查六个编号是否已占用，冲突直接报告，不覆盖其他模组注册。
这不是宣称已经获得 GTNH 官方分配的 ID；发布前应申请／确认固定段。
客户端与服务端配置必须一致，存档创建后不要修改这个起始 ID，否则已放仓室会被错误解释。

## 验证清单

自动测试覆盖：自动编号、手动编号冲突、稳定 UUID、所有者校验、搜索与排序、编号超过 65535、
存档 NBT 往返、世界身份隔离以及界面数据包序列化。
另外检查六种变体的 GUI 构建均保留原 GT 配置并接入同一网络编辑页、旧的指令道具入口已移除、
返回仓室配置请求只使用当前服务端容器记录的目标，周期性刷新不能覆盖返回操作。

2026-10-09 使用 Java 25 执行 `spotlessApply test build --offline`，全项目 **205 项测试通过**，
生成 `build/libs/factoryautomation-0.6.0-dev.jar`，核对发行类为 Java 8 字节码（major version 52）。
Gradle JVM 为 Java 25，编译器沿模板 Jabel 模式使用本机 Android Studio 附带的 Java 17，
通过构建参数 `-Porg.gradle.java.installations.paths=C:/Program Files/Android/Android Studio/jbr` 显式指定，
没有改动全局 Java 环境或模板的编译目标。
已按用户要求安装到指定实例，**尚未进行游戏内 GUI、无线取料和重连验收**；下列场景不视为已通过。

游戏内建议在新建创造模式测试存档或独立测试副本依次验证：

1. 六种仓室均能被相应多方块结构接受，空手普通右击原界面正常；右侧网络入口、统一搜索绑定页及返回箭头均可用，无需切换道具。
2. 无有线连接时，输入正确扣料，输出正确入网；样板、自动拉取、输出缓存与过滤仍正常。
3. 大量编号搜索、分页、改编号以及内存卡连续绑定；改编号不影响已有仓室。
4. 拆下并重新放置原接入点、用卡恢复新接入点、区块卸载再加载、退出重进存档均恢复绑定。
5. 重复身份不会同时接通，贴近另一网络线缆不能把网络合并。
6. 无电／无频道／撤销 BUILD 权限后停止访问，恢复后重连；非所有者不能修改仓室。
7. 与不同维度的已加载接入点连接；专用服务器运行时不加载客户端 GUI 类。
8. 输出缓存已有内容时断线及拆装，检查原 GT 缓存回收行为，没有重复输出或静默丢失。

当前机器上的 Java 已核对为 `D:/Game/MC/java/java-runtime-epsilon`，Microsoft OpenJDK 25.0.1。
项目约定的 PrismLauncher 路径在本次环境中不存在，因此构建显式传入 `-JavaDirectory`，没有修改系统环境。
此次仅按用户授权替换下述实例的 Mod 文件，未启动游戏，未改动存档。

## 安装记录

2026-10-09 将 `0.5.9-dev` 替换为 `0.6.0-dev`：

- 安装文件：`D:/Game/MC/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods/factoryautomation-0.6.0-dev.jar`。
- 旧版备份：`D:/Game/MC/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/factoryautomation-mod-backups/wireless-me-20261009-060-175123/factoryautomation-0.5.9-dev.jar`。
- 新包大小：225180 字节；SHA-256：`8EC6129EBD37824841245A53E75A52A4E682C0BB5DFFF2B7794E29A374D53F42`，与构建产物一致。
- 旧包与备份 SHA-256：`61512C6997BB9EBB461D56E01731A65C1A37310E91AD9BDC5E8EEF32323B13A9`，备份校验通过后才移除旧包。
- `mods` 中仅保留一个 Factory Automation JAR；用户游戏内验收待进行。

## 对应源码

核对的是固定版本，不跟随 master：

- [GT ME 物品输入总线](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/MTEHatchInputBusME.java)
- [GT ME 流体输入仓](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/MTEHatchInputME.java)
- [GT ME 输出代理](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/outputme/base/MTEHatchOutputMEBase.java)
- [AE 网络代理](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/me/helpers/AENetworkProxy.java)
- [AE 原生无线连接](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/tile/networking/TileWirelessBase.java)
- [AE 内存卡接口](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/api/implementations/items/IMemoryCard.java)
