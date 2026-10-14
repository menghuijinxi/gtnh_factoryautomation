# AE 中文数量显示

版本：**AE Chinese Numbers 0.1.0**。实现与验证日期：2026-10-14，Asia/Hong_Kong。

独立客户端 mod，目标为 GTNH **2.9.0-RC-1**、Minecraft **1.7.10**、AE2 **rv3-beta-1073-GTNH**，可选适配 AE2 Fluid Crafting **1.5.110-gtnh**。由实例已有的 UniMixins **0.3.1** 加载 Mixin。运行时调整数量显示，不替换 AE 原始 JAR，不依赖 Factory Automation，不注册物品或网络数据包，服务端无需安装。

## 安装

将项目生成的 `build/libs/ae-chinese-numbers-0.1.0.jar` 放入客户端 `.minecraft/mods` 后重启。`ae-chinese-numbers-0.1.0-dev.jar` 是开发制品，不用于游戏。移除发行 JAR 并重启即可恢复 AE 原显示。本次只在独立 `modTest` 副本临时安装验证，已移除测试 mod 和探针；日常实例未安装。

当前版本固定匹配 AE2 `rv3-beta-1073-GTNH`，不宣称适用于其他版本。客户端 Mixin 仅在物理客户端和 AE 已加载时启用；专用服务端不会启用这些 Mixin。Forge 的 `acceptableRemoteVersions="*"` 允许对端不安装此 mod，已在真实客户端的网络检查器验证。

## 显示规则

按中文四位进位，**兆 = 10¹²，京 = 10¹⁶**。小于一万显示完整整数；更大数量保留最多一位小数，省略 `.0`，多余位向零截断，不向上夸大库存。

| 原始数量 | 显示 |
| ---: | ---: |
| 9,999 | 9999 |
| 10,000 | 1万 |
| 111,000 | 11.1万 |
| 1,000,000 | 100万 |
| 99,999,999 | 9999.9万 |
| 100,000,000 | 1亿 |
| 999,999,999,999 | 9999.9亿 |
| 1,000,000,000,000 | 1兆 |
| 9,999,999,999,999,999 | 9999.9兆 |
| 10,000,000,000,000,000 | 1京 |
| 9,223,372,036,854,775,807（long 最大值） | 922.3京 |

全程使用整数除法与余数，兼容整个有符号 `long` 范围，包含 `Long.MIN_VALUE`。AE 的实际库存、材料提取、合成数量和同步协议不修改。

## 接入范围

- 在客户端替换 AE `ReadableNumberConverter.toSlimReadableForm(long)` 与 `toWideReadableForm(long)` 的返回值，覆盖调用这两个入口的终端数量、合成界面摘要、存储元件描述和监控显示。集成服务端与客户端共享类，但这些入口只用于文本格式化。
- 为 AE `StackSizeRenderer` 增加中文单位的格子绘制：以当前字体实际像素宽度计算缩放，包含阴影在 16 像素宽内；支持 SMALL、DYNAMIC、LARGE。普通整数和“合成”等自定义标签仍走 AE 原绘制。
- AE 合成树的格子使用相同的像素宽度约束，并保留其负数颜色和绘制层级。
- AE2FC 已有调用上述公共入口的界面自动采用中文格式；额外适配其等级维持终端 `GuiLevelTerminal.drawReadableAmount` 的上下对齐、颜色和描边宽度。未安装 AE2FC 时不加载此适配。
- 普通悬停描述里直接使用完整整数的字段保持精确显示。原版 Minecraft 背包及其他 mod 自己的数量格式不在此补丁范围内；AE 内部使用其他格式化入口的能量、吞吐速率、字节容量等字段也不统一替换。

这不是输入框单位扩展，不增加“11.1万”这样的合成数量输入语法。

对应版本依据：[AE 数量格式化](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/util/ReadableNumberConverter.java)、[AE 格子绘制](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/client/render/StackSizeRenderer.java)、[AE2FC 等级维持终端](https://github.com/GTNewHorizons/AE2FluidCraft-Rework/blob/1.5.110-gtnh/src/main/java/com/glodblock/github/client/gui/GuiLevelTerminal.java)。

## 构建与验证

```powershell
./scripts/build-ae-chinese-numbers.ps1
```

脚本委托 `scripts/build.ps1` 使用 Java 25 运行 Gradle，保持模板的 Jabel / Java 17 编译工具链及 Java 8 API、字节码；测试使用 Java 25。执行 Spotless、这个 mod 及其测试的 Checkstyle、`testAeChineseNumbers` 与 `aeChineseNumbersJar --offline`；离线模式需要已准备好的项目开发依赖。独立 source set 与 JAR 只打包本 mod 的 9 个类和自身资源，不包含 Factory Automation、AE2、AE2FC、Forge 或 Mixin 的实现类。

已通过格式检查和 5 项测试，覆盖所有单位阈值、截断、正负 long 极值、10,000 个随机数量的误差上界，以及各种像素宽度、字体模式和描边的格子尺寸约束。

```powershell
./scripts/research/RunAeChineseNumbersProbe.ps1
```

探针使用独立 `modTest` 副本和 Java 25，临时复制成品与仅用于验证的探针，启动完整 GTNH 客户端，到主菜单执行检查后退出并移除两个临时 JAR。它不载入世界或连接服务端。启动参数复用本机 Prism 已解析的 JVM 类路径，使用离线测试身份；不会读取或使用账户令牌。已有 `modTest` 游戏进程或同名测试 JAR 时拒绝覆盖。

2026-10-14 最终成品验证结果保存在 `build/verification/ae-chinese-numbers-20261014-161805/`：

- AE 的宽、窄两种格式化入口对 10 个代表数量都返回预期中文数量。
- 三种字体模式调用实际 `AppEngRenderItem`，生成 `small.png`、`dynamic.png`、`large.png`；已目视核对万、亿、兆、京显示和格子宽度，字体状态恢复，原始 `IAEItemStack` 数量没有改变。
- 实际 Forge 网络检查器接受不含 `aechinesenumbers` 的远端服务端列表。
- 实际调用 AE2FC 等级维持终端和 AE 合成树的数量绘制方法，生成 `level.png` 与 `tree.png`，中文单位和缩放已目视核对；实际终端界面交互尚未进行世界内验收。

这次验证确认完整整合包启动、Mixin 应用和原生数量绘制，不等于已遍历所有终端、监控方块及资源包。

成品 SHA-256：`fa61f21a8d08072e7257888187c6342e55a07d9cd0fe434ff78fbd2c0b575156`。
