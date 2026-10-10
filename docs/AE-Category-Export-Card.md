# AE 类别输出卡

目标版本：GTNH 2.9.0-RC-1 / AE2 rv3-beta-1073-GTNH。随 Factory Automation `0.5.0-dev` 提供；当前开发版为 `0.7.2-dev`。

## 使用

1. 在 NEI 搜索“类别输出卡”，或使用 **AE 高级卡 + 红石比较器**无序合成。
2. 手持卡片右键空气，勾选一个或多个类别。支持“清空选择”；上一页、下一页循环翻页，首页向前回到末页，末页向后回到首页。页码显示当前位置，翻页不会清除选择，修改自动保存在当前卡片上。
3. 将卡片装入 **ME 物品输出总线的升级槽**，总线朝向接收容器。无需在总线的样板槽摆放各材质装备。
4. 总线输出符合任意一个所选类别的现有库存。空选择不输出任何物品。重新设置时取出卡片，手持右键修改后装回。

每个输出总线最多一张类别卡；与矿典过滤卡共享唯一过滤卡名额。可以同时安装速度、超级速度、红石卡等普通升级卡。类别模式不使用样板槽和模糊卡，不按类别发起自动合成；若设置为“仅合成”，不会输出库存。流体输出总线、输入总线和存储总线不支持此卡。

## 类别与识别

当前有 30 类：剑、弓、头盔、胸甲、护腿、靴子、镐、斧、铲、锄、剪刀、钓鱼竿、其他工具、食物、方块、矿石、锭、粒、普通粉末、宝石、板、小撮粉末、小堆粉末，以及下表七种矿物处理类别。三页双向循环选择。装备类别分别勾选；已移除“选全部盔甲”和“选全部装备”按钮。

装备使用 Minecraft 类型、盔甲部位和 Forge 工具类别识别，不使用显示名称或正则。普通铁剑、金剑、钻石剑、以及继承相应类型的模组装备自动归类，附魔、名称和剩余耐久不影响匹配。识别缓存保留 subtype metadata，避免将一个模组物品 ID 下的不同工具混淆。

另外核对了本实例的 TConstruct 1.14.115-GTNH：阔刃剑、长剑、迅捷剑、弯刀、劈刀和匕首归入剑，弓及部分采掘工具按具体类族归类；鹤嘴锄同时属于锄、斧和铲。其余匠魂 ToolCore、GT MetaGeneratedTool 归入其他工具。使用独立装备 API、NBT 决定装备类别、并且未提供标准工具类别的其他模组物品可能需要后续适配，不能保证所有自定义装备都被标准类型覆盖。

材料类别内部读取已登记矿典前缀：`ore`、`ingot`、`nugget`、`dust`、`gem`、`plate`；包含小撮/小堆粉末和双重/致密板。玩家只需点击中文类别，无需输入矿典、表达式或正则。一个物品可以属于多个类别，例如矿石也属于方块；多选采用“或”关系。

`0.5.2-dev` 增加独立的小撮（`dustTiny`）和小堆（`dustSmall`）选项。批量合成时只勾选这两个类别，可将小粉末送往合成设备，同时排除成品普通粉末。当时的“粉末（所有尺寸）”匹配全部 `dust` 前缀；该宽泛选项已在 `0.7.2-dev` 删除，规则见下文。新类别追加在原有类别之后，不改变旧卡片的 NBT 位序。

`0.5.3-dev` 补充“普通粉末”，匹配标准 `dust` 材料，排除小撮、小堆以及 GT 的不纯、纯净、精炼粉末前缀。该旧选项在 `0.7.2-dev` 合并为唯一的“普通粉末”，已有选择自动迁移。

`0.7.1-dev` 将矿物处理阶段分为独立选项：

| 界面类别 | 匹配规则 |
| --- | --- |
| 粉碎的矿石 | `crushed`，排除下述宝石路线 |
| 洗净的粉碎矿石 | `crushedPurified`，排除下述宝石路线 |
| 离心的矿石 | `crushedCentrifuged`，包含离心后的宝石矿石 |
| 洗净的粉末 | `dustPure` |
| 肮脏的粉末 | `dustImpure` |
| 粉碎的宝石矿石 | `crushed`，且该材料有有效筛矿机洗净矿石配方 |
| 洗净的宝石矿石 | `crushedPurified`，且该材料有有效筛矿机配方 |

GT 的普通矿石和宝石矿石使用相同的粉碎／洗净前缀。因此宝石路线读取实际登记的筛矿机配方，
以洗净输入的矿典材料名建立集合；不按显示名、固定宝石名单或材质枚举判断，兼容附属模组登记的材料。
停用配方和展示用假配方不计入。七个新选项之间不重叠，普通／宝石路线可以分别送入不同机器；
离心后合并为“离心的矿石”。原来的“矿石”“宝石”“普通粉末”不会吸收这些中间阶段。

`0.7.2-dev` 删除“粉末（所有尺寸）”，对应位置改为唯一的“普通粉末”。粉末、小撮、小堆、洗净粉末、
肮脏粉末分别匹配，普通粉末不会包含其他尺寸或处理阶段；`dustRefined` 也不混入普通粉末。
旧卡片的“所有尺寸”和旧“普通粉末”均归并为“普通粉末”，其余独立选择保留，不自动增加洗净／肮脏选项。
保存时移除旧普通粉末的重复位，界面、提示和服务端操作仅开放 30 个有效类别。

粉碎机的卡选择“洗净的粉碎矿石”“离心的矿石”，就不会把“洗净的宝石矿石”送入粉碎机。
若还需粉碎原矿，可另外勾选“矿石”。筛矿机的卡只选择“洗净的宝石矿石”。
这是输出卡的取料过滤，其他管道或手动投入仍由机器本身处理。

新增类别仅追加到旧位序之后，旧卡片无需重做。内部保留删除选项的旧位置，其他类别不移动；
30 个有效类别紧凑排列为三页，双向循环翻页。
最高有效类别仍使用已有整数 NBT 和两个 16 位同步包，保留高位的多选设置。
筛矿机材料集合每个服务端会话只建立一次，退出存档后清空；运行时通过集合查询和原分类缓存匹配，
不在每次输出时扫描配方或全网库存。

输出仍使用原物品的完整 damage/NBT，不改造、不剥除附魔，也不会把金剑转换成铁剑。

## 性能与 AE 接入

- 每个 ME 物品 monitor 共用一个类别索引和监听器，多张卡、多条总线不会分别扫描全网。
- 首次使用及 AE 全量列表/网络拓扑变更时建立索引。普通物品变化只查询受影响的精确物品，随后更新类别桶；AE 标准 NetworkMonitor 无需为每次输出重建完整物品列表。
- 分类按 Item 和有效 subtype 缓存。同一把剑的一万个耐久/附魔变种只进行一次类型与矿典分类。
- 每次总线工作最多尝试 128 个候选，类别与候选都轮换，容器满或大量物品不能插入时仍有工作量上限。游标会继续推进，不只反复尝试列表开头。
- 候选插入、更新和移除按哈希表和桶索引进行，移除采用尾项交换。查询只读取选中类别的桶，不遍历无关库存。物品属于多个选中类别时可能重复尝试，但不重复提取超出真实库存的物品。
- 实际取料复用 AE `pushItemIntoTarget`，遵守能量、访问来源、总线吞吐量、容器插入和失败退回逻辑。单次尝试上限限制的是候选数量，不是一次只输出 128 个物品。
- 个别第三方自定义 monitor 使用列表更新回调兜底，在再次工作时重建索引；AE 外部网络或某些存储适配器的精确物品查询开销仍取决于其实现。
- 服务端关闭时解绑监听器并清理索引，避免切换存档后复用旧网络数据。

AE 的升级种类是固定枚举，没有供附属模组注册新过滤类型的接口。本卡实现 `IUpgradeModule`，使用其已有的独占过滤名额；通过 UniMixins 的 late mixin 仅接管安装本卡的物品输出总线过滤分支，并限制安装位置。普通矿典卡继续使用 AE 原逻辑。类别卡的正则编辑按钮隐藏，设置通过卡片自身界面完成。

## 验证

使用 Java 25 执行 `scripts/build.ps1 -Tasks @('spotlessApply','test','build','--offline')`，保留 Java 8 发行字节码。`0.5.3-dev` 的 115 项测试通过（包含既有升级测试）。自动测试覆盖多材质装备、盔甲部位、附魔/耐久缓存、subtype、设置复制、多类别在原版有符号短整数数据包中的同步、空选择、候选动态增删、上万无关项和跨工作周期轮换。新增验证小撮/小堆输出排除普通粉末、普通粉末排除尺寸及处理阶段变种，以及原版按钮遍历下单次点击只移动一页、双向循环、选择不丢失和两个全选按钮已删除。另核对正式 JAR 的 mixin 配置、refmap 和目标版本 AE 的方法签名。

`0.7.1-dev` 进一步验证七个处理类别互不混用、附属模组宝石材料不依赖 GT 枚举、旧卡片原始 NBT 兼容、
最高类别位的保存与短整数同步、四页双向循环、处理阶段库存增删及上万无关物品的候选隔离。
完整构建、Spotless、Checkstyle 及全部 246 项测试通过，零失败、零错误、零跳过。

`0.7.2-dev` 完整构建、Spotless、Checkstyle 和全部 247 项测试通过，零失败、零错误、零跳过。
新增验证粉碎机候选只含普通洗净／离心矿石，钻石、红宝石的洗净矿石留在宝石分类；
普通粉末排除尺寸与处理阶段、旧粉末选择自动合并、高位同步，以及去掉重复选项后的三页循环。
游戏内验收：将铁与钻石的粉碎／洗净矿石、离心矿石、洗净／肮脏粉末、普通粉末同时放入 ME 网络，
七张卡分别单选新增类别并输出至不同箱子，确认各工序互不混用；重进存档和复制卡片后选择保持。
洗净宝石矿石应能进入筛矿机；附属模组材料按已登记的相同工序验证。

对应目标源码：[矿物处理前缀](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/enums/OrePrefixes.java)、[洗净矿石的筛矿机路线](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/loaders/oreprocessing/ProcessingCrushedOre.java)。

2026-10-10 确认测试游戏关闭后，已安装
`D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.1-dev.jar`，
286314 字节，SHA-256 `56F6ADDCBBB3D38E910438B1BED4FFB6DE479F274EB29F22FAFF469558BE1A19`。
旧 `0.7.0-dev` 完整备份到测试实例的
`.minecraft/factoryautomation-mod-backups/category-ore-stages-20261010-092115/`。
复制前后及备份文件哈希一致，mods 中仅保留一份 Factory Automation；未启动游戏或修改存档。

随后确认游戏仍已关闭，替换为
`D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.7.2-dev.jar`，
287089 字节，SHA-256 `BBB96EA4234AA98CE0BCE793FD244DAB90772CA8DC0065467D7BF8302B825E9A`。
旧 `0.7.1-dev` 完整备份到测试实例的
`.minecraft/factoryautomation-mod-backups/category-normal-dust-20261010-093521/`。
安装与备份哈希核对通过，游戏内验收仍由用户完成。

翻页原问题来自在 `actionPerformed` 内重新创建 `buttonList`：原版 `GuiScreen.mouseClicked` 仍按索引遍历，可继续点击同位置的新按钮，尤其从末页返回类别较多的页面时会再翻一页。现在创建固定按钮列表，翻页仅更新类别按钮可见性和标签，不重新初始化 GUI 或容器。

最初安装的 `0.5.0-dev` SHA256 为 `039F8FFC519B78E2DACD875B1557A61E20CEF8395F9291BCC1AD4F07A67C7EAB`。现已替换为 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.5.1-dev.jar`，SHA256 为 `E59D572EEA97C3257600B6DA357AFD16118B6BB471A99DD82CBB7BA7604FE598`；修复加载后着色程序遗留导致的白屏，详见[白屏定位与修复](Startup-White-Screen.md)。旧 `0.4.5-dev` 和 `0.5.0-dev` 分别保存在测试实例的 `.minecraft/factoryautomation-mod-backups/ae-category-card-20261008-050/` 与 `white-screen-20261008-051/`；已核对安装包哈希，mods 中仅保留一份 Factory Automation。

上述白屏修复版已备份至 `.minecraft/factoryautomation-mod-backups/category-card-dust-pages-20261008-052/`。随后安装的 `0.5.2-dev`（SHA256 `05816AAD81B93B85DA8952A95C1CD59674714EF2D9E0E4DC9283BAA8BE4C8B45`）已备份至 `.minecraft/factoryautomation-mod-backups/category-card-normal-dust-20261008-053/`。普通粉末版 `0.5.3-dev` 已备份至 `.minecraft/factoryautomation-mod-backups/chain-radius-20261008-054/`。`0.5.4-dev` 增加升级/降级连锁半径；`0.5.5-dev` 补齐结构管道与超导电磁线圈等级链；`0.5.6-dev` 支持按现有材料跨级升级；`0.5.7-dev` 增加能源仓电压/安数选择与激光靶仓适配，继续包含类别输出卡、白屏及循环翻页修复。当前安装记录见[能源仓维度与激光靶仓适配](Energy-Hatch-Axes-and-Laser-Targets.md)，游戏内验收由用户进行。

游戏内由用户在 modTest 验收类别输出功能：放入不同材质/耐久/附魔的剑、四种盔甲和无关物品；多选后确认只输出所选类别；网络为空后再放入新装备应继续输出；容器装满后腾出空间应恢复；拆装卡片和重进存档应保留选择；加装速度/红石卡应按 AE 配置工作。白屏修复另进行实际主菜单启动验证，未修改测试存档。

对应版本源码：[AE 输出工作流程](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/parts/automation/PartBaseExportBus.java)、[AE 升级库存](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/parts/automation/UpgradeInventory.java)、[AE 网络变化通知](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/me/cache/NetworkMonitor.java)。
