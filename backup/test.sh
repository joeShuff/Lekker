#!/usr/bin/env bash
# Tests backup.sh in Docker against a Postgres with Lekker's migrations: a good backup, the ways one
# can be bad, and clearing out old ones. Needs only Docker. Usage: backup/test.sh
set -euo pipefail
cd "$(dirname "$0")/.."

id=lekker-backup-test-$$
trap 'docker rm -f "$id-db" > /dev/null 2>&1; docker volume rm "$id-data" "$id-backups" > /dev/null 2>&1; docker network rm "$id" > /dev/null 2>&1' EXIT
docker network create "$id" > /dev/null
docker run -d --name "$id-db" --network "$id" -e POSTGRES_USER=lekker -e POSTGRES_PASSWORD=secret postgres:17-alpine > /dev/null

# Runs a command where backup.sh runs.
box() {
  docker run --rm -i --network "$id" -e PGHOST="$id-db" -e PGUSER=lekker -e PGDATABASE=lekker -e PGPASSWORD=secret -e BACKUP_KEEP=3 \
    -v "$PWD/backup/backup.sh:/backup.sh:ro" -v "$id-data:/data" -v "$id-backups:/backups" --entrypoint sh postgres:17-alpine -c "$1"
}
sql() { docker exec -i "$id-db" psql -h 127.0.0.1 -U lekker -d lekker -v ON_ERROR_STOP=1 -q "$@"; }
check() { if eval "$2"; then echo "ok: $1"; else echo "FAILED: $1"; echo "${out:-}"; exit 1; fi; }
fails_with() { ! out=$(box "$1" 2>&1) && grep -q "$2" <<< "$out"; }

until docker exec "$id-db" pg_isready -q -h 127.0.0.1 -U lekker; do sleep 0.5; done
for migration in $(ls backend/src/main/resources/db/migration/V*.sql | sort -V); do sql < "$migration"; done
sql <<< "INSERT INTO households (id, name) VALUES (1, 'Home');
         INSERT INTO photos (household_id, file_name, content_type) VALUES (1, 'a.jpg', 'image/jpeg');"
box 'mkdir -p /data/photos/1 && echo photo > /data/photos/1/a.jpg'

check "no backup yet is unhealthy" '! box "/backup.sh healthy"'
check "a good backup passes its restore test" 'box "/backup.sh now" | grep "Restore test passed: 0 users, 0 recipes, 1 photos"'
check "then it is healthy" 'box "/backup.sh healthy"'
check "it holds the dump and the photo" 'box "cd /backups/20*/ && test -s lekker.dump && tar -xOf photos.tar photos/1/a.jpg" | grep -x photo'

# Stand-ins for pg_dump and tar that lose something without saying so.
cut_dump='mkdir -p /usr/local/sbin; cat > /usr/local/sbin/pg_dump << "END"
#!/bin/sh
/usr/local/bin/pg_dump "$@" && truncate -s $(($(stat -c %s /backups/partial/lekker.dump) * 6 / 10)) /backups/partial/lekker.dump
END'
skip_photo='mkdir -p /usr/local/sbin; cat > /usr/local/sbin/tar << "END"
#!/bin/sh
case $1 in -cf) exec /bin/tar "$@" --exclude a.jpg ;; esac
exec /bin/tar "$@"
END'
check "a dump cut short fails" 'fails_with "$cut_dump
  chmod +x /usr/local/sbin/pg_dump; /backup.sh now" "the database doesn.t restore"'
check "a photo left out fails" 'fails_with "$skip_photo
  chmod +x /usr/local/sbin/tar; /backup.sh now" "a.jpg isn.t in photos.tar"'
check "a missing photos folder fails" 'fails_with "DATA=/nowhere /backup.sh now" "photos doesn.t exist"'
check "an unreachable database fails" 'fails_with "PGPASSWORD=wrong /backup.sh now" "pg_dump didn.t finish"'
check "a failure leaves the good backup alone" '[ "$(box "ls -d /backups/20* | wc -l")" = 1 ]'

box 'rm /data/photos/1/a.jpg'
check "a photo Lekker has lost only warns" 'box "/backup.sh now" | grep "own copy of photos/1/a.jpg is missing"'

box 'rm -rf /backups/* && mkdir /backups/2020-01-01_0300 /backups/2020-01-02_0300 /backups/2020-01-03_0300 /backups/keep-me'
box '/backup.sh now' > /dev/null
check "only the newest are kept, and nothing else is touched" '[ "$(box "ls /backups" | sed "s/^202[1-9].*/new/" | xargs)" = "2020-01-02_0300 2020-01-03_0300 new keep-me" ]'
box 'rm -rf /backups/202[1-9]* && touch -d "2020-01-03 03:00" /backups/2020*'
check "an old backup is unhealthy" '! box "/backup.sh healthy"'
check "nightly makes the first backup straight away" 'box "rm -rf /backups/*; timeout 20 /backup.sh; ls /backups" | grep -x "20..-..-.._...."'
echo "All passed"
