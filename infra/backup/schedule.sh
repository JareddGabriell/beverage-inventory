#!/usr/bin/env bash
# The entrypoint of the backup service (#70): checks every 15 minutes whether
# a daily dump is due and writes it (backup.sh --if-due).
#
# A dump is due 24 hours after the newest one, not at a fixed hour: the
# machine at the restaurant may be off at night, and the first check after it
# starts catches up. A failed run is logged by backup.sh and tried again at
# the next check; the service keeps running.
set -uo pipefail

while true; do
    bash /opt/backup/backup.sh --if-due
    sleep 900
done
