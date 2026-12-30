# Deployment

How to run the server at the restaurant with Docker Compose, and how its daily backups work (#70). The stack is `infra/docker-compose.yml`: the services `db`, `server` and `backup`, the last two in the `prod` profile, so `docker compose up -d db` in development starts only the database.

HTTPS is not set up yet. The server answers plain HTTP on port 8080 of the local network, which only debug builds of the app accept; release builds use HTTPS only (`security.md`). How the phones reach the server over HTTPS is decided before #71 (`docs/decisions-and-roadmap.md`).

## What the machine needs

- Docker Engine with the Compose plugin, on Linux. Docker Desktop also runs the stack, with one difference for the backups (see [The backup disk](#the-backup-disk)).
- A clone of this repository. The server image is built on the machine from `server/Dockerfile`, so no JDK is needed. The first build downloads Gradle and the dependencies, and needs an internet connection.
- A second medium for the backups: an external disk or a mounted network share, never the disk that holds the Docker volumes.

## First start

1. Copy `infra/.env.example` to `infra/.env`. The file is never committed; keep it readable by the operator only (`chmod 600 infra/.env`).
2. Set `POSTGRES_PASSWORD` to a long random value.
3. Generate the key pair of the access tokens and put each key in `infra/.env` on one line, as the base64 between the PEM lines:

   ```bash
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
   openssl pkey -in jwt-private.pem -pubout -out jwt-public.pem
   grep -v -- ----- jwt-private.pem | tr -d '\n'   # JWT_PRIVATE_KEY
   grep -v -- ----- jwt-public.pem | tr -d '\n'    # JWT_PUBLIC_KEY
   ```

   Then delete both files, or keep them only where `infra/.env` is kept. A new pair signs out every device at its next request.
4. Fill in `SMTP_HOST`, `SMTP_USERNAME`, `SMTP_PASSWORD` and `SMTP_FROM`. The SMTP server must offer STARTTLS on `SMTP_PORT` (587) and ask for the login.
5. Prepare the backup disk and set `BACKUP_DIR` (next section).
6. Start the stack from `infra/`:

   ```bash
   docker compose --profile prod up -d --build
   docker compose --profile prod ps
   ```

   `server` shows `healthy` once `/q/health` reports the database. It turns `unhealthy` while the database is unreachable, and healthy again when it is back.
7. While no manager exists, the server logs the install code of the manager sign-up once at startup (`security.md`):

   ```bash
   docker compose --profile prod logs server | grep "Manager sign-up is open"
   ```

   Set `MANAGER_INSTALL_CODE` in `infra/.env` before the first start to choose the code instead.

Every value of the server is described in `server/README.md`. An empty or missing one stops the server at startup.

## Updating

```bash
git pull
cd infra && docker compose --profile prod up -d --build
```

Flyway applies the new migrations when the server starts. The database volume `db-data` stays.

LANDMINE: update the server before the app on the phones. An older server answers `MALFORMED_ITEM` to a type of change that it does not know (the edits, orders and settings of #133, for example). The app then keeps the change as rejected and does not send it again, also after the server is updated.

## Backups

The `backup` service runs `infra/backup/schedule.sh`. Every 15 minutes it calls `backup.sh --if-due`, which writes a dump when the newest one is 24 hours old or more. The first check after the machine starts catches up, so a machine that is off at night still gets its daily dump.

- Each dump is `BACKUP_DIR/inventory-<local time>.dump`, in the custom format of `pg_dump`. It is written under a hidden name and renamed only once complete and read back by `pg_restore --list`.
- Retention keeps the newest `BACKUP_KEEP` dumps (14 by default), and deletes older ones only after a new dump succeeded. A failure that lasts for weeks never deletes the last good dump.
- A failed run is logged and tried again at the next check. Read the log with `docker compose --profile prod logs backup`; every line starts with `backup:` and names files only.
- The dumps hold the restaurant's data: staff names, supplier phone numbers and notes. Keep the disk where only the manager reaches it, and never copy a dump into the repository (`security.md`).

The copy off-site is not part of the stack: take the disk, or a copy of `BACKUP_DIR`, out of the restaurant on a schedule the manager keeps.

### The backup disk

Mount the disk, create a directory for the dumps on it, and put the marker file in that directory:

```bash
mkdir -p /mnt/backup/beverage-inventory
touch /mnt/backup/beverage-inventory/.beverage-inventory-backups
```

Then set `BACKUP_DIR=/mnt/backup/beverage-inventory` in `infra/.env`. Mount the disk at boot (`/etc/fstab`), so it is there before Docker starts the stack.

LANDMINE: the marker is what tells the backup disk from the empty mount point it leaves when it is not mounted. Without it, `backup.sh` writes nothing and logs `no .beverage-inventory-backups in /backups: is the backup disk mounted?`. When `BACKUP_DIR` does not exist at all, Docker Engine does not start the `backup` service (`create_host_path: false`); Docker Desktop creates the directory instead, and then only the marker stops the backup.

## Restore

Restore a dump with the server stopped. The restore needs the database free of sessions, and refuses while any is open:

```bash
cd infra
docker compose --profile prod stop server
docker compose --profile prod run --rm --entrypoint bash backup \
    /opt/backup/restore.sh /backups/inventory-<time>.dump
docker compose --profile prod start server
```

`/backups` is `BACKUP_DIR` as the service sees it. `restore.sh` restores the dump into a new database first. Only when every object restored does it put that database in place of `POSTGRES_DB`, and it keeps the replaced one as `<POSTGRES_DB>_before_restore_<time>`. A failure at any step leaves the current database as it was.

Once the restored data is checked in the app, drop the kept database:

```bash
docker compose exec db psql -U inventory -d postgres -c 'DROP DATABASE "inventory_before_restore_<time>"'
```

Changes made after the dump are lost on the server. Changes still queued on a phone are pushed again as usual.

LANDMINE: after a restore, the phones' pull cursors no longer match the server, and the server does not notice. A cursor is a position in the change order (`change_xid`, `change_seq`, see `domain.PullCursor`), and the server only checks its format. The restored rows keep the positions they had in the dump, behind every phone's cursor, so a phone never learns that a change it pulled was undone. Restored into a new PostgreSQL (a lost disk, another machine), the transaction ids start over below the cursors, and the phones get no change at all until the new ids pass them. Until the server detects this, clear the app's data on every phone after a restore, once its queue is sent, so that it signs in again and pulls everything from the start.

## Tests

`infra/run-tests.sh` runs the tests of this setup: the check of `infra/.env.example`, the health of the `server` service, the `backup` service, and the backup and restore scripts on a throwaway database. They need Docker and openssl, start containers under their own Compose project names with no published port, and remove them at the end. CI runs them in the `compose-validate` job (`docs/ci.md`).
