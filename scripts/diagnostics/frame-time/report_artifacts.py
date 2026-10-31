"""Export the verified final phase summary and a static figure for the report."""
import csv
import json
import shutil
from pathlib import Path
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.font_manager import FontProperties

source = Path("build/diagnostics/frame-time")
target = Path("docs/research/dimension-181-20261019")
target.mkdir(parents=True, exist_ok=True)
data = json.loads((source / "summary.json").read_text())
phases = ["final_spin_a", "final_freeze_a", "final_spin_b", "final_no_tiles", "final_orbit_a", "final_orbit_freeze", "final_orbit_no_tiles", "final_ground_spin", "final_spin_nocounters"]
selected = {k: data[k] for k in phases}
(target / "results.json").write_text(json.dumps(selected, indent=2), encoding="utf-8")
for name in ["jfr-summary.json", "gc-correlations.json", "experiment-notes.md"]:
    shutil.copyfile(source / name, target / name)
font = FontProperties(fname="C:/Windows/Fonts/msyh.ttc")
plt.rcParams["font.family"] = font.get_name()
plt.rcParams["axes.unicode_minus"] = False
labels = ["转头 A", "转头：冻结重建", "转头 B", "转头：跳过方块实体", "绕行", "绕行：冻结重建", "绕行：跳过方块实体", "地面转头"]
colors = ["#2563eb", "#d97706", "#2563eb", "#059669", "#2563eb", "#d97706", "#059669", "#2563eb"]
fig, axes = plt.subplots(1, 2, figsize=(14, 5.7), gridspec_kw={"width_ratios": [1, 1.25]})
ax = axes[0]
values = [data[k]["one_percent_low"] for k in phases[:8]]
bars = ax.barh(labels[::-1], values[::-1], color=colors[::-1])
ax.bar_label(bars, fmt="%.0f", padding=4)
ax.set_xlim(0, 200)
ax.set_xlabel("1% Low（FPS）")
ax.set_title("同一路线的对照：冻结重建未消除移动慢帧")
ax.grid(axis="x", alpha=.2)
rows = []
with (source / "frames.csv").open() as f:
    for row in csv.DictReader(f):
        if row["phase"] == "final_ground_spin" and row.get("bg_light_update_ms"):
            rows.append(row)
start = int(rows[0]["nano_time"])
rows = [r for r in rows if int(r["nano_time"]) - start < 8_000_000_000]
time = [(int(r["nano_time"]) - start) / 1e9 for r in rows]
ax = axes[1]
ax.plot(time, [float(r["frame_ms"]) for r in rows], color="#2563eb", linewidth=.7, label="整帧间隔")
ax.plot(time, [float(r["client_tick_ms"]) for r in rows], color="#ea580c", linewidth=.7, label="客户端 tick")
ax.axvspan(0, 5, color="#64748b", alpha=.10, label="位置切换后前 5 秒：从左侧统计剔除")
ax.set_xlabel("切换到地面位置后的时间（秒）")
ax.set_ylabel("毫秒")
ax.set_title("场景切换尖峰：112.6 ms 帧中 tick 占 107.5 ms")
ax.legend(loc="upper right", fontsize=8)
ax.grid(alpha=.2)
fig.suptitle("GTNH 2.9.0-RC-1 · 181 维度实测 · 13700H / RTX 4060 Laptop · 1280×720", fontsize=13)
fig.text(.5, .025, "左图每段约 27–28 秒有效记录；1% Low = 最慢 1% 帧时间均值的倒数。计时为客户端帧间隔，非 OS 呈现时间。", ha="center", fontsize=9)
fig.tight_layout(rect=[0, .06, 1, .94])
fig.savefig(target / "frame-time-comparison.png", dpi=150)
plt.close(fig)
print(target.resolve())
