#!/usr/bin/env bash
# Backups of dore's database and posted files, for Google Cloud Shell (console.cloud.google.com, ">_" button).
#   bash backups.sh          only looks, changes nothing
#   bash backups.sh on       turns backups on (needs the owner's yes: it adds a small cost to the Google bill)
#
# What "on" does:
#   - a copy of the whole database (accounts, posts, comments, counts) every day, each kept 30 days
#   - a lock, so the live database can't be deleted by one wrong command
#   - a deleted or replaced posted file can be brought back for 30 days
# Files in My Space are only on people's phones, so they are not in any backup.
# The privacy policy says deleted things can stay in backups for 30 days. Change both together.
#
# To bring data back: a backup always opens as a NEW database beside the live one, so nothing is overwritten.
#   gcloud firestore backups list --format="table(name, snapshotTime, state)"
#   gcloud firestore databases restore --source-backup=NAME_FROM_THE_LIST --destination-database=restored
# Then copy back what was lost. Before people use a restored database: delete again every account that was deleted
# after the backup was made (admin_audit has their ids), and run setup-gcp.sh again for the TTL settings, which backups leave out.
set -euo pipefail
PROJECT="${PROJECT:-dore-2b071}"
DB="${DB:-(default)}"
BUCKET="${BUCKET:-${PROJECT}.firebasestorage.app}"
KEEP=30d

look() {
  echo "== Database"
  gcloud firestore databases describe --project "$PROJECT" --database "$DB" \
    --format="yaml(locationId,deleteProtectionState,pointInTimeRecoveryEnablement)"
  echo "== Backup schedules (nothing below means there are none)"
  gcloud firestore backups schedules list --project "$PROJECT" --database "$DB" --format="table(name.basename(), retention)"
  echo "== Copies made so far"
  gcloud firestore backups list --project "$PROJECT" --format="table(name.basename(), snapshotTime, state)"
  echo "== Posted files: size, and how long a deleted one can be brought back (604800 seconds = 7 days)"
  gcloud storage du --summarize --readable-sizes "gs://$BUCKET"
  gcloud storage buckets describe "gs://$BUCKET" --format="yaml(location,soft_delete_policy)"
}

case "${1:-look}" in
  look) look ;;
  on)
    if [ -z "$(gcloud firestore backups schedules list --project "$PROJECT" --database "$DB" --format='value(name)')" ]; then
      gcloud firestore backups schedules create --project "$PROJECT" --database "$DB" --recurrence=daily --retention="$KEEP"
    else
      echo "A backup schedule is already there; left as it is."
    fi
    gcloud firestore databases update --project "$PROJECT" --database "$DB" --delete-protection
    gcloud storage buckets update "gs://$BUCKET" --soft-delete-duration="$KEEP"
    look ;;
  *) echo "Use: bash backups.sh [on]" >&2; exit 2 ;;
esac
