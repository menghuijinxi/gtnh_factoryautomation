# D:/233 服务端兼容补丁

目标为用户指定的本地 GTNH 2.9.2 服务端，核对日期为 2026-12-02（Asia/Shanghai）。

| 组件 | 实际版本 |
| --- | --- |
| Minecraft / Forge | 1.7.10 / 10.13.4.1614 |
| GregTech | 5.09.54.277 |
| AE2 | rv3-beta-1104-GTNH |
| AE2 Fluid Crafting | 1.6.0-gtnh |
| StructureLib | 1.4.47 |
| GTNHLib | 0.11.58 |
| 原 Factory Automation | 0.9.81-naquadah-fuel.1 |

原文件的依赖上限是 GT 265、AE2 1095、AE2FC 1.5.116，因此 Forge 在排序模组时抛出 MissingModsException。
该二进制比当前仓库的源码新；补丁直接处理用户安装的 JAR，保留其后来加入的功能，不能用旧源码重新构建后宣称功能一致。

## 改动

- 将三个依赖约束固定为本次核对的实际版本，不接受未经验证的其他组合。StructureLib 约束保持原值。
- 新版本标记为 `0.9.81-naquadah-fuel.1-gtnh292.1`，同步更新器会依据文件摘要分发实际补丁。
- GT 277 已移除 BartWorks 的 `BWTileEntityMetaGeneratedBlocksCasing`、`BWTileEntityMetaGeneratedBlocksCasingAdvanced` 和 `TileEntityMetaGeneratedBlock`，两类机壳改用 16 位方块元数据。清除蓝图旧适配器对这些类的直接引用，使新捕获走现有的无方块实体分支。
- 读取已有蓝图单元时，把 `bartworksCasing` 的材料编号转换为方块元数据。转换前核对机壳类型、物品身份、物品伤害值和旧材料编号；拒绝不匹配数据，转换只修改构造器已有的 NBT 副本。
- 原包中其余条目保持逐字节一致。新增适配器编译为 Java 8 字节码，原有类保持 Java 8 字节码。

## 复现构建

在仓库根目录执行（参数可替换为实际路径）：

```powershell
./scripts/build-gtnh292-compat.ps1 `
  -ServerDirectory 'D:/233' `
  -JavaDirectory 'D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk' `
  -OriginalJar 'D:/MCFUWUQI/compatibility-233/original/factoryautomation-0.9.81-naquadah-fuel.1.jar'
```

脚本核对原包 SHA-256，使用服务端已有 ASM 9.4 库构建补丁工具，生成补丁、变更清单和 API 检查报告。默认输出位于 `build/gtnh292-compat/`。不会写入服务端或下载依赖；已存在输出时拒绝覆盖。

原包 SHA-256：`8ad2a0d4ff9326a26e4e6f200ff938226bd3aeea994d9d12f2935c756787922f`。

`scripts/compatibility/gtnh292/CompatibilityProbe.java` 是仅用于独立测试副本的测试模组，不加入交付包。它在服务端启动后核对版本，并使用原生世界、真实注册的两类机壳和玩家对象，验证 16 位元数据捕获、材料清单、NBT 往返、旧蓝图转换、异常数据拒绝和原生蓝图放置。

## 验证状态

初步包已通过完整独立服务端启动。最终包已通过静态检查：515 个类、1490 项唯一原生 API 引用，没有未解析的原生 API；35 项 Minecraft SRG 继承成员交由真实 Forge 环境验证。

最终包通过独立服务端完整启动和 33 项真实游戏环境检查：两类 BartWorks 机壳的捕获、材料编号、NBT 往返、旧蓝图转换、错误材料拒绝、原 NBT 不变、实际放置和放置后比对均通过。测试使用本次服务端的全部模组和配置，以及新建测试世界，未读取日常存档。

测试日志仍记录 Single Port HTTP Probe 跳过部分不可用网页配方的警告（客户端 `IIconRegister` 类在专用服务端不可用），程序捕获并继续运行；这不属于本次 Factory Automation 启动错误。完整客户端界面、联机玩法和生产存档载入未在本次测试中验证。

## 交付与安装

仅交付 `factoryautomation-0.9.81-naquadah-fuel.1-gtnh292.1.jar`。用户要求不替换服务端，`D:/233/mods` 已恢复并校验为原始 JAR；原始文件 SHA-256 与上文一致。

手动安装时，关闭游戏或服务端，备份并移出同一模组旧 JAR，再放入补丁。客户端也应使用同一补丁，且其三项依赖必须匹配本次目标版本；普通模组同步不会替代完整整合包版本迁移。

交付 SHA-256：`e4c27c681357c9b7a4f5b89ec04aa21cf90b1e04e141795a71c2aa9116ff59b3`。
