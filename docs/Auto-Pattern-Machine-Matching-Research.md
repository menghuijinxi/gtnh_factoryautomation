# 自动投放样板：机器能力与配方限制调研

调研日期：2026-10-15。目标版本：GTNH 2.9.0-RC-1，GregTech 5.09.54.183。

## 结论

可以建立通用的机器匹配流程，依据原生配方表、当前模式、配方限制和实际输入路径选择接口。GT 已有 `RecipeMapWorkable` 和 `ProcessingLogic` 等公共基础；但已核对的目标版本 API 没有一个覆盖所有机器、保证无副作用的“能否执行这条配方”查询。

因此，通用候选发现可以直接复用原生接口；完整能力判断需要补充只读查询边界。不能把 `getAvailableRecipeMaps()` 当成当前模式，也不能直接调用机器的执行流程试配方。对未能安全验证的条件应返回“无法确认”及原因。

## 调研时原实现的缺口

项目 `PatternTargets.find()` 只扫描成型且 `multi.getRecipeMap() == recipe.map` 的多方块机器，再关联其输入总线、输入仓与双输入仓。后续主要校验电压、输入路径和不消耗物品。

这已经会读取精密组装机的当前模式，并非完全不支持该机器。若机器已处于普通组装模式，当前代码原则上可以发现它。因此，用户遇到的拒绝投放还不能仅归因于缺少机器兼容；需要继续记录控制器关联、成型状态、实际模式、配方表、输入面、流体路径及电路/模具条件，确定在哪一步被排除。

目前可以直接确认的能力判断缺口：

- 相同配方表下的附加限制未校验，例如压缩等级。
- 用 `getMaxInputVoltage()` 与配方 EU/t 比较，不能完整表示机器原生的等级限制、电流和超频规则。
- 只返回成功目标，丢失模式错误、目标总线未配置电路等拒绝原因。
- 在扫描阶段即按当前配方表排除，无法区分“完全不支持”和“支持但模式不符”。

## 已核实的原生规则

### 精密组装机

`MTEPreciseAssembler.getRecipeMap()` 按当前模式返回 `preciseAssemblerRecipes` 或 `assemblerRecipes`；`getAvailableRecipeMaps()` 声明两张表。精密模式另有外壳等级检查；供电能力还受机器等级限制，不能只看能源仓。依据：[目标版本源码](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/goodgenerator/blocks/tileEntity/MTEPreciseAssembler.java)。

目标行为：精密配方选择当前处于精密模式的机器，普通组装配方选择当前处于组装模式的机器。其他模式只用于解释拒绝原因。投放样板时自动切换整台机器模式，可能影响已有样板，不应隐式进行。

### 压缩机与热等静压装置

以下机器共用 `compressorRecipes`，但能力不同：

| 配方元数据 `COMPRESSION_TIER` | 原生限制 |
| --- | --- |
| 0 或未设置 | 普通压缩配方；普通压缩机、大型电动压缩机和热等静压装置均可作为能力候选 |
| 1 | 普通压缩机和大型电动压缩机拒绝；热等静压装置可执行，另有过热条件 |
| 2 | 热等静压装置也拒绝；需要稳定黑洞相关能力 |

依据：[单方块机器基类](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTEBasicMachine.java)、[大型电动压缩机](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/multi/compressor/MTEIndustrialCompressor.java)、[热等静压装置](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/multi/compressor/MTEHIPCompressor.java)、[压缩等级定义](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/recipe/metadata/CompressionTierKey.java)。此表描述已核实的正常等级 0、1、2，不推断未知等级。

仅比较配方表会把需要热等静压的配方投给普通压缩机。这个案例主要是误选能力不足的机器，和多模式机器的候选发现问题不同。

### 原生校验的副作用

`ProcessingLogic.process()` 会进入材料消耗与开工流程；`MTEMultiBlockBase.checkProcessing()` 还会设置机器工作状态。不能拿真实机器直接模拟执行。依据：[ProcessingLogic](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/logic/ProcessingLogic.java)、[多方块机器基类](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTEMultiBlockBase.java)。

`validateRecipe()` 也不是保证纯查询的协议。例如黑洞压缩机的实现会修改外层控制器字段，其 `setupProcessingLogic()` 还会取用催化物；热等静压装置的过热拒绝则位于 `onRecipeStart()`。因此，创建新的 ProcessingLogic 或只复制输入物品，也不能自动保证任意机器检查无副作用。依据：[黑洞压缩机](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/tileentities/machines/multi/compressor/MTEBlackHoleCompressor.java)、前述热等静压装置与 ProcessingLogic 源码。

## 建议的公共设计

将检查封装为网页和客户端共用的 `MachineRecipeProbe`（拟议接口），输入为目标配方、控制器和实际输入端点，返回支持、拒绝或无法确认，并携带原因。

1. **发现候选。** 通过原生 `RecipeMapWorkable.getAvailableRecipeMaps()` 获取机器声明的能力范围，保留可能的多模式目标。该方法原本也供 NEI 注册机器催化剂使用，并不保证某一模式下每条配方都可执行。依据：[RecipeMapWorkable](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/interfaces/tileentity/RecipeMapWorkable.java)。
2. **检查当前路由。** 对常规机器读取当前 `getRecipeMap()`；对由电路等输入选择配方表的执行框架，需要识别其实际选择方式。仅凭所有可用表包含目标表，不得判定当前可执行。
3. **核实实际配方。** 对输入副本使用原生配方查询，核对最终选中的配方和预期产物，保留原生矿辞、NBT、流体和特殊槽规则。查询成功仍需继续判断机器限制。
4. **补充只读能力校验。** 优先复用经审查可安全调用的原生检查；把模式、功率、机器等级、配方元数据等原因统一返回。对修改控制器或世界的检查，需要原生代码提供/拆分只读方法，或单独提供明确的只读能力实现。不能通过一个通用 Invoker 把所有 `validateRecipe()` 直接视为安全查询。
5. **核实输入端点。** 校验电路、模具等是否配置在本次选中的总线及其可共享范围，确认接口确实能把物品、流体送进该机器。
6. **排序和再次校验。** 在已确认兼容的候选中选合适目标；真正写入样板前重新核对模式与端点，防止扫描后玩家改动机器。

把匹配流程做成公共服务可以避免维护“组装机对应哪些机器”的名称/ID 列表。但机器特有条件目前分散在原生 Java 代码中，单靠通用配方表接口不能自动推导全部条件。若要求任意机器都能完整复用自己的判断，长期方案是在 GT 执行框架中提供明确的只读探测协议，并让特殊机器将能力判断与开工副作用分离；这需要上游或相应机器实现配合。

建议区分两种结果：**能力兼容**用于选择样板长期存放的位置，**当前运行条件**用于提示过热等暂时状态。两者不应都折叠成“找不到接口”；具体暂时状态是否阻止投放，应在实现时明确。

## 实现前应覆盖的验证

- 普通组装配方在精密组装机普通模式成功匹配；精密模式拒绝并给出原因，反向同理。
- 精密配方的机器/外壳等级不足时拒绝，不能只凭能源仓通过。
- 压缩等级 1 不投到普通压缩机；等级 2 不投到热等静压装置。
- 总线电路不符、模具缺失、流体路径不通、接口面对多个不兼容接收端时，分别给出原因。
- 探测前后库存、流体、机器进度、控制器字段和世界状态不变。
- 扫描后切换模式时，写入前的复核能阻止错误投放。

## 首版实现

按讨论最终采用自定义只读规则，集中于 `MachineRecipeChecks`，通过 `PatternTargets.search()` 返回目标及拒绝原因，供网页和未来游戏入口共用。候选发现保留其他模式；当前配方表、精密组装机外壳等级及实际电压上限、压缩等级和热等静压装置过热状态分别核对，不执行原生加工校验。总线索引纳入所有已加载多方块控制器，避免漏掉其他模式下共用同一输入仓的控制器。

首版热等静压装置过热时拒绝投放等级 1 配方，提示冷却后重试；等级 2 配方暂时要求手动配置黑洞压缩机，不根据相同配方表推断其能力。其他机器保持已有通用规则，尚未穷尽其线圈、环境、研究等专用条件；本次没有实现建议中的完整原生配方查找复核。

新增测试直接使用目标开发 JAR 的精密组装机、普通机器、大型电动压缩机和热等静压装置类型，覆盖模式、外壳／有效电压、压缩等级、过热、共用输入仓、未成型结构及写入前复核和退款。测试不运行机器执行函数，核对输入物品与进度未变化。完整整合包中的实际加工仍需游戏验收，普通组装模式下原先无法投放的具体现场原因可由新错误提示继续定位。
