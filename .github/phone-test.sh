# Walks through the app on a running emulator and saves screenshots to shots/.
A=com.chargeflow.app
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; }
tap() {
  for i in 1 2 3 4; do
    adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1
    p=$(adb shell cat /sdcard/u.xml | python3 -c "
import re,sys
m=re.search(r'(?:text|content-desc)=\"'+re.escape(sys.argv[1])+r'\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',sys.stdin.read())
if m:
    a,b,c,d=map(int,m.groups());print((a+c)//2,(b+d)//2)" "$1")
    if [ -n "$p" ]; then adb shell input tap $p; echo "tapped $1"; sleep 3; return; fi
    sleep 3
  done
  echo "NOT FOUND: $1"
}
notes() { adb shell dumpsys notification --noredact | grep -E "android.(title|text)=" | grep -iE "battery|charg|full|left|limit|cooler" | sort -u; }
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell locksettings set-disabled false
adb shell pm grant $A android.permission.POST_NOTIFICATIONS
adb shell run-as $A mkdir -p shared_prefs
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><boolean name="live" value="true" /><boolean name="alarm" value="true" /><int name="alarmLevel" value="80" /><boolean name="heat" value="true" /><int name="heatC" value="43" /><string name="theme">aurora</string><string name="style">glass</string></map>\n' > battery.xml
adb push battery.xml /data/local/tmp/ > /dev/null
adb shell run-as $A cp /data/local/tmp/battery.xml shared_prefs/battery.xml
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 78; adb shell dumpsys battery set temp 300
adb logcat -c
echo "== open app"; adb shell am start -W -n $A/.MainActivity | grep -E "Status|TotalTime"; sleep 12; shot 1-now
adb shell input keyevent 3; sleep 2
echo "== plug in while closed"; adb shell dumpsys battery set ac 1; adb shell dumpsys battery set status 2; adb shell dumpsys battery set level 79; sleep 6; notes
sleep 65
echo "== reach 81% and 45 C"; adb shell dumpsys battery set level 81; adb shell dumpsys battery set temp 450; sleep 5; notes
adb shell cmd statusbar expand-notifications; sleep 4; shot 2-alerts; adb shell cmd statusbar collapse; sleep 1
adb shell input keyevent 223; sleep 2; adb shell input keyevent 224; sleep 4; shot 3-lock; adb shell dumpsys window | grep -m1 -i 'isKeyguardShowing\|mShowingLockscreen'; adb shell wm dismiss-keyguard; sleep 3
echo "== widgets"; adb shell am start -W -n $A/.WidgetPreview > /dev/null; sleep 7; shot 4-widgets; adb shell input keyevent 4
echo "== unplug"; adb shell dumpsys battery unplug; sleep 5
adb shell run-as $A cat shared_prefs/log.xml
adb shell am start -W -n $A/.MainActivity > /dev/null; sleep 6
tap History; shot 5-history; tap Settings; shot 6-settings
tap Now; adb shell input swipe 500 1500 500 900 400; sleep 2; tap "Bedside mode"; shot 7-bedside; adb shell input keyevent 4; sleep 2; shot 8-back
adb logcat -d | grep -E "FATAL|AndroidRuntime|ANR in|Chargeflow|chromium.*(Uncaught|Error)" | cut -c1-300 | head -40
echo "== reboot"; adb reboot; sleep 10
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'; sleep 60
adb shell dumpsys activity services $A | grep -E "ServiceRecord|isForeground"; notes
adb logcat -d | grep -E "FATAL|AndroidRuntime.*chargeflow|Live updates could" | head
true
