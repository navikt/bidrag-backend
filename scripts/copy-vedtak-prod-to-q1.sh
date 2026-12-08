#!/usr/bin/env bash
set -euo pipefail

# Copy one vedtaksid, all vedtak for a sak, or the whole database from
# bidrag-vedtak-prod to a non-prod target database (default: bidrag-vedtak-q1).
#
# Safety guarantees:
# - Source connection runs with PGOPTIONS="-c default_transaction_read_only=on" and
#   BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY ... ROLLBACK;
#   PostgreSQL rejects any write on source, and nothing is ever committed on source.
# - Target connection displays full source/target database identity, verifies
#   current_database() and connection URL are NOT a prod database, verifies source
#   and target are distinct databases, and requires confirmation before writing.
# - Vedtak with enhetsnummer 2103 or 4883 are ignored with a warning.
# - Names (vedtak.opprettet_av_navn and person navn fields in grunnlag.innhold) are
#   deterministically masked to a two-word synthetic "Firstname Lastname".
# - Grunnlag of type 'NOTAT' are preserved (not deleted), with non-empty innhold
#   masked to 'maskert'. Other free-text begrunnelse/kommentar fields in
#   grunnlag.innhold are also masked to 'maskert' when non-empty.
# - Existing vedtaksid / unik_referanse in target are skipped (ON CONFLICT DO NOTHING).
# - Temporary export files are automatically deleted on exit.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_db-copy-common.sh
source "${SCRIPT_DIR}/_db-copy-common.sh"

TRUNCATE_HINT="TRUNCATE TABLE periodegrunnlag, stønadsendringgrunnlag, engangsbeløpgrunnlag, periode, stønadsendring, engangsbeløp, grunnlag, behandlingsreferanse, vedtak RESTART IDENTITY CASCADE;"

usage() {
    cat <<'EOF'
Usage:
  copy-vedtak-prod-to-q1.sh (--vedtaksid <id> | --sak <saksnummer> | --all) [options]
  copy-vedtak-prod-to-q1.sh --print-proxy

Required (one of):
  --vedtaksid <id>          Copy a single vedtaksid
  --sak <saksnummer>        Copy all vedtak referenced by stønadsendring.sak or engangsbeløp.sak
  --all                     Copy all eligible vedtak in the database (excluding enhet 2103/4883)

Connections (full URLs, decomposed flags, env vars, or interactive prompts):
  --source-url <url>        Source (read-only) PostgreSQL URL (env: VEDTAK_SOURCE_DB_URL)
  --target-url <url>        Target (non-prod) PostgreSQL URL (env: VEDTAK_TARGET_DB_URL)
  --source-host <host>      Source host (default: localhost)
  --source-port <port>      Source port (default: 5552)
  --source-db <name>        Source database name (default: bidrag-vedtak-prod)
  --source-user <user>      Source DB user/email (falls back to --user)
  --target-host <host>      Target host (default: localhost)
  --target-port <port>      Target port (default: 5553)
  --target-db <name>        Target database name (default: bidrag-vedtak-q1)
  --target-user <user>      Target DB user/email (falls back to --user; e.g. cloudsqliamuser for local)
  --target-password <pass>  Optional password for local target Postgres (or set PGPASSWORD)
  --user <email>            Default user/email for both source and target when per-side user is omitted
  --print-proxy             Print nais postgres proxy commands and exit

Options:
  --cutoff <date|timestamp> Only include vedtak with opprettet_tidspunkt <= cutoff (default: now).
                            Accepts YYYY-MM-DD (inclusive end of day) or YYYY-MM-DD[T| ]HH:MM[:SS].
  --batch-size <n>          Number of vedtak per export batch (default: 5000; avoids PostgreSQL temp disk exhaustion)
  --dry-run                 Run full import in target inside a transaction and ROLLBACK
  --yes                     Skip interactive target-database confirmation prompt
  --allow-target-db <name>  Override allowed target DB regex (never allows *prod*)
  -h, --help                Show this help

Notes:
  - Conflicting vedtaksid(s) in target are skipped (ON CONFLICT DO NOTHING).
  - If you want to copy all rows into a clean target database, truncate target first:
      TRUNCATE TABLE periodegrunnlag, stønadsendringgrunnlag, engangsbeløpgrunnlag, periode, stønadsendring, engangsbeløp, grunnlag, behandlingsreferanse, vedtak RESTART IDENTITY CASCADE;

Examples:
  # Cloud SQL prod -> Cloud SQL q1 (URLs):
  ./scripts/copy-vedtak-prod-to-q1.sh --sak 1234567 \
    --source-url "postgresql://localhost:5552/bidrag-vedtak-prod?user=fornavn.etternavn@nav.no" \
    --target-url "postgresql://localhost:5553/bidrag-vedtak-q1?user=fornavn.etternavn@nav.no" \
    --dry-run

  # Cloud SQL prod -> local Docker Postgres (different user/password):
  PGPASSWORD=admin ./scripts/copy-vedtak-prod-to-q1.sh --vedtaksid 123456 \
    --source-port 5552 --source-db bidrag-vedtak-prod --source-user fornavn.etternavn@nav.no \
    --target-port 5454 --target-db bidrag-vedtak-q1 --target-user cloudsqliamuser
EOF
    echo ""
    print_nais_proxy_commands "bidrag-vedtak" 5552 5553 5554
}

SOURCE_URL="${VEDTAK_SOURCE_DB_URL:-}"
TARGET_URL="${VEDTAK_TARGET_DB_URL:-}"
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
VEDTAKSID=""
SAK=""
COPY_ALL=false
CUTOFF=""
BATCH_SIZE=5000
DRY_RUN=false
AUTO_YES=false
ALLOWED_TARGET_DBS="bidrag-vedtak-q1|bidrag-vedtak-q2|bidrag-vedtak-local|bidrag-vedtak-debug|bidrag-vedtak|postgres"

while [[ $# -gt 0 ]]; do
    case "$1" in
        --vedtaksid) VEDTAKSID="${2:-}"; shift 2 ;;
        --vedtaksid=*) VEDTAKSID="${1#*=}"; shift ;;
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
        --print-proxy) print_nais_proxy_commands "bidrag-vedtak" 5552 5553 5554; exit 0 ;;
        --cutoff) CUTOFF="${2:-}"; shift 2 ;;
        --cutoff=*) CUTOFF="${1#*=}"; shift ;;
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
[[ -n "$VEDTAKSID" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ -n "$SAK" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ "$COPY_ALL" == "true" ]] && MODE_COUNT=$((MODE_COUNT + 1))

if [[ "$MODE_COUNT" -eq 0 && -t 0 ]]; then
    GUIDED_USED=true
    echo "Interactive setup for bidrag-vedtak copy:" >&2
    echo "  1) Copy by vedtaksid (--vedtaksid)" >&2
    echo "  2) Copy by saksnummer (--sak)" >&2
    echo "  3) Copy all eligible vedtak (--all)" >&2
    read -r -p "Choice [1]: " MODE_CHOICE
    MODE_CHOICE="${MODE_CHOICE:-1}"
    case "$MODE_CHOICE" in
        1)
            read -r -p "Vedtaksid: " VEDTAKSID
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

    if [[ -z "$CUTOFF" ]]; then
        read -r -p "Cutoff date YYYY-MM-DD (empty for now): " CUTOFF
    fi
    if [[ "$DRY_RUN" == "false" ]]; then
        read -r -p "Dry run (rollback without committing)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DRY_RUN=true
    fi
fi

if [[ "$MODE_COUNT" -ne 1 ]]; then
    echo "ERROR: Specify exactly one of --vedtaksid, --sak, or --all." >&2
    usage
    exit 1
fi

if [[ -n "$VEDTAKSID" && ! "$VEDTAKSID" =~ ^[0-9]+$ ]]; then
    echo "ERROR: --vedtaksid must be a positive integer." >&2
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

resolve_source_and_target_urls "bidrag-vedtak" "5552" "bidrag-vedtak-prod" "5553" "bidrag-vedtak-q1" "5554" "bidrag-vedtak-q2" "5454" "bidrag-vedtak-q1"

if [[ "$GUIDED_USED" == "true" ]]; then
    REUSABLE_ARGS=()
    if [[ -n "$VEDTAKSID" ]]; then
        REUSABLE_ARGS+=(--vedtaksid "$VEDTAKSID")
    elif [[ -n "$SAK" ]]; then
        REUSABLE_ARGS+=(--sak "$SAK")
    else
        REUSABLE_ARGS+=(--all)
    fi
    [[ -n "$CUTOFF" ]] && REUSABLE_ARGS+=(--cutoff "$CUTOFF")
    [[ -n "$SOURCE_URL" ]] && REUSABLE_ARGS+=(--source-url "$(sanitize_db_url "$SOURCE_URL")")
    [[ -n "$TARGET_URL" ]] && REUSABLE_ARGS+=(--target-url "$(sanitize_db_url "$TARGET_URL")")
    [[ "$DRY_RUN" == "true" ]] && REUSABLE_ARGS+=(--dry-run)
    [[ "$AUTO_YES" == "true" ]] && REUSABLE_ARGS+=(--yes)
    finish_guided_setup "$0" "${REUSABLE_ARGS[@]}"
fi

if [[ -z "$SOURCE_URL" || -z "$TARGET_URL" ]]; then
    echo "ERROR: Both source and target database connections must be provided (--source-url/--target-url, port/db/user flags, or VEDTAK_SOURCE_DB_URL/VEDTAK_TARGET_DB_URL)." >&2
    echo "" >&2
    print_nais_proxy_commands "bidrag-vedtak" 5552 5553 5554 >&2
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

# Helper: always execute against source in strict read-only mode
psql_source() {
    psql_readonly_exec "$SOURCE_URL" "$@"
}

# Helper: execute against target (supports optional TARGET_PASSWORD for local Postgres)
psql_target() {
    psql_target_exec "$TARGET_URL" "$@"
}

# Verify source and target database identities up front (source is always read-only)
ensure_target_password "$TARGET_URL"
SOURCE_INFO="$(query_db_identity readonly "$SOURCE_URL" "bidrag-vedtak")"
TARGET_INFO="$(query_db_identity target "$TARGET_URL" "bidrag-vedtak")"

IFS=$'\t' read -r SOURCE_DB_NAME SOURCE_DB_USER SOURCE_DB_ADDR SOURCE_DB_PORT SOURCE_IN_RECOVERY <<< "$SOURCE_INFO"
IFS=$'\t' read -r TARGET_DB_NAME TARGET_DB_USER TARGET_DB_ADDR TARGET_DB_PORT TARGET_IN_RECOVERY <<< "$TARGET_INFO"

SOURCE_SYS_ID="$(query_system_identifier readonly "$SOURCE_URL")"
TARGET_SYS_ID="$(query_system_identifier target "$TARGET_URL")"

if [[ -n "$VEDTAKSID" ]]; then
    MODE_DISPLAY="vedtaksid=${VEDTAKSID}"
elif [[ -n "$SAK" ]]; then
    MODE_DISPLAY="sak=${SAK}"
else
    MODE_DISPLAY="ALL eligible vedtak (whole database)"
fi

echo "================================================================================"
echo "Source (READ-ONLY): db=${SOURCE_DB_NAME} user=${SOURCE_DB_USER} server=${SOURCE_DB_ADDR}:${SOURCE_DB_PORT} url=$(sanitize_db_url "$SOURCE_URL")"
echo "Target (WRITE):     db=${TARGET_DB_NAME} user=${TARGET_DB_USER} server=${TARGET_DB_ADDR}:${TARGET_DB_PORT} url=$(sanitize_db_url "$TARGET_URL")"
echo "Mode:               ${MODE_DISPLAY}"
echo "Cutoff (opprettet): ${CUTOFF_DISPLAY}"
echo "Dry run:            ${DRY_RUN}"
echo "================================================================================"

if command -v kubectl >/dev/null 2>&1; then
    KUBE_CTX="$(kubectl config current-context 2>/dev/null || true)"
    if [[ -n "$KUBE_CTX" ]]; then
        echo "kubectl context:    ${KUBE_CTX}"
        if [[ "$(to_lower "$KUBE_CTX")" == *prod* ]]; then
            echo "WARNING: Current kubectl context '${KUBE_CTX}' is a PROD cluster. Double-check that Target (${TARGET_DB_NAME} @ $(sanitize_db_url "$TARGET_URL")) is NOT a prod tunnel!" >&2
        fi
    fi
fi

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

if [[ "$DRY_RUN" == "false" && "$AUTO_YES" == "false" && -t 0 ]]; then
    echo ""
    echo "About to COPY & MODIFY target database: ${TARGET_DB_NAME} ($(sanitize_db_url "$TARGET_URL"))"
    echo "Source database (${SOURCE_DB_NAME}) is STRICTLY READ-ONLY and will NOT be modified."
fi
confirm_target_write "$TARGET_DB_NAME" "$DRY_RUN" "$AUTO_YES"

# Build the candidate vedtaksid filter (single-line so psql \copy meta-commands stay on one line)
if [[ -n "$VEDTAKSID" ]]; then
    CANDIDATE_CTE="candidate_vedtak AS (SELECT v.vedtaksid, TRIM(COALESCE(v.enhetsnummer, '')) AS enhet FROM vedtak v WHERE v.vedtaksid = ${VEDTAKSID} AND v.opprettet_tidspunkt <= ${CUTOFF_SQL})"
elif [[ -n "$SAK" ]]; then
    CANDIDATE_CTE="candidate_vedtak AS (SELECT DISTINCT v.vedtaksid, TRIM(COALESCE(v.enhetsnummer, '')) AS enhet FROM vedtak v WHERE v.opprettet_tidspunkt <= ${CUTOFF_SQL} AND v.vedtaksid IN (SELECT s.vedtaksid FROM stønadsendring s WHERE s.sak = '${SAK}' UNION SELECT e.vedtaksid FROM engangsbeløp e WHERE e.sak = '${SAK}'))"
else
    CANDIDATE_CTE="candidate_vedtak AS (SELECT v.vedtaksid, TRIM(COALESCE(v.enhetsnummer, '')) AS enhet FROM vedtak v WHERE v.opprettet_tidspunkt <= ${CUTOFF_SQL})"
fi

# Step 1: Check for blocked enheter (2103, 4883) and report warnings
echo "Checking for restricted enhetsnummer (2103 / 4883)..."
BLOCKED_COUNT="$(psql_source -Atq -c "
    WITH ${CANDIDATE_CTE}
    SELECT COUNT(*)
    FROM candidate_vedtak
    WHERE enhet IN (${BLOCKED_ENHETER});
")"

if [[ "$BLOCKED_COUNT" -gt 0 ]]; then
    echo "WARNING: Ignoring ${BLOCKED_COUNT} vedtak with restricted enhetsnummer (2103 / 4883):" >&2
    BLOCKED_SAMPLE="$(psql_source -Atq -F $'\t' -c "
        WITH ${CANDIDATE_CTE}
        SELECT vedtaksid, enhet
        FROM candidate_vedtak
        WHERE enhet IN (${BLOCKED_ENHETER})
        ORDER BY vedtaksid
        LIMIT 20;
    ")"
    while IFS=$'\t' read -r b_id b_enhet; do
        [[ -z "$b_id" ]] && continue
        echo "  WARNING: Skipped vedtaksid=${b_id} (enhetsnummer=${b_enhet})" >&2
    done <<< "$BLOCKED_SAMPLE"
    if [[ "$BLOCKED_COUNT" -gt 20 ]]; then
        echo "  WARNING: ... and $((BLOCKED_COUNT - 20)) more restricted vedtak skipped." >&2
    fi
fi

psql_source -Atq -c "
    WITH ${CANDIDATE_CTE}
    SELECT vedtaksid
    FROM candidate_vedtak
    WHERE enhet NOT IN (${BLOCKED_ENHETER})
    ORDER BY vedtaksid;
" > "$TMPDIR/eligible_vedtaksids.txt"

ALLOWED_COUNT="$(wc -l < "$TMPDIR/eligible_vedtaksids.txt" | tr -d ' ')"

if [[ "$ALLOWED_COUNT" -eq 0 ]]; then
    echo "No eligible vedtak found to copy (after excluding enhet 2103/4883). Nothing written to $TARGET_DB_NAME."
    exit 0
fi

split_ids_into_batches "$TMPDIR/eligible_vedtaksids.txt" "$BATCH_SIZE" "$TMPDIR/vedtak_batch"
BATCH_FILES=("$TMPDIR"/vedtak_batch_*.ids)
TOTAL_BATCHES="${#BATCH_FILES[@]}"

echo ""
echo "[1/2] Exporting ${ALLOWED_COUNT} eligible vedtak from source '${SOURCE_DB_NAME}' (read-only, ${TOTAL_BATCHES} batch(es) of up to ${BATCH_SIZE})..."

VEDTAK_TABLES=(
    vedtak
    stonadsendring
    periode
    grunnlag
    engangsbelop
    behandlingsreferanse
    periodegrunnlag
    stonadsendringgrunnlag
    engangsbelopgrunnlag
)

BATCH_NUM=0
for batch_file in "${BATCH_FILES[@]}"; do
    BATCH_NUM=$((BATCH_NUM + 1))
    BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
    BATCH_FIRST="$(head -n 1 "$batch_file")"
    BATCH_LAST="$(tail -n 1 "$batch_file")"
    BATCH_IDS="$(join_ids_csv "$batch_file")"
    IS_FIRST_BATCH="false"
    [[ "$BATCH_NUM" -eq 1 ]] && IS_FIRST_BATCH="true"

    echo "  Batch ${BATCH_NUM}/${TOTAL_BATCHES} (${BATCH_COUNT} vedtak: vedtaksid ${BATCH_FIRST}..${BATCH_LAST})..."

    cat > "$TMPDIR/export_source.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

\copy (SELECT v.vedtaksid, v.kilde, v.type, v.opprettet_av, v.opprettet_av_navn, v.kildeapplikasjon, v.vedtakstidspunkt, v.unik_referanse, v.enhetsnummer, v.innkreving_utsatt_til_dato, v.fastsatt_i_land, v.opprettet_tidspunkt FROM vedtak v WHERE v.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_vedtak.csv' WITH (FORMAT csv)
\copy (SELECT s.stønadsendringsid, s.vedtaksid, s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker, s.første_indeksreguleringsår, s.innkreving, s.beslutning, s.omgjør_vedtak_id, s.ekstern_referanse, s.siste_vedtaksid FROM stønadsendring s WHERE s.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_stonadsendring.csv' WITH (FORMAT csv)
\copy (SELECT p.periodeid, p.stønadsendringsid, p.fom, p.til, p.beløp, p.valutakode, p.resultatkode, p.delytelse_id FROM periode p JOIN stønadsendring s ON s.stønadsendringsid = p.stønadsendringsid WHERE s.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_periode.csv' WITH (FORMAT csv)
\copy (SELECT g.grunnlagsid, g.vedtaksid, g.referanse, g.type, g.innhold, g.gjelder_referanse, g.gjelder_barn_referanse, g.grunnlagsreferanse_liste FROM grunnlag g WHERE g.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_grunnlag.csv' WITH (FORMAT csv)
\copy (SELECT eb.engangsbeløpsid, eb.vedtaksid, eb.type, eb.sak, eb.skyldner, eb.kravhaver, eb.mottaker, eb.beløp, eb.betalt_beløp, eb.valutakode, eb.resultatkode, eb.innkreving, eb.beslutning, eb.omgjør_vedtak_id, eb.referanse, eb.delytelse_id, eb.ekstern_referanse FROM engangsbeløp eb WHERE eb.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_engangsbelop.csv' WITH (FORMAT csv)
\copy (SELECT b.behandlingsreferanseid, b.vedtaksid, b.kilde, b.referanse FROM behandlingsreferanse b WHERE b.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_behandlingsreferanse.csv' WITH (FORMAT csv)
\copy (SELECT pg.periodeid, pg.grunnlagsid FROM periodegrunnlag pg JOIN periode p ON p.periodeid = pg.periodeid JOIN stønadsendring s ON s.stønadsendringsid = p.stønadsendringsid WHERE s.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_periodegrunnlag.csv' WITH (FORMAT csv)
\copy (SELECT sg.stønadsendringsid, sg.grunnlagsid FROM stønadsendringgrunnlag sg JOIN stønadsendring s ON s.stønadsendringsid = sg.stønadsendringsid WHERE s.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_stonadsendringgrunnlag.csv' WITH (FORMAT csv)
\copy (SELECT eg.engangsbeløpsid, eg.grunnlagsid FROM engangsbeløpgrunnlag eg JOIN engangsbeløp eb ON eb.engangsbeløpsid = eg.engangsbeløpsid WHERE eb.vedtaksid IN (${BATCH_IDS})) TO '$TMPDIR/batch_engangsbelopgrunnlag.csv' WITH (FORMAT csv)

ROLLBACK;
EOF

    psql_source -q -f "$TMPDIR/export_source.sql"

    for tbl in "${VEDTAK_TABLES[@]}"; do
        append_batch_csv "$TMPDIR/batch_${tbl}.csv" "$TMPDIR/${tbl}.csv" "$IS_FIRST_BATCH"
    done
done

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

-- Staging tables
\echo '  Creating staging tables...'
CREATE TEMP TABLE _stg_vedtak (
    vedtaksid integer,
    kilde varchar(20),
    type varchar(50),
    opprettet_av text,
    opprettet_av_navn varchar(255),
    kildeapplikasjon text,
    vedtakstidspunkt timestamp,
    unik_referanse text,
    enhetsnummer text,
    innkreving_utsatt_til_dato date,
    fastsatt_i_land varchar(255),
    opprettet_tidspunkt timestamp
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_stonadsendring (
    old_id integer,
    vedtaksid integer,
    type varchar(20),
    sak varchar(20),
    skyldner varchar(20),
    kravhaver varchar(20),
    mottaker varchar(20),
    første_indeksreguleringsår integer,
    innkreving varchar(50),
    beslutning varchar(50),
    omgjør_vedtak_id integer,
    ekstern_referanse varchar(20),
    siste_vedtaksid integer
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_periode (
    old_id integer,
    old_stonadsendringsid integer,
    fom date,
    til date,
    beløp double precision,
    valutakode varchar(10),
    resultatkode varchar(255),
    delytelse_id varchar(32)
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_grunnlag (
    old_id integer,
    vedtaksid integer,
    referanse text,
    type text,
    innhold jsonb,
    gjelder_referanse text,
    gjelder_barn_referanse text,
    grunnlagsreferanse_liste text[]
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_engangsbelop (
    old_id integer,
    vedtaksid integer,
    type varchar(50),
    sak varchar(20),
    skyldner varchar(20),
    kravhaver varchar(20),
    mottaker varchar(20),
    beløp double precision,
    betalt_beløp numeric,
    valutakode varchar(10),
    resultatkode varchar(255),
    innkreving varchar(20),
    beslutning varchar(50),
    omgjør_vedtak_id integer,
    referanse text,
    delytelse_id varchar(32),
    ekstern_referanse varchar(20)
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_behandlingsreferanse (
    old_id integer,
    vedtaksid integer,
    kilde text,
    referanse text
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_periodegrunnlag (
    old_periodeid integer,
    old_grunnlagsid integer
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_stonadsendringgrunnlag (
    old_stonadsendringsid integer,
    old_grunnlagsid integer
) ON COMMIT DROP;

CREATE TEMP TABLE _stg_engangsbelopgrunnlag (
    old_engangsbelopsid integer,
    old_grunnlagsid integer
) ON COMMIT DROP;

\echo '  Loading exported CSV files into staging tables...'
\copy _stg_vedtak FROM '$TMPDIR/vedtak.csv' WITH (FORMAT csv)
\copy _stg_stonadsendring FROM '$TMPDIR/stonadsendring.csv' WITH (FORMAT csv)
\copy _stg_periode FROM '$TMPDIR/periode.csv' WITH (FORMAT csv)
\copy _stg_grunnlag FROM '$TMPDIR/grunnlag.csv' WITH (FORMAT csv)
\copy _stg_engangsbelop FROM '$TMPDIR/engangsbelop.csv' WITH (FORMAT csv)
\copy _stg_behandlingsreferanse FROM '$TMPDIR/behandlingsreferanse.csv' WITH (FORMAT csv)
\copy _stg_periodegrunnlag FROM '$TMPDIR/periodegrunnlag.csv' WITH (FORMAT csv)
\copy _stg_stonadsendringgrunnlag FROM '$TMPDIR/stonadsendringgrunnlag.csv' WITH (FORMAT csv)
\copy _stg_engangsbelopgrunnlag FROM '$TMPDIR/engangsbelopgrunnlag.csv' WITH (FORMAT csv)

-- Defense-in-depth: double-check staging contains no restricted enhet
DELETE FROM _stg_vedtak WHERE TRIM(COALESCE(enhetsnummer, '')) IN (${BLOCKED_ENHETER});

-- Session-scoped masking helpers (live in pg_temp only; never touch source or target public schema)
CREATE OR REPLACE FUNCTION pg_temp._mask_name(input text) RETURNS text
LANGUAGE plpgsql IMMUTABLE AS \$\$
DECLARE
    first_words text[] := ARRAY[
        'Nord', 'Sør', 'Øst', 'Vest', 'Sol', 'Måne', 'Vind', 'Snø',
        'Fjord', 'Skog', 'Elv', 'Dal', 'Strand', 'Holm', 'Lund', 'Vik',
        'Berg', 'Lyng', 'Bjørk', 'Furu', 'Gran', 'Eik', 'Kløver', 'Mose',
        'Stein', 'Tind', 'Foss', 'Myr', 'Eng', 'Ås', 'Bølge', 'Stjerne'
    ];
    last_words text[] := ARRAY[
        'Bakken', 'Holmen', 'Lunden', 'Viken', 'Berget', 'Dalen', 'Skogen', 'Elven',
        'Stranden', 'Fjorden', 'Fossen', 'Tinden', 'Engen', 'Åsen', 'Myren', 'Steinen',
        'Solberg', 'Nordli', 'Sørby', 'Østmo', 'Vestby', 'Lyngmo', 'Bjørkli', 'Furumo',
        'Granli', 'Eikemo', 'Kløverud', 'Moseby', 'Bølgevik', 'Stjernli', 'Vindal', 'Snøheim'
    ];
    h text;
    i1 integer;
    i2 integer;
BEGIN
    IF input IS NULL OR BTRIM(input) = '' THEN
        RETURN input;
    END IF;
    h := md5(BTRIM(input));
    i1 := (abs((('x' || substr(h, 1, 8))::bit(32)::int)::bigint) % array_length(first_words, 1))::int + 1;
    i2 := (abs((('x' || substr(h, 9, 8))::bit(32)::int)::bigint) % array_length(last_words, 1))::int + 1;
    RETURN first_words[i1] || ' ' || last_words[i2];
END \$\$;

CREATE OR REPLACE FUNCTION pg_temp._mask_utgiftspost(item jsonb) RETURNS jsonb
LANGUAGE plpgsql IMMUTABLE AS \$\$
BEGIN
    IF item IS NULL OR jsonb_typeof(item) <> 'object' THEN
        RETURN item;
    END IF;
    IF jsonb_typeof(item->'kommentar') = 'string' AND BTRIM(item->>'kommentar') <> '' THEN
        item := jsonb_set(item, '{kommentar}', '"maskert"'::jsonb, false);
    END IF;
    IF jsonb_typeof(item->'begrunnelse') = 'string' AND BTRIM(item->>'begrunnelse') <> '' THEN
        item := jsonb_set(item, '{begrunnelse}', '"maskert"'::jsonb, false);
    END IF;
    RETURN item;
END \$\$;

CREATE OR REPLACE FUNCTION pg_temp._mask_grunnlag_innhold(g_type text, data jsonb) RETURNS jsonb
LANGUAGE plpgsql IMMUTABLE AS \$\$
BEGIN
    IF data IS NULL THEN
        RETURN NULL;
    END IF;

    -- 1. Mask names in person / husstandsmedlem / andre barn / barn-info grunnlag
    IF jsonb_typeof(data) = 'object' THEN
        IF jsonb_typeof(data->'navn') = 'string' AND BTRIM(data->>'navn') <> '' THEN
            data := jsonb_set(data, '{navn}', to_jsonb(pg_temp._mask_name(data->>'navn')), false);
        END IF;

        IF g_type = 'INNHENTET_HUSSTANDSMEDLEM'
           AND jsonb_typeof(data->'grunnlag') = 'object'
           AND jsonb_typeof(data #> '{grunnlag,navn}') = 'string'
           AND BTRIM(data #>> '{grunnlag,navn}') <> '' THEN
            data := jsonb_set(data, '{grunnlag,navn}', to_jsonb(pg_temp._mask_name(data #>> '{grunnlag,navn}')), false);
        END IF;

        IF g_type = 'INNHENTET_ANDRE_BARN_TIL_BIDRAGSMOTTAKER'
           AND jsonb_typeof(data->'grunnlag') = 'array' THEN
            data := jsonb_set(
                data,
                '{grunnlag}',
                COALESCE(
                    (
                        SELECT jsonb_agg(
                            CASE
                                WHEN jsonb_typeof(elem) = 'object'
                                     AND jsonb_typeof(elem->'navn') = 'string'
                                     AND BTRIM(elem->>'navn') <> ''
                                THEN jsonb_set(elem, '{navn}', to_jsonb(pg_temp._mask_name(elem->>'navn')), false)
                                ELSE elem
                            END
                        )
                        FROM jsonb_array_elements(data->'grunnlag') AS elem
                    ),
                    '[]'::jsonb
                ),
                false
            );
        END IF;

        -- 2. Mask NOTAT and free-text begrunnelse / kommentar / beskrivelse fields
        IF g_type = 'NOTAT'
           AND jsonb_typeof(data->'innhold') = 'string'
           AND BTRIM(data->>'innhold') <> '' THEN
            data := jsonb_set(data, '{innhold}', '"maskert"'::jsonb, false);
        END IF;

        IF g_type = 'BEHANDLING_DETALJER'
           AND jsonb_typeof(data->'fatteVedtakRevurderingsbarn') = 'object'
           AND jsonb_typeof(data #> '{fatteVedtakRevurderingsbarn,manueltOverstyrtForslagBegrunnelse}') = 'string'
           AND BTRIM(data #>> '{fatteVedtakRevurderingsbarn,manueltOverstyrtForslagBegrunnelse}') <> '' THEN
            data := jsonb_set(
                data,
                '{fatteVedtakRevurderingsbarn,manueltOverstyrtForslagBegrunnelse}',
                '"maskert"'::jsonb,
                false
            );
        END IF;

        IF g_type IN ('MANUELT_OVERSTYRT_GEBYR', 'UTGIFT_MAKS_GODKJENT_BELØP')
           AND jsonb_typeof(data->'begrunnelse') = 'string'
           AND BTRIM(data->>'begrunnelse') <> '' THEN
            data := jsonb_set(data, '{begrunnelse}', '"maskert"'::jsonb, false);
        END IF;

        IF g_type = 'SÆRBIDRAG_KATEGORI'
           AND jsonb_typeof(data->'beskrivelse') = 'string'
           AND BTRIM(data->>'beskrivelse') <> '' THEN
            data := jsonb_set(data, '{beskrivelse}', '"maskert"'::jsonb, false);
        END IF;

        IF g_type = 'UTGIFTSPOSTER' THEN
            data := pg_temp._mask_utgiftspost(data);
        END IF;
    ELSIF g_type = 'UTGIFTSPOSTER' AND jsonb_typeof(data) = 'array' THEN
        data := COALESCE(
            (
                SELECT jsonb_agg(pg_temp._mask_utgiftspost(elem))
                FROM jsonb_array_elements(data) AS elem
            ),
            '[]'::jsonb
        );
    END IF;

    RETURN data;
END \$\$;

-- Ensure target identity sequences are at or above current max IDs before allocating new IDs
\echo '  Syncing target ID sequences...'
DO \$\$
BEGIN
    PERFORM setval(pg_get_serial_sequence('stønadsendring', 'stønadsendringsid'), GREATEST(COALESCE((SELECT MAX(stønadsendringsid) FROM stønadsendring), 1), 1), true);
    PERFORM setval(pg_get_serial_sequence('periode', 'periodeid'), GREATEST(COALESCE((SELECT MAX(periodeid) FROM periode), 1), 1), true);
    PERFORM setval(pg_get_serial_sequence('grunnlag', 'grunnlagsid'), GREATEST(COALESCE((SELECT MAX(grunnlagsid) FROM grunnlag), 1), 1), true);
    PERFORM setval(pg_get_serial_sequence('engangsbeløp', 'engangsbeløpsid'), GREATEST(COALESCE((SELECT MAX(engangsbeløpsid) FROM engangsbeløp), 1), 1), true);
    PERFORM setval(pg_get_serial_sequence('behandlingsreferanse', 'behandlingsreferanseid'), GREATEST(COALESCE((SELECT MAX(behandlingsreferanseid) FROM behandlingsreferanse), 1), 1), true);
END \$\$;

-- 1. Insert vedtak with exact vedtaksid and masked opprettet_av_navn; skip existing vedtaksid or unik_referanse
\echo '  Inserting vedtak (with masked opprettet_av_navn)...'
CREATE TEMP TABLE _inserted_vedtak (vedtaksid integer PRIMARY KEY) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO vedtak (
        vedtaksid, kilde, type, opprettet_av, opprettet_av_navn, kildeapplikasjon,
        vedtakstidspunkt, unik_referanse, enhetsnummer, innkreving_utsatt_til_dato,
        fastsatt_i_land, opprettet_tidspunkt
    )
    SELECT
        vedtaksid, kilde, type, opprettet_av, pg_temp._mask_name(opprettet_av_navn), kildeapplikasjon,
        vedtakstidspunkt, unik_referanse, enhetsnummer, innkreving_utsatt_til_dato,
        fastsatt_i_land, opprettet_tidspunkt
    FROM _stg_vedtak
    ON CONFLICT DO NOTHING
    RETURNING vedtaksid
)
INSERT INTO _inserted_vedtak (vedtaksid)
SELECT vedtaksid FROM ins;

-- Keep vedtak sequence at or above max vedtaksid
DO \$\$
BEGIN
    PERFORM setval(
        pg_get_serial_sequence('vedtak', 'vedtaksid'),
        GREATEST(COALESCE((SELECT MAX(vedtaksid) FROM vedtak), 1), 1),
        true
    );
END \$\$;

-- 2. Insert stønadsendring (set-based) only for newly inserted vedtak and map old_id -> new_id
\echo '  Inserting stønadsendring...'
CREATE TEMP TABLE _alloc_stonadsendring ON COMMIT DROP AS
SELECT
    s.old_id,
    nextval(pg_get_serial_sequence('stønadsendring', 'stønadsendringsid'))::integer AS new_id
FROM _stg_stonadsendring s
JOIN _inserted_vedtak iv ON iv.vedtaksid = s.vedtaksid
ORDER BY s.old_id;

CREATE INDEX ON _alloc_stonadsendring (old_id);
CREATE INDEX ON _alloc_stonadsendring (new_id);

CREATE TEMP TABLE _map_stonadsendring (old_id integer PRIMARY KEY, new_id integer NOT NULL) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO stønadsendring (
        stønadsendringsid, vedtaksid, type, sak, skyldner, kravhaver, mottaker,
        første_indeksreguleringsår, innkreving, beslutning,
        omgjør_vedtak_id, ekstern_referanse, siste_vedtaksid
    )
    SELECT
        a.new_id, s.vedtaksid, s.type, s.sak, s.skyldner, s.kravhaver, s.mottaker,
        s.første_indeksreguleringsår, s.innkreving, s.beslutning,
        s.omgjør_vedtak_id, s.ekstern_referanse, s.siste_vedtaksid
    FROM _stg_stonadsendring s
    JOIN _alloc_stonadsendring a ON a.old_id = s.old_id
    ON CONFLICT DO NOTHING
    RETURNING stønadsendringsid
)
INSERT INTO _map_stonadsendring (old_id, new_id)
SELECT a.old_id, a.new_id
FROM _alloc_stonadsendring a
JOIN ins ON ins.stønadsendringsid = a.new_id;

-- 3. Insert periode (set-based) with remapped stønadsendringsid and map old_id -> new_id
\echo '  Inserting periode...'
CREATE TEMP TABLE _alloc_periode ON COMMIT DROP AS
SELECT
    p.old_id,
    m.new_id AS new_stonadsendringsid,
    nextval(pg_get_serial_sequence('periode', 'periodeid'))::integer AS new_id
FROM _stg_periode p
JOIN _map_stonadsendring m ON m.old_id = p.old_stonadsendringsid
ORDER BY p.old_id;

CREATE INDEX ON _alloc_periode (old_id);
CREATE INDEX ON _alloc_periode (new_id);

CREATE TEMP TABLE _map_periode (old_id integer PRIMARY KEY, new_id integer NOT NULL) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO periode (
        periodeid, stønadsendringsid, fom, til, beløp, valutakode, resultatkode, delytelse_id
    )
    SELECT
        a.new_id, a.new_stonadsendringsid, p.fom, p.til, p.beløp, p.valutakode, p.resultatkode, p.delytelse_id
    FROM _stg_periode p
    JOIN _alloc_periode a ON a.old_id = p.old_id
    ON CONFLICT DO NOTHING
    RETURNING periodeid
)
INSERT INTO _map_periode (old_id, new_id)
SELECT a.old_id, a.new_id
FROM _alloc_periode a
JOIN ins ON ins.periodeid = a.new_id;

-- 4. Insert grunnlag (set-based, including masked NOTAT & masked names/begrunnelse) and map old_id -> new_id
\echo '  Inserting grunnlag (masking NOTAT, names, and begrunnelse)...'
CREATE TEMP TABLE _alloc_grunnlag ON COMMIT DROP AS
SELECT
    g.old_id,
    nextval(pg_get_serial_sequence('grunnlag', 'grunnlagsid'))::integer AS new_id
FROM _stg_grunnlag g
JOIN _inserted_vedtak iv ON iv.vedtaksid = g.vedtaksid
ORDER BY g.old_id;

CREATE INDEX ON _alloc_grunnlag (old_id);
CREATE INDEX ON _alloc_grunnlag (new_id);

CREATE TEMP TABLE _map_grunnlag (old_id integer PRIMARY KEY, new_id integer NOT NULL) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO grunnlag (
        grunnlagsid, vedtaksid, referanse, type, innhold,
        gjelder_referanse, gjelder_barn_referanse, grunnlagsreferanse_liste
    )
    SELECT
        a.new_id, g.vedtaksid, g.referanse, g.type,
        pg_temp._mask_grunnlag_innhold(g.type, g.innhold),
        g.gjelder_referanse, g.gjelder_barn_referanse, g.grunnlagsreferanse_liste
    FROM _stg_grunnlag g
    JOIN _alloc_grunnlag a ON a.old_id = g.old_id
    ON CONFLICT DO NOTHING
    RETURNING grunnlagsid
)
INSERT INTO _map_grunnlag (old_id, new_id)
SELECT a.old_id, a.new_id
FROM _alloc_grunnlag a
JOIN ins ON ins.grunnlagsid = a.new_id;

-- 5. Insert engangsbeløp (set-based) for newly inserted vedtak and map old_id -> new_id
\echo '  Inserting engangsbeløp...'
CREATE TEMP TABLE _alloc_engangsbelop ON COMMIT DROP AS
SELECT
    eb.old_id,
    nextval(pg_get_serial_sequence('engangsbeløp', 'engangsbeløpsid'))::integer AS new_id
FROM _stg_engangsbelop eb
JOIN _inserted_vedtak iv ON iv.vedtaksid = eb.vedtaksid
ORDER BY eb.old_id;

CREATE INDEX ON _alloc_engangsbelop (old_id);
CREATE INDEX ON _alloc_engangsbelop (new_id);

CREATE TEMP TABLE _map_engangsbelop (old_id integer PRIMARY KEY, new_id integer NOT NULL) ON COMMIT DROP;

WITH ins AS (
    INSERT INTO engangsbeløp (
        engangsbeløpsid, vedtaksid, type, sak, skyldner, kravhaver, mottaker,
        beløp, betalt_beløp, valutakode, resultatkode, innkreving,
        beslutning, omgjør_vedtak_id, referanse, delytelse_id, ekstern_referanse
    )
    SELECT
        a.new_id, eb.vedtaksid, eb.type, eb.sak, eb.skyldner, eb.kravhaver, eb.mottaker,
        eb.beløp, eb.betalt_beløp, eb.valutakode, eb.resultatkode, eb.innkreving,
        eb.beslutning, eb.omgjør_vedtak_id, eb.referanse, eb.delytelse_id, eb.ekstern_referanse
    FROM _stg_engangsbelop eb
    JOIN _alloc_engangsbelop a ON a.old_id = eb.old_id
    ON CONFLICT DO NOTHING
    RETURNING engangsbeløpsid
)
INSERT INTO _map_engangsbelop (old_id, new_id)
SELECT a.old_id, a.new_id
FROM _alloc_engangsbelop a
JOIN ins ON ins.engangsbeløpsid = a.new_id;

-- 6. Insert behandlingsreferanse for newly inserted vedtak
\echo '  Inserting behandlingsreferanse and join tables...'
INSERT INTO behandlingsreferanse (vedtaksid, kilde, referanse)
SELECT b.vedtaksid, b.kilde, b.referanse
FROM _stg_behandlingsreferanse b
JOIN _inserted_vedtak iv ON iv.vedtaksid = b.vedtaksid
ORDER BY b.old_id;

-- 7. Insert join tables using remapped IDs (including masked NOTAT links)
INSERT INTO periodegrunnlag (periodeid, grunnlagsid)
SELECT mp.new_id, mg.new_id
FROM _stg_periodegrunnlag pg
JOIN _map_periode mp ON mp.old_id = pg.old_periodeid
JOIN _map_grunnlag mg ON mg.old_id = pg.old_grunnlagsid
ON CONFLICT DO NOTHING;

INSERT INTO stønadsendringgrunnlag (stønadsendringsid, grunnlagsid)
SELECT ms.new_id, mg.new_id
FROM _stg_stonadsendringgrunnlag sg
JOIN _map_stonadsendring ms ON ms.old_id = sg.old_stonadsendringsid
JOIN _map_grunnlag mg ON mg.old_id = sg.old_grunnlagsid
ON CONFLICT DO NOTHING;

INSERT INTO engangsbeløpgrunnlag (engangsbeløpsid, grunnlagsid)
SELECT me.new_id, mg.new_id
FROM _stg_engangsbelopgrunnlag eg
JOIN _map_engangsbelop me ON me.old_id = eg.old_engangsbelopsid
JOIN _map_grunnlag mg ON mg.old_id = eg.old_grunnlagsid
ON CONFLICT DO NOTHING;

-- Summary report
\echo '  Summary:'
SELECT
    current_database() AS target_database,
    (SELECT COUNT(*) FROM _stg_vedtak) AS staged_vedtak,
    (SELECT COUNT(*) FROM _inserted_vedtak) AS inserted_vedtak,
    (SELECT COUNT(*) FROM _stg_vedtak s WHERE NOT EXISTS (SELECT 1 FROM _inserted_vedtak i WHERE i.vedtaksid = s.vedtaksid)) AS skipped_existing_vedtak,
    (SELECT COUNT(*) FROM _map_stonadsendring) AS inserted_stonadsendring,
    (SELECT COUNT(*) FROM _map_periode) AS inserted_periode,
    (SELECT COUNT(*) FROM _map_grunnlag) AS inserted_grunnlag,
    (SELECT COUNT(*) FROM _stg_grunnlag g JOIN _inserted_vedtak iv ON iv.vedtaksid = g.vedtaksid WHERE g.type = 'NOTAT') AS masked_notat_grunnlag,
    (SELECT COUNT(*) FROM _map_engangsbelop) AS inserted_engangsbelop;

-- Save skipped count for post-run hint and show up to 20 skipped vedtaksid(s)
\copy (SELECT COUNT(*) FROM _stg_vedtak s WHERE NOT EXISTS (SELECT 1 FROM _inserted_vedtak i WHERE i.vedtaksid = s.vedtaksid)) TO '$TMPDIR/skipped_count.txt'

SELECT s.vedtaksid AS skipped_vedtaksid_sample
FROM _stg_vedtak s
WHERE NOT EXISTS (SELECT 1 FROM _inserted_vedtak i WHERE i.vedtaksid = s.vedtaksid)
ORDER BY s.vedtaksid
LIMIT 20;

\echo '${END_TX_MSG}'
${END_TX}
EOF

psql_target -q -f "$TMPDIR/import_target.sql"

SKIPPED_COUNT="$(tr -d '[:space:]' < "$TMPDIR/skipped_count.txt" 2>/dev/null || echo 0)"
if [[ "${SKIPPED_COUNT:-0}" -gt 0 ]]; then
    echo ""
    echo "NOTE: Skipped ${SKIPPED_COUNT} conflicting vedtaksid(s) that already exist in ${TARGET_DB_NAME}."
    echo "If you want to wipe ${TARGET_DB_NAME} first and copy all eligible vedtak, run on ${TARGET_DB_NAME}:"
    echo "  ${TRUNCATE_HINT}"
fi

if [[ "$DRY_RUN" == "true" ]]; then
    echo "DRY RUN complete. No changes were committed to ${TARGET_DB_NAME} (source ${SOURCE_DB_NAME} untouched)."
else
    echo "Copy complete. Committed to ${TARGET_DB_NAME} (source ${SOURCE_DB_NAME} untouched)."
fi
