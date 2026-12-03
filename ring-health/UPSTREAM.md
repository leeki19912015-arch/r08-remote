Imported from https://github.com/Anezium/R08-Access-Bridge at commit 5bfb1af555707a85f5acf31f1e1e18c11ae2b5e7 under Apache-2.0. License and NOTICE in app/src/main/assets/licenses/. Host changes: explicit library plugin, Java API desugaring, opt-in periodic sync, phone-specific lifecycle and UI. Original module sources, schemas and tests retained. No glasses-specific shell/ADB integration.

R08 Remote v0.9.2 host modifications: sequential verified native auto settings, opt-in scheduled HRV/stress using manual protocol, separate SCHEDULED sample source, reconnect cleanup. No new firmware commands.

R08 Remote v0.9.3: default history autosync restored to upstream behavior; initial import due immediately and wall-clock resume, measurement save/command serialization, stale GATT notification rejection, bounded final-reading retry, separate measurement/sync status. No change to sensor protocol bytes or sample validity ranges.
