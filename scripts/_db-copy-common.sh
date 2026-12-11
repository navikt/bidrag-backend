#!/usr/bin/env bash
# Shared helper functions for bidrag database copy scripts.
# Sourced by copy-vedtak.sh, copy-belopshistorikk.sh,
# copy-behandling.sh, and copy-grunnlag.sh.

BLOCKED_ENHETER="'2103', '4883'"
_DB_COPY_REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

to_lower() {
    printf '%s' "$1" | tr '[:upper:]' '[:lower:]'
}

# Split a file with one integer ID per line into batch files (<prefix>_000001.ids, ...).
split_ids_into_batches() {
    local ids_file="$1"
    local batch_size="$2"
    local out_prefix="$3"
    awk -v bs="$batch_size" -v prefix="$out_prefix" '
        NF > 0 {
            idx = int((NR - 1) / bs) + 1
            file = sprintf("%s_%06d.ids", prefix, idx)
            print $1 >> file
            if (NR % bs == 0) close(file)
        }
    ' "$ids_file"
}

# Join a newline-delimited IDs file into a single comma-separated string.
join_ids_csv() {
    paste -sd ',' "$1"
}

# Move (first batch) or append (subsequent batches) a batch CSV into the combined CSV.
append_batch_csv() {
    local src="$1"
    local dst="$2"
    local is_first="$3"
    if [[ "$is_first" == "true" ]]; then
        mv "$src" "$dst"
    else
        cat "$src" >> "$dst"
        rm -f "$src"
    fi
}

# Bash 3.2-compatible parallel worker pool (no wait -n required) with progress & ETA tracking.
_WORKER_PIDS=()
_WORKER_METAS=()
_WORKER_FAILED=0
_WORKER_MAX_JOBS=1

_COPY_CLEANUP_DIR=""
_COPY_CLEANUP_DONE=0

_kill_pid_tree() {
    local pid="$1"
    local child
    for child in $(pgrep -P "$pid" 2>/dev/null || true); do
        _kill_pid_tree "$child"
    done
    kill "$pid" 2>/dev/null || true
}

_copy_cleanup() {
    [[ "$_COPY_CLEANUP_DONE" -eq 1 ]] && return 0
    _COPY_CLEANUP_DONE=1
    local pid
    for pid in "${_WORKER_PIDS[@]+"${_WORKER_PIDS[@]}"}"; do
        _kill_pid_tree "$pid"
    done
    for pid in "${_WORKER_PIDS[@]+"${_WORKER_PIDS[@]}"}"; do
        wait "$pid" 2>/dev/null || true
    done
    if [[ -n "$_COPY_CLEANUP_DIR" && -d "$_COPY_CLEANUP_DIR" ]]; then
        rm -rf "$_COPY_CLEANUP_DIR"
    fi
}

setup_copy_cleanup() {
    _COPY_CLEANUP_DIR="$1"
    _COPY_CLEANUP_DONE=0
    trap '_copy_cleanup' EXIT
    trap '_copy_cleanup; exit 130' INT
    trap '_copy_cleanup; exit 143' TERM
}

format_duration() {
    local total_s="$1"
    if [[ "$total_s" -lt 60 ]]; then
        printf '%ds' "$total_s"
    elif [[ "$total_s" -lt 3600 ]]; then
        printf '%dm %02ds' "$((total_s / 60))" "$((total_s % 60))"
    else
        printf '%dh %02dm' "$((total_s / 3600))" "$(((total_s % 3600) / 60))"
    fi
}

_PROG_TOTAL=0
_PROG_LABEL=""
_PROG_DONE=0
_PROG_ACTIVE_DONE=0
_PROG_START_SEC=0
_PROG_ACTIVE_DURS=()
_PROG_WINDOW_SIZE=20

progress_init() {
    _PROG_TOTAL="${1:-0}"
    _PROG_LABEL="${2:-}"
    _PROG_DONE=0
    _PROG_ACTIVE_DONE=0
    _PROG_START_SEC=$SECONDS
    _PROG_ACTIVE_DURS=()
}

progress_write_meta() {
    local meta_file="$1"
    local status="$2"
    local batch_num="$3"
    local dur_s="$4"
    local detail="$5"
    printf '%s\t%s\t%s\t%s\n' "$status" "$batch_num" "$dur_s" "$detail" > "$meta_file"
}

progress_record_batch() {
    local meta_file="$1"
    [[ -f "$meta_file" ]] || return 0

    local status batch_num dur_s detail
    IFS=$'\t' read -r status batch_num dur_s detail < "$meta_file"
    rm -f "$meta_file"

    _PROG_DONE=$((_PROG_DONE + 1))

    if [[ "$status" == "empty" ]]; then
        return 0
    fi

    if [[ "$status" == "active" ]]; then
        _PROG_ACTIVE_DONE=$((_PROG_ACTIVE_DONE + 1))
        _PROG_ACTIVE_DURS+=("$dur_s")
        if [[ "${#_PROG_ACTIVE_DURS[@]}" -gt "$_PROG_WINDOW_SIZE" ]]; then
            _PROG_ACTIVE_DURS=("${_PROG_ACTIVE_DURS[@]:1}")
        fi
    fi

    local pct=100
    if [[ "$_PROG_TOTAL" -gt 0 ]]; then
        pct=$(( (_PROG_DONE * 100) / _PROG_TOTAL ))
    fi

    local elapsed_s=$((SECONDS - _PROG_START_SEC))
    local elapsed_str
    elapsed_str="$(format_duration "$elapsed_s")"

    local remaining=$((_PROG_TOTAL - _PROG_DONE))
    local eta_str="calculating..."
    if [[ "$remaining" -le 0 ]]; then
        eta_str="0s"
    elif [[ "$_PROG_ACTIVE_DONE" -gt 0 ]]; then
        local sum_durs=0 d
        for d in "${_PROG_ACTIVE_DURS[@]+"${_PROG_ACTIVE_DURS[@]}"}"; do
            sum_durs=$((sum_durs + d))
        done
        local win_cnt="${#_PROG_ACTIVE_DURS[@]}"
        local eff_jobs="$_WORKER_MAX_JOBS"
        [[ "$eff_jobs" -lt 1 ]] && eff_jobs=1
        [[ "$remaining" -lt "$eff_jobs" ]] && eff_jobs="$remaining"
        local eta_s=$(( (sum_durs * remaining) / (win_cnt * eff_jobs) ))
        if [[ "$eta_s" -eq 0 && "$remaining" -gt 0 ]]; then
            eta_str="<1s"
        else
            eta_str="~$(format_duration "$eta_s")"
        fi
    fi

    local prefix="${_PROG_LABEL}${_PROG_DONE}/${_PROG_TOTAL} | ${pct}%"
    if [[ "$status" == "skipped" ]]; then
        echo "  [${prefix}] Batch ${batch_num} ${detail} — elapsed ${elapsed_str}, ETA ${eta_str}"
    else
        echo "  [${prefix}] Batch ${batch_num} done in ${dur_s}s ${detail} — elapsed ${elapsed_str}, ETA ${eta_str}"
    fi
}

worker_pool_init() {
    _WORKER_PIDS=()
    _WORKER_METAS=()
    _WORKER_FAILED=0
    _WORKER_MAX_JOBS="${1:-1}"
}

worker_pool_reap() {
    local still_pids=()
    local still_metas=()
    local i pid meta
    local count="${#_WORKER_PIDS[@]}"
    for ((i = 0; i < count; i++)); do
        pid="${_WORKER_PIDS[$i]}"
        meta="${_WORKER_METAS[$i]}"
        if kill -0 "$pid" 2>/dev/null; then
            still_pids+=("$pid")
            still_metas+=("$meta")
        else
            if wait "$pid"; then
                if [[ -n "$meta" && -f "$meta" ]]; then
                    progress_record_batch "$meta"
                fi
            else
                _WORKER_FAILED=1
            fi
        fi
    done
    _WORKER_PIDS=("${still_pids[@]+"${still_pids[@]}"}")
    _WORKER_METAS=("${still_metas[@]+"${still_metas[@]}"}")
}

worker_pool_wait_for_slot() {
    local max_jobs="${1:-$_WORKER_MAX_JOBS}"
    while [[ "${#_WORKER_PIDS[@]}" -ge "$max_jobs" ]]; do
        worker_pool_reap
        if [[ "${#_WORKER_PIDS[@]}" -ge "$max_jobs" ]]; then
            sleep 0.1
        fi
    done
}

worker_pool_register() {
    local pid="$1"
    local meta="${2:-}"
    _WORKER_PIDS+=("$pid")
    _WORKER_METAS+=("$meta")
}

worker_pool_wait_all() {
    while [[ "${#_WORKER_PIDS[@]}" -gt 0 ]]; do
        worker_pool_reap
        if [[ "${#_WORKER_PIDS[@]}" -gt 0 ]]; then
            sleep 0.1
        fi
    done
    return "$_WORKER_FAILED"
}

# Read a top-level or 2-level dotted key (e.g. "dbname" or "database.dbname") from a YAML file.
nais_yaml_get_value() {
    local file="$1"
    local key="$2"
    [[ -f "$file" ]] || return 1

    awk -v key="$key" '
        function clean(v) {
            sub(/[[:space:]]*#.*/, "", v)
            gsub(/^[[:space:]]+|[[:space:]]+$/, "", v)
            gsub(/^["'\'']|["'\'']$/, "", v)
            return v
        }
        BEGIN {
            n = split(key, parts, ".")
            in_parent = 0
        }
        {
            if (n == 1) {
                if ($0 ~ "^" parts[1] ":[[:space:]]*") {
                    val = $0
                    sub("^" parts[1] ":[[:space:]]*", "", val)
                    print clean(val)
                    exit
                }
            } else {
                if ($0 ~ "^" parts[1] ":[[:space:]]*$") {
                    in_parent = 1
                    next
                }
                if (in_parent) {
                    if ($0 ~ /^[^[:space:]#]/) {
                        in_parent = 0
                    } else if ($0 ~ "^[[:space:]]+" parts[2] ":[[:space:]]*") {
                        val = $0
                        sub("^[[:space:]]+" parts[2] ":[[:space:]]*", "", val)
                        print clean(val)
                        exit
                    }
                }
            }
        }
    ' "$file"
}

# Locate the Nais env file for <app> and <env> (prod|q1|q2).
# Supports both q1/q2 naming (vedtak, behandling, belopshistorikk) and feature/main naming (grunnlag).
resolve_nais_env_file() {
    local app="$1"
    local env="$2"
    local dir="${_DB_COPY_REPO_ROOT}/.nais/${app}"

    if [[ -f "${dir}/${env}.yaml" ]]; then
        printf '%s' "${dir}/${env}.yaml"
        return 0
    fi
    if [[ "$env" == "q1" && -f "${dir}/feature.yaml" ]]; then
        printf '%s' "${dir}/feature.yaml"
        return 0
    fi
    if [[ "$env" == "q2" && -f "${dir}/main.yaml" ]]; then
        printf '%s' "${dir}/main.yaml"
        return 0
    fi
    return 1
}

# Resolve the Cloud SQL database name for <app> in <env> (prod|q1|q2) from .nais/<app>/nais.yaml + <env>.yaml.
resolve_nais_db_name() {
    local app="$1"
    local env="$2"
    local fallback="${3:-}"
    local nais_file="${_DB_COPY_REPO_ROOT}/.nais/${app}/nais.yaml"
    local env_file=""
    env_file="$(resolve_nais_env_file "$app" "$env" || true)"

    if [[ -f "$nais_file" ]]; then
        local db_expr
        db_expr="$(awk '
            /^[[:space:]]+databases:[[:space:]]*$/ { in_dbs = 1; next }
            in_dbs && /^[[:space:]]+-[[:space:]]*name:[[:space:]]*/ {
                val = $0
                sub(/^[[:space:]]+-[[:space:]]*name:[[:space:]]*/, "", val)
                sub(/[[:space:]]*#.*/, "", val)
                gsub(/^[[:space:]]+|[[:space:]]+$/, "", val)
                gsub(/^["'\'']|["'\'']$/, "", val)
                print val
                exit
            }
            in_dbs && /^[[:space:]]*[a-zA-Z0-9_-]+:/ && $0 !~ /^[[:space:]]+-/ { in_dbs = 0 }
        ' "$nais_file")"

        if [[ -n "$db_expr" ]]; then
            if [[ "$db_expr" =~ ^\{\{[[:space:]]*([A-Za-z0-9_.-]+)[[:space:]]*\}\}$ ]]; then
                local var_key="${BASH_REMATCH[1]}"
                local resolved=""
                if [[ -n "$env_file" ]]; then
                    resolved="$(nais_yaml_get_value "$env_file" "$var_key")"
                fi
                if [[ -n "$resolved" ]]; then
                    printf '%s' "$resolved"
                    return 0
                fi
            else
                printf '%s' "$db_expr"
                return 0
            fi
        fi
    fi

    printf '%s' "$fallback"
}

resolve_nais_app_name() {
    local app="$1"
    local env="$2"
    local fallback="${3:-$app}"
    local env_file=""
    env_file="$(resolve_nais_env_file "$app" "$env" || true)"
    local resolved=""
    if [[ -n "$env_file" ]]; then
        resolved="$(nais_yaml_get_value "$env_file" "name")"
    fi
    printf '%s' "${resolved:-$fallback}"
}

resolve_local_db_name() {
    local app="$1"
    local fallback="${2:-${app}-q1}"
    local compose_file="${_DB_COPY_REPO_ROOT}/apps/${app}/docker-compose.yaml"
    if [[ -f "$compose_file" ]]; then
        local resolved
        resolved="$(awk '
            /POSTGRES_DB[[:space:]]*[:=]/ {
                val = $0
                sub(/.*POSTGRES_DB[[:space:]]*[:=][[:space:]]*/, "", val)
                sub(/[[:space:]]*#.*/, "", val)
                gsub(/^[[:space:]]+|[[:space:]]+$/, "", val)
                gsub(/^["'\'']|["'\'']$/, "", val)
                print val
                exit
            }
        ' "$compose_file")"
        if [[ -n "$resolved" ]]; then
            printf '%s' "$resolved"
            return 0
        fi
    fi
    printf '%s' "$fallback"
}

normalize_db_target() {
    local url="$1"
    url="${url#postgresql://}"
    url="${url#postgres://}"
    url="${url%%\?*}"
    url="${url##*@}"
    to_lower "$url"
}

sanitize_db_url() {
    local url="$1"
    # Mask password in user:password@host and password=... query parameters
    url="$(printf '%s' "$url" | sed -E 's|(://[^:/@?]+):[^/@?]+@|\1:***@|g; s|([?&]password=)[^&]*|\1***|gi')"
    printf '%s' "$url"
}

build_pg_url() {
    local host="${1:-localhost}"
    local port="$2"
    local db="$3"
    local user="${4:-}"
    local url="postgresql://${host}:${port}/${db}"
    if [[ -n "$user" ]]; then
        url="${url}?user=${user}"
    fi
    printf '%s' "$url"
}

default_nav_email() {
    local email=""
    if command -v gcloud >/dev/null 2>&1; then
        email="$(gcloud config get-value account 2>/dev/null | tr -d '[:space:]' || true)"
        if [[ "$(to_lower "$email")" == *@nav.no ]]; then
            printf '%s' "$email"
            return 0
        fi
    fi
    if command -v git >/dev/null 2>&1; then
        email="$(git config user.email 2>/dev/null | tr -d '[:space:]' || true)"
        if [[ "$(to_lower "$email")" == *@nav.no ]]; then
            printf '%s' "$email"
            return 0
        fi
    fi
}

resolve_local_db_port() {
    local app="$1"
    local fallback="${2:-5454}"
    local compose_file="${_DB_COPY_REPO_ROOT}/apps/${app}/docker-compose.yaml"
    if [[ -f "$compose_file" ]]; then
        local resolved
        resolved="$(awk '
            /^[[:space:]]*-[[:space:]]*["'\'']?[0-9]+:5432["'\'']?/ {
                val = $0
                sub(/^[[:space:]]*-[[:space:]]*["'\'']?/, "", val)
                sub(/:5432.*/, "", val)
                print val
                exit
            }
        ' "$compose_file")"
        if [[ -n "$resolved" ]]; then
            printf '%s' "$resolved"
            return 0
        fi
    fi
    printf '%s' "$fallback"
}

print_local_postgres_start_cmd() {
    local app="$1"
    local port="${2:-$(resolve_local_db_port "$app" 5454)}"
    local db="${3:-$(resolve_local_db_name "$app" "${app}-q1")}"
    local compose_file="${_DB_COPY_REPO_ROOT}/apps/${app}/docker-compose.yaml"

    if [[ -f "$compose_file" ]] && grep -qE '^[[:space:]]+database:[[:space:]]*$' "$compose_file"; then
        cat <<EOF
  docker compose -f apps/${app}/docker-compose.yaml up -d database
EOF
    else
        cat <<EOF
  docker run -d --name ${app}-db -p ${port}:5432 -e POSTGRES_USER=cloudsqliamuser -e POSTGRES_PASSWORD=admin -e POSTGRES_DB=${db} postgres:16
EOF
    fi
}

print_nais_proxy_commands() {
    local app="$1"
    local prod_port="${2:-5552}"
    local q1_port="${3:-5553}"
    local q2_port="${4:-5554}"

    local prod_app q1_app q2_app prod_db q1_db q2_db local_db local_port
    prod_app="$(resolve_nais_app_name "$app" "prod" "$app")"
    q1_app="$(resolve_nais_app_name "$app" "q1" "${app}-q1")"
    q2_app="$(resolve_nais_app_name "$app" "q2" "${app}-q2")"
    prod_db="$(resolve_nais_db_name "$app" "prod" "${app}-prod")"
    q1_db="$(resolve_nais_db_name "$app" "q1" "${app}-q1")"
    q2_db="$(resolve_nais_db_name "$app" "q2" "${app}-q2")"
    local_db="$(resolve_local_db_name "$app" "$q1_db")"
    local_port="$(resolve_local_db_port "$app" 5454)"

    cat <<EOF
Nais postgres proxy commands for ${app}:
  # Prod (read-only source, db: ${prod_db}):
  nais postgres proxy ${prod_app} -e prod-gcp -t bidrag -p ${prod_port} -r "Kopiere data fra prod"

  # Q1 (dev-gcp, db: ${q1_db}):
  nais postgres proxy ${q1_app} -e dev-gcp -t bidrag -p ${q1_port} -r "Kopiere data til q1"

  # Q2 (dev-gcp, db: ${q2_db}):
  nais postgres proxy ${q2_app} -e dev-gcp -t bidrag -p ${q2_port} -r "Kopiere data til q2"

  # Local Docker Postgres (db: ${local_db}):
$(print_local_postgres_start_cmd "$app" "$local_port" "$local_db")

Example connection URLs:
  Cloud SQL (via nais proxy): postgresql://localhost:${prod_port}/${prod_db}?user=fornavn.etternavn@nav.no
  Local Docker Postgres:      postgresql://localhost:${local_port}/${local_db}?user=cloudsqliamuser
EOF
}

print_behandling_nais_proxy_commands() {
    print_nais_proxy_commands "bidrag-behandling" "${1:-5542}" "${2:-5543}" "${3:-5544}"
}

prompt_pg_url() {
    local label="$1"
    local default_host="$2"
    local default_port="$3"
    local default_db="$4"
    local default_user="$5"
    local out_var="$6"

    local host port db user
    echo "" >&2
    echo "Configure ${label} PostgreSQL connection:" >&2
    read -r -p "  Host [${default_host}]: " host
    host="${host:-$default_host}"
    read -r -p "  Port [${default_port}]: " port
    port="${port:-$default_port}"
    read -r -p "  Database name [${default_db}]: " db
    db="${db:-$default_db}"
    if [[ -n "$default_user" ]]; then
        read -r -p "  User (email or local user) [${default_user}]: " user
        user="${user:-$default_user}"
    else
        read -r -p "  User (email or local user, empty for default): " user
    fi

    printf -v "$out_var" '%s' "$(build_pg_url "$host" "$port" "$db" "$user")"
}

guided_prompt_source_url() {
    local app="$1"
    local prod_port="$2"
    local prod_db="$3"
    local q1_port="$4"
    local q1_db="$5"
    local q2_port="$6"
    local q2_db="$7"
    local local_port="$8"
    local local_db="$9"
    local default_user="${10:-}"
    local out_var="${11}"

    local nav_email="${default_user:-${LAST_NAV_EMAIL:-$(default_nav_email)}}"
    local choice port db user nais_app nais_env env_label

    echo "" >&2
    echo "Select SOURCE (read-only) database for ${app}:" >&2
    echo "  1) prod      (db: ${prod_db}, nais proxy port ${prod_port})" >&2
    echo "  2) q1        (db: ${q1_db}, nais proxy port ${q1_port})" >&2
    echo "  3) q2        (db: ${q2_db}, nais proxy port ${q2_port})" >&2
    echo "  4) localhost (db: ${local_db}, local Docker Postgres / custom)" >&2
    read -r -p "Choice [1]: " choice
    choice="${choice:-1}"

    case "$choice" in
        1|prod)
            nais_app="$(resolve_nais_app_name "$app" "prod" "$app")"
            nais_env="prod-gcp"
            env_label="prod"
            port="$prod_port"
            db="$prod_db"
            ;;
        2|q1)
            nais_app="$(resolve_nais_app_name "$app" "q1" "${app}-q1")"
            nais_env="dev-gcp"
            env_label="q1"
            port="$q1_port"
            db="$q1_db"
            ;;
        3|q2)
            nais_app="$(resolve_nais_app_name "$app" "q2" "${app}-q2")"
            nais_env="dev-gcp"
            env_label="q2"
            port="$q2_port"
            db="$q2_db"
            ;;
        4|local|localhost|custom)
            echo "" >&2
            echo "Start local Postgres (copy-paste if not already running):" >&2
            print_local_postgres_start_cmd "$app" "$local_port" "$local_db" >&2
            prompt_pg_url "SOURCE (read-only)" "${SOURCE_HOST:-localhost}" "${SOURCE_PORT:-$local_port}" "${SOURCE_DB:-$local_db}" "${default_user:-cloudsqliamuser}" "$out_var"
            return 0
            ;;
        *)
            echo "ERROR: Invalid choice '${choice}'." >&2
            exit 1
            ;;
    esac

    echo "" >&2
    echo "Start SOURCE proxy in another terminal (copy-paste):" >&2
    echo "  nais postgres proxy ${nais_app} -e ${nais_env} -t bidrag -p ${port} -r \"Kopiere data fra ${env_label}\"" >&2
    echo "" >&2
    read -r -p "  Port [${port}]: " input_port
    port="${input_port:-$port}"
    if [[ -n "$nav_email" ]]; then
        read -r -p "  Nav email user [${nav_email}]: " user
        user="${user:-$nav_email}"
    else
        read -r -p "  Nav email user (e.g. fornavn.etternavn@nav.no): " user
    fi
    [[ -n "$user" ]] && LAST_NAV_EMAIL="$user"

    printf -v "$out_var" '%s' "$(build_pg_url "localhost" "$port" "$db" "$user")"
}

guided_prompt_target_url() {
    local app="$1"
    local q1_port="$2"
    local q1_db="$3"
    local q2_port="$4"
    local q2_db="$5"
    local local_port="$6"
    local local_db="$7"
    local default_user="${8:-}"
    local out_var="${9}"

    local nav_email="${default_user:-${LAST_NAV_EMAIL:-$(default_nav_email)}}"
    local choice port db user nais_app env_label

    echo "" >&2
    echo "Select TARGET (write) database for ${app}:" >&2
    echo "  1) localhost (db: ${local_db}, local Docker Postgres port ${local_port})" >&2
    echo "  2) q1        (db: ${q1_db}, nais proxy port ${q1_port})" >&2
    echo "  3) q2        (db: ${q2_db}, nais proxy port ${q2_port})" >&2
    echo "  4) custom" >&2
    read -r -p "Choice [1]: " choice
    choice="${choice:-1}"

    case "$choice" in
        1|local|localhost)
            echo "" >&2
            echo "Start local Postgres (copy-paste if not already running):" >&2
            print_local_postgres_start_cmd "$app" "$local_port" "$local_db" >&2
            echo "" >&2
            read -r -p "  Port [${local_port}]: " input_port
            port="${input_port:-$local_port}"
            read -r -p "  Database name [${local_db}]: " input_db
            db="${input_db:-$local_db}"
            read -r -p "  User [${default_user:-cloudsqliamuser}]: " user
            user="${user:-${default_user:-cloudsqliamuser}}"
            printf -v "$out_var" '%s' "$(build_pg_url "localhost" "$port" "$db" "$user")"
            return 0
            ;;
        2|q1)
            nais_app="$(resolve_nais_app_name "$app" "q1" "${app}-q1")"
            env_label="q1"
            port="$q1_port"
            db="$q1_db"
            ;;
        3|q2)
            nais_app="$(resolve_nais_app_name "$app" "q2" "${app}-q2")"
            env_label="q2"
            port="$q2_port"
            db="$q2_db"
            ;;
        4|custom)
            prompt_pg_url "TARGET (write)" "${TARGET_HOST:-localhost}" "${TARGET_PORT:-$q1_port}" "${TARGET_DB:-$q1_db}" "$default_user" "$out_var"
            return 0
            ;;
        *)
            echo "ERROR: Invalid choice '${choice}'." >&2
            exit 1
            ;;
    esac

    echo "" >&2
    echo "Start TARGET proxy in another terminal (copy-paste):" >&2
    echo "  nais postgres proxy ${nais_app} -e dev-gcp -t bidrag -p ${port} -r \"Kopiere data til ${env_label}\"" >&2
    echo "" >&2
    read -r -p "  Port [${port}]: " input_port
    port="${input_port:-$port}"
    if [[ -n "$nav_email" ]]; then
        read -r -p "  Nav email user [${nav_email}]: " user
        user="${user:-$nav_email}"
    else
        read -r -p "  Nav email user (e.g. fornavn.etternavn@nav.no): " user
    fi
    [[ -n "$user" ]] && LAST_NAV_EMAIL="$user"

    printf -v "$out_var" '%s' "$(build_pg_url "localhost" "$port" "$db" "$user")"
}

GUIDED_USED=false
GUIDED_PROXY_SHOWN=false
LAST_NAV_EMAIL=""

copy_to_clipboard() {
    local text="$1"
    if command -v pbcopy >/dev/null 2>&1; then
        printf '%s' "$text" | pbcopy
        return 0
    elif command -v wl-copy >/dev/null 2>&1; then
        printf '%s' "$text" | wl-copy
        return 0
    elif command -v xclip >/dev/null 2>&1; then
        printf '%s' "$text" | xclip -selection clipboard
        return 0
    elif command -v xsel >/dev/null 2>&1; then
        printf '%s' "$text" | xsel --clipboard --input
        return 0
    elif command -v clip.exe >/dev/null 2>&1; then
        printf '%s' "$text" | clip.exe
        return 0
    fi
    return 1
}

print_reusable_command() {
    local script="$1"
    shift
    local cmd="${BIDRAG_CLI_COMMAND:-$script}"
    local arg
    for arg in "$@"; do
        if [[ "$arg" =~ ^[A-Za-z0-9_./:=@+-]+$ ]]; then
            cmd+=" ${arg}"
        else
            cmd+=" '$(printf '%s' "$arg" | sed "s/'/'\\\\''/g")'"
        fi
    done
    local clip_note=""
    if copy_to_clipboard "$cmd"; then
        clip_note=" (copied to clipboard)"
    fi
    echo "" >&2
    echo "Reusable command${clip_note}:" >&2
    echo "  ${cmd}" >&2
}

finish_guided_setup() {
    if [[ "${GUIDED_USED:-false}" == "true" ]]; then
        print_reusable_command "$@"
        if [[ "${GUIDED_PROXY_SHOWN:-false}" == "true" && -t 0 ]]; then
            echo "" >&2
            read -r -p "Make sure the database/proxy command(s) above are running, then press Enter to continue (Ctrl+C to abort)... " _
        fi
    fi
}

# Build source/target URLs from decomposed flags if full URLs were not provided.
# Resolves default database names from .nais/<app>/{nais,prod,q1,q2}.yaml and docker-compose.yaml.
# Falls back to interactive guided prompts when running in a TTY.
resolve_source_and_target_urls() {
    local app="$1"
    local prod_port="$2"
    local prod_db
    prod_db="$(resolve_nais_db_name "$app" "prod" "${3:-${app}-prod}")"
    local q1_port="$4"
    local q1_db
    q1_db="$(resolve_nais_db_name "$app" "q1" "${5:-${app}-q1}")"
    local q2_port="${6:-$((q1_port + 1))}"
    local q2_db
    q2_db="$(resolve_nais_db_name "$app" "q2" "${7:-${app}-q2}")"
    local local_port="${8:-5454}"
    local local_db
    local_db="$(resolve_local_db_name "$app" "${9:-$q1_db}")"

    local src_user="${SOURCE_USER:-${COMMON_USER:-}}"
    local tgt_user="${TARGET_USER:-${COMMON_USER:-}}"

    if [[ -z "$SOURCE_URL" && ( -n "$SOURCE_PORT" || -n "$SOURCE_DB" ) ]]; then
        SOURCE_URL="$(build_pg_url "${SOURCE_HOST:-localhost}" "${SOURCE_PORT:-$prod_port}" "${SOURCE_DB:-$prod_db}" "$src_user")"
    fi

    if [[ -z "$TARGET_URL" && ( -n "$TARGET_PORT" || -n "$TARGET_DB" ) ]]; then
        TARGET_URL="$(build_pg_url "${TARGET_HOST:-localhost}" "${TARGET_PORT:-$q1_port}" "${TARGET_DB:-$q1_db}" "$tgt_user")"
    fi

    if [[ ( -z "$SOURCE_URL" || -z "$TARGET_URL" ) && -t 0 ]]; then
        if [[ -z "$SOURCE_URL" ]]; then
            guided_prompt_source_url "$app" "$prod_port" "$prod_db" "$q1_port" "$q1_db" "$q2_port" "$q2_db" "$local_port" "$local_db" "$src_user" SOURCE_URL
            GUIDED_USED=true
            GUIDED_PROXY_SHOWN=true
        fi
        if [[ -z "$TARGET_URL" ]]; then
            guided_prompt_target_url "$app" "$q1_port" "$q1_db" "$q2_port" "$q2_db" "$local_port" "$local_db" "$tgt_user" TARGET_URL
            GUIDED_USED=true
            GUIDED_PROXY_SHOWN=true
        fi
    fi
}

psql_readonly_exec() {
    local url="$1"
    shift
    PGOPTIONS="-c default_transaction_read_only=on" \
        psql "$url" -v ON_ERROR_STOP=1 --no-psqlrc "$@"
}

psql_target_exec() {
    local url="$1"
    shift
    if [[ -n "${TARGET_PASSWORD:-}" ]]; then
        PGPASSWORD="$TARGET_PASSWORD" \
            psql "$url" -v ON_ERROR_STOP=1 --no-psqlrc "$@"
    else
        psql "$url" -v ON_ERROR_STOP=1 --no-psqlrc "$@"
    fi
}

ensure_target_password() {
    local url="$1"

    if [[ -n "${TARGET_PASSWORD:-}" || -n "${PGPASSWORD:-}" ]]; then
        return 0
    fi
    if [[ "$url" =~ ://[^:/@?]+:[^/@?]+@ || "$url" =~ [\?\&]password= ]]; then
        return 0
    fi

    local probe_err=""
    if probe_err="$(psql "$url" -w -v ON_ERROR_STOP=1 --no-psqlrc -Atq -c "SELECT 1;" 2>&1 >/dev/null)"; then
        return 0
    fi

    if [[ "$probe_err" == *"no password supplied"* || "$probe_err" == *"fe_sendauth"* || "$probe_err" == *"password authentication failed"* ]]; then
        if [[ -t 0 ]]; then
            read -r -s -p "Password for TARGET database ($(sanitize_db_url "$url")): " TARGET_PASSWORD
            echo "" >&2
        fi
    fi
}

query_db_identity() {
    local mode="$1" # readonly | target
    local url="$2"
    local app="$3"
    local sql="SELECT current_database(), current_user, COALESCE(inet_server_addr()::text, 'local'), COALESCE(inet_server_port()::text, 'local'), pg_is_in_recovery()::text;"
    local out=""
    if [[ "$mode" == "readonly" ]]; then
        if ! out="$(psql_readonly_exec "$url" -Atq -F $'\t' -c "$sql")"; then
            echo "" >&2
            echo "ERROR: Could not connect to SOURCE database ($(sanitize_db_url "$url"))." >&2
            echo "Hint: Make sure your proxy or local Postgres is running:" >&2
            if [[ "$app" == "bidrag-behandling" ]]; then
                print_behandling_nais_proxy_commands >&2
            else
                print_nais_proxy_commands "$app" >&2
            fi
            return 1
        fi
    else
        if ! out="$(psql_target_exec "$url" -Atq -F $'\t' -c "$sql")"; then
            echo "" >&2
            echo "ERROR: Could not connect to TARGET database ($(sanitize_db_url "$url"))." >&2
            echo "Hint: Make sure your target proxy or local Postgres is running (and set PGPASSWORD or --target-password if local):" >&2
            if [[ "$app" == "bidrag-behandling" ]]; then
                print_behandling_nais_proxy_commands >&2
            else
                print_nais_proxy_commands "$app" >&2
            fi
            return 1
        fi
    fi
    printf '%s' "$out"
}

query_system_identifier() {
    local mode="$1"
    local url="$2"
    if [[ "$mode" == "readonly" ]]; then
        psql_readonly_exec "$url" -Atq -c "SELECT system_identifier FROM pg_control_system();" 2>/dev/null || true
    else
        psql_target_exec "$url" -Atq -c "SELECT system_identifier FROM pg_control_system();" 2>/dev/null || true
    fi
}

check_kubectl_prod_context() {
    if command -v kubectl >/dev/null 2>&1; then
        local ctx
        ctx="$(kubectl config current-context 2>/dev/null || true)"
        if [[ -n "$ctx" && "$(to_lower "$ctx")" == *prod* ]]; then
            echo "WARNING: Active kubectl context is '${ctx}' (looks like prod). Double-check that target port/URL is NOT a prod proxy!" >&2
        fi
    fi
}

confirm_target_write() {
    local target_db_name="$1"
    local dry_run="$2"
    local auto_yes="$3"

    if [[ "$dry_run" == "true" || "$auto_yes" == "true" ]]; then
        return 0
    fi

    if [[ ! -t 0 ]]; then
        echo "ERROR: Refusing to modify target database '${target_db_name}' in non-interactive mode without --yes (or --dry-run)." >&2
        exit 1
    fi

    read -r -p "Press Enter to confirm write to '${target_db_name}' (Ctrl+C to abort): " _
}

# Emits reusable pg_temp masking functions for PostgreSQL:
# - pg_temp._mask_name(text): deterministic fake "Firstname Lastname" via md5
# - pg_temp._mask_text(text): 'maskert' if non-blank, preserves NULL/empty
# - pg_temp._mask_jsonb(jsonb): recursively masks free-text begrunnelse/kommentar/notat
#   and person name keys inside JSONB structures
emit_common_masking_sql() {
    cat <<'EOSQL'
CREATE OR REPLACE FUNCTION pg_temp._mask_name(orig text) RETURNS text
LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE
    v_first text[] := ARRAY[
        'Aksel','Astrid','Bendik','Birgit','Dag','Einar','Emilie','Erik','Frida','Gunnar',
        'Hanna','Henrik','Ida','Ingrid','Jakob','Jonas','Karin','Kasper','Kristian','Lars',
        'Linn','Mads','Maja','Maren','Marius','Marte','Mikkel','Nora','Oda','Olav',
        'Oskar','Peder','Pernille','Ragnhild','Sander','Sara','Sigrid','Silje','Sindre','Sofie',
        'Sondre','Stian','Sunniva','Synne','Tarjei','Thea','Tobias','Tor','Tuva','Vilde'
    ];
    v_last text[] := ARRAY[
        'Aas','Amundsen','Andersen','Bakke','Bakken','Berg','Berge','Bjerke','Dahl','Eide',
        'Eriksen','Evensen','Foss','Fredriksen','Gundersen','Hagen','Halvorsen','Hansen','Haugen','Holm',
        'Iversen','Jacobsen','Jensen','Johannessen','Johansen','Johnsen','Jørgensen','Karlsen','Knudsen','Kristiansen',
        'Larsen','Lien','Lunde','Martinsen','Moen','Nilsen','Nygård','Olsen','Paulsen','Pedersen',
        'Pettersen','Rasmussen','Sandvik','Solberg','Strand','Sæther','Sørensen','Tangen','Vik','Ødegård'
    ];
    v_trimmed text;
    v_hash text;
    v_f_idx integer;
    v_l_idx integer;
BEGIN
    IF orig IS NULL THEN
        RETURN NULL;
    END IF;
    v_trimmed := btrim(orig);
    IF v_trimmed = '' THEN
        RETURN orig;
    END IF;
    v_hash := md5(v_trimmed);
    v_f_idx := 1 + (abs(('x' || substr(v_hash, 1, 8))::bit(32)::int) % array_length(v_first, 1));
    v_l_idx := 1 + (abs(('x' || substr(v_hash, 9, 8))::bit(32)::int) % array_length(v_last, 1));
    RETURN v_first[v_f_idx] || ' ' || v_last[v_l_idx];
END;
$$;

CREATE OR REPLACE FUNCTION pg_temp._mask_text(orig text) RETURNS text
LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    IF orig IS NULL OR btrim(orig) = '' THEN
        RETURN orig;
    END IF;
    RETURN 'maskert';
END;
$$;

CREATE OR REPLACE FUNCTION pg_temp._mask_jsonb(val jsonb) RETURNS jsonb
LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE
    v_type text;
    v_res jsonb;
BEGIN
    IF val IS NULL THEN
        RETURN NULL;
    END IF;

    -- Fast path: skip recursion if no sensitive key name appears anywhere in the JSONB text
    IF val::text !~* '(navn|begrunnelse|kommentar|innhold|beskrivelse|notat)' THEN
        RETURN val;
    END IF;

    v_type := jsonb_typeof(val);

    IF v_type = 'array' THEN
        SELECT COALESCE(jsonb_agg(pg_temp._mask_jsonb(e)), '[]'::jsonb)
        INTO v_res
        FROM jsonb_array_elements(val) AS e;
        RETURN v_res;
    ELSIF v_type = 'object' THEN
        SELECT COALESCE(
            jsonb_object_agg(
                k,
                CASE
                    WHEN jsonb_typeof(v) = 'string' THEN
                        CASE
                            WHEN lower(k) IN ('navn', 'fornavn', 'etternavn', 'opprettetavnavn', 'saksbehandlernavn')
                                THEN to_jsonb(pg_temp._mask_name(v #>> '{}'))
                            WHEN lower(k) LIKE '%begrunnelse%'
                              OR lower(k) LIKE '%kommentar%'
                              OR lower(k) IN ('innhold', 'beskrivelse', 'notat', 'kategoribeskrivelse', 'begrunnelsefrafattetvedtak')
                                THEN to_jsonb(pg_temp._mask_text(v #>> '{}'))
                            ELSE v
                        END
                    ELSE pg_temp._mask_jsonb(v)
                END
            ),
            '{}'::jsonb
        )
        INTO v_res
        FROM jsonb_each(val) AS t(k, v);
        RETURN v_res;
    ELSE
        RETURN val;
    END IF;
END;
$$;
EOSQL
}

# Pure-SQL deterministic name masking expression (safe inside READ ONLY source queries, no DDL).
sql_mask_common_name_expr() {
    local col="$1"
    printf '%s' "(CASE WHEN ${col} IS NULL OR btrim(${col}) = '' THEN ${col} ELSE (ARRAY['Aksel','Astrid','Bendik','Birgit','Dag','Einar','Emilie','Erik','Frida','Gunnar','Hanna','Henrik','Ida','Ingrid','Jakob','Jonas','Karin','Kasper','Kristian','Lars','Linn','Mads','Maja','Maren','Marius','Marte','Mikkel','Nora','Oda','Olav','Oskar','Peder','Pernille','Ragnhild','Sander','Sara','Sigrid','Silje','Sindre','Sofie','Sondre','Stian','Sunniva','Synne','Tarjei','Thea','Tobias','Tor','Tuva','Vilde'])[1 + (abs((('x' || substr(md5(btrim(${col})), 1, 8))::bit(32)::int)::bigint) % 50)::int] || ' ' || (ARRAY['Aas','Amundsen','Andersen','Bakke','Bakken','Berg','Berge','Bjerke','Dahl','Eide','Eriksen','Evensen','Foss','Fredriksen','Gundersen','Hagen','Halvorsen','Hansen','Haugen','Holm','Iversen','Jacobsen','Jensen','Johannessen','Johansen','Johnsen','Jørgensen','Karlsen','Knudsen','Kristiansen','Larsen','Lien','Lunde','Martinsen','Moen','Nilsen','Nygård','Olsen','Paulsen','Pedersen','Pettersen','Rasmussen','Sandvik','Solberg','Strand','Sæther','Sørensen','Tangen','Vik','Ødegård'])[1 + (abs((('x' || substr(md5(btrim(${col})), 9, 8))::bit(32)::int)::bigint) % 50)::int] END)"
}

# Pure-SQL deterministic name masking expression for bidrag-vedtak (matches pg_temp._mask_name).
sql_mask_vedtak_name_expr() {
    local col="$1"
    printf '%s' "(CASE WHEN ${col} IS NULL OR btrim(${col}) = '' THEN ${col} ELSE (ARRAY['Nord','Sør','Øst','Vest','Sol','Måne','Vind','Snø','Fjord','Skog','Elv','Dal','Strand','Holm','Lund','Vik','Berg','Lyng','Bjørk','Furu','Gran','Eik','Kløver','Mose','Stein','Tind','Foss','Myr','Eng','Ås','Bølge','Stjerne'])[1 + (abs((('x' || substr(md5(btrim(${col})), 1, 8))::bit(32)::int)::bigint) % 32)::int] || ' ' || (ARRAY['Bakken','Holmen','Lunden','Viken','Berget','Dalen','Skogen','Elven','Stranden','Fjorden','Fossen','Tinden','Engen','Åsen','Myren','Steinen','Solberg','Nordli','Sørby','Østmo','Vestby','Lyngmo','Bjørkli','Furumo','Granli','Eikemo','Kløverud','Moseby','Bølgevik','Stjernli','Vindal','Snøheim'])[1 + (abs((('x' || substr(md5(btrim(${col})), 9, 8))::bit(32)::int)::bigint) % 32)::int] END)"
}

# Generate deterministic (batch_num, first_id, last_id, span) ranges locally without scanning/sorting source.
generate_id_range_batches() {
    local has_rows="$1"
    local min_id="$2"
    local max_id="$3"
    local batch_size="$4"
    local out_file="$5"
    : > "$out_file"
    if [[ "$has_rows" != "1" ]]; then
        return 0
    fi
    awk -v min_id="$min_id" -v max_id="$max_id" -v step="$batch_size" '
        BEGIN {
            if (max_id < min_id) exit 0
            b = 0
            for (lo = min_id; lo <= max_id; lo += step) {
                b++
                hi = lo + step - 1
                if (hi > max_id) hi = max_id
                printf "%d\t%d\t%d\t%d\n", b, lo, hi, (hi - lo + 1)
            }
        }
    ' > "$out_file"
}

# Run a paired source-export and target-import psql session over named pipes (FIFOs).
# If either side exits non-zero, kills the other side immediately so no FIFO can ever deadlock.
run_fifo_stream_pair() {
    local src_url="$1"
    local export_sql="$2"
    local tgt_url="$3"
    local import_sql="$4"

    (
        local src_pid="" tgt_pid="" src_rc=0 tgt_rc=0
        trap '[[ -n "$src_pid" ]] && kill "$src_pid" 2>/dev/null || true; [[ -n "$tgt_pid" ]] && kill "$tgt_pid" 2>/dev/null || true; exit 130' INT
        trap '[[ -n "$src_pid" ]] && kill "$src_pid" 2>/dev/null || true; [[ -n "$tgt_pid" ]] && kill "$tgt_pid" 2>/dev/null || true; exit 143' TERM

        psql_readonly_exec "$src_url" -q -f "$export_sql" &
        src_pid=$!
        psql_target_exec "$tgt_url" -q -f "$import_sql" &
        tgt_pid=$!

        while kill -0 "$src_pid" 2>/dev/null && kill -0 "$tgt_pid" 2>/dev/null; do
            sleep 0.1
        done

        if ! kill -0 "$src_pid" 2>/dev/null; then
            wait "$src_pid" || src_rc=$?
            if [[ "$src_rc" -ne 0 ]] && kill -0 "$tgt_pid" 2>/dev/null; then
                kill "$tgt_pid" 2>/dev/null || true
            fi
            wait "$tgt_pid" || tgt_rc=$?
        else
            wait "$tgt_pid" || tgt_rc=$?
            if [[ "$tgt_rc" -ne 0 ]] && kill -0 "$src_pid" 2>/dev/null; then
                kill "$src_pid" 2>/dev/null || true
            fi
            wait "$src_pid" || src_rc=$?
        fi

        if [[ "$src_rc" -ne 0 || "$tgt_rc" -ne 0 ]]; then
            exit 1
        fi
        exit 0
    )
}

