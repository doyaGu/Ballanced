#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 1 ]]; then
    echo "Usage: $0 Ballance-<version>-linux-<arch>.AppImage" >&2
    exit 2
fi
image=$(realpath "$1")
test -x "$image"
test "$(getconf GNU_LIBC_VERSION)" = 'glibc 2.39'
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
export HOME="$work/home" XDG_DATA_HOME="$work/data home" LC_ALL=C
mkdir "$HOME"
unset LD_LIBRARY_PATH LD_PRELOAD APPIMAGE_EXTRACT_AND_RUN

"$image" --appimage-extract >extraction.log
test -f squashfs-root/io.github.doyagu.ballance.desktop
while IFS= read -r -d '' library; do
    dependencies=$(ldd "$library")
    if [[ $dependencies == *'not found'* ]]; then
        printf 'Missing dependencies in %s\n%s\n' "$library" "$dependencies" >&2
        exit 1
    fi
done < <(find squashfs-root/usr -type f \( -name '*.so*' -o -name Player -o -name Installer \) -print0)
test ! -e squashfs-root/usr/base.cmo

launch() {
    timeout 30 "$image" --appimage-extract-and-run "$@"
}

check_player() {
    local status=0
    launch --rasterizer release-verification-invalid >player-output.txt 2>&1 || status=$?
    if [[ $status != 2 ]] || ! grep -q 'Invalid rasterizer selection' player-output.txt; then
        echo "AppImage Player failed startup (exit $status)" >&2
        cat player-output.txt >&2
        exit 1
    fi
}

launch --install-game-data --check | grep '^Ballance Installer'
check_player
user_dir="$XDG_DATA_HOME/Ballance"
cmp squashfs-root/usr/Bin/Player.ini "$user_dir/Player.ini"

original="$work/original game"
mkdir -p "$original"/{'3D Entities',Sounds,Text,Textures}
printf 'fixture composition\n' >"$original/base.cmo"
printf 'fixture database\n' >"$original/Database.tdb"
launch --install-game-data "$original"
cmp "$original/base.cmo" "$user_dir/Game/base.cmo"
cmp "$original/Database.tdb" "$user_dir/Game/Database.tdb.original"

printf '\n; keep this setting\n' >>"$user_dir/Player.ini"
printf 'saved scores\n' >"$user_dir/Game/Database.tdb"
check_player
grep -qxF '; keep this setting' "$user_dir/Player.ini"
grep -qxF 'saved scores' "$user_dir/Game/Database.tdb"
echo "AppImage startup and persistent paths verified on $(uname -m), $(getconf GNU_LIBC_VERSION)"
