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
JOBS=4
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
  --batch-size <n>           Number of grunnlagspakker per batch (default: 5000)
  --jobs, -j <n>             Number of parallel export/import workers (default: 4)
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
        --jobs|-j) JOBS="${2:-}"; shift 2 ;;
        --jobs=*) JOBS="${1#*=}"; shift ;;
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

if [[ ! "$JOBS" =~ ^[1-9][0-9]*$ ]]; then
    echo "ERROR: --jobs must be a positive integer. Got: $JOBS" >&2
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
setup_copy_cleanup "$TMPDIR"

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

# Inspect target state once at startup for fast-path & resume-skip decisions
TARGET_IS_EMPTY=false
TGT_MAX_GP=0
if [[ "$DELETE_EXISTING" != "true" ]]; then
    TGT_MAX_GP="$(psql_target -Atq -c "SELECT COALESCE(MAX(grunnlagspakke_id), 0) FROM grunnlagspakke;")"
    if [[ "$TGT_MAX_GP" -eq 0 ]]; then
        TARGET_IS_EMPTY=true
        echo "Target tables are empty: using fast direct-insert streaming path."
    else
        echo "Target has existing data (max grunnlagspakke_id=${TGT_MAX_GP}): using streaming + resume-skip (fresh child IDs to avoid PK collisions)."
    fi
fi

# Ensure child identity sequences are >= MAX(pk) before parallel workers allocate fresh child IDs
if [[ "$TARGET_IS_EMPTY" != "true" && "$DRY_RUN" != "true" ]]; then
    psql_target -q -c "
        DO \$\$
        DECLARE
            rec RECORD;
            seq_name text;
            max_id bigint;
        BEGIN
            FOR rec IN
                SELECT * FROM (VALUES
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
    "
fi

END_TX="COMMIT;"
if [[ "$DRY_RUN" == "true" ]]; then
    END_TX="ROLLBACK;"
    echo "DRY RUN enabled: every batch transaction will be rolled back."
fi

process_grunnlag_batch() {
    local batch_num="$1"
    local total_batches="$2"
    local batch_count="$3"
    local filter_mode="$4"
    local filter_a="$5"
    local filter_b="$6"
    local t_start=$SECONDS
    local meta_file="$TMPDIR/meta_${batch_num}.tsv"

    # Check source slice count (1ms PK range scan) & resume-skip
    if [[ "$filter_mode" == "range" ]]; then
        batch_count="$(psql_source -Atq -c "SELECT COUNT(*) FROM grunnlagspakke gp WHERE gp.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND gp.opprettet_timestamp <= ${CUTOFF_SQL};")"
        if [[ "$batch_count" -eq 0 ]]; then
            printf '0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\n' > "$TMPDIR/stats_${batch_num}.tsv"
            progress_write_meta "$meta_file" "empty" "$batch_num" "$((SECONDS - t_start))" ""
            return 0
        fi
    fi

    if [[ "$DELETE_EXISTING" != "true" && "$TARGET_IS_EMPTY" != "true" && "$filter_mode" == "range" && "$filter_a" -le "$TGT_MAX_GP" ]]; then
        local existing_cnt
        existing_cnt="$(psql_target -Atq -c "SELECT COUNT(*) FROM grunnlagspakke WHERE grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b};")"
        if [[ "$existing_cnt" -ge "$batch_count" ]]; then
            printf '0\t0\t%s\t0\t0\t0\t0\t0\t0\t0\t0\t0\t0\n' "$batch_count" > "$TMPDIR/stats_${batch_num}.tsv"
            progress_write_meta "$meta_file" "skipped" "$batch_num" "$((SECONDS - t_start))" "skipped (${batch_count} grunnlagspakker already in target)"
            return 0
        fi
    fi

    local use_direct=false
    if [[ "$TARGET_IS_EMPTY" == "true" ]]; then
        use_direct=true
    fi

    local batch_dir="$TMPDIR/b_${batch_num}"
    mkdir -p "$batch_dir"
    local t
    for t in grunnlagspakke ainntekt ainntektspost skattegrunnlag skattegrunnlagspost ubst barnetillegg kontantstotte sivilstand barnetilsyn relatert_person; do
        mkfifo "$batch_dir/${t}.fifo"
    done

    local gp_where child_join_a child_join_ap child_join_s child_join_sp child_join_u child_join_b child_join_k child_join_sv child_join_bt child_join_rp
    if [[ "$filter_mode" == "range" ]]; then
        gp_where="gp.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND gp.opprettet_timestamp <= ${CUTOFF_SQL}"
        child_join_a="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = a.grunnlagspakke_id WHERE a.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_ap="JOIN ainntekt a ON a.inntekt_id = ap.inntekt_id JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = a.grunnlagspakke_id WHERE a.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_s="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = s.grunnlagspakke_id WHERE s.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_sp="JOIN skattegrunnlag s ON s.skattegrunnlag_id = sp.skattegrunnlag_id JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = s.grunnlagspakke_id WHERE s.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_u="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = u.grunnlagspakke_id WHERE u.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_b="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = b.grunnlagspakke_id WHERE b.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_k="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = k.grunnlagspakke_id WHERE k.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_sv="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = sv.grunnlagspakke_id WHERE sv.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_bt="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = bt.grunnlagspakke_id WHERE bt.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
        child_join_rp="JOIN grunnlagspakke gp ON gp.grunnlagspakke_id = rp.grunnlagspakke_id WHERE rp.grunnlagspakke_id BETWEEN ${filter_a} AND ${filter_b} AND ${gp_where}"
    else
        gp_where="gp.grunnlagspakke_id IN (${filter_a})"
        child_join_a="WHERE a.grunnlagspakke_id IN (${filter_a})"
        child_join_ap="JOIN ainntekt a ON a.inntekt_id = ap.inntekt_id WHERE a.grunnlagspakke_id IN (${filter_a})"
        child_join_s="WHERE s.grunnlagspakke_id IN (${filter_a})"
        child_join_sp="JOIN skattegrunnlag s ON s.skattegrunnlag_id = sp.skattegrunnlag_id WHERE s.grunnlagspakke_id IN (${filter_a})"
        child_join_u="WHERE u.grunnlagspakke_id IN (${filter_a})"
        child_join_b="WHERE b.grunnlagspakke_id IN (${filter_a})"
        child_join_k="WHERE k.grunnlagspakke_id IN (${filter_a})"
        child_join_sv="WHERE sv.grunnlagspakke_id IN (${filter_a})"
        child_join_bt="WHERE bt.grunnlagspakke_id IN (${filter_a})"
        child_join_rp="WHERE rp.grunnlagspakke_id IN (${filter_a})"
    fi

    cat > "$batch_dir/export.sql" <<EOF
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL max_parallel_workers_per_gather = 0;
SET LOCAL work_mem = '16MB';

\copy (SELECT gp.* FROM grunnlagspakke gp WHERE ${gp_where}) TO '$batch_dir/grunnlagspakke.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT a.* FROM ainntekt a ${child_join_a}) TO '$batch_dir/ainntekt.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT ap.* FROM ainntektspost ap ${child_join_ap}) TO '$batch_dir/ainntektspost.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT s.* FROM skattegrunnlag s ${child_join_s}) TO '$batch_dir/skattegrunnlag.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT sp.* FROM skattegrunnlagspost sp ${child_join_sp}) TO '$batch_dir/skattegrunnlagspost.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT u.* FROM utvidet_barnetrygd_og_smaabarnstillegg u ${child_join_u}) TO '$batch_dir/ubst.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT b.* FROM barnetillegg b ${child_join_b}) TO '$batch_dir/barnetillegg.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT k.* FROM kontantstotte k ${child_join_k}) TO '$batch_dir/kontantstotte.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT sv.* FROM sivilstand sv ${child_join_sv}) TO '$batch_dir/sivilstand.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT bt.* FROM barnetilsyn bt ${child_join_bt}) TO '$batch_dir/barnetilsyn.fifo' WITH (FORMAT csv, HEADER true)
\copy (SELECT rp.* FROM relatert_person rp ${child_join_rp}) TO '$batch_dir/relatert_person.fifo' WITH (FORMAT csv, HEADER true)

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

$(emit_common_masking_sql)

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

\copy _stg_grunnlagspakke FROM '$batch_dir/grunnlagspakke.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_ainntekt FROM '$batch_dir/ainntekt.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_ainntektspost FROM '$batch_dir/ainntektspost.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_skattegrunnlag FROM '$batch_dir/skattegrunnlag.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_skattegrunnlagspost FROM '$batch_dir/skattegrunnlagspost.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_ubst FROM '$batch_dir/ubst.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_barnetillegg FROM '$batch_dir/barnetillegg.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_kontantstotte FROM '$batch_dir/kontantstotte.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_sivilstand FROM '$batch_dir/sivilstand.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_barnetilsyn FROM '$batch_dir/barnetilsyn.fifo' WITH (FORMAT csv, HEADER true)
\copy _stg_relatert_person FROM '$batch_dir/relatert_person.fifo' WITH (FORMAT csv, HEADER true)

UPDATE _stg_grunnlagspakke
SET opprettet_av_navn = pg_temp._mask_name(opprettet_av_navn)
WHERE opprettet_av_navn IS NOT NULL AND BTRIM(opprettet_av_navn) <> '';

UPDATE _stg_relatert_person
SET navn = pg_temp._mask_name(navn)
WHERE navn IS NOT NULL AND BTRIM(navn) <> '';
EOF

    if [[ "$DELETE_EXISTING" == "true" ]]; then
        cat >> "$batch_dir/import.sql" <<'EOF'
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

    if [[ "$use_direct" == "true" ]]; then
        cat >> "$batch_dir/import.sql" <<EOF
INSERT INTO grunnlagspakke SELECT * FROM _stg_grunnlagspakke ON CONFLICT (grunnlagspakke_id) DO NOTHING;
INSERT INTO ainntekt SELECT * FROM _stg_ainntekt ON CONFLICT (inntekt_id) DO NOTHING;
INSERT INTO ainntektspost SELECT * FROM _stg_ainntektspost ON CONFLICT (inntektspost_id) DO NOTHING;
INSERT INTO skattegrunnlag SELECT * FROM _stg_skattegrunnlag ON CONFLICT (skattegrunnlag_id) DO NOTHING;
INSERT INTO skattegrunnlagspost SELECT * FROM _stg_skattegrunnlagspost ON CONFLICT (skattegrunnlagspost_id) DO NOTHING;
INSERT INTO utvidet_barnetrygd_og_smaabarnstillegg SELECT * FROM _stg_ubst ON CONFLICT (ubst_id) DO NOTHING;
INSERT INTO barnetillegg SELECT * FROM _stg_barnetillegg ON CONFLICT (barnetillegg_id) DO NOTHING;
INSERT INTO kontantstotte SELECT * FROM _stg_kontantstotte ON CONFLICT (kontantstotte_id) DO NOTHING;
INSERT INTO sivilstand SELECT * FROM _stg_sivilstand ON CONFLICT (sivilstand_id) DO NOTHING;
INSERT INTO barnetilsyn SELECT * FROM _stg_barnetilsyn ON CONFLICT (barnetilsyn_id) DO NOTHING;
INSERT INTO relatert_person SELECT * FROM _stg_relatert_person ON CONFLICT (relatert_person_id) DO NOTHING;

\copy (SELECT (SELECT COUNT(*) FROM _stg_grunnlagspakke), (SELECT COUNT(*) FROM _stg_grunnlagspakke), 0, (SELECT COUNT(*) FROM _stg_ainntekt), (SELECT COUNT(*) FROM _stg_ainntektspost), (SELECT COUNT(*) FROM _stg_skattegrunnlag), (SELECT COUNT(*) FROM _stg_skattegrunnlagspost), (SELECT COUNT(*) FROM _stg_ubst), (SELECT COUNT(*) FROM _stg_barnetillegg), (SELECT COUNT(*) FROM _stg_kontantstotte), (SELECT COUNT(*) FROM _stg_sivilstand), (SELECT COUNT(*) FROM _stg_barnetilsyn), (SELECT COUNT(*) FROM _stg_relatert_person)) TO '$TMPDIR/stats_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF
    else
        cat >> "$batch_dir/import.sql" <<EOF
CREATE TEMP TABLE _new_gp ON COMMIT DROP AS
SELECT s.grunnlagspakke_id
FROM _stg_grunnlagspakke s
LEFT JOIN grunnlagspakke existing ON existing.grunnlagspakke_id = s.grunnlagspakke_id
WHERE existing.grunnlagspakke_id IS NULL;

CREATE TEMP TABLE _skipped_gp ON COMMIT DROP AS
SELECT s.grunnlagspakke_id
FROM _stg_grunnlagspakke s
JOIN grunnlagspakke existing ON existing.grunnlagspakke_id = s.grunnlagspakke_id;

INSERT INTO grunnlagspakke
SELECT s.* FROM _stg_grunnlagspakke s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
ON CONFLICT (grunnlagspakke_id) DO NOTHING;

-- Allocate fresh child IDs from target identity sequences so existing rows in target
-- belonging to other grunnlagspakker never collide with source child PKs.
CREATE TEMP TABLE _map_ainntekt ON COMMIT DROP AS
SELECT
    s.inntekt_id AS old_id,
    nextval(pg_get_serial_sequence('ainntekt', 'inntekt_id'))::integer AS new_id
FROM _stg_ainntekt s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id;

CREATE TEMP TABLE _ins_ainntekt (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO ainntekt (
        inntekt_id, grunnlagspakke_id, person_id, periode_fra, periode_til,
        aktiv, bruk_fra, bruk_til, hentet_tidspunkt
    )
    SELECT
        m.new_id, s.grunnlagspakke_id, s.person_id, s.periode_fra, s.periode_til,
        s.aktiv, s.bruk_fra, s.bruk_til, s.hentet_tidspunkt
    FROM _stg_ainntekt s
    JOIN _map_ainntekt m ON m.old_id = s.inntekt_id
    RETURNING inntekt_id
)
INSERT INTO _ins_ainntekt SELECT inntekt_id FROM ins;

CREATE TEMP TABLE _ins_ainntektspost (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO ainntektspost (
        inntekt_id, utbetalingsperiode, opptjeningsperiode_fra, opptjeningsperiode_til,
        opplysningspliktig_id, virksomhet_id, inntekt_type, fordel_type, beskrivelse,
        belop, etterbetalingsperiode_fra, etterbetalingsperiode_til
    )
    SELECT
        m.new_id, s.utbetalingsperiode, s.opptjeningsperiode_fra, s.opptjeningsperiode_til,
        s.opplysningspliktig_id, s.virksomhet_id, s.inntekt_type, s.fordel_type, s.beskrivelse,
        s.belop, s.etterbetalingsperiode_fra, s.etterbetalingsperiode_til
    FROM _stg_ainntektspost s
    JOIN _map_ainntekt m ON m.old_id = s.inntekt_id
    RETURNING inntektspost_id
)
INSERT INTO _ins_ainntektspost SELECT inntektspost_id FROM ins;

CREATE TEMP TABLE _map_skattegrunnlag ON COMMIT DROP AS
SELECT
    s.skattegrunnlag_id AS old_id,
    nextval(pg_get_serial_sequence('skattegrunnlag', 'skattegrunnlag_id'))::integer AS new_id
FROM _stg_skattegrunnlag s
JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id;

CREATE TEMP TABLE _ins_skattegrunnlag (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO skattegrunnlag (
        skattegrunnlag_id, grunnlagspakke_id, person_id, periode_fra, periode_til,
        aktiv, bruk_fra, bruk_til, hentet_tidspunkt
    )
    SELECT
        m.new_id, s.grunnlagspakke_id, s.person_id, s.periode_fra, s.periode_til,
        s.aktiv, s.bruk_fra, s.bruk_til, s.hentet_tidspunkt
    FROM _stg_skattegrunnlag s
    JOIN _map_skattegrunnlag m ON m.old_id = s.skattegrunnlag_id
    RETURNING skattegrunnlag_id
)
INSERT INTO _ins_skattegrunnlag SELECT skattegrunnlag_id FROM ins;

CREATE TEMP TABLE _ins_skattegrunnlagspost (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO skattegrunnlagspost (
        skattegrunnlag_id, skattegrunnlag_type, inntekt_type, belop
    )
    SELECT
        m.new_id, s.skattegrunnlag_type, s.inntekt_type, s.belop
    FROM _stg_skattegrunnlagspost s
    JOIN _map_skattegrunnlag m ON m.old_id = s.skattegrunnlag_id
    RETURNING skattegrunnlagspost_id
)
INSERT INTO _ins_skattegrunnlagspost SELECT skattegrunnlagspost_id FROM ins;

CREATE TEMP TABLE _ins_ubst (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO utvidet_barnetrygd_og_smaabarnstillegg (
        grunnlagspakke_id, person_id, type, periode_fra, periode_til,
        aktiv, bruk_fra, bruk_til, belop, manuelt_beregnet, delt_bosted, hentet_tidspunkt
    )
    SELECT
        s.grunnlagspakke_id, s.person_id, s.type, s.periode_fra, s.periode_til,
        s.aktiv, s.bruk_fra, s.bruk_til, s.belop, s.manuelt_beregnet, s.delt_bosted, s.hentet_tidspunkt
    FROM _stg_ubst s
    JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
    RETURNING ubst_id
)
INSERT INTO _ins_ubst SELECT ubst_id FROM ins;

CREATE TEMP TABLE _ins_barnetillegg (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO barnetillegg (
        grunnlagspakke_id, part_person_id, barn_person_id, barnetillegg_type,
        periode_fra, periode_til, aktiv, bruk_fra, bruk_til,
        belop_brutto, barn_type, hentet_tidspunkt
    )
    SELECT
        s.grunnlagspakke_id, s.part_person_id, s.barn_person_id, s.barnetillegg_type,
        s.periode_fra, s.periode_til, s.aktiv, s.bruk_fra, s.bruk_til,
        s.belop_brutto, s.barn_type, s.hentet_tidspunkt
    FROM _stg_barnetillegg s
    JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
    RETURNING barnetillegg_id
)
INSERT INTO _ins_barnetillegg SELECT barnetillegg_id FROM ins;

CREATE TEMP TABLE _ins_kontantstotte (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO kontantstotte (
        grunnlagspakke_id, part_person_id, barn_person_id, periode_fra, periode_til,
        aktiv, bruk_fra, bruk_til, belop, hentet_tidspunkt
    )
    SELECT
        s.grunnlagspakke_id, s.part_person_id, s.barn_person_id, s.periode_fra, s.periode_til,
        s.aktiv, s.bruk_fra, s.bruk_til, s.belop, s.hentet_tidspunkt
    FROM _stg_kontantstotte s
    JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
    RETURNING kontantstotte_id
)
INSERT INTO _ins_kontantstotte SELECT kontantstotte_id FROM ins;

CREATE TEMP TABLE _ins_sivilstand (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO sivilstand (
        grunnlagspakke_id, person_id, periode_fra, periode_til, sivilstand,
        aktiv, bruk_fra, bruk_til, opprettet_av, hentet_tidspunkt
    )
    SELECT
        s.grunnlagspakke_id, s.person_id, s.periode_fra, s.periode_til, s.sivilstand,
        s.aktiv, s.bruk_fra, s.bruk_til, s.opprettet_av, s.hentet_tidspunkt
    FROM _stg_sivilstand s
    JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
    RETURNING sivilstand_id
)
INSERT INTO _ins_sivilstand SELECT sivilstand_id FROM ins;

CREATE TEMP TABLE _ins_barnetilsyn (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO barnetilsyn (
        grunnlagspakke_id, part_person_id, barn_person_id, periode_fra, periode_til,
        aktiv, bruk_fra, bruk_til, belop, tilsyntype, skolealder, hentet_tidspunkt
    )
    SELECT
        s.grunnlagspakke_id, s.part_person_id, s.barn_person_id, s.periode_fra, s.periode_til,
        s.aktiv, s.bruk_fra, s.bruk_til, s.belop, s.tilsyntype, s.skolealder, s.hentet_tidspunkt
    FROM _stg_barnetilsyn s
    JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
    RETURNING barnetilsyn_id
)
INSERT INTO _ins_barnetilsyn SELECT barnetilsyn_id FROM ins;

CREATE TEMP TABLE _ins_relatert_person (id integer) ON COMMIT DROP;
WITH ins AS (
    INSERT INTO relatert_person (
        grunnlagspakke_id, part_person_id, relatert_person_person_id, navn, fodselsdato,
        er_barn_av_bm_bp, husstandsmedlem_periode_fra, husstandsmedlem_periode_til,
        aktiv, bruk_fra, bruk_til, hentet_tidspunkt
    )
    SELECT
        s.grunnlagspakke_id, s.part_person_id, s.relatert_person_person_id, s.navn, s.fodselsdato,
        s.er_barn_av_bm_bp, s.husstandsmedlem_periode_fra, s.husstandsmedlem_periode_til,
        s.aktiv, s.bruk_fra, s.bruk_til, s.hentet_tidspunkt
    FROM _stg_relatert_person s
    JOIN _new_gp n ON n.grunnlagspakke_id = s.grunnlagspakke_id
    RETURNING relatert_person_id
)
INSERT INTO _ins_relatert_person SELECT relatert_person_id FROM ins;

\copy (SELECT (SELECT COUNT(*) FROM _stg_grunnlagspakke), (SELECT COUNT(*) FROM _new_gp), (SELECT COUNT(*) FROM _skipped_gp), (SELECT COUNT(*) FROM _ins_ainntekt), (SELECT COUNT(*) FROM _ins_ainntektspost), (SELECT COUNT(*) FROM _ins_skattegrunnlag), (SELECT COUNT(*) FROM _ins_skattegrunnlagspost), (SELECT COUNT(*) FROM _ins_ubst), (SELECT COUNT(*) FROM _ins_barnetillegg), (SELECT COUNT(*) FROM _ins_kontantstotte), (SELECT COUNT(*) FROM _ins_sivilstand), (SELECT COUNT(*) FROM _ins_barnetilsyn), (SELECT COUNT(*) FROM _ins_relatert_person)) TO '$TMPDIR/stats_${batch_num}.tsv' WITH (FORMAT text)

${END_TX}
EOF
    fi

    run_fifo_stream_pair "$SOURCE_URL" "$batch_dir/export.sql" "$TARGET_URL" "$batch_dir/import.sql"
    rm -rf "$batch_dir"
    local mode_tag="stream-merge"
    [[ "$use_direct" == "true" ]] && mode_tag="stream-direct"
    progress_write_meta "$meta_file" "active" "$batch_num" "$((SECONDS - t_start))" "[${mode_tag}] (${batch_count} grunnlagspakker)"
}

# Step 1: Plan batches from source
echo ""
echo "[1/2] Planning batches from source '${SOURCE_DB_NAME}' (batch size ${BATCH_SIZE}, jobs ${JOBS})..."

if [[ "$COPY_ALL" == "true" ]]; then
    IFS=$'\t' read -r SRC_HAS_GP SRC_MIN_GP SRC_MAX_GP <<< "$(psql_source -Atq -F $'\t' -c "
        SELECT
            CASE WHEN EXISTS (SELECT 1 FROM grunnlagspakke LIMIT 1) THEN 1 ELSE 0 END,
            COALESCE(MIN(grunnlagspakke_id), 0),
            COALESCE(MAX(grunnlagspakke_id), 0)
        FROM grunnlagspakke;
    ")"
    generate_id_range_batches "$SRC_HAS_GP" "$SRC_MIN_GP" "$SRC_MAX_GP" "$BATCH_SIZE" "$TMPDIR/batch_ranges.tsv"

    TOTAL_BATCHES="$(wc -l < "$TMPDIR/batch_ranges.tsv" | tr -d ' ')"
    ALLOWED_COUNT="$((TOTAL_BATCHES > 0 ? (SRC_MAX_GP - SRC_MIN_GP + 1) : 0))"
else
    psql_source -Atq -c "
        SELECT gp.grunnlagspakke_id
        FROM grunnlagspakke gp
        WHERE ${SCOPE_WHERE}
        ORDER BY gp.grunnlagspakke_id;
    " > "$TMPDIR/eligible_gp_ids.txt"

    ALLOWED_COUNT="$(wc -l < "$TMPDIR/eligible_gp_ids.txt" | tr -d ' ')"
fi

if [[ "$ALLOWED_COUNT" -eq 0 ]]; then
    echo "No grunnlagspakker found matching scope (${MODE_DISPLAY}). Nothing written to ${TARGET_DB_NAME}."
    exit 0
fi

# Step 2: Export -> import in parallel per batch
if [[ "$COPY_ALL" == "true" ]]; then
    echo ""
    echo "[2/2] Copying ${ALLOWED_COUNT} grunnlagspakker into '${TARGET_DB_NAME}' (${TOTAL_BATCHES} batch(es), ${JOBS} parallel worker(s))..."
    worker_pool_init "$JOBS"
    progress_init "$TOTAL_BATCHES"
    while IFS=$'\t' read -r batch_num first_id last_id batch_count; do
        worker_pool_wait_for_slot
        process_grunnlag_batch "$batch_num" "$TOTAL_BATCHES" "$batch_count" "range" "$first_id" "$last_id" &
        worker_pool_register "$!" "$TMPDIR/meta_${batch_num}.tsv"
    done < "$TMPDIR/batch_ranges.tsv"
    worker_pool_wait_all
else
    split_ids_into_batches "$TMPDIR/eligible_gp_ids.txt" "$BATCH_SIZE" "$TMPDIR/gp_batch"
    BATCH_FILES=("$TMPDIR"/gp_batch_*.ids)
    TOTAL_BATCHES="${#BATCH_FILES[@]}"
    echo ""
    echo "[2/2] Copying ${ALLOWED_COUNT} grunnlagspakker into '${TARGET_DB_NAME}' (${TOTAL_BATCHES} batch(es), ${JOBS} parallel worker(s))..."
    worker_pool_init "$JOBS"
    progress_init "$TOTAL_BATCHES"
    BATCH_NUM=0
    for batch_file in "${BATCH_FILES[@]}"; do
        BATCH_NUM=$((BATCH_NUM + 1))
        BATCH_COUNT="$(wc -l < "$batch_file" | tr -d ' ')"
        BATCH_IDS="$(join_ids_csv "$batch_file")"
        worker_pool_wait_for_slot
        process_grunnlag_batch "$BATCH_NUM" "$TOTAL_BATCHES" "$BATCH_COUNT" "ids" "$BATCH_IDS" "" &
        worker_pool_register "$!" "$TMPDIR/meta_${BATCH_NUM}.tsv"
    done
    worker_pool_wait_all
fi

if [[ "$DRY_RUN" != "true" ]]; then
    echo "  Syncing identity sequences..."
    psql_target -q -c "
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
    "
fi

SUMMARY_LINE="$(awk -F'\t' '{for(i=1;i<=13;i++) s[i]+=$i} END {printf "%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\n", s[1],s[2],s[3],s[4],s[5],s[6],s[7],s[8],s[9],s[10],s[11],s[12],s[13]}' "$TMPDIR"/stats_*.tsv)"
IFS=$'\t' read -r TOT_STG_GP TOT_INS_GP TOT_SKIP_GP TOT_AINN TOT_AINNP TOT_SKATT TOT_SKATTP TOT_UBST TOT_BTIL TOT_KONT TOT_SIV TOT_BTSYN TOT_REL <<< "$SUMMARY_LINE"

echo ""
echo "  Summary:"
echo "    grunnlagspakke:     staged=${TOT_STG_GP}, inserted=${TOT_INS_GP}, skipped_existing=${TOT_SKIP_GP}"
echo "    ainntekt:           inserted=${TOT_AINN} (ainntektspost=${TOT_AINNP})"
echo "    skattegrunnlag:     inserted=${TOT_SKATT} (skattegrunnlagspost=${TOT_SKATTP})"
echo "    ubst:               inserted=${TOT_UBST}"
echo "    barnetillegg:       inserted=${TOT_BTIL}"
echo "    kontantstotte:      inserted=${TOT_KONT}"
echo "    sivilstand:         inserted=${TOT_SIV}"
echo "    barnetilsyn:        inserted=${TOT_BTSYN}"
echo "    relatert_person:    inserted=${TOT_REL}"

if [[ "$TOT_SKIP_GP" -gt 0 ]]; then
    echo "NOTE: ${TOT_SKIP_GP} grunnlagspakke(r) already existed in target and were skipped. Pass --delete to replace them." >&2
fi

if [[ "$DRY_RUN" == "true" ]]; then
    echo "DRY RUN completed successfully (all changes rolled back)."
else
    echo "Copy completed successfully into '${TARGET_DB_NAME}'."
fi
