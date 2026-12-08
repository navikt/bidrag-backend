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
  copy-belopshistorikk-prod-to-q1.sh (--sak <saksnummer> | --all) [options]
  copy-belopshistorikk-prod-to-q1.sh --print-proxy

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
  --skip-enhet-check             Skip enhet 2103/4883 verification against bidrag-vedtak
  --batch-size <n>               Number of stønad/engangsbeløp rows per export batch (default: 5000)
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
  ./scripts/copy-belopshistorikk-prod-to-q1.sh --sak 1234567 \
    --source-url "postgresql://localhost:5562/bidrag-belopshistorikk-prod?user=fornavn.etternavn@nav.no" \
    --target-url "postgresql://localhost:5563/bidrag-belopshistorikk-q1?user=fornavn.etternavn@nav.no" \
    --vedtak-source-url "postgresql://localhost:5552/bidrag-vedtak-prod?user=fornavn.etternavn@nav.no" \
    --dry-run

  # Any source -> local Docker Postgres (different user/password):
  PGPASSWORD=admin ./scripts/copy-belopshistorikk-prod-to-q1.sh --sak 1234567 --skip-enhet-check \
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
trap 'rm -rf "$TMPDIR"' EXIT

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

# Step 2: Export from source bidrag-belopshistorikk in batched REPEATABLE READ + READ ONLY transactions
echo ""
echo "[1/2] Exporting from source '${SOURCE_DB_NAME}' (read-only, batch size ${BATCH_SIZE})..."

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

if [[ "$STONAD_COUNT" -eq 0 && "$EB_COUNT" -eq 0 ]]; then
    echo "No eligible stønad or engangsbeløp rows found (${MODE_DISPLAY}). Nothing written to $TARGET_DB_NAME."
    exit 0
fi

: > "$TMPDIR/stonad.csv"
: > "$TMPDIR/periode.csv"
: > "$TMPDIR/engangsbelop.csv"

if [[ "$STONAD_COUNT" -gt 0 ]]; then
    split_ids_into_batches "$TMPDIR/eligible_stonad_ids.txt" "$BATCH_SIZE" "$TMPDIR/stonad_batch"
    BATCH_FILES=("$TMPDIR"/stonad_batch_*.ids)
    TOTAL_BATCHES="${#BATCH_FILES[@]}"
    BATCH_NUM=0
    for batch_file in "${BATCH_FILES[@]}"; do
        BATCH_NUM=$((BATCH_NUM + 1))
        BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
        BATCH_IDS="$(join_ids_csv "$batch_file")"
        IS_FIRST_BATCH="false"
        [[ "$BATCH_NUM" -eq 1 ]] && IS_FIRST_BATCH="true"
        echo "  Stønad/periode batch ${BATCH_NUM}/${TOTAL_BATCHES} (${BATCH_COUNT} stønad)..."
        cat > "$TMPDIR/export_source.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

\copy (SELECT s.stønadsid, s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker, s.neste_indeksreguleringsår, s.innkreving, s.opprettet_av, s.opprettet_tidspunkt, s.endret_av, s.endret_tidspunkt FROM stønad s WHERE s.stønadsid IN (${BATCH_IDS})) TO '$TMPDIR/batch_stonad.csv' WITH (FORMAT csv)
\copy (SELECT p.periodeid, p.fom, p.til, p.stønadsid, p.vedtaksid, p.gyldig_fra, p.gyldig_til, p.periode_gjort_ugyldig_av_vedtaksid, p.beløp, p.valutakode, p.resultatkode FROM periode p WHERE p.stønadsid IN (${BATCH_IDS}) AND p.gyldig_fra <= ${CUTOFF_SQL} ${BLOCKED_VEDTAK_FILTER}) TO '$TMPDIR/batch_periode.csv' WITH (FORMAT csv)

ROLLBACK;
EOF
        psql_source -q -f "$TMPDIR/export_source.sql"
        append_batch_csv "$TMPDIR/batch_stonad.csv" "$TMPDIR/stonad.csv" "$IS_FIRST_BATCH"
        append_batch_csv "$TMPDIR/batch_periode.csv" "$TMPDIR/periode.csv" "$IS_FIRST_BATCH"
    done
fi

if [[ "$EB_COUNT" -gt 0 ]]; then
    split_ids_into_batches "$TMPDIR/eligible_engangsbelop_ids.txt" "$BATCH_SIZE" "$TMPDIR/eb_batch"
    BATCH_FILES=("$TMPDIR"/eb_batch_*.ids)
    TOTAL_BATCHES="${#BATCH_FILES[@]}"
    BATCH_NUM=0
    for batch_file in "${BATCH_FILES[@]}"; do
        BATCH_NUM=$((BATCH_NUM + 1))
        BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
        BATCH_IDS="$(join_ids_csv "$batch_file")"
        IS_FIRST_BATCH="false"
        [[ "$BATCH_NUM" -eq 1 ]] && IS_FIRST_BATCH="true"
        echo "  Engangsbeløp batch ${BATCH_NUM}/${TOTAL_BATCHES} (${BATCH_COUNT} rows)..."
        cat > "$TMPDIR/export_source.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

\copy (SELECT e.engangsbeløpsid, e.type, e.sak, e.skyldner, e.kravhaver, e.mottaker, e.vedtaksid, e.gyldig_fra, e.gyldig_til, e.gjort_ugyldig_av_vedtaksid, e.beløp, e.betalt_beløp, e.valutakode, e.resultatkode, e.innkreving, e.referanse, e.opprettet_av, e.opprettet_tidspunkt, e.endret_av, e.endret_tidspunkt FROM engangsbeløp e WHERE e.engangsbeløpsid IN (${BATCH_IDS})) TO '$TMPDIR/batch_engangsbelop.csv' WITH (FORMAT csv)

ROLLBACK;
EOF
        psql_source -q -f "$TMPDIR/export_source.sql"
        append_batch_csv "$TMPDIR/batch_engangsbelop.csv" "$TMPDIR/engangsbelop.csv" "$IS_FIRST_BATCH"
    done
fi

# Step 3: Import into target inside a single transaction with DB-level guard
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

-- Hard safety guard inside the target database transaction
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

\echo '  Creating staging tables...'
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

\echo '  Loading exported CSV files into staging tables...'
\copy _stg_stonad FROM '$TMPDIR/stonad.csv' WITH (FORMAT csv)
\copy _stg_periode FROM '$TMPDIR/periode.csv' WITH (FORMAT csv)
\copy _stg_engangsbelop FROM '$TMPDIR/engangsbelop.csv' WITH (FORMAT csv)

-- 1. Insert stønad (or resolve existing stønadsid on UNIQUE(type, sak, skyldner, kravhaver))
\echo '  Inserting stønad...'
CREATE TEMP TABLE _map_stonad (
    old_id integer PRIMARY KEY,
    new_id integer NOT NULL,
    was_inserted boolean NOT NULL
) ON COMMIT DROP;

DO \$\$
DECLARE
    r record;
    v_id integer;
BEGIN
    FOR r IN SELECT * FROM _stg_stonad ORDER BY old_id LOOP
        INSERT INTO stønad (
            type, sak, skyldner, kravhaver, mottaker,
            neste_indeksreguleringsår, innkreving,
            opprettet_av, opprettet_tidspunkt, endret_av, endret_tidspunkt
        ) VALUES (
            r.type, r.sak, r.skyldner, r.kravhaver, r.mottaker,
            r.neste_indeksreguleringsår, r.innkreving,
            r.opprettet_av, r.opprettet_tidspunkt, r.endret_av, r.endret_tidspunkt
        )
        ON CONFLICT (type, sak, skyldner, kravhaver) DO NOTHING
        RETURNING stønadsid INTO v_id;

        IF v_id IS NOT NULL THEN
            INSERT INTO _map_stonad (old_id, new_id, was_inserted) VALUES (r.old_id, v_id, true);
        ELSE
            SELECT s.stønadsid INTO v_id
            FROM stønad s
            WHERE s.type = r.type
              AND s.sak = r.sak
              AND s.skyldner = r.skyldner
              AND s.kravhaver = r.kravhaver;
            INSERT INTO _map_stonad (old_id, new_id, was_inserted) VALUES (r.old_id, v_id, false);
        END IF;
    END LOOP;
END \$\$;

-- 2. Insert periode with remapped stønadsid, skipping duplicates (including NULL periode_gjort_ugyldig_av_vedtaksid)
\echo '  Inserting periode...'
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

-- 3. Insert engangsbeløp, skipping existing rows idempotently
\echo '  Inserting engangsbeløp...'
CREATE TEMP TABLE _inserted_engangsbelop (engangsbeløpsid integer) ON COMMIT DROP;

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

-- Summary report
\echo '  Summary:'
SELECT
    (SELECT COUNT(*) FROM _stg_stonad) AS staged_stonad,
    (SELECT COUNT(*) FROM _map_stonad WHERE was_inserted) AS inserted_stonad,
    (SELECT COUNT(*) FROM _map_stonad WHERE NOT was_inserted) AS reused_existing_stonad,
    (SELECT COUNT(*) FROM _stg_periode) AS staged_periode,
    (SELECT COUNT(*) FROM _inserted_periode) AS inserted_periode,
    (SELECT COUNT(*) FROM _stg_engangsbelop) AS staged_engangsbelop,
    (SELECT COUNT(*) FROM _inserted_engangsbelop) AS inserted_engangsbelop;

\copy (SELECT CASE WHEN (SELECT COUNT(*) FROM _map_stonad WHERE NOT was_inserted) > 0 OR (SELECT COUNT(*) FROM _stg_periode) > (SELECT COUNT(*) FROM _inserted_periode) OR (SELECT COUNT(*) FROM _stg_engangsbelop) > (SELECT COUNT(*) FROM _inserted_engangsbelop) THEN 1 ELSE 0 END) TO '$TMPDIR/has_skipped.txt'

\echo '${END_TX_MSG}'
${END_TX}
EOF

psql_target -q -f "$TMPDIR/import_target.sql"

HAS_SKIPPED="$(tr -d '[:space:]' < "$TMPDIR/has_skipped.txt" 2>/dev/null || echo 0)"
if [[ "${HAS_SKIPPED}" == "1" ]]; then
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
