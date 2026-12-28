#!/usr/bin/env bash
# Builds Java2Bedrock for Linux or macOS. Needs a Java JDK 21 or newer and curl.
#
#   bash src/build.sh              on Linux: releases/Java2Bedrock-Linux-x86_64.run (or -aarch64)
#                                  on macOS: the app for the processor of this Mac
#   bash src/build.sh intel        releases/Java2Bedrock-macOS-intel.dmg
#   bash src/build.sh silicon      releases/Java2Bedrock-macOS-silicon.dmg
#   bash src/build.sh universal    releases/Java2Bedrock-macOS-universal.dmg (runs on both)
#
# The Linux file has to be built on Linux. The macOS ones can be built on macOS,
# or on Linux with genisoimage and python3 installed.
set -euo pipefail
cd "$(dirname "$0")/.."

adoptium="https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2"

target="${1:-}"
if [ -z "$target" ]; then
    if [ "$(uname -s)" = "Darwin" ]; then
        if [ "$(sysctl -n hw.optional.arm64 2>/dev/null)" = "1" ]; then target=silicon; else target=intel; fi
    else
        target=linux
    fi
fi
case "$target" in
    linux|intel|silicon|universal) ;;
    *) echo "Unknown target '$target'. Use: linux, intel, silicon or universal."; exit 1 ;;
esac

for tool in javac jar curl tar; do
    command -v "$tool" >/dev/null || { echo "Missing '$tool': install a Java JDK 21 or newer (and curl)."; exit 1; }
done

if [ "$target" != "linux" ] && ! command -v hdiutil >/dev/null; then
    for tool in genisoimage python3; do
        command -v "$tool" >/dev/null || { echo "Missing '$tool', needed to make a .dmg outside macOS."; exit 1; }
    done
fi

sha256() {
    if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1
}

# download <file name> <url> <sha256>: keeps the file in engine/ and checks it every time.
download() {
    mkdir -p engine
    if [ ! -f "engine/$1" ]; then
        echo "Downloading $1..."
        curl -L --fail -o "engine/$1" "$2"
    fi
    [ "$(sha256 "engine/$1")" = "$3" ] || { echo "engine/$1 does not match. Delete it and try again."; exit 1; }
}

download ViaProxy.jar https://github.com/ViaVersion/ViaProxy/releases/download/v3.5.1/ViaProxy-3.5.1.jar \
    d2e5a69bea90e3b5d9e1c8be182070f9af22b008d1ba2ddae998bd3961be660c

echo "Building, this takes a minute..."
rm -rf build
mkdir -p build/classes build/input releases
javac --release 21 -encoding UTF-8 -cp engine/ViaProxy.jar -d build/classes \
    src/Java2Bedrock.java src/XboxSession.java src/NoncePlugin.java
cp src/viaproxy.yml build/classes/
jar --create --file build/input/Java2Bedrock.jar --main-class Java2Bedrock -C build/classes .
echo "Class-Path: ViaProxy.jar" > build/manifest.txt
jar --update --file build/input/Java2Bedrock.jar --manifest build/manifest.txt
cp engine/ViaProxy.jar build/input/

# --- Linux: one file that carries the app and Java, unpacks itself once and starts.
if [ "$target" = "linux" ]; then
    command -v jpackage >/dev/null || { echo "Missing 'jpackage': install a full Java JDK."; exit 1; }
    jpackage --type app-image --name Java2Bedrock --input build/input --main-jar Java2Bedrock.jar \
        --main-class Java2Bedrock --dest build/app --jlink-options "--no-man-pages --no-header-files"
    tar -czf build/payload.tar.gz -C build/app Java2Bedrock
    out="releases/Java2Bedrock-Linux-$(uname -m).run"
    cat > build/header.sh <<'HEADER'
#!/bin/sh
# Java2Bedrock for Linux: unpacks itself on the first start, then runs.
set -e
base="${XDG_DATA_HOME:-$HOME/.local/share}/Java2Bedrock/program"
dir="$base/@ID@"
if [ ! -x "$dir/Java2Bedrock/bin/Java2Bedrock" ]; then
    echo "Preparing Java2Bedrock for first use..."
    mkdir -p "$base"
    tmp=$(mktemp -d "$base/unpacking.XXXXXX")
    tail -n +@START@ "$0" | tar -xzf - -C "$tmp"
    rm -rf "$dir"
    mv "$tmp" "$dir"
fi
exec "$dir/Java2Bedrock/bin/Java2Bedrock"
HEADER
    id=$(sha256 build/payload.tar.gz | cut -c1-16)
    start=$(($(wc -l < build/header.sh) + 1))
    sed -e "s/@ID@/$id/" -e "s/@START@/$start/" build/header.sh > "$out"
    cat build/payload.tar.gz >> "$out"
    chmod +x "$out"

# --- macOS: an .app with Java inside, for one processor or for both.
else
    app=build/mac/Java2Bedrock.app/Contents
    mkdir -p "$app/MacOS" "$app/app"
    cp build/input/*.jar "$app/app/"

    # runtime <architecture> <Adoptium architecture> <sha256>
    runtime() {
        file="OpenJDK25U-jre_$2_mac_hotspot_25.0.5.1_2.tar.gz"
        download "$file" "$adoptium/$file" "$3"
        rm -rf build/jre
        mkdir -p build/jre
        tar -xzf "engine/$file" -C build/jre
        mv build/jre/*/Contents/Home "$app/runtime-$1"
    }

    if [ "$target" != "silicon" ]; then
        runtime x86_64 x64 fac7e81bba96b45cfc3381dbc8bbca6ffd129e3e30aed70493245b61dde7d639
    fi
    if [ "$target" != "intel" ]; then
        runtime arm64 aarch64 70adbb3ce5cf924c8b60dd84272fdd5fba6d021014aa0c1f5cf66a198bd270c5
    fi

    case "$target" in
        intel)     architectures="<string>x86_64</string>" ;;
        silicon)   architectures="<string>arm64</string>" ;;
        universal) architectures="<string>arm64</string><string>x86_64</string>" ;;
    esac

    cat > "$app/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleName</key><string>Java2Bedrock</string>
    <key>CFBundleIdentifier</key><string>io.github.java2bedrock</string>
    <key>CFBundleExecutable</key><string>Java2Bedrock</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleShortVersionString</key><string>1.0</string>
    <key>CFBundleVersion</key><string>1</string>
    <key>LSMinimumSystemVersion</key><string>11.0</string>
    <key>LSArchitecturePriority</key><array>$architectures</array>
    <key>NSHighResolutionCapable</key><true/>
</dict>
</plist>
PLIST

    cat > "$app/MacOS/Java2Bedrock" <<'START'
#!/bin/sh
# Picks the Java that fits this Mac.
contents="$(cd "$(dirname "$0")/.." && pwd)"
arch=x86_64
[ "$(sysctl -n hw.optional.arm64 2>/dev/null)" = "1" ] && arch=arm64
java="$contents/runtime-$arch/bin/java"
# The Intel version also runs on Apple Silicon, through Rosetta.
[ -x "$java" ] || java="$contents/runtime-x86_64/bin/java"
exec "$java" -Xdock:name=Java2Bedrock -jar "$contents/app/Java2Bedrock.jar"
START
    chmod +x "$app/MacOS/Java2Bedrock"

    # The disk image shows the app next to a shortcut to Applications, to drag it onto.
    ln -s /Applications build/mac/Applications
    out="releases/Java2Bedrock-macOS-$target.dmg"
    if command -v hdiutil >/dev/null; then
        hdiutil create -volname Java2Bedrock -srcfolder build/mac -ov -format UDZO "$out"
    else
        genisoimage -quiet -V Java2Bedrock -D -R -apple -no-pad -o build/raw.iso build/mac
        python3 src/dmg.py build/raw.iso "$out"
    fi
fi

rm -rf build
echo "Done: $out"
