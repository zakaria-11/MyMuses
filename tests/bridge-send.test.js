// Node harness for the discussion auto-send bridge logic.
// Run: node tests/bridge-send.test.js
// Loads bridge.js with a minimal fake DOM and tests:
//  - classifySendLabel (safe chat-send vs dangerous lookalikes)
//  - __musengSendComposer (safe button clicked, dangerous never,
//    Enter fallback, busy composer untouched, no composer)
//  - __musengLastReply / __musengProbe
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const assert = require('assert');

let composer = null;
let buttons = [];
let assistantNodes = [];
let markdownNodes = [];

function fakeEl(opts) {
  const el = {
    tagName: opts.tag || 'BUTTON',
    innerText: opts.text || '',
    textContent: opts.text || '',
    value: opts.value,
    disabled: !!opts.disabled,
    parentElement: opts.parent || null,
    clicked: false,
    events: [],
    attrs: opts.attrs || {},
    getAttribute(name) { return this.attrs[name] || null; },
    setAttribute(name, v) { this.attrs[name] = v; },
    getBoundingClientRect() {
      return opts.rect || { left: 0, top: 0, width: 60, height: 40 };
    },
    focus() { this.focused = true; },
    click() { this.clicked = true; },
    dispatchEvent(ev) { this.events.push(ev.type); return true; },
  };
  return el;
}

const documentStub = {
  hidden: true, // keep the bridge scan loop inert
  readyState: 'complete',
  body: { innerText: 'halaman chat muse yang sudah login dan cukup panjang' },
  querySelector() { return null; },
  querySelectorAll(sel) {
    if (sel.includes('textarea')) return composer ? [composer] : [];
    if (sel.includes('data-message-author-role="assistant"')) return assistantNodes;
    if (sel.includes('.markdown')) return markdownNodes;
    if (sel.includes('button')) return buttons;
    return [];
  },
  addEventListener() {},
  execCommand() { return false; },
};

class FakeEvent {
  constructor(type, opts) { this.type = type; Object.assign(this, opts || {}); }
}

const sandbox = {
  console,
  setTimeout,
  clearTimeout,
  document: documentStub,
  location: { href: 'https://muse.ai/' },
  MutationObserver: class { observe() {} },
  Event: FakeEvent,
  InputEvent: FakeEvent,
  PointerEvent: FakeEvent,
  MouseEvent: FakeEvent,
  KeyboardEvent: FakeEvent,
  HTMLTextAreaElement: function () {},
  HTMLInputElement: function () {},
  getComputedStyle() {
    return { display: 'block', visibility: 'visible', opacity: '1' };
  },
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;
vm.createContext(sandbox);

const bridgeSrc = fs.readFileSync(
  path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'bridge.js'),
  'utf8');
vm.runInContext(bridgeSrc, sandbox);

const T = sandbox.__musengTest;
assert(T && T.classifySendLabel, 'classifySendLabel exposed for tests');

// --- classifySendLabel ---
for (const safe of ['Send', 'Kirim', 'Send message', 'Kirim pesan',
                    'send prompt', 'Kirim chat']) {
  assert.strictEqual(T.classifySendLabel(safe), 'safe', safe);
}
for (const danger of ['Kirim uang', 'Send money', 'Kirim email',
                      'Send email', 'Bayar sekarang', 'Pay now', 'Transfer',
                      'Hapus', 'Delete', 'Kirim file', 'Bagikan lokasi',
                      'Share location', 'Checkout']) {
  assert.strictEqual(T.classifySendLabel(danger), 'danger', danger);
}
for (const unknown of ['Kirim sekarang', 'Send now', 'Lanjut', 'Tinjau',
                       'Allow once', '', 'Kirim pesan ke grup keluarga ini '
                       + 'sekarang juga ya tolong']) {
  assert.strictEqual(T.classifySendLabel(unknown), null, unknown);
}
console.log('classifySendLabel: OK');

// --- __musengSendComposer: safe button clicked ---
const container = fakeEl({ tag: 'DIV' });
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const dangerBtn = fakeEl({ text: 'Kirim uang', parent: container,
                           rect: { left: 310, top: 500, width: 60, height: 40 } });
const safeBtn = fakeEl({ text: '', attrs: { 'aria-label': 'Kirim pesan' },
                         parent: container,
                         rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [dangerBtn, safeBtn];
assert.strictEqual(sandbox.__musengSendComposer('halo tim'), 'SENT');
assert.strictEqual(composer.value, 'halo tim');
assert.strictEqual(safeBtn.clicked, true, 'safe send clicked');
assert.strictEqual(dangerBtn.clicked, false, 'dangerous never clicked');
console.log('send via safe button: OK');

// --- dangerous-only buttons -> Enter fallback, nothing clicked ---
composer = fakeEl({ tag: 'TEXTAREA', value: '', parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const onlyDanger = fakeEl({ text: 'Kirim email', parent: container,
                            rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [onlyDanger];
assert.strictEqual(sandbox.__musengSendComposer('halo lagi'), 'SENT_ENTER');
assert.strictEqual(onlyDanger.clicked, false);
assert(composer.events.includes('keydown'), 'Enter dispatched');
console.log('dangerous-only -> Enter fallback: OK');

// --- busy composer is never overwritten ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'draf saya sendiri',
                    parent: container });
buttons = [safeBtn];
safeBtn.clicked = false;
assert.strictEqual(sandbox.__musengSendComposer('prompt diskusi'),
                   'COMPOSER_BUSY');
assert.strictEqual(composer.value, 'draf saya sendiri');
assert.strictEqual(safeBtn.clicked, false);
console.log('busy composer untouched: OK');

// --- no composer ---
composer = null;
assert.strictEqual(sandbox.__musengSendComposer('x'), 'NOT_FOUND');
console.log('no composer: OK');

// --- __musengClickSend on pre-filled composer ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'sudah terisi', parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const sendBtn2 = fakeEl({ text: 'Send', parent: container,
                          rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [sendBtn2];
assert.strictEqual(sandbox.__musengClickSend(), 'SENT');
assert.strictEqual(sendBtn2.clicked, true);
console.log('clickSend pre-filled: OK');

// --- last reply + probe ---
assistantNodes = [
  fakeEl({ tag: 'DIV', text: 'balasan lama' }),
  fakeEl({ tag: 'DIV', text: 'balasan terbaru dari Muse' }),
];
assert.strictEqual(sandbox.__musengLastReply(), 'balasan terbaru dari Muse');
assistantNodes = [];
markdownNodes = [fakeEl({ tag: 'DIV', text: 'dari markdown terakhir' })];
assert.strictEqual(sandbox.__musengLastReply(), 'dari markdown terakhir');
markdownNodes = [];
assert.strictEqual(sandbox.__musengLastReply(), '');

composer = fakeEl({ tag: 'TEXTAREA', value: '' });
const probe = JSON.parse(sandbox.__musengProbe());
assert.strictEqual(probe.composer, true);
assert.strictEqual(probe.composerEmpty, true);
assert.strictEqual(probe.working, false);
assert.strictEqual(probe.needsAuth, false);
console.log('lastReply + probe: OK');

// --- v3.2.2: composer race guard + clear-if + automation pause ---
composer = fakeEl({ tag: 'TEXTAREA', value: 'prompt diskusi persis',
                    parent: container,
                    rect: { left: 0, top: 500, width: 300, height: 50 } });
const sendBtn3 = fakeEl({ text: 'Send', parent: container,
                          rect: { left: 310, top: 500, width: 60, height: 40 } });
buttons = [sendBtn3];
assert.strictEqual(sandbox.__musengClickSend('prompt diskusi persis'), 'SENT');
assert.strictEqual(sendBtn3.clicked, true);

composer.value = 'prompt diskusi persis + ketikan pengguna';
sendBtn3.clicked = false;
assert.strictEqual(sandbox.__musengClickSend('prompt diskusi persis'),
                   'COMPOSER_CHANGED');
assert.strictEqual(sendBtn3.clicked, false);
console.log('clickSend exact-composer guard: OK');

composer.value = 'prompt diskusi persis';
assert.strictEqual(sandbox.__musengClearComposerIf('prompt diskusi persis'),
                   'CLEARED');
assert.strictEqual(composer.value, '');
composer.value = 'draf pengguna';
assert.strictEqual(sandbox.__musengClearComposerIf('prompt diskusi persis'),
                   'CHANGED');
assert.strictEqual(composer.value, 'draf pengguna');
console.log('clearComposerIf: OK');

assert.strictEqual(sandbox.__musengSetAutomationPaused(true), 'PAUSED');
assert.strictEqual(sandbox.__musengSetAutomationPaused(false), 'ACTIVE');
console.log('automation pause flag: OK');

console.log('ALL BRIDGE TESTS PASSED');
process.exit(0);
