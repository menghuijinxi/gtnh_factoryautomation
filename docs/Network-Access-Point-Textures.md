# 编号 ME 网络接入点贴图

使用 `gptimage` 技能，通过 Sunburst（`gpt-image-2.5-sunburst`）生成原创无线网络设备面板。生成日期为 2026-10-15。没有使用或修改 AE 无线接收器贴图。

当前采用候选 E“信号发射核心”，D“无线基站”和 F“圆形无线面板”的对比图也保存在[候选预览](../art/network-access-point/candidates.png)中，包含原图外观及 32／64 像素缩小预览。

`art/network-access-point/source.png` 保存选用的原始生成图，`prompt.txt` 保存对应完整提示词。提示词强调无线广播波纹、发射核心、状态灯和工业金属外壳；画面为直接用于方块表面的正视面板。上游实际返回 1254 × 1254 像素，不等于请求的 1024 × 1024。

`scripts/art/build_access_point_textures.py` 在本地裁去生成图不规则的外缘，缩成 64 × 64 像素，并简化色阶。仅调整信号波纹、核心与指示灯的颜色和亮度，保留金属和电路外观。默认色采用青色，16 种染色采用当前固定 AE 版本的颜色；发射核心保留紫色。每种颜色包含一张熄灯贴图和四帧联网动画，动画每帧 8 tick、一个周期 32 tick。

复现需要 Python 与 Pillow 12.3 或更新版本，不调用图片接口、不产生新的生图请求：

```powershell
python scripts/art/build_access_point_textures.py
```

输出目录为 `src/main/resources/assets/factoryautomation/textures/blocks/network_access_point/`，包括 34 张 PNG 和 17 份动画元数据；预览保存到 `build/art/network-access-point/state-preview.png`。

联网显示取自接入点原有的服务端 `online` 状态，不根据是否保存编号判断。客户端仅接收颜色与联网布尔值，不发送所有者和网络 UUID；联网状态不写入方块存档、蓝图状态或掉落物，加载后重新计算。断网和断电会熄灯，恢复联网后重新亮起，保持原有网络耗电与频道行为。

自动验证覆盖服务端在线／等待／断电／重新联网／编号删除、重复状态不反复同步、客户端染色与灯光切换、旧同步包熄灯、存档和掉落物不保存联网状态，以及所有颜色的资源尺寸、透明度和动画文件。完整游戏的实际渲染效果仍需在独立测试实例检查。

验证构建：`scripts/build.ps1 -ModVersion '0.9.35-access-point.1' -Tasks @('spotlessApply','test','build','--offline')`。Java 25 完整构建、Spotless 和 Checkstyle 通过；当前工作区 760 项自动测试中 759 项通过、1 项跳过。发行 JAR 内已核对 34 张贴图和 17 份动画元数据，所有 Java 类保持 Java 8 字节码（major 52）。本次未启动完整游戏。
