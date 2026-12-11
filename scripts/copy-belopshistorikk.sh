#!/usr/bin/env bash
set -euo pipefail

# Copy stønad, periode, and engangsbeløp for a sak from bidrag-belopshistorikk-prod
# to bidrag-belopshistorikk-q1.
#
# Safety guarantees:
# - Prod connections run with PGOPTIONS="-c default_transaction_read_only=on" and
#   BEGIN TRANSACTION READ ONLY; PostgreSQL rejects any write on prod.
# - Target connection verifies current_database() is NOT a prod database and matches
#   expected dev/q1 naming before inserting anything.
# - Since bidrag-belopshistorikk does not store enhetsnummer, the script checks
#   bidrag-vedtak (via --vedtak-source-url / VEDTAK_SOURCE_DB_URL) to ignore & warn
#   on any vedtaksid with enhetsnummer 2103 or 4883. Pass --skip-enhet-check only if
#   you have already verified the sak is not in enhet 2103 or 4883.
# - Existing rows in target are skipped idempotently.
# - Temporary export files are automatically deleted on exit.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_db-copy-common.sh
source "${SCRIPT_DIR}/_db-copy-common.sh"

TRUNCATE_HINT="TRUNCATE TABLE periode, stønad, engangsbeløp RESTART IDENTITY CASCADE;"

usage() {
    cat <<'EOF'
Usage:
  copy-belopshistorikk.sh (--sak <saksnummer> | --all) [options]
  copy-belopshistorikk.sh --print-proxy

Required (one of):
  --sak <saksnummer>             Copy stønad, periode, and engangsbeløp for one sak
  --all                          Copy all eligible rows in bidrag-belopshistorikk

Connections (full URLs, decomposed flags, env vars, or interactive prompts):
  --source-url <url>             Source (read-only) belopshistorikk URL (env: BELOPSHISTORIKK_SOURCE_DB_URL)
  --target-url <url>             Target (non-prod) belopshistorikk URL (env: BELOPSHISTORIKK_TARGET_DB_URL)
  --vedtak-source-url <url>      Source bidrag-vedtak URL for enhet 2103/4883 check (env: VEDTAK_SOURCE_DB_URL)
  --source-host <host>           Source host (default: localhost)
  --source-port <port>           Source port (default: 5562)
  --source-db <name>             Source database name (default: bidrag-belopshistorikk-prod)
  --source-user <user>           Source DB user/email (falls back to --user)
  --target-host <host>           Target host (default: localhost)
  --target-port <port>           Target port (default: 5563)
  --target-db <name>             Target database name (default: bidrag-belopshistorikk-q1)
  --target-user <user>           Target DB user/email (falls back to --user; e.g. cloudsqliamuser for local)
  --target-password <pass>       Optional password for local target Postgres (or set PGPASSWORD)
  --user <email>                 Default user/email for both source and target when per-side user is omitted
  --print-proxy                  Print nais postgres proxy commands and exit

Options:
  --cutoff <date|timestamp>      Only include rows with opprettet_tidspunkt / gyldig_fra <= cutoff (default: now).
                                 Accepts YYYY-MM-DD (inclusive end of day) or YYYY-MM-DD[T| ]HH:MM[:SS].
  --delete                       Delete existing target rows for --sak before re-importing (disallowed with --all)
  --skip-enhet-check             Skip enhet 2103/4883 verification against bidrag-vedtak
  --batch-size <n>               Number of stønad/engangsbeløp rows per batch (default: 5000)
  --jobs, -j <n>                 Number of parallel export/import workers (default: 4)
  --dry-run                      Run full import in target inside a transaction and ROLLBACK
  --yes                          Skip interactive target-database confirmation prompt
  --allow-target-db <name>       Override allowed target DB regex (never allows *prod*)
  -h, --help                     Show this help

Notes:
  - Existing rows in target are skipped idempotently.
  - To copy into a clean target database, truncate target first:
      TRUNCATE TABLE periode, stønad, engangsbeløp RESTART IDENTITY CASCADE;

Examples:
  # Cloud SQL prod -> Cloud SQL q1 (URLs):
  ./scripts/copy-belopshistorikk.sh --sak 1234567 \
    --source-url "postgresql://localhost:5562/bidrag-belopshistorikk-prod?user=fornavn.etternavn@nav.no" \
    --target-url "postgresql://localhost:5563/bidrag-belopshistorikk-q1?user=fornavn.etternavn@nav.no" \
    --vedtak-source-url "postgresql://localhost:5552/bidrag-vedtak-prod?user=fornavn.etternavn@nav.no" \
    --dry-run

  # Any source -> local Docker Postgres (different user/password):
  PGPASSWORD=admin ./scripts/copy-belopshistorikk.sh --sak 1234567 --skip-enhet-check \
    --source-port 5562 --source-db bidrag-belopshistorikk-prod --source-user fornavn.etternavn@nav.no \
    --target-port 5454 --target-db bidrag-belopshistorikk-q1 --target-user cloudsqliamuser
EOF
    echo ""
    print_nais_proxy_commands "bidrag-belopshistorikk" 5562 5563 5564
}

SOURCE_URL="${BELOPSHISTORIKK_SOURCE_DB_URL:-}"
TARGET_URL="${BELOPSHISTORIKK_TARGET_DB_URL:-}"
VEDTAK_SOURCE_URL="${VEDTAK_SOURCE_DB_URL:-}"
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
SAK=""
COPY_ALL=false
CUTOFF=""
BATCH_SIZE=5000
JOBS=4
DELETE_EXISTING=false
SKIP_ENHET_CHECK=false
DRY_RUN=false
AUTO_YES=false
ALLOWED_TARGET_DBS="bidrag-belopshistorikk-q1|bidrag-belopshistorikk-q2|bidrag-belopshistorikk-local|bidrag-belopshistorikk-debug|bidrag-belopshistorikk|postgres"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --sak) SAK="${2:-}"; shift 2 ;;
        --sak=*) SAK="${1#*=}"; shift ;;
        --all) COPY_ALL=true; shift ;;
        --source-url) SOURCE_URL="${2:-}"; shift 2 ;;
        --source-url=*) SOURCE_URL="${1#*=}"; shift ;;
        --target-url) TARGET_URL="${2:-}"; shift 2 ;;
        --target-url=*) TARGET_URL="${1#*=}"; shift ;;
        --vedtak-source-url) VEDTAK_SOURCE_URL="${2:-}"; shift 2 ;;
        --vedtak-source-url=*) VEDTAK_SOURCE_URL="${1#*=}"; shift ;;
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
        --print-proxy) print_nais_proxy_commands "bidrag-belopshistorikk" 5562 5563 5564; exit 0 ;;
        --cutoff) CUTOFF="${2:-}"; shift 2 ;;
        --cutoff=*) CUTOFF="${1#*=}"; shift ;;
        --batch-size) BATCH_SIZE="${2:-}"; shift 2 ;;
        --batch-size=*) BATCH_SIZE="${1#*=}"; shift ;;
        --jobs|-j) JOBS="${2:-}"; shift 2 ;;
        --jobs=*) JOBS="${1#*=}"; shift ;;
        --delete) DELETE_EXISTING=true; shift ;;
        --skip-enhet-check) SKIP_ENHET_CHECK=true; shift ;;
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

if [[ ! "$JOBS" =~ ^[1-9][0-9]*$ ]]; then
    echo "ERROR: --jobs must be a positive integer. Got: $JOBS" >&2
    exit 1
fi

MODE_COUNT=0
[[ -n "$SAK" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ "$COPY_ALL" == "true" ]] && MODE_COUNT=$((MODE_COUNT + 1))

if [[ "$MODE_COUNT" -eq 0 && -t 0 ]]; then
    GUIDED_USED=true
    echo "Interactive setup for bidrag-belopshistorikk copy:" >&2
    echo "  1) Copy by saksnummer (--sak)" >&2
    echo "  2) Copy all eligible rows (--all)" >&2
    read -r -p "Choice [1]: " MODE_CHOICE
    MODE_CHOICE="${MODE_CHOICE:-1}"
    case "$MODE_CHOICE" in
        1)
            read -r -p "Saksnummer: " SAK
            MODE_COUNT=1
            ;;
        2)
            COPY_ALL=true
            MODE_COUNT=1
            ;;
        *)
            echo "ERROR: Invalid choice '${MODE_CHOICE}'." >&2
            exit 1
            ;;
    esac

    if [[ -z "$CUTOFF" ]]; then
        read -r -p "Cutoff date YYYY-MM-DD (empty for now): " CUTOFF
    fi
    if [[ "$COPY_ALL" == "false" && "$DELETE_EXISTING" == "false" ]]; then
        read -r -p "Delete existing target rows for this sak first (--delete)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DELETE_EXISTING=true
    fi
    if [[ "$DRY_RUN" == "false" ]]; then
        read -r -p "Dry run (rollback without committing)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DRY_RUN=true
    fi
fi

if [[ "$MODE_COUNT" -ne 1 ]]; then
    echo "ERROR: Specify exactly one of --sak or --all." >&2
    usage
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

if [[ -z "$CUTOFF" ]]; then
    CUTOFF_SQL="NOW()::timestamp"
    CUTOFF_DISPLAY="now"
elif [[ "$CUTOFF" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]]; then
    CUTOFF_SQL="'${CUTOFF} 23:59:59.999999'::timestamp"
    CUTOFF_DISPLAY="${CUTOFF} 23:59:59.999999"
elif [[ "$CUTOFF" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}[T\ ][0-9]{2}:[0-9]{2}(:[0-9]{2}(\.[0-9]+)?)?$ ]]; then
    CUTOFF_NORM="${CUTOFF/T/ }"
    CUTOFF_SQL="'${CUTOFF_NORM}'::timestamp"
    CUTOFF_DISPLAY="${CUTOFF_NORM}"
else
    echo "ERROR: --cutoff must be YYYY-MM-DD or YYYY-MM-DD[T| ]HH:MM[:SS[.fff]]. Got: $CUTOFF" >&2
    exit 1
fi

resolve_source_and_target_urls "bidrag-belopshistorikk" "5562" "bidrag-belopshistorikk-prod" "5563" "bidrag-belopshistorikk-q1" "5564" "bidrag-belopshistorikk-q2" "5454" "bidrag-belopshistorikk-q1"

if [[ -z "$SOURCE_URL" || -z "$TARGET_URL" ]]; then
    echo "ERROR: Both source and target database connections must be provided (--source-url/--target-url, port/db/user flags, or BELOPSHISTORIKK_SOURCE_DB_URL/BELOPSHISTORIKK_TARGET_DB_URL)." >&2
    echo "" >&2
    print_nais_proxy_commands "bidrag-belopshistorikk" 5562 5563 5564 >&2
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

if [[ "$SKIP_ENHET_CHECK" == "false" && -z "$VEDTAK_SOURCE_URL" && -t 0 ]]; then
    GUIDED_USED=true
    echo "" >&2
    echo "bidrag-belopshistorikk does not store enhetsnummer (needed to exclude 2103/4883)." >&2
    echo "  1) Connect to bidrag-vedtak source (recommended)" >&2
    echo "  2) Skip enhetsnummer check (--skip-enhet-check)" >&2
    read -r -p "Choice [1]: " ENHET_CHOICE
    ENHET_CHOICE="${ENHET_CHOICE:-1}"
    if [[ "$ENHET_CHOICE" == "2" ]]; then
        SKIP_ENHET_CHECK=true
    else
        guided_prompt_source_url \
            "bidrag-vedtak" \
            "5552" "$(resolve_nais_db_name "bidrag-vedtak" "prod" "bidrag-vedtak-prod")" \
            "5553" "$(resolve_nais_db_name "bidrag-vedtak" "q1" "bidrag-vedtak-q1")" \
            "5554" "$(resolve_nais_db_name "bidrag-vedtak" "q2" "bidrag-vedtak-q2")" \
            "5454" "$(resolve_local_db_name "bidrag-vedtak" "$(resolve_nais_db_name "bidrag-vedtak" "q1" "bidrag-vedtak-q1")")" \
            "${SOURCE_USER:-${COMMON_USER:-}}" VEDTAK_SOURCE_URL
        GUIDED_PROXY_SHOWN=true
    fi
fi

if [[ "$GUIDED_USED" == "true" ]]; then
    REUSABLE_ARGS=()
    if [[ -n "$SAK" ]]; then
        REUSABLE_ARGS+=(--sak "$SAK")
    else
        REUSABLE_ARGS+=(--all)
    fi
    [[ -n "$CUTOFF" ]] && REUSABLE_ARGS+=(--cutoff "$CUTOFF")
    [[ -n "$SOURCE_URL" ]] && REUSABLE_ARGS+=(--source-url "$(sanitize_db_url "$SOURCE_URL")")
    [[ -n "$TARGET_URL" ]] && REUSABLE_ARGS+=(--target-url "$(sanitize_db_url "$TARGET_URL")")
    if [[ "$SKIP_ENHET_CHECK" == "true" ]]; then
        REUSABLE_ARGS+=(--skip-enhet-check)
    elif [[ -n "$VEDTAK_SOURCE_URL" ]]; then
        REUSABLE_ARGS+=(--vedtak-source-url "$(sanitize_db_url "$VEDTAK_SOURCE_URL")")
    fi
    [[ "$DELETE_EXISTING" == "true" ]] && REUSABLE_ARGS+=(--delete)
    [[ "$DRY_RUN" == "true" ]] && REUSABLE_ARGS+=(--dry-run)
    [[ "$AUTO_YES" == "true" ]] && REUSABLE_ARGS+=(--yes)
    finish_guided_setup "$0" "${REUSABLE_ARGS[@]}"
fi

if [[ "$SKIP_ENHET_CHECK" == "false" && -z "$VEDTAK_SOURCE_URL" ]]; then
    echo "ERROR: bidrag-belopshistorikk does not store enhetsnummer. Provide --vedtak-source-url (or VEDTAK_SOURCE_DB_URL) to verify enhet 2103/4883, or pass --skip-enhet-check if already verified." >&2
    exit 1
fi

TMPDIR="$(mktemp -d)"
chmod 700 "$TMPDIR"
setup_copy_cleanup "$TMPDIR"

psql_source() {
    psql_readonly_exec "$SOURCE_URL" "$@"
}

psql_vedtak_source() {
    psql_readonly_exec "$VEDTAK_SOURCE_URL" "$@"
}

psql_target() {
    psql_target_exec "$TARGET_URL" "$@"
}

ensure_target_password "$TARGET_URL"
SOURCE_INFO="$(query_db_identity readonly "$SOURCE_URL" "bidrag-belopshistorikk")"
TARGET_INFO="$(query_db_identity target "$TARGET_URL" "bidrag-belopshistorikk")"

IFS=$'\t' read -r SOURCE_DB_NAME SOURCE_DB_USER SOURCE_DB_ADDR SOURCE_DB_PORT SOURCE_IN_RECOVERY <<< "$SOURCE_INFO"
IFS=$'\t' read -r TARGET_DB_NAME TARGET_DB_USER TARGET_DB_ADDR TARGET_DB_PORT TARGET_IN_RECOVERY <<< "$TARGET_INFO"

SOURCE_SYS_ID="$(query_system_identifier readonly "$SOURCE_URL")"
TARGET_SYS_ID="$(query_system_identifier target "$TARGET_URL")"

if [[ -n "$SAK" ]]; then
    MODE_DISPLAY="sak=${SAK}"
else
    MODE_DISPLAY="ALL eligible rows (whole database)"
fi

echo "================================================================================"
echo "Source (READ-ONLY): db=${SOURCE_DB_NAME} user=${SOURCE_DB_USER} server=${SOURCE_DB_ADDR}:${SOURCE_DB_PORT} url=$(sanitize_db_url "$SOURCE_URL")"
echo "Target (WRITE):     db=${TARGET_DB_NAME} user=${TARGET_DB_USER} server=${TARGET_DB_ADDR}:${TARGET_DB_PORT} url=$(sanitize_db_url "$TARGET_URL")"
echo "Mode:               ${MODE_DISPLAY}"
echo "Cutoff (opprettet): ${CUTOFF_DISPLAY}"
echo "Delete existing:    ${DELETE_EXISTING}"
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

confirm_target_write "$TARGET_DB_NAME" "$DRY_RUN" "$AUTO_YES"

# Step 1: Check enhetsnummer 2103 / 4883 against bidrag-vedtak
BLOCKED_VEDTAK_FILTER=""
if [[ "$SKIP_ENHET_CHECK" == "true" ]]; then
    echo "WARNING: --skip-enhet-check enabled; enhetsnummer 2103/4883 was NOT verified." >&2
else
    echo "Checking for restricted enhetsnummer (2103 / 4883) in bidrag-vedtak..."
    if [[ -n "$SAK" ]]; then
        VEDTAK_SCOPE_SQL="
          AND v.vedtaksid IN (
              SELECT s.vedtaksid FROM stønadsendring s WHERE s.sak = '${SAK}'
              UNION
              SELECT e.vedtaksid FROM engangsbeløp e WHERE e.sak = '${SAK}'
          )"
    else
        VEDTAK_SCOPE_SQL=""
    fi

    BLOCKED_ROWS="$(psql_vedtak_source -Atq -F $'\t' -c "
        SELECT DISTINCT v.vedtaksid, TRIM(COALESCE(v.enhetsnummer, ''))
        FROM vedtak v
        WHERE TRIM(COALESCE(v.enhetsnummer, '')) IN (${BLOCKED_ENHETER})
          ${VEDTAK_SCOPE_SQL}
        ORDER BY v.vedtaksid;
    ")"

    if [[ -n "$BLOCKED_ROWS" ]]; then
        echo "WARNING: Restricted enhetsnummer (2103 / 4883) found in bidrag-vedtak:" >&2
        BLOCKED_IDS=()
        while IFS=$'\t' read -r b_id b_enhet; do
            BLOCKED_IDS+=("$b_id")
        done <<< "$BLOCKED_ROWS"
        echo "  WARNING: Excluding ${#BLOCKED_IDS[@]} vedtaksid(s) with restricted enhetsnummer." >&2
        BLOCKED_CSV="$(IFS=,; echo "${BLOCKED_IDS[*]}")"
        BLOCKED_VEDTAK_FILTER="AND vedtaksid NOT IN (${BLOCKED_CSV})"
    fi
fi

if [[ -n "$SAK" ]]; then
    SAK_FILTER_S="s.sak = '${SAK}' AND "
    SAK_FILTER_E="e.sak = '${SAK}' AND "
else
    SAK_FILTER_S=""
    SAK_FILTER_E=""
fi

# Inspect target initial max IDs (non-overlapping batches stream directly via FIFOs)
IFS=$'\t' read -r TGT_MAX_STONAD TGT_MAX_PERIODE TGT_MAX_ENGANGSBELOP <<< "$(psql_target -Atq -F $'\t' -c "
    SELECT
        COALESCE((SELECT MAX(stønadsid) FROM stønad), 0),
        COALESCE((SELECT MAX(periodeid) FROM periode), 0),
        COALESCE((SELECT MAX(engangsbeløpsid) FROM engangsbeløp), 0);
")"

TARGET_IS_EMPTY=false
if [[ "$TGT_MAX_STONAD" -eq 0 && "$TGT_MAX_PERIODE" -eq 0 && "$TGT_MAX_ENGANGSBELOP" -eq 0 ]]; then
    TARGET_IS_EMPTY=true
    echo "Target tables are empty: using direct FIFO streaming (preserving original IDs)."
else
    echo "Target tables contain existing rows: using hybrid direct FIFO streaming + resume-skip."
    if [[ "$DRY_RUN" == "false" ]]; then
        IFS=$'\t' read -r SRC_MAX_STONAD SRC_MAX_PERIODE SRC_MAX_ENGANGSBELOP <<< "$(psql_source -Atq -F $'\t' -c "
            SELECT
                COALESCE((SELECT MAX(stønadsid) FROM stønad), 0),
                COALESCE((SELECT MAX(periodeid) FROM periode), 0),
                COALESCE((SELECT MAX(engangsbeløpsid) FROM engangsbeløp), 0);
        ")"
        psql_target -q -c "
            SELECT setval(pg_get_serial_sequence('stønad', 'stønadsid'), GREATEST(${SRC_MAX_STONAD}, ${TGT_MAX_STONAD}, 1), true);
            SELECT setval(pg_get_serial_sequence('periode', 'periodeid'), GREATEST(${SRC_MAX_PERIODE}, ${TGT_MAX_PERIODE}, 1), true);
            SELECT setval(pg_get_serial_sequence('engangsbeløp', 'engangsbeløpsid'), GREATEST(${SRC_MAX_ENGANGSBELOP}, ${TGT_MAX_ENGANGSBELOP}, 1), true);
        " >/dev/null
    fi
fi

END_TX="COMMIT;"
if [[ "$DRY_RUN" == "true" ]]; then
    END_TX="ROLLBACK;"
    echo "DRY RUN enabled: every batch transaction will be rolled back."
fi

stream_stonad_batch() {
    local batch_num="$1"
    local batch_count="$2"
    local filter_a="$3"
    local filter_b="$4"
    local batch_dir="$5"
    local stonad_where="$6"
    local periode_where="$7"

    mkfifo "$batch_dir/stonad.fifo" "$batch_dir/periode.fifo"

    cat > "$batch_dir/stream_export.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL max_parallel_workers_per_gather = 0;
SET LOCAL work_mem = '16MB';

\copy (SELECT s.stønadsid, s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker, s.neste_indeksreguleringsår, s.innkreving, s.opprettet_av, s.opprettet_tidspunkt, s.endret_av, s.endret_tidspunkt FROM stønad s WHERE ${stonad_where}) TO '$batch_dir/stonad.fifo' WITH (FORMAT csv)
\copy (SELECT p.periodeid, p.fom, p.til, p.stønadsid, p.vedtaksid, p.gyldig_fra, p.gyldig_til, p.periode_gjort_ugyldig_av_vedtaksid, p.beløp, p.valutakode, p.resultatkode FROM periode p WHERE ${periode_where}) TO '$batch_dir/periode.fifo' WITH (FORMAT csv)

ROLLBACK;
EOF

    cat > "$batch_dir/stream_import.sql" <<EOF
BEGIN;
SET LOCAL synchronous_commit = off;
SET LOCAL work_mem = '64MB';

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

\copy stønad (stønadsid, type, sak, skyldner, kravhaver, mottaker, neste_indeksreguleringsår, innkreving, opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt) FROM '$batch_dir/stonad.fifo' WITH (FORMAT csv)
\copy periode (periodeid, fom, til, stønadsid, vedtaksid, gyldig_fra, gyldig_til, periode_gjort_ugyldig_av_vedtaksid, beløp, valutakode, resultatkode) FROM '$batch_dir/periode.fifo' WITH (FORMAT csv)

\copy (SELECT ${batch_count}, ${batch_count}, 0, (SELECT COUNT(*) FROM periode WHERE stønadsid BETWEEN ${filter_a} AND ${filter_b}), (SELECT COUNT(*) FROM periode WHERE stønadsid BETWEEN ${filter_a} AND ${filter_b}), 0, 0) TO '$TMPDIR/stats_st_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF

    run_fifo_stream_pair "$SOURCE_URL" "$batch_dir/stream_export.sql" "$TARGET_URL" "$batch_dir/stream_import.sql"
}

process_stonad_batch() {
    local batch_num="$1"
    local total_batches="$2"
    local batch_count="$3"
    local filter_mode="$4"
    local filter_a="$5"
    local filter_b="$6"
    local t_start=$SECONDS

    local batch_dir="$TMPDIR/st_${batch_num}"
    mkdir -p "$batch_dir"

    local stonad_where periode_where
    if [[ "$filter_mode" == "range" ]]; then
        stonad_where="s.stønadsid BETWEEN ${filter_a} AND ${filter_b} AND ${SAK_FILTER_S}s.opprettet_tidspunkt <= ${CUTOFF_SQL} AND EXISTS (SELECT 1 FROM periode p WHERE p.stønadsid = s.stønadsid AND p.gyldig_fra <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER})"
        periode_where="p.stønadsid BETWEEN ${filter_a} AND ${filter_b} AND p.gyldig_fra <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER} AND EXISTS (SELECT 1 FROM stønad s WHERE s.stønadsid = p.stønadsid AND ${SAK_FILTER_S}s.opprettet_tidspunkt <= ${CUTOFF_SQL})"
    else
        stonad_where="s.stønadsid IN (${filter_a})"
        periode_where="p.stønadsid IN (${filter_a}) AND p.gyldig_fra <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER}"
    fi

    local meta_file="$TMPDIR/meta_st_${batch_num}.tsv"
    local can_stream=false
    if [[ "$filter_mode" == "range" ]]; then
        batch_count="$(psql_source -Atq -c "SELECT COUNT(*) FROM stønad s WHERE ${stonad_where};")"
        if [[ "$batch_count" -eq 0 ]]; then
            printf '0\t0\t0\t0\t0\t0\t0\n' > "$TMPDIR/stats_st_${batch_num}.tsv"
            rm -rf "$batch_dir"
            progress_write_meta "$meta_file" "empty" "$batch_num" "$((SECONDS - t_start))" ""
            return 0
        fi
        if [[ "$TARGET_IS_EMPTY" == "true" ]]; then
            can_stream=true
        else
            local tgt_in_range=0
            if [[ "$filter_a" -le "$TGT_MAX_STONAD" ]]; then
                tgt_in_range="$(psql_target -Atq -c "SELECT COUNT(*) FROM stønad WHERE stønadsid BETWEEN ${filter_a} AND ${filter_b};")"
                if [[ "$tgt_in_range" -ge "$batch_count" ]]; then
                    printf '%s\t0\t%s\t0\t0\t0\t0\n' "$batch_count" "$batch_count" > "$TMPDIR/stats_st_${batch_num}.tsv"
                    rm -rf "$batch_dir"
                    progress_write_meta "$meta_file" "skipped" "$batch_num" "$((SECONDS - t_start))" "skipped (${batch_count} stønad already in target)"
                    return 0
                fi
            fi
            if [[ "$tgt_in_range" -eq 0 ]]; then
                can_stream=true
            fi
        fi
    fi

    if [[ "$can_stream" == "true" ]]; then
        if stream_stonad_batch "$batch_num" "$batch_count" "$filter_a" "$filter_b" "$batch_dir" "$stonad_where" "$periode_where" 2>"$batch_dir/stream_err.log"; then
            rm -rf "$batch_dir"
            progress_write_meta "$meta_file" "active" "$batch_num" "$((SECONDS - t_start))" "[stream] (${batch_count} stønad)"
            return 0
        fi
        if grep -q "duplicate key value violates unique constraint" "$batch_dir/stream_err.log"; then
            echo "  Stønad/periode batch ${batch_num}/${total_batches} hit a key conflict during stream; falling back to merge..." >&2
            rm -rf "$batch_dir"
            mkdir -p "$batch_dir"
        else
            cat "$batch_dir/stream_err.log" >&2
            rm -rf "$batch_dir"
            return 1
        fi
    fi

    mkfifo "$batch_dir/stonad.fifo" "$batch_dir/periode.fifo"

    cat > "$batch_dir/export.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL max_parallel_workers_per_gather = 0;
SET LOCAL work_mem = '16MB';

\copy (SELECT s.stønadsid, s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker, s.neste_indeksreguleringsår, s.innkreving, s.opprettet_av, s.opprettet_tidspunkt, s.endret_av, s.endret_tidspunkt FROM stønad s WHERE ${stonad_where}) TO '$batch_dir/stonad.fifo' WITH (FORMAT csv)
\copy (SELECT p.periodeid, p.fom, p.til, p.stønadsid, p.vedtaksid, p.gyldig_fra, p.gyldig_til, p.periode_gjort_ugyldig_av_vedtaksid, p.beløp, p.valutakode, p.resultatkode FROM periode p WHERE ${periode_where}) TO '$batch_dir/periode.fifo' WITH (FORMAT csv)

ROLLBACK;
EOF

    cat > "$batch_dir/import.sql" <<EOF
BEGIN;
SET LOCAL synchronous_commit = off;
SET LOCAL work_mem = '64MB';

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

CREATE TEMP TABLE _stg_stonad (
    old_id integer,
    type varchar(20),
    sak varchar(20),
    skyldner varchar(20),
    kravhaver varchar(20),
    mottaker varchar(20),
    neste_indeksreguleringsår integer,
    innkreving varchar(50),
    opprettet_av varchar(50),
    opprettet_tidspunkt timestamp,
    endret_av varchar(50),
    endret_tidspunkt timestamp
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_periode (
    old_id integer,
    fom date,
    til date,
    old_stonadsid integer,
    vedtaksid integer,
    gyldig_fra timestamp,
    gyldig_til timestamp,
    periode_gjort_ugyldig_av_vedtaksid integer,
    beløp double precision,
    valutakode varchar(10),
    resultatkode varchar(255)
) ON COMMIT DROP;

\copy _stg_stonad FROM '$batch_dir/stonad.fifo' WITH (FORMAT csv)
\copy _stg_periode FROM '$batch_dir/periode.fifo' WITH (FORMAT csv)
EOF

    if [[ "$DELETE_EXISTING" == "true" && "$DRY_RUN" == "true" && -n "$SAK" ]]; then
        cat >> "$batch_dir/import.sql" <<EOF
DELETE FROM periode WHERE stønadsid IN (SELECT stønadsid FROM stønad WHERE sak = '${SAK}');
DELETE FROM stønad WHERE sak = '${SAK}';
EOF
    fi

    if [[ "$TARGET_IS_EMPTY" == "true" ]]; then
        cat >> "$batch_dir/import.sql" <<EOF

CREATE TEMP TABLE _inserted_stonad (stønadsid integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO stønad (
        stønadsid, type, sak, skyldner, kravhaver, mottaker,
        neste_indeksreguleringsår, innkreving,
        opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt
    )
    SELECT
        s.old_id, s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker,
        s.neste_indeksreguleringsår, s.innkreving,
        s.opprettet_av, s.opprettet_tidspunkt, s.endret_av, s.endret_tidspunkt
    FROM _stg_stonad s
    ON CONFLICT DO NOTHING
    RETURNING stønadsid
)
INSERT INTO _inserted_stonad SELECT stønadsid FROM ins;

CREATE TEMP TABLE _inserted_periode (periodeid integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO periode (
        periodeid, fom, til, stønadsid, vedtaksid, gyldig_fra, gyldig_til,
        periode_gjort_ugyldig_av_vedtaksid, beløp, valutakode, resultatkode
    )
    SELECT
        p.old_id, p.fom, p.til, p.old_stonadsid, p.vedtaksid, p.gyldig_fra, p.gyldig_til,
        p.periode_gjort_ugyldig_av_vedtaksid, p.beløp, p.valutakode, p.resultatkode
    FROM _stg_periode p
    JOIN _inserted_stonad ins_s ON ins_s.stønadsid = p.old_stonadsid
    ON CONFLICT DO NOTHING
    RETURNING periodeid
)
INSERT INTO _inserted_periode SELECT periodeid FROM ins;

\copy (SELECT (SELECT COUNT(*) FROM _stg_stonad), (SELECT COUNT(*) FROM _inserted_stonad), (SELECT COUNT(*) FROM _stg_stonad) - (SELECT COUNT(*) FROM _inserted_stonad), (SELECT COUNT(*) FROM _stg_periode), (SELECT COUNT(*) FROM _inserted_periode), 0, 0) TO '$TMPDIR/stats_st_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF
    else
        cat >> "$batch_dir/import.sql" <<EOF

CREATE TEMP TABLE _inserted_stonad (
    stønadsid integer PRIMARY KEY,
    type varchar(20),
    sak varchar(20),
    skyldner varchar(20),
    kravhaver varchar(20)
) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO stønad (
        type, sak, skyldner, kravhaver, mottaker,
        neste_indeksreguleringsår, innkreving,
        opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt
    )
    SELECT
        s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker,
        s.neste_indeksreguleringsår, s.innkreving,
        s.opprettet_av, s.opprettet_tidspunkt, s.endret_av, s.endret_tidspunkt
    FROM _stg_stonad s
    ORDER BY s.old_id
    ON CONFLICT (type, sak, skyldner, kravhaver) DO NOTHING
    RETURNING stønadsid, type, sak, skyldner, kravhaver
)
INSERT INTO _inserted_stonad SELECT stønadsid, type, sak, skyldner, kravhaver FROM ins;

CREATE TEMP TABLE _map_stonad (
    old_id integer PRIMARY KEY,
    new_id integer NOT NULL,
    was_inserted boolean NOT NULL
) ON COMMIT DROP;

INSERT INTO _map_stonad (old_id, new_id, was_inserted)
SELECT
    s.old_id,
    t.stønadsid,
    (ins.stønadsid IS NOT NULL)
FROM _stg_stonad s
JOIN stønad t
  ON t.type = s.type
 AND t.sak = s.sak
 AND t.skyldner = s.skyldner
 AND t.kravhaver = s.kravhaver
LEFT JOIN _inserted_stonad ins ON ins.stønadsid = t.stønadsid;

CREATE TEMP TABLE _inserted_periode (periodeid integer) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO periode (
        fom, til, stønadsid, vedtaksid, gyldig_fra, gyldig_til,
        periode_gjort_ugyldig_av_vedtaksid, beløp, valutakode, resultatkode
    )
    SELECT
        p.fom, p.til, m.new_id, p.vedtaksid, p.gyldig_fra, p.gyldig_til,
        p.periode_gjort_ugyldig_av_vedtaksid, p.beløp, p.valutakode, p.resultatkode
    FROM _stg_periode p
    JOIN _map_stonad m ON m.old_id = p.old_stonadsid
    WHERE NOT EXISTS (
        SELECT 1
        FROM periode existing
        WHERE existing.stønadsid = m.new_id
          AND existing.fom = p.fom
          AND existing.vedtaksid = p.vedtaksid
          AND existing.periode_gjort_ugyldig_av_vedtaksid IS NOT DISTINCT FROM p.periode_gjort_ugyldig_av_vedtaksid
    )
    ORDER BY p.old_id
    ON CONFLICT DO NOTHING
    RETURNING periodeid
)
INSERT INTO _inserted_periode SELECT periodeid FROM ins;

\copy (SELECT (SELECT COUNT(*) FROM _stg_stonad), (SELECT COUNT(*) FROM _map_stonad WHERE was_inserted), (SELECT COUNT(*) FROM _map_stonad WHERE NOT was_inserted), (SELECT COUNT(*) FROM _stg_periode), (SELECT COUNT(*) FROM _inserted_periode), 0, 0) TO '$TMPDIR/stats_st_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF
    fi

    run_fifo_stream_pair "$SOURCE_URL" "$batch_dir/export.sql" "$TARGET_URL" "$batch_dir/import.sql"
    rm -rf "$batch_dir"
    progress_write_meta "$meta_file" "active" "$batch_num" "$((SECONDS - t_start))" "[merge] (${batch_count} stønad)"
}

stream_engangsbelop_batch() {
    local batch_num="$1"
    local batch_count="$2"
    local batch_dir="$3"
    local eb_where="$4"

    mkfifo "$batch_dir/engangsbelop.fifo"

    cat > "$batch_dir/stream_export.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL max_parallel_workers_per_gather = 0;
SET LOCAL work_mem = '16MB';

\copy (SELECT e.engangsbeløpsid, e.type, e.sak, e.skyldner, e.kravhaver, e.mottaker, e.vedtaksid, e.gyldig_fra, e.gyldig_til, e.gjort_ugyldig_av_vedtaksid, e.beløp, e.betalt_beløp, e.valutakode, e.resultatkode, e.innkreving, e.referanse, e.opprettet_av, e.opprettet_tidspunkt, e.endret_av, e.endret_tidspunkt FROM engangsbeløp e WHERE ${eb_where}) TO '$batch_dir/engangsbelop.fifo' WITH (FORMAT csv)

ROLLBACK;
EOF

    cat > "$batch_dir/stream_import.sql" <<EOF
BEGIN;
SET LOCAL synchronous_commit = off;
SET LOCAL work_mem = '64MB';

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

\copy engangsbeløp (engangsbeløpsid, type, sak, skyldner, kravhaver, mottaker, vedtaksid, gyldig_fra, gyldig_til, gjort_ugyldig_av_vedtaksid, beløp, betalt_beløp, valutakode, resultatkode, innkreving, referanse, opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt) FROM '$batch_dir/engangsbelop.fifo' WITH (FORMAT csv)

\copy (SELECT 0, 0, 0, 0, 0, ${batch_count}, ${batch_count}) TO '$TMPDIR/stats_eb_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF

    run_fifo_stream_pair "$SOURCE_URL" "$batch_dir/stream_export.sql" "$TARGET_URL" "$batch_dir/stream_import.sql"
}

process_engangsbelop_batch() {
    local batch_num="$1"
    local total_batches="$2"
    local batch_count="$3"
    local filter_mode="$4"
    local filter_a="$5"
    local filter_b="$6"
    local t_start=$SECONDS

    local batch_dir="$TMPDIR/eb_${batch_num}"
    mkdir -p "$batch_dir"

    local eb_where
    if [[ "$filter_mode" == "range" ]]; then
        eb_where="e.engangsbeløpsid BETWEEN ${filter_a} AND ${filter_b} AND ${SAK_FILTER_E}e.opprettet_tidspunkt <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER}"
    else
        eb_where="e.engangsbeløpsid IN (${filter_a})"
    fi

    local meta_file="$TMPDIR/meta_eb_${batch_num}.tsv"
    local can_stream=false
    if [[ "$filter_mode" == "range" ]]; then
        batch_count="$(psql_source -Atq -c "SELECT COUNT(*) FROM engangsbeløp e WHERE ${eb_where};")"
        if [[ "$batch_count" -eq 0 ]]; then
            printf '0\t0\t0\t0\t0\t0\t0\n' > "$TMPDIR/stats_eb_${batch_num}.tsv"
            rm -rf "$batch_dir"
            progress_write_meta "$meta_file" "empty" "$batch_num" "$((SECONDS - t_start))" ""
            return 0
        fi
        if [[ "$TARGET_IS_EMPTY" == "true" || "$filter_a" -gt "$TGT_MAX_ENGANGSBELOP" ]]; then
            can_stream=true
        else
            local tgt_in_range
            tgt_in_range="$(psql_target -Atq -c "SELECT COUNT(*) FROM engangsbeløp WHERE engangsbeløpsid BETWEEN ${filter_a} AND ${filter_b};")"
            if [[ "$tgt_in_range" -ge "$batch_count" ]]; then
                printf '0\t0\t0\t0\t0\t%s\t0\n' "$batch_count" > "$TMPDIR/stats_eb_${batch_num}.tsv"
                rm -rf "$batch_dir"
                progress_write_meta "$meta_file" "skipped" "$batch_num" "$((SECONDS - t_start))" "skipped (${batch_count} rows already in target)"
                return 0
            fi
            if [[ "$tgt_in_range" -eq 0 ]]; then
                can_stream=true
            fi
        fi
    fi

    if [[ "$can_stream" == "true" ]]; then
        if stream_engangsbelop_batch "$batch_num" "$batch_count" "$batch_dir" "$eb_where" 2>"$batch_dir/stream_err.log"; then
            rm -rf "$batch_dir"
            progress_write_meta "$meta_file" "active" "$batch_num" "$((SECONDS - t_start))" "[stream] (${batch_count} rows)"
            return 0
        fi
        if grep -q "duplicate key value violates unique constraint" "$batch_dir/stream_err.log"; then
            echo "  Engangsbeløp batch ${batch_num}/${total_batches} hit a key conflict during stream; falling back to merge..." >&2
            rm -rf "$batch_dir"
            mkdir -p "$batch_dir"
        else
            cat "$batch_dir/stream_err.log" >&2
            rm -rf "$batch_dir"
            return 1
        fi
    fi

    mkfifo "$batch_dir/engangsbelop.fifo"

    cat > "$batch_dir/export.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL max_parallel_workers_per_gather = 0;
SET LOCAL work_mem = '16MB';

\copy (SELECT e.engangsbeløpsid, e.type, e.sak, e.skyldner, e.kravhaver, e.mottaker, e.vedtaksid, e.gyldig_fra, e.gyldig_til, e.gjort_ugyldig_av_vedtaksid, e.beløp, e.betalt_beløp, e.valutakode, e.resultatkode, e.innkreving, e.referanse, e.opprettet_av, e.opprettet_tidspunkt, e.endret_av, e.endret_tidspunkt FROM engangsbeløp e WHERE ${eb_where}) TO '$batch_dir/engangsbelop.fifo' WITH (FORMAT csv)

ROLLBACK;
EOF

    cat > "$batch_dir/import.sql" <<EOF
BEGIN;
SET LOCAL synchronous_commit = off;
SET LOCAL work_mem = '64MB';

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

CREATE TEMP TABLE _stg_engangsbelop (
    old_id integer,
    type varchar(50),
    sak varchar(20),
    skyldner varchar(20),
    kravhaver varchar(20),
    mottaker varchar(20),
    vedtaksid integer,
    gyldig_fra timestamp,
    gyldig_til timestamp,
    gjort_ugyldig_av_vedtaksid integer,
    beløp double precision,
    betalt_beløp double precision,
    valutakode varchar(10),
    resultatkode varchar(255),
    innkreving varchar(20),
    referanse text,
    opprettet_av varchar(50),
    opprettet_tidspunkt timestamp,
    endret_av varchar(50),
    endret_tidspunkt timestamp
) ON COMMIT DROP;

\copy _stg_engangsbelop FROM '$batch_dir/engangsbelop.fifo' WITH (FORMAT csv)

CREATE TEMP TABLE _inserted_engangsbelop (engangsbeløpsid integer) ON COMMIT DROP;
EOF

    if [[ "$DELETE_EXISTING" == "true" && "$DRY_RUN" == "true" && -n "$SAK" ]]; then
        cat >> "$batch_dir/import.sql" <<EOF
DELETE FROM engangsbeløp WHERE sak = '${SAK}';
EOF
    fi

    if [[ "$TARGET_IS_EMPTY" == "true" ]]; then
        cat >> "$batch_dir/import.sql" <<EOF
WITH ins AS (
    INSERT INTO engangsbeløp (
        engangsbeløpsid, type, sak, skyldner, kravhaver, mottaker, vedtaksid,
        gyldig_fra, gyldig_til, gjort_ugyldig_av_vedtaksid,
        beløp, betalt_beløp, valutakode, resultatkode, innkreving, referanse,
        opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt
    )
    SELECT
        e.old_id, e.type, e.sak, e.skyldner, e.kravhaver, e.mottaker, e.vedtaksid,
        e.gyldig_fra, e.gyldig_til, e.gjort_ugyldig_av_vedtaksid,
        e.beløp, e.betalt_beløp, e.valutakode, e.resultatkode, e.innkreving, e.referanse,
        e.opprettet_av, e.opprettet_tidspunkt, e.endret_av, e.endret_tidspunkt
    FROM _stg_engangsbelop e
    ON CONFLICT DO NOTHING
    RETURNING engangsbeløpsid
)
INSERT INTO _inserted_engangsbelop SELECT engangsbeløpsid FROM ins;
EOF
    else
        cat >> "$batch_dir/import.sql" <<EOF
WITH ins AS (
    INSERT INTO engangsbeløp (
        type, sak, skyldner, kravhaver, mottaker, vedtaksid,
        gyldig_fra, gyldig_til, gjort_ugyldig_av_vedtaksid,
        beløp, betalt_beløp, valutakode, resultatkode, innkreving, referanse,
        opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt
    )
    SELECT
        e.type, e.sak, e.skyldner, e.kravhaver, e.mottaker, e.vedtaksid,
        e.gyldig_fra, e.gyldig_til, e.gjort_ugyldig_av_vedtaksid,
        e.beløp, e.betalt_beløp, e.valutakode, e.resultatkode, e.innkreving, e.referanse,
        e.opprettet_av, e.opprettet_tidspunkt, e.endret_av, e.endret_tidspunkt
    FROM _stg_engangsbelop e
    WHERE NOT EXISTS (
        SELECT 1
        FROM engangsbeløp existing
        WHERE existing.type = e.type
          AND existing.sak = e.sak
          AND existing.skyldner = e.skyldner
          AND existing.kravhaver = e.kravhaver
          AND existing.vedtaksid = e.vedtaksid
          AND existing.referanse IS NOT DISTINCT FROM e.referanse
    )
    ORDER BY e.old_id
    RETURNING engangsbeløpsid
)
INSERT INTO _inserted_engangsbelop SELECT engangsbeløpsid FROM ins;
EOF
    fi

    cat >> "$batch_dir/import.sql" <<EOF

\copy (SELECT 0, 0, 0, 0, 0, (SELECT COUNT(*) FROM _stg_engangsbelop), (SELECT COUNT(*) FROM _inserted_engangsbelop)) TO '$TMPDIR/stats_eb_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF

    run_fifo_stream_pair "$SOURCE_URL" "$batch_dir/export.sql" "$TARGET_URL" "$batch_dir/import.sql"
    rm -rf "$batch_dir"
    progress_write_meta "$meta_file" "active" "$batch_num" "$((SECONDS - t_start))" "[merge] (${batch_count} rows)"
}

# Step 2: Plan batches and stream export -> import in parallel
echo ""
echo "[1/2] Planning batches from source '${SOURCE_DB_NAME}' (batch size ${BATCH_SIZE}, jobs ${JOBS})..."

STONAD_BATCH_TOTAL=0
EB_BATCH_TOTAL=0

if [[ "$COPY_ALL" == "true" ]]; then
    IFS=$'\t' read -r SRC_HAS_ST SRC_MIN_ST SRC_MAX_ST <<< "$(psql_source -Atq -F $'\t' -c "
        SELECT
            CASE WHEN EXISTS (SELECT 1 FROM stønad LIMIT 1) THEN 1 ELSE 0 END,
            COALESCE(MIN(stønadsid), 0),
            COALESCE(MAX(stønadsid), 0)
        FROM stønad;
    ")"
    generate_id_range_batches "$SRC_HAS_ST" "$SRC_MIN_ST" "$SRC_MAX_ST" "$BATCH_SIZE" "$TMPDIR/stonad_ranges.tsv"

    IFS=$'\t' read -r SRC_HAS_EB SRC_MIN_EB SRC_MAX_EB <<< "$(psql_source -Atq -F $'\t' -c "
        SELECT
            CASE WHEN EXISTS (SELECT 1 FROM engangsbeløp LIMIT 1) THEN 1 ELSE 0 END,
            COALESCE(MIN(engangsbeløpsid), 0),
            COALESCE(MAX(engangsbeløpsid), 0)
        FROM engangsbeløp;
    ")"
    generate_id_range_batches "$SRC_HAS_EB" "$SRC_MIN_EB" "$SRC_MAX_EB" "$BATCH_SIZE" "$TMPDIR/eb_ranges.tsv"

    STONAD_BATCH_TOTAL="$(wc -l < "$TMPDIR/stonad_ranges.tsv" | tr -d ' ')"
    EB_BATCH_TOTAL="$(wc -l < "$TMPDIR/eb_ranges.tsv" | tr -d ' ')"
    STONAD_COUNT="$((STONAD_BATCH_TOTAL > 0 ? (SRC_MAX_ST - SRC_MIN_ST + 1) : 0))"
    EB_COUNT="$((EB_BATCH_TOTAL > 0 ? (SRC_MAX_EB - SRC_MIN_EB + 1) : 0))"
else
    psql_source -Atq -c "
        SELECT s.stønadsid
        FROM stønad s
        WHERE ${SAK_FILTER_S}s.opprettet_tidspunkt <= ${CUTOFF_SQL}
          AND EXISTS (SELECT 1 FROM periode p WHERE p.stønadsid = s.stønadsid AND p.gyldig_fra <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER})
        ORDER BY s.stønadsid;
    " > "$TMPDIR/eligible_stonad_ids.txt"

    psql_source -Atq -c "
        SELECT e.engangsbeløpsid
        FROM engangsbeløp e
        WHERE ${SAK_FILTER_E}e.opprettet_tidspunkt <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER}
        ORDER BY e.engangsbeløpsid;
    " > "$TMPDIR/eligible_engangsbelop_ids.txt"

    STONAD_COUNT="$(wc -l < "$TMPDIR/eligible_stonad_ids.txt" | tr -d ' ')"
    EB_COUNT="$(wc -l < "$TMPDIR/eligible_engangsbelop_ids.txt" | tr -d ' ')"
fi

if [[ "$DELETE_EXISTING" == "true" && -n "$SAK" ]]; then
    echo ""
    if [[ "$DRY_RUN" == "true" ]]; then
        echo "Simulating delete of existing target rows for sak=${SAK} in '${TARGET_DB_NAME}' (dry run)..."
    else
        echo "Deleting existing target rows for sak=${SAK} in '${TARGET_DB_NAME}'..."
    fi
    cat > "$TMPDIR/delete_existing.sql" <<EOF
BEGIN;
DO \$\$
DECLARE
    db_name text := current_database();
    del_periode integer := 0;
    del_stonad integer := 0;
    del_eb integer := 0;
BEGIN
    IF db_name ILIKE '%prod%' THEN
        RAISE EXCEPTION 'SAFETY ABORT: Connected to production database (%).', db_name;
    END IF;
    IF db_name !~ '^(${ALLOWED_TARGET_DBS})\$' THEN
        RAISE EXCEPTION 'SAFETY ABORT: Expected database matching %, got %.', '${ALLOWED_TARGET_DBS}', db_name;
    END IF;
    DELETE FROM periode WHERE stønadsid IN (SELECT stønadsid FROM stønad WHERE sak = '${SAK}');
    GET DIAGNOSTICS del_periode = ROW_COUNT;
    DELETE FROM stønad WHERE sak = '${SAK}';
    GET DIAGNOSTICS del_stonad = ROW_COUNT;
    DELETE FROM engangsbeløp WHERE sak = '${SAK}';
    GET DIAGNOSTICS del_eb = ROW_COUNT;
    CREATE TEMP TABLE _del_counts (p integer, s integer, e integer) ON COMMIT DROP;
    INSERT INTO _del_counts VALUES (del_periode, del_stonad, del_eb);
END \$\$;
\copy (SELECT p, s, e FROM _del_counts) TO '$TMPDIR/del_counts.tsv' WITH (FORMAT text)
${END_TX}
EOF
    psql_target -q -f "$TMPDIR/delete_existing.sql"
    IFS=$'\t' read -r DEL_PERIODE DEL_STONAD DEL_EB < "$TMPDIR/del_counts.tsv"
    if [[ "$DRY_RUN" == "true" ]]; then
        echo "  Would delete: ${DEL_STONAD} stønad, ${DEL_PERIODE} periode, ${DEL_EB} engangsbeløp (rolled back)."
    else
        echo "  Deleted: ${DEL_STONAD} stønad, ${DEL_PERIODE} periode, ${DEL_EB} engangsbeløp."
    fi
fi

if [[ "$STONAD_COUNT" -eq 0 && "$EB_COUNT" -eq 0 ]]; then
    echo "No eligible stønad or engangsbeløp rows found (${MODE_DISPLAY}). Nothing inserted into $TARGET_DB_NAME."
    exit 0
fi

echo ""
echo "[2/2] Copying ${STONAD_COUNT} stønad + ${EB_COUNT} engangsbeløp into '${TARGET_DB_NAME}' (${JOBS} parallel worker(s))..."

if [[ "$COPY_ALL" == "true" ]]; then
    if [[ "$STONAD_BATCH_TOTAL" -gt 0 ]]; then
        worker_pool_init "$JOBS"
        progress_init "$STONAD_BATCH_TOTAL" "stønad "
        while IFS=$'\t' read -r batch_num first_id last_id batch_count; do
            worker_pool_wait_for_slot
            process_stonad_batch "$batch_num" "$STONAD_BATCH_TOTAL" "$batch_count" "range" "$first_id" "$last_id" &
            worker_pool_register "$!" "$TMPDIR/meta_st_${batch_num}.tsv"
        done < "$TMPDIR/stonad_ranges.tsv"
        worker_pool_wait_all
    fi
    if [[ "$EB_BATCH_TOTAL" -gt 0 ]]; then
        worker_pool_init "$JOBS"
        progress_init "$EB_BATCH_TOTAL" "engangsbeløp "
        while IFS=$'\t' read -r batch_num first_id last_id batch_count; do
            worker_pool_wait_for_slot
            process_engangsbelop_batch "$batch_num" "$EB_BATCH_TOTAL" "$batch_count" "range" "$first_id" "$last_id" &
            worker_pool_register "$!" "$TMPDIR/meta_eb_${batch_num}.tsv"
        done < "$TMPDIR/eb_ranges.tsv"
        worker_pool_wait_all
    fi
else
    if [[ "$STONAD_COUNT" -gt 0 ]]; then
        split_ids_into_batches "$TMPDIR/eligible_stonad_ids.txt" "$BATCH_SIZE" "$TMPDIR/stonad_batch"
        BATCH_FILES=("$TMPDIR"/stonad_batch_*.ids)
        STONAD_BATCH_TOTAL="${#BATCH_FILES[@]}"
        worker_pool_init "$JOBS"
        progress_init "$STONAD_BATCH_TOTAL" "stønad "
        BATCH_NUM=0
        for batch_file in "${BATCH_FILES[@]}"; do
            BATCH_NUM=$((BATCH_NUM + 1))
            BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
            BATCH_IDS="$(join_ids_csv "$batch_file")"
            worker_pool_wait_for_slot
            process_stonad_batch "$BATCH_NUM" "$STONAD_BATCH_TOTAL" "$BATCH_COUNT" "ids" "$BATCH_IDS" "" &
            worker_pool_register "$!" "$TMPDIR/meta_st_${BATCH_NUM}.tsv"
        done
        worker_pool_wait_all
    fi
    if [[ "$EB_COUNT" -gt 0 ]]; then
        split_ids_into_batches "$TMPDIR/eligible_engangsbelop_ids.txt" "$BATCH_SIZE" "$TMPDIR/eb_batch"
        BATCH_FILES=("$TMPDIR"/eb_batch_*.ids)
        EB_BATCH_TOTAL="${#BATCH_FILES[@]}"
        worker_pool_init "$JOBS"
        progress_init "$EB_BATCH_TOTAL" "engangsbeløp "
        BATCH_NUM=0
        for batch_file in "${BATCH_FILES[@]}"; do
            BATCH_NUM=$((BATCH_NUM + 1))
            BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
            BATCH_IDS="$(join_ids_csv "$batch_file")"
            worker_pool_wait_for_slot
            process_engangsbelop_batch "$BATCH_NUM" "$EB_BATCH_TOTAL" "$BATCH_COUNT" "ids" "$BATCH_IDS" "" &
            worker_pool_register "$!" "$TMPDIR/meta_eb_${BATCH_NUM}.tsv"
        done
        worker_pool_wait_all
    fi
fi

if [[ "$DRY_RUN" != "true" ]]; then
    echo "  Syncing target sequences..."
    psql_target -q -c "
        DO \$\$
        DECLARE
            seq text;
        BEGIN
            seq := pg_get_serial_sequence('stønad', 'stønadsid');
            IF seq IS NOT NULL THEN
                PERFORM setval(seq, COALESCE((SELECT MAX(stønadsid) FROM stønad), 1), (SELECT EXISTS (SELECT 1 FROM stønad)));
            END IF;
            seq := pg_get_serial_sequence('periode', 'periodeid');
            IF seq IS NOT NULL THEN
                PERFORM setval(seq, COALESCE((SELECT MAX(periodeid) FROM periode), 1), (SELECT EXISTS (SELECT 1 FROM periode)));
            END IF;
            seq := pg_get_serial_sequence('engangsbeløp', 'engangsbeløpsid');
            IF seq IS NOT NULL THEN
                PERFORM setval(seq, COALESCE((SELECT MAX(engangsbeløpsid) FROM engangsbeløp), 1), (SELECT EXISTS (SELECT 1 FROM engangsbeløp)));
            END IF;
        END \$\$;
    "
fi

SUMMARY_LINE="$(awk -F'\t' '{for(i=1;i<=7;i++) s[i]+=$i} END {printf "%d\t%d\t%d\t%d\t%d\t%d\t%d\n", s[1],s[2],s[3],s[4],s[5],s[6],s[7]}' "$TMPDIR"/stats_*.tsv)"
IFS=$'\t' read -r TOT_STG_ST TOT_INS_ST TOT_REU_ST TOT_STG_P TOT_INS_P TOT_STG_EB TOT_INS_EB <<< "$SUMMARY_LINE"

echo ""
echo "  Summary:"
echo "    stønad:       staged=${TOT_STG_ST}, inserted=${TOT_INS_ST}, reused_existing=${TOT_REU_ST}"
echo "    periode:      staged=${TOT_STG_P}, inserted=${TOT_INS_P}"
echo "    engangsbeløp: staged=${TOT_STG_EB}, inserted=${TOT_INS_EB}"

if [[ "$TOT_REU_ST" -gt 0 || "$TOT_STG_P" -gt "$TOT_INS_P" || "$TOT_STG_EB" -gt "$TOT_INS_EB" ]]; then
    echo ""
    echo "NOTE: Some rows already existed in '${TARGET_DB_NAME}' and were skipped/reused."
    echo "      If you want a clean copy into target, truncate target first:"
    echo "      ${TRUNCATE_HINT}"
fi

if [[ "$DRY_RUN" == "true" ]]; then
    echo "DRY RUN complete. No changes were committed to $TARGET_DB_NAME."
else
    echo "Copy complete. Committed to $TARGET_DB_NAME."
fi
