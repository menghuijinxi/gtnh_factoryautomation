# 材料数量预览修复

版本：`0.5.10-dev`。目标仍为 GTNH 2.9.0-RC-1 / StructureLib 1.4.45 / StructureCompat 0.7.5。

## 问题与原因

用户报告：整组需要 2 个 UV 能源仓但只有 1 个，或需要 72 块玻璃但只有 50 块，预览仍提示充足，执行却失败。

已核对目标版本的源码及测试实例 JAR。StructureLib 的 `InventoryUtility` 会按玩家配置遍历取料器。StructureCompat 的 AE2FC、WCT 与普通 AE 无线终端取料器存在重叠；其共同的 `MEInventoryStackExtractor` 没有声明 `IS_VALID_SOURCE`，一次不足的模拟查询可能继续经过其他取料器。因为模拟不扣库存，同一份 AE 库存会再次被加进返回计数。同一个网络的多个终端也有这种情况。实际提取共享库存，第二次无法再取到这些物品。

上述 AE 路径已由回归测试复现；用户当时的具体材料来源尚未确认，因此尚不能断言它就是那次游戏内问题的触发原因。

参考：[InventoryUtility 1.4.45](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/util/InventoryUtility.java)、[MEInventoryStackExtractor 0.7.5](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/MEInventoryStackExtractor.java)、[CompatWCT 0.7.5](https://github.com/GTNewHorizons/StructureCompat/blob/0.7.5/src/main/java/net/glease/structurecompat/CompatWCT.java)。

另一个已修复的重复计数边界：StructureLib 的 EXACT 匹配视空 NBT 和无 NBT 为相同材料，原先候选去重使用原版比较，可能把同一份库存分配两遍。

## 修复行为

继续使用 `IItemSource.fromPlayer` 和原来的取料器顺序。仅在本 mod 的材料模拟查询中启用共享库存记账，以底层 AE 库存对象及精确物品/meta/NBT 为单位，扣除本次查询已预留的数量。无线终端的视图过滤器暴露底层库存身份，多个取料器或终端视图共同记账；不同网络和不同物品仍可分别计数。

记账在每次查询结束或异常时清除，不跨预览缓存数量。预览与实际提取前的整组检查都接入记账；实际取料仍沿用原 API，支付及退款流程保持逐件记录。其他调用者未进入本 mod 的模拟作用域时直接执行原提取调用。创造模式仍绕过材料源。

不足时，HUD 分别显示「需要 2、可用 1、缺 1」与「需要 72、可用 50、缺 22」；确认页显示相同可用量并禁用确认。拥有更高等级的足量部件时仍按已有跨级与能源仓优先级规则选择目标。

## 验证

新增回归测试复现重叠取料器重复模拟同一库存，覆盖 1/2 能源仓、50/72 玻璃、72/72 精确扣料、预览后库存下降、多个过滤视图、不同终端取料额度、网络及 meta/NBT 隔离、重复预览及异常清理；另覆盖空 NBT 与无 NBT 候选去重。

针对不同电压库存混算的追问，补充能源仓回归测试：同 Item、不同 metadata 的 1 个 UV 加 1 个 UHV 不足以支付整组 2 个能源仓；补足到 2 个 UHV 后整组选择 UHV。能源仓索引、目标选择与材料统计三个测试类及测试 Checkstyle 均通过。不同等级、不同安数的能源仓仍独立统计；玻璃仅允许同等级替代品合计。

Java 25 执行 `scripts/build.ps1 -Tasks @('spotlessApply', 'test', 'build', '--offline')` 成功，203 项测试全部通过，Spotless、主代码及测试 Checkstyle 通过。发行字节码保持 major version 52。使用测试实例 `structurecompat-0.7.5.jar` 核对新增重定向的调用描述符及过滤库存的字段描述符，两者匹配；尚未执行完整游戏加载或真实 AE 网络验收。

已在确认游戏关闭后替换独立 `modTest` 中的 `factoryautomation-0.5.10-dev.jar`，安装 SHA256 与构建一致：`36F5AB781B312CC3E042E01FEADB739EE9151ED023E12385C3342CE6CC95DF12`。旧 `0.5.9-dev` 备份于测试实例 `.minecraft/factoryautomation-mod-backups/material-preview-counts-20261009-0510/`。

游戏内仍需验收背包、AE 以及混合来源：缺料时检查 HUD 与确认页数量；补齐材料后检查准确扣料和整组替换。完整游戏测试由用户进行。
