# 能源仓升级维度与激光靶仓适配

本文记录 `0.5.7-dev`。`0.5.8-dev` 将设置名更新为“能源仓操作”，并新增[有线/无线互换](Wired-Wireless-Energy-Hatch-Switching.md)；电压和安数两种操作仍保持本文的固定连接类型规则。

`0.5.9-dev` 更新电压操作：先查找全部同安数目标，缺料后再使用不同安数目标，具体优先级见[能源仓电压选料规则](Energy-Voltage-Amperage-Fallback.md)。下文电压固定安数的限制为初始版本记录。

版本：`0.5.7-dev`。日期：2026-10-08。目标固定为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183，兼容已核对的 NH Utilities 1.7.0 无线能源仓。

## 使用方法

持“工厂自动化指令”右键空气，在设置中切换“能源仓升降级维度”。设置保存在当前道具上，旧道具默认使用电压；升级或降级方向仍由原来的模式按钮选择。确认页面标题显示本次能源仓的维度。

| 维度 | 保持不变 | 示例 |
| --- | --- | --- |
| 电压 | 额定安数和连接类型 | LuV 256A 激光靶仓 → ZPM 256A 激光靶仓 |
| 安数 | 电压和连接类型 | ZPM 256A 激光靶仓 → ZPM 1024A 激光靶仓 |

生存模式沿所选维度寻找材料足够替换整组的最近登记型号，继续支持跨多档升级或降级；创造模式无需材料，默认使用最近的登记型号。其他方块仍沿用其原等级链。

## 检测与支持范围

扫描 `GregTechAPI.METATILEENTITIES` 的实际原型，读取 `mTier` 和不可变的额定 `maxAmperes`；普通 2A 输入仓使用 `maxAmperesIn()`。不使用多安培仓的瞬时容许输入安数、玩家限流设置、显示名称或连续 ID 推导等级。电压和安数使用两套索引，另一维度固定不变。

| 连接类型 | 已核对实现 | 升级关系 |
| --- | --- | --- |
| 有线 | `MTEHatchEnergy`、`MTEHatchEnergyMulti` | 普通 2A 与多安培输入仓可在同电压的安数链内衔接 |
| 无线 | `MTEWirelessEnergy`、`MTEHatchWirelessMulti`、NHU `MTEWirelessHatchEnergyMulti` | 普通 2A 与多安培无线输入仓衔接；GT/NHU 按实际登记衔接 |
| 激光 | `MTEHatchEnergyTunnel` | 激光靶仓按实际电压、额定安数登记生成两条方向的关系 |

三种连接类型独立成系列；动力输出仓与未经核对的附属模组子类不自动取得替换权限。同一连接类型、电压和额定安数出现多个型号时保留歧义，不任意挑选。

上游激光靶仓登记呈三角形：256A 从 IV 开始，1024A 从 LuV 开始，直到 UXV 的 16777216A。因此某些低电压没有更高安数型号。传奇激光靶仓另按原型真实的 UXV 电压和 536870912A 登记；其内部名称虽然包含 `tier.14`，构造传入的实际等级是 13，不能按名称推断成 MAX。

## 状态迁移

沿用已有的权限、库存清空、覆盖板、运行状态、材料扣除及完整事务回滚规则。替换保留朝向、染色、外壳纹理、基础所有者和目标容量以内的本地 EU，超出目标容量的电量直接损失。无线仓继续核对所有者，由 GT 正常首次 tick 恢复网络缓存；激光靶仓由其正常首次 tick 重新检查管道连接。

对于支持保存安数设置的激光靶仓和多安培无线仓，原设置等于原额定安数时，替换后使用目标额定安数；玩家手动调低过的设置尽量保留，降级时截断到目标上限。默认安数不写入 `amperes` 标签，避免旧默认值覆盖新型号。普通有线多安培仓没有独立的持久化限流设置，使用目标原型额定值。

目标容量按目标原型和计划安数计算：有线多安培仓为 `512 + V × 4 × A`，激光靶仓为 `V × 24 × A`，无线多安培仓沿用其原型溢出缩放参数和 `maxEUStore()` 公式。整数溢出或无效设置拒绝执行；加载后再次核对型号、安数、设置及实际容量。具体机器仍须满足其自己的能源仓类型、数量和电压结构规则。

## 同步与验证

维度使用道具设置位 `16`，沿用已有设置、预览查询及回包的同步字段。切换维度立即使旧查询结果和确认计划失效；确认容器独立同步能源仓维度，与材料数量及连锁半径字段分离。

完整 `spotlessApply test build --offline` 已通过，170 项自动测试无失败。新增 15 项测试覆盖两种维度、45 个真实普通激光靶仓型号的双向查询、传奇型号的真实登记等级、连接类型隔离、普通/多安培衔接、GT/NHU 无线衔接、默认与手动安数迁移、降级截断、容量及溢出、NBT 状态保留、设置同步和旧查询/确认计划失效。发行字节码保持 Java 8。

完整游戏内的激光接收、管道连接、机器结构识别及材料来源由用户验收；本次未启动游戏或修改存档。

已替换 `D:/Game/PrismLauncher/instances/modTest/.minecraft/mods/factoryautomation-0.5.7-dev.jar`，SHA256 `1628E1DD13728E50503C4B3706C85D9D323D21EFFE0282D820AE958C831E4ABB`。旧版 `0.5.6-dev` 备份至 `.minecraft/factoryautomation-mod-backups/energy-axis-laser-targets-20261008-057/`。替换前确认没有游戏进程，安装包与构建包哈希相同，mods 中仅保留一个 Factory Automation JAR。

## 源码依据

- [激光靶仓实现](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/tectech/thing/metaTileEntity/hatch/MTEHatchEnergyTunnel.java)
- [有线多安培能源仓](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/tectech/thing/metaTileEntity/hatch/MTEHatchEnergyMulti.java)
- [无线多安培能源仓](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/tectech/thing/metaTileEntity/hatch/MTEHatchWirelessMulti.java)
- [目标版本型号登记](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/tectech/loader/thing/MachineLoader.java)
