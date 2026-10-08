# 无线能源仓升级与降级

当前 `0.5.7-dev` 新增电压/安数选择，并允许普通 2A 与多安培无线仓在同电压安数链内衔接；默认安数跟随目标型号，手动限流尽量保留。下文记录 `0.4.5-dev` 的初始适配，涉及相同额定安数的限制已由[能源仓维度与激光靶仓规则](Energy-Hatch-Axes-and-Laser-Targets.md) 更新；当前材料选择还支持[按库存跨级升降](Stock-Aware-Upgrade-Selection.md)。

版本：`0.4.5-dev`。日期：2026-10-08。目标固定为 GTNH 2.9.0-RC-1 / GregTech 5.09.54.183；附加兼容测试实例已有的 NH Utilities 1.7.0。

## 支持范围

已开放普通无线能源仓 `MTEWirelessEnergy`、GT 多安培无线能源仓 `MTEHatchWirelessMulti` 及 NH Utilities 的 `MTEWirelessHatchEnergyMulti` 状态迁移。普通无线仓实际注册 ULV 至 MAX；后两者从实际登记原型读取 `mTier` 和不可变的额定 `maxAmperes`，按相同额定安培组织电压等级链。只有具有相邻实际登记等级的型号可以升降级，已有范围与等级空缺检查继续生效。未知子类仍需单独核对，不自动继承替换权限。

用户此前截图中的普通无线仓已被等级检测器识别，先前黄字来自机器状态迁移的实现类限制。0.4.3 已将普通及 GT 多安培两个类接入执行适配，0.4.4 允许超容量本地电量直接损失，0.4.5 增加下述 NHU 兼容。

## NH Utilities 的等级关系

测试实例安装了 `NHUtilities-1.7.0.jar`，配置 `enableWirelessHatchMore=true`，`wirelessHatchMetaIdOffset=0`。其 [MachineLoader](https://github.com/Keriils/NH-Utilities/blob/1.7.0/src/main/java/com/xir/NHUtilities/loader/MachineLoader.java) 使用 [WirelessHatchMore](https://github.com/Keriils/NH-Utilities/blob/1.7.0/src/main/java/com/xir/NHUtilities/common/api/enums/WirelessHatchMore.java) 的 `aTier` / `aAmperes` 构造原型，并将枚举名 `energyMulti_UV_256` 等作为内部名称。这些名称没有通用检测器要求的 `.tier.NN`，因此此前返回无法确认系列。

0.4.5 扫描 GT 实际 MTE 注册表，直接读取这两个已核对类的等级和额定安培，自动生成关系，不解析枚举显示名称，不依赖固定 MTE ID 或配置偏移，也不构造或修改注册原型。NHU 的 UMV 与 MAX 之间由 GT 原生 UXV 同安培无线激光仓连接；NHU 的 LV/MV/HV 4A、16A、64A 也与 GT 的 EV 及以上同安培无线仓连接。

按这两个固定版本的实际注册，256A 从 IV、1024A 从 LuV、4096A 从 ZPM、16384A 从 UV、65536A 从 UHV、262144A 从 UEV、1048576A 从 UIV、4194304A 从 UMV、16777216A 从 UXV 起均可衔接到 MAX；67108864A 仅有 MAX 登记，没有相邻目标。缺少某个原型仍提示空缺，重复登记同级目标仍提示候选歧义；不把不同安培当作电压升级，也不把普通 2A 仓、无线动力输出仓或 TST 特殊无限仓混入该系列。

[NHU 接收仓实现](https://github.com/Keriils/NH-Utilities/blob/1.7.0/src/main/java/com/xir/NHUtilities/common/machine/hatch/MTEWirelessHatchEnergyMulti.java) 直接继承 `MTEHatchWirelessMulti`，仅重写构造、实例化、贴图和描述；NBT、所有者、取电、安培设置及容量公式均继承 GT。已用本地 JAR 的 `javap` 与 1.7.0 源码核对。因此状态适配仅对白名单中的这两个具体实现允许跨类替换，且额定安培必须一致。通过已加载类名和直接父类核对白名单，不需要 NHU 编译或强制运行依赖；不安装 NHU 时继续处理 GT 原生无线仓。

## 状态与无线网络

从目标原型创建新机器，保留基础设置：所有者名称和 UUID、锁定、朝向、染色、消音、工作及输入/输出开关、本地储存 EU；同时保留能源仓 `texturePage` / `textureIndex`。目标型号 ID 与新等级默认值来自目标原型，旧型号身份、库存和运行状态不迁移。多安培无线仓还迁移其保存的 `amperes`，读取后核对实际设置和额定安培。

目标版本的普通无线仓 [MTEWirelessEnergy](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/metatileentity/implementations/MTEWirelessEnergy.java) 在首 tick 从基础机器读取所有者 UUID，再取无线电量并注册到无线仓管理器。管理器定期剔除已失效旧机器。多安培无线仓 [MTEHatchWirelessMulti](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/tectech/thing/metaTileEntity/hatch/MTEHatchWirelessMulti.java) 也从基础所有者恢复缓存，并按正常 tick 取电。

本 mod 不直接调用取电或账号注册接口；预览只检查已有状态，未放置的新机器不加入网络。成功放置后由 GT 自身的首次运行重新连接原所有者网络。失败回滚使用原完整 NBT，恢复机器同样沿用 GT 的首 tick 行为。无线网络的全局电量和团队关系不属于方块 NBT，不参与方块复制或回收；恢复后的正常补充本地缓冲会按 GT 原规则扣减全局电量。

## 容量与限制

无线仓必须有可解析且与基础机器一致的所有者 UUID，缺失时提示特殊状态并停止。多安培型号需保持相同额定安培，现有设置在 `1..maxAmperes` 范围内，并与其保存状态一致。

按用户确认的换仓规则，超容量本地电量不阻止升级或降级。成功替换保留 `min(原电量, 目标容量)`，超出部分直接损失，不退回无线网络；未超容量的电量原值保留。该规则统一用于全部已适配机器。预览只读且不扣电，失败回滚仍恢复原完整电量。无需事先放电，也不增加额外确认流程。

多安培容量使用目标原型的等级、溢出缩放参数以及玩家保留的实际安培设置，按上游 `maxEUStore()` 的公式计算。迁移后核对的是计划保留的电量，避免把预期损失误判为迁移失败；加载后再次核对实际容量。负电量或无效容量仍作为异常状态拒绝执行。

库存、电池、覆盖板、活动配方、未适配升级组件、领地权限和交易回滚限制均沿用现有规则。创造模式只免材料，同样检查机器状态。相连组按相同 MTE ID 扫描，两个相连同型号无线仓可一起替换；不同等级或不同额定安培型号不会并入同一组。

## 验证

新增测试覆盖无线系列和额定安培隔离；NBT 保留所有者、电量、外观和安培设置而保留目标 ID；默认安培和未核对字段；读取后丢失关键状态拒绝；既有基础机器与变压器迁移；所有者、安培范围、目标容量、大数和溢出缩放检查。0.4.4 另覆盖所有适配类型的超容量封顶、计划电量核对、容量内原值保留和 long 边界。

完整 `spotlessApply test build --offline` 已通过，100 项测试无失败、无错误。0.4.5 新增 8 项测试，覆盖上述全部高安培登记范围的双向等级查询、NHU/GT 交界、低电压交界、额定安培隔离、未知实现拒绝、重复目标歧义、真实空缺与仅 MAX 的端点。

这些测试验证迁移策略与状态计算，没有启动完整 GTNH、模拟无线管理器运行或修改游戏存档。用户游戏验证建议：将截图中的两个相连 UV 无线能源仓升为 UHV，检查方向、颜色、外壳纹理与所有者；有可用无线电量时等待正常首 tick，确认仍从原网络供电。再检查多安培型号的设置保留，以及本地电量高于目标容量时仍可降级且电量不超过新容量。生存材料不足不应修改方块或电量，创造免材料可直接执行。

0.4.5 另检查 NHU 256A UV → UHV、NHU 256A UMV → GT 256A UXV → NHU 256A MAX 及反向降级；型号额定安培保持一致、玩家调整过的实际安培设置保留。不同安培相邻方块不并组。该跨模组放置与无线网络首 tick 尚待用户游戏验收。

## 测试实例安装

0.4.3 已安装的历史记录：`factoryautomation-0.4.3-dev.jar` 的 SHA-256 为 `75FBC1989091FF80EE063E1204333BF190AB27BCF8DB4A72B20CE9A61B8E34C9`，旧版 `0.4.2-dev` 备份位于 `.minecraft/factoryautomation-mod-backups/wireless-20261008-043/`。发行字节码为 Java 8；未自动启动游戏或修改日常实例。

0.4.4 安装历史：`.minecraft/mods/factoryautomation-0.4.4-dev.jar` 的 SHA-256 为 `CC2EFD6BE22BF65AE910DC81C2CAA395AC827A8A518C54EF6BBBBE337B7DC8E7`。旧版 `0.4.3-dev` 位于 `.minecraft/factoryautomation-mod-backups/energy-loss-20261008-044/`，安装时游戏未运行。

当前已替换 modTest 的 `.minecraft/mods/factoryautomation-0.4.5-dev.jar`，仅保留一份本 mod。安装与构建 SHA-256 均为 `3576476364A3240C3C47A7F9FBEE7350C3FD325560DF0505FF7A780CAD81991A`；旧版 `0.4.4-dev` 位于 `.minecraft/factoryautomation-mod-backups/nhu-wireless-20261008-045/`。安装时 modTest 未运行，未启动游戏或修改存档。已确认发行类 major version 52（Java 8）。
