#!/bin/sh
# Keeps the StreamGo channel on a Roku up to date, from a Linux (or macOS, Raspberry Pi, NAS)
# computer on the same network as the Roku. Needs curl.
#
# Set up once (checks now, then every night at 04:00 with cron):
#   sh roku-update.sh --install 192.168.1.50 yourpassword
# Change the time with ROKU_UPDATE_AT="30 2" (minute hour) before --install.
#
# The Roku's address is in Settings > Network > About; the password is the developer mode one
# you chose. They're saved in ~/.config/streamgo/roku-update.env (readable only by you), and
# what each run did goes to ~/.config/streamgo/roku-update.log. Remove: --uninstall.
#
# Each run asks the Roku which version it has and GitHub for the latest release. Only if that's
# newer does it download StreamGo-Roku.zip and install it, the same way the browser installer
# does. A Roku that's off or unreachable is skipped until the next run. Without --install it
# runs once, using the saved settings or ROKU and ROKU_PASSWORD from the environment.
set -eu
CONF_DIR="${XDG_CONFIG_HOME:-$HOME/.config}/streamgo"
CONF="$CONF_DIR/roku-update.env"
TAG="# streamgo-roku-update"
# Where it lived before the app was renamed from FlixGoPlxy.
OLD_DIR="${XDG_CONFIG_HOME:-$HOME/.config}/flixgoplxy"
OLD_TAG="# flixgoplxy-roku-update"

if [ "${1:-}" = "--install" ]; then
    [ $# -eq 3 ] || { echo "Usage: sh $0 --install ROKU_ADDRESS DEVELOPER_PASSWORD"; exit 2; }
    command -v crontab >/dev/null || { echo "crontab isn't installed (e.g. sudo apt install cron)."; exit 1; }
    mkdir -p "$CONF_DIR"
    script="$CONF_DIR/roku-update.sh"
    [ "$(cd "$(dirname "$0")" && pwd)/$(basename "$0")" = "$script" ] || cp "$0" "$script"
    umask 077
    { printf 'ROKU=%s\n' "$2"; printf "ROKU_PASSWORD='%s'\n" "$(printf '%s' "$3" | sed "s/'/'\\\\''/g")"; } > "$CONF"
    when="${ROKU_UPDATE_AT:-0 4}"
    # Read the current jobs first, then write them back with ours (replacing an older one).
    others=$(crontab -l 2>/dev/null | grep -v "$TAG" | grep -v "$OLD_TAG" || true)
    { [ -n "$others" ] && printf '%s\n' "$others"
      echo "$when * * * /bin/sh $script >> $CONF_DIR/roku-update.log 2>&1 $TAG"; } | crontab -
    # An older setup under the FlixGoPlxy name: its job was just replaced; remove its files too.
    [ -d "$OLD_DIR" ] && rm -f "$OLD_DIR/roku-update.env" "$OLD_DIR/roku-update.sh" && rmdir "$OLD_DIR" 2>/dev/null
    echo "Installed. Cron runs $script at $when (minute hour) every day; log: $CONF_DIR/roku-update.log"
    echo "Checking now:"
    exec /bin/sh "$script"
fi
if [ "${1:-}" = "--uninstall" ]; then
    others=$(crontab -l 2>/dev/null | grep -v "$TAG" | grep -v "$OLD_TAG" || true)
    if [ -n "$others" ]; then printf '%s\n' "$others" | crontab -; else crontab -r 2>/dev/null || true; fi
    rm -f "$CONF" "$OLD_DIR/roku-update.env"
    echo "Removed the cron job and saved settings."
    exit 0
fi

if [ -z "${ROKU:-}" ] && [ -f "$CONF" ]; then . "$CONF"; fi
if [ -z "${ROKU:-}" ] && [ -f "$OLD_DIR/roku-update.env" ]; then . "$OLD_DIR/roku-update.env"; fi
: "${ROKU:?Set ROKU to the Roku's IP address, or run: sh $0 --install ADDRESS PASSWORD}"
: "${ROKU_PASSWORD:?Set ROKU_PASSWORD to the Roku's developer mode password}"
REPO="${REPO:-pazport/StreamGo}"

log() { echo "$(date '+%Y-%m-%d %H:%M') $*"; }

# "1.0.00031" and "1.0.31" both become 1000031, for comparing.
num() { echo "$1" | awk -F. '{ printf "%d\n", $1 * 1000000 + $2 * 1000 + $3 }'; }

apps=$(curl -fsS -m 10 "http://$ROKU:8060/query/apps" 2>/dev/null) || { log "Roku at $ROKU isn't answering; trying again next time."; exit 0; }
installed=$(printf '%s' "$apps" | tr '>' '\n' | grep 'id="dev"' | sed -n 's/.*version="\([^"]*\)".*/\1/p' | head -1)
installed="${installed:-0.0.0}"

latest=$(curl -fsSL -m 30 "https://github.com/$REPO/releases/latest/download/version.json" | sed -n 's/.*"versionName": *"\([^"]*\)".*/\1/p' | head -1)
[ -n "$latest" ] || { log "Couldn't read the latest version from GitHub."; exit 1; }

if [ "$(num "$installed")" -ge "$(num "$latest")" ]; then
    log "Up to date ($installed)."
    exit 0
fi

log "Updating $installed -> $latest"
zip="${TMPDIR:-/tmp}/StreamGo-Roku-$latest.zip"
curl -fsSL -m 300 -o "$zip" "https://github.com/$REPO/releases/latest/download/StreamGo-Roku.zip"
body="$zip.html"
code=$(curl -sS -m 300 -o "$body" -w '%{http_code}' --digest -u "rokudev:$ROKU_PASSWORD" \
    -F "mysubmit=Install" -F "archive=@$zip;type=application/zip" "http://$ROKU/plugin_install") || code=000
result=$(cat "$body" 2>/dev/null || true)
rm -f "$zip" "$body"
if [ "$code" = 401 ]; then
    log "The Roku refused the password. Check ROKU_PASSWORD."; exit 1
fi
case "$result" in
    *"Install Success"*|*"Identical to previous"*)
        # Installing opens the channel; go back to the Roku home screen.
        curl -fsS -m 10 -d '' "http://$ROKU:8060/keypress/Home" >/dev/null 2>&1 || true
        log "Installed $latest." ;;
    *)
        log "The Roku didn't confirm the install (HTTP $code):"
        printf '%s\n' "$result" | sed 's/<[^>]*>//g' | grep -v '^[[:space:]]*$' | head -5
        exit 1 ;;
esac
