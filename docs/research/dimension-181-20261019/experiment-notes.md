# Experiment notes

World ZIP: C:/Users/MSI-NB/Downloads/2026-10-19-13-42-18.zip
GTNH: 2.9.0-RC-1, GregTech 5.09.54.183, Angelica 2.2.19.
Host: i7-13700H, RTX 4060 Laptop, Java 25.0.1.
Separate client/server JVMs on this host; client connects only to 127.0.0.1:25581.
1280x720 client framebuffer, 12 chunk render distance, no shader pack, vsync off, 260 is the game's unlimited setting.
Original archive and daily instance left unchanged.
Only disposable copy has factoryautomation 0.9.48 (save baseline) and diagnostic mod/agent.
Server mod set matched official server ZIP central directory, then restored save-specific custom mods (TST, programmablehatches, NHUtilities, EZMiner, factoryautomation).
First connection required FML server-list initialization; fixed probe for reproducibility.
Initial arrival/warmup/position phases excluded. Invalid orbit phase rejected: server movement corrections after route transition; orbit_valid and subsequent routes use a server teleport before the route.
First 5 seconds of each phase excluded. 1% Low = 1000 / arithmetic mean of slowest ceil(N * .01) frame intervals. P99 reported separately.
Frames measured at render tick END, not OS presentation timestamps.
Nested timing categories are inclusive and must not be added. Background summed time can exceed one frame.
CSV writes are buffered; enabled and counters-off phases measure diagnostic overhead.
Some exploratory phases overlap offline analysis/JFR dump; final_* phases reserved for clean repeats without analysis during capture.
World inventory counts saved tile entities; loaded_tiles is the vanilla loadedTileEntityList and does not necessarily include non-ticking entities.
Server logs show a programmablehatches reflective getRequest() compatibility exception; server continues running. Production activity is not guaranteed identical to the original server.
