# 结构管道和超导电磁线圈适配

版本：`0.5.5-dev`。目标固定为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183 / StructureLib 1.4.45。

本文记录结构方块初次适配。当前 `0.5.6-dev` 已允许按可用材料跨级选择目标，见[按库存选择升降级目标](Stock-Aware-Upgrade-Selection.md)；下文中的相邻等级与跨级拒绝规则属于 0.5.5 历史行为。

## 支持范围

本次按用户澄清适配多方块结构中的管道方块，框架不加入升级范围。

| 系列 | 登记来源 | 等级范围 |
| --- | --- | --- |
| 结构管道方块 | `GTStructureChannels.PIPE_CASING` / `pipe`，限定 `GregTechAPI.sBlockCasings2` | 四档：Bronze → Steel → Titanium → TungstenSteel |
| 结构物品管道方块 | `GTStructureChannels.ITEM_PIPE_CASING` / `item_pipe`，限定 `GregTechAPI.sBlockCasings11` | 八档：Tin → Brass → Electrum → Platinum → Osmium → Quantium → FluxedElectrum → BlackPlutonium |
| 超导电磁线圈 | `GTStructureChannels.SOLENOID` / `solenoid`，限定 `GregTechAPI.sSolenoidCoilCasings` | 十一档：MV → HV → EV → IV → LuV → ZPM → UV → UHV → UEV → UIV → UMV |

共增加 23 个真实登记变体，三种系列独立生成双向等级链。原来的标准加热线圈使用温度接口，机器外壳使用 `CasingTier`；上述结构方块不在这两条等级链中，因此此前未被检测。

## 自动检测方式

读取与多方块全息投影仪共用的通道指示物品注册表 `ChannelDescription.getAll().get(channel).getItems()`，从登记物品取得精确方块和 metadata，再按通道值排序。管道等级使用登记通道值；超导电磁线圈使用 `BlockCyclotronCoils.getVoltageTier(meta)` 显示真实电压等级，避免将通道的一基序号误当作 GT 电压等级。

只接受对应方块的准确、无 NBT、无 TileEntity 的 `ItemBlock` 变体，并确认物品 metadata 与实际放置 metadata 一致。其他外壳、通配 meta、物品或同通道中的其他方块不被自动混入。相同等级有多个目标时保留歧义，缺少中间等级时保留跨级标记，执行沿用现有拒绝规则。目标来自登记物品，不按显示名称、连续 ID 或 metadata 加一推断。

`ChannelDescription` 是 StructureLib 的公开内部实现，未标为稳定 API。此处将读取隔离到 `StructureChannelUpgradeAdapter`，固定目标版本 1.4.45；更换 StructureLib 版本时需要重新核对。`getAll()` 只读查询已有登记，避免调用会创建缺失通道的 `get()`。客户端和服务端读取同一登记，不使用客户端专用的 `getSubBlocks`，也不在启动加载或主菜单阶段新建客户端升级索引。

## 使用与验收

使用已有“工厂自动化指令”，无需新增道具或设置。预览显示相邻等级图标、名称、影响数量和材料状态；连锁半径、单块/相连组、确认开关及降级模式均沿用现有逻辑。创造模式免材料；生存模式每块消耗一个目标成品，成功后返还一个旧部件，材料来源继续使用全息投影仪的 `IItemSource.fromPlayer` 配置。

| 测试场景 | 预期 |
| --- | --- |
| 三块相连的青铜结构管道，创造升级后降级 | 全部变为钢结构管道，再变回青铜；没有材料要求 |
| 不同材质的结构管道放在同一组旁边 | 仅同型号、同等级方块加入连锁，其他材质保持原样 |
| 物品管道从最低到最高逐档升降 | 每次只移动一档，最高和最低边界拒绝继续操作 |
| MV、HV、EV 超导电磁线圈分别升级或降级 | 目标属于同一超导系列，电压名称和方块图标对应实际登记 |
| 同型号方块隔一格空隙，连锁半径设为 2 | 计数、描边、确认清单和实际替换包含同一组 |
| 生存库存少于选择数量，随后补足 | 缺料预览并拒绝执行；补足后取料和回收数量正确 |

## 构建验证

Java 25 执行 `scripts/build.ps1 -Tasks @('spotlessApply', 'test', 'build', '--offline')` 成功，139 项自动测试零失败，Spotless、主代码和测试代码 Checkstyle 通过。新增八项测试覆盖三条完整双向链及边界、非连续 meta、候选歧义、等级空缺、系列隔离、无效登记排除和重复冲突。测试方块与物品使用一致的原始注册 ID，真实执行 Minecraft 的物品到方块映射。

发行 JAR 保持 Java 8 字节码，并保留现有升级事务、状态恢复及材料源实现。以上检查验证构建与检测逻辑；完整 GTNH 内的预览和替换验收由用户完成。

已安装 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.5.5-dev.jar`，SHA256 为 `E74DA743403929C410C1D5E29AEC45AFEDCCAEA528909FB4BEDEC52FC5FD0AD1`，与构建产物一致。测试实例 mods 仅保留一个本 mod JAR，旧版 `0.5.4-dev` 备份至 `.minecraft/factoryautomation-mod-backups/structural-pipes-solenoids-20261008-055/`。替换前确认游戏 Java 进程已关闭，本次未启动游戏或修改存档。

## 对应版本源码

- [GT BlockCasings2：结构管道指示物品登记](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/blocks/BlockCasings2.java)
- [GT BlockCasings11：物品管道指示物品登记](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/blocks/BlockCasings11.java)
- [GT BlockCyclotronCoils：超导电磁线圈登记和电压接口](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/blocks/BlockCyclotronCoils.java)
- [GTStructureUtility：结构管道和线圈校验](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/util/GTStructureUtility.java)
- [StructureLib ChannelDescription：通道指示物品注册表](https://github.com/GTNewHorizons/StructureLib/blob/1.4.45/src/main/java/com/gtnewhorizon/structurelib/ChannelDescription.java)
