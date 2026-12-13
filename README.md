<div align="center">

<img src="docs/images/banner.png" alt="AutoVoidgloom — Hypixel SkyBlock Voidgloom Seraph T4 Auto Slayer Banner" width="100%"/>

# AutoVoidgloom — Hypixel SkyBlock Voidgloom Seraph T4 Auto Slayer (MC 26.2 Fabric)

**Automated Tier IV Voidgloom Seraph Slayer & Enderman Slayer Macro for Minecraft 26.2 Fabric — featuring Crimson Phase-Skip, AOTV Hitshield Kiting, Yang Glyph Beacon Solver, 4-Spoke Laser Dodge, Nukekubi Gaze Control, Observer HUD & Watchdog Failsafes.**

[![Release](https://img.shields.io/github/v/release/tiger3123/AutoVoidgloom-Hypixel-Skyblock?style=for-the-badge&color=8b5cf6&label=Latest%20Release)](https://github.com/tiger3123/AutoVoidgloom-Hypixel-Skyblock/releases/latest)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.2-22c55e?style=for-the-badge)](https://fabricmc.net/)
[![Loader](https://img.shields.io/badge/Fabric-0.19.5%2B-38bdf8?style=for-the-badge)](https://fabricmc.net/)
[![Java](https://img.shields.io/badge/Java-25-f59e0b?style=for-the-badge)](https://adoptium.net/)
[![License](https://img.shields.io/badge/License-MIT-64748b?style=for-the-badge)](LICENSE)

[Download Latest JAR](https://github.com/tiger3123/AutoVoidgloom-Hypixel-Skyblock/releases/latest) • [Feature Showcase](#-visual-feature-overview) • [Combat Priority](#-combat-state-machine) • [Keybinds](#-keybinds--controls) • [Installation](#-installation--requirements)

</div>

---

> [!IMPORTANT]
> **Hypixel Voidgloom Seraph T4 Auto Slayer** built natively for **Minecraft Java 26.2 (Fabric)**. Optimized for **Crimson Armor + Warden Helmet** phase-skipping as well as **Final Destination** setups, with deterministic replay diagnostics, live 7-widget Observer HUD, and anti-staff failsafes.

---

## Visual Feature Overview

<div align="center">
  <img src="docs/images/features.svg" alt="AutoVoidgloom Features and Observer HUD Overview" width="100%"/>
</div>

---

## Core Features

### 1. Tier IV Voidgloom Combat & Crimson Phase-Skip Engine
- **Crimson + Warden Helmet & Final Destination Support**: Supports both `CRIMSON` phase-skip melee/Terminator hybrid setups and `FINAL_DESTINATION` shift-mitigation workflows.
- **Hitshield AOTV Standoff Kiting**: Automatically executes lateral Aspect of the Void (`AOTV`) standoff warps (`stepHitshieldAotvRetreat`) during Hitshield phases so slow Warden Helmet builds maintain safe spacing without stalling against walls.
- **Multi-Source Hitshield Breaking**: Combines **Terminator (Explosive Arrows)**, **Atomsplit Katana Soulcry**, and **Necromancy Summons** with dynamic summon-count tracking and clean post-shield melee transitions.
- **Timed Buff & Phase-Skip Rotation**: Chains **Ragnarock Axe** (with safe laser-impact timing before Yang Glyph breaks), **Weird Tuba**, **Sword of Bad Health**, and **Fire Veil Wand** bursts to enable reliable phase skips.
- **Stair & Slope Arena Avoidance**: Actively steers away from Void Sepulture stairs and steep elevation slopes during combat to keep AOTV lines of sight and laser jumps consistent.

### 2. Phase Mechanics Solvers (Glyphs, Lasers, Nukekubi Heads)
- **Yang Glyph Beacon Priority**: Tracks airborne glyphs from beacon launch to landing block, navigating directly via clear-sight AOTV/AOTE warps or **Baritone 1.19.0** pathfinding fallback.
- **4-Spoke Broken Heart Radiation Dodge**: Predicts laser spoke rotation and `minTicksToImpact`, supporting Stand-and-Jump laser dodging with automatic **jump phase-lock break strafing**, orbital dodging, and safe mid-air **Overflux Power Orb** redeployment.
- **Multi-Nukekubi Skull Gaze Control**: Locks individual Nukekubi heads by UUID in angular priority order while keeping Soulcry melee weaves active when safe.

### 3. Survival, Mana & Auto-Slayer Loop
- **Overflow Mana (`\uE017` / `ʬ`) & Vitality Awareness**: Parses live scoreboard/action-bar mana + Overflow Mana so Soulcry, Overflux Power Orb, Wand of Atonement, End Stone Sword, and AOTV casts never deadlock on false mana estimates.
- **Emergency Low-HP Spacing**: Detects low-HP bursts without Florid Zombie Sword and creates emergency recovery separation during melee DPS.
- **Full End Arena Spawn Loop**: Farms Void Sepulture, Bruiser Hideout, or Dragon's Nest targets while prioritizing Tier IV minibosses (Voidling Devotee / Voidling Radical / Voidcrazed Maniac) and Special Zealots.
- **Automated Quest Restart (`AutoQuest`)**: Supports Hypixel Auto-Slayer detection, **Abiphone GUI**, `/call slayer`, `/call maddox`, and **Maddox Batphone**.

### 4. Observer HUD, 3D World ESP & Anti-Staff Failsafes
- **7-Widget Observer HUD (`F8`)**: Live Boss HP & Phase, Hitshield/Phase-Skip status, Yang Glyph countdown, 4-Spoke Laser Radar dial, Buff/Orb/Mana Gear bar, Watchdog Risk monitor, and World ESP (glyph highlights, laser arcs, breadcrumbs, target hitboxes).
- **Deterministic Replay & Capture (`F9` / `F10`)**: Record encounter telemetry frames (`JSONL`) and replay them offline for strategy debugging.
- **Humanized Kinematics & Failsafes**: Minimum-jerk Bézier rotations snapped to mouse sensitivity GCD (`HumanAimEngine`), Weibull/log-normal stochastic click timing (`StochasticInputEngine`), and multi-tier `WatchdogDetector` + `FailsafeController` evasion/lobby disconnect.

---

## Combat State Machine

```mermaid
flowchart LR
    WAIT["WAIT / Spawn Farm (Sepulture & End)"] --> SHIELD["HITSHIELD BURST (Term / Summons / AOTV Kite)"]
    SHIELD --> GLYPH["GLYPH EVASION (Yang Glyph AOTV / Baritone)"]
    GLYPH --> LASER["RADIATION DEFENSE (4-Spoke Laser Jump & Orb)"]
    LASER --> HEADS["NUKEKUBI GAZE (Multi-Head Lock + Weave)"]
    HEADS --> DPS["DPS ENGAGE (Soulcry + Rag + Tuba + Bad Health)"]
    DPS --> QUEST["AUTO LOOT & AUTO QUEST (Abiphone / Batphone)"]
    QUEST --> WAIT
```

---

## Keybinds & Controls

| Key | Action | Description |
| --- | --- | --- |
| `K` | **Toggle Auto Voidgloom** | Starts/stops the Voidgloom Slayer & End farming engine |
| `Right Shift` | **Open Config Menu** | Opens the in-game settings UI (MoulConfig / YACL / Built-in) |
| `U` | **Emergency Abort** | Immediately stops movement, clears inputs, and disarms (works even inside GUIs) |
| `F8` | **Toggle Observer HUD** | Shows or hides the 7-widget Voidgloom Observer overlay |
| `F9` | **Toggle Replay Mode** | Plays or exits local JSONL encounter replay |
| `F10` | **Record Snapshot** | Starts/stops recording live combat frames to JSONL |
| `F7` | **Baritone Route Preview** | Previews pathfinding route to the active glyph or target block |

*All bindings can be customized in **Options → Controls → Key Binds**.*

---

## Recommended Hotbar & Gear Setup

| Slot / Role | Recommended Items | Notes |
| --- | --- | --- |
| **Main Melee** | Atomsplit Katana / Vorpal Katana | Auto-detected (or set explicit `bossWeaponSlot`); manages Soulcry (`Use Soulcry`) |
| **Hitshield Ranged** | Terminator (Explosive Arrows) / Juju | Fast hitshield break + ranged spacing |
| **Teleport Mobility** | Aspect of the Void (AOTV) / AOTE | Used for Hitshield standoff retreats & Yang Glyph warps |
| **Power Orb** | Overflux / Plasmaflux Power Orb | Supports safe mid-air deployment during laser phase |
| **Damage Buffs** | Ragnarock Axe, Weird Tuba, Sword of Bad Health | Automatic timed buff & phase-skip combo |
| **Healing / Utility** | Wand of Atonement, Summoning Ring / Reaper Scythe, End Stone Sword | Dynamic HP threshold triggers |

---

## Installation & Requirements

1. Install **Minecraft Java `26.2`** with **Fabric Loader `>= 0.19.5`** and **Java `25`**.
2. Install required dependencies in your `mods/` folder:
   - **Fabric API** (`0.161.0+26.2` or compatible `26.2` build)
   - **Baritone Unoptimized Fabric `1.19.0`** *(required dependency for pathing & glyph fallback)*
3. Download **`autoVoidgloom-1.18.9+26.2.jar`** from the [**Latest GitHub Release**](https://github.com/tiger3123/AutoVoidgloom-Hypixel-Skyblock/releases/latest).
4. Drop the `.jar` into `.minecraft/mods/` (or your Modrinth profile `mods/` folder) and launch the game.

### Building from Source

```bash
VOIDGLOOM_MINECRAFT_JAR=/path/to/26.2.jar \
VOIDGLOOM_CLIENT_CP_FILE=/path/to/client.cp \
VOIDGLOOM_FABRIC_MODULES=/path/to/fabric-deps \
VOIDGLOOM_BARITONE_JAR=/path/to/baritone-unoptimized-fabric-1.19.0.jar \
bash build.sh
```

---

## Hypixel SkyBlock MC 26.2 Automation Suite by [@tiger3123](https://github.com/tiger3123)

| Mod | Target Content | Highlights | Repository |
| --- | --- | --- | --- |
| **AutoVoidgloom** | Voidgloom Seraph **Tier IV** | Hitshield AOTV kiting, Crimson phase-skip, Yang Glyph & Laser solver, Observer HUD | [AutoVoidgloom-Hypixel-Skyblock](https://github.com/tiger3123/AutoVoidgloom-Hypixel-Skyblock) |
| **AutoRevenant** | Revenant Horror **T4 & T5** | Hub Crypts patrol, TNT & Thermonuclear dodge, AOTS weave, Auto-Maddox | [AutoRevenant-Hypixel-Skyblock](https://github.com/tiger3123/AutoRevenant-Hypixel-Skyblock) |
| **AutoZealotFarm** | Zealots & **Zealot Bruisers** | Smart Voidgloom Boss-Filter v3, Special Zealot priority, AOTE chain, CropFarm | [AutoZealotFarm-Hypixel-Skyblock](https://github.com/tiger3123/AutoZealotFarm-Hypixel-Skyblock) |

---

> [!WARNING]
> **Disclaimer**: Automation and macro modifications are against Hypixel's server rules ([Hypixel Allowed Modifications](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications)). This project is released for **educational, telemetry, and local/private testing purposes only**. Use at your own discretion and responsibility.
