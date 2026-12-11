#!/bin/bash

# bidrag-cli installation script
# This script builds the CLI and adds an alias to your shell configuration

set -e

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DIST_PATH="$PROJECT_DIR/dist/main.js"

print_node_install_help() {
    case "$(uname -s)" in
        Darwin)
            echo "  macOS: installer Node.js LTS med 'brew install node', eller last det ned fra https://nodejs.org/"
            ;;
        Linux)
            if command -v apt-get >/dev/null 2>&1; then
                echo "  Linux (Debian/Ubuntu): kjør 'sudo apt-get update && sudo apt-get install -y nodejs npm'"
            elif command -v dnf >/dev/null 2>&1; then
                echo "  Linux (Fedora/RHEL): kjør 'sudo dnf install nodejs npm'"
            elif command -v pacman >/dev/null 2>&1; then
                echo "  Linux (Arch): kjør 'sudo pacman -S nodejs npm'"
            elif command -v apk >/dev/null 2>&1; then
                echo "  Linux (Alpine): kjør 'sudo apk add nodejs npm'"
            else
                echo "  Linux: installer Node.js LTS og npm via systemets pakkebehandler, eller fra https://nodejs.org/"
            fi
            ;;
        MINGW*|MSYS*|CYGWIN*)
            echo "  Windows: kjør 'winget install OpenJS.NodeJS.LTS', eller last ned Node.js LTS fra https://nodejs.org/"
            echo "  Start terminalen på nytt etter installasjonen."
            ;;
        *)
            echo "  Last ned Node.js LTS fra https://nodejs.org/ og sørg for at både node og npm er lagt til i PATH."
            ;;
    esac
}

runtime_missing=false

if ! command -v node >/dev/null 2>&1; then
    echo "ADVARSEL: Node.js er ikke installert eller finnes ikke i PATH." >&2
    runtime_missing=true
fi

if ! command -v npm >/dev/null 2>&1; then
    echo "ADVARSEL: npm er ikke installert eller finnes ikke i PATH." >&2
    runtime_missing=true
fi

if [[ "$runtime_missing" == true ]]; then
    echo "bidrag-cli krever både Node.js og npm. Installer Node.js LTS på nytt dersom npm mangler:" >&2
    print_node_install_help >&2
    exit 1
fi

NODE_MAJOR="$(node -p "process.versions.node.split('.')[0]" 2>/dev/null || true)"
if [[ -z "$NODE_MAJOR" ]] || (( NODE_MAJOR < 20 )); then
    echo "ADVARSEL: Favro-støtten i bidrag-cli krever Node.js 20 eller nyere." >&2
    print_node_install_help >&2
    exit 1
fi

cd "$PROJECT_DIR"

echo "Installing bidrag-cli..."

# Install dependencies
echo "Running npm install..."
npm install

# Build the project
echo "Building the project..."
npm run build

# Function to add or update alias in shell config
add_alias() {
    local config_file="$1"
    local alias_line="alias bidrag-cli='function _bcli(){node $DIST_PATH \"\$@\"};_bcli'"

    # Check if alias already exists
    if grep -q "^alias bidrag-cli=" "$config_file" 2>/dev/null; then
        if grep -Fq "$DIST_PATH" "$config_file" 2>/dev/null; then
            echo "Alias 'bidrag-cli' is already up to date in $config_file"
            return 0
        fi
        # Update stale alias (e.g. from old navikt/bidrag-cli repo)
        local tmp_file
        tmp_file="$(mktemp)"
        awk -v replacement="$alias_line" '
            /^alias bidrag-cli=/ { print replacement; next }
            { print }
        ' "$config_file" > "$tmp_file"
        mv "$tmp_file" "$config_file"
        echo "Updated existing 'bidrag-cli' alias in $config_file to point to $DIST_PATH"
        return 0
    fi

    # Add alias to config file
    echo "" >> "$config_file"
    echo "# bidrag-cli alias" >> "$config_file"
    echo "$alias_line" >> "$config_file"
    echo "Added alias to $config_file"
}

add_fish_function() {
    local escaped_dist_path
    escaped_dist_path=$("$SHELL" --no-config -c 'string escape --style=script -- $argv[1]' "$DIST_PATH")

    if grep -Eq '^[[:space:]]*function[[:space:]]+bidrag-cli([[:space:]]|$)' "$SHELL_CONFIG" 2>/dev/null; then
        echo "Function 'bidrag-cli' already exists in $SHELL_CONFIG"
        return 0
    fi

    echo "" >> "$SHELL_CONFIG"
    echo "# bidrag-cli function" >> "$SHELL_CONFIG"
    printf 'function bidrag-cli\n    node %s $argv\nend\n' "$escaped_dist_path" >> "$SHELL_CONFIG"
    echo "Added function to $SHELL_CONFIG"
}

# Detect shell and configure bidrag-cli
SHELL_CONFIG=""
if [[ "$SHELL" == *"zsh"* ]]; then
    SHELL_CONFIG="$HOME/.zshrc"
elif [[ "$SHELL" == *"bash"* ]]; then
    SHELL_CONFIG="$HOME/.bashrc"
elif [[ "$SHELL" == *"fish"* ]]; then
    SHELL_CONFIG="${XDG_CONFIG_HOME:-$HOME/.config}/fish/config.fish"
else
    echo "Unsupported shell: $SHELL"
    echo "Please manually add the alias to your shell configuration file:"
    echo "alias bidrag-cli='function _bcli(){node $DIST_PATH \"\$@\"};_bcli'"
    exit 1
fi

if [[ "$SHELL" == *"fish"* ]]; then
    mkdir -p "$(dirname "$SHELL_CONFIG")"
    touch "$SHELL_CONFIG"
    add_fish_function
elif [[ -f "$SHELL_CONFIG" ]]; then
    add_alias "$SHELL_CONFIG"
else
    echo "Shell config file $SHELL_CONFIG not found. Creating it..."
    touch "$SHELL_CONFIG"
    add_alias "$SHELL_CONFIG"
fi

echo ""
echo "Installation complete!"
echo "Please restart your terminal or run 'source $SHELL_CONFIG' to use bidrag-cli."
echo "You can now use 'bidrag-cli' command directly."
