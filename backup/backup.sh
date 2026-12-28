#!/bin/sh
# Backs up Lekker every night and checks that each backup can be restored. Runs in the `backup`
# container of docker-compose.yml.
#
#   backup.sh          back up every night at BACKUP_HOUR, forever
#   backup.sh now      back up once, now
#   backup.sh healthy  succeed if the newest good backup is less than 26 hours old
#
# A backup is a folder named after the time it was made, holding lekker.dump (the database) and
# photos.tar. It only gets that name once it has been restored into a throwaway Postgres inside this
# container and every photo the database mentions is in photos.tar. The live database is only read.
set -eu
umask 077 # backups hold everyone's data

BACKUPS=${BACKUPS:-/backups}
DATA=${DATA:-/data}
HOUR=${BACKUP_HOUR:-3}
KEEP=${BACKUP_KEEP:-14}
SCRATCH=/tmp/restore-test

log() { echo "$(date '+%Y-%m-%d %H:%M:%S') $*"; }
fail() { log "BACKUP FAILED: $*"; exit 1; }

# Finished backups, oldest first.
finished() { find "$BACKUPS" -mindepth 1 -maxdepth 1 -type d -name '20??-??-??_????' | sort; }

stop_scratch() {
  [ ! -f "$SCRATCH/data/postmaster.pid" ] || gosu postgres pg_ctl -D "$SCRATCH/data" -m immediate stop > /dev/null || true
  rm -rf "$SCRATCH"
}

# Asks the throwaway database, which only listens on a socket in its own folder.
scratch_sql() { psql -h "$SCRATCH" -U "$PGUSER" -d restored -v ON_ERROR_STOP=1 -Atc "$1"; }

restore_test() {
  stop_scratch
  install -d -o postgres -m 700 "$SCRATCH"
  # Its output is only shown if it fails: on Alpine it always warns about locales.
  out=$(gosu postgres initdb -D "$SCRATCH/data" -U "$PGUSER" --auth=trust --no-locale -E UTF8 2>&1) ||
    fail "couldn't make a throwaway database: $out"
  gosu postgres pg_ctl -D "$SCRATCH/data" -w -l "$SCRATCH/log" \
    -o "-c listen_addresses='' -c unix_socket_directories=$SCRATCH -c fsync=off" start > /dev/null ||
    fail "couldn't start the throwaway database"
  createdb -h "$SCRATCH" -U "$PGUSER" restored || fail "couldn't make a throwaway database"
  pg_restore -h "$SCRATCH" -U "$PGUSER" -d restored --exit-on-error "$1/lekker.dump" || fail "the database doesn't restore"

  scratch_sql "SELECT 'photos/' || household_id || '/' || file_name FROM photos" > "$SCRATCH/wanted" || fail "the restored database can't be read"
  tar -tf "$1/photos.tar" > "$SCRATCH/packed" || fail "photos.tar can't be read"
  grep -vxFf "$SCRATCH/packed" "$SCRATCH/wanted" > "$SCRATCH/missing" || true
  while read -r photo; do
    # One that Lekker itself has lost can't be backed up, and mustn't stop the rest being.
    [ ! -e "$DATA/$photo" ] || fail "$photo isn't in photos.tar"
    log "Warning: Lekker's own copy of $photo is missing"
  done < "$SCRATCH/missing"

  counts=$(scratch_sql "SELECT (SELECT count(*) FROM users) || ' users, ' || (SELECT count(*) FROM recipes) || ' recipes'") ||
    fail "the restored database can't be read"
  log "Restore test passed: $counts, $(wc -l < "$SCRATCH/wanted") photos"
}

backup() {
  trap stop_scratch EXIT
  # Without this check, an unplugged disk or a mistyped path would look like Lekker having no photos.
  [ -d "$DATA/photos" ] || fail "$DATA/photos doesn't exist"
  name=$(date '+%Y-%m-%d_%H%M')
  partial="$BACKUPS/partial"
  rm -rf "$partial"
  mkdir -p "$partial"
  # The database goes first: a photo is saved before its row, so every row in the dump has its file.
  pg_dump -Fc -f "$partial/lekker.dump" || fail "pg_dump didn't finish"
  tar -cf "$partial/photos.tar" -C "$DATA" photos || fail "the photos couldn't be packed"
  restore_test "$partial"
  rm -rf "${BACKUPS:?}/$name"
  mv "$partial" "$BACKUPS/$name"
  sync
  log "Saved $BACKUPS/$name ($(du -sh "$BACKUPS/$name" | cut -f1))"
  # Only after a good backup, so failing nights never use up the good ones.
  finished | head -n "-$KEEP" | while read -r old; do rm -rf "$old"; done
}

healthy() { [ -n "$(find "$BACKUPS" -mindepth 1 -maxdepth 1 -type d -name '20??-??-??_????' -mmin -1560)" ]; }

case "${1:-nightly}" in
  now) backup ;;
  healthy) healthy ;;
  nightly)
    trap 'exit 0' TERM INT
    log "Backing up every night at $HOUR:00 to $BACKUPS, keeping $KEEP"
    while true; do
      today=$(finished | grep -c "/$(date +%F)_" || true)
      # A first backup doesn't wait for the night. One missed while the server was off is made when it's back.
      if [ -z "$(finished)" ] || { [ "$today" = 0 ] && [ "$(date +%H)" -ge "$HOUR" ]; }; then
        "$0" now || { log "Trying again in an hour"; sleep 3600 & wait $!; }
      fi
      sleep 300 & wait $!
    done
    ;;
  *) echo "Usage: $0 [now|healthy]" >&2; exit 2 ;;
esac
