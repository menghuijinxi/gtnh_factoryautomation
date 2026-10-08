# CropsNH 苗床与分级组件适配

版本：`0.4.2-dev`。核对日期：2026-10-08。目标仍为 GTNH 2.9.0-RC-1，本地日常实例和独立 modTest 均安装 `cropsnh-2.0.129.jar`。

## 原因及 API

原检测器只读取 GT 的线圈、外壳、玻璃注册表与 MetaTileEntity 原型。苗床是 CropsNH 自己注册的普通方块，未进入这些 GT 表，因此不会出现升级预览。

目标版本的 [CropsNHBlockIndustrialFarmTiredComponent](https://github.com/GTNewHorizons/CropsNH/blob/2.0.129/src/main/java/com/gtnewhorizon/cropsnh/blocks/abstracts/CropsNHBlockIndustrialFarmTiredComponent.java) 提供 `getStructureBlocks()` 和 `getTier(meta)`；工业农场的 [chainAllTiredComponents](https://github.com/GTNewHorizons/CropsNH/blob/2.0.129/src/main/java/com/gtnewhorizon/cropsnh/tileentity/multi/MTEIndustrialFarm.java) 也使用这两个接口进行结构检测和投影。已用本地安装 JAR 的 `javap` 交叉确认接口签名。

新适配器遍历实际 Block 注册表，筛选该基类的实例，读取它们已经注册的结构变体，再调用等级接口。每个注册方块单独成系列，升级、降级均沿已有排序索引寻找相邻实际等级，不按显示名称或 metadata 加一猜测；空缺和多目标仍拒绝自动执行。不创建或重新注册 CropsNH 方块。

## 支持范围

| 组件 | 目标版本实际登记范围 |
| --- | --- |
| 苗床 | MV 至 UXV |
| 环境增强组件 | MV 至 UXV |
| 成长加速组件 | MV 至 UXV |
| 肥料组件 | MV 至 UXV |
| 高级收获组件 | MV 至 UXV |
| 超频成长加速组件 | ZPM 至 UXV |

上述六种方块都是无 TileEntity 的分级结构组件，共 67 个变体。无等级的农业砖外壳、作物架、种子不加入升级链。普通成长加速组件与超频组件保持独立系列，不因等级相同互相替换。

检测入口、文本与图标预览、材料不足提示、确认页、相连相同方块扫描、创造免材料、生存按全息投影来源取料，以及失败回滚均沿用现有流程。源位置存在 TileEntity 或目标具有 TileEntity 时仍拒绝普通方块替换。

CropsNH 是可选运行集成：编译 API 固定 `2.0.129:dev`，关闭传递依赖；仅在 `Loader.isModLoaded("cropsnh")` 时调用独立适配器，发行 JAR 不打包 CropsNH。FML 排序声明 `after:cropsnh`，索引仍在服务器开始和客户端进入世界后建立。

## 农场结构边界

本功能只升级所选组件及六面相连的相同 Block/meta。工业农场仍要求苗床与升级组件满足同一结构等级，并按等级确定切片长度；升级苗床不会自动延长整座农场，也不会连带升级不同类型或不相连的组件。原控制器、种子与机器库存不被重建或迁移；整座农场是否重新成型由 CropsNH 自身结构检查决定。

## 验证

新增测试覆盖完整苗床双向等级链及上下边界、不同组件类型隔离、超频组件的 ZPM 下边界、非连续 metadata 按 API 等级排序，以及无效/未登记变体与等级空缺。

`spotlessApply` 与完整 `test build` 检查通过，共 78 项测试无失败、无错误。新测试验证登记数据转换与升级索引规则，尚未运行完整游戏。发行适配器 major version 为 52，并已核对其直接调用目标 API 的 `getStructureBlocks()` / `getTier(int)`；JAR 未包含 CropsNH 类。

首次 Gradle 下载开发 API 时遇到 Java TLS 连接停滞，已从 GTNH 官方 Maven 仓库取得同一 `CropsNH-2.0.129-dev.jar` 并填入本机 Gradle 缓存。其 SHA-256 为 `393F567460EB294C1F64F668129CA9E629DA589AEC82C7A898F42D1B568EAE95`，与官方 `.module` 发布元数据一致，随后 Gradle 正常解析。未切换 mod 版本或更改系统网络设置。

用户游戏验证可先对三个相连 MV 苗床测试升级到 HV、再降回 MV；创造模式无需部件，生存只准备两个 HV 苗床应提示需要 3、缺少 1，补足后成功并回收 MV 苗床。不同等级苗床、农业砖外壳和其他组件不应被连带替换。完整工业农场需要另外调整各组件等级和结构长度。

## 测试实例安装

已替换 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.4.2-dev.jar`，仅保留一个本 mod JAR。构建与安装文件 SHA-256 均为 `F87B123DE1F1B68BBD158A84F750D4E0170471E28DB66BB0A19794F80D7126C6`。旧版 `0.4.1-dev` 保存在 `.minecraft/factoryautomation-mod-backups/cropsnh-20261008-042/`。安装时游戏未运行；未启动游戏、修改日常实例或存档。
