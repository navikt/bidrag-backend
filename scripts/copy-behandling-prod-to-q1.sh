#!/usr/bin/env bash
set -euo pipefail

# Copy one or more behandlinger (--behandling-id), all behandlinger for a sak (--sak),
# or the entire database (--all) from any bidrag-behandling source database to a
# non-prod target database (Cloud SQL q1/q2 or local Docker Postgres).
#
# Safety guarantees:
# - Source connection runs with PGOPTIONS="-c default_transaction_read_only=on" and
#   BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY ... ROLLBACK;
#   PostgreSQL rejects any write on source, and nothing is ever committed on source.
# - Because bidrag-behandling uses current_database() = 'bidrag-behandling' in prod,
#   q1, and q2, this script enforces extra prod-safety checks:
#     1. Verifies source and target have distinct host:port/db and system_identifier.
#     2. Displays target host:port, current_database(), current_user, and current
#        COUNT(*) FROM behandling before confirmation.
#     3. Blocks writes if target has > 50,000 behandlinger unless --allow-large-target
#        is explicitly passed.
#     4. Warns if active kubectl context contains 'prod'.
# - Behandlinger with behandler_enhet or vedtak_fattet_av_enhet in (2103, 4883) are
#   excluded with a warning.
# - Personal names (person.navn, husstandsmedlem.navn, behandling.opprettet_av_navn,
#   and name keys inside JSONB) are deterministically masked to synthetic
#   "Firstname Lastname".
# - Notat.innhold and free-text kommentar/begrunnelse/beskrivelse fields (including
#   inside JSONB columns) are masked to 'maskert' when non-empty.
# - Existing rows in target are skipped (ON CONFLICT DO NOTHING) unless --delete is
#   passed (for --behandling-id or --sak only).
# - Temporary export files are automatically deleted on exit.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_db-copy-common.sh
source "${SCRIPT_DIR}/_db-copy-common.sh"

LARGE_TARGET_THRESHOLD=50000
TRUNCATE_HINT="TRUNCATE TABLE bostatusperiode, inntektspost, utgiftspost, barnetilsyn, faktisk_tilsynsutgift, tilleggsstønad, forpleining, samværsperiode, privat_avtale_periode, husstandsmedlem, sivilstand, grunnlag, inntekt, utgift, underholdskostnad, samvær, privat_avtale, notat, rolle, behandling, person RESTART IDENTITY CASCADE;"

usage() {
    cat <<'EOF'
Usage:
  copy-behandling-prod-to-q1.sh (--behandling-id <id[,id...]> | --sak <saksnummer> | --all) [options]
  copy-behandling-prod-to-q1.sh --print-proxy

Required (one of):
  --behandling-id <id[,id...]>   Copy one or more behandling IDs (comma-separated)
  --sak <saksnummer>             Copy all behandlinger for a saksnummer
  --all                          Copy all eligible behandlinger (excluding enhet 2103/4883)

Connections (full URLs, decomposed flags, env vars, or interactive prompts):
  --source-url <url>             Source (read-only) PostgreSQL URL (env: BEHANDLING_SOURCE_DB_URL)
  --target-url <url>             Target (non-prod) PostgreSQL URL (env: BEHANDLING_TARGET_DB_URL)
  --source-host <host>           Source host (default: localhost)
  --source-port <port>           Source port (default: 5542)
  --source-db <name>             Source database name (default: bidrag-behandling)
  --source-user <user>           Source DB user/email (falls back to --user)
  --target-host <host>           Target host (default: localhost)
  --target-port <port>           Target port (default: 5454)
  --target-db <name>             Target database name (default: bidrag-behandling-debug)
  --target-user <user>           Target DB user/email (falls back to --user; e.g. cloudsqliamuser for local)
  --target-password <pass>       Optional password for local target Postgres (or set PGPASSWORD)
  --user <email>                 Default user/email for both source and target when per-side user is omitted
  --print-proxy                  Print nais postgres proxy commands and exit

Options:
  --delete                       Delete matching behandling(er) in target before importing
                                 (only allowed with --behandling-id or --sak, never --all)
  --reset-for-local              Apply local-debug reset after import (clears grunnlagsinnhenting_feilet,
                                 pushes grunnlag_sist_innhentet +30 days, resets vedtaksid/vedtakstidspunkt/
                                 deleted/vedtak_detaljer.fattetVedtak)
  --allow-large-target           Allow writing to a target with >50,000 behandlinger
  --batch-size <n>               Number of behandlinger per export batch (default: 5000)
  --dry-run                      Run full import in target inside a transaction and ROLLBACK
  --yes                          Skip interactive target-database confirmation prompt
  --allow-target-db <name>       Override allowed target DB regex (never allows *prod*)
  -h, --help                     Show this help

Notes:
  - Conflicting rows in target are skipped (ON CONFLICT DO NOTHING) unless --delete is used.
  - To copy into a clean target database, truncate target first:
      TRUNCATE TABLE bostatusperiode, inntektspost, utgiftspost, barnetilsyn, faktisk_tilsynsutgift, tilleggsstønad, forpleining, samværsperiode, privat_avtale_periode, husstandsmedlem, sivilstand, grunnlag, inntekt, utgift, underholdskostnad, samvær, privat_avtale, notat, rolle, behandling, person RESTART IDENTITY CASCADE;

Examples:
  # Cloud SQL prod -> local Docker Postgres (replaces rebuildprod.sh):
  PGPASSWORD=admin ./scripts/copy-behandling-prod-to-q1.sh --behandling-id 12345 --delete --reset-for-local \
    --source-url "postgresql://localhost:5542/bidrag-behandling?user=fornavn.etternavn@nav.no" \
    --target-url "postgresql://localhost:5454/bidrag-behandling-debug?user=cloudsqliamuser"

  # Cloud SQL q2 -> local Docker Postgres (replaces rebuildq2.sh):
  PGPASSWORD=admin ./scripts/copy-behandling-prod-to-q1.sh --behandling-id 12345 --delete --reset-for-local \
    --source-port 5544 --source-db bidrag-behandling --source-user fornavn.etternavn@nav.no \
    --target-port 5454 --target-db bidrag-behandling-q2 --target-user cloudsqliamuser
EOF
    echo ""
    print_behandling_nais_proxy_commands 5542 5543 5544
}

SOURCE_URL="${BEHANDLING_SOURCE_DB_URL:-}"
TARGET_URL="${BEHANDLING_TARGET_DB_URL:-}"
SOURCE_HOST="localhost"
SOURCE_PORT=""
SOURCE_DB=""
SOURCE_USER=""
TARGET_HOST="localhost"
TARGET_PORT=""
TARGET_DB=""
TARGET_USER=""
TARGET_PASSWORD=""
COMMON_USER=""
BEHANDLING_IDS=""
SAK=""
COPY_ALL=false
DELETE_EXISTING=false
RESET_FOR_LOCAL=false
ALLOW_LARGE_TARGET=false
BATCH_SIZE=5000
DRY_RUN=false
AUTO_YES=false
ALLOWED_TARGET_DBS="bidrag-behandling-q1|bidrag-behandling-q2|bidrag-behandling-debug|bidrag-behandling-local|bidrag-behandling|postgres"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --behandling-id) BEHANDLING_IDS="${2:-}"; shift 2 ;;
        --behandling-id=*) BEHANDLING_IDS="${1#*=}"; shift ;;
        --sak) SAK="${2:-}"; shift 2 ;;
        --sak=*) SAK="${1#*=}"; shift ;;
        --all) COPY_ALL=true; shift ;;
        --source-url) SOURCE_URL="${2:-}"; shift 2 ;;
        --source-url=*) SOURCE_URL="${1#*=}"; shift ;;
        --target-url) TARGET_URL="${2:-}"; shift 2 ;;
        --target-url=*) TARGET_URL="${1#*=}"; shift ;;
        --source-host) SOURCE_HOST="${2:-}"; shift 2 ;;
        --source-host=*) SOURCE_HOST="${1#*=}"; shift ;;
        --source-port) SOURCE_PORT="${2:-}"; shift 2 ;;
        --source-port=*) SOURCE_PORT="${1#*=}"; shift ;;
        --source-db) SOURCE_DB="${2:-}"; shift 2 ;;
        --source-db=*) SOURCE_DB="${1#*=}"; shift ;;
        --source-user) SOURCE_USER="${2:-}"; shift 2 ;;
        --source-user=*) SOURCE_USER="${1#*=}"; shift ;;
        --target-host) TARGET_HOST="${2:-}"; shift 2 ;;
        --target-host=*) TARGET_HOST="${1#*=}"; shift ;;
        --target-port) TARGET_PORT="${2:-}"; shift 2 ;;
        --target-port=*) TARGET_PORT="${1#*=}"; shift ;;
        --target-db) TARGET_DB="${2:-}"; shift 2 ;;
        --target-db=*) TARGET_DB="${1#*=}"; shift ;;
        --target-user) TARGET_USER="${2:-}"; shift 2 ;;
        --target-user=*) TARGET_USER="${1#*=}"; shift ;;
        --target-password) TARGET_PASSWORD="${2:-}"; shift 2 ;;
        --target-password=*) TARGET_PASSWORD="${1#*=}"; shift ;;
        --user) COMMON_USER="${2:-}"; shift 2 ;;
        --user=*) COMMON_USER="${1#*=}"; shift ;;
        --print-proxy) print_behandling_nais_proxy_commands 5542 5543 5544; exit 0 ;;
        --delete) DELETE_EXISTING=true; shift ;;
        --reset-for-local) RESET_FOR_LOCAL=true; shift ;;
        --allow-large-target) ALLOW_LARGE_TARGET=true; shift ;;
        --batch-size) BATCH_SIZE="${2:-}"; shift 2 ;;
        --batch-size=*) BATCH_SIZE="${1#*=}"; shift ;;
        --dry-run) DRY_RUN=true; shift ;;
        --yes) AUTO_YES=true; shift ;;
        --allow-target-db) ALLOWED_TARGET_DBS="${2:-}"; shift 2 ;;
        --allow-target-db=*) ALLOWED_TARGET_DBS="${1#*=}"; shift ;;
        -h|--help) usage; exit 0 ;;
        *) echo "ERROR: Unknown argument: $1" >&2; usage; exit 1 ;;
    esac
done

if ! command -v psql >/dev/null 2>&1; then
    echo "ERROR: psql is required but not found in PATH." >&2
    exit 1
fi

if [[ ! "$BATCH_SIZE" =~ ^[1-9][0-9]*$ ]]; then
    echo "ERROR: --batch-size must be a positive integer. Got: $BATCH_SIZE" >&2
    exit 1
fi

MODE_COUNT=0
[[ -n "$BEHANDLING_IDS" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ -n "$SAK" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ "$COPY_ALL" == "true" ]] && MODE_COUNT=$((MODE_COUNT + 1))

if [[ "$MODE_COUNT" -eq 0 && -t 0 ]]; then
    GUIDED_USED=true
    echo "Interactive setup for bidrag-behandling copy:" >&2
    echo "  1) Copy by behandling ID (--behandling-id)" >&2
    echo "  2) Copy by saksnummer (--sak)" >&2
    echo "  3) Copy all eligible behandlinger (--all)" >&2
    read -r -p "Choice [1]: " MODE_CHOICE
    MODE_CHOICE="${MODE_CHOICE:-1}"
    case "$MODE_CHOICE" in
        1)
            read -r -p "Behandling ID (or comma-separated IDs): " BEHANDLING_IDS
            MODE_COUNT=1
            ;;
        2)
            read -r -p "Saksnummer: " SAK
            MODE_COUNT=1
            ;;
        3)
            COPY_ALL=true
            MODE_COUNT=1
            ;;
        *)
            echo "ERROR: Invalid choice '${MODE_CHOICE}'." >&2
            exit 1
            ;;
    esac

    if [[ "$COPY_ALL" == "false" && "$DELETE_EXISTING" == "false" ]]; then
        read -r -p "Delete existing target rows for these behandlinger first (--delete)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DELETE_EXISTING=true
    fi
    if [[ "$RESET_FOR_LOCAL" == "false" ]]; then
        read -r -p "Reset grunnlag/vedtak state for local debugging (--reset-for-local)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && RESET_FOR_LOCAL=true
    fi
    if [[ "$DRY_RUN" == "false" ]]; then
        read -r -p "Dry run (rollback without committing)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DRY_RUN=true
    fi
fi

if [[ "$MODE_COUNT" -ne 1 ]]; then
    echo "ERROR: Specify exactly one of --behandling-id, --sak, or --all." >&2
    usage
    exit 1
fi

if [[ -n "$BEHANDLING_IDS" && ! "$BEHANDLING_IDS" =~ ^[0-9]+(,[0-9]+)*$ ]]; then
    echo "ERROR: --behandling-id must be a positive integer or comma-separated list of integers." >&2
    exit 1
fi

if [[ -n "$SAK" && ! "$SAK" =~ ^[A-Za-z0-9_-]+$ ]]; then
    echo "ERROR: --sak contains invalid characters." >&2
    exit 1
fi

if [[ "$DELETE_EXISTING" == "true" && "$COPY_ALL" == "true" ]]; then
    echo "ERROR: --delete cannot be combined with --all. Use TRUNCATE explicitly if you want to clear target." >&2
    exit 1
fi

resolve_source_and_target_urls "bidrag-behandling" "5542" "bidrag-behandling" "5543" "bidrag-behandling" "5544" "bidrag-behandling" "5454" "bidrag-behandling"

if [[ "$GUIDED_USED" == "true" ]]; then
    REUSABLE_ARGS=()
    if [[ -n "$BEHANDLING_IDS" ]]; then
        REUSABLE_ARGS+=(--behandling-id "$BEHANDLING_IDS")
    elif [[ -n "$SAK" ]]; then
        REUSABLE_ARGS+=(--sak "$SAK")
    else
        REUSABLE_ARGS+=(--all)
    fi
    [[ -n "$SOURCE_URL" ]] && REUSABLE_ARGS+=(--source-url "$(sanitize_db_url "$SOURCE_URL")")
    [[ -n "$TARGET_URL" ]] && REUSABLE_ARGS+=(--target-url "$(sanitize_db_url "$TARGET_URL")")
    [[ "$DELETE_EXISTING" == "true" ]] && REUSABLE_ARGS+=(--delete)
    [[ "$RESET_FOR_LOCAL" == "true" ]] && REUSABLE_ARGS+=(--reset-for-local)
    [[ "$DRY_RUN" == "true" ]] && REUSABLE_ARGS+=(--dry-run)
    [[ "$AUTO_YES" == "true" ]] && REUSABLE_ARGS+=(--yes)
    finish_guided_setup "$0" "${REUSABLE_ARGS[@]}"
fi

if [[ -z "$SOURCE_URL" || -z "$TARGET_URL" ]]; then
    echo "ERROR: Both source and target database connections must be provided (--source-url/--target-url, port/db/user flags, or BEHANDLING_SOURCE_DB_URL/BEHANDLING_TARGET_DB_URL)." >&2
    echo "" >&2
    print_behandling_nais_proxy_commands 5542 5543 5544 >&2
    exit 1
fi

if [[ "$SOURCE_URL" == "$TARGET_URL" ]]; then
    echo "ERROR: Source and target database URLs are identical. Aborting." >&2
    exit 1
fi

if [[ "$(to_lower "$ALLOWED_TARGET_DBS")" == *prod* ]]; then
    echo "ERROR: Refusing to allow a target database name containing 'prod': $ALLOWED_TARGET_DBS" >&2
    exit 1
fi

if [[ "$(to_lower "$TARGET_URL")" == *prod* ]]; then
    echo "ERROR: Target connection string contains 'prod'. Aborting for safety." >&2
    exit 1
fi

TMPDIR="$(mktemp -d)"
chmod 700 "$TMPDIR"
trap 'rm -rf "$TMPDIR"' EXIT

psql_source() {
    psql_readonly_exec "$SOURCE_URL" "$@"
}

psql_target() {
    psql_target_exec "$TARGET_URL" "$@"
}

ensure_target_password "$TARGET_URL"
SOURCE_INFO="$(query_db_identity readonly "$SOURCE_URL" "bidrag-behandling")"
TARGET_INFO="$(query_db_identity target "$TARGET_URL" "bidrag-behandling")"

IFS=$'\t' read -r SOURCE_DB_NAME SOURCE_DB_USER SOURCE_DB_ADDR SOURCE_DB_PORT SOURCE_IN_RECOVERY <<< "$SOURCE_INFO"
IFS=$'\t' read -r TARGET_DB_NAME TARGET_DB_USER TARGET_DB_ADDR TARGET_DB_PORT TARGET_IN_RECOVERY <<< "$TARGET_INFO"

SOURCE_SYS_ID="$(query_system_identifier readonly "$SOURCE_URL")"
TARGET_SYS_ID="$(query_system_identifier target "$TARGET_URL")"

TARGET_BEHANDLING_COUNT="$(psql_target -Atq -c "SELECT COUNT(*) FROM behandling;")"

if [[ -n "$BEHANDLING_IDS" ]]; then
    MODE_DISPLAY="behandling_id IN (${BEHANDLING_IDS})"
elif [[ -n "$SAK" ]]; then
    MODE_DISPLAY="sak=${SAK}"
else
    MODE_DISPLAY="ALL eligible behandlinger (whole database)"
fi

echo "================================================================================"
echo "Source (READ-ONLY): db=${SOURCE_DB_NAME} user=${SOURCE_DB_USER} server=${SOURCE_DB_ADDR}:${SOURCE_DB_PORT} url=$(sanitize_db_url "$SOURCE_URL")"
echo "Target (WRITE):     db=${TARGET_DB_NAME} user=${TARGET_DB_USER} server=${TARGET_DB_ADDR}:${TARGET_DB_PORT} url=$(sanitize_db_url "$TARGET_URL")"
echo "Target row count:   behandling=${TARGET_BEHANDLING_COUNT}"
echo "Mode:               ${MODE_DISPLAY}"
echo "Delete existing:    ${DELETE_EXISTING}"
echo "Reset for local:    ${RESET_FOR_LOCAL}"
echo "Dry run:            ${DRY_RUN}"
echo "================================================================================"

check_kubectl_prod_context

if [[ "$(to_lower "$TARGET_DB_NAME")" == *prod* ]]; then
    echo "ERROR: Target database '${TARGET_DB_NAME}' looks like a PROD database! Aborting." >&2
    exit 1
fi

if [[ "$TARGET_IN_RECOVERY" == "t" || "$TARGET_IN_RECOVERY" == "true" ]]; then
    echo "ERROR: Target database '${TARGET_DB_NAME}' is in recovery (read-only replica). Aborting." >&2
    exit 1
fi

if [[ ! "$TARGET_DB_NAME" =~ ^(${ALLOWED_TARGET_DBS})$ ]]; then
    echo "ERROR: Target database is '${TARGET_DB_NAME}', expected one of (${ALLOWED_TARGET_DBS}). Use --allow-target-db to override (never prod)." >&2
    exit 1
fi

SOURCE_NORM="$(normalize_db_target "$SOURCE_URL")"
TARGET_NORM="$(normalize_db_target "$TARGET_URL")"

if [[ "$SOURCE_NORM" == "$TARGET_NORM" ]]; then
    echo "ERROR: Source and target point to the same database target '${SOURCE_NORM}'. Aborting." >&2
    exit 1
fi

if [[ -n "$SOURCE_SYS_ID" && -n "$TARGET_SYS_ID" && "$SOURCE_SYS_ID" == "$TARGET_SYS_ID" && "$SOURCE_DB_NAME" == "$TARGET_DB_NAME" ]]; then
    echo "ERROR: Source and target have the same PostgreSQL system_identifier (${SOURCE_SYS_ID}) and database name (${SOURCE_DB_NAME}). Aborting." >&2
    exit 1
fi

# Extra guardrail for bidrag-behandling because prod, q1, and q2 share current_database()='bidrag-behandling'
if [[ "$TARGET_BEHANDLING_COUNT" =~ ^[0-9]+$ && "$TARGET_BEHANDLING_COUNT" -gt "$LARGE_TARGET_THRESHOLD" && "$ALLOW_LARGE_TARGET" == "false" ]]; then
    echo "ERROR: Target database '${TARGET_DB_NAME}' already has ${TARGET_BEHANDLING_COUNT} rows in behandling (>${LARGE_TARGET_THRESHOLD})." >&2
    echo "       Because bidrag-behandling uses the same DB name in prod/q1/q2, this looks like it could be PROD." >&2
    echo "       Verify your target port/proxy carefully, or pass --allow-large-target if you are certain it is non-prod." >&2
    exit 1
fi

confirm_target_write "$TARGET_DB_NAME" "$DRY_RUN" "$AUTO_YES"

# Build scope predicate
if [[ -n "$BEHANDLING_IDS" ]]; then
    SCOPE_WHERE="b.id IN (${BEHANDLING_IDS})"
elif [[ -n "$SAK" ]]; then
    SCOPE_WHERE="b.saksnummer = '${SAK}'"
else
    SCOPE_WHERE="TRUE"
fi

# Check for blocked enhetsnummer (2103 / 4883)
echo "Checking for restricted enhetsnummer (2103 / 4883)..."
BLOCKED_COUNT="$(psql_source -Atq -c "
    SELECT COUNT(*)
    FROM behandling b
    WHERE ${SCOPE_WHERE}
      AND (
          TRIM(COALESCE(b.behandler_enhet, '')) IN (${BLOCKED_ENHETER})
          OR TRIM(COALESCE(b.vedtak_fattet_av_enhet, '')) IN (${BLOCKED_ENHETER})
      );
")"

if [[ "$BLOCKED_COUNT" =~ ^[0-9]+$ && "$BLOCKED_COUNT" -gt 0 ]]; then
    echo "WARNING: Excluding ${BLOCKED_COUNT} behandling(er) with restricted enhetsnummer (2103 / 4883)." >&2
fi

# Step 1: Export from source in a single REPEATABLE READ + READ ONLY transaction (no DDL/temp tables)
echo ""
# Resolve eligible behandling IDs once for batched export
psql_source -Atq -c "
    SELECT b.id
    FROM behandling b
    WHERE ${SCOPE_WHERE}
      AND TRIM(COALESCE(b.behandler_enhet, '')) NOT IN (${BLOCKED_ENHETER})
      AND TRIM(COALESCE(b.vedtak_fattet_av_enhet, '')) NOT IN (${BLOCKED_ENHETER})
    ORDER BY b.id;
" > "$TMPDIR/eligible_behandling_ids.txt"

ALLOWED_COUNT="$(wc -l < "$TMPDIR/eligible_behandling_ids.txt" | tr -d ' ')"
if [[ "$ALLOWED_COUNT" -eq 0 ]]; then
    echo "No eligible behandlinger found matching scope (${MODE_DISPLAY}). Nothing written to ${TARGET_DB_NAME}."
    exit 0
fi

split_ids_into_batches "$TMPDIR/eligible_behandling_ids.txt" "$BATCH_SIZE" "$TMPDIR/beh_batch"
BATCH_FILES=("$TMPDIR"/beh_batch_*.ids)
TOTAL_BATCHES="${#BATCH_FILES[@]}"

echo "[1/2] Exporting ${ALLOWED_COUNT} eligible behandlinger from source '${SOURCE_DB_NAME}' (read-only, ${TOTAL_BATCHES} batch(es) of up to ${BATCH_SIZE})..."

BEHANDLING_TABLES=(
    person
    behandling
    rolle
    grunnlag
    inntekt
    inntektspost
    husstandsmedlem
    bostatusperiode
    samvaer
    samvaersperiode
    underholdskostnad
    tilleggsstonad
    barnetilsyn
    faktisk_tilsynsutgift
    forpleining
    privat_avtale
    privat_avtale_periode
    notat
    sivilstand
    utgift
    utgiftspost
)

BATCH_NUM=0
for batch_file in "${BATCH_FILES[@]}"; do
    BATCH_NUM=$((BATCH_NUM + 1))
    BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
    BATCH_FIRST="$(head -n 1 "$batch_file")"
    BATCH_LAST="$(tail -n 1 "$batch_file")"
    BATCH_IDS="$(join_ids_csv "$batch_file")"
    IS_FIRST_BATCH="false"
    HEADER_OPT="HEADER false"
    if [[ "$BATCH_NUM" -eq 1 ]]; then
        IS_FIRST_BATCH="true"
        HEADER_OPT="HEADER true"
    fi

    echo "  Batch ${BATCH_NUM}/${TOTAL_BATCHES} (${BATCH_COUNT} behandlinger: id ${BATCH_FIRST}..${BATCH_LAST})..."

    BATCH_ROLLE_CTE="_target_rolle AS (SELECT DISTINCT r.id FROM rolle r WHERE r.behandling_id IN (${BATCH_IDS}) OR r.id IN (SELECT i.rolle_id FROM inntekt i WHERE i.behandling_id IN (${BATCH_IDS}) AND i.rolle_id IS NOT NULL))"
    BATCH_PERSON_CTE="${BATCH_ROLLE_CTE}, _target_person AS (SELECT DISTINCT p.id FROM person p WHERE p.id IN (SELECT r.person_id FROM rolle r WHERE r.id IN (SELECT id FROM _target_rolle) AND r.person_id IS NOT NULL) OR p.id IN (SELECT u.person_id FROM underholdskostnad u WHERE u.behandling_id IN (${BATCH_IDS}) AND u.person_id IS NOT NULL) OR p.id IN (SELECT pr.person_id FROM privat_avtale pr WHERE pr.behandling_id IN (${BATCH_IDS}) AND pr.person_id IS NOT NULL))"

    cat > "$TMPDIR/export_source.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

\copy (WITH ${BATCH_PERSON_CTE} SELECT p.* FROM person p JOIN _target_person tp ON tp.id = p.id) TO '$TMPDIR/batch_person.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT b.* FROM behandling b WHERE b.id IN (${BATCH_IDS})) TO '$TMPDIR/batch_behandling.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (WITH ${BATCH_ROLLE_CTE} SELECT r.* FROM rolle r JOIN _target_rolle tr ON tr.id = r.id) TO '$TMPDIR/batch_rolle.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT g.* FROM grunnlag g WHERE g.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_grunnlag.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT i.* FROM inntekt i WHERE i.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_inntekt.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT ip.* FROM inntektspost ip JOIN inntekt i ON i.id = ip.inntekt_id WHERE i.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_inntektspost.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT h.* FROM husstandsmedlem h WHERE h.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_husstandsmedlem.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT bp.* FROM bostatusperiode bp JOIN husstandsmedlem h ON h.id = bp.husstandsmedlem_id WHERE h.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_bostatusperiode.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT s.* FROM samvær s WHERE s.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_samvaer.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT sp.* FROM samværsperiode sp JOIN samvær s ON s.id = sp.samvær_id WHERE s.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_samvaersperiode.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT u.* FROM underholdskostnad u WHERE u.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_underholdskostnad.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT t.* FROM tilleggsstønad t JOIN underholdskostnad u ON u.id = t.underholdskostnad_id WHERE u.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_tilleggsstonad.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT bt.* FROM barnetilsyn bt JOIN underholdskostnad u ON u.id = bt.underholdskostnad_id WHERE u.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_barnetilsyn.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT ft.* FROM faktisk_tilsynsutgift ft JOIN underholdskostnad u ON u.id = ft.underholdskostnad_id WHERE u.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_faktisk_tilsynsutgift.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT f.* FROM forpleining f JOIN underholdskostnad u ON u.id = f.underholdskostnad_id WHERE u.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_forpleining.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT pa.* FROM privat_avtale pa WHERE pa.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_privat_avtale.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT pap.* FROM privat_avtale_periode pap JOIN privat_avtale pa ON pa.id = pap.privat_avtale_id WHERE pa.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_privat_avtale_periode.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT n.* FROM notat n WHERE n.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_notat.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT sv.* FROM sivilstand sv WHERE sv.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_sivilstand.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT ut.* FROM utgift ut WHERE ut.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_utgift.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT utp.* FROM utgiftspost utp JOIN utgift ut ON ut.id = utp.utgift_id WHERE ut.behandling_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_utgiftspost.csv' WITH (FORMAT csv, ${HEADER_OPT})

ROLLBACK;
EOF

    psql_source -q -f "$TMPDIR/export_source.sql"

    for tbl in "${BEHANDLING_TABLES[@]}"; do
        append_batch_csv "$TMPDIR/batch_${tbl}.csv" "$TMPDIR/${tbl}.csv" "$IS_FIRST_BATCH"
    done
done

# Step 2: Import into target inside a single transaction with masking + DB-level guards
END_TX="COMMIT;"
END_TX_MSG="  Committing transaction..."
if [[ "$DRY_RUN" == "true" ]]; then
    END_TX="ROLLBACK;"
    END_TX_MSG="  Rolling back transaction (DRY RUN)..."
    echo "DRY RUN enabled: target transaction will be rolled back."
fi

echo ""
echo "[2/2] Importing into target '${TARGET_DB_NAME}'..."

cat > "$TMPDIR/import_target.sql" <<EOF
BEGIN;

DO \$\$
DECLARE
    db_name text := current_database();
BEGIN
    IF db_name ILIKE '%prod%' THEN
        RAISE EXCEPTION 'SAFETY ABORT: Connected to production database (%).', db_name;
    END IF;
    IF db_name !~ '^(${ALLOWED_TARGET_DBS})\$' THEN
        RAISE EXCEPTION 'SAFETY ABORT: Expected database matching %, got %.', '${ALLOWED_TARGET_DBS}', db_name;
    END IF;
END \$\$;

$(emit_common_masking_sql)

\echo '  Creating staging tables...'
CREATE TEMP TABLE _stg_person (LIKE person INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_behandling (LIKE behandling INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_rolle (LIKE rolle INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_grunnlag (LIKE grunnlag INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_inntekt (LIKE inntekt INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_inntektspost (LIKE inntektspost INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_husstandsmedlem (LIKE husstandsmedlem INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_bostatusperiode (LIKE bostatusperiode INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_samvaer (LIKE samvær INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_samvaersperiode (LIKE samværsperiode INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_underholdskostnad (LIKE underholdskostnad INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_tilleggsstonad (LIKE tilleggsstønad INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_barnetilsyn (LIKE barnetilsyn INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_faktisk_tilsynsutgift (LIKE faktisk_tilsynsutgift INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_forpleining (LIKE forpleining INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_privat_avtale (LIKE privat_avtale INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_privat_avtale_periode (LIKE privat_avtale_periode INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_notat (LIKE notat INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_sivilstand (LIKE sivilstand INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_utgift (LIKE utgift INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_utgiftspost (LIKE utgiftspost INCLUDING DEFAULTS) ON COMMIT DROP;

\echo '  Loading exported CSV files into staging tables...'
\copy _stg_person FROM '$TMPDIR/person.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_behandling FROM '$TMPDIR/behandling.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_rolle FROM '$TMPDIR/rolle.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_grunnlag FROM '$TMPDIR/grunnlag.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_inntekt FROM '$TMPDIR/inntekt.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_inntektspost FROM '$TMPDIR/inntektspost.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_husstandsmedlem FROM '$TMPDIR/husstandsmedlem.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_bostatusperiode FROM '$TMPDIR/bostatusperiode.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_samvaer FROM '$TMPDIR/samvaer.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_samvaersperiode FROM '$TMPDIR/samvaersperiode.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_underholdskostnad FROM '$TMPDIR/underholdskostnad.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_tilleggsstonad FROM '$TMPDIR/tilleggsstonad.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_barnetilsyn FROM '$TMPDIR/barnetilsyn.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_faktisk_tilsynsutgift FROM '$TMPDIR/faktisk_tilsynsutgift.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_forpleining FROM '$TMPDIR/forpleining.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_privat_avtale FROM '$TMPDIR/privat_avtale.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_privat_avtale_periode FROM '$TMPDIR/privat_avtale_periode.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_notat FROM '$TMPDIR/notat.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_sivilstand FROM '$TMPDIR/sivilstand.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_utgift FROM '$TMPDIR/utgift.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_utgiftspost FROM '$TMPDIR/utgiftspost.csv' WITH (FORMAT csv, HEADER true)

-- Mask PII (names + free-text begrunnelse/kommentar/notat) in staging tables before insert
\echo '  Masking PII (names, notat, begrunnelse/kommentar, jsonb)...'
UPDATE _stg_person
SET navn = pg_temp._mask_name(navn);

UPDATE _stg_husstandsmedlem
SET navn = pg_temp._mask_name(navn);

UPDATE _stg_behandling
SET opprettet_av_navn = pg_temp._mask_name(opprettet_av_navn),
    kategori_beskrivelse = pg_temp._mask_text(kategori_beskrivelse),
    vedtak_detaljer = pg_temp._mask_jsonb(vedtak_detaljer),
    klagedetaljer = pg_temp._mask_jsonb(klagedetaljer),
    forholdsmessig_fordeling = pg_temp._mask_jsonb(forholdsmessig_fordeling);

UPDATE _stg_grunnlag
SET data = pg_temp._mask_jsonb(data);

UPDATE _stg_notat
SET innhold = COALESCE(pg_temp._mask_text(innhold), innhold);

UPDATE _stg_utgiftspost
SET kommentar = pg_temp._mask_text(kommentar);

UPDATE _stg_faktisk_tilsynsutgift
SET kommentar = pg_temp._mask_text(kommentar);
EOF

if [[ "$DELETE_EXISTING" == "true" ]]; then
    cat >> "$TMPDIR/import_target.sql" <<'EOF'

-- Optional --delete: remove existing rows for the staged behandling IDs before re-inserting
\echo '  Deleting existing rows for staged behandlinger (--delete)...'
DELETE FROM bostatusperiode WHERE husstandsmedlem_id IN (SELECT id FROM husstandsmedlem WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM inntektspost WHERE inntekt_id IN (SELECT id FROM inntekt WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM utgiftspost WHERE utgift_id IN (SELECT id FROM utgift WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM barnetilsyn WHERE underholdskostnad_id IN (SELECT id FROM underholdskostnad WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM faktisk_tilsynsutgift WHERE underholdskostnad_id IN (SELECT id FROM underholdskostnad WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM tilleggsstønad WHERE underholdskostnad_id IN (SELECT id FROM underholdskostnad WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM forpleining WHERE underholdskostnad_id IN (SELECT id FROM underholdskostnad WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM samværsperiode WHERE samvær_id IN (SELECT id FROM samvær WHERE behandling_id IN (SELECT id FROM _stg_behandling));
DELETE FROM privat_avtale_periode WHERE privat_avtale_id IN (SELECT id FROM privat_avtale WHERE behandling_id IN (SELECT id FROM _stg_behandling));

DELETE FROM husstandsmedlem WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM sivilstand WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM grunnlag WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM inntekt WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM utgift WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM underholdskostnad WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM samvær WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM privat_avtale WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM notat WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM rolle WHERE behandling_id IN (SELECT id FROM _stg_behandling);
DELETE FROM behandling WHERE id IN (SELECT id FROM _stg_behandling);
EOF
fi

cat >> "$TMPDIR/import_target.sql" <<'EOF'

-- Determine which behandlinger will actually be inserted (skip conflicts)
\echo '  Inserting person, behandling, rolle, and child tables...'
CREATE TEMP TABLE _inserted_behandling (id bigint PRIMARY KEY) ON COMMIT DROP;

INSERT INTO person SELECT * FROM _stg_person ON CONFLICT (id) DO NOTHING;

WITH ins AS (
    INSERT INTO behandling
    SELECT * FROM _stg_behandling
    ON CONFLICT (id) DO NOTHING
    RETURNING id
)
INSERT INTO _inserted_behandling SELECT id FROM ins;

-- Only insert child rows for behandlinger that were inserted (plus any referenced rolle)
INSERT INTO rolle
SELECT r.*
FROM _stg_rolle r
WHERE r.behandling_id IN (SELECT id FROM _inserted_behandling)
   OR EXISTS (
       SELECT 1 FROM _stg_inntekt i
       WHERE i.rolle_id = r.id
         AND i.behandling_id IN (SELECT id FROM _inserted_behandling)
   )
ON CONFLICT (id) DO NOTHING;

INSERT INTO grunnlag SELECT g.* FROM _stg_grunnlag g WHERE g.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO inntekt SELECT i.* FROM _stg_inntekt i WHERE i.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO inntektspost SELECT ip.* FROM _stg_inntektspost ip JOIN _stg_inntekt i ON i.id = ip.inntekt_id WHERE i.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO husstandsmedlem SELECT h.* FROM _stg_husstandsmedlem h WHERE h.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO bostatusperiode SELECT bp.* FROM _stg_bostatusperiode bp JOIN _stg_husstandsmedlem h ON h.id = bp.husstandsmedlem_id WHERE h.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO samvær SELECT s.* FROM _stg_samvaer s WHERE s.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO samværsperiode SELECT sp.* FROM _stg_samvaersperiode sp JOIN _stg_samvaer s ON s.id = sp.samvær_id WHERE s.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO underholdskostnad SELECT u.* FROM _stg_underholdskostnad u WHERE u.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO tilleggsstønad SELECT t.* FROM _stg_tilleggsstonad t JOIN _stg_underholdskostnad u ON u.id = t.underholdskostnad_id WHERE u.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO barnetilsyn SELECT bt.* FROM _stg_barnetilsyn bt JOIN _stg_underholdskostnad u ON u.id = bt.underholdskostnad_id WHERE u.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO faktisk_tilsynsutgift SELECT ft.* FROM _stg_faktisk_tilsynsutgift ft JOIN _stg_underholdskostnad u ON u.id = ft.underholdskostnad_id WHERE u.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO forpleining SELECT f.* FROM _stg_forpleining f JOIN _stg_underholdskostnad u ON u.id = f.underholdskostnad_id WHERE u.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO privat_avtale SELECT pa.* FROM _stg_privat_avtale pa WHERE pa.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO privat_avtale_periode SELECT pap.* FROM _stg_privat_avtale_periode pap JOIN _stg_privat_avtale pa ON pa.id = pap.privat_avtale_id WHERE pa.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO notat SELECT n.* FROM _stg_notat n WHERE n.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO sivilstand SELECT sv.* FROM _stg_sivilstand sv WHERE sv.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO utgift SELECT ut.* FROM _stg_utgift ut WHERE ut.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
INSERT INTO utgiftspost SELECT utp.* FROM _stg_utgiftspost utp JOIN _stg_utgift ut ON ut.id = utp.utgift_id WHERE ut.behandling_id IN (SELECT id FROM _inserted_behandling) ON CONFLICT (id) DO NOTHING;
EOF

if [[ "$RESET_FOR_LOCAL" == "true" ]]; then
    cat >> "$TMPDIR/import_target.sql" <<'EOF'

-- Optional --reset-for-local: reset grunnlag/vedtak state for local debugging
\echo '  Resetting grunnlag/vedtak state (--reset-for-local)...'
UPDATE behandling
SET grunnlagsinnhenting_feilet = NULL,
    grunnlag_sist_innhentet = now() + interval '30 days',
    vedtak_detaljer = CASE
        WHEN vedtak_detaljer IS NOT NULL THEN jsonb_set(vedtak_detaljer, '{fattetVedtak}', '[]'::jsonb, true)
        ELSE vedtak_detaljer
    END,
    deleted = false,
    vedtaksid = NULL,
    vedtakstidspunkt = NULL
WHERE id IN (SELECT id FROM _inserted_behandling);
EOF
fi

cat >> "$TMPDIR/import_target.sql" <<EOF

-- Sync sequences so subsequent inserts by bidrag-behandling do not hit PK conflicts
\echo '  Syncing ID sequences...'
DO \$\$
DECLARE
    tbl text;
    seq text;
    max_id bigint;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'person','behandling','rolle','grunnlag','inntekt','inntektspost',
        'husstandsmedlem','bostatusperiode','samvær','samværsperiode',
        'underholdskostnad','tilleggsstønad','barnetilsyn','faktisk_tilsynsutgift',
        'forpleining','privat_avtale','privat_avtale_periode','notat',
        'sivilstand','utgift','utgiftspost'
    ] LOOP
        seq := pg_get_serial_sequence(format('%I', tbl), 'id');
        IF seq IS NOT NULL THEN
            EXECUTE format('SELECT COALESCE(MAX(id), 1) FROM %I', tbl) INTO max_id;
            PERFORM setval(seq, max_id, true);
        END IF;
    END LOOP;
END \$\$;

\echo '  Summary:'
SELECT
    (SELECT COUNT(*) FROM _stg_behandling) AS staged_behandling,
    (SELECT COUNT(*) FROM _inserted_behandling) AS inserted_behandling,
    (SELECT COUNT(*) FROM _stg_behandling) - (SELECT COUNT(*) FROM _inserted_behandling) AS skipped_behandling;

\copy (SELECT (SELECT COUNT(*) FROM _stg_behandling) - (SELECT COUNT(*) FROM _inserted_behandling)) TO '$TMPDIR/skipped_count.txt'

\echo '${END_TX_MSG}'
${END_TX}
EOF

psql_target -q -f "$TMPDIR/import_target.sql"

SKIPPED_COUNT="$(tr -d '[:space:]' < "$TMPDIR/skipped_count.txt" 2>/dev/null || echo 0)"

if [[ "${SKIPPED_COUNT:-0}" =~ ^[0-9]+$ && "${SKIPPED_COUNT:-0}" -gt 0 ]]; then
    echo ""
    echo "NOTE: Skipped ${SKIPPED_COUNT} conflicting behandling(er) already present in '${TARGET_DB_NAME}'."
    echo "      Use --delete (for --behandling-id / --sak) to replace existing rows, or truncate target first:"
    echo "      ${TRUNCATE_HINT}"
fi

if [[ "$DRY_RUN" == "true" ]]; then
    echo "DRY RUN complete. No changes were committed to ${TARGET_DB_NAME}."
else
    echo "Copy complete. Committed to ${TARGET_DB_NAME}."
fi
