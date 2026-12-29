# Origin of the bundled Material Symbols

The icons of the tabs, the sync indicator and the account (#61) are Material
Symbols, outlined, 24dp, copied as vector drawables. The app does not depend
on an icon library: it needs only these.

| | |
|---|---|
| Repository | https://github.com/google/material-design-icons |
| Path | `symbols/android/<name>/materialsymbolsoutlined/<name>_24px.xml` |
| Commit | `10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7` |
| Copied on | 2026-12-24 (issue #61) |
| License | Apache License 2.0, in `LICENSE.txt` next to this file (unchanged) |

One change: the `android:tint` attribute is removed, because `Icon` sets the
color in Compose.

| Upstream name | In `android/app/src/main/res/drawable/` |
|---|---|
| `local_shipping` | `ic_tab_suppliers.xml` |
| `inventory` | `ic_tab_count.xml` |
| `shopping_cart` | `ic_tab_orders.xml` |
| `history` | `ic_tab_history.xml` |
| `cloud_done` | `ic_sync_synced.xml` |
| `cloud_upload` | `ic_sync_sending.xml` |
| `cloud_off` | `ic_sync_offline.xml` |
| `schedule` | `ic_sync_waiting.xml` |
| `person` | `ic_person.xml` |
| `logout` | `ic_logout.xml` |
| `palette` | `ic_palette.xml` |
| `group` | `ic_group.xml` |
| `arrow_back` | `ic_arrow_back.xml` |
| `add` | `ic_add.xml` (copied on 2026-12-24, issue #63) |
| `cloud_alert` | `ic_sync_stuck.xml` (copied on 2026-12-25, issue #62) |
| `more_vert` | `ic_more_vert.xml` (copied on 2026-12-28, issue #68) |
| `close` | `ic_close.xml` (copied on 2026-12-29, issue #119) |
| `remove` | `ic_remove.xml` (copied on 2026-12-28, issue #67) |
