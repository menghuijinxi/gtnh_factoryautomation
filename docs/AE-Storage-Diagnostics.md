# AE 存储诊断仪

版本：`0.9.24-dev`。基线：GTNH 2.9.0-RC-1、GT 5.09.54.183、AE2 rv3-beta-1073-GTNH、AE2FC 1.5.110-gtnh。

## 使用与排查

用 AE 网络工具和红石比较器无序合成 **AE 存储诊断仪**。也可在 NEI 搜索该名称。
右键已连接的 AE 设备、编号网络接入点、无线设备、ME 输入总线／仓，或者已经成型的 GT 多方块主控制器。
主控制器读取其已登记的 ME 输入总线和输入仓所在网络，不需要玩家逐一寻找存储总线。

页面按组列出可疑存储总线、所接目标坐标、维度和朝向，并区分无线和流体版本。
鼠标放在一行上可查看同组其他位置。点击“高亮此组”或“高亮全部”后关闭页面，
在场景中使用 AE 接口终端相同的红色闪烁描边，高亮持续固定 **30 秒**，可以透过其他方块查看。
若有位置位于其他维度，聊天会提示该维度及坐标；玩家到相应维度后才能看到描边。
同一电缆方块上的多个部件共用方块级描边，使用页面中的朝向区分具体部件。

排查时暂停受影响机器，对每组连接仅保留一条读取同一库存的路径，再重新检查并启动机器验证。
两个存储总线即使贴着不同 ME 接口，只要接口属于同一子网络，依然是重复读取路径。
正常的单条“存储总线 → 子网络接口”连接不会列为异常。
工具不会自动拆除或关闭任何总线，也不会提取材料；过滤条件互不重叠的多条路径可能是有意设计，
因此结果表示结构上的重复读取风险，不能证明某一总线必然造成当前配方失败。

## 检测范围与实现

只按需扫描 AE 的已登记网络节点，按机器类筛选 `PartStorageBus` 及其子类，
覆盖原版物品存储总线、AE2FC 流体存储总线和 Factory Automation 托管的无线部件。
使用真实在线状态、访问模式、原生存储 handler 和 `PartStorageBus.getConnectedGrid()` 获取子网络。
不按显示名称、附近方块或猜测的网络编号构建关系。
逐个网络检查 AE 的 `ISecurityGrid.hasPermission(player, BUILD)`；无权限的网络不返回内部设备位置。
已生成结果在翻页时重新检查权限，禁止通过旧快照获取新近禁止访问的网络位置。

物品与流体分开构建有向关系：

- 同一容器坐标的多个读取入口。
- 同一 AE 子网络的多条直接或间接路径，包括汇合后再次读取同一网络的连接。
- 存储连接构成的循环，标出环路成员，不把环路外正常的共享入口算进去。

图遍历使用显式队列和栈，避免递归深度及路径组合膨胀。每次检查最多扫描 256 个网络、
16,384 条存储总线，显示最多 128 组、1,024 行；超限明确提示结果不完整。
不加载目标区块；离线总线、无权限子网络或读取失败的位置计入跳过数。
写入专用总线不会被视作重复读取入口。特殊外部库存（例如不同坐标共用的多方块库存）
目前只按所接容器坐标判断，未适配的第三方总线也不在覆盖范围内。

高亮直接调用 `appeng.client.render.highlighter.BlockPosHighlighter`，
仅客户端使用 accessor 设置 `expireHighlightTime`，沿用 AE 的渲染状态保存和恢复。
网络消息只传分页诊断结果及坐标，不传库存或样板内容。

## 报错对应关系

截图中的 `stocking_bus_fail_extraction` 来自 GT `MTEHatchInputBusME.endRecipeProcessing`。
GT 配方先使用模拟可取库存，结算时调用 `Platform.poweredExtraction`；若无法访问网络，
或者返回数量不等于配方预期数量，就停机并显示此提示。
GT 的文本举例说明多个存储总线读取同一库存，但该提示本身不是重复连接检测。
网络断电、频道／网络变化、共享库存被其他设备同时取走也可能产生相同提示。
工具定位的是其中可静态检查的存储拓扑问题。

源码依据：

- [GT 存储输入总线结算](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/MTEHatchInputBusME.java)
- [AE 存储总线](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/parts/misc/PartStorageBus.java)
- [AE 接口终端高亮](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/client/render/highlighter/BlockPosHighlighter.java)

验证覆盖普通子网络链、同容器多个面、不同接口连接同一子网、菱形汇合、环路、
无线主机、物品／流体隔离、在线／读写条件、权限撤销、卸载目标、协议坐标保存及高亮去重。
实际游戏中的网络诊断与描边外观仍待玩家验收。

`scripts/build.ps1` 使用 Java 25 完成 `test build`，主工程 **644 项测试全部通过**，其中新增诊断测试 20 项。
发行文件为 `build/libs/factoryautomation-0.9.24-dev.jar`；客户端与服务端需要同时更新以使用新增道具和诊断消息。
发行包保留 Java 8 字节码目标，不打包 AE、AE2FC 或 BuildCraft 依赖。
