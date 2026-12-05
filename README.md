# ByteWizard Excavation Planner 0.1.0

Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21.

Experimental read-only client overlay for local singleplayer. No block edits, no forced chunk loads, no required third-party mods. One saved plan per world/dimension; all coordinates inclusive. Floors specify the intended free-air volume. New floors are appended below the lowest floor with exactly three untouched blocks between volumes.

## Commands

| Command | Purpose |
| --- | --- |
| `/bwep create 168 182 203 213 12 6` | Example: footprint 36×32, air Y=12..17 (assuming Y=21 is the existing floor's lowest air block, reserve Y=18..20). Use actual air coordinates if that convention differs. |
| `/bwep add 6` | Add another six-block-high floor below the lowest one; select it |
| `/bwep floor 1` | Select first planned floor |
| `/bwep margin 8` | Scan 8 blocks around selected floor; configurable 1..16 |
| `/bwep status` | Coordinates, incremental scan coverage, counts |
| `/bwep toggle` | Toggle all overlays |
| `/bwep dig` | Toggle excavation outlines |
| `/bwep hazards` | Toggle hazard outlines |
| `/bwep bounds` | Toggle boundaries |
| `/bwep clear` | Delete the current dimension's saved plan; does not change world blocks |

Cyan: active floor outline. Purple: ordinary excavation blocks. Red: lava. Blue: water. Yellow: falling blocks. Orange: clay. Green: inter-floor gap or special blocks (block entities and bedrock). Aqua: other fluids and immediate adjacent air pockets. Special blocks are not ordinary excavation targets. Waterlogged blocks count as water. Adjacent runs are merged along X. Outlines are limited to 5,000 runs per frame and 128 blocks from camera; hazards first. The scanning radius is a sampling bound, not a proof of safety. Unloaded chunks are unknown, not empty. Refresh is incremental (up to 4,096 positions and approximately 2 ms per client tick, with one full row minimum). No connected-fluid volume calculation or standalone 3D viewer yet.

## GUI and statistics

Open with F8 (rebind in Minecraft Controls) or `/bwep gui`. Project tab: create a plan, select floors, append a floor below, change margin, toggle overlay/bounds, delete with confirmation. Findings tab: independent category toggles and counts inside/outside the selected floor. Materials tab: actual block registry IDs, categorized by overlay color, counts inside/outside; hover for the full ID. Counts are refreshed every ten screen ticks from incremental scan rows, not an atomic snapshot. Scanned positions include unloaded positions (shown separately). The counts cover the scan volume, not just the rendered subset. English and Russian UI. Existing plan files are unchanged.

## Build and test

`./gradlew build` (Windows: `gradlew.bat build`). Jar in build/libs. In a disposable world create a small plan, place water/lava/gravel/clay on both sides of the boundary, break ordinary blocks, switch floors, leave and reopen world. Verify unchanged blocks and gaps, saved coordinates, no overlay in another dimension, and rendering with your actual modpack. This initial implementation is not yet runtime-validated.
