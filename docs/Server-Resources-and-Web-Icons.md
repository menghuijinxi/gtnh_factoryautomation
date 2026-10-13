# 服务端资源、网页物品图标与配方调研

调研日期：2026-10-12。目标版本：GTNH 2.9.0-RC-1、GregTech 5.09.54.183、AE2 rv3-beta-1073-GTNH、NEI 2.8.145-GTNH。

**2026-10-13 路线修正**：本文件保留资源读取和现有实现的历史核对。PNG 可读取不等于能通用复现 mod 的客户端显示逻辑；逐 mod 手写解析器不再作为通用方案的推荐方向。最新原生渲染调研、现成实现及 Forge 字节码实验见 [复用 mod 原生客户端逻辑](Web-Icons-Native-Rendering-Research.md)。

**2026-10-13 客户端上传实现**：当前通路改为玩家自愿客户端按网页需求原生绘制并上传，网页优先显示本人缓存。未命中仅使用服务端默认名称与占位图；下面的逐 mod 资源解析作为历史对照保留。见 [客户端提供网页资料](Web-Client-Presentation-Upload-Design.md)。

**历史实现更新**：公共目录、JAR 资源索引、GT 图标适配、无界面 PNG 生成及首版工作台/熔炉/GT 配方已接入更新服务 mod，见 [首版使用说明](AE-Web-First-Version.md)。调研示例和全面渲染覆盖仍是不同范围，真实游戏网络尚待联调。

## 结论

实现归属：通用资源索引、原版资源自动缓存、图标解析/生成/缓存、普通物品与 GT 图标适配，以及工作台、矿辞、熔炉和 GT 机器配方查询均属于现有仅服务端更新 mod（Single Port HTTP Probe）。Factory Automation 只提供 AE 网页方块和 AE 网络适配，使用更新 mod 的通用服务；需要 AE 特有映射时通过公开解析器接口注册。其他 mod 同样可以复用这些服务，不依赖 AE 方块。

服务器可以直接从已安装 mod 的 JAR 读取纹理，网页图标不应要求玩家事先在客户端导出。普通静态图标可直接提供 PNG；材料染色、图层叠加和普通方块投影可在服务端用 Java 自带 ImageIO/Java2D 处理，无需游戏客户端、OpenGL 或显示器。

纹理资源存在，不代表每个 ItemStack 都对应一张独立的成品图标。metadata、NBT、材料颜色、多个纹理面、动画和自定义渲染代码都可能影响最终显示。通用资源索引负责自动发现新增 mod 的资源，物品到资源的解析另设通用规则和 mod 适配接口。不能承诺任意未知 mod 的客户端自定义模型都能仅凭 PNG 自动完整复现。

这一调研修正此前“图标必须从客户端导出”的判断。验证程序仅证明资源读取和基础合成可行；尚未完成专用服务器上全部 ItemStack 的自动映射或正式网页资源服务。

## 本地 JAR 核对

读取日常实例的 JAR，未改动实例或存档：

`D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods`

| 核对对象 | PNG 纹理数 | items 目录纹理 | blocks 目录纹理 |
| --- | ---: | ---: | ---: |
| `gregtech-5.09.54.183.jar` | 11,647 | 6,704 | 3,989 |
| `appliedenergistics2-rv3-beta-1073-GTNH.jar` | 824 | 141 | 621 |
| 本地实例全部 246 个 JAR | 50,830 | 20,495 | 24,043 |

其中 180 个 JAR 有 PNG 纹理。统计范围是 `assets/**/textures/**/*.png`，包括 GUI、动画纹理及一个 JAR 中多个 mod 的资源，不能解释为物品数量或已支持图标数量。上述全包总数来自本地客户端实例，不代表远程服务器安装了全部这些 mod；正式实现只索引该服务器实际加载的资源来源。

已验证可直接读取的例子：

- AE 赛特斯石英：`assets/appliedenergistics2/textures/items/ItemMaterial.CertusQuartzCrystal.png`。
- AE 逻辑处理器：`assets/appliedenergistics2/textures/items/ItemMaterial.LogicProcessor.png`。
- GT 元物品：`assets/gregtech/textures/items/gt.metaitem.01/0.png`。
- GT 金属锭模板：`assets/gregtech/textures/items/materialicons/METALLIC/ingot.png`。
- GT 不纯粉模板与叠加：`materialicons/METALLIC/dustImpure.png` 与 `dustImpure_OVERLAY.png`。
- AE 接口方块：`assets/appliedenergistics2/textures/blocks/BlockInterface.png`。

## 物品到纹理的解析

### 普通物品和方块

项目的 Forge 1.7.10 补丁源码中，`Item.iconString` 和 `Block.textureName` 字段在服务端保留，常规 `setTextureName`/`setBlockTextureName` 也会保存路径；可以在不调用客户端方法的情况下读取这些信息。

同一源码中，`Item.itemIcon`、取图标的方法、普通物品染色方法和方块图标注册方法带有客户端限制。FML 的 `SideTransformer` 会删除不属于当前运行端的类、字段或方法。实际还可能遇到 mod 未在公共初始化中保存纹理名、只在客户端注册时拼接名称或按 NBT 改变显示的情况，不能把反射调用 `getIcon` 当作通用服务端方案。[FML 源码](https://github.com/MinecraftForge/FML/blob/1.7.10/src/main/java/cpw/mods/fml/common/asm/transformers/SideTransformer.java)

通用解析只在能够确定映射时使用资源；注册名、显示名称、文件名相似不能作为唯一依据。未知映射使用明确的占位图及物品名称，不能猜一张相似纹理冒充正确图标。

### GregTech

`MetaGeneratedItem.registerIcons` 的常规元物品纹理由物品类型和 `metadata - mOffset` 生成，特殊充电图标还包含子图标索引。无需为每种电路手写固定清单。[GT 元物品源码](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/items/MetaGeneratedItem.java)

材料物品由 `MetaGeneratedItemX32` 提供材料、OrePrefix、图标容器和 RGB。模板路径、叠加路径及回退路径保存在该版本图标容器的 `ResourceLocation` 字段中；例如 `GTTextureSetItemIconContainer` 的 `iconResource`、`iconOverlayResource` 和相应 fallback 字段。适配时优先读取容器已经计算好的路径，才能兼容自定义材质和部分覆盖，不能只根据材质集合名称重新拼接路径。[材料映射](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/items/MetaGeneratedItemX32.java)、[图标容器](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/client/iconContainers/items/GTTextureSetItemIconContainer.java)

GT 的常规材料渲染按 RGB 调制底图，再叠加图层；装有流体的容器还需流体图层和颜色。Java 图片合成可以复用这些规则。特殊材质渲染器、工具状态和复杂机器图标需单独核对，不能把材料规则当作完整覆盖。[GT 材料渲染源码](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/common/render/items/GeneratedMaterialRenderer.java)

普通机器和立方体可把各面的纹理以软件投影组合。仅使用一张面纹理投影的验证图，不等于已经正确实现所有机器的正面、外壳、染色及覆盖层。

### Applied Energistics 2

AE 材料类型的 metadata、注册状态和资源名可从其类型表及命名解析获得；`ItemMultiMaterial` 通过 `nameOf`/`NameResolver` 生成纹理路径，其石英和处理器都有独立 PNG。应遍历真实注册类型，兼容被矿辞物品替换的材料，不假定 enum 的 ordinal 就是物品 metadata。[AE 材料源码](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1073-GTNH/src/main/java/appeng/items/materials/ItemMultiMaterial.java)

存储元件有现成纹理；线缆、终端部件及方块需要额外处理类型、颜色或模型。可以增加 AE 适配器，从服务器数据生成网页图标，不以客户端上传资源为必需条件。

## 原版资源的例外

实际核对 Mojang 官方 Minecraft 1.7.10 服务端 JAR，其中 `assets/minecraft/textures/` 下 PNG 数量为 0；本机官方客户端 JAR 同一路径有 941 张 PNG。两个文件均已与官方版本元数据中的 SHA-1 核对一致。原版铁锭、红石等不能假设从纯服务端 JAR 中取得。

解决方式是首次使用时，根据 Mojang 官方版本元数据下载对应原版客户端 JAR，校验版本记录的哈希后缓存，只把它当作原版资源来源，不运行客户端。这是服务端自动取得资源，不是要求玩家导出；下载暂不可用时也不应阻止游戏服务器启动。[官方 1.7.10 元数据](https://piston-meta.mojang.com/v1/packages/ed5d8789ed29872ea2ef1c348302b0c55e3f3468/1.7.10.json)

## 新增、升级和移除 mod

1. 服务器启动后按 Forge 实际加载的 ModContainer 来源建立资源索引；支持常规 JAR 和开发目录，不使用固定 mod 名单。
2. 新增 mod 正常重启加载后，其资源来源自动参与索引，新的 AE 库存物品按需解析并生成图标。无需玩家手动导出或更新一份静态清单。
3. mod 更新或移除后，通过来源内容摘要和资源解析版本更新缓存键，防止浏览器继续使用旧版本图标。
4. 按需生成和缓存，避免服务器启动时渲染全包数万个图标；资源读取及 PNG 合成在有界后台任务中执行，世界对象只在主线程读取并转换为独立描述。
5. 为其他 mod 提供可注册的图标解析器，返回资源路径、图层、颜色和可选模型描述。特殊物品由适配器补充，通用规则覆盖能够确认的普通资源。

“自动适应新增 mod”指新增 mod 被服务器加载后自动发现资源。Forge 1.7.10 不会仅因运行中的 mods 目录出现新 JAR 就完成物品和方块注册；不在这里新增 mod 热加载机制。

网页默认使用服务端资源。玩家个人客户端资源包和仅客户端生成的外观不会自动出现在服务端；需要相同外观时，可给服务端资源索引增加对应资源包来源。

## 配方与 NEI

配方数据和 NEI 展示代码需要分别处理。GT 的 NEI handler 本身从 `RecipeMap` 的服务端 backend 取得配方，再做筛选、布局和显示；`RecipeMap.ALL_RECIPE_MAPS`、`getAllRecipes()` 可读取实际加载后的机器配方。网页可以使用与 NEI 相同的数据来源，同时展示输入输出、流体、数量、概率、EU/t、耗时及特殊条件。[GT 配方注册表](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/api/recipe/RecipeMap.java)、[GT NEI handler](https://github.com/GTNewHorizons/GT5-Unofficial/blob/5.09.54.183/src/main/java/gregtech/nei/GTNEIDefaultHandler.java)

普通工作台、矿辞工作台和熔炉配方也有服务端注册表。新增 mod 向这些注册表或已支持的 GT 配方表注册的配方，可以自动纳入网页索引；特殊动态合成和其他 mod 私有机器配方需要适配。浏览器修改样板时仍由服务端实际配方逻辑验证，网页索引不代替游戏合成判断。

不能直接在专用服务器通用调用全部 NEI handler：NEI 的 `TemplateRecipeHandler` 包含客户端 GUI、输入处理和 OpenGL 绘制；GT handler 构造时还访问 `Minecraft.getMinecraft().thePlayer`。JAR 包含这些 class 不代表专用服务器具备运行环境。[NEI handler 源码](https://github.com/GTNewHorizons/NotEnoughItems/blob/2.8.145-GTNH/src/main/java/codechicken/nei/recipe/TemplateRecipeHandler.java)

首版范围已确定为工作台与机器配方，采用上述服务端注册表和可注册配方适配器，不要求客户端导出。特殊 NEI 页面和仅客户端组装的配方留到后续兼容，不作为首版完成条件。其他 mod 私有机器配方逐类接入，不把“机器配方”解释为已支持任意 mod 的全部私有配方体系。

## 可复现验证

验证程序：`scripts/research/ServerResourceProbe.java`。它只依赖 Java 标准库，以只读方式遍历 JAR、读取 PNG，生成染色、叠加和软件投影示例。示例的资源路径人工选定，染色为演示值；它不启动 Forge、不创建世界，也不代表正式自动解析覆盖率。

```powershell
& 'D:/Game/PrismLauncher/java/java-runtime-epsilon/bin/java.exe' '-Djava.awt.headless=true' `
    scripts/research/ServerResourceProbe.java `
    'D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods' `
    'output/research'
```

验证结果：`Headless=true; JARs=246; JARs with PNG textures=180; PNG textures=50830`。

输出：`output/research/server-resource-probe.png` 和 `output/research/resource-inventory.csv`。首张验证图的方块投影比例存在问题：顶部边长为 `sqrt(5)/4 × size`，竖边为 `size`，导致方块被拉高约 1.79 倍。已按等距投影修正，使三条投影边长均为 `size/sqrt(3)`，重新生成并检查图片；原图片“六个例子均正常”的判断不准确。

修正证明软件投影能够保持立方体比例，仍不等于已正确解析所有 AE/GT 方块的各面纹理。正式专用服务器中的动态 ItemStack 解析、GT 机器图层与首版配方的运行验证尚待 AE 网页实现阶段完成。
