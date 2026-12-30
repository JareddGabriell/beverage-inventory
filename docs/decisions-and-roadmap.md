# Decisions and roadmap

## Context
The restaurant tracks its beverage stock by hand, in a WhatsApp list split by supplier. This app replaces that list. The manager registers suppliers and products, and the staff count the stock on their phones. The restaurant's existing point-of-sale (POS) system stays as it is.

## Feasibility
- **Distribution:** the app is not published on the Play Store. Signed APKs go to GitHub Releases and are installed by invitation through a limited-distribution account in the Android Developer Console (up to 20 devices). Since 30 Sep 2026, Brazil requires a verified developer even for apps installed outside the store.
- **Persistence:** data lives on a server with an automatic daily backup, stored on a different medium.
- **Offline:** Wi-Fi drops in the stock room, so the app is native and offline-first. Changes are queued and sent once the connection is back.
- **WhatsApp:** the app opens a `wa.me` link with the order text already filled in. It does not use the WhatsApp API.

## Decisions
- **App:** Kotlin, Jetpack Compose, Room (source of truth for the UI), WorkManager (sends the queue), Hilt and DataStore.
  - **Navigation:** Navigation 3 (`NavDisplay`), not Navigation Compose 2.x, which its release notes put in maintenance mode (decided in #42, 2026-12-20). ViewModels come from `hiltViewModel()` inside an entry and are scoped to it.
  - **HTTP client:** Retrofit on OkHttp, with kotlinx.serialization for JSON. The decoder ignores unknown fields, so the server can add a field without breaking the app builds still installed.
  - **Server address:** `BuildConfig.SERVER_BASE_URL`, `http://10.0.2.2:8080/` in debug (the development machine, from the emulator). The release value waits for the hosting decision (#71).
- **Backend:** Quarkus (Java 25), PostgreSQL and Flyway, packaged with Docker Compose. The preferred deployment is a local server at the restaurant, backed up off-site.
  - **Deployment:** `infra/docker-compose.yml` runs `db`, `server` and `backup`, the last two in the `prod` profile. The server image is built on the machine from `server/Dockerfile`, which runs Gradle inside Docker, so the machine needs only Docker and a clone. The server answers plain HTTP on port 8080 of the local network; HTTPS is left to the hosting decision (decided in #70, 2026-12-24). Steps in `docs/deployment.md`.
  - **Backups:** a daily `pg_dump` (custom format) to `BACKUP_DIR`, a directory of the host on a second medium (an external disk or a mounted share), marked by the file `.beverage-inventory-backups`. A dump is due 24 hours after the newest, checked every 15 minutes, so a machine that is off at night catches up when it starts. Retention keeps the newest `BACKUP_KEEP` dumps (14) and deletes only after a dump succeeded. `infra/backup/restore.sh` restores into a new database and swaps it in only when the restore succeeded, keeping the replaced one. The copy off-site is left to the operator, outside the stack (decided in #70, 2026-12-24).
  - **Errors:** every error is RFC 9457 problem details (`application/problem+json`), with `type` `about:blank` and the reason phrase of the status as `title`, plus two extension members: `requestId`, and `errors` (`field`, `message`) for a 400 from Bean Validation. A 500 never carries exception text (decided in #43, 2026-12-21).
  - **Request ids:** the server gives every HTTP request a random UUID, returned in the `X-Request-Id` header and printed on every log line of the request. It ignores an `X-Request-Id` sent by the client, so a client cannot write into the logs (decided in #43, 2026-12-21).
- **Sync:**
  - The app generates UUIDs, and the server drops duplicate submissions.
  - Endpoints: `POST /sync/push` and `GET /sync/pull?since=`.
  - **Push:** `POST /sync/push` takes `{"version": "v2", "items": [{"type": "SUPPLIER" | "PRODUCT" | "COUNT" | "COUNT_EDIT" | "ORDER" | "SETTINGS", "payload": ...}]}`, where each payload is the JSON of the app's outbox (`OutboxPayloads.kt`), and at most 200 items. It answers `{"version": "v2", "results": [{"type", "id", "result", "reason"}]}`, one result per item in the order of the items. The result is `applied`, `duplicate`, `stale`, `forbidden` or `invalid`. `reason` is a stable code (`PushReason`) that the app turns into its own text, and is null when the item applied. Another version, a missing token or more than 200 items refuse the whole request; an item that cannot be read is `invalid` with `MALFORMED_ITEM`, so one bad entry never blocks a queue (decided in #57, 2026-12-24).
    - Each item is applied on its own, in its own transaction. The catalog and the settings go first, in batch order, then the counts, then the edits of counts, then the orders, so an item can refer to another one of the same batch (since #133).
    - Permissions come from the sender's token: a staff member's catalog edit is `forbidden`, also when the manager made it on a shared phone. The author in a count's payload only attributes it, and must be a user. The rules of the edits, the orders and the settings are in the Report model.
    - Catalog edits use last-write-wins on the device's `updated_at`: the same `updated_at` is a `duplicate`, an older one is `stale`. The settings follow the same rule (#133). A device time (`updated_at`, `deleted_at`, `counted_at`, `edited_at`, `ordered_at`) more than 5 minutes after the server's is `invalid`.
    - Deleting a supplier soft-deletes its products, and moves their `updated_at` up to the supplier's, so older queued edits of them are `stale`. A product that is not deleted, under a deleted supplier, is `invalid`.
    - A count needs at least one line, products the server has, of any supplier, and line ids of its own. A product deleted since the count is accepted, because the count is history. A count already received is a `duplicate` and is never changed. Its `startedAt` is optional, and one after `countedAt` is `invalid` (#133).
    - The field rules repeat the V1 and V7 constraints (a `UNIT` with more than one unit is `UNIT_HOLDS_ONE`), plus bounds on text: a name up to 200 characters, a WhatsApp number up to 32, notes, descriptions and line notes up to 2000. The V8 constraints are repeated too, with the header of the order message up to 500 characters and a whole order message up to 50,000.
  - **Pull:** `GET /sync/pull?version=v2&since=<cursor>` answers `{"version": "v2", "changes": [{"type": "USER" | "SUPPLIER" | "PRODUCT" | "COUNT" | "COUNT_EDIT" | "ORDER" | "SETTINGS", "payload": ...}], "cursor": "...", "hasMore": true | false}`. Each payload has the shape of the push payload of its type, deleted rows included; a count comes with its `items`. `USER` is the user directory: `id`, `username` and `active` only, never the email, role or password (the username since #118). Every signed-in user pulls every change. The first pull has no `since`; the app pulls again at once while `hasMore` is true, and an empty page returns the cursor it got. Pages hold at most 200 changes (`sync.pull.page-size`), a count or an order with its items being one. A cursor the server did not issue, an empty one included, and a missing or unknown `version` are a 400 problem; the app recovers from a refused cursor by pulling again without one (decided in #58, 2026-12-24).
    - The cursor is opaque: the base64url text of a position in the change order, which is the transaction that wrote a change (`change_xid`, V5), then its `change_seq`. A page holds only changes of transactions older than every transaction still in progress (`pg_snapshot_xmin`), and is read in one repeatable-read snapshot, so no change can appear behind a cursor already handed out. This resolves the LANDMINE of the change sequence below.
    - LANDMINE: a transaction that stays open holds back the pull of every change written after it started, in every table, until it ends. It delays the devices; it does not lose data. Keep write transactions short.
  - **Sending the queue:** `SyncWorker` (WorkManager) pushes the outbox oldest first, in batches of 200. A sync is asked for on every new change, on every login and when the app opens (`SyncTrigger`), plus every 15 minutes, always with a network constraint. An entry answered `applied`, `duplicate` or `stale` is deleted after the answer; `forbidden` and `invalid` stay as rejected with the reason. No answer, an error status or a result that does not match its entry leaves the entry pending (decided in #59, 2026-12-24).
    - **Retries:** 10 seconds after a failure, then twice as long each time. The first one has to come well within the 60 seconds in which the server takes a used refresh token again, so a refresh waits 10 seconds for its answer, not the 30 of the other calls. After 6 retries the queue waits for the next periodic sync, instead of waits that grow up to 5 hours.
    - **Catalog edits on a shared phone:** the manager's edits wait in the queue while staff is signed in, instead of being sent and rejected, and go once the manager signs in on that phone. A catalog edit made by anyone but the signed-in user counts as the manager's, because the app offers those edits to the manager only; the outbox keeps the author's id, not the role.
    - A count refused as `UNKNOWN_PRODUCT` stays pending, not rejected, while an edit of one of its products waits for the manager on the same phone. So does the edit of a count that adds such a product (#133).
    - **Edits, orders and settings on a shared phone** (#133): the edit of a count goes while its author or the manager is signed in, and an order or a change of the settings only while the manager is. An edit or an order refused as `UNKNOWN_COUNT` stays pending while its count is still to be sent from the same phone. When the count itself was refused, they are refused too, because it never goes again.
    - **State for the indicator** (`SyncStateRepository`): synced, sending N, offline with N queued, or not receiving: nothing left to send, but the pull is stuck (#62). What waits for the manager, and what needs it, is part of N while offline. When they are all that is left for staff, the state is synced and says how many there are.
    - LANDMINE: the network constraint asks for validated internet access. If the server ends up on the restaurant's LAN (#71), the queue would wait whenever the internet is down, even with the server in reach.
  - **Pulling the changes** (`ChangePuller`, decided in #60, 2026-12-24): the same `SyncWorker` run pulls after the push, whatever the push ended with, and pages until `hasMore` is false. Each page and its cursor go in one Room transaction, and only when the stored cursor is still the one the page was asked with: the immediate and the periodic work can run at once, and a cursor another run moved or cleared must not be written over. A page that cannot be read or written keeps nothing and leaves the cursor on the page before; the run tries again, and so does a page that says there is more with the cursor it was asked with. A 400 problem that names no invalid field refuses the cursor: it is dropped and the pull starts again from the beginning. A 400 that lists invalid fields (a payload version the server no longer takes), or a 400 without a cursor, keeps the cursor and tries again later. With nobody signed in there is no pull. A change of a type this build does not know is left out.
    - Users are upserted; suppliers and products too, deletes included (`deleted_at`). A count already stored (one this phone sent) is left as it is, and so are the edit of a count and an order.
    - A pulled supplier, product or settings record does not replace a stored version that is newer: that is an edit still to be sent, or one the server took after the page was read, which a later page brings. A stored version that is an edit the server rejected does not count, and an older one gives way: the server answers it stale.
    - **A refused catalog edit, or change of the settings:** when the server answers `stale`, `forbidden` or `invalid` to one that the phone still shows (the stored row has the edit's `updated_at`), the sender clears the pull cursor in the transaction that settles the entry. The server's version did not change, so it is behind the old cursor; the pull of the same cycle starts from the beginning and brings it back. The row stays until then, because the server may have it (offline-sync.md). When a pull from the beginning ends, a row that still shows a rejected edit is one the server does not have: it was created here and never synced, so it is deleted. The rejected entry stays in the queue with its reason, and a count made against it stays too (counts are append-only).
    - LANDMINE: a pull from the beginning downloads every row again, counts included. It only follows a refused catalog edit, which should be rare. Until it ends, the phone shows the refused version.
    - A pull that cannot get past a page retries like the push and then waits for the periodic sync. It is recorded in Room (`sync_pull_stuck`, a single row with the time it got stuck): a page that cannot be read or written, a page that says there is more with the cursor it was asked with, or a 400 that does not refuse the cursor. A lost connection or a server error is not recorded, so the two cases can be told apart; neither is a 200 whose body does not decode, which is what a captive portal answers. It is recorded only while the stored cursor is still the one the run stopped at, because another run may have moved it. The transaction of a page that moves the cursor, or of the last page, deletes the row: the changes arrive again, even if that run then loses the connection. The indicator and the device queue screen read it (decided in #62, 2026-12-25).
  - Deletions are soft deletes (`deleted_at`).
  - Counts, their edits and the orders are append-only and are never overwritten.
- **Authentication:**
  - The login screen is the same for everyone. The user's role (manager or staff) defines their permissions.
  - Sessions use JWT. Each device needs a connection for its first login.
  - **Login:** `POST /auth/login` takes a username (matched whatever its case) and a password, and returns an RS256 access token: subject the user's public id, groups the role, issuer `beverage-inventory`. Passwords are bcrypt at cost 12. An unknown username, a wrong password and an inactive account get one 401 response, and an unknown username is checked against a stand-in hash so it takes as long (decided in #47, 2026-12-23).
  - **Token responses:** the login, the refresh and the sign-up confirmation also return `user`, with the user's public id, username and role, so the app keeps the username with the session and opens offline (decided in #53, 2026-12-23; the username in place of the name since #122).
  - **Session on the device:** the app keeps the tokens and the user in a DataStore file of its own, encrypted with AES-256-GCM under a key that the Android Keystore creates and keeps. The file is left out of backups and device transfers, since the key never leaves the device. After the first login the app opens offline with that session until the refresh token expires, then shows the login again (decided in #53, 2026-12-23).
  - **Refresh in the app:** the endpoints that need a user go through their own HTTP client (`@Authenticated`), which adds the access token and, on a 401, refreshes it once for all the calls waiting. A refresh refused with a 401 ends the session on the device, and the login shows. Any other failure (no connection, a 5xx) keeps the session, and the call fails as a connection error, to be tried again later. A refresh with no answer is repeated once at once, because the server may have used the token up and takes it again for 60 seconds only (decided in #56, 2026-12-24).
  - **Sign-out:** it works offline. The app deletes its session first and then calls `POST /auth/logout`, without a retry: if the server cannot be reached, the refresh token stays valid there until it expires, but the device no longer has it (decided in #56, 2026-12-24).
  - **Auth errors:** a missing, expired or invalid token is a 401 problem with the `WWW-Authenticate: Bearer` challenge; a wrong role is a 403 problem. Authentication is not proactive: a token is checked only on an endpoint that needs one, so a stale token in a client does not block `/api/ping`, `/auth/login` or `/q/health` (decided in #47, 2026-12-23).
  - **Signing keys:** an RSA key pair from the environment in production (`JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY`); the server does not start without either. Dev and test generate a key pair in memory (decided in #47, 2026-12-23).
- **Monorepo:** `android/`, `server/`, `infra/`, `docs/` and `.github/workflows/`.

## Whole-stock model
Decided on 2026-12-29, after a test of the app on an emulator showed that the model was wrong. These decisions replace what the MVP section says about the same subjects; the parts they replace are marked there until their issue is done.

1. **A count is of the whole stock**, not of one supplier: a single list of every product, in alphabetical order, with a search by name (#119).
2. **A package is a type and a number of units.** The type is picked from a list: Caixa (`BOX`), Fardo (`BUNDLE`), Engradado (`CRATE`) or Unidade (`UNIT`). Unidade fixes the units at 1; the other types hold 1 or more (#120).
   - **In the editor** (built in #120): a new product has no type until the manager picks one, and is not saved without it. Unidade fills the units with 1 and locks the field. Leaving Unidade empties it, because the app set that 1 and nobody typed it; a change between the other types keeps the units.
   - **In the list:** "Caixa com 12", and only "Unidade" for a product sold by the unit.
3. **Minimum and target stock leave the screens.** The columns may stay in the databases, unused (#120 for the editor, #119 for the alert of the count, #123 for the payloads and the code that is left).
   - **In the payloads** (built in #123): push and pull no longer carry `minStock` and `targetStock`. They were optional in `v2`, so the version stays. An entry queued with them is accepted, and they are ignored.
   - **In the databases:** `min_stock` and `target_stock` stay in PostgreSQL and in Room, and nothing reads or writes them. The server keeps the values that were stored; the app empties its copy when a product is edited or pulled again.
   - **In the queue screen:** the app keeps the texts of the three reasons that the server no longer gives (`STOCK_PAIR_INCOMPLETE`, `MIN_STOCK_NEGATIVE`, `MIN_STOCK_ABOVE_TARGET`), for entries that were already refused. Never use these names again for another reason.
4. **The order starts from a count.** The manager sees each product with its counted units and types how many packages to order. The order comes out grouped by supplier, with one WhatsApp message for each (#121, see Orders).
5. **The sign-ups ask only for a username**, not for a name: the manager's and the one with an invite. The username shows in the history and in the staff list (#122).
   - **In the server** (built in #122): no request or response of the accounts has a name. One sent by an older app is ignored, new accounts store none, and the columns stay, unused.
   - **In the app:** a session stored by an older build has no username. It stays signed in, shows a person in the avatar and only the role in Conta, and gets the username with its next refresh.

The base is #118: the V7 migration, version 2 of the sync payloads, version 3 of the Room database and the domain, without the screens. Its own decisions:

- **Older products:** a product with 1 unit per package becomes Unidade, and any other becomes Caixa. The manager corrects the type in the editor (#120). A queued edit without a type gets the same default on the server.
- **Older counts:** the server keeps the supplier of the counts made before, but nothing reads it, and new counts have none.
- **The username becomes visible to everyone signed in**, through the user directory. It was left out before because it is half of a login; now it is what identifies an author. Email, role and password stay out.
- **Payload v1 is refused.** No build was ever released, so no phone reads it. From v2 on, the rule of `offline-sync.md` holds: a breaking change adds a version and keeps the old one.
- A new package type is a breaking change, because an installed app cannot read a type it does not know.

## Report model
Decided on 2026-12-30, after a second test of the app with the server. The issues are #133 to #137. As with the Whole-stock model, these decisions replace what the MVP section says about the same subjects; the parts they replace are marked there until their issue is done.

1. **A count is a report**, with its author, start, end and every product counted. In code and in the databases it stays `COUNT` and `stock_count`; "relatório" is the word of the screens.
2. **A draft** lives only on the phone of who counts, one for each person, offline, until its author finalizes it. Finalizing creates the report, which syncs (#134).
3. **A finalized report can be edited** by its author and by the manager. Each edit is a new append-only record: who, when, product, old and new units. Nothing is overwritten (#135).
   - An edit changes the units only, not the note. It can add a product that was left out, with an empty old value, and cannot remove one.
   - Its author and the manager see the edits in the detail, newest first, each with its send status. The other staff see the current units only. A report that the server refused cannot be edited.
   - The units are typed in an empty field, next to the current ones. LANDMINE: a field that starts with the units of when the screen opened would undo the edit of another phone that arrives meanwhile. The same units record nothing.
   - A product that another phone deletes while it is being added cannot be saved, and the screen says why. One that the report already has can still be corrected.
4. **The order of each supplier is stored** and synced, linked to its report, with who sent it and when. It still leaves through a `wa.me` link, without the WhatsApp API. Only the manager sees the orders in the detail of a report (#136).
5. **The manager chooses the header of the order message**: free text, one for all suppliers, synced, and adjustable when sending. The app adds no date to it. The rest of the message is built from the report and is no longer editable (#136).
6. **Staff have an email**, required and confirmed by a code when they redeem the invite, and "Esqueci minha senha" is for everyone (#137).
   - **An invite sends at most 5 emails**, whatever their address, so that a leaked invite code cannot flood mailboxes. A send that fails counts too. The code of the 5th still works, but another email needs a new invite from the manager.
   - **Deactivating a staff member clears their email.** Emails are unique and there is no reactivation, so a person who comes back needs a new account and can use the same address.

The base is #133: the V8 migration, the new types of the sync payloads, version 4 of the Room database and the domain, without the screens. Its own decisions:

- **Current units:** the units of a product in a report are those of its newest edit, by the time of the device and then by the greater id, or the counted ones when it has none. An edit that the server refused does not count. `CurrentUnits` in `:core:domain` is the rule, and everything that reads the units of a count follows it: the last count of a product, the history and the order.
  - LANDMINE: the ids are compared as text, the order of SQLite and PostgreSQL. `UUID.compareTo` compares signed numbers and gives another order.
  - The phone gives an edit the later of its clock and 1 ms after the newest edit it knows of the same product in the same report that the server did not refuse, as in the catalog (Last-write-wins).
- **Two edits of the same product by two phones are both kept.** The old value is what the author saw, and the server does not compare it.
- **Who may push what:** an edit needs an author who made the count or is the manager, and a sender who made the edit or is the manager. An order and the settings are of the manager only. Anything else is `forbidden`, per item.
- **Everything reaches every phone** through the pull, the edits and the orders included. The screens decide who sees them, not the server.
- **An order is history:** it keeps the packages, the package type and the units per package of that moment, and the whole message. It is accepted also after its supplier or a product was deleted.
- **The settings are one record** with a fixed id, last-write-wins by `updated_at`. Until the manager saves them there is none, and the app uses its default header.
  - LANDMINE: the id is a constant in the server (`RestaurantSettings`), in V8 and in the app (`RestaurantSettingsEntity`). With an id generated on each phone, two phones of the manager would create two records.
- **The payload version stays `v2`**, because everything new is optional or a new type. A count queued without `startedAt` is accepted. The server is updated before the app (`docs/deployment.md`).

## Stock rules
- **Per product:** a package type and the units per package (see Data model).
- **Counting** is always done in units.
- **Order:** whole packages, typed by the manager from a count, grouped by supplier. `CountOrder` in `:core:domain` is the rule.

## MVP
Decided in the planning session of 2026-12-08. The work is planned in the [MVP milestone](https://github.com/JareddGabriell/beverage-inventory/milestone/1).

### Navigation
- **Tabs:** Fornecedores, Contar, Pedidos (manager only) and Histórico.
- **Sync indicator** at the top: "Sincronizado", "Enviando 3…", "Offline · 2 na fila", "2 na fila" when all that is left waits for the manager, or "Sem receber alterações" when nothing is left to send but the pull is stuck (#62). It opens the device queue screen, which also lists the items the server rejected.
- **Device queue screen** (decided in #62, 2026-12-25): read-only, nothing leaves the queue from it. Two sections, "Aguardando envio" and "Recusados pelo servidor", each in the order the changes were made. An entry shows what it is (count, supplier, product, or the deletion of one), its name ("Estoque" for a count), its author from the user directory (or the session's username for the signed-in user) and when it was made, on the phone's clock. A rejected entry adds the server's reason in pt-BR; a reason code this build does not know gets a general text. A stuck pull shows a notice above both sections, with the time it got stuck, also when the queue is empty.
- **Avatar panel:** Conta and Sair. Conta holds the theme setting and, for the manager only, staff management.
- **Theme setting** (decided in #69, 2026-12-28): Sistema (the default), Claro or Escuro, for each phone and not for each user; it is not synced. The screen, the window behind it, the splash and the system bar icons follow it. From Android 12 (API 31) on, Android keeps the mode of the app, so the splash is right too. On Android 8 to 11 the window that opens the app follows the system until the app reads the setting, which was accepted: AppCompat would not change it, because its mode exists only while the app runs.
- A screen opened over a tab, such as Conta or the device queue, hides the tabs. Back returns to the tab, then to the first tab, then leaves the app. Each tab keeps its state while another one shows (decided in #61, 2026-12-24).
- What waits for the manager is pending, so the indicator counts it and does not say "Sincronizado". It does not say "Offline" for it alone, because the phone may have a connection. What the server rejected does not change the indicator: it shows on the device queue screen (#62) (decided in #61, 2026-12-24).

- A tap on a supplier opens its products, for every role. The manager edits the supplier, adds products and opens each one from there; staff only reads (decided in #64, 2026-12-25).

### Shared devices
- Each outbox entry keeps its author.
- A count is attributed to who counted it (in the payload). The server also records who sent it (from the token).
- Signing out with a pending queue shows a warning, and the queue stays on the device.

### Counts
- One count for the whole stock.
- Partial counts are allowed: items without a quantity are left out, after a confirmation.
- An optional note per item.
- Always in units, with a button that adds one package and names its type, such as "+1 caixa (12)". A product sold by Unidade has no such button.
- Never edited. A correction is a new count. Replaced on 2026-12-30: a finalized count is corrected by edit records (Report model). The screens still work as written here until #134 (the draft).
- **Count screen** (decided in #65, 2026-12-25; of the whole stock since #119, 2026-12-29):
  - The Contar tab is the count: every product that is not deleted, of every supplier, by name. Both roles count.
  - A search above the list finds the products by name, whatever the case and the accents (`NameSearch` in `:core:domain`). It only hides: what was typed for a hidden product is kept, and the save, its confirmation and the refusal of a number consider every product. A refused number that the search hides clears the search, and the list goes to the first refused product.
  - Each product shows its supplier below its name, because two suppliers can sell a product of the same name. The search is by the name of the product only.
  - Each product shows its last count, by any phone. The last count is the newest by `counted_at`; of two made in the same millisecond, the one the history lists first.
  - Units are read as in the product editor (`CountRules`): "1,5" is refused at the save and never read as 15. Zero is a count, and an empty field is not.
  - A product without units is left out with its note, and the confirmation says so. A count with nothing typed cannot be saved, because the server refuses a count without items.
  - A change of the catalog that arrives during a count (a new name, another package) shows at once and keeps what was typed. A product deleted meanwhile leaves the count.
  - After the save, the tab says "Contagem salva." and the next count starts empty.
  - What is typed, the search included, survives the end of the process by Android (saved state), and a save goes on when the user leaves the screen. When the process ends after a save, what was saved does not come back as typed.
  - Another tab, or a screen opened over the tabs, keeps what is typed and asks nothing. What would lose it asks "Descartar esta contagem?" first: the back of the system on the tab, and signing out. Back on the first tab, which leaves the app, returns to the count that is not saved.

### Orders
Built from a count since #121 (2026-12-29). Before, the app suggested an order from the minimum and the target stock.

Replaced on 2026-12-30 (Report model), and true of the screens until #136: the first line with the date, the editable text, and that nothing of an order is stored.

- Manager only.
- Quantity: whole packages, typed by the manager. Nothing is suggested. An empty field or zero leaves the product out.
- Message, one for each supplier:
  - first line, verbatim: "Olá! Segue o pedido de bebidas do restaurante (dd/mm/aaaa):"
  - one line per item, with the packages and the total in units: "• produto: 2 fardos (24 un)". The name follows the type and the number: "1 caixa", "2 caixas", "1 fardo", "2 fardos", "1 engradado", "2 engradados". A product sold by Unidade shows only the total, "• produto: 5 un".
  - last line, verbatim: "Obrigado!"
- The text is editable before sending and has a copy button.
- When the supplier has no WhatsApp number, `wa.me` opens without a number.
- **In `:core:domain`** (decided in #46, 2026-12-24; from a count since #118 and #121):
  - `CountOrder.of` takes the suppliers, the products, the units of the count and the packages by product. It keeps the order of the suppliers and products it is given, and leaves out what is deleted, was not counted or has no packages. `CountOrder.packagesOf` reads the packages as typed: "1,5" is refused and never read as 15.
  - `OrderMessage` takes its texts as format strings from `strings.xml` and formats them with `Locale.ROOT`. The date is the day of the injected clock in its zone.
  - LANDMINE: the names of the packages are pairs of strings ("caixa", "caixas") and not a `plurals` resource. Android picks the form of a plural by the language of the phone, and the message is in pt-BR on every phone.
  - `WhatsAppLink` keeps only the digits of the number and percent-encodes the UTF-8 text, leaving only the RFC 3986 unreserved characters, so a space is `%20`. It is not `java.net.URLEncoder`, which writes a space as `+`.
- **Order screens** (decided in #67, 2026-12-28, and #121, 2026-12-29):
  - The Pedidos tab lists every count on this phone, the same list as the history, and a tap starts an order from one.
  - The order is one screen with two steps, the products and the review, so that it lasts until the last supplier. Back in the review returns to the products with what was typed; back in the products ends the order. With packages typed, it asks "Descartar este pedido?" first, since nothing of the order is stored.
  - The products of the count are by name, each with its supplier, the counted units and how it is sold. The field has the name of the package ("Fardos"). A number that cannot be read is refused at the review, and the list goes to the first one.
  - A product that was deleted, whose supplier was deleted, or that this phone does not have stays in the list, without a field, and says why it cannot be ordered. So does one whose supplier has not reached this phone yet, which says to sync and not that the supplier was deleted. One deleted during the order leaves the messages.
  - The review has the suppliers by name, each with its message and its buttons. A supplier whose link was opened shows "Já aberto no WhatsApp"; the app cannot know whether the message was sent, and it can be opened again. The mark stays when the order or the text changes after that, and a notice says that the supplier has the older version, until the message is opened again. A supplier left without anything to order has no message, so a notice with its name says so.
  - A message follows the order until the manager edits it. After that it never changes by itself: once a line of its order changes, a notice says that the two differ, with a button that builds the message again and drops the edit.
  - A message has the date of the day it is sent or copied, also when the screen was opened the day before. An edited text keeps the date it has.
  - A blank message can be neither sent nor copied.
  - The packages, the edited texts, the step and the suppliers already opened survive the end of the process by Android (saved state), since sending leaves for another app. They end with the screen and never reach the database.
  - A phone with neither WhatsApp nor a browser says so, and the copy still works.

### History
- The list of the reports: start, end, author, number of products, notes, and "Editado" on the ones that were edited. A count made before #133 has no start and shows only its end.
- A detail screen: current units, notes and send status and, for the author and the manager, the edits and the way to make one (Report model, #135).
- **History screens** (built in #66, the edits in #135):
  - Every count on this phone, newest first by `counted_at`; counts made in the same millisecond follow their ids, the order the last count of a product uses too. Both roles see the counts of everyone.
  - The list says how many products a count has and whether any has a note. The detail lists the products by name, with the units and the note of each.
  - A count keeps the names of a deleted product and of an inactive author. What this phone does not have shows as unknown, and the signed-in user's username comes from the session until the directory has it.
  - Send status: "Aguardando envio" or "Recusado pelo servidor", with the reason, while the count is in this phone's outbox; "Enviado ao servidor" otherwise. A push whose answer was lost stays "Aguardando envio" until the resend is acknowledged. An edit follows the same rule, and says nothing once the server has it.
  - An edit that the server refused does not mark its report as edited. It stays in the detail with the reason.

### Accounts
The sign-ups ask for a username and no name (#122).

- **Manager:** exactly one.
  - Signs up in the app with an email code and a one-time install code generated by the server. Sign-up closes once the manager exists.
    - `POST /auth/sign-up` takes the id the app generated for the manager, the install code, email, username and password (8 to 128 characters), and answers 204 once the email code is sent. `POST /auth/sign-up/confirm` takes the id and the code, creates the manager and returns a session, as a login does. Once the manager exists, both answer 409 (decided in #50, 2026-12-23).
    - Install code: 20 base32 characters (100 bits) shown in groups of 4, accepted whatever the case, hyphens and spaces. While no manager exists, the server generates one at startup and writes it once to the log at WARN; `MANAGER_INSTALL_CODE` replaces it and is not logged. 5 wrong codes in a row lock the start for 15 minutes (429 with `Retry-After`), for the whole server, in memory. A wrong code is a 403 (decided in #50, 2026-12-23).
    - Email code: 6 digits, valid for 15 minutes, stored as a bcrypt hash. The 5th wrong code invalidates it. There is one pending sign-up at a time, stored in `manager_sign_up` (V3): a new start replaces it and sends a new code. A wrong code is a 400, an expired or replaced sign-up a 410, and a code with no attempt left a 429 without `Retry-After`, because only a new start helps (decided in #50, 2026-12-23).
    - In dev mode the emails go to Mailpit on the developer's machine (`infra/docker-compose.yml`, profile `dev`); the tests use the mailer's mock mailbox (decided in #50, 2026-12-23).
  - Resets their password by email, as every active account with an email does since #137.
    - `POST /auth/password-reset` takes an email and answers 204 whatever the address, so it does not tell which address has an account. Only the address of an active account gets a code. The lookup, the stored code and the email happen after the response, on one background thread, so the response time does not tell either; a failed send is only logged (decided in #51, 2026-12-23).
    - At most 5 starts per address in 15 minutes send an email; the others get the same 204 and send nothing. The count is in memory and covers unknown addresses too (decided in #51, 2026-12-23).
    - Code: 6 digits, valid for 15 minutes, stored as a bcrypt hash in `password_reset` (V4), one pending reset per user. A new start replaces the code and its attempts, and the 5th wrong code invalidates it (decided in #51, 2026-12-23).
    - `POST /auth/password-reset/confirm` takes the email, the code and the new password (8 to 128 characters). A success sets the password, deletes the code, revokes every refresh token family of the account and returns a new session, as a login does. Every refusal is the same 400: an unknown address, a wrong, expired, used or replaced code, or a code with no attempt left (decided in #51, 2026-12-23).
  - Email goes over SMTP configured by environment variables, with a fake in tests. No SMS.
    - The Quarkus Mailer sends plain text through STARTTLS with a required login; dev and test use its mock mailbox. Recipient addresses are never logged. The subjects and bodies are in pt-BR, the second exception to English after the Android strings (decided in #49, 2026-12-23).
- **Staff:** join with an invite code.
  - The manager generates the code in the app and shares it through the Android share sheet.
  - In the app, "Tenho um convite": the code, then email, username and password, then the code sent to the email (#137).
    - The app checks the code first, then asks for the email, username and password of a new-staff invite, or for the new password of the username a reset invite keeps. Every refused code gets one message, since the server answers one 400; a taken username or email keeps the form and the account id for the retry. The code lives only in the screen's ViewModel, never in the back stack that Android saves, so a process death sends the staff member back to the code, which still works (decided in #55, 2026-12-25).
  - Invite codes are single-use, expiring, stored hashed and attempt-limited.
    - Code: 12 base32 characters shown in groups of 4 (`ABCD-EFGH-IJKL`), accepted whatever the case, hyphens and spaces, like the install code. The first 4, the lookup, find the invite and are stored as they are; the other 8, the secret (40 bits), are stored as a bcrypt hash in `staff_invite` (V6). An invite is valid for 72 hours and works once (decided in #52, 2026-12-24).
    - A wrong secret counts as an attempt on its invite, counted before the check, and the 5th invalidates it. A right code, in a check or a redeem, gives its attempt back, so a check followed by a redeem uses none. A code that is not a code, unknown, wrong, expired, used, replaced or with no attempt left gets one 400, for the same bcrypt work (decided in #52, 2026-12-24).
    - `POST /staff/invites` (manager) creates a new-staff invite, or with `staffId` a reset invite for an active staff member, which replaces the pending one of that member; it answers 201 with the code, shown this once, the kind (`new-staff` or `reset`) and the expiry. An unknown id or the manager's is a 404, an inactive staff member a 409 (decided in #52, 2026-12-24).
    - `POST /auth/invite/check` (open) answers with the kind, the expiry and, for a reset invite, the username it keeps. `POST /auth/invite/redeem` (open) takes the code of a reset invite and a password (8 to 128 characters), sets the password, revokes every refresh token family of the member and returns a session, as a login does (decided in #52, 2026-12-24; for reset invites only since #137).
    - A new-staff invite is redeemed in two steps (decided in #137, 2026-12-30). `POST /auth/invite/sign-up` (open) takes the invite code, the id the app generated, email, username and password, and answers 204 once a 6-digit code is sent to the email. `POST /auth/invite/sign-up/confirm` (open) takes the id and the code, creates the active staff account, uses up the invite and returns a session. The email code follows the rules of the manager's sign-up, with one pending sign-up per invite, stored in `staff_sign_up` (V9). A taken username or email is a 409 that names the field and leaves the invite usable; a start after the 5th email of the invite is a 429.
  - The manager lists staff, deactivates them, and issues a new invite to reset a forgotten password.
    - `GET /staff` lists every staff member, active or not, with id, username and state, by username; never the manager. `POST /staff/{id}/deactivate` answers 204, also when the member is already inactive: it blocks the login, clears the email (#137), revokes every refresh token family and deletes the pending invite of the member. An unknown id or the manager's is a 404. A staff token on these endpoints is a 403 (decided in #52, 2026-12-24).
    - There is no reactivation yet: the username of an inactive member stays taken. An access token issued before the deactivation stays valid until it expires, at most 15 minutes.
    - **In the app** (decided in #68, 2026-12-28): "Gerenciar equipe", in the manager's Conta, is the one screen that reads from the server and not from Room. It needs a connection, asks for the list each time it opens or resumes, and keeps nothing on the phone: the server decides who has access. Offline it shows why and a retry.
    - The code of a new invite lives only in the screen's ViewModel, with its expiry on the phone's clock, until the manager closes it; after that only a new invite helps. It is shared as text through the Android share sheet, and the text does not say who a reset invite is for. Back waits for the answer to a deactivation or an invite, so its failure or its code is seen; a deactivation goes on even if the screen ends.
- Login attempts are limited, as the codes are: 5 failed logins in a row lock the username for 15 minutes, with a 429 problem and `Retry-After`. A success resets the count, and a failure older than 15 minutes is forgotten. Unknown usernames are counted and locked the same way. The count lives in the server's memory, so a restart clears it (decided in #47, 2026-12-23).
- No App Links: they need a public domain.

### Sessions
- Access token: 15 minutes.
- Refresh token: 30 days, rotated on every use.
  - Each refresh token is valid for 30 days from its own issue, so every refresh extends the session; there is no absolute limit (decided in #48, 2026-12-23).
  - A login starts a token family. `POST /auth/refresh` retires the presented token and returns a new access token and the next refresh token. Only the SHA-256 of a token is stored: it is 256 random bits, so a fast hash is enough.
  - Reuse: a token that was already rotated and is presented again up to 60 seconds after its rotation, with the family not revoked and the user active, is rotated again: the client gets new tokens and the family stays. Later than that, the reuse revokes the whole family. So a retry after a lost response, and two concurrent refreshes with one token, keep the session. Within the window, a copied token presented right after the rightful client gets a second live branch of the family that is never detected (decided in #48, 2026-12-23, replacing the strict reuse decided earlier the same day).
  - `POST /auth/logout` revokes the family of the presented token, and answers 204 even for an unknown or revoked token, so a retry succeeds. Other devices keep their families. A deactivated user cannot refresh.
  - Every refused refresh gets one 401 problem: the client only needs to sign in again.

### Last-write-wins
- Catalog edits compare the `updated_at` set by the device.
- The phone gives every catalog edit and delete the later of its clock and 1 ms after the stored version's `updated_at` (`CatalogRepository`). So an edit made after the clock moved back, or in the same millisecond, is still newer than the version it replaces and is not refused as `stale`. `deleted_at` stays the time of the clock (decided in #63, 2026-12-25).
- Saving in an editor never brings back what another phone deleted. When the pull stored the delete while the editor was open, `CatalogRepository` saves nothing, and the editor says so and keeps what was typed. A product is not saved under a deleted supplier either, which the server would refuse (decided in #64, 2026-12-25).
  - The manager can also delete one product, in its editor and after a confirmation. It is a soft delete, and the counts that have the product stay, because they are history (decided in #64, 2026-12-25).
  - LANDMINE: the phone only knows the deletes it has pulled. An edit saved before that pull is newer than the delete, so last-write-wins still undoes the delete on the server.
- The server rejects an `updated_at` more than 5 minutes in the future.

### Still open
- Hosting and HTTPS: how the phones reach the server over HTTPS. Left out of #70, which serves plain HTTP on the local network; decided before #71, whose release build uses HTTPS only.
- Pull cursors after a restore: the server accepts a cursor ahead of its data, so after a restore the phones miss changes without noticing (the LANDMINE in `docs/deployment.md`).

### Out of the MVP
- POS integration, the waiter app and other integrations (roadmap items 2 to 4).
- Reports, charts and exports.
- Push notifications for the minimum stock.
- Barcode scanning and product photos.
- Password recovery by SMS.
- More than one manager.
- App Links.
- Several restaurants, iOS and the Play Store.
- The OpenAPI contract test.
- The launcher icon, until the restaurant's SVG arrives.

## Data model
- **Supplier:** name, optional WhatsApp number, notes. Deleting a supplier soft-deletes its products.
  - The WhatsApp number is Brazilian: the area code and 8 or 9 digits, typed with or without `+55`, spaces, parentheses and hyphens. The app stores its digits always with the 55, because a `wa.me` link needs the country code, and shows it as `(11) 90000-0000`. A number of another country is refused. `SupplierRules` in `:core:domain` holds the rule; the server only bounds the length (decided in #63, 2026-12-24).
- **Product:** name, description, supplier, package type (`BOX`, `BUNDLE`, `CRATE` or `UNIT`) and units per package (at least 1, and exactly 1 for `UNIT`). The columns of the minimum and target stock are unused since #123. No sku.
  - `ProductRules` in `:core:domain` reads the units as typed: a whole number without a sign or a decimal separator, so "1,5" is refused and not read as 15 (decided in #64, 2026-12-25).
- **Count:** author (who counted), sender (who sent), started at (none before #133), counted at (the end).
- **CountItem:** product, quantity in units, optional note.
- **CountEdit** (#133): count, product, author, sender, old units (none for an added product), new units, edited at.
- **Order** (#133): count, supplier, author, sender, ordered at, the message as it was sent, and one line per product with the packages, the package type and the units per package.
- **Settings** (#133): the header of the order message, updated at.
- **User:** username, email (required for new accounts since #137, cleared when a staff member is deactivated), role, active. The name column is optional since V7 and unused since #122.
- **Schema:** the first Flyway migration, `V1__create_users_catalog_and_counts.sql` (#44), creates `app_user`, `supplier`, `product`, `stock_count` and `stock_count_item` with client UUIDs as ids, named constraints for the rules above, a case-insensitive unique username and email, one line per product in a count, and a partial unique index that allows one manager. Count and CountItem are stored as `stock_count` and `stock_count_item`, so the tables do not read as the SQL aggregate `count()`.
- **Whole-stock migration:** `V7__whole_stock_counts_and_package_types.sql` (#118) adds `product.package_type` and makes `stock_count.supplier_id`, `app_user.name` and `manager_sign_up.name` optional. It drops nothing. It writes every product once, so that each one moves in the change sequence and the phones pull its type; `updated_at` stays, so an edit still queued on a phone wins.
- **Report migration:** `V8__count_reports_orders_and_settings.sql` (#133) adds `stock_count.started_at`, null in the counts made before, and the tables `stock_count_edit`, `supplier_order`, `supplier_order_item` and `restaurant_settings`. It changes no row.
- **Change sequence:** every synced table has a `change_seq` from one global PostgreSQL sequence, set by a trigger on every insert and update, whatever the client sent. Pull pages and the pull cursor are built on it (decided in #44, 2026-12-22).
  - LANDMINE: the number is taken when the row is written, not when its transaction commits, so a cursor on `change_seq` alone skips a change that commits late. Resolved in #58: V5 records the writing transaction in `change_xid` on every synced table, and the pull orders by `(change_xid, change_seq)` below the oldest transaction still in progress (see Pull above). A new synced table needs both columns.
- **Local database:** Room (`AppDatabase`, version 4) has the synced tables under the server's names, `app_user` as a directory of id, username and active, `outbox` and the single-row `sync_cursor` (decided in #45, 2026-12-23).
  - Version 3 (#118) is migrated by hand (`Migration2To3.kt`). It keeps the queue as it was written and clears the pull cursor, because the usernames did not change on the server and only a pull from the start brings them.
  - Version 4 (#133) is migrated by hand too (`Migration3To4.kt`) and only adds: the start of a count and the tables of the edits, the orders, the settings and the draft. `count_draft` and `count_draft_item` have no use until #134. It clears the pull cursor.
    - LANDMINE: an older build leaves out a type it does not know, but still moves its cursor past it. With the old cursor, an updated phone would never get the edits, orders and settings it skipped. A version that starts to read a new type has to clear the cursor.
  - An outbox entry holds one changed entity as JSON, a count or an order with its items, copied when the change is made. Entries are sent in the order of a local id that is never reused, not by the clock of the phone.
  - Ids are stored as 16-byte BLOBs (Room's default for `UUID`), which a hand-written migration or raw query must follow.
  - Times are kept in milliseconds, in the rows and in the outbox JSON alike.
  - The sender of a count is recorded on the server only.
  - The database is left out of Android backups and device transfers, because it holds staff names, supplier phone numbers and notes. A new phone gets the data from the server; counts not sent yet are lost with the old one (decided in #45, 2026-12-24).
  - LANDMINE: only the items have a foreign key, to their own count, order or draft. Synced rows of different types have none between them. A pull page can bring a product before its supplier, because an edited supplier moves behind its products in the change sequence, and a foreign key would reject that page.
- **Terms:** "conjunto" in the pt-BR UI is "package" in code (`unitsPerPackage`). In the product editor, the type is "Tipo" and its units are "Unidades por conjunto" (#120).

## Roadmap
1. Inventory MVP with manual counts: see the MVP section and the [MVP milestone](https://github.com/JareddGabriell/beverage-inventory/milestone/1).
2. Automatic stock deduction from the sales recorded at the POS.
3. Waiter app.
4. Further POS integrations, if the vendor provides an official interface.
