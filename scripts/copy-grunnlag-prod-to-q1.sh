#!/usr/bin/env bash
set -euo pipefail

# Copy grunnlagspakke data from a read-only source bidrag-grunnlag DB (e.g. prod)
# to a non-prod target DB (e.g. feature/q1, main/q2, or local Docker Postgres),
# masking PII names (grunnlagspakke.opprettet_av_navn, relatert_person.navn) in transit.
#
# Safety guarantees:
#   1. Source connection ALWAYS runs with default_transaction_read_only=on and
#      an explicit READ ONLY transaction — cannot write to source.
#   2. Target URL, target DB name, pg_is_in_recovery(), and target system_identifier
#      are verified before writing; refuses any DB matching *prod* or matching source.
#   3. Target DB-level DO block verifies current_database() before any DML.
#   4. All target writes happen inside a single transaction (rolled back on --dry-run
#      or on any error).
#   5. Note: bidrag-grunnlag does not store enhetsnummer or saksnummer. Verify in
#      bidrag-behandling/bidrag-vedtak that the selected grunnlagspakke does not
#      belong to restricted enhetsnummer (2103 / 4883) before copying.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=_db-copy-common.sh
source "${SCRIPT_DIR}/_db-copy-common.sh"

GRUNNLAGSPAKKE_IDS=""
PERSON_IDS=""
COPY_ALL=false
CUTOFF=""
BATCH_SIZE=5000
DELETE_EXISTING=false
DRY_RUN=false
AUTO_YES=false
PRINT_PROXY=false
SOURCE_URL="${GRUNNLAG_SOURCE_DB_URL:-}"
TARGET_URL="${GRUNNLAG_TARGET_DB_URL:-}"
SOURCE_HOST=""
SOURCE_PORT=""
SOURCE_DB=""
SOURCE_USER=""
TARGET_HOST=""
TARGET_PORT=""
TARGET_DB=""
TARGET_USER=""
COMMON_USER=""
TARGET_PASSWORD="${TARGET_PASSWORD:-}"
ALLOWED_TARGET_DBS="bidrag-grunnlag-feature|bidrag-grunnlag-main-1|bidrag-grunnlag-q1|bidrag-grunnlag-q2|bidrag-grunnlag-local|bidrag-grunnlag-debug|bidrag-grunnlag|postgres"

usage() {
    cat <<EOF
Usage:
  $(basename "$0") --grunnlagspakke-id <id[,id2,...]> [connection & options]
  $(basename "$0") --person-id <fnr[,fnr2,...]> [--cutoff <YYYY-MM-DD[T| HH:MM[:SS]]>] [connection & options]
  $(basename "$0") --all [--cutoff <YYYY-MM-DD[T| HH:MM[:SS]]>] [connection & options]
  $(basename "$0")                                    (interactive guided setup)
  $(basename "$0") --print-proxy

Scope (choose one; prompted interactively if omitted):
  --grunnlagspakke-id <ids>  Copy specific grunnlagspakke ID(s), comma-separated (e.g. 123 or 123,456)
  --person-id <ids>          Copy all grunnlagspakker containing the given person ID / fnr (comma-separated, alias: --ident)
  --all                      Copy ALL grunnlagspakker (optionally filtered by --cutoff)
  --cutoff <timestamp>       Include grunnlagspakker with opprettet_timestamp <= cutoff (default: now)
                             Accepts YYYY-MM-DD (interpreted as 23:59:59.999999) or YYYY-MM-DD HH:MM[:SS]

Connection options (or env vars GRUNNLAG_SOURCE_DB_URL / GRUNNLAG_TARGET_DB_URL):
  --source-url <url>         Full PostgreSQL URL for source (read-only)
  --target-url <url>         Full PostgreSQL URL for target (write)
  --source-host <host>       Source host (default: localhost)
  --source-port <port>       Source port (default: 5572)
  --source-db <db>           Source DB name (default from .nais/bidrag-grunnlag/prod.yaml)
  --source-user <user>       Source DB user (e.g. fornavn.etternavn@nav.no)
  --target-host <host>       Target host (default: localhost)
  --target-port <port>       Target port (default: 5573 for q1/feature, 5455 for local docker)
  --target-db <db>           Target DB name (default from .nais/bidrag-grunnlag/feature.yaml)
  --target-user <user>       Target DB user (e.g. cloudsqliamuser or fornavn.etternavn@nav.no)
  --user <user>              Default DB user for both source and target
  --target-password <pwd>    Optional password for target DB (prompted once if needed)

Options:
  --delete                   Delete existing target rows for selected grunnlagspakke_id(s) before inserting
                             (cannot be combined with --all)
  --batch-size <n>           Number of grunnlagspakker per export batch (default: 5000)
  --dry-run                  Run export + full target staging/masking/insert, then ROLLBACK
  --yes                      Skip interactive confirmation prompt
  --allow-target-db <regex>  Override allowed target DB names (never allows *prod*)
  --print-proxy              Print nais postgres proxy / local docker commands and exit
  -h, --help                 Show this help

Note:
  bidrag-grunnlag does not store enhetsnummer. Ensure any copied grunnlagspakke
  does not belong to restricted enhet 2103 or 4883.
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --grunnlagspakke-id|--id) GRUNNLAGSPAKKE_IDS="${2:-}"; shift 2 ;;
        --grunnlagspakke-id=*|--id=*) GRUNNLAGSPAKKE_IDS="${1#*=}"; shift ;;
        --person-id|--ident) PERSON_IDS="${2:-}"; shift 2 ;;
        --person-id=*|--ident=*) PERSON_IDS="${1#*=}"; shift ;;
        --all) COPY_ALL=true; shift ;;
        --cutoff) CUTOFF="${2:-}"; shift 2 ;;
        --cutoff=*) CUTOFF="${1#*=}"; shift ;;
        --batch-size) BATCH_SIZE="${2:-}"; shift 2 ;;
        --batch-size=*) BATCH_SIZE="${1#*=}"; shift ;;
        --delete) DELETE_EXISTING=true; shift ;;
        --dry-run) DRY_RUN=true; shift ;;
        --yes) AUTO_YES=true; shift ;;
        --print-proxy) PRINT_PROXY=true; shift ;;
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
        --user) COMMON_USER="${2:-}"; shift 2 ;;
        --user=*) COMMON_USER="${1#*=}"; shift ;;
        --target-password) TARGET_PASSWORD="${2:-}"; shift 2 ;;
        --target-password=*) TARGET_PASSWORD="${1#*=}"; shift ;;
        --allow-target-db) ALLOWED_TARGET_DBS="${2:-}"; shift 2 ;;
        --allow-target-db=*) ALLOWED_TARGET_DBS="${1#*=}"; shift ;;
        -h|--help) usage; exit 0 ;;
        *)
            echo "ERROR: Unknown argument: $1" >&2
            usage
            exit 1
            ;;
    esac
done

if [[ "$PRINT_PROXY" == "true" ]]; then
    print_nais_proxy_commands "bidrag-grunnlag" 5572 5573 5574
    exit 0
fi

if ! command -v psql >/dev/null 2>&1; then
    echo "ERROR: psql is not installed or not in PATH." >&2
    exit 1
fi

if [[ ! "$BATCH_SIZE" =~ ^[1-9][0-9]*$ ]]; then
    echo "ERROR: --batch-size must be a positive integer. Got: $BATCH_SIZE" >&2
    exit 1
fi

MODE_COUNT=0
[[ -n "$GRUNNLAGSPAKKE_IDS" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ -n "$PERSON_IDS" ]] && MODE_COUNT=$((MODE_COUNT + 1))
[[ "$COPY_ALL" == "true" ]] && MODE_COUNT=$((MODE_COUNT + 1))

if [[ "$MODE_COUNT" -eq 0 && -t 0 ]]; then
    GUIDED_USED=true
    echo "Interactive setup for bidrag-grunnlag (grunnlagspakke) copy:" >&2
    echo "  1) Copy by person ID / fnr (--person-id)" >&2
    echo "  2) Copy by grunnlagspakke ID (--grunnlagspakke-id)" >&2
    echo "  3) Copy all grunnlagspakker (--all)" >&2
    read -r -p "Choice [1]: " MODE_CHOICE
    MODE_CHOICE="${MODE_CHOICE:-1}"
    case "$MODE_CHOICE" in
        1)
            read -r -p "Person ID / fnr (11 digits, or comma-separated): " PERSON_IDS
            MODE_COUNT=1
            ;;
        2)
            read -r -p "Grunnlagspakke ID (or comma-separated IDs): " GRUNNLAGSPAKKE_IDS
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

    if [[ "$COPY_ALL" == "true" && -z "$CUTOFF" ]]; then
        read -r -p "Cutoff date YYYY-MM-DD (empty for now): " CUTOFF
    fi
    if [[ "$COPY_ALL" == "false" && "$DELETE_EXISTING" == "false" ]]; then
        read -r -p "Delete existing target rows for these grunnlagspakker first (--delete)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DELETE_EXISTING=true
    fi
    if [[ "$DRY_RUN" == "false" ]]; then
        read -r -p "Dry run (rollback without committing)? [y/N]: " ANS
        [[ "$(to_lower "$ANS")" == "y" || "$(to_lower "$ANS")" == "yes" ]] && DRY_RUN=true
    fi
fi

if [[ "$MODE_COUNT" -ne 1 ]]; then
    echo "ERROR: Specify exactly one of --grunnlagspakke-id, --person-id, or --all." >&2
    usage
    exit 1
fi

if [[ -n "$GRUNNLAGSPAKKE_IDS" && ! "$GRUNNLAGSPAKKE_IDS" =~ ^[0-9]+(,[0-9]+)*$ ]]; then
    echo "ERROR: --grunnlagspakke-id must be a positive integer or comma-separated list of integers." >&2
    exit 1
fi

if [[ -n "$PERSON_IDS" && ! "$PERSON_IDS" =~ ^[0-9]{11}(,[0-9]{11})*$ ]]; then
    echo "ERROR: --person-id must be an 11-digit fnr/dnr or comma-separated list of 11-digit IDs." >&2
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

resolve_source_and_target_urls "bidrag-grunnlag" "5572" "bidrag-grunnlag-prod-4" "5573" "bidrag-grunnlag-feature" "5574" "bidrag-grunnlag-main-1" "5455" "bidrag-grunnlag"

if [[ "$GUIDED_USED" == "true" ]]; then
    REUSABLE_ARGS=()
    if [[ -n "$GRUNNLAGSPAKKE_IDS" ]]; then
        REUSABLE_ARGS+=(--grunnlagspakke-id "$GRUNNLAGSPAKKE_IDS")
    elif [[ -n "$PERSON_IDS" ]]; then
        REUSABLE_ARGS+=(--person-id "$PERSON_IDS")
    else
        REUSABLE_ARGS+=(--all)
    fi
    [[ -n "$CUTOFF" ]] && REUSABLE_ARGS+=(--cutoff "$CUTOFF")
    [[ -n "$SOURCE_URL" ]] && REUSABLE_ARGS+=(--source-url "$(sanitize_db_url "$SOURCE_URL")")
    [[ -n "$TARGET_URL" ]] && REUSABLE_ARGS+=(--target-url "$(sanitize_db_url "$TARGET_URL")")
    [[ "$DELETE_EXISTING" == "true" ]] && REUSABLE_ARGS+=(--delete)
    [[ "$DRY_RUN" == "true" ]] && REUSABLE_ARGS+=(--dry-run)
    [[ "$AUTO_YES" == "true" ]] && REUSABLE_ARGS+=(--yes)
    finish_guided_setup "$0" "${REUSABLE_ARGS[@]}"
fi

if [[ -z "$SOURCE_URL" || -z "$TARGET_URL" ]]; then
    echo "ERROR: Both source and target database connections must be provided (--source-url/--target-url, port/db/user flags, or GRUNNLAG_SOURCE_DB_URL/GRUNNLAG_TARGET_DB_URL)." >&2
    echo "" >&2
    print_nais_proxy_commands "bidrag-grunnlag" 5572 5573 5574 >&2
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
SOURCE_INFO="$(query_db_identity readonly "$SOURCE_URL" "bidrag-grunnlag")"
TARGET_INFO="$(query_db_identity target "$TARGET_URL" "bidrag-grunnlag")"

IFS=$'\t' read -r SOURCE_DB_NAME SOURCE_DB_USER SOURCE_DB_ADDR SOURCE_DB_PORT SOURCE_IN_RECOVERY <<< "$SOURCE_INFO"
IFS=$'\t' read -r TARGET_DB_NAME TARGET_DB_USER TARGET_DB_ADDR TARGET_DB_PORT TARGET_IN_RECOVERY <<< "$TARGET_INFO"

SOURCE_SYS_ID="$(query_system_identifier readonly "$SOURCE_URL")"
TARGET_SYS_ID="$(query_system_identifier target "$TARGET_URL")"

if [[ -n "$GRUNNLAGSPAKKE_IDS" ]]; then
    MODE_DISPLAY="grunnlagspakke_id IN (${GRUNNLAGSPAKKE_IDS})"
elif [[ -n "$PERSON_IDS" ]]; then
    MODE_DISPLAY="person_id IN (${PERSON_IDS}) (opprettet_timestamp <= ${CUTOFF_DISPLAY})"
else
    MODE_DISPLAY="ALL grunnlagspakker (opprettet_timestamp <= ${CUTOFF_DISPLAY})"
fi

echo "================================================================================"
echo "Source (READ-ONLY): db=${SOURCE_DB_NAME} user=${SOURCE_DB_USER} server=${SOURCE_DB_ADDR}:${SOURCE_DB_PORT} url=$(sanitize_db_url "$SOURCE_URL")"
echo "Target (WRITE):     db=${TARGET_DB_NAME} user=${TARGET_DB_USER} server=${TARGET_DB_ADDR}:${TARGET_DB_PORT} url=$(sanitize_db_url "$TARGET_URL")"
echo "Mode:               ${MODE_DISPLAY}"
echo "Delete existing:    ${DELETE_EXISTING}"
echo "Dry run:            ${DRY_RUN}"
echo "Note:               bidrag-grunnlag has no enhetsnummer; verify no 2103/4883 data"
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

if [[ -n "$SOURCE_SYS_ID" && -n "$TARGET_SYS_ID" && "$SOURCE_SYS_ID" == "$TARGET_SYS_ID" && "$SOURCE_DB_NAME" == "$TARGET_DB_NAME" ]]; then
    echo "ERROR: Source and target point to the EXACT SAME PostgreSQL instance and database (system_identifier=${SOURCE_SYS_ID}, db=${SOURCE_DB_NAME}). Aborting!" >&2
    exit 1
fi

if [[ "$(normalize_db_target "$SOURCE_URL")" == "$(normalize_db_target "$TARGET_URL")" ]]; then
    echo "ERROR: Source and target resolve to the same host:port/database. Aborting!" >&2
    exit 1
fi

confirm_target_write "$TARGET_DB_NAME" "$DRY_RUN" "$AUTO_YES"

# Build scope predicate (single-line so \copy stays on one line)
if [[ -n "$GRUNNLAGSPAKKE_IDS" ]]; then
    SCOPE_WHERE="gp.grunnlagspakke_id IN (${GRUNNLAGSPAKKE_IDS})"
elif [[ -n "$PERSON_IDS" ]]; then
    SQL_SEP="','"
    PERSON_IDS_SQL="'${PERSON_IDS//,/$SQL_SEP}'"
    echo ">>> Resolving grunnlagspakke_id(s) for given person_id(s) from source..."
    RESOLVED_GP_IDS="$(psql_source -At -c "
        SELECT COALESCE(string_agg(gp.grunnlagspakke_id::text, ',' ORDER BY gp.grunnlagspakke_id), '')
        FROM grunnlagspakke gp
        WHERE gp.opprettet_timestamp <= ${CUTOFF_SQL}
          AND gp.grunnlagspakke_id IN (
            SELECT grunnlagspakke_id FROM ainntekt WHERE person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM skattegrunnlag WHERE person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM utvidet_barnetrygd_og_smaabarnstillegg WHERE person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM sivilstand WHERE person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM barnetillegg WHERE part_person_id IN (${PERSON_IDS_SQL}) OR barn_person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM kontantstotte WHERE part_person_id IN (${PERSON_IDS_SQL}) OR barn_person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM barnetilsyn WHERE part_person_id IN (${PERSON_IDS_SQL}) OR barn_person_id IN (${PERSON_IDS_SQL})
            UNION
            SELECT grunnlagspakke_id FROM relatert_person WHERE part_person_id IN (${PERSON_IDS_SQL}) OR relatert_person_person_id IN (${PERSON_IDS_SQL})
          );
    " | tr -d '[:space:]')"
    if [[ -z "$RESOLVED_GP_IDS" ]]; then
        echo "No grunnlagspakke rows found in source for person_id(s) (${PERSON_IDS}). Nothing to copy."
        exit 0
    fi
    RESOLVED_GP_COUNT="$(awk -F',' '{print NF}' <<< "$RESOLVED_GP_IDS")"
    echo "    Found ${RESOLVED_GP_COUNT} grunnlagspakke_id(s)."
    SCOPE_WHERE="gp.grunnlagspakke_id IN (${RESOLVED_GP_IDS})"
else
    SCOPE_WHERE="gp.opprettet_timestamp <= ${CUTOFF_SQL}"
fi

# Resolve eligible grunnlagspakke_id(s) once into a file for batched export
psql_source -Atq -c "
    SELECT gp.grunnlagspakke_id
    FROM grunnlagspakke gp
    WHERE ${SCOPE_WHERE}
    ORDER BY gp.grunnlagspakke_id;
" > "$TMPDIR/eligible_gp_ids.txt"

ALLOWED_COUNT="$(wc -l < "$TMPDIR/eligible_gp_ids.txt" | tr -d ' ')"
if [[ "$ALLOWED_COUNT" -eq 0 ]]; then
    echo "No grunnlagspakker found matching scope (${MODE_DISPLAY}). Nothing written to ${TARGET_DB_NAME}."
    exit 0
fi

split_ids_into_batches "$TMPDIR/eligible_gp_ids.txt" "$BATCH_SIZE" "$TMPDIR/gp_batch"
BATCH_FILES=("$TMPDIR"/gp_batch_*.ids)
TOTAL_BATCHES="${#BATCH_FILES[@]}"

# Step 1: Export from source in batched REPEATABLE READ + READ ONLY transactions (no DDL/temp tables)
echo ""
echo "[1/2] Exporting ${ALLOWED_COUNT} grunnlagspakker from source '${SOURCE_DB_NAME}' (read-only, ${TOTAL_BATCHES} batch(es) of up to ${BATCH_SIZE})..."

GRUNNLAG_TABLES=(
    grunnlagspakke
    ainntekt
    ainntektspost
    skattegrunnlag
    skattegrunnlagspost
    ubst
    barnetillegg
    kontantstotte
    sivilstand
    barnetilsyn
    relatert_person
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

    echo "  Batch ${BATCH_NUM}/${TOTAL_BATCHES} (${BATCH_COUNT} grunnlagspakker: id ${BATCH_FIRST}..${BATCH_LAST})..."

    cat > "$TMPDIR/export_source.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

\copy (SELECT gp.* FROM grunnlagspakke gp WHERE gp.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_grunnlagspakke.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT a.* FROM ainntekt a WHERE a.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_ainntekt.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT ap.* FROM ainntektspost ap JOIN ainntekt a ON a.inntekt_id = ap.inntekt_id WHERE a.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_ainntektspost.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT s.* FROM skattegrunnlag s WHERE s.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_skattegrunnlag.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT sp.* FROM skattegrunnlagspost sp JOIN skattegrunnlag s ON s.skattegrunnlag_id = sp.skattegrunnlag_id WHERE s.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_skattegrunnlagspost.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT u.* FROM utvidet_barnetrygd_og_smaabarnstillegg u WHERE u.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_ubst.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT b.* FROM barnetillegg b WHERE b.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_barnetillegg.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT k.* FROM kontantstotte k WHERE k.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_kontantstotte.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT sv.* FROM sivilstand sv WHERE sv.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_sivilstand.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT bt.* FROM barnetilsyn bt WHERE bt.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_barnetilsyn.csv' WITH (FORMAT csv, ${HEADER_OPT})
\copy (SELECT rp.* FROM relatert_person rp WHERE rp.grunnlagspakke_id IN (${BATCH_IDS})) TO '$TMPDIR/batch_relatert_person.csv' WITH (FORMAT csv, ${HEADER_OPT})

ROLLBACK;
EOF

    psql_source -q -f "$TMPDIR/export_source.sql"

    for tbl in "${GRUNNLAG_TABLES[@]}"; do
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
CREATE TEMP TABLE _stg_grunnlagspakke (LIKE grunnlagspakke INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_ainntekt (LIKE ainntekt INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_ainntektspost (LIKE ainntektspost INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_skattegrunnlag (LIKE skattegrunnlag INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_skattegrunnlagspost (LIKE skattegrunnlagspost INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_ubst (LIKE utvidet_barnetrygd_og_smaabarnstillegg INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_barnetillegg (LIKE barnetillegg INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_kontantstotte (LIKE kontantstotte INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_sivilstand (LIKE sivilstand INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_barnetilsyn (LIKE barnetilsyn INCLUDING DEFAULTS) ON COMMIT DROP;
CREATE TEMP TABLE _stg_relatert_person (LIKE relatert_person INCLUDING DEFAULTS) ON COMMIT DROP;

\echo '  Loading exported CSV files into staging tables...'
\copy _stg_grunnlagspakke FROM '$TMPDIR/grunnlagspakke.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_ainntekt FROM '$TMPDIR/ainntekt.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_ainntektspost FROM '$TMPDIR/ainntektspost.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_skattegrunnlag FROM '$TMPDIR/skattegrunnlag.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_skattegrunnlagspost FROM '$TMPDIR/skattegrunnlagspost.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_ubst FROM '$TMPDIR/ubst.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_barnetillegg FROM '$TMPDIR/barnetillegg.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_kontantstotte FROM '$TMPDIR/kontantstotte.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_sivilstand FROM '$TMPDIR/sivilstand.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_barnetilsyn FROM '$TMPDIR/barnetilsyn.csv' WITH (FORMAT csv, HEADER true)
\copy _stg_relatert_person FROM '$TMPDIR/relatert_person.csv' WITH (FORMAT csv, HEADER true)

-- Mask PII names in staging tables before insert
\echo '  Masking PII (opprettet_av_navn, relatert_person.navn)...'
UPDATE _stg_grunnlagspakke
SET opprettet_av_navn = pg_temp._mask_name(opprettet_av_navn);

UPDATE _stg_relatert_person
SET navn = pg_temp._mask_name(navn);
EOF

if [[ "$DELETE_EXISTING" == "true" ]]; then
    cat >> "$TMPDIR/import_target.sql" <<'EOF'
\echo '  Deleting existing target rows for selected grunnlagspakke IDs...'
DELETE FROM ainntektspost WHERE inntekt_id IN (SELECT inntekt_id FROM ainntekt WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke));
DELETE FROM ainntekt WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM skattegrunnlagspost WHERE skattegrunnlag_id IN (SELECT skattegrunnlag_id FROM skattegrunnlag WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke));
DELETE FROM skattegrunnlag WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM utvidet_barnetrygd_og_smaabarnstillegg WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM barnetillegg WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM kontantstotte WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM sivilstand WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM barnetilsyn WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM relatert_person WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
DELETE FROM grunnlagspakke WHERE grunnlagspakke_id IN (SELECT grunnlagspakke_id FROM _stg_grunnlagspakke);
EOF
fi

cat >> "$TMPDIR/import_target.sql" <<EOF
-- Determine which grunnlagspakker are new (skip already-existing ones when --delete is not set)
CREATE TEMP TABLE _new_gp ON COMMIT DROP AS
SELECT s.grunnlagspakke_id
FROM _stg_grunnlagspakke s
LEFT JOIN grunnlagspakke existing ON existing.grunnlagspakke_id = s.grunnlagspakke_id
WHERE existing.grunnlagspakke_id IS NULL;

CREATE TEMP TABLE _skipped_gp ON COMMIT DROP AS
SELECT s.grunnlagspakke_id
FROM _stg_grunnlagspakke s
JOIN grunnlagspakke existing ON existing.grunnlagspakke_id = s.grunnlagspakke_id;

\echo '  Inserting rows into target tables...'
INSERT INTO grunnlagspakke
SELECT s.* FROM _stg_grunnlagspakke s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (grunnlagspakke_id) DO NOTHING;

INSERT INTO ainntekt
SELECT s.* FROM _stg_ainntekt s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (inntekt_id) DO NOTHING;

INSERT INTO ainntektspost
SELECT s.* FROM _stg_ainntektspost s
JOIN _stg_ainntekt a ON a.inntekt_id = s.inntekt_id
JOIN _new_gp n ON n.grunnlagspakke_id = a.grunnlagspakke_id
ON CONFLICT (inntektspost_id) DO NOTHING;

INSERT INTO skattegrunnlag
SELECT s.* FROM _stg_skattegrunnlag s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (skattegrunnlag_id) DO NOTHING;

INSERT INTO skattegrunnlagspost
SELECT s.* FROM _stg_skattegrunnlagspost s
JOIN _stg_skattegrunnlag sk ON sk.skattegrunnlag_id = s.skattegrunnlag_id
JOIN _new_gp n ON n.grunnlagspakke_id = sk.grunnlagspakke_id
ON CONFLICT (skattegrunnlagspost_id) DO NOTHING;

INSERT INTO utvidet_barnetrygd_og_smaabarnstillegg
SELECT s.* FROM _stg_ubst s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (ubst_id) DO NOTHING;

INSERT INTO barnetillegg
SELECT s.* FROM _stg_barnetillegg s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (barnetillegg_id) DO NOTHING;

INSERT INTO kontantstotte
SELECT s.* FROM _stg_kontantstotte s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (kontantstotte_id) DO NOTHING;

INSERT INTO sivilstand
SELECT s.* FROM _stg_sivilstand s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (sivilstand_id) DO NOTHING;

INSERT INTO barnetilsyn
SELECT s.* FROM _stg_barnetilsyn s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (barnetilsyn_id) DO NOTHING;

INSERT INTO relatert_person
SELECT s.* FROM _stg_relatert_person s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (relatert_person_id) DO NOTHING;

-- Sync identity sequences so future inserts never collide with copied IDs
\echo '  Syncing identity sequences...'
DO \$\$
DECLARE
    rec RECORD;
    seq_name text;
    max_id bigint;
BEGIN
    FOR rec IN
        SELECT * FROM (VALUES
            ('grunnlagspakke', 'grunnlagspakke_id'),
            ('ainntekt', 'inntekt_id'),
            ('ainntektspost', 'inntektspost_id'),
            ('skattegrunnlag', 'skattegrunnlag_id'),
            ('skattegrunnlagspost', 'skattegrunnlagspost_id'),
            ('utvidet_barnetrygd_og_smaabarnstillegg', 'ubst_id'),
            ('barnetillegg', 'barnetillegg_id'),
            ('kontantstotte', 'kontantstotte_id'),
            ('sivilstand', 'sivilstand_id'),
            ('barnetilsyn', 'barnetilsyn_id'),
            ('relatert_person', 'relatert_person_id')
        ) AS t(tbl, col)
    LOOP
        seq_name := pg_get_serial_sequence(rec.tbl, rec.col);
        IF seq_name IS NOT NULL THEN
            EXECUTE format('SELECT COALESCE(MAX(%I), 0) FROM %I', rec.col, rec.tbl) INTO max_id;
            IF max_id > 0 THEN
                PERFORM setval(seq_name, max_id, true);
            END IF;
        END IF;
    END LOOP;
END \$\$;

\copy (SELECT COUNT(*) FROM _skipped_gp) TO '$TMPDIR/skipped_count.txt'

\echo '  Summary:'
SELECT
    (SELECT COUNT(*) FROM _stg_grunnlagspakke) AS staged_grunnlagspakker,
    (SELECT COUNT(*) FROM _new_gp) AS inserted_grunnlagspakker,
    (SELECT COUNT(*) FROM _skipped_gp) AS skipped_existing_grunnlagspakker,
    (SELECT COUNT(*) FROM _stg_ainntekt s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_ainntekt,
    (SELECT COUNT(*) FROM _stg_skattegrunnlag s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_skattegrunnlag,
    (SELECT COUNT(*) FROM _stg_ubst s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_ubst,
    (SELECT COUNT(*) FROM _stg_barnetillegg s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_barnetillegg,
    (SELECT COUNT(*) FROM _stg_kontantstotte s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_kontantstotte,
    (SELECT COUNT(*) FROM _stg_sivilstand s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_sivilstand,
    (SELECT COUNT(*) FROM _stg_barnetilsyn s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_barnetilsyn,
    (SELECT COUNT(*) FROM _stg_relatert_person s JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id) AS inserted_relatert_person;

\echo '${END_TX_MSG}'
${END_TX}
EOF

psql_target -q -f "$TMPDIR/import_target.sql"

SKIPPED_COUNT="$(tr -d '[:space:]' < "$TMPDIR/skipped_count.txt" 2>/dev/null || echo 0)"
if [[ "$SKIPPED_COUNT" =~ ^[0-9]+$ && "$SKIPPED_COUNT" -gt 0 ]]; then
    echo "NOTE: ${SKIPPED_COUNT} grunnlagspakke(r) already existed in target and were skipped. Pass --delete to replace them." >&2
fi

if [[ "$DRY_RUN" == "true" ]]; then
    echo "DRY RUN completed successfully (all changes rolled back)."
else
    echo "Copy completed successfully into '${TARGET_DB_NAME}'."
fi
