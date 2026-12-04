#!/usr/bin/env bash
# Re-creates the seed data in emulator-data/ (only needed when the seed changes).
# Run while the emulators are running WITHOUT --import:  firebase emulators:start
# Test users exist only in the local emulator – these are not real accounts.
set -euo pipefail
PROJECT=caughtu-se7team
AUTH="http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=emulator"
DB="http://127.0.0.1:8080/v1/projects/$PROJECT/databases/(default)/documents"

user() { # email password
  curl -sf -X POST "$AUTH" -H "Content-Type: application/json" \
    -d "{\"email\":\"$1\",\"password\":\"$2\",\"returnSecureToken\":true}" >/dev/null
  echo "user $1"
}

seed_type() { # id name intervalDays order  ("Bearer owner" = emulator admin, bypasses the rules)
  curl -sf -X PATCH "$DB/snapshotTypes/$1" -H "Authorization: Bearer owner" -H "Content-Type: application/json" \
    -d "{\"fields\":{\"name\":{\"stringValue\":\"$2\"},\"intervalDays\":{\"integerValue\":\"$3\"},\"order\":{\"integerValue\":\"$4\"}}}" >/dev/null
  echo "snapshotTypes/$1"
}

user alice@caughtu.test test1234
user bob@caughtu.test   test1234
seed_type weekly         "Weekly check"   7  1
seed_type monthly        "Monthly check"  30 2
seed_type before-cleanup "Before cleanup" 0  3
seed_type after-cleanup  "After cleanup"  0  4

firebase emulators:export ./emulator-data --force
