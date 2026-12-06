#!/bin/sh
# Removes Ballance that its Linux setup installed into this folder: the files
# that installed-files.txt lists. The game data, scores and settings stay unless
# --all is given or you agree when asked; files that players added, such as
# mods, always stay.
#
#   ./uninstall.sh [--all]
set -eu

prefix=$(cd "$(dirname "$0")" && pwd)
data_home=${XDG_DATA_HOME:-$HOME/.local/share}
remove_data=0
case ${1:-} in
    --all) remove_data=1 ;;
    "") ;;
    *) echo "usage: uninstall.sh [--all]" >&2; exit 2 ;;
esac
[ -f "$prefix/installed-files.txt" ] || { echo "No Ballance installation found in $prefix" >&2; exit 1; }

if [ $remove_data -eq 0 ] && [ -t 0 ]; then
    printf 'Also remove the game data, your scores and your settings? [y/N] '
    read -r answer || answer=
    case $answer in
        [yY]*) remove_data=1 ;;
    esac
fi

rm -f "$data_home/applications/ballance.desktop" "$data_home/icons/hicolor/64x64/apps/ballance.png"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$data_home/applications" >/dev/null 2>&1 || :

while IFS= read -r path; do
    case $path in
        */) rmdir "$prefix/${path%/}" 2>/dev/null || : ;;
        ?*) rm -f "$prefix/$path" ;;
    esac
done < "$prefix/installed-files.txt"
rm -f "$prefix/installed-files.txt"
if [ $remove_data -eq 1 ]; then
    rm -rf "$prefix/3D Entities" "$prefix/Sounds" "$prefix/Text" "$prefix/Textures"
    rm -f "$prefix/base.cmo" "$prefix/Database.tdb" "$prefix/Database.tdb.original" \
        "$prefix/Bin/Player.ini" "$prefix/Bin/Player.log"
fi
rmdir "$prefix/Bin" "$prefix" 2>/dev/null || :
if [ -d "$prefix" ] && [ $remove_data -eq 1 ]; then
    echo "Removed Ballance; files that it did not install, such as mods, stay in $prefix"
elif [ -d "$prefix" ]; then
    echo "Removed Ballance; the game data, scores, settings and mods stay in $prefix"
else
    echo "Removed Ballance"
fi
