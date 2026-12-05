#!/bin/sh
# Removes Ballance that its Linux setup installed into this folder. The game
# data, scores and settings stay unless --all is given or you agree when asked.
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

if [ $remove_data -eq 0 ] && [ -t 0 ] && { [ -e "$prefix/base.cmo" ] || [ -e "$prefix/Bin/Player.ini" ]; }; then
    printf 'Also remove the game data, your scores and your settings? [y/N] '
    read -r answer || answer=
    case $answer in
        [yY]*) remove_data=1 ;;
    esac
fi

rm -f "$data_home/applications/ballance.desktop" "$data_home/icons/hicolor/64x64/apps/ballance.png"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$data_home/applications" >/dev/null 2>&1 || :

for item in "$prefix"/Bin/*; do
    case ${item##*/} in
        Player.ini|Player.log|"*") ;;
        *) rm -rf "$item" ;;
    esac
done
rm -rf "$prefix/Fonts" "$prefix/Licenses"
rm -f "$prefix/LICENSE.txt" "$prefix/VERSION.txt" "$prefix/Ballance.png" "$prefix/uninstall.sh"
if [ $remove_data -eq 1 ]; then
    rm -rf "$prefix/3D Entities" "$prefix/Sounds" "$prefix/Text" "$prefix/Textures"
    rm -f "$prefix/base.cmo" "$prefix/Database.tdb" "$prefix/Database.tdb.original" \
        "$prefix/Bin/Player.ini" "$prefix/Bin/Player.log"
fi
rmdir "$prefix/Bin" 2>/dev/null || :
rmdir "$prefix" 2>/dev/null || :

if [ -d "$prefix" ]; then
    echo "Removed Ballance; the game data, scores and settings stay in $prefix"
else
    echo "Removed Ballance"
fi
