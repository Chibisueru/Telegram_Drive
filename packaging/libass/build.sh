#!/usr/bin/env bash
# Builds libass, which draws styled (ASS/SSA) subtitles with the video's own fonts, for the
# desktop app: one self-contained library each for Linux, Windows and macOS, put where
# desktop/build.gradle.kts bundles them from. Runs on Linux and cross-compiles with Zig.
#
#   pip install ziglang==0.17.1 meson ninja      (and fontconfig's header, e.g. libfontconfig-dev)
#   packaging/libass/build.sh [linux] [windows]
#   packaging/libass/build.sh macos              (on a Mac, for its own kind of processor: only needs meson and ninja)
#
# FreeType, FriBidi and HarfBuzz are linked in and hidden, so they can't clash with Skia's or
# the system's. Linux finds installed fonts through the system's fontconfig, Windows through DirectWrite, macOS through Core Text.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
work=${LIBASS_WORK:-$root/build/libass}
python=${PYTHON:-python3}
zig="$python -m ziglang"
mkdir -p "$work/dl" "$work/src"

fetch() { # url sha256
  local file="$work/dl/${1##*/}" name
  [ -f "$file" ] || curl -fsSL --retry 3 -o "$file" "$1"
  if command -v sha256sum >/dev/null; then echo "$2  $file" | sha256sum -c - >/dev/null; else echo "$2  $file" | shasum -a 256 -c - >/dev/null; fi
  name=$(basename "$file" .tar.xz)
  [ -d "$work/src/$name" ] || tar -C "$work/src" -xf "$file"
}
fetch https://download.savannah.gnu.org/releases/freetype/freetype-2.14.3.tar.xz 36bc4f1cc413335368ee656c42afca65c5a3987e8768cc28cf11ba775e785a5f
fetch https://github.com/fribidi/fribidi/releases/download/v1.0.18/fribidi-1.0.18.tar.xz 1de5e8073d035388b71d0b2d452b1da1f8caeea8a7702997b401fe1b6250727f
fetch https://github.com/harfbuzz/harfbuzz/releases/download/15.2.0/harfbuzz-15.2.0.tar.xz e2ec49090744383cdbe7df808c1cedaafba06a97be8dc4211fe546ba585f12cb
fetch https://github.com/libass/libass/releases/download/0.17.5/libass-0.17.5.tar.xz 2dca25c0e0c837ddf00b52011b3f82cac1e4ddd3ad018227806b0c2288864acc

build() {
  local os=$1 triple="" system out lib b="$work/$1" prefix cpu=x86_64 family=x86_64
  prefix="$b/prefix"
  case $os in
    # glibc 2.28: older than what the rest of the app needs.
    linux) triple=x86_64-linux-gnu.2.28; system=linux; out="$root/desktop/native/linux-x64"; lib=libass.so ;;
    windows) triple=x86_64-windows-gnu; system=windows; out="$root/desktop/native/windows-x64"; lib=ass.dll ;;
    macos)
      system=darwin; lib=libass.dylib
      if [ "$(uname -m)" = arm64 ]; then cpu=arm64; family=aarch64; out="$root/desktop/native/macos-arm64"; else out="$root/desktop/native/macos-x64"; fi ;;
  esac
  rm -rf "$b"; mkdir -p "$b/bin" "$prefix/lib/pkgconfig" "$out"

  # Meson wants single commands.
  if [ "$os" = macos ]; then
    printf '#!/bin/sh\nexec clang -mmacosx-version-min=11.0 "$@"\n' > "$b/bin/cc"
    printf '#!/bin/sh\nexec clang++ -mmacosx-version-min=11.0 "$@"\n' > "$b/bin/c++"
    for t in ar ranlib; do printf '#!/bin/sh\nexec /usr/bin/%s "$@"\n' "$t" > "$b/bin/$t"; done
    printf '#!/bin/sh\nexit 1\n' > "$b/bin/rc"
  else
  for t in cc c++; do printf '#!/bin/sh\nexec %s %s -target %s "$@"\n' "$zig" "$t" "$triple" > "$b/bin/$t"; done
  for t in ar ranlib rc; do printf '#!/bin/sh\nexec %s %s "$@"\n' "$zig" "$t" > "$b/bin/$t"; done
  fi
  chmod +x "$b"/bin/*
  cat > "$b/cross.ini" <<EOF
[binaries]
c = '$b/bin/cc'
cpp = '$b/bin/c++'
ar = '$b/bin/ar'
ranlib = '$b/bin/ranlib'
windres = '$b/bin/rc'
pkg-config = 'pkg-config'
[built-in options]
c_args = ['-fno-sanitize=all', '-ffunction-sections', '-fdata-sections']
cpp_args = ['-fno-sanitize=all', '-ffunction-sections', '-fdata-sections']
[properties]
pkg_config_libdir = '$prefix/lib/pkgconfig'
needs_exe_wrapper = true
[host_machine]
system = '$system'
cpu_family = '$family'
cpu = '$cpu'
endian = 'little'
EOF
  step() { # source dir, options
    local name=$1; shift
    meson setup "$b/$name" "$work/src/$name" --cross-file "$b/cross.ini" --prefix "$prefix" --libdir lib \
      --buildtype release --default-library static -Db_staticpic=true -Db_ndebug=true "$@" > "$b/$name.log" 2>&1 \
      && ninja -C "$b/$name" install >> "$b/$name.log" 2>&1 || { tail -60 "$b/$name.log"; return 1; }
  }
  step freetype-2.14.3 -Dbrotli=disabled -Dbzip2=disabled -Dharfbuzz=disabled -Dpng=disabled -Dzlib=internal -Dtests=disabled
  step fribidi-1.0.18 -Ddocs=false -Dbin=false -Dtests=false
  step harfbuzz-15.2.0 -Dglib=disabled -Dgobject=disabled -Dcairo=disabled -Dicu=disabled -Dfreetype=disabled \
    -Dtests=disabled -Ddocs=disabled -Dutilities=disabled -Dbenchmark=disabled -Dintrospection=disabled -Dsubset=disabled

  local fonts=(-Dfontconfig=disabled -Ddirectwrite=enabled)
  [ "$os" = macos ] && fonts=(-Dfontconfig=disabled -Dcoretext=enabled)
  if [ "$os" = linux ]; then
    fonts=(-Dfontconfig=enabled)
    # A stand-in to link against; at run time it's the system's libfontconfig.so.1.
    mkdir -p "$prefix/include/fontconfig"
    cp /usr/include/fontconfig/*.h "$prefix/include/fontconfig/"
    grep -oh 'Fc[A-Z][A-Za-z]*(' "$work/src/libass-0.17.5/libass/ass_fontconfig.c" | sort -u | sed 's/(.*/(void) {}/; s/^/void /' > "$b/fc.c"
    "$b/bin/cc" -shared -Wl,-soname,libfontconfig.so.1 -o "$prefix/lib/libfontconfig.so" "$b/fc.c"
    printf 'Name: fontconfig\nDescription: fontconfig\nVersion: 2.13.0\nLibs: -L%s/lib -lfontconfig\nCflags: -I%s/include\n' "$prefix" "$prefix" > "$prefix/lib/pkgconfig/fontconfig.pc"
  fi
  # As a static library, then linked into one shared library that exports libass's functions only.
  step libass-0.17.5 "${fonts[@]}" -Dasm=disabled -Dlibunibreak=disabled -Dtest=disabled -Dcompare=disabled -Dprofile=disabled -Dfuzz=disabled -Dcheckasm=disabled
  local archives=("$prefix/lib/libfreetype.a" "$prefix/lib/libfribidi.a" "$prefix/lib/libharfbuzz.a")
  local exports; exports=$(grep -v '^$' "$work/src/libass-0.17.5/libass/libass.sym")
  if [ "$os" = linux ]; then
    { echo '{ global:'; sed 's/$/;/' <<< "$exports"; echo 'local: *; };'; } > "$b/ass.map"
    "$b/bin/c++" -shared -s -o "$out/$lib" -Wl,-soname,libass.so -Wl,--version-script="$b/ass.map" -Wl,--gc-sections \
      -Wl,--whole-archive "$prefix/lib/libass.a" -Wl,--no-whole-archive "${archives[@]}" "$prefix/lib/libfontconfig.so" -lm -lpthread
  elif [ "$os" = macos ]; then
    sed 's/^/_/' <<< "$exports" > "$b/ass.exports"
    "$b/bin/c++" -dynamiclib -o "$out/$lib" -install_name @rpath/libass.dylib -Wl,-exported_symbols_list,"$b/ass.exports" -Wl,-dead_strip \
      -Wl,-force_load,"$prefix/lib/libass.a" "${archives[@]}" -framework ApplicationServices -framework CoreFoundation -framework CoreText -liconv
    strip -x "$out/$lib" && codesign -f -s - "$out/$lib"
  else
    { echo 'LIBRARY ass.dll'; echo 'EXPORTS'; echo "$exports"; } > "$b/ass.def"
    "$b/bin/c++" -shared -s -o "$out/$lib" "$b/ass.def" -Wl,--whole-archive "$prefix/lib/libass.a" -Wl,--no-whole-archive \
      "${archives[@]}" -lgdi32 -lole32 -luuid
    rm -f "$out"/*.lib "$out"/*.pdb
  fi
  # Their licenses ask for the copyright notices to come along.
  {
    for l in libass-0.17.5/COPYING freetype-2.14.3/docs/FTL.TXT fribidi-1.0.18/COPYING harfbuzz-15.2.0/COPYING; do
      printf '======== %s ========\n\n' "${l%%/*}"; cat "$work/src/$l"; echo
    done
  } > "$out/libass-licenses.txt"
  ls -la "$out"
}

[ $# -gt 0 ] || set -- linux windows
for os in "$@"; do build "$os"; done
