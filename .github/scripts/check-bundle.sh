#!/usr/bin/env bash
# Checks a Play Store bundle for what Google Play rejects: missing signature, wrong version code,
# target below Android 16, or 64-bit native libraries that don't support 16 KB memory pages.
# Usage: check-bundle.sh <file.aab> <expected version code>
set -euo pipefail
aab=$1; expected=$2; work=$(mktemp -d)

curl -sSfL -o "$work/bundletool.jar" https://github.com/google/bundletool/releases/download/1.18.3/bundletool-all-1.18.3.jar
echo "a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29  $work/bundletool.jar" | sha256sum -c -
value() { java -jar "$work/bundletool.jar" dump manifest --bundle="$aab" --xpath="$1"; }

signature=$(jarsigner -verify "$aab")
grep -q "jar verified" <<<"$signature" || { echo "::error::The bundle is not signed"; exit 1; }

package=$(value /manifest/@package)
code=$(value /manifest/@android:versionCode)
name=$(value /manifest/@android:versionName)
target=$(value /manifest/uses-sdk/@android:targetSdkVersion)
echo "$package, version $name ($code), target API $target, $(stat -c %s "$aab") bytes"
[ "$code" = "$expected" ] || { echo "::error::Version code is $code, expected $expected"; exit 1; }
[ "$target" -ge 36 ] || { echo "::error::Google Play requires target API 36"; exit 1; }
manifest=$(java -jar "$work/bundletool.jar" dump manifest --bundle="$aab")
grep -E 'uses-permission|debuggable' <<<"$manifest" || true
# The Play Console declares data sync only; Google limits media processing to converting media files.
if grep -q 'FOREGROUND_SERVICE_MEDIA_PROCESSING' <<<"$manifest"; then echo "::error::The media processing permission is back"; exit 1; fi

unzip -q "$aab" 'base/lib/*' -d "$work"
ls "$work/base/lib"
bad=0
for lib in "$work"/base/lib/arm64-v8a/*.so; do
  align=$(readelf -lW "$lib" | awk '$1 == "LOAD" { print $NF }' | sort -u | tr '\n' ' ')
  echo "$(basename "$lib"): $align"
  for a in $align; do if [ $((a)) -lt 16384 ]; then bad=1; echo "::error::$(basename "$lib") does not support 16 KB pages"; fi; done
done
exit $bad
