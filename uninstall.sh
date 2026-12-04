#!/usr/bin/env bash
# Undo install.sh: the app list is removed; the vendor GKID app comes back after the reboot.
#
# Do not "pm uninstall" the copy in /system/app: uninstalling a system app only hides it
# for the user, and that hidden state would stick to the name com.gkid.gkidshow and hit
# the vendor app that takes the name back. Only a live-installed update is uninstalled,
# which restores the /system/app copy and leaves the "installed" state alone.
set -euo pipefail

ADB=${ADB:-adb}
export MSYS_NO_PATHCONV=1

"$ADB" wait-for-device
"$ADB" shell 'id' | grep -q 'uid=0' || { echo "adbd is not root; aborting" >&2; exit 1; }

"$ADB" shell '
if pm path com.gkid.gkidshow | grep -q "^package:/data/app/"; then
    pm uninstall com.gkid.gkidshow
fi
set -e
mount -o rw,remount /
rm -rf /system/app/GkidAppList
rm -f /data/local/tmp/AppList.apk
sync
mount -o ro,remount / || true
ls /system/app | grep -q GkidAppList && echo "still there?" || echo "removed"
'

echo "== reboot"
"$ADB" reboot
