#!/usr/bin/env bash
# Install / update the "应用列表" app on the speaker, so that the stock launcher's
# "英语绘本" tile opens it.
#
#   bash install.sh                # build, install, reboot        (first install)
#   bash install.sh --no-reboot    # build, install                (update; takes effect at once
#                                  #                               when an earlier build is installed)
#   bash install.sh --no-build ... # install the existing app/build/outputs/apk/release/app-release.apk
#   bash uninstall.sh              # remove it again
#
# Needs JDK 17+ (JAVA_HOME) for the Gradle build, and adb (D:\Coding\SDK\platform-tools,
# or set ADB=...) with adbd running as root.
#
# The tile starts whatever package is called com.gkid.gkidshow. That name belongs
# to the retired GKID app preinstalled in /vendor/app/gkid (read-only). A same-named
# APK in /system/app is scanned first at boot and takes the package over; deleting
# it gives the vendor app back. Nothing else on the device is modified.
set -euo pipefail

ADB=${ADB:-adb}
export MSYS_NO_PATHCONV=1   # Git Bash would otherwise rewrite /system/... paths

# the same directory, once for this shell and once for native tools such as adb.exe
root=$(cd "$(dirname "$0")" && pwd)
root_native=$root
command -v cygpath >/dev/null && root_native=$(cygpath -m "$root")
apk="$root_native/app/build/outputs/apk/release/app-release.apk"

do_build=1
do_reboot=1
for arg in "$@"; do
    case "$arg" in
        --no-reboot) do_reboot=0 ;;
        --no-build) do_build=0 ;;
        *) echo "unknown option: $arg" >&2; exit 2 ;;
    esac
done

if [ "$do_build" = 1 ]; then
    if [ -z "${JAVA_HOME:-}" ] && [ -d /c/Users/j1997/.jdks/corretto-17.0.6 ]; then
        export JAVA_HOME=/c/Users/j1997/.jdks/corretto-17.0.6   # the java on PATH here is 1.8
    fi
    (cd "$root" && ./gradlew assembleRelease)
fi
[ -f "$apk" ] || { echo "missing $apk; run: ./gradlew assembleRelease" >&2; exit 1; }

"$ADB" wait-for-device
"$ADB" shell 'id' | grep -q 'uid=0' || { echo "adbd is not root; aborting" >&2; exit 1; }

echo "== copy to /system/app/GkidAppList"
"$ADB" push "$apk" /data/local/tmp/AppList.apk
"$ADB" shell '
set -e
mount -o rw,remount /
mkdir -p /system/app/GkidAppList
cp /data/local/tmp/AppList.apk /system/app/GkidAppList/AppList.apk
chown root:root /system/app/GkidAppList/AppList.apk
chmod 755 /system/app/GkidAppList
chmod 644 /system/app/GkidAppList/AppList.apk
restorecon -R /system/app/GkidAppList
sync
mount -o ro,remount / || true   # / is read-only again after the reboot anyway
'

echo "== live update"
# Signed with the same key as the copy in /system/app, so this replaces the running
# version at once when an earlier build is installed. On a first install the name is
# still held by the vendor app and this is refused; the reboot does the job then.
"$ADB" shell 'pm install -r /data/local/tmp/AppList.apk; rm -f /data/local/tmp/AppList.apk' \
    || echo "not installed live - a reboot is needed before the tile opens the list"

if [ "$do_reboot" = 1 ]; then
    echo "== reboot"
    "$ADB" reboot
fi
