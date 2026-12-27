// Museng Switcher bridge — injected only on muse.ai origins.
// Token is substituted by the native side; pages that do not know it
// cannot use the JS interface.
(function () {
  'use strict';
  var TOKEN = '__MUSENG_TOKEN__';
  // H4: the token lives only in this closure. The global is a boolean
  // marker so page scripts cannot read the token back out.
  if (window.__musengBridgeInstalled) return;
  window.__musengBridgeInstalled = true;

  var lastActionAt = 0;
  var lastStateHash = '';
  var blockedHashes = {};
  var choiceHashes = {};
  var continueStreak = 0;
  var retryStreak = 0;
  var lastRetryAt = 0;
  var scanTimer = null;

  function post(type, data) {
    try {
      if (window.MusengBridge && window.MusengBridge.postMessage) {
        window.MusengBridge.postMessage(TOKEN, JSON.stringify({ type: type, data: data || {} }));
      }
    } catch (e) { /* native side gone */ }
  }

  function getConfig() {
    try {
      if (window.MusengBridge && window.MusengBridge.getConfig) {
        return JSON.parse(window.MusengBridge.getConfig(TOKEN) || '{}');
      }
    } catch (e) { /* fall through */ }
    return { autoApprove: false, mode: 'once', guardSensitive: true,
             autoChoice: 'off', autoContinue: false, autoRetry: false };
  }

  function normalize(s) {
    return String(s || '')
      .toLowerCase()
      .replace(/[\u2018\u2019]/g, "'")
      .replace(/[^a-z0-9$%+.,:/\s-]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function labelOf(el) {
    var parts = [];
    try { parts.push(el.innerText || el.textContent || ''); } catch (e) {}
    try {
      parts.push(el.getAttribute('aria-label') || '');
      parts.push(el.getAttribute('title') || '');
      if (el.tagName === 'INPUT') parts.push(el.value || '');
    } catch (e) {}
    return normalize(parts.join(' '));
  }

  function isVisible(el) {
    try {
      if (!el || el.disabled) return false;
      if (el.getAttribute && el.getAttribute('aria-disabled') === 'true') return false;
      var r = el.getBoundingClientRect();
      if (!r || r.width < 4 || r.height < 4) return false;
      var st = window.getComputedStyle(el);
      if (!st || st.display === 'none' || st.visibility === 'hidden' || Number(st.opacity) === 0) return false;
      return true;
    } catch (e) { return false; }
  }

  function ancestorText(el, levels) {
    var node = el;
    var best = '';
    for (var i = 0; i < levels && node; i++) {
      node = node.parentElement;
      if (!node) break;
      var t = normalize(node.innerText || node.textContent || '');
      if (t.length > best.length && t.length < 2400) best = t;
      var role = node.getAttribute && node.getAttribute('role');
      if (role === 'dialog' || role === 'alertdialog' || node.tagName === 'DIALOG') {
        return normalize(node.innerText || node.textContent || '');
      }
    }
    return best;
  }

  var APPROVAL_CUES = [
    'izin', 'persetujuan', 'perizinan', 'permission', 'approval', 'approve',
    'meminta akses', 'minta akses', 'requesting access', 'wants to access',
    'ingin mengakses', 'mengakses', 'akses ke', 'access to', 'tool', 'alat',
    'mengirim pesan', 'send a message', 'send message', 'kirim pesan',
    'menjalankan', 'run command', 'membuka aplikasi', 'open app',
    'memerlukan persetujuan', 'needs your approval', 'requires approval',
    'permintaan izin', 'permission request', 'muse ingin', 'muse wants',
    'ingin menggunakan', 'wants to use', 'tool call', 'panggilan alat',
    'setujui', 'izinkan', 'allow', 'deny', 'tolak'
  ];

  var SENSITIVE_CUES = [
    'pembayaran', 'bayar', 'payment', 'pay now', 'checkout',
    'purchase', 'membeli', 'beli sekarang', 'buy now', 'total harga',
    'total price', 'kartu kredit', 'credit card', 'transfer',
    'send money', 'kirim uang', 'kirim email', 'send email',
    'hapus', 'delete', 'remove all', 'reset akun', 'format',
    'kata sandi', 'password', 'kode verifikasi', 'verification code',
    'kode otp', 'one-time code', 'bagikan lokasi', 'share location',
    'share your location', 'lokasi presisi', 'precise location',
    'bagikan file', 'share file', 'jalankan perintah', 'run command',
    'eksekusi perintah', 'install aplikasi', 'pasang aplikasi',
    'install app', 'unduh file', 'download file', 'cabut akses',
    'revoke access', 'ubah kata sandi', 'change password',
    'nonaktifkan akun', 'deactivate', 'tutup akun', 'close account'
  ];

  function containsAny(text, cues) {
    for (var i = 0; i < cues.length; i++) {
      if (text.indexOf(cues[i]) >= 0) return cues[i];
    }
    return null;
  }

  // Classify a clickable label. Returns one of:
  // 'always' | 'once' | 'review' | 'confirm' | 'deny' | null
  function classify(label) {
    if (!label || label.length > 80) return null;
    var l = ' ' + label + ' ';
    if (l.indexOf(' always allow ') >= 0 || l.indexOf(' selalu izinkan ') >= 0 ||
        l.indexOf(' allow always ') >= 0 || l.indexOf(' izinkan selalu ') >= 0 ||
        label === 'always' || label === 'selalu') return 'always';
    if (l.indexOf(' allow once ') >= 0 || l.indexOf(' izinkan sekali ') >= 0 ||
        l.indexOf(' approve once ') >= 0 || l.indexOf(' setujui sekali ') >= 0 ||
        l.indexOf(' izinkan satu kali ') >= 0 || l.indexOf(' allow one time ') >= 0) return 'once';
    if (label === 'allow' || label === 'izinkan' || label === 'approve' ||
        label === 'setujui' || label === 'ya izinkan' || label === 'yes allow' ||
        label === 'berikan izin' || label === 'grant') return 'once-generic';
    if (label === 'tinjau' || label === 'review' ||
        l.indexOf(' tinjau permintaan ') >= 0 || l.indexOf(' review request ') >= 0 ||
        l.indexOf(' tinjau izin ') >= 0 || l.indexOf(' review permission ') >= 0) return 'review';
    if (label === 'deny' || label === 'tolak' || label === 'decline' ||
        label === 'jangan izinkan' || label === 'do not allow') return 'deny';
    if (label === 'konfirmasi' || label === 'confirm' || label === 'lanjutkan' ||
        label === 'continue' || label === 'selesai' || label === 'done') return 'confirm';
    return null;
  }

  // H2: approval controls are buttons, never links. Chat content
  // (message bodies, markdown) is never an approval card.
  function inChatContent(el) {
    var node = el;
    for (var i = 0; i < 12 && node; i++) {
      if (node.getAttribute) {
        if (node.getAttribute('data-message-author-role')) return true;
        var cls = String(node.className || '');
        if (cls.indexOf('markdown') >= 0) return true;
      }
      if (node.tagName === 'ARTICLE') return true;
      node = node.parentElement;
    }
    return false;
  }

  function clickables() {
    var sel = 'button, [role="button"], [role="radio"], [role="option"], ' +
              '[role="menuitem"], [role="menuitemradio"], input[type="button"], ' +
              'input[type="submit"]';
    var nodes = document.querySelectorAll(sel);
    var out = [];
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el)) continue;
      if (inChatContent(el)) continue;
      var label = labelOf(el);
      var kind = classify(label);
      if (!kind) continue;
      out.push({ el: el, label: label, kind: kind });
    }
    return out;
  }

  function recentlyClicked(el, windowMs) {
    var t = Number(el.getAttribute('data-museng-clicked') || 0);
    return t > 0 && (Date.now() - t) < windowMs;
  }

  function doClick(item, action) {
    var el = item.el;
    try { el.setAttribute('data-museng-clicked', String(Date.now())); } catch (e) {}
    lastActionAt = Date.now();
    try { el.focus(); } catch (e) {}
    try {
      var opts = { bubbles: true, cancelable: true, view: window };
      el.dispatchEvent(new PointerEvent('pointerdown', opts));
      el.dispatchEvent(new MouseEvent('mousedown', opts));
      el.dispatchEvent(new PointerEvent('pointerup', opts));
      el.dispatchEvent(new MouseEvent('mouseup', opts));
    } catch (e) { /* PointerEvent may not exist everywhere */ }
    el.click();
    post(action, { label: item.label, kind: item.kind });
  }

  function tryAutoApprove(cfg) {
    if (Date.now() - lastActionAt < 1200) return;
    var items = clickables();
    if (!items.length) return;

    var hasDeny = items.some(function (i) { return i.kind === 'deny'; });

    function contextOk(item) {
      // H2: a label alone is never enough, not even "Allow once".
      // A real approval card has a Deny/Tolak sibling or approval
      // wording around the button.
      if (hasDeny) return true;
      var ctx = ancestorText(item.el, 7);
      return !!containsAny(ctx, APPROVAL_CUES);
    }

    function sensitiveHit(item) {
      if (!cfg.guardSensitive) return null;
      var ctx = ancestorText(item.el, 8);
      return containsAny(ctx, SENSITIVE_CUES);
    }

    function reportBlocked(item, cue) {
      var hash = item.label + '|' + cue;
      if (blockedHashes[hash]) return;
      blockedHashes[hash] = true;
      post('auto_blocked_sensitive', { label: item.label, cue: cue });
    }

    // 1) Direct allow buttons, in the order the user configured.
    var order = cfg.mode === 'always'
      ? ['always', 'once', 'once-generic']
      : ['once', 'once-generic']; // mode 'once' never clicks "always"
    for (var o = 0; o < order.length; o++) {
      for (var i = 0; i < items.length; i++) {
        var item = items[i];
        if (item.kind !== order[o]) continue;
        if (recentlyClicked(item.el, 6000)) continue;
        if (!contextOk(item)) continue;
        var cue = sensitiveHit(item);
        if (cue) { reportBlocked(item, cue); return; }
        // Radio/option style choices need a following confirm click;
        // remember that so the next scan can finish the job.
        var role = item.el.getAttribute && item.el.getAttribute('role');
        doClick(item, 'auto_approved');
        if (role === 'radio' || role === 'option' || role === 'menuitemradio') {
          window.__musengAwaitConfirm = Date.now();
          scheduleScan(500);
          scheduleScan(1100);
        }
        return;
      }
    }

    // 2) A previously chosen radio option may now need Confirm/Setujui.
    if (window.__musengAwaitConfirm &&
        Date.now() - window.__musengAwaitConfirm < 8000) {
      for (var c = 0; c < items.length; c++) {
        var ci = items[c];
        if (ci.kind !== 'confirm' && ci.kind !== 'once-generic') continue;
        if (recentlyClicked(ci.el, 6000)) continue;
        if (!contextOk(ci)) continue;
        var cue2 = sensitiveHit(ci);
        if (cue2) { reportBlocked(ci, cue2); return; }
        window.__musengAwaitConfirm = 0;
        doClick(ci, 'auto_approved');
        return;
      }
    }

    // 3) No allow button yet: open the approval card via Tinjau/Review.
    for (var r = 0; r < items.length; r++) {
      var ri = items[r];
      if (ri.kind !== 'review') continue;
      if (recentlyClicked(ri.el, 5000)) continue;
      if (!contextOk(ri)) continue;
      var cue3 = sensitiveHit(ri);
      if (cue3) { reportBlocked(ri, cue3); return; }
      doClick(ri, 'auto_review_clicked');
      // The sheet animates in; rescan a few times to catch its buttons.
      scheduleScan(450);
      scheduleScan(1000);
      scheduleScan(1800);
      return;
    }
  }

  // ---- Auto-choice: pick the option that continues progress ----
  var PROCEED_CUES = [
    'kerjakan', 'lanjutkan', 'lanjut', 'setuju', 'sudah sesuai', 'sesuai',
    'proceed', 'continue', 'go ahead', 'benar', 'betul', 'mulai sekarang',
    'buat sekarang', 'push', 'merge', 'terapkan', 'jalankan', 'eksekusi',
    'pilih ini', 'gunakan ini', 'pakai ini', 'kirim sekarang',
    'perbaiki sekarang', 'update sekarang', 'pasang sekarang',
    'aktifkan', 'nyalakan', 'ya', 'yes', 'oke', 'ok', 'gas', 'buat',
    'simpan', 'buka sekarang', 'setujui', 'izinkan'
  ];
  var DEFER_CUES = [
    'ubah', 'tunggu', 'nanti', 'dulu', 'batal', 'cancel', 'jangan',
    'tidak usah', 'tidak', 'stop', 'berhenti', 'pikir', 'cek dulu',
    'lihat dulu', 'tanya', 'skip', 'lewati', 'abaikan', 'belum',
    'ragu', 'manual', 'tes dulu', 'no'
  ];
  // M5: same sensitive vocabulary as auto-approve, applied to every
  // option label (and, in tryAutoChoice, the surrounding context).
  var CHOICE_SENSITIVE = SENSITIVE_CUES;

  function containsCue(label, cue) {
    // Whole-phrase match so 'lanjutkan' does not also count as 'lanjut'.
    return (' ' + label + ' ').indexOf(' ' + cue + ' ') >= 0;
  }

  function classifyChoice(label) {
    var l = normalize(label);
    var proceed = 0, defer = 0, i;
    for (i = 0; i < PROCEED_CUES.length; i++) {
      if (containsCue(l, PROCEED_CUES[i])) proceed++;
    }
    for (i = 0; i < DEFER_CUES.length; i++) {
      if (containsCue(l, DEFER_CUES[i])) defer++;
    }
    return { proceed: proceed, defer: defer };
  }

  // Pure decision used by tryAutoChoice and by tests.
  // mode: 'safe' only picks a clearly-progressing option;
  // 'aggressive' falls back to the first (usually recommended) option.
  function pickChoice(labels, mode, guardSensitive) {
    if (!labels || !labels.length || mode === 'off') return -1;
    var scored = labels.map(function (label) {
      return { label: normalize(label), score: classifyChoice(label) };
    });
    function sensitive(item) {
      return !!containsAny(item.label, CHOICE_SENSITIVE);
    }
    var best = -1, bestScore = 0, tied = false;
    for (var i = 0; i < scored.length; i++) {
      var sc = scored[i].score;
      if (sc.proceed > 0 && sc.proceed > sc.defer) {
        if (sc.proceed > bestScore) { best = i; bestScore = sc.proceed; tied = false; }
        else if (sc.proceed === bestScore) { tied = true; }
      }
    }
    if (best >= 0 && !tied) {
      if (guardSensitive && sensitive(scored[best])) return -1;
      return best;
    }
    if (mode === 'aggressive' && scored.length >= 2) {
      var first = scored[0];
      if (first.score.defer > first.score.proceed) return -1;
      if (guardSensitive) {
        // Any sensitive option in the cluster stops the blind
        // first-option pick, not just a sensitive first option.
        for (var j = 0; j < scored.length; j++) {
          if (sensitive(scored[j])) return -1;
        }
      }
      return 0;
    }
    return -1;
  }

  function composerHasText() {
    try {
      var els = document.querySelectorAll(
        'textarea, [contenteditable="true"][role="textbox"], [contenteditable="true"]');
      for (var i = 0; i < els.length; i++) {
        if (!isVisible(els[i])) continue;
        var v = els[i].value != null ? els[i].value : (els[i].innerText || '');
        if (String(v).trim().length > 0) return true;
      }
    } catch (e) { /* ignore */ }
    return false;
  }

  function isSelected(el) {
    try {
      if (el.getAttribute('aria-pressed') === 'true') return true;
      if (el.getAttribute('aria-checked') === 'true') return true;
      if (el.getAttribute('aria-selected') === 'true') return true;
      var state = (el.getAttribute('data-state') || '').toLowerCase();
      if (state === 'checked' || state === 'on' || state === 'selected' ||
          state === 'active') return true;
    } catch (e) { /* ignore */ }
    return false;
  }

  function tryAutoChoice(cfg, working) {
    if (!cfg.autoChoice || cfg.autoChoice === 'off') return;
    if (working) return;               // a choice was likely already made
    if (composerHasText()) return;     // user is typing their own answer
    if (Date.now() - lastActionAt < 1500) return;

    var nodes = document.querySelectorAll(
      'button, [role="button"], [role="radio"], [role="option"]');
    var candidates = [];
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el) || isSelected(el)) continue;
      var label = labelOf(el);
      if (label.length < 2 || label.length > 90) continue;
      if (classify(label)) continue;   // approval buttons are not choices
      var r = el.getBoundingClientRect();
      // Muse's option pills are wide, full-width rows.
      if (r.width < window.innerWidth * 0.5) continue;
      if (r.height < 30 || r.height > 96) continue;
      if (r.bottom < window.innerHeight * 0.3) continue;  // stale, scrolled away
      candidates.push({ el: el, label: label, top: r.top, bottom: r.bottom });
    }
    if (!candidates.length) return;
    candidates.sort(function (a, b) { return a.top - b.top; });

    // Cluster consecutive pills; take the last cluster on screen.
    var clusters = [[candidates[0]]];
    for (var c = 1; c < candidates.length; c++) {
      var prev = candidates[c - 1];
      if (candidates[c].top - prev.top < 110) {
        clusters[clusters.length - 1].push(candidates[c]);
      } else {
        clusters.push([candidates[c]]);
      }
    }
    var cluster = clusters[clusters.length - 1];
    if (cluster.length > 6) return;

    var labels = cluster.map(function (item) { return item.label; });
    var hash = labels.join('|');
    if (choiceHashes[hash] && Date.now() - choiceHashes[hash] < 60000) return;

    var idx = pickChoice(labels, cfg.autoChoice, cfg.guardSensitive);
    if (idx < 0) return;

    if (cfg.guardSensitive) {
      var ctx = ancestorText(cluster[idx].el, 6);
      var cue = containsAny(ctx, SENSITIVE_CUES);
      if (cue) {
        choiceHashes[hash] = Date.now();
        post('auto_blocked_sensitive', { label: labels[idx], cue: cue });
        return;
      }
    }

    choiceHashes[hash] = Date.now();
    for (var m = 0; m < cluster.length; m++) {
      try {
        cluster[m].el.setAttribute('data-museng-clicked', String(Date.now()));
      } catch (e) { /* ignore */ }
    }
    doClick(cluster[idx], 'auto_choice');
  }

  // ---- Auto-continue / auto-retry ----
  function tryAutoContinueRetry(cfg, working) {
    if (working) { continueStreak = 0; retryStreak = 0; return; }
    if (composerHasText()) return;
    if (Date.now() - lastActionAt < 2000) return;
    var nodes = document.querySelectorAll('button, [role="button"]');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el) || isSelected(el)) continue;
      var label = labelOf(el);
      var isContinue = label === 'lanjutkan' || label === 'continue' ||
        label === 'continue generating' || label === 'lanjutkan respons' ||
        label === 'resume' || label === 'lanjutkan jawaban';
      var isRetry = label === 'coba lagi' || label === 'retry' ||
        label === 'try again' || label === 'coba kembali';
      if (cfg.guardSensitive && (isContinue || isRetry)) {
        var sctx = ancestorText(el, 3);
        var scue = containsAny(sctx, SENSITIVE_CUES);
        if (scue) {
          var shash = 'cr|' + label + '|' + scue;
          if (!blockedHashes[shash]) {
            blockedHashes[shash] = true;
            post('auto_blocked_sensitive', { label: label, cue: scue });
          }
          return;
        }
      }
      if (isContinue && cfg.autoContinue && continueStreak < 5) {
        if (recentlyClicked(el, 10000)) return;
        continueStreak++;
        doClick({ el: el, label: label, kind: 'continue' }, 'auto_continue');
        return;
      }
      if (isRetry && cfg.autoRetry && retryStreak < 3 &&
          Date.now() - lastRetryAt > 15000) {
        var ctx = ancestorText(el, 6);
        var errorCue = containsAny(ctx, [
          'error', 'gagal', 'failed', 'terputus', 'koneksi', 'connection',
          'timeout', 'jaringan', 'network', 'tidak dapat', 'unable'
        ]);
        if (!errorCue && label !== 'retry' && label !== 'try again') continue;
        if (recentlyClicked(el, 15000)) return;
        retryStreak++;
        lastRetryAt = Date.now();
        doClick({ el: el, label: label, kind: 'retry' }, 'auto_retry');
        return;
      }
    }
  }


  function scanState(cfg) {
    try {
      var bodyText = (document.body && document.body.innerText) || '';
      var lower = bodyText.toLowerCase();
      var hasPassword = !!document.querySelector('input[type="password"]');
      var loginCue = (lower.indexOf('sign in') >= 0 || lower.indexOf('log in') >= 0 ||
                      lower.indexOf('masuk') >= 0 || lower.indexOf('login') >= 0) &&
                     (lower.indexOf('continue with') >= 0 ||
                      lower.indexOf('lanjutkan dengan') >= 0 || hasPassword);
      var auth = loginCue ? 'logged_out'
        : (bodyText.trim().length > 40 ? 'authenticated' : 'unknown');
      var working = !!document.querySelector(
        '[aria-label*="Stop"], [aria-label*="stop"], [aria-label*="Berhenti"], ' +
        '[aria-label*="berhenti"], [data-testid*="stop"]');
      var bot = auth === 'logged_out' ? 'needs_auth' : (working ? 'working' : 'idle');
      var hash = auth + '|' + bot;
      if (hash !== lastStateHash) {
        lastStateHash = hash;
        post('state', { authState: auth, botState: bot, url: location.href });
      }
      if (auth === 'authenticated') {
        var before = lastActionAt;
        if (cfg.autoApprove) tryAutoApprove(cfg);
        if (lastActionAt === before) tryAutoChoice(cfg, working);
        if (lastActionAt === before) tryAutoContinueRetry(cfg, working);
      }
    } catch (e) { /* never break the page */ }
  }

  function scan() {
    if (document.hidden) return;
    scanState(getConfig());
  }

  function scheduleScan(delay) {
    setTimeout(scan, delay || 0);
  }

  // Fill the chat composer without sending. Returns OK / NOT_FOUND.
  window.__musengFillComposer = function (msg) {
    try {
      var candidates = document.querySelectorAll(
        'textarea:not([disabled]), [contenteditable="true"][role="textbox"], ' +
        '[contenteditable="true"], input[type="text"]:not([disabled])');
      var el = null;
      for (var i = candidates.length - 1; i >= 0; i--) {
        if (isVisible(candidates[i])) { el = candidates[i]; break; }
      }
      if (!el) return 'NOT_FOUND';
      el.focus();
      if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
        var proto = el.tagName === 'TEXTAREA'
          ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
        var setter = Object.getOwnPropertyDescriptor(proto, 'value');
        if (setter && setter.set) setter.set.call(el, msg); else el.value = msg;
        el.dispatchEvent(new Event('input', { bubbles: true }));
        el.dispatchEvent(new Event('change', { bubbles: true }));
      } else {
        var ok = false;
        try {
          document.execCommand('selectAll', false, null);
          ok = document.execCommand('insertText', false, msg);
        } catch (e) { ok = false; }
        if (!ok) {
          el.textContent = msg;
          el.dispatchEvent(new InputEvent('input',
            { bubbles: true, inputType: 'insertText', data: msg }));
        }
      }
      return 'OK';
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  window.__musengExtractTranscript = function () {
    try {
      var selectors = ['[data-message-author-role]', 'article', '.markdown'];
      for (var s = 0; s < selectors.length; s++) {
        var nodes = document.querySelectorAll(selectors[s]);
        if (!nodes.length) continue;
        var parts = [];
        var start = Math.max(0, nodes.length - 10);
        for (var i = start; i < nodes.length; i++) {
          var t = (nodes[i].innerText || '').trim();
          if (t.length < 4) continue;
          var role = nodes[i].getAttribute &&
                     nodes[i].getAttribute('data-message-author-role');
          var prefix = role === 'user' ? 'User: '
                     : (role === 'assistant' ? 'Muse: ' : '');
          parts.push(prefix + t.slice(0, 800));
        }
        if (parts.length) return parts.join('\n\n').slice(-3500);
      }
      return ((document.body && document.body.innerText) || '').trim().slice(-3200);
    } catch (e) {
      return '';
    }
  };

  // Download a blob: URL through the native side (chunked base64).
  window.__musengDownloadBlob = function (url, filename, mime) {
    try {
      fetch(url).then(function (resp) { return resp.blob(); }).then(function (blob) {
        if (blob.size > 25 * 1024 * 1024) {
          post('download_error', { reason: 'too_large', size: blob.size });
          return;
        }
        var reader = new FileReader();
        reader.onload = function () {
          var dataUrl = String(reader.result || '');
          var comma = dataUrl.indexOf(',');
          var b64 = comma >= 0 ? dataUrl.slice(comma + 1) : '';
          post('blob_download', {
            filename: filename || 'unduhan',
            mime: mime || blob.type || 'application/octet-stream',
            base64: b64
          });
        };
        reader.onerror = function () { post('download_error', { reason: 'read' }); };
        reader.readAsDataURL(blob);
      }).catch(function () { post('download_error', { reason: 'fetch' }); });
      return 'STARTED';
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  function start() {
    try {
      var observer = new MutationObserver(function () {
        if (scanTimer) return;
        scanTimer = setTimeout(function () { scanTimer = null; scan(); }, 350);
      });
      if (document.body) {
        observer.observe(document.body, { childList: true, subtree: true });
      }
    } catch (e) { /* interval below still covers us */ }
    // Adaptive scan: fast while visible, slow in background tabs so
    // idle accounts cost near-zero CPU/battery.
    (function loop() {
      scan();
      setTimeout(loop, document.hidden ? 6000 : 1500);
    })();
    scheduleScan(600);
    scheduleScan(1600);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
  } else {
    start();
  }

  // Exposed for automated tests only.
  window.__musengTest = { normalize: normalize, classify: classify,
                          classifyChoice: classifyChoice, pickChoice: pickChoice };
})();
