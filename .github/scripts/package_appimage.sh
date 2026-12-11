#!/usr/bin/env bash
# Build the AppImage from a native modular Linux release tarball.
set -euo pipefail

if [[ $# != 1 || ! -f $1 ]]; then
    echo "Usage: $0 Ballance-<version>-linux-<arch>-modular.tar.gz" >&2
    exit 2
fi
archive=$(realpath "$1")
repo=$(cd -- "$(dirname -- "$0")/../.." && pwd -P)
case "$(uname -m):$(basename "$archive")" in
    x86_64:Ballance-*-linux-x64-modular.tar.gz)
        arch=x86_64
        tool_sha256=ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0
        runtime_sha256=2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d
        ;;
    aarch64:Ballance-*-linux-arm64-modular.tar.gz)
        arch=aarch64
        tool_sha256=f0837e7448a0c1e4e650a93bb3e85802546e60654ef287576f46c71c126a9158
        runtime_sha256=00cbdfcf917cc6c0ff6d3347d59e0ca1f7f45a6df1a428a0d6d8a78664d87444
        ;;
    *) echo "Expected a modular Linux tarball for the native architecture: $archive" >&2; exit 2 ;;
esac

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
tool="$work/appimagetool.AppImage"
runtime="$work/runtime"
curl --fail --location --retry 3 --silent --show-error --output "$tool" \
    "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-$arch.AppImage"
curl --fail --location --retry 3 --silent --show-error --output "$runtime" \
    "https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-$arch"
printf '%s  %s\n' "$tool_sha256" "$tool" "$runtime_sha256" "$runtime" | sha256sum --check
chmod +x "$tool"

appdir="$work/Ballance.AppDir"
mkdir "$appdir"
tar -xzf "$archive" -C "$work"
mv "$work/$(basename "$archive" .tar.gz)" "$appdir/usr"
test -x "$appdir/usr/Bin/Player"
test -x "$appdir/usr/Bin/Installer"
for provider in CKSdlGpuRasterizer CKGLRasterizer; do
    if [[ ! -f "$appdir/usr/RenderEngines/$provider.so" && ! -f "$appdir/usr/RenderEngines/lib$provider.so" ]]; then
        echo "Missing release rasterizer: $provider" >&2
        exit 1
    fi
done
# Use the matching loader and graphics driver from the host.
if find "$appdir/usr" \( -name 'libGL*.so*' -o -name 'libEGL*.so*' -o -name 'libvulkan*.so*' \) -print -quit | grep -q .; then
    echo "The AppImage must use host graphics libraries" >&2
    exit 1
fi
install -m 755 "$repo/cmake/package/AppRun" "$appdir/AppRun"
install -m 644 "$repo/cmake/package/io.github.doyagu.ballance.desktop" "$appdir/"
install -m 644 "$repo/cmake/package/Ballance.png" "$appdir/io.github.doyagu.ballance.png"

image="$work/Ballance.AppImage"
ARCH="$arch" "$tool" --appimage-extract-and-run --runtime-file "$runtime" --no-appstream "$appdir" "$image"
python3 "$repo/.github/scripts/verify_linux_abi.py" --max-glibc "${LINUX_GLIBC_MAX:-2.39}" "$image" "$appdir"
mv "$image" "${archive%-modular.tar.gz}.AppImage"
