# 消声仓与 TFFT 存储单元升降级

版本：`0.7.12-dev`。目标保持 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183。

## 消声仓

普通消声仓 `MTEHatchMuffler` 与高级消声仓 `MTEHatchMufflerAdvanced` 的注册项都有真实 `mTier` 和对应内部等级标记。现有检测器已经分别生成 LV～UHV 等级链；此前缺少经过核对的状态迁移适配，因此能预览而不能执行。

新增显式消声仓状态类型。普通、高级各自在自己的系列内升降级；不把两种不同过滤机制的实现自动互换，也不自动允许未经核对的子类。材料仍按方向寻找足够替换整个连锁组的最近等级，可跨级；创造模式免材料。

替换保留所有者、朝向、染色、外壳纹理、开关与输入输出设置。消声仓本身不储存 EU，零电量/零容量属于合法状态；此例外只适用于明确登记的消声仓，原有能源仓仍使用正容量检查。其 `mActive` 是多方块控制器的排气和粒子信号，保留这个信号，不把它视为消声仓正在加工配方。真实配方进度、流体、覆盖板和权限检查仍沿用现有规则。

高级消声仓的过滤器可以原样保留，包括 NBT 与磨损。只接受原模组认可的目标过滤器：IV 及以上需要 T2 过滤器；低等级的 T1 过滤器不能自动迁入这些高等级仓，需要先取出或换成 T2。其他库存不自动迁移。状态写回后核对完整库存和配置；替换失败继续使用现有事务回滚。

## TFFT 存储单元

TFFT 存储单元属于 KekzTech。虽然有 `field` 投影通道，本基线未为该通道登记指示物，单纯读取 `ChannelDescription` 会得到空列表。新增适配直接读取 `MTETankTFFT.Field.VALUES`，按原结构与物品提示共同使用的“枚举序号 + 1”放置约定生成 T1～T10 十档关系。这是明确的版本 API 映射，不通过下一 metadata 猜测升级目标。

只接入实际的 `Blocks.tfftStorageField`，校验物品为可准确放置的 `ItemBlock`，无 TileEntity。meta 0 是外层机械方块，不是存储单元，不进入等级链；不存在的 meta 不生成目标。每档保留其原物品与图标。

支持升级、降级、连锁半径、相同等级方块扫描、目标图标、材料数量与跨级库存选料。不同等级的库存不能合计支付同一连锁组。只替换结构中的存储单元，不改写 TFFT 控制器的流体数据。

原控制器在结构重检后重算容量与运行耗电，允许混合不同等级的存储单元。升级后的耗电变化仍由原机器处理。降级使容量下降时，`MTETankTFFT.setCapacity()` 会截断超过每种流体新容量的储量，这是原模组行为；满罐降级前应先转移超量流体。

## 验证范围

回归覆盖 T1～T10 完整双向链与边界、外层机械方块排除、创造免材料、跨级库存选择、不同等级数量不能合计、放置 metadata 校验、TileEntity 排除，以及普通/高级消声仓系列隔离、零 EU 容量、过滤器完整 NBT 和磨损保留。

实际多方块重新成型、排气与 TFFT 流体容量变化，仍需在独立测试实例内验收。

Java 25 执行 `scripts/build.ps1 -Tasks spotlessApply,test,build,--offline` 成功，344 项测试全部通过，格式与 Checkstyle 检查通过；发行 JAR 内 171 个本项目类保持 Java 8 字节码。单元测试增加目标版本 ModularUI/ModularUI2 的只读运行依赖，用于加载原生消声仓的接口层级；游戏 JAR 不包含这些依赖。

已替换独立测试实例 `.minecraft/mods/factoryautomation-0.7.12-dev.jar`，与构建产物 SHA256 一致：`6945CEA651B17C66161B6B853C225155C3F369C09E39A2FC5ED6767392EE14DD`。旧版移入 `.minecraft/factoryautomation-mod-backups/muffler-tfft-20261011-124050/` 并核对哈希，mods 中只保留一个本 mod JAR。本次未启动游戏。

## 对应版本源码

- [普通消声仓](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTEHatchMuffler.java)
- [高级消声仓及过滤器规则](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gtPlusPlus/xmod/gregtech/api/metatileentity/implementations/MTEHatchMufflerAdvanced.java)
- [TFFT 等级、结构校验及容量重算](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/kekztech/common/tileentities/MTETankTFFT.java)
- [TFFT 方块变体](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/kekztech/common/blocks/BlockTFFTStorageField.java)
