#!/bin/bash
# Uses the packaged Mac app as a person would: the keys that open the add bar, closing and reopening. Needs a
# Mac that lets the terminal press keys, as GitHub's do. Leaves pictures in desktop/build. Usage: mac.sh <Uphill.app>
export UPHILL_DATA="${RUNNER_TEMP:-/tmp}/uphill-mac"
app="$1/Contents/MacOS/Uphill"; out="$PWD/desktop/build"; json="$UPHILL_DATA/uphill.json"; failed=0
mkdir -p "$UPHILL_DATA"
today=$(date +%F); tomorrow=$(date -v+1d +%F)
cat > "$json" <<J
{"tasks":[{"id":1790000000000001,"title":"Morning walk","weight":2,"date":"$today","done":true},
{"id":1790000000000002,"title":"Finish the slides","weight":3,"date":"$today","steps":[{"text":"Outline","done":true},{"text":"Charts","done":false}]}],
"settings":{"quickKeys":1,"desktopWallpaper":true}}
J
front() { osascript -e 'tell application "System Events" to name of first process whose frontmost is true'; }
windows() { osascript -e "tell application \"System Events\" to name of windows of (first process whose unix id is $pid)" 2>/dev/null | sed 's/, /\n/g' | grep -cx Uphill; }
keys() { osascript -e "tell application \"System Events\" to $1"; }
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: wanted '$3', got '$2'"; failed=1; fi; }
task() { python3 -c "import json,sys; print(*[(t['date'], t.get('time')) for t in json.load(open(sys.argv[1]))['tasks'] if t['title']==sys.argv[2]] or ['none'])" "$json" "$1"; }

open -a TextEdit; sleep 3
"$app" --background & pid=$!
sleep 8
osascript -e 'tell application "TextEdit" to activate'; sleep 1
screencapture -x "$out/mac-1-background.png"
check "opens without a window" "$(windows)" 0
# Opens the add bar. A slow Mac may still be starting Uphill, so this presses until it has come to the front.
bar() { for i in $(seq 25); do keys 'key code 32 using {control down, option down}'; for j in 1 2 3 4; do sleep 1; [ "$(front)" = Uphill ] && sleep 1 && return; done; done; }
bar; check "the keys open the add bar" "$(front)" Uphill
keys 'keystroke "Gym tomorrow 6pm"'; sleep 1
screencapture -x "$out/mac-2-add.png"
keys 'key code 36'; sleep 2
check "typed into the add bar" "$(task Gym)" "('$tomorrow', 1080)"
check "TextEdit is back in front" "$(front)" TextEdit
bar; check "and again" "$(front)" Uphill
keys 'key code 53'; sleep 2
check "Escape closes it" "$(front)" TextEdit
screencapture -x "$out/mac-3-closed.png"
"$app"; code=$?; sleep 5
check "a second one only calls the first" "$code" 0
screencapture -x "$out/mac-4-window.png"
check "which opens its window" "$(windows)" 1
check "in front" "$(front)" Uphill
kill $pid; sleep 2

# Closing the window during a session must not end it. $1 is the task, 0 for a break; $2 the seconds left.
session() {
  python3 - "$json" "$1" "$2" <<'P'
import json,sys,time
p=sys.argv[1]; s=json.load(open(p)); now=int(time.time()*1000); s.pop('ended',None)
s['settings'].update(desktopWallpaper=False,lockScreen=False,quickKeys=0)
s['focus']=dict(taskId=int(sys.argv[2]),startedAt=now-60000,endsAt=now+1000*int(sys.argv[3]))
json.dump(s,open(p,'w'))
P
  "$app" & pid=$!
  sleep 10
  check "a session with its window" "$(windows)" 1
  osascript -e "tell application \"System Events\" to click (first button of window \"Uphill\" of (first process whose unix id is $pid) whose subrole is \"AXCloseButton\")" >/dev/null
  sleep 4
}
running() { kill -0 $pid 2>/dev/null && echo yes || echo no; }
session 0 30
check "closing it keeps the session going" "$(running) $(windows)" "yes 0"
for i in $(seq 90); do [ "$(running)" = no ] && break; sleep 1; done
check "and Uphill quits by itself after it" "$(running)" no
session 1790000000000002 25
sleep 15
screencapture -x "$out/mac-5-question.png"
check "it asks if the task is finished, with the window closed" "$(running) $(python3 -c "import json,sys; s=json.load(open(sys.argv[1])); print(bool(s.get('ended')), [t.get('done',False) for t in s['tasks'] if t['title']=='Finish the slides'][0])" "$json")" "yes True False"
kill $pid 2>/dev/null; sleep 2
exit $failed
