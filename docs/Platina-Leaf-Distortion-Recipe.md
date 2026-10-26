# 铂叶子深度化学扭曲配方

版本：`0.9.70-platina-leaf.1`。目标为 GTNH `2.9.0-RC-1`、GregTech `5.09.54.183`、TST `0.8.0-RC1.4`、CropsNH `2.0.129`。

## 配方

在 TST 深度化学扭曲配方表中新增铂叶子版本，原来的铂金属粉配方保留。只把消耗的 **28 份铂金属粉**替换成 **252 个铂叶子**，其他项目沿用已注册的原配方。

| 项目 | 新配方 |
| --- | --- |
| 固体消耗 | 铂叶子 ×252，可分放在多个堆叠中 |
| 催化剂 | 原配方的 Radox 聚合物透镜，不消耗 |
| 气体输入 | 氯气 3,760 L，氧气 45,000 L |
| 固体输出 | 铂粉 ×20，铂残渣 ×20，钯金属粉 ×36 |
| 流体输出 | 无 |
| 耗时 | 400 tick，20 秒 |
| 耗电 | 1,920 EU/t，总计 768,000 EU |
| 炉温 | 9,900 K，沿用深度化学扭曲仪原有线圈要求 |

输入、输出概率以及配方分类也沿用原配方。不会将原配方改为需要同时提供铂叶子和铂金属粉。

## 依赖核对

- **没有新增 Gradle 编译依赖、必装 mod 或打包进去的第三方实现。**
- TST 和 CropsNH 是此配方生效的条件；任何一个未安装时直接跳过，工厂自动化模组仍可按原来的依赖要求加载。
- Forge 声明增加 `after:TwistSpaceTechnology`，只是可选加载顺序；已有的 `after:cropsnh` 保留。没有添加 `required-after:TwistSpaceTechnology` 或 `required-after:cropsnh`。
- 兼容代码使用现有的 GregTech `RecipeMap.ALL_RECIPE_MAPS` 和 Forge 物品注册表，不引用 TST 或 CropsNH 的 Java 类型。
- 本地 JAR 核对确认 TST 在 `FMLLoadCompleteEvent` 中注册此配方，因此兼容代码在该阶段且排在 TST 之后执行，客户端和服务端都会注册。
- 铂叶子在 CropsNH `2.0.129` 中为 `cropsnh:materialLeaf` 的 metadata `12`；注册前还核对其未本地化标识 `item.cropsnh:materialLeaf.platinaLeaf`，避免静默使用错误变种。
- 配方表键为 `tst.common.recipe.IntensifyChemicalDistorterRecipeMap.name`。先匹配原配方的实际铂金属粉、气体用量、耗时、电压及温度，再复制并替换消耗物品；原配方缺失、无法唯一确定或出现本次未覆盖的元数据时记录日志并跳过。
- 已存在消耗铂叶子的扭曲配方时不重复添加，兼容整合包脚本或其他扩展的既有注册。

本地核对依据为已安装 JAR 的 `mcmod.info`、配方池、配方表、`CommonProxy`、CropsNH `MaterialLeafLoader` 与 `ItemMaterialLeaf` 的字节码。上游项目：[TST](https://github.com/Nxer/Twist-Space-Technology-Mod)、[CropsNH](https://github.com/GTNewHorizons/CropsNH)。

## 验证

- 使用 `scripts/build.ps1`，Java 25 运行 Gradle 和测试，保留模板 Java 8 发行字节码目标。
- 单元测试在没有 TST 和 CropsNH 的运行 classpath 中覆盖兼容入口，确认缺少可选模组时不会解析其类或访问配方注册表。配方复制和原生扣料在完整游戏环境中验证，避免无游戏夹具初始化 GT 的共享状态。
- `scripts/research/RunPlatinaLeafGameProbe.ps1` 在独立的 `modTest` 实例验证真实配方表、原配方保留、精确输出和运行参数、重复注册、252 个叶子分堆查找与原生扣料、251 个叶子和低电压拒绝运行。
- 游戏探针仅加载配方表，不打开任何存档；测试结束恢复测试实例的原 mod 与临时配置。

2026-10-25 构建通过，主测试集共 891 项，890 项通过、1 项原有测试跳过，无失败或错误。发行 JAR 的配方兼容类为 Java 8 字节码（major 52），没有打包 TST 或 CropsNH 的类。

产物：`build/libs/factoryautomation-0.9.70-platina-leaf.1.jar`。

SHA-256：`B83CBB22DA69E60F34A8F99674C3F2BCE00F298B6427F84573B61FA6F6876BA0`。

独立游戏探针记录：`build/verification/platina-leaf-20261025-135150/complete.txt`，25 项检查全部通过。已验证原配方和原产出保留，252 个叶子以 `64 + 64 + 64 + 60` 分堆可被原生配方查找和扣料识别，251 个叶子及不足电压均被拒绝，透镜保留，气体按原量扣除，重复注册不产生第二条配方。

测试用 JAR 的 SHA-256 与发行产物一致。探针正常退出，`modTest` 原工厂自动化 JAR 已恢复，TST 配置逐字节恢复，临时探针已移出 `mods`；没有打开存档，也没有更改日常游玩实例。
