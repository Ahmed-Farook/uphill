import { climb, paintScene, still } from '/assets/scene.js';
import { BREAK, MORE, TONES, asking, left, span, worked, openStore, listOn, laterThan, share, leftovers, repeatOf, repeatText, sceneOf, streak, bestStreak, focusByDay, duration, plus, week, weekStart, weekText, weekToShow, weekday, KEEP_DAYS, WEIGHTS, EVERY_DAY, MAX_NOTE, MAX_STEP, MAX_STEPS } from '/app/store.js';
import { readPlan, describe, dayName, timeText } from '/app/quick.js';
import { openSync } from '/app/sync.js';
import { openCalendar, eventsOn, eventTime, isOver, isNow } from '/app/calendar.js';

const $ = id => document.getElementById(id), root = document.documentElement;
let storage;
try { storage = localStorage; storage.getItem('uphill'); } catch { storage = { getItem: () => null, setItem() { throw Error('blocked'); } }; }
const store = openStore(storage), sync = openSync(store, storage), calendar = openCalendar(storage);

// ---------------------------------------------------------------- a tiny way to describe the page

/** An element. `k` names it, so that it stays the same one, with its focus and its text, when the page changes. */
function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on') || k === 'value') el[k] = v; else if (k === 'k') el.dataset.k = v; else el.setAttribute(k, v === true ? '' : v);
  }
  el.append(...kids.flat(9).filter(c => c != null && c !== false));
  return el;
}
const EVENTS = ['onclick', 'onchange', 'oninput', 'onsubmit', 'onkeydown', 'onblur', 'onpointerdown'];
function icon(d) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  svg.setAttribute('viewBox', '0 0 24 24'); svg.setAttribute('aria-hidden', 'true'); path.setAttribute('d', d); svg.append(path);
  return svg;
}
/** An icon drawn with a line, as the apps have them. */
function line(d) { const svg = icon(d); svg.setAttribute('class', 'line'); return svg; }
const BACK = 'M15.41 7.41 14 6l-6 6 6 6 1.41-1.41L10.83 12z', NEXT = 'M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z', TICK = 'M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z';
const CROSS = 'M18.300 7.100 16.900 5.700 12 10.600 7.100 5.700 5.700 7.100 10.600 12l-4.900 4.900 1.400 1.400 4.900-4.900 4.900 4.900 1.400-1.400L13.400 12z', PLUS = 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6z';
/** Makes el's children like `kids`, changing as little as possible. */
function patch(el, kids) {
  const named = new Map([...el.children].filter(c => c.dataset?.k).map(c => [c.dataset.k, c]));
  let at = el.firstChild;
  for (const kid of kids) {
    const key = kid.dataset?.k, old = key ? named.get(key) : at && !at.dataset?.k ? at : null;
    if (!old || old.nodeName !== kid.nodeName) { el.insertBefore(kid, at); continue; }
    if (old === at) at = at.nextSibling; else el.insertBefore(old, at);
    if (old.nodeType === 3) { if (old.data !== kid.data) old.data = kid.data; continue; }
    for (const { name } of [...old.attributes]) if (!kid.hasAttribute(name) && !(old.nodeName === 'CANVAS')) old.removeAttribute(name);
    for (const { name, value } of kid.attributes) if (old.getAttribute(name) !== value) old.setAttribute(name, value);
    for (const e of EVENTS) old[e] = kid[e];
    if (['INPUT', 'TEXTAREA'].includes(old.nodeName) && old !== document.activeElement && old.value !== kid.value) old.value = kid.value;
    patch(old, [...kid.childNodes]);
  }
  while (at) { const next = at.nextSibling; at.remove(); at = next; }
}

const choice = (label, options, now, pick) => h('div', { class: 'seg', role: 'radiogroup', 'aria-label': label },
  options.map(([value, text]) => h('button', { type: 'button', role: 'radio', 'aria-checked': String(value === now), onclick: () => pick(value) }, text)));
const pill = (text, onclick, main) => h('button', { type: 'button', class: main ? 'pill main' : 'pill', onclick }, text);
const head = (title, sub, beside, back) => h('header', { class: 'head', k: 'head' }, back && h('a', { class: 'round back', href: '#home', 'aria-label': 'Back' }, icon(BACK)), h('h1', null, title, beside && h('small', null, beside)), h('p', { class: 'sub' }, sub));
/** A row of a card that opens to change what it says at the right. One is open at a time. */
const fold = (k, title, value, ...kids) => h('div', { k }, h('button', { type: 'button', class: 'line-row', 'aria-expanded': String(unfolded === k), onclick: () => { unfolded = unfolded === k ? '' : k; render(); } }, h('span', null, title), h('span', null, value, icon(NEXT))),
  unfolded === k && h('div', { class: 'inside', k: 'inside' }, kids));
const longDay = key => new Date(Date.parse(key)).toLocaleDateString('en', { weekday: 'long', month: 'long', day: 'numeric', timeZone: 'UTC' });
const count = (n, one, many = one + 's') => `${n} ${n === 1 ? one : many}`;

// ---------------------------------------------------------------- where we are

const ua = navigator.userAgent, ios = /iPhone|iPad|iPod/.test(ua) || /Macintosh/.test(ua) && navigator.maxTouchPoints > 1;
const installed = navigator.standalone || matchMedia('(display-mode: standalone)').matches, touch = matchMedia('(pointer: coarse)');
const pages = { home, focus, climbs, settings, task: taskPage }, wide = matchMedia('(min-width: 860px)');
/** Which tasks Home lists; also how many days ahead each list begins. */
const TODAY = 0, TOMORROW = 1, LATER = 2;
let page = 'home', list = TODAY, draft = '', adding = false, unfolded = '', sure = null, homeAt = 0, asTyped = false, opened = null, weight = 2, picked = null, custom = {}, month = store.today().slice(0, 7), day = store.today(), monday = weekStart(day), poster = false, wanted = null, allEvents = '', seenWeek = '', prompt = null, hintClosed = false;
try { hintClosed = !!storage.getItem('uphill.hint'); seenWeek = storage.getItem('uphill.week') ?? ''; } catch { /* blocked */ }

function go() {
  const was = page, name = location.hash.slice(1);
  page = name in pages ? name : 'home';
  if (page === 'task' && !store.state.tasks.some(t => t.id === opened)) { page = 'home'; history.replaceState(null, '', '#home'); }
  if (page !== 'task') opened = null;
  adding = false; unfolded = ''; sure = null; custom = {}; day = store.today(); month = day.slice(0, 7);
  monday = wanted ?? weekStart(day); poster = !!wanted; wanted = null;
  if (page === 'settings') sync.check();
  render(); scrollTo(0, was === 'task' && page === 'home' ? homeAt : 0);
}
/** A task opens as a page on a phone, and under its row on a wider screen. */
function openTask(id) {
  if (wide.matches) { opened = opened === id ? null : id; render(); return; }
  opened = id; homeAt = scrollY; location.hash = 'task';
}
function closeTask() {
  opened = null;
  if (page === 'task') { page = 'home'; history.back(); }
  render();
}
let toastTimer;
function toast(text) {
  document.querySelector('.toast')?.remove(); clearTimeout(toastTimer);
  document.body.append(h('div', { class: 'toast', role: 'status' }, text));
  toastTimer = setTimeout(() => document.querySelector('.toast')?.remove(), 4000);
}

// ---------------------------------------------------------------- Home

function home(s) {
  const today = store.today(), on = plus(today, list), tasks = list === LATER ? laterThan(s, plus(today, 1)) : listOn(s, on), cap = s.settings.dailyCap, old = leftovers(s, today), todays = listOn(s, today), back = weekToShow(s, today, new Date().getHours() >= 17, seenWeek);
  const open = todays.filter(t => !t.done).length;
  return [
    head('Today', !todays.length ? 'Nothing planned yet' : !open ? 'All done' : `${count(open, 'task')} left`, new Date(Date.parse(today)).toLocaleDateString('en', { weekday: 'short', month: 'short', day: 'numeric', timeZone: 'UTC' })),
    over(s),
    ios && !installed && !hintClosed && h('section', { class: 'card', k: 'hint' }, h('h2', null, 'Keep Uphill on your Home Screen'),
      h('p', { class: 'note' }, 'Press Share, then Add to Home Screen. Do this before you add your tasks: the Home Screen version starts its own list, and Safari may clear this one if you don\u2019t open it for a week.'),
      pill('Got it', () => { hintClosed = true; try { storage.setItem('uphill.hint', '1'); } catch { /* blocked */ } render(); })),
    store.failed && h('section', { class: 'card', k: 'failed', role: 'alert' }, h('h2', null, 'Your browser isn\u2019t keeping your tasks'), h('p', { class: 'note' }, 'They will be gone when you close this page. A private window or blocked site data is the usual reason.')),
    back && h('section', { class: 'card', k: 'week' }, h('h2', null, 'Look back on your week'), h('p', { class: 'note' }, weekFacts(back)),
      h('div', { class: 'pills' }, pill('Look back', () => { wanted = back.start; saw(back.start); location.hash = 'climbs'; }, true), pill('Not now', () => { saw(back.start); render(); }))),
    old.length > 0 && h('section', { class: 'card', k: 'old' }, h('h2', null, `${old.length} unfinished from before`), h('p', { class: 'note' }, 'Bring them into today, or let them go.'),
      h('div', { class: 'pills' }, pill('Carry over', store.carryOver, true), pill('Let go', store.letGo))),
    h('div', { class: 'days', k: 'days' }, ['Today', 'Tomorrow', 'Later'].map((text, v) => h('button', { type: 'button', 'aria-pressed': String(list === v), onclick: () => { list = v; opened = null; render(); } }, text)), list !== LATER && h('span', null, `${tasks.length} of ${cap}`)),
    list !== LATER && eventCard(on, today),
    !tasks.length && h('p', { class: 'empty', k: 'empty' }, list === LATER ? 'Nothing planned further ahead. Type a task with its day, like \u201CDentist Friday 10am\u201D.' : list ? `What should tomorrow start with? Add up to ${cap}.` : `What would make today a good day? Add up to ${cap}.`),
    h('ul', { id: 'tasks', k: 'tasks' }, tasks.map((t, i) => [list === LATER && t.date !== tasks[i - 1]?.date && h('li', { class: 'when', k: t.date }, dayName(t.date, today)), row(s, t, t.date, tasks)])),
    h('p', { class: 'under', k: 'under' }, list !== LATER && tasks.length >= cap ? (list ? 'Tomorrow\u2019s hill is full.' : open ? 'Today\u2019s hill is full. Finish these first.' : '') : list !== LATER && tasks.filter(t => !t.done).length > 1 ? touch.matches ? 'Hold a task and drag to reorder it.' : 'Drag a task to reorder it.' : ''),
  ];
}
/** What is on the user's calendar that day: at most three until the rest is asked for, as the tasks are what Home is about. */
function eventCard(on, today) {
  const events = eventsOn(calendar.state.events, on), now = on === today ? Date.now() : 0, coming = events.filter(e => !isOver(e, now)), short = coming.slice(0, 3), whole = allEvents === on;
  if (!events.length) return null;
  return h('section', { class: 'events', k: 'events', 'aria-label': 'Calendar' },
    !short.length && !whole && h('p', null, 'Nothing more on your calendar today'),
    h('ul', null, (whole ? events : short).map(e => h('li', { class: isOver(e, now) ? 'over' : isNow(e, now) ? 'on' : null }, h('span', null, e.title), h('small', null, isNow(e, now) ? 'Now' : eventTime(e, on))))),
    events.length > short.length && h('button', { type: 'button', 'aria-expanded': String(whole), onclick: () => { allEvents = whole ? '' : on; render(); } }, whole ? 'Show less' : `Show all ${events.length}`));
}
/** What the line being typed will become, and the day it will be on. */
function plan(on) {
  const found = draft.trim() ? readPlan(draft, on) : null;
  return { found, use: found && !asTyped ? found : { title: draft.trim(), day: on, time: -1, days: 0 } };
}
/** The list a new task goes to: the one in view, or today's from the other pages. */
const into = () => page === 'home' ? list : TODAY;
/** Shown before it counts. */
function understood(s, on) {
  const { found, use } = plan(on), today = store.today(), cap = s.settings.dailyCap, full = listOn(s, use.day).length >= cap;
  const say = (...kids) => h('div', { class: 'plan', k: 'plan' }, h('p', { role: 'status' }, kids), found && h('button', { type: 'button', k: 'typed', onclick: () => { asTyped = !asTyped; render(); $('title')?.focus(); } }, asTyped ? 'Use the date' : 'Keep as typed'));
  if (full && (draft.trim() || into() !== LATER)) return say(h('b', null, `${dayName(use.day, today)} is full, with ${count(cap, 'task')}.`));
  if (!draft.trim()) return say(into() === LATER ? 'Say when, like \u201CFriday 10am\u201D or \u201CMarch 3\u201D.' : 'Try \u201CGym tomorrow 6pm\u201D or \u201CRead every day\u201D.');
  return say(h('b', null, describe(use, today)), use.time >= 0 && h('small', null, sync.state.on ? 'Your other Uphill apps will remind you.' : 'Shown on the task. Only the apps can remind you.'));
}
function addSheet(s) {
  return [
    h('button', { type: 'button', class: 'shade', k: 'shade', tabindex: -1, 'aria-label': 'Close', onclick: closeAdd }),
    h('form', { id: 'add', k: 'add', role: 'dialog', 'aria-modal': 'true', 'aria-label': 'Add a task', onsubmit: submit, onkeydown: e => { if (e.key === 'Escape') { e.stopPropagation(); closeAdd(); } } },
      h('div', { class: 'line' },
        h('input', { id: 'title', k: 'title', 'aria-label': 'Task', placeholder: 'Type a task here', maxlength: 200, autocomplete: 'off', enterkeyhint: 'done', value: draft, oninput: e => { draft = e.target.value; if (!draft.trim()) asTyped = false; render(); } }),
        draft.trim() ? h('button', { class: 'pill main', k: 'do' }, 'Add') : h('button', { type: 'button', class: 'pill', k: 'close', onclick: closeAdd }, 'Close')),
      understood(s, plus(store.today(), into())),
      h('div', { class: 'seg', role: 'radiogroup', 'aria-label': 'Weight' }, WEIGHTS.map((text, i) => h('button', { type: 'button', role: 'radio', 'aria-checked': String(weight === i + 1), onclick: () => { weight = i + 1; render(); $('title')?.focus(); } }, text)))),
  ];
}
/** Keeps the sheet above the keyboard, which covers part of the page on a phone. */
function fitSheet() {
  const v = window.visualViewport;
  if (v && adding) Object.assign($('sheet').style, { top: v.offsetTop + 'px', height: v.height + 'px', bottom: 'auto' });
}
for (const what of ['resize', 'scroll']) window.visualViewport?.addEventListener(what, fitSheet);
/** Within the click itself, or a phone wouldn't bring up its keyboard. */
function openAdd() { adding = true; render(); fitSheet(); $('title').focus(); }
$('open').onclick = openAdd;
function closeAdd() { adding = asTyped = false; draft = ''; render(); $('open').focus({ preventScroll: true }); }
function submit(e) {
  e.preventDefault();
  if (!draft.trim()) return closeAdd();
  const on = plus(store.today(), into()), { use } = plan(on), typed = draft;
  draft = ''; // before the store changes, which draws the page again
  if (store.add(use.title, weight, use.day, use.time, use.days)) {
    asTyped = false; weight = 2; keep();
    const name = dayName(use.day, store.today());
    toast(`Added for ${use.day <= plus(store.today(), 1) ? name.toLowerCase() : name}.`);
  } else draft = typed;
  const field = $('title');
  if (field) { field.value = draft; field.focus(); }
  render();
}

function row(s, t, on, tasks) {
  const days = repeatOf(s, t)?.days ?? 0, open = opened === t.id, now = s.focus?.taskId === t.id, today = on === store.today();
  const steps = t.steps ?? [], facts = [now && 'Focusing now', WEIGHTS[t.weight - 1], days && repeatText(days), t.time >= 0 && !t.done && timeText(t.time), steps.length && `${steps.filter(p => p.done).length} of ${count(steps.length, 'step')}`].filter(Boolean).join(' · ');
  return h('li', { class: 'task ' + (t.done ? 'done' : ['light', 'medium', 'heavy'][t.weight - 1]), k: t.id },
    h('div', { class: 'row', onpointerdown: t.done || open || list === LATER ? null : e => grab(e, t.id) },
      h('button', { type: 'button', class: 'check', k: 'check', role: today ? 'checkbox' : null, 'aria-checked': today ? String(t.done) : null, 'aria-label': today ? t.title : `${t.title}, not for today`,
        onclick: () => today ? store.toggle(t.id) : toast(list === LATER ? 'You can tick this one off on its day.' : 'You can tick this one off tomorrow.') }, h('i')),
      h('button', { type: 'button', class: 'what', k: 'what', 'aria-expanded': wide.matches ? String(open) : null, 'aria-keyshortcuts': 'Alt+ArrowUp Alt+ArrowDown', onclick: () => openTask(t.id),
        onkeydown: e => {
          if (!e.altKey || !['ArrowUp', 'ArrowDown'].includes(e.key) || t.done || list === LATER) return;
          e.preventDefault();
          const ids = tasks.filter(o => !o.done).map(o => o.id), i = ids.indexOf(t.id), j = i + (e.key === 'ArrowUp' ? -1 : 1);
          if (ids[j]) { [ids[i], ids[j]] = [ids[j], ids[i]]; store.arrange(ids); }
        } }, h('b', null, t.title), h('small', { class: now ? 'now' : null }, facts), t.note && !t.done && !open && h('small', { class: 'line' }, t.note)),
      today && !t.done && h('button', { type: 'button', class: 'icon play', k: 'play', 'aria-label': `Focus on ${t.title}`, onclick: () => { picked = t.id; location.hash = 'focus'; } }, icon('M8 5v14l11-7z'))),
    steps.length > 0 && !t.done && !open && h('ul', { class: 'parts', k: 'parts' }, steps.map((p, i) => h('li', null, today
      ? h('button', { type: 'button', role: 'checkbox', 'aria-checked': String(p.done), onclick: () => store.tickStep(t.id, i) }, h('i'), h('span', null, p.text))
      : h('div', null, h('i'), h('span', null, p.text))))),
    open && h('div', { class: 'box', k: 'box' }, details(s, t, false)));
}
/** All that can be done with a task. [alone] on a page of its own, where deleting is at the top. */
function details(s, t, alone) {
  const days = repeatOf(s, t)?.days ?? 0, today = t.date === store.today(), steps = t.steps ?? [], ticked = steps.filter(p => p.done).length, other = today ? plus(t.date, 1) : store.today();
  const change = (i, text) => store.steps(t.id, l => l.map((p, at) => at === i ? { ...p, text } : p)), leave = e => { if (e.key === 'Enter') { e.preventDefault(); e.target.blur(); } };
  const rename = e => { const text = e.target.value.replace(/\s+/g, ' ').trim(); store.rename(t.id, text); e.target.value = text || t.title; };
  const act = (icon, text, onclick, danger) => h('button', { type: 'button', class: danger ? 'danger' : null, k: text, onclick }, line(icon), text), section = (title, value) => h('h3', { class: 'sec', k: title }, title, h('span', null, value));
  const BIN = 'M4.800 6.800h14.400M9.300 6.600V5a1.200 1.200 0 0 1 1.200-1.200h3a1.200 1.200 0 0 1 1.200 1.200v1.600M6.600 7l.7 11.600a1.600 1.600 0 0 0 1.600 1.500h6.200a1.600 1.600 0 0 0 1.600-1.500L17.400 7M10.300 10.800v5.400M13.700 10.800v5.400';
  return [
    alone ? h('textarea', { class: 'big', k: 'name', 'aria-label': 'Task name', rows: 1, value: t.title, maxlength: 200, enterkeyhint: 'done', oninput: grow, onchange: rename, onkeydown: leave })
      : h('input', { class: 'field', k: 'name', 'aria-label': 'Task name', value: t.title, maxlength: 200, enterkeyhint: 'done', onchange: rename, onkeydown: leave }),
    h('textarea', { class: alone ? 'plain' : 'field', k: 'note', 'aria-label': 'Note', placeholder: 'Add a note', rows: 1, maxlength: MAX_NOTE, value: t.note ?? '', oninput: grow, onchange: e => store.note(t.id, e.target.value) }),
    !t.done && choice('Weight', WEIGHTS.map((w, i) => [i + 1, w]), t.weight, w => store.weigh(t.id, w)),
    section('Steps', steps.length ? `${ticked} of ${steps.length}` : ''),
    h('div', { class: 'edit', k: 'edit' }, steps.map((p, i) => h('div', { k: 'step' + i },
      h('button', { type: 'button', class: p.done ? 'tick step on' : 'tick step', k: 'tick', role: 'checkbox', 'aria-checked': String(p.done), 'aria-label': p.text, disabled: !today, onclick: () => store.tickStep(t.id, i) }, h('i')),
      h('input', { k: 'text', 'aria-label': `Step ${i + 1}`, value: p.text, maxlength: MAX_STEP, enterkeyhint: 'done', onchange: e => change(i, e.target.value), onkeydown: leave }),
      h('button', { type: 'button', class: 'icon soft', k: 'gone', 'aria-label': `Remove step ${i + 1}`, onclick: () => store.steps(t.id, l => l.filter((_, at) => at !== i)) }, icon(CROSS)))),
      steps.length < MAX_STEPS && h('div', { k: 'fresh' }, h('span', { class: 'plus', k: 'plus' }, icon(PLUS)), h('input', { k: 'text', 'aria-label': 'New step', placeholder: 'Add a step', maxlength: MAX_STEP, enterkeyhint: 'done', onchange: addStep(t.id), onkeydown: e => { if (e.key === 'Enter') { e.preventDefault(); addStep(t.id)(e); } } }))),
    section('Repeat', days ? repeatText(days) : 'Never'),
    h('div', { class: 'week', k: 'repeat', role: 'group', 'aria-label': 'Repeat on' }, ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'].map((name, i) =>
      h('button', { type: 'button', 'aria-pressed': String(!!(days & 1 << i)), 'aria-label': name, onclick: () => days ^ 1 << i ? store.repeat(t.id, days ^ 1 << i) : store.stopRepeat(t.id) }, name[0]))),
    h('div', { class: 'acts', k: 'acts' }, days ? [
      !t.done && act('M6 6.200l8 5.800-8 5.800zM18 6.200v11.600', today ? 'Skip today' : t.date === plus(store.today(), 1) ? 'Skip tomorrow' : 'Skip this day', () => { store.remove(t.id); closeTask(); }),
      act(CROSS_LINE, 'Stop repeating', () => store.stopRepeat(t.id), true),
    ] : [
      act('M16.500 3.500l3 3-3 3M19.200 6.500H8A3.500 3.500 0 0 0 4.500 10v1.200M7.500 20.500l-3-3 3-3M4.800 17.500H16a3.500 3.500 0 0 0 3.500-3.500v-1.200', 'Every day', () => store.repeat(t.id, EVERY_DAY)),
      !t.done && act(today ? 'M4.500 12h14.500M13.200 6.200l5.800 5.800-5.800 5.800' : 'M19.500 12H5M10.800 6.200 5 12l5.800 5.800', today ? 'Move to tomorrow' : 'Move to today', () => {
        if (listOn(store.state, other).length >= s.settings.dailyCap) return toast(today ? 'Tomorrow\u2019s hill is full.' : 'Today\u2019s hill is full.');
        store.move(t.id, other); closeTask();
      }),
      !alone && act(BIN, 'Delete', () => { store.remove(t.id); closeTask(); }, true),
    ]),
  ];
}
const CROSS_LINE = 'M6.500 6.500l11 11M17.500 6.500l-11 11';
/** As tall as its text. */
function fit(area) { area.style.height = 'auto'; area.style.height = area.scrollHeight + 'px'; }
function grow(e) { fit(e.target); }
let sureTimer;
function taskPage(s) {
  const t = s.tasks.find(t => t.id === opened);
  if (!t) return [];
  const today = t.date === store.today(), remove = () => {
    clearTimeout(sureTimer);
    if (sure === t.id) { sure = null; store.remove(t.id); closeTask(); return; }
    sure = t.id; render(); sureTimer = setTimeout(() => { sure = null; render(); }, 4000);
  };
  return [
    h('div', { class: 'top', k: 'top' }, h('button', { type: 'button', class: 'round back', k: 'back', 'aria-label': 'Back', onclick: closeTask }, icon(BACK)),
      !(repeatOf(s, t)?.days) && h('button', { type: 'button', class: sure === t.id ? 'bin sure' : 'bin', k: 'bin', 'aria-label': sure === t.id ? null : 'Delete', onclick: remove }, sure === t.id ? 'Delete?' : line('M4.800 6.800h14.400M9.300 6.600V5a1.200 1.200 0 0 1 1.200-1.200h3a1.200 1.200 0 0 1 1.200 1.200v1.600M6.600 7l.7 11.600a1.600 1.600 0 0 0 1.600 1.500h6.200a1.600 1.600 0 0 0 1.600-1.500L17.400 7M10.300 10.800v5.400M13.700 10.800v5.400')),
      today && h('button', { type: 'button', class: 'round', k: 'done', 'aria-label': t.done ? 'Mark as not done' : 'Mark as done', onclick: () => { store.toggle(t.id); closeTask(); } }, icon(TICK))),
    h('div', { class: 'sheetpage', k: 'page' + t.id }, details(s, t, true)),
    today && !t.done && h('button', { type: 'button', class: 'go start', k: 'start', onclick: () => { picked = t.id; location.replace('#focus'); } }, 'Start focus'),
  ];
}

/** The cursor stays in the field, ready for the next one. */
const addStep = id => e => {
  const text = e.target.value;
  e.target.value = '';
  if (text.trim()) store.steps(id, l => [...l, { text, done: false }]);
};

// ---------------------------------------------------------------- dragging

let held = null, dropped = 0;
/** With a mouse a task moves straight away; with a finger only after a moment, as otherwise the page scrolls. */
function grab(e, id) {
  if (e.button || held || e.target.closest('.icon')) return;
  const start = { x: e.clientX, y: e.clientY }, mouse = e.pointerType === 'mouse', pointer = e.pointerId, li = e.currentTarget.closest('li');
  let timer = mouse ? 0 : setTimeout(lift, 380);
  const move = ev => {
    if (ev.pointerId !== pointer) return;
    const far = Math.hypot(ev.clientX - start.x, ev.clientY - start.y);
    if (!held) { if (mouse && far > 5) lift(); else if (!mouse && far > 9) return stop(); else return; }
    held.y = ev.clientY; follow();
  };
  const stop = () => { clearTimeout(timer); for (const [n, f] of [['pointermove', move], ['pointerup', drop], ['pointercancel', cancel]]) removeEventListener(n, f); };
  const cancel = ev => { if (ev.pointerId === pointer) { stop(); finish(false); } }, drop = ev => { if (ev.pointerId === pointer) { stop(); finish(true); } };
  function lift() {
    const rows = [...$('tasks').children].filter(r => !r.classList.contains('done'));
    if (rows.length < 2 || !li.isConnected) return stop();
    opened = null; render();
    held = { id, li, y: start.y, from: start.y, scroll: scrollY, rows: rows.map(r => ({ li: r, id: +r.dataset.k, top: r.offsetTop, height: r.offsetHeight })), order: null };
    li.classList.add('held'); $('tasks').classList.add('sorting');
    if (!mouse) navigator.vibrate?.(12);
    follow(); edge();
  }
  addEventListener('pointermove', move); addEventListener('pointerup', drop); addEventListener('pointercancel', cancel);
}
function follow() {
  const { rows, li } = held, me = rows.find(r => r.li === li), shift = held.y - held.from + scrollY - held.scroll, top = me.top + shift;
  li.style.transform = `translateY(${shift}px)`;
  // It takes another's place once it covers half of it.
  const others = rows.filter(r => r !== me), at = others.filter(r => r.top < me.top ? top >= r.top + r.height / 2 : top + me.height > r.top + r.height / 2).length;
  others.forEach((r, i) => { const down = r.top < me.top && i >= at, up = r.top > me.top && i < at; r.li.style.transform = down ? `translateY(${me.height}px)` : up ? `translateY(${-me.height}px)` : ''; });
  held.order = others.map(r => r.id); held.order.splice(at, 0, me.id);
}
/** Near the top or bottom the page scrolls on by itself. */
function edge() {
  if (!held) return;
  const by = held.y < 90 ? (held.y - 90) / 6 : held.y > innerHeight - 130 ? (held.y - innerHeight + 130) / 6 : 0, was = scrollY;
  if (by) { scrollBy(0, by); if (scrollY !== was) follow(); }
  requestAnimationFrame(edge);
}
function finish(keepOrder) {
  if (!held) return;
  const { rows, order } = held;
  held = null; dropped = performance.now();
  $('tasks')?.classList.remove('sorting');
  rows.forEach(r => { r.li.style.transform = ''; r.li.classList.remove('held'); });
  if (keepOrder) store.arrange(order);
  render();
}
// Letting go is not a click, and a finger that holds a task must not scroll the page or open a menu.
addEventListener('click', e => { if (performance.now() - dropped < 300 && e.target.closest('#tasks')) { e.preventDefault(); e.stopPropagation(); } }, true);
addEventListener('touchmove', e => { if (held) e.preventDefault(); }, { passive: false });
addEventListener('contextmenu', e => { if (e.target.closest('.row') && touch.matches) e.preventDefault(); });
addEventListener('keydown', e => { if (e.key === 'Escape') { if (held) finish(false); else if (opened) closeTask(); } });

// ---------------------------------------------------------------- Focus

let speaker = null, playing = null, answer = null;
const bells = {};
/** Browsers only let a page play sounds from a click on, so starting a session, choosing the sound or any click during a session gets it ready. */
function readyBell(tone = store.state.settings.focusTone) {
  try { speaker ??= new AudioContext(); speaker.resume().catch(() => {}); } catch { return; /* no sound here */ }
  bells[tone] ??= fetch(`/assets/${tone.toLowerCase()}.mp3`).then(r => r.arrayBuffer()).then(b => speaker.decodeAudioData(b)).catch(() => bells[tone] = null);
}
/** Each sound can follow on itself every ten thirds of a second, for the longer choices. */
async function ring(tone = store.state.settings.focusTone, seconds = store.state.settings.focusSeconds) {
  readyBell(tone); // the page may be new since the session began, or the browser may have put its sound to sleep
  const mine = playing = {}, sound = await bells[tone];
  if (sound && speaker.state !== 'running') await Promise.race([speaker.resume().catch(() => {}), new Promise(r => setTimeout(r, 1000))]);
  // Started without being allowed to, it would be heard at the next click instead.
  if (!sound || playing !== mine || speaker.state !== 'running') return;
  playing = speaker.createBufferSource(); playing.buffer = sound; playing.loop = seconds > 3; playing.loopEnd = 10 / 3;
  playing.connect(speaker.destination); playing.start(); playing.stop(speaker.currentTime + Math.max(seconds, 10 / 3));
}
/** Any click or key press silences it. */
function hush() { try { playing?.stop?.(); } catch { /* not started */ } playing = null; }
addEventListener('pointerdown', hush, true); addEventListener('keydown', hush, true);
for (const what of ['click', 'keydown']) addEventListener(what, () => { if (store.state.focus && store.state.settings.focusSound) readyBell(); }, true);

/** A phone that locks itself puts the page to sleep, and with it the timer. So its screen stays on while the timer is in view. */
let awake = null;
async function stayAwake() {
  const want = page === 'focus' && !document.hidden && !!store.state.focus && !store.state.focus.pausedAt;
  if (want === !!awake || !navigator.wakeLock) return;
  if (!want) { const old = awake; awake = null; old.release?.().catch?.(() => {}); return; }
  const mine = awake = {};
  try {
    const lock = await navigator.wakeLock.request('screen');
    if (awake !== mine) return void lock.release();
    awake = lock; lock.addEventListener('release', () => { if (awake === lock) awake = null; });
  } catch { if (awake === mine) awake = null; /* not here, or the battery is low */ }
}

/** After a session: asks if the task is finished, then offers a break. */
function over(s) {
  const task = asking(s);
  if (s.focus || !s.ended && !answer) return false;
  const say = done => () => { answer = done ? `\u201C${task.title}\u201D is done. The boulder moved up.` : `\u201C${task.title}\u201D stays on your list. The boulder waits for you.`; store.closeFocus(done); };
  return h('section', { class: 'card', k: 'over' }, h('p', null, task ? `Did you finish \u201C${task.title}\u201D?` : s.ended ? 'Break\u2019s over. Ready for the next push?' : answer),
    h('div', { class: 'pills' }, task ? [pill('Done', say(true), true), pill('Not yet', say(false))] : s.ended ? pill('OK', () => store.closeFocus(false))
      : [pill(`${s.settings.breakMinutes}-minute break`, () => { answer = null; readyBell(); store.rest(); }, true), pill('No break', () => { answer = null; render(); })]));
}

const clockText = ms => { const n = Math.max(0, Math.ceil(ms / 1000)), h = Math.floor(n / 3600), two = v => String(v).padStart(2, '0'); return `${h ? `${h}:${two(Math.floor(n / 60) % 60)}` : Math.floor(n / 60)}:${two(n % 60)}`; };
function focus(s) {
  const f = s.focus, open = listOn(s, store.today()).filter(t => !t.done), minutes = s.settings.focusMinutes;
  const rest = f?.taskId === BREAK, tone = s.settings.focusSound && s.settings.focusTone, task = f ? s.tasks.find(t => t.id === f.taskId) : open.find(t => t.id === picked) ?? open[0];
  const clock = (ms, paused) => { const text = clockText(ms); return h('b', { role: 'timer', class: ['clock', text.length > 5 && 'long', paused && 'paused'].filter(Boolean).join(' ') }, text); };
  if (f) return [
    head(rest ? 'Break' : 'Focus', rest ? 'The boulder can wait' : task?.title ?? ''),
    h('section', { class: 'hero run', k: 'run' }, clock(left(f, Date.now()), f.pausedAt), f.pausedAt && h('p', { class: 'note' }, 'Paused'), h('div', { class: 'meter' }, h('i', { style: `width:${(Math.min(1, worked(f, Date.now()) / span(f)) * 100).toFixed(1)}%` }))),
    h('div', { class: 'pair', k: 'pair' }, h('button', { type: 'button', class: 'go', onclick: () => { readyBell(); f.pausedAt ? store.resume() : store.pause(); } }, f.pausedAt ? 'Resume' : 'Pause'), h('button', { type: 'button', class: 'go quiet', onclick: store.extend }, `+${MORE} min`)),
    h('button', { type: 'button', class: 'go quiet', k: 'go', onclick: store.stopFocus }, rest ? 'End break' : 'End session'),
  ];
  const others = open.filter(t => t !== task), any = listOn(s, store.today()).length;
  return [
    head('Focus', !any ? 'Add a task first' : task ? 'Ready when you are' : 'All done today'),
    over(s),
    task ? h('section', { class: 'hero idle', k: 'idle' }, h('div', { class: 'who' }, h('div', null, h('p', { class: 'note' }, 'Work on'), h('h2', null, task.title)), clock(minutes * 6e4)),
      number('focusMinutes', [15, 25, 45, 60], minutes, 'minutes', 1, 180),
      h('button', { type: 'button', class: 'go', k: 'go', onclick: () => { answer = null; readyBell(); store.focus(task.id, minutes); } }, 'Start'))
      : h('p', { class: 'empty', k: 'none' }, any ? 'Every task is done today. Enjoy the view.' : 'Then come back to focus on it.'),
    others.length > 0 && h('h3', { class: 'title', k: 'otherwise' }, 'Or pick another'),
    others.length > 0 && h('div', { class: 'rows', k: 'pick' }, others.map(t => h('button', { type: 'button', class: 'line-row', k: t.id, onclick: () => { picked = t.id; render(); scrollTo(0, 0); } }, h('span', null, t.title), h('span', null, WEIGHTS[t.weight - 1])))),
    h('h3', { class: 'title', k: 'more' }, 'Options'),
    h('div', { class: 'rows', k: 'options' },
      fold('sound', 'Sound', tone ? `${TONES[tone]}, ${s.settings.focusSeconds} seconds` : 'Silent',
        choice('Sound', [...Object.entries(TONES), [false, 'Silent']], tone, v => { store.set(v ? { focusSound: true, focusTone: v } : { focusSound: false }); if (v) { readyBell(v); ring(v, 3); } }),
        tone && choice('How long it plays', [3, 10, 30].map(n => [n, `${n} seconds`]), s.settings.focusSeconds, focusSeconds => { store.set({ focusSeconds }); readyBell(); ring(); }),
        tone && h('p', { class: 'note' }, 'You hear it while this page is open and your screen is on. A click or a key press stops it early.')),
      fold('rest', 'Break', `${s.settings.breakMinutes} min`, number('breakMinutes', [5, 10, 15, 20], s.settings.breakMinutes, 'minutes', 1, 60), h('p', { class: 'note' }, 'Offered when a focus session is over.'))),
  ];
}

/** A few numbers to choose from, or any other. */
function number(key, options, now, unit, low, high, advice) {
  const other = custom[key] || !options.includes(now), done = e => {
    const n = Math.round(+e.target.value);
    if (n >= low && n <= high) store.set({ [key]: n }); else { e.target.value = now; toast(`Choose a number from ${low} to ${high}.`); }
  };
  return h('div', null,
    choice(unit, [...options.map(n => [n, String(n)]), ['other', 'Other']], other ? 'other' : now, n => {
      custom[key] = n === 'other';
      if (n !== 'other') store.set({ [key]: n });
      render(); if (n === 'other') $(key)?.select();
    }),
    other && h('label', { class: 'custom', k: 'custom' }, h('input', { id: key, k: key, type: 'number', inputmode: 'numeric', min: low, max: high, value: now, onchange: done, onkeydown: e => { if (e.key === 'Enter') e.target.blur(); } }), unit),
    advice && h('p', { class: 'note', k: 'advice' }, advice));
}

// ---------------------------------------------------------------- Climbs

function saw(start) { seenWeek = start; try { storage.setItem('uphill.week', start); } catch { /* blocked */ } }
const daysFinished = w => count(w.finished.length, 'day') + ' finished';
const weekFacts = w => !w.tasksDone && !w.finished.length && !w.focus ? 'Nothing finished yet' : [daysFinished(w), count(w.tasksDone, 'task') + ' done', w.focus && `${duration(w.focus)} of focus`].filter(Boolean).join(' · ');
/** One week in a line, which opens into a picture to keep or share. */
function weekLook(s, today, first) {
  const w = week(s, monday, today), earliest = weekStart([first, plus(today, 6 - KEEP_DAYS)].sort()[1]), by = n => () => { monday = plus(monday, n); render(); };
  const name = today <= plus(monday, 6) ? 'This week' : today <= plus(monday, 13) ? 'Last week' : weekText(monday), open = poster && w.tasksDone > 0;
  return h('section', { class: 'hero', k: 'week' }, h('div', { class: 'month' }, h('div', null, h('h2', null, name)),
    h('button', { type: 'button', class: 'icon', 'aria-label': 'Earlier week', disabled: monday <= earliest, onclick: by(-7) }, icon(BACK)),
    h('button', { type: 'button', class: 'icon', 'aria-label': 'Later week', disabled: monday >= weekStart(today), onclick: by(7) }, icon(NEXT))),
    h('p', { class: 'note', k: 'facts' }, weekFacts(w)),
    h('ul', { class: 'seven', k: 'seven', 'aria-hidden': 'true' }, [...'MTWTFSS'].map((letter, i) => w.finished.includes(plus(monday, i)) ? h('li', { class: 'full' }, icon(TICK)) : h('li', null, letter))),
    open && h('canvas', { id: 'poster', k: 'poster', width: 1080, height: 1350, role: 'img', 'aria-label': `${weekText(monday)}: ${weekFacts(w)}` }),
    w.tasksDone > 0 && h('div', { class: 'pills', k: 'do' }, open ? [canShare() && pill('Share', sharePoster, true), pill('Save picture', savePoster, !canShare()), pill('Close', () => { poster = false; render(); })] : pill('Look back', () => { poster = true; render(); }, true)));
}
const LAMPS = { MOUNTAIN: ['#140c07', '#f7eee1', '#f2a33a'], SNOW: ['#17243a', '#eef4fc', '#a9c8f0'], DESERT: ['#35120c', '#ffebd6', '#ffa35c'], FOREST: ['#10231a', '#edf5e6', '#b4d46a'], OCEAN: ['#0a2836', '#e9f6f5', '#7fd0cf'], CITY: ['#231b33', '#f5edf3', '#ffb48c'], AUTUMN: ['#32150b', '#fff0da', '#ffb93f'] };
const NIGHT = ['#141b33', '#e8eefb', '#9db5e8'], DAWN = ['#3b2238', '#ffede4', '#ffa98f'], DAY = ['#fff4dc', '#2a1608', '#a8570f'], DUSK = ['#3a1209', '#ffe9d2', '#ff9a52'];
const hourColors = hour => hour < 5.5 || hour >= 19.5 ? NIGHT : hour < 7.75 ? DAWN : hour < 17.25 ? DAY : DUSK;
/** The week as a poster, 360 units wide and saved at three times that; the apps draw the same one (WeekLook.kt). */
function drawPoster(canvas, s) {
  const w = week(s, monday, store.today()), f = sceneOf(s), [bg, text, accent] = f.hour == null ? LAMPS[f.scene] : hourColors(f.hour), c = canvas.getContext('2d');
  c.setTransform(3, 0, 0, 3, 0, 0); c.fillStyle = bg; c.fillRect(0, 0, 360, 450);
  c.save(); c.beginPath(); c.rect(0, 0, 360, 250); c.clip(); paintScene(c, 360, 250, { progress: w.share, hour: f.hour, cairns: w.finished.length, scene: f.scene, pushing: w.share < 1 }); c.restore();
  const say = (words, x, y, size, weight, color, align = 'left', alpha = 1) => { c.globalAlpha = alpha; c.fillStyle = color; c.textAlign = align; c.font = `${weight} ${size}px system-ui, -apple-system, "Segoe UI", Roboto, sans-serif`; c.fillText(words, x, y); c.globalAlpha = 1; };
  say(daysFinished(w), 22, 288, 23, 700, text); say(weekText(monday), 338, 288, 13, 400, text, 'right', .72);
  for (let i = 0; i < 7; i++) {
    const x = 38 + i * 284 / 6, y = 322;
    c.beginPath(); c.arc(x, y, w.finished.includes(plus(monday, i)) ? 16 : 15.25, 0, Math.PI * 2);
    if (w.finished.includes(plus(monday, i))) { c.fillStyle = accent; c.fill(); c.strokeStyle = bg; c.lineWidth = 2.2; c.lineCap = c.lineJoin = 'round'; c.beginPath(); c.moveTo(x - 6, y + .5); c.lineTo(x - 2, y + 4.5); c.lineTo(x + 6.5, y - 4.5); c.stroke(); }
    else { c.globalAlpha = .35; c.strokeStyle = text; c.lineWidth = 1.5; c.stroke(); c.globalAlpha = 1; say('MTWTFSS'[i], x, y + 4.6, 13, 500, text, 'center', .72); }
  }
  const clock = m => m < 60 ? `${m}m` : `${Math.floor(m / 60)}h${m % 60 ? ` ${m % 60}m` : ''}`;
  const figures = [[String(w.tasksDone), w.tasksDone === 1 ? 'task done' : 'tasks done'], w.focus && [clock(w.focus), 'of focus'], w.best && [new Date(Date.parse(w.best)).toLocaleDateString('en', { weekday: 'short', timeZone: 'UTC' }), 'best day']].filter(Boolean);
  figures.forEach(([number, label], i) => { const x = 22 + i * (316 + 12) / figures.length; say(number, x, 372, 20, 700, accent); say(label, x, 390, 12, 400, text, 'left', .72); });
  say('Uphill', 22, 432, 12, 700, text); say('getuphill.vercel.app', 338, 432, 12, 400, text, 'right', .72);
}
const posterFile = () => new Promise(r => $('poster').toBlob(b => r(b && new File([b], `Uphill week ${monday}.png`, { type: 'image/png' })), 'image/png'));
const canShare = () => { try { return touch.matches && !!navigator.canShare?.({ files: [new File([''], 'a.png', { type: 'image/png' })] }); } catch { return false; } };
async function sharePoster() { const file = await posterFile(); try { if (file) await navigator.share({ files: [file] }); } catch (e) { if (e.name !== 'AbortError') toast('It couldn\u2019t be shared. Try saving it.'); } }
async function savePoster() { const file = await posterFile(); if (file) download(file, file.name); else toast('It couldn\u2019t be saved. Try again.'); }

function climbs(s) {
  const today = store.today(), minutes = focusByDay(s), inMonth = s.summits.filter(d => d.startsWith(month)).length, focused = Object.entries(minutes).reduce((n, [d, m]) => n + (d.startsWith(month) ? m : 0), 0);
  const oldest = [today, ...s.summits, ...Object.keys(minutes), ...s.tasks.map(t => t.date)].sort()[0], first = oldest.slice(0, 7), [y, m] = month.split('-').map(Number);
  const length = new Date(Date.UTC(y, m, 0)).getUTCDate(), turn = by => () => { month = new Date(Date.UTC(y, m - 1 + by, 1)).toISOString().slice(0, 7); render(); };
  const tasks = listOn(s, day), going = streak(s, today), best = bestStreak(s);
  return [
    head('Climbs', going ? `${going}-day streak` : s.summits.length ? `${s.summits.length} finished` : 'None finished yet'),
    weekLook(s, today, oldest),
    h('div', { class: 'month', k: 'month' }, h('div', null, h('h2', null, new Date(Date.UTC(y, m - 1, 1)).toLocaleDateString('en', { month: 'long', year: 'numeric', timeZone: 'UTC' })), h('p', { class: 'note' }, (inMonth ? count(inMonth, 'day') : 'No days') + ' finished' + (focused ? ` · ${duration(focused)} of focus` : ''))),
      h('button', { type: 'button', class: 'icon', 'aria-label': 'Earlier month', disabled: month <= first, onclick: turn(-1) }, icon(BACK)),
      h('button', { type: 'button', class: 'icon', 'aria-label': 'Later month', disabled: month >= today.slice(0, 7), onclick: turn(1) }, icon(NEXT))),
    h('div', { class: 'cal', k: 'cal' }, h('div', null, [...'MTWTFSS'].map(d => h('span', { 'aria-hidden': 'true' }, d)), Array.from({ length }, (_, i) => {
      const key = `${month}-${String(i + 1).padStart(2, '0')}`, full = s.summits.includes(key), some = !full && listOn(s, key).some(t => t.done);
      return h('button', { type: 'button', k: key, style: i ? null : `grid-column:${weekday(key) + 1}`, class: [full && 'full', some && 'some', key === today && 'today'].filter(Boolean).join(' '), 'aria-pressed': String(key === day), disabled: key > today,
        'aria-label': `${longDay(key)}, ${full ? 'finished' : some ? 'partly done' : 'not finished'}`, onclick: () => { day = key; render(); } }, String(i + 1));
    }))),
    h('section', { class: 'card', k: 'day' }, h('h2', null, day === today ? 'Today' : longDay(day)),
      h('p', { class: 'note' }, [s.summits.includes(day) ? 'Reached the top' : tasks.length ? `${tasks.filter(t => t.done).length} of ${tasks.length} done` : 'No finished climb', minutes[day] && `${duration(minutes[day])} of focus`].filter(Boolean).join(' · ')),
      tasks.length > 0 && h('ul', { class: 'log' }, tasks.map(t => h('li', { class: t.done ? 'yes' : null }, t.title)))),
    h('h3', { class: 'title', k: 'all' }, 'All time'),
    h('div', { class: 'rows', k: 'sums' }, [['Best streak', count(best, 'day')], ['Days finished', s.summits.length]].map(([text, n]) => h('div', { class: 'line-row' }, h('span', null, text), h('span', null, String(n))))),
  ];
}

// ---------------------------------------------------------------- Settings

function settings(s) {
  const g = s.settings, part = (k, title, note, ...kids) => [h('h3', { class: 'title', k: k + '-title' }, title), h('div', { class: 'rows', k }, h('div', { class: 'pad' }, kids, note && h('p', { class: 'note', k: 'note' }, note)))];
  const themes = [['SYSTEM', 'System'], ['LIGHT', 'Light'], ['DARK', 'Dark']], lights = [['LAMP', 'Same all day'], ['CLOCK', 'Follow the clock']], name = (all, v) => all.find(o => o[0] === v)[1];
  return [
    head('Settings', 'In your browser', null, true),
    h('h3', { class: 'title', k: 'scene-title' }, 'Scene'),
    h('div', { class: 'rows', k: 'scene' }, h('div', { class: 'wide scenes', k: 'scenes', role: 'radiogroup', 'aria-label': 'Scene' }, [['MOUNTAIN', 'Mountain'], ['SNOW', 'Snow'], ['DESERT', 'Desert'], ['FOREST', 'Forest'], ['OCEAN', 'Ocean'], ['CITY', 'City'], ['AUTUMN', 'Autumn']].map(([v, text]) =>
      h('button', { type: 'button', role: 'radio', 'aria-checked': String(v === g.scene), onclick: () => store.set({ scene: v }) }, h('div', null, h('canvas', { 'data-scene': v, 'aria-hidden': 'true' })), text))),
      fold('light', 'Scene light', name(lights, g.light), choice('Scene light', lights, g.light, light => store.set({ light })), h('p', { class: 'note' }, 'Same all day keeps each scene in one steady light. Follow the clock shifts from dawn to moonlight.'))),
    h('h3', { class: 'title', k: 'day-title' }, 'Your day'),
    h('div', { class: 'rows', k: 'day' },
      fold('theme', 'Appearance', name(themes, g.theme), choice('Appearance', themes, g.theme, theme => store.set({ theme }))),
      fold('cap', 'Tasks per day', String(g.dailyCap), number('dailyCap', [3, 5, 7, 10], g.dailyCap, 'tasks', 1, 99,
        g.dailyCap > 10 ? 'That\u2019s a lot for one day. A long list can leave you feeling overloaded, so 10 or fewer usually works better.' : 'A short list keeps the hill meaningful.'))),
    syncing(part), eventSettings(part),
    part('copy', 'Your tasks', sync.state.on ? 'Your tasks are kept in this browser, with a copy in your Google Drive.' : 'Your tasks are kept in this browser only, and clearing its data deletes them, so save a copy now and then.',
      h('div', { class: 'pills' }, pill('Save a copy', saveCopy), !sync.state.on && pill('Restore a copy', () => $('file').click()), h('input', { id: 'file', k: 'file', type: 'file', accept: '.json,application/json', hidden: true, onchange: restore }))),
    !installed && (ios || prompt) && part('install', 'Install', ios ? 'Press Share in Safari, then Add to Home Screen. Uphill then opens like an app, also without internet. It starts its own list there: save a copy first and restore it there to bring your tasks along.' : null,
      prompt && h('div', { class: 'pills' }, pill('Install Uphill', async () => { const p = prompt; prompt = null; await p.prompt(); render(); }, true))),
    part('apps', 'Uphill apps', ios ? 'There is no iPhone app. The apps for Android, Windows and Mac add reminders, a live wallpaper and widgets.' : 'The apps for Android, Windows and Mac add reminders, a live wallpaper and widgets.',
      h('div', { class: 'pills' }, h('a', { class: 'pill', href: '/#download' }, 'See the apps'), h('a', { class: 'pill', href: '/privacy/' }, 'Privacy'))),
  ];
}
/** Left out where signing in hasn't been set up. */
function syncing(part) {
  const y = sync.state;
  if (!y.on) return (y.ready || y.signingIn) && part('sync', 'Sync', 'Keeps your tasks the same as in your other Uphill apps, through your own Google Drive. Uphill gets a hidden folder there, and can\u2019t see your other files. It still works without internet and catches up later.',
    h('div', { class: 'pills' }, y.signingIn ? h('span', { class: 'note' }, 'Connecting to Google') : pill('Continue with Google', signIn, true)));
  const minutes = Math.floor((Date.now() - y.syncedAt) / 6e4), news = y.problem === 'SIGN_IN' ? 'Google wants you to sign in again.'
    : y.problem === 'OFFLINE' ? 'Can\u2019t reach Google Drive. Your changes are safe and will sync later.' : y.problem === 'REFUSED' ? 'Google Drive refused. Try turning sync off and on again.'
    : !y.syncedAt ? 'Syncing' : minutes < 1 ? 'Synced just now' : minutes < 60 ? `Synced ${minutes} min ago` : 'Synced a while ago';
  return part('sync', 'Sync', null, h('div', { class: 'account' }, h('div', null, h('b', null, y.account || 'On'), h('p', { class: 'note', role: 'status' }, news)),
    y.problem === 'SIGN_IN' && pill('Sign in', signIn, true), pill('Turn off', sync.turnOff)));
}
const readsOnly = 'Shows today\u2019s and tomorrow\u2019s events above your tasks. Uphill only reads titles and times from your main calendar. It can\u2019t change anything there, and the events stay in this browser.';
function eventSettings(part) {
  const c = calendar.state, connect = () => { if (navigator.onLine === false) toast('Signing in needs the internet.'); else calendar.signIn(); };
  if (!c.on) return (sync.state.ready || sync.state.on || c.signingIn) && part('calendar', 'Google Calendar', readsOnly,
    h('div', { class: 'pills' }, c.signingIn ? h('span', { class: 'note' }, 'Connecting to Google') : pill('Connect Google Calendar', connect)));
  const minutes = Math.floor((Date.now() - c.at) / 6e4), news = c.problem === 'SIGN_IN' ? 'Google wants you to sign in again.'
    : c.problem === 'OFFLINE' ? 'Can\u2019t reach Google Calendar. You see your events as they were last time.' : c.problem === 'REFUSED' ? 'Google Calendar refused. Try turning it off and on again.'
    : !c.at ? 'Getting your events' : minutes < 1 ? 'Updated just now' : minutes < 60 ? `Updated ${minutes} min ago` : 'Updated a while ago';
  return part('calendar', 'Google Calendar', 'Turn it on once on each device where you want to see your events.', h('div', { class: 'account' }, h('div', null, h('b', null, c.account || 'On'), h('p', { class: 'note', role: 'status' }, news)),
    c.problem === 'SIGN_IN' && pill('Sign in', connect, true), pill('Turn off', calendar.turnOff)));
}
function signIn() { if (navigator.onLine === false) toast('Signing in needs the internet.'); else sync.signIn(); }
function saveCopy() { download(new Blob([store.save()], { type: 'application/json' }), `uphill-${store.today()}.json`); }
function download(blob, name) {
  const link = h('a', { href: URL.createObjectURL(blob), download: name });
  document.body.append(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(link.href), 60000);
}
async function restore(e) {
  const file = e.target.files[0]; e.target.value = '';
  if (!file) return;
  const n = store.state.tasks.length;
  if (n && !confirm(`This replaces the ${count(n, 'task')} here with the ones in the copy. Go on?`)) return;
  toast(store.restore(await file.text()) ? 'Your tasks are back.' : 'That file isn\u2019t a copy from Uphill, so nothing changed.');
}

// ---------------------------------------------------------------- drawing

const start = sceneOf(store.state), scene = climb($('climb'), start), calm = matchMedia('(prefers-reduced-motion: reduce)');
const title = document.title;
function show(s) {
  const f = sceneOf(s), today = store.today(), going = streak(s, today), full = f.total && f.done === f.total;
  scene.set(f);
  patch($('score'), [h('div', null, f.total && !full ? [h('b', null, `${Math.round(f.progress * 100)}%`), h('span', null, 'of the way up')] : h('b', { class: 'words' }, full ? 'Summit reached' : 'Resting in the valley'), going > 0 && h('small', null, `${going}-day streak`)),
    f.total > 0 && h('ul', { 'aria-hidden': 'true' }, listOn(s, today).sort((a, b) => b.done - a.done).map(t => h('li', { style: `flex:${t.weight}` }, h('i', { style: `width:${share(t) * 100}%` }))))].filter(Boolean));
  document.title = s.focus ? `${clockText(left(s.focus, Date.now()))} Uphill` : s.ended ? 'Time\u2019s up! Uphill' : title;
}
function render() {
  if (held) return;
  const s = store.state, list = $('tasks'), was = new Map([...list?.children ?? []].map(r => [r.dataset.k, r.getBoundingClientRect().top + scrollY]));
  // Deleted or moved from another device while it was open.
  if (page === 'task' && !s.tasks.some(t => t.id === opened)) { page = 'home'; opened = null; history.back(); }
  document.body.dataset.view = page;
  document.body.toggleAttribute('data-scene', page === 'home' || page === 'focus' && !!s.focus);
  document.body.toggleAttribute('data-adding', adding);
  $('sheet').hidden = !adding; $('pane').inert = $('view').inert = adding;
  patch($('sheet'), adding ? addSheet(s) : []);
  if (s.settings.theme === 'SYSTEM') delete root.dataset.theme; else root.dataset.theme = s.settings.theme.toLowerCase();
  document.querySelector('meta[name=theme-color]').content = getComputedStyle(root).getPropertyValue('--bg').trim();
  document.querySelectorAll('.tabs a').forEach(a => a.hash === '#' + page ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current'));
  patch($('main'), pages[page](s).flat().filter(Boolean));
  document.querySelectorAll('main textarea').forEach(fit);
  if (page === 'settings') $('options').setAttribute('aria-current', 'page'); else $('options').removeAttribute('aria-current');
  show(s);
  // A ticked task slides down to the finished ones instead of jumping there.
  if (!calm.matches && performance.now() - dropped > 50) for (const r of $('tasks')?.children ?? []) {
    const by = was.has(r.dataset.k) ? was.get(r.dataset.k) - r.getBoundingClientRect().top - scrollY : 0;
    if (Math.abs(by) > 1) r.animate([{ transform: `translateY(${by}px)` }, { transform: 'none' }], { duration: 260, easing: 'cubic-bezier(.2,.7,.2,1)' });
  }
  const f = sceneOf(s);
  if ($('poster')) drawPoster($('poster'), s);
  document.querySelectorAll('canvas[data-scene]').forEach(c => still(c, { ...f, scene: c.dataset.scene }));
}

/** Asks the browser not to throw the tasks away when it runs out of room. */
let asked = false;
function keep() { if (!asked) { asked = true; navigator.storage?.persist?.().catch(() => {}); } }

store.onChange(render);
let told = '';
sync.onChange(y => { const now = JSON.stringify({ ...y, syncedAt: Math.floor((Date.now() - y.syncedAt) / 6e4) }); if (now !== told) { told = now; if (page === 'settings') render(); } });
calendar.onChange(() => { if (page === 'home' || page === 'settings') render(); });
addEventListener('hashchange', go);
addEventListener('resize', () => show(store.state)); wide.addEventListener('change', render);
addEventListener('storage', () => store.refresh());
addEventListener('beforeinstallprompt', e => { e.preventDefault(); prompt = e; if (page === 'settings') render(); });
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);
document.addEventListener('visibilitychange', () => { if (!document.hidden) { store.refresh(); tick(); } });
let last = store.today(), beats = 0;
function tick() {
  store.settle();
  if (last !== store.today()) { last = store.today(); list = TODAY; opened = null; render(); }
  else if (store.state.focus && page === 'focus') render();
  else if (store.state.focus || ++beats % 20 === 0) { show(store.state); if (page === 'home' && calendar.state.events.length) render(); }
}
setInterval(tick, 1000);
// Browsers slow that down on a page nobody looks at, but not a single timer, so a session still ends on time.
let ending = 0, alarm = 0;
function arm() { const at = store.state.focus?.pausedAt ? 0 : store.state.focus?.endsAt ?? 0; if (at !== ending) { clearTimeout(alarm); ending = at; if (at) alarm = setTimeout(tick, at - Date.now() + 20); } }
store.onChange(arm); arm();
// However the page finds out: its own clock, another tab, or waking up after the phone was locked.
let heard = store.state.ended?.startedAt;
store.onChange(s => {
  const e = s.ended;
  if (!e || e.startedAt === heard) return;
  heard = e.startedAt;
  if (page !== 'focus' && page !== 'home') toast(e.taskId === BREAK ? 'Break\u2019s over.' : 'Time\u2019s up.');
  if (s.settings.focusSound && Date.now() - e.endsAt < 6e4) ring();
});
store.onChange(stayAwake); addEventListener('hashchange', stayAwake); document.addEventListener('visibilitychange', stayAwake); stayAwake();
if (/[?&](sync|calendar)=/.test(location.search)) {
  if (/=no\b/.test(location.search)) toast('Uphill isn\u2019t connected to Google. You can try again.');
  history.replaceState(null, '', '/app/' + location.hash);
}
go();
if ('serviceWorker' in navigator && location.hostname !== 'localhost') navigator.serviceWorker.register('/app/sw.js');
