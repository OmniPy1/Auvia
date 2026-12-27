# Feature dependencies

**PROPOSED · NOT IMPLEMENTED**

Phase dependencies are mandatory for milestone closure. Within a phase use the following build order. A later producer can be represented by a test fixture only in isolated tests. Disable its production actions until admitted.

| Phase | Direct prerequisites | Within-phase order |
| --- | --- | --- |
| 01 | – | Scope → traceability → validation |
| 02 | 01 | Data flows → threats → controls |
| 03 | 02 | Local identity → storage → classification → consent → policy → broker |
| 04 | 03 | Tokens → accessibility → navigation → dashboard |
| 05 | 03 04 | Probes → registry → router → chat → drift |
| 06 | 03 05 | Lineage → retrieval → graph → deletion → citation tests |
| 07 | 04 05 06 | Capture → transcript → playback → persona |
| 08 | 05 06 07 | Skills → agents → isolated coordinator → verifier → supervision |
| 09 | 03 08 | Publisher → manifest → policy adapter → execution → inverse → marketplace |
| 10 | 06 07 09 | Shared projects → specialized editors → export review |
| 11 | 03 06 09 10 | Enrollment → sync → leases → scheduler → dashboard → handoff |
| 12 | 06 11 | Backup → restore drills → replay and diagnostics |
| 13 | 04 07 10 11 12 | Device tests → tuning → repeat accessibility and continuity checks |
| 14 | 01 02 03 04 05 06 07 08 09 10 11 12 13 | Inventory → security and rights review → rebuild → release decision |

Define the journal and verifier interfaces in phase 02. Use local intent records in phase 03, inference accounting in 05 and simulated effects in 08. Live connectors require 09. Ship no background delegation until 11 and no restore exposure until 12. Re-run early theme and deletion tests after their full dependencies arrive.

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Phases](PHASES.md)
