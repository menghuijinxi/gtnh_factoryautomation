"""Drive the disposable probe through repeatable camera routes and record GPU telemetry."""
from pathlib import Path
import datetime
import subprocess
import time

out = Path("build/diagnostics/frame-time").resolve()
java = Path("D:/Game/PrismLauncher/java/java-runtime-epsilon/bin")
smi = Path("C:/Windows/System32/DriverStore/FileRepository/nvmi.inf_amd64_04189c1b70b93467/nvidia-smi.exe")
client = (out / "client.pid").read_text().strip()

def phase(name, seconds, **options):
    values = dict(phase=name, motion="fixed", x=-48, y=32, z=-72, pitch=25)
    values.update(options)
    options = values
    px = float(options["x"]) + (float(options.get("radius", 25)) if options["motion"] == "orbit" else 0)
    options.setdefault("chat", f"/tp {px} {options['y']} {options['z']}")
    (out / "command.properties").write_text("\n".join(f"{k}={str(v).lower() if isinstance(v,bool) else v}" for k,v in options.items()) + "\n", encoding="utf-8")
    print(datetime.datetime.now().isoformat(), name, flush=True)
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if smi.exists():
            r = subprocess.run([str(smi), "--query-gpu=timestamp,utilization.gpu,utilization.memory,memory.used,power.draw,clocks.sm,temperature.gpu", "--format=csv,noheader,nounits"], capture_output=True, text=True)
            with (out / "gpu.csv").open("a", encoding="utf-8") as f:
                f.write(name + "," + r.stdout.strip() + "\n")
        time.sleep(2)

if __name__ == "__main__":
    phase("warmup", 60, chat="/tp -48 32 -72", screenshot="warmup")
    subprocess.run([str(java / "jcmd.exe"), client, "JFR.start", "name=frame-investigation", "settings=profile", "filename=" + str(out / "routes.jfr")], check=True)
    for name, seconds, options in [
        ("fixed_north", 40, {"yaw":180}),
        ("fixed_south", 40, {"yaw":0}),
        ("spin90", 45, {"motion":"spin", "speed":90}),
        ("spin240", 45, {"motion":"spin", "speed":240}),
        ("pitch_spin", 45, {"motion":"pitch", "speed":90}),
        ("traverse", 50, {"motion":"traverse", "radius":75, "speed":30}),
        ("orbit", 50, {"motion":"orbit", "radius":40, "speed":25}),
        ("spin_freeze", 45, {"motion":"spin", "speed":90, "freeze_rebuild":True}),
        ("spin_no_tiles", 45, {"motion":"spin", "speed":90, "skip_tiles":True}),
        ("spin_both", 45, {"motion":"spin", "speed":90, "skip_tiles":True, "freeze_rebuild":True}),
        ("spin_repeat", 45, {"motion":"spin", "speed":90}),
        ("spin_counters_off", 45, {"motion":"spin", "speed":90, "metrics":False}),
    ]:
        phase(name, seconds, **options)
    phase("finished", 5, screenshot="finished")
    subprocess.run([str(java / "jcmd.exe"), client, "JFR.stop", "name=frame-investigation"], check=True)
