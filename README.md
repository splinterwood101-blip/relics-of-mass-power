# Relics of Mass Power
A Minecraft 26.3 mod (NeoForge). Hector the Collector comes near your bed at night and sells relics that level up and evolve.

- **Test build:** the newest .jar is under [Releases](../../releases).
- **Hector's model:** `blockbench/hector.bbmodel`. After changing it, run `python3 tools/models.py`.
- **Adding a relic:** register its item in `MassRelics.java` and add a line in `relic/Relics.java`.
- **Testing:** `/massrelics forget` makes Hector forget what you bought. `/summon massrelics:hector` brings a Hector who stays by day.
