#!/bin/bash
# The phone test: the release APK (the exact file Tyler installs) on a real Android emulator.
# Fresh install and launch (the start guide path), relaunch, a walk through every tab, then long
# random touch runs. Any crash or freeze fails the build before it is published.
APK="$1"
PKG=app.shotgunstudio.messmachine
ACT=com.tideclock.messmachine.MainActivity   # the store ID changed, the code package did not
OUT=phone-out
mkdir -p $OUT
fail=0
shot() { timeout 30 adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }
# Dec 8 (runs 293 and 297: the emulator hung, then vanished, with no crash in the app): the host's side of it. Memory,
# the emulator's process and load, the kernel's out-of-memory kills and the tail of any emulator log, so an emulator that
# ran out of memory or crashed can be told from an app that froze.
host() {
  {
    echo "--- host at $(date -u +%T): $*"
    uptime; free -m
    ps aux | grep -i -E 'emulator|qemu' | grep -v grep | head
    sudo -n dmesg 2>/dev/null | grep -i -E 'oom|killed process|out of memory' | tail -5
    for f in $(ls -t ~/.android/avd/*.avd/*.log /tmp/android-*/emu*.log /tmp/*emulator*.log 2>/dev/null | head -2); do echo "-- $f"; tail -n 20 "$f"; done
  } >> $OUT/host.txt 2>&1
}
# every 20 s, one line: host memory, the emulator's resident memory and CPU, the app's memory and how many frames it has
# drawn so far (a count that climbs while nothing moves is a screen that never stops redrawing)
sampler() {
  echo "time host_used_mb host_avail_mb qemu_rss_mb qemu_cpu app_pss_kb frames" > $OUT/host-mem.txt
  while true; do
    m=$(free -m | awk '/Mem:/{print $3" "$7}')
    q=$(ps -eo rss=,pcpu=,args= 2>/dev/null | grep qemu-system | grep -v grep | awk '{r+=$1; c+=$2; n++} END {if (n) printf "%d %.0f", r/1024, c}')
    a=$(timeout 15 adb shell dumpsys meminfo $PKG 2>/dev/null | awk '/TOTAL PSS:/{print $3; exit} /^ *TOTAL /{print $2; exit}')
    fr=$(timeout 15 adb shell dumpsys gfxinfo $PKG 2>/dev/null | awk -F': ' '/Total frames rendered/{print $2; exit}' | tr -d '\r')
    echo "$(date -u +%T) $m ${q:-gone} ${a:--} ${fr:--}" >> $OUT/host-mem.txt
    sleep 20
  done
}
# Nov 25: asked twice, 2 s apart (run 202 said "not running" while the log shows the app alive until the next step),
# and a no is written down with the process list so the next one can be read
alive() {
  adb shell pidof $PKG >/dev/null 2>&1 && return 0
  sleep 2; adb shell pidof $PKG >/dev/null 2>&1 && return 0
  { echo "--- not running at $(date -u +%T)"; timeout 20 adb shell ps -A | grep -i -E "messmachine|shotgun"; timeout 20 adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp"; } >> $OUT/not-running.txt 2>&1
  # is the emulator itself still there? (run 297: "device not found" from here on)
  timeout 10 adb get-state >/dev/null 2>&1 || { echo "emulator gone (adb get-state failed)" >> $OUT/not-running.txt; host "alive: emulator gone"; touch $OUT/emulator-gone; }
  return 1
}
note() { echo "PHONE: $*"; echo "$*" >> $OUT/steps.txt; }
# did a pad swipe open something? (the FX strip, the Edit tray, or the old popup menu), read from the last screen map
padopened() { grep -q -e 'resource-id="fxstrip-' -e 'resource-id="menu-hear"' -e 'resource-id="edit-tabs"' -e "✂ SAMPLE" -e "&#9986; SAMPLE" $OUT/ui-now.xml; }
# Dec 8 (run 293): the test sat 40 minutes on one adb call during the play step and the job ran out of time with no
# word of where. Calls that wait on the app now give up after a limit, and a give-up is written down with the
# process state and a screenshot, so the next run says where it stuck.
lim() { local t=$1; shift; timeout $t "$@"; local r=$?; if [ $r -eq 124 ]; then note "TIMED OUT (${t}s): $*"; fail=1; { echo "--- timed out at $(date -u +%T): $*"; timeout 20 adb shell top -b -n 1 | head -15; timeout 20 adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp"; } >> $OUT/timeouts.txt 2>&1; host "timed out: $*"; timeout 20 adb exec-out screencap -p > "$OUT/timeout-$(date +%s).png" 2>/dev/null; fi; return $r; }
# is Mess Machine the app in front? (a running process alone is not enough: it can sit behind the home screen)
infront() {
  if adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | grep -q $PKG; then note "$1: in front"
  else note "$1: NOT IN FRONT"; fail=1; adb shell am start -n $PKG/$ACT; sleep 4; fi
}
# Android's own "isn't responding" boxes (build 45's run: the emulator's launcher froze and its box sat
# over the app, so the screen map held only that box). Turned off up front; any that still show are closed.
clear_dialogs() {
  for i in 1 2 3; do
    f=$(adb shell dumpsys window | grep mCurrentFocus)
    case "$f" in
      *"Not Responding"*|*"Application Error"*|*"isn't responding"*)
        note "system box over the app, closed: $(echo $f | tr -d '\r')"
        adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
        adb shell input keyevent KEYCODE_BACK; sleep 2 ;;
      *) return ;;
    esac
  done
}
# the centre of the element with this test tag, as "x y" (empty when it is not on screen; the screen map
# is saved as ui-<tag>.xml so a miss can be read afterwards)
centre() {
  clear_dialogs
  lim 60 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  lim 30 adb shell cat /sdcard/ui.xml > $OUT/ui-now.xml
  grep -q "resource-id=\"$1\"" $OUT/ui-now.xml || cp $OUT/ui-now.xml "$OUT/ui-$1.xml"
  cat $OUT/ui-now.xml | python3 -c "
import sys,re
m=re.search(r'resource-id=\"$1\"[^>]*?bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"',sys.stdin.read())
print('%d %d'%((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else '')"
}

textc() {
  lim 60 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  lim 30 adb shell cat /sdcard/ui.xml > $OUT/ui-now.xml
  python3 - "$1" "$OUT/ui-now.xml" <<'PY'
import sys,re
t=open(sys.argv[2],encoding='utf-8',errors='ignore').read()
for m in re.finditer(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',t):
    if re.search(sys.argv[1],m[1],re.I): print('%d %d'%((int(m[2])+int(m[4]))//2,(int(m[3])+int(m[5]))//2)); break
PY
}

adb install -r -g "$APK" || { note "install failed"; exit 1; }
host "start"
sampler & SAMPLER=$!
trap 'kill $SAMPLER 2>/dev/null' EXIT
# let the freshly booted emulator settle, and keep Android's error boxes off the screen
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0
sleep 20
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
adb logcat -c
size=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${size%x*}; H=${size#*x}
note "screen ${W}x${H}"

# 1. first launch of a new build: the start guide opens (build 41 crashed right here)
t=$(adb shell am start -W -n $PKG/$ACT | grep -E "TotalTime" | tr -d '\r')
note "first launch (fresh install, nothing compiled yet): $t ms"
sleep 10; shot 01-first-launch
alive && note "first launch: running" || { note "first launch: NOT RUNNING"; fail=1; }

# 2. close the guide and relaunch from cold
clear_dialogs
xy=$(centre done)
if [ -n "$xy" ]; then adb shell input tap $xy; else adb shell input keyevent KEYCODE_BACK; fi
sleep 2; shot 02-guide-closed
infront "guide closed"
adb shell am force-stop $PKG; sleep 1
t=$(adb shell am start -W -n $PKG/$ACT | grep -E "TotalTime" | tr -d '\r')
note "cold start before the Baseline Profile is compiled: $t ms"
# MM-4, MM-7: compile the app the way Android does overnight (with the Baseline Profile), then time a cold start again
adb shell cmd package compile -m speed-profile -f $PKG >/dev/null 2>&1
adb shell am force-stop $PKG; sleep 1
t=$(adb shell am start -W -n $PKG/$ACT | grep -E "TotalTime" | tr -d '\r')
note "cold start after the Baseline Profile is compiled: $t ms"
sleep 8; shot 03-relaunch
alive && note "relaunch: running" || { note "relaunch: NOT RUNNING"; fail=1; }
infront "relaunch"

# 2b. MM-P64 (Dec 14): a fresh install starts at level 1 (Grub): Play and Sounds, no Synth or Seq tab. Then Settings,
#     Everything on, so the rest of this run walks the whole app
lv1=$(centre tab-Pads); syn=$(centre tab-Synth)
if [ -n "$lv1" ] && [ -z "$syn" ]; then note "level 1: Play shows, the Synth tab waits"; else note "level 1: NOT AS EXPECTED (play='$lv1' synth='$syn')"; fail=1; fi
shot 03b-level-1
m=$(centre menu); [ -n "$m" ] && { adb shell input tap $m; sleep 1; }
st=$(textc "SETTINGS"); [ -n "$st" ] && { adb shell input tap $st; sleep 2; }
ev=$(centre set-everything)
if [ -z "$ev" ]; then note "Everything on: NOT FOUND"; fail=1; else adb shell input tap $ev; sleep 1; note "Everything on: tapped"; fi
d=$(centre done); [ -n "$d" ] && { adb shell input tap $d; sleep 1; }
syn=$(centre tab-Synth)
if [ -n "$syn" ]; then note "Everything on: the Synth tab is out"; else note "Everything on: Synth tab STILL HIDDEN"; fail=1; fi

# 3. every tab, found by its tag (Back is never pressed here: with no sheet open it leaves the app,
#    and build 44's run tapped the home screen for this whole section because of that)
# a tap on a page can open a sheet over the tabs (build 46's run: the Desk page opened Sounds); Done closes it
close_sheets() {
  for i in 1 2 3; do
    # a popup list (a dropdown) has focus: Back closes just the popup (build 47's run: Steps' Copy to list)
    f=$(adb shell dumpsys window | grep mCurrentFocus | tr -d '\r')
    case "$f" in *$PKG*MainActivity*) ;; *PopupWindow*|*$PKG*) adb shell input keyevent KEYCODE_BACK; sleep 1; continue ;; esac
    d=$(centre done); [ -z "$d" ] && return
    adb shell input tap $d; sleep 1
  done
}
# the Play tab, then the loop row under the top bar (Nov 18: loops from every page), then the other tabs
for t in tab-Pads loop-open tab-Synth tab-Steps tab-Perform tab-Sounds; do
  close_sheets
  xy=$(centre "$t")
  [ -z "$xy" ] && { note "$t: NOT FOUND"; fail=1; shot "04-$t"; continue; }
  adb shell input tap $xy; sleep 2
  adb shell input swipe $(( W / 2 )) $(( H / 2 )) $(( W / 2 )) $(( H / 4 )) 300; sleep 1
  shot "04-$t"
  alive || { note "$t: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
  infront "$t"
done
# Nov 22: the song lives in the loop strip: open the strip, then Song, then Back closes it
close_sheets
xy=$(centre tab-Pads); [ -n "$xy" ] && { adb shell input tap $xy; sleep 1; }
xy=$(centre loop-open); [ -n "$xy" ] && { adb shell input tap $xy; sleep 1; }
xy=$(centre loop-song)
# the strip may have been open already (the tap above closed it): tap the readout again
[ -z "$xy" ] && { xy=$(centre loop-open); [ -n "$xy" ] && { adb shell input tap $xy; sleep 1; }; xy=$(centre loop-song); }
if [ -z "$xy" ]; then note "loop-song: NOT FOUND"; fail=1; else adb shell input tap $xy; sleep 2; shot "04-loop-song"; fi
alive || { note "loop-song: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
infront "loop-song"
adb shell input keyevent KEYCODE_BACK; sleep 1

# a long press on a pad plays it (build 84: no hold menu); Menu twice on the bottom dock opens its menu; then a circle on a
# pad opens the sphere
close_sheets
adb shell input tap $(centre tab-Pads); sleep 2
xy=$(centre pad-6)
if [ -z "$xy" ]; then note "pad 6: NOT FOUND"; fail=1; else
  set -- $xy
  adb shell input swipe $1 $2 $1 $2 900; sleep 1
  mxy=$(centre open-padmenu)
  # Nov 18: Menu, then Menu again opens the last thing touched (the pad just held)
  # Nov 29: no Menu / Edit key on the new layouts' bar; a swipe up on the pad opens its tray there
  if [ -n "$mxy" ]; then adb shell input tap $mxy; sleep 1; adb shell input tap $mxy; sleep 1
  # Dec 10: since Dec 9 a swipe up mutes (HotKeys default); a swipe right opens the Edit tray on its FX drawer
  else adb shell input swipe $1 $2 $(( $1 + 260 )) $2 180; sleep 2; fi; shot 05-pad-menu
  # menus open in their own popup window, which carries no test names: look for the menu's words
  centre padmenu >/dev/null
  # Dec 24: on a slow emulator (100% janky frames, run 417 and 419) the 180 ms swipe was sometimes read as a tap and
  # nothing opened; if neither the FX strip nor a menu shows, swipe once more, slower, before calling it a failure
  # Dec 27 (note #32, nightly runs 417 and 423): one slower retry was not always enough on that emulator, so try twice
  # more, slower each time (400 ms, then 700 ms), with a longer wait for the strip to draw
  # Dec 28 (issue #33, nightly run 444): slower was the wrong way. The app only takes a pad swipe that lifts within
  # 300 ms of the touch (App.kt, "quick"; a slow drag is a scroll), so a 400 or 700 ms swipe can never open anything,
  # and a slow emulator can stretch the 180 ms one past 300. Retry faster instead (100 ms, then 60 ms).
  for fast in 100 60; do
    padopened && break
    note "pad swipe right: nothing opened yet, swiping again over $fast ms"
    adb shell input swipe $1 $2 $(( $1 + 260 )) $2 $fast; sleep 3; shot 05b-pad-menu-$fast; centre padmenu >/dev/null
  done
  # the Edit tray (New layout) has test names; the old popup menu (Classic) only its words
  # Dec 10: on the new layouts the default swipe right opens the pad's FX strip (Dec 9); the same swipe closes it
  if grep -q 'resource-id="fxstrip-' $OUT/ui-now.xml; then note "pad swipe right: FX strip opened"; adb shell input swipe $1 $2 $(( $1 + 260 )) $2 180; sleep 1
  else
    # Dec 28 (issue #33): Back only when something opened; with nothing open Back leaves the app ("NOT IN FRONT")
    if padopened; then note "pad menu: opened"; adb shell input keyevent KEYCODE_BACK; sleep 1
    else note "pad menu: DID NOT OPEN"; fail=1; fi
  fi
  infront "after pad menu"
  cx=$1; cy=$2; r=$(( W / 30 ))
  adb shell input motionevent DOWN $(( cx + r )) $cy
  for a in 20 40 60 80 100 120 140 160 180 200 220 240 260 280 300 320 340 360 380 400; do
    px=$(python3 -c "import math;print(int($cx+$r*math.cos(math.radians($a))))"); py=$(python3 -c "import math;print(int($cy+$r*math.sin(math.radians($a))))")
    adb shell input motionevent MOVE $px $py
  done
  shot 06-circle
  adb shell input motionevent UP $cx $cy; sleep 1
fi
alive && note "gestures: running" || { note "gestures: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }

# 3d. the overhaul on the release APK: every colour skin on the Play tab, then the Edit tray's five drawers
#     (R8 shrinks the release build; this is where a stripped class or a bad colour would show)
close_sheets
adb shell input tap $(centre tab-Pads); sleep 1
for sk in classic stage specimen; do  # Dec 7: Felt and Paper and Rust are gone; Specimen (the default) last
  m=$(centre menu); [ -n "$m" ] && { adb shell input tap $m; sleep 1; }
  st=$(textc "SETTINGS"); [ -n "$st" ] && { adb shell input tap $st; sleep 2; }
  k=""; for i in 1 2 3 4 5; do k=$(centre skin-$sk); [ -n "$k" ] && break; adb shell input swipe $(( W / 2 )) $(( H * 3 / 4 )) $(( W / 2 )) $(( H / 3 )) 300; sleep 1; done
  if [ -z "$k" ]; then note "skin $sk: chip NOT FOUND"; fail=1; else adb shell input tap $k; sleep 1; note "skin $sk: picked"; fi
  close_sheets
  shot "10-skin-$sk"
  alive || { note "skin $sk: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
done
p=$(centre pad-1); e=$(centre open-padmenu)
# Nov 29: the new layouts dropped the Edit key from the bottom bar; a swipe up on the pad opens its tray there
if [ -n "$p" ]; then
  if [ -n "$e" ]; then adb shell input tap $p; sleep 1; adb shell input tap $e; sleep 1; adb shell input tap $p; sleep 2
  else set -- $p; adb shell input swipe $1 $2 $(( $1 + 260 )) $2 180; sleep 2
    # Dec 28 (issue #33): the same quick-swipe retries as the pad menu above (the app drops swipes over 300 ms)
    centre edit-tabs >/dev/null
    for fast in 100 60; do
      padopened && break
      note "edit tray swipe: nothing opened yet, swiping again over $fast ms"
      adb shell input swipe $1 $2 $(( $1 + 260 )) $2 $fast; sleep 3; centre edit-tabs >/dev/null
    done
  fi
  if [ -z "$e" ] && ! padopened; then
    # Dec 28 (issue #33): nothing opened at all; say so once, and no Back (it would leave the app)
    note "edit tray: pad swipe opened NOTHING (no FX strip, no tray)"; fail=1; shot "11-nothing"
  elif [ -z "$e" ] && [ -z "$(centre edit-tabs)" ] && grep -q 'resource-id="fxstrip-' $OUT/ui-now.xml; then
    # Dec 10: since Dec 9 no default swipe opens the Edit tray on the new layouts (HotKeys can); its drawers are
    # covered by the big test. Here the FX strip opened: close it with the same swipe and check the app stays up.
    note "edit tray: not on a default swipe since Dec 9 (FX strip opened)"; shot "11-fx-strip"
    set -- $p; adb shell input swipe $1 $2 $(( $1 + 260 )) $2 180; sleep 1
    [ -n "$(centre fxstrip-1)" ] && { adb shell input swipe $1 $2 $(( $1 + 260 )) $2 80; sleep 2; }
    [ -z "$(centre fxstrip-1)" ] && note "fx strip: the same swipe closed it" || { note "fx strip: the same swipe DID NOT close it"; fail=1; }
  else
  for d in sound fx keys mod more; do
    t=$(centre edit-tab-$d)
    if [ -z "$t" ]; then note "edit tray $d: NOT FOUND"; fail=1; else adb shell input tap $t; sleep 1; shot "11-edit-$d"; fi
  done
  # Back closes the tray and stays in the app
  adb shell input keyevent KEYCODE_BACK; sleep 1
  [ -z "$(centre tray)" ] && note "edit tray: Back closed it" || { note "edit tray: Back DID NOT close it"; fail=1; }
  fi
  infront "after the edit tray"
else note "edit tray: pad NOT FOUND"; fail=1; fi
alive && note "skins and edit tray: running" || { note "skins and edit tray: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
infront "gestures"

# 3b. sound and smoothness: play the demo mess for 30 seconds, then read the audio log and the frame stats
#     (reported, not failed on: the emulator has no real audio device or graphics chip)
close_sheets
adb shell input tap $(centre tab-Pads); sleep 1
lim 60 adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
pl=$(centre play)
if [ -n "$pl" ]; then
  lim 30 adb shell input tap $pl
  sleep 30
  shot "12-playing"
  lim 30 adb shell input tap $pl; sleep 1
  a=$(lim 60 adb logcat -d -s MessAudio:I | tail -1 | sed 's/.*MessAudio: //')
  note "sound while playing: ${a:-no audio log}"
  j=$(lim 60 adb shell dumpsys gfxinfo $PKG | grep -E "Total frames rendered|Janky frames" | tr -s ' ' | tr '\n' ';' | tr -d '\r')
  note "frames while playing: $j"
  # Dec 5 (run 257's monkey): Play then Stop in a blink killed the app (the background-play service was stopped
  # before it could show its notification). Ten quick pairs in one shell, then wait out Android's 10 s limit.
  x=${pl% *}; y=${pl#* }
  lim 120 adb shell "for k in 1 2 3 4 5 6 7 8 9 10; do input tap $x $y; input tap $x $y; done"
  sleep 12
  alive && note "quick play and stop: running" || { note "quick play and stop: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
else note "play button: NOT FOUND"; fail=1; fi

# 3c. the shape of an unfolded Fold (MM-16): the inner screen is nearly square. Every tab once, then back.
#     (Tyler's crash on Nov 10 came from resizing; this also checks the app survives the change of shape.)
close_sheets
adb shell wm size 1856x2160; sleep 4
size=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); note "unfolded shape: $size"
for t in tab-Pads tab-Synth tab-Steps tab-Perform tab-Sounds; do
  close_sheets
  xy=$(centre "$t")
  [ -z "$xy" ] && { note "unfolded $t: NOT FOUND"; shot "09-unfolded-$t"; continue; }
  adb shell input tap $xy; sleep 2; shot "09-unfolded-$t"
  alive || { note "unfolded $t: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
done
adb shell wm size reset; sleep 4
alive && note "fold and unfold: running" || { note "fold and unfold: NOT RUNNING"; fail=1; adb shell am start -n $PKG/$ACT; sleep 5; }
infront "after unfolding"

# 4. two long random runs (different seeds), with a cold restart between them
# Dec 10 (Tyler): everyday builds get one short random run (about a minute); the nightly run and live releases get
# the two long ones (MM_PHONE_LONG=1 from the workflow)
if [ "$MM_PHONE_LONG" = "1" ]; then SEEDS="11 2026"; EVENTS=5000; else SEEDS="$(( ${GITHUB_RUN_NUMBER:-11} % 97 + 3 ))"; EVENTS=1500; fi
note "random runs: $SEEDS, $EVENTS events each"
for seed in $SEEDS; do
  # no menu key (build 53's run: it opened Android's own Internet dialog, which froze), and Android's own
  # freezes don't stop the run; only Mess Machine's crashes and freezes count
  adb shell cmd statusbar collapse >/dev/null 2>&1
  # Dec 10 (run 331): the emulator itself vanished during a monkey run and the job sat until its 45-minute limit;
  # the run now has a limit and a gone emulator ends the test at once, written down as the emulator's failure
  lim 600 adb shell monkey -p $PKG -s $seed --throttle 35 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --pct-nav 0 --pct-majornav 0 \
    --pct-touch 55 --pct-motion 35 --pct-trackball 0 --ignore-timeouts -v $EVENTS > $OUT/monkey-$seed.txt 2>&1
  tail -3 $OUT/monkey-$seed.txt
  if ! timeout 10 adb get-state >/dev/null 2>&1; then note "monkey $seed: the emulator itself went away (no app crash seen)"; host "monkey $seed: emulator gone"; touch $OUT/emulator-gone; fail=1; break; fi
  shot "07-after-monkey-$seed"
  other=$(grep -E "// NOT RESPONDING|// CRASH" $OUT/monkey-$seed.txt | grep -v "$PKG" | head -2 | tr -d '\r')
  [ -n "$other" ] && note "monkey $seed: Android itself froze or crashed (not the app): $other"
  if grep -E "// CRASH: $PKG|// NOT RESPONDING: $PKG" $OUT/monkey-$seed.txt || adb logcat -d | grep -q "ANR in $PKG"; then
    note "monkey $seed: CRASH or freeze in the app"; fail=1
  elif ! alive; then note "monkey $seed: app not running after the run"; fail=1
  else note "monkey $seed: clean"; fi
  adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/$ACT; sleep 5
done
alive && note "after everything: running" || { note "after everything: NOT RUNNING"; fail=1; }
shot 08-end

host "end"
timeout 60 adb logcat -d > $OUT/logcat.txt
grep -n "Process: $PKG" -B3 -A45 $OUT/logcat.txt > $OUT/crashes.txt
grep -n "ANR in $PKG" -A10 $OUT/logcat.txt >> $OUT/crashes.txt
if [ -s $OUT/crashes.txt ]; then note "crashes found"; cat $OUT/crashes.txt | head -120; fail=1; fi
cat $OUT/steps.txt
# Dec 10: the workflow runs the whole test again on a fresh emulator once, but only when the emulator itself went
# away and nothing points at the app (no crash, no freeze, no "NOT" step before the emulator was lost)
if [ -f $OUT/emulator-gone ] && [ -s $OUT/crashes.txt ]; then rm -f $OUT/emulator-gone; fi
exit $fail
