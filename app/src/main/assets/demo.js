(() => {
  if (window.LegaAndroid) return;
  const MB = 1000000;
  const DAY = 86400000;
  const now = Date.now();
  const names = [
    ['DCIM/Camera/Video liburan.mp4', 2840, 'video', 12],
    ['Download/Cadangan proyek.zip', 1680, 'archive', 45],
    ['Movies/Rekaman kelas.mkv', 940, 'video', 110],
    ['Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent/Kirim acara.mp4', 420, 'video', 18],
    ['Download/Editor video.apk', 386, 'apk', 200],
    ['Music/Arsip konser.flac', 216, 'audio', 65],
    ['Download/Peta offline.apk', 148, 'apk', 400],
    ['Download/Telegram/Materi presentasi.pdf', 86, 'doc', 25],
    ['DCIM/Camera/Panorama pantai.dng', 52, 'photo', 5],
    ['Pictures/Poster acara.png', 18, 'photo', 14],
    ['Download/Poster acara (salinan).png', 18, 'photo', 2],
    ['Pictures/Screenshots/Screenshot_20261110.png', 4, 'photo', 16],
    ['Movies/Screenrecordings/Rekam_layar.mp4', 95, 'video', 35],
    ['Download/unduhan_rusak.crdownload', 4, 'other', 95]
  ];
  let files = names.map(([path, size, kind, age], id) => ({
    id, path, folder: path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : '',
    name: path.split('/').pop(), bytes: size * MB, kind, modified: now - age * DAY, removed: false,
    apkState: id === 4 ? 'same' : (kind === 'apk' ? 'not_installed' : '')
  }));
  let quarantine = [];
  let emptyFolders = ['Download/FolderKosong', 'Pictures/CacheLama'];
  let free = 28.4e9, revision = 0, full = false, working = false, dupTimer;
  let themeSetting = localStorage.getItem('lega-demo-theme') || 'light';
  let langSetting = localStorage.getItem('lega-demo-lang') || 'auto';
  let quarantineMode = localStorage.getItem('lega-demo-q') !== '0';
  let autoCheckUpdate = localStorage.getItem('lega-demo-autoupdate') !== '0';
  let lowSpaceAlert = localStorage.getItem('lega-demo-lowspace') === '1';
  let repo = localStorage.getItem('lega-demo-repo') || 'krisdwiantara12/LEGA';
  let branch = localStorage.getItem('lega-demo-branch') || 'main';
  const history = [];
  const apps = [
    ['Studio Video', 'contoh.studio', '4.2.1', 365, 2180, 195],
    ['Peta Kota', 'contoh.peta', '2.8.0', 140, 1260, 180],
    ['Ruang Musik', 'contoh.musik', '1.9.4', 215, 742, 105]
  ];
  const emit = (type, data) => window.LegaEvent(type, data);
  const resolvedLang = () => (langSetting === 'id' || langSetting === 'en') ? langSetting : 'id';
  const resolvedTheme = () => {
    if (themeSetting === 'dark') return 'dark';
    if (themeSetting === 'auto' && window.matchMedia?.('(prefers-color-scheme: dark)').matches) return 'dark';
    return 'light';
  };
  const isJunk = f => f.bytes === 0 || /\.(tmp|temp|bak|old|part|crdownload|chk|exo|log)$/i.test(f.name);
  const folderBucket = rel => {
    const parts = rel.split('/');
    if (parts.length <= 1) return '(root)';
    if (parts.length === 2) return parts[0];
    if (parts[0] === 'Android' && parts[1] === 'media' && parts.length > 3) return parts.slice(0, 3).join('/');
    return parts[0] + '/' + parts[1];
  };
  const matchSource = (f, src) => {
    const p = '/' + f.path.toLowerCase();
    if (src === 'wa') return p.includes('/whatsapp/media/');
    if (src === 'wa_sent') return p.includes('/whatsapp/media/') && p.includes('/sent/');
    if (src === 'tg') return p.includes('/telegram/');
    if (src === 'screenshot') return f.kind === 'photo' && p.includes('/screenshots/');
    if (src === 'screenrec') return f.kind === 'video' && (p.includes('/screenrecordings/') || p.includes('/screenrecorder/'));
    return true;
  };
  function device() {
    emit('device', {
      model: 'Perangkat contoh', androidVersion: '14', sdkInt: 34,
      packageName: 'id.lega.storage', versionName: '1.4', versionCode: 5,
      access: true, usage: full, canInstall: true,
      lowSpace: free < 2e9 || free * 10 < 128e9,
      capacity: {free, total: 128e9}
    });
  }
  function emitPrefs() {
    emit('prefs', {
      theme: resolvedTheme(), themeSetting, lang: resolvedLang(), langSetting,
      quarantineMode, autoCheckUpdate, lowSpaceAlert, notificationsAllowed: true
    });
  }
  function emitQuarantine() {
    const bytes = quarantine.reduce((s, x) => s + x.bytes, 0);
    emit('quarantine', {items: quarantine, count: quarantine.length, bytes, keepDays: 7});
  }
  function updateConfig() {
    emit('updateConfig', {
      repo, branch, defaultRepo: 'krisdwiantara12/LEGA', configured: Boolean(repo),
      lastCheck: 0, versionName: '1.4', versionCode: 5, hasPendingApk: false
    });
  }
  function recRows() {
    const active = files.filter(f => !f.removed && !f.locked);
    const out = [];
    for (const f of active) {
      if (f.kind === 'apk' && (f.apkState === 'same' || f.apkState === 'older_apk')) {
        out.push({...f, reason: f.apkState === 'older_apk' ? 'apk_older' : 'apk_same'});
      } else if (isJunk(f)) {
        out.push({...f, reason: 'junk'});
      } else if (f.group && f.id === 10) {
        out.push({...f, reason: 'duplicate'});
      }
    }
    return out;
  }
  function summary() {
    clearTimeout(dupTimer);
    const active = files.filter(f => !f.removed);
    active.forEach(f => { f.group = 0; });
    const apks = active.filter(f => f.kind === 'apk');
    const apkRedundant = apks.filter(f => f.apkState === 'same' || f.apkState === 'older_apk');
    const junk = active.filter(isJunk);
    const recs = recRows();
    const sum = rows => rows.reduce((a, f) => a + f.bytes, 0);
    const catMap = new Map(), folderMap = new Map();
    for (const f of active) {
      const c = catMap.get(f.kind) || {kind: f.kind, count: 0, bytes: 0};
      c.count++; c.bytes += f.bytes; catMap.set(f.kind, c);
      const b = folderBucket(f.path);
      const fd = folderMap.get(b) || {path: b, count: 0, bytes: 0};
      fd.count++; fd.bytes += f.bytes; folderMap.set(b, fd);
    }
    const sc = key => {
      const rows = active.filter(f => matchSource(f, key));
      return {count: rows.length, bytes: sum(rows)};
    };
    emit('summary', {
      revision: ++revision, time: Date.now(), count: active.length, bytes: sum(active),
      top: active.slice(0, 3), apks: apks.length, apkBytes: sum(apks),
      apkRedundantCount: apkRedundant.length, apkRedundantBytes: sum(apkRedundant),
      junkCount: junk.length, junkBytes: sum(junk), emptyDirs: emptyFolders.length,
      recCount: recs.length, recBytes: sum(recs),
      categories: [...catMap.values()].sort((a, b) => b.bytes - a.bytes),
      folders: [...folderMap.values()].sort((a, b) => b.bytes - a.bytes),
      shortcuts: {wa: sc('wa'), wa_sent: sc('wa_sent'), tg: sc('tg'), screenshot: sc('screenshot'), screenrec: sc('screenrec')},
      skipped: 0
    });
  }
  function filterAndSort(p) {
    const cutoff = p.olderDays ? Date.now() - p.olderDays * DAY : Infinity;
    const list = files.filter(f =>
      !f.removed &&
      (p.kind === 'all' || f.kind === p.kind) &&
      f.bytes >= (p.min || 0) &&
      (!p.olderDays || f.modified <= cutoff) &&
      (!p.source || p.source === 'all' || matchSource(f, p.source)) &&
      (p.scope !== 'locked' || f.locked) &&
      (p.scope !== 'duplicates' || f.group) &&
      (p.scope !== 'junk' || isJunk(f)) &&
      (p.scope !== 'apk_installed' || (f.kind === 'apk' && (f.apkState === 'same' || f.apkState === 'older_apk'))) &&
      (!p.folder || (p.folder === '(root)' ? !f.folder : (f.folder === p.folder || f.folder.startsWith(p.folder + '/')))) &&
      f.path.toLowerCase().includes((p.query || '').toLowerCase())
    );
    const sort = p.sort || 'size_desc';
    if (sort === 'size_asc') list.sort((a, b) => a.bytes - b.bytes);
    else if (sort === 'date_desc') list.sort((a, b) => b.modified - a.modified);
    else if (sort === 'date_asc') list.sort((a, b) => a.modified - b.modified);
    else if (sort === 'name_asc') list.sort((a, b) => a.name.localeCompare(b.name));
    else list.sort((a, b) => b.bytes - a.bytes);
    return list;
  }
  function loadApps() {
    const rows = apps.map(([name, pkg, version, code, data, cache]) => ({
      name, pkg, version, full, code: code * MB, data: data * MB, cache: (full ? cache : 0) * MB,
      bytes: (code + (full ? data : 0)) * MB
    })).sort((a, b) => b.bytes - a.bytes);
    const totalBytes = rows.reduce((n, r) => n + r.bytes, 0);
    const totalCacheBytes = rows.reduce((n, r) => n + r.cache, 0);
    emit('apps', {usage: full, rows, totalBytes, totalCacheBytes});
  }
  window.LegaDemo = (command, p) => {
    switch (command) {
      case 'init':
        device(); emitPrefs(); emit('theme', {theme: resolvedTheme(), themeSetting}); emit('history', history);
        emitQuarantine(); updateConfig(); loadApps();
        break;
      case 'setTheme':
        themeSetting = (p.theme === 'dark' || p.theme === 'auto') ? p.theme : 'light';
        localStorage.setItem('lega-demo-theme', themeSetting);
        emit('theme', {theme: resolvedTheme(), themeSetting}); emitPrefs();
        break;
      case 'setPrefs':
        if (p.lang !== undefined) { langSetting = p.lang; localStorage.setItem('lega-demo-lang', langSetting); }
        if (p.theme !== undefined) {
          themeSetting = (p.theme === 'dark' || p.theme === 'auto') ? p.theme : 'light';
          localStorage.setItem('lega-demo-theme', themeSetting);
          emit('theme', {theme: resolvedTheme(), themeSetting});
        }
        if (p.quarantineMode !== undefined) { quarantineMode = Boolean(p.quarantineMode); localStorage.setItem('lega-demo-q', quarantineMode ? '1' : '0'); }
        if (p.autoCheckUpdate !== undefined) { autoCheckUpdate = Boolean(p.autoCheckUpdate); localStorage.setItem('lega-demo-autoupdate', autoCheckUpdate ? '1' : '0'); }
        if (p.lowSpaceAlert !== undefined) { lowSpaceAlert = Boolean(p.lowSpaceAlert); localStorage.setItem('lega-demo-lowspace', lowSpaceAlert ? '1' : '0'); }
        emitPrefs();
        break;
      case 'scan':
        if (working) break;
        working = true; emit('scanning', {count: 0});
        setTimeout(() => { working = false; summary(); device(); }, 300);
        break;
      case 'recommendations':
        emit('recommendations', {revision, rows: recRows()});
        break;
      case 'page': {
        const filtered = filterAndSort(p);
        emit('page', {rows: filtered.slice(p.offset, p.offset + 50), total: filtered.length, token: p.token, revision});
        break;
      }
      case 'selectVisible': {
        const filtered = filterAndSort(p).filter(f => !f.locked);
        emit('bulkSelected', {rows: filtered.slice(0, 100), totalSelectable: filtered.length, revision});
        break;
      }
      case 'preview': {
        const f = files.find(x => x.id === p.id && !x.removed);
        if (f && p.revision === revision) window.LegaDemoPreview(f, p.queue || [f.id]);
        break;
      }
      case 'previewQuarantine': {
        const item = quarantine.find(x => x.key === p.key);
        const orig = item ? files.find(f => f.id === item.id) : null;
        if (orig) window.LegaDemoPreview(orig, [orig.id]);
        break;
      }
      case 'protect': {
        const f = files.find(x => x.id === p.id && !x.removed);
        if (f && p.revision === revision) { f.locked = p.locked; emit('protected', {id: f.id, locked: f.locked, revision}); }
        break;
      }
      case 'copyPath': {
        const f = files.find(x => x.id === p.id);
        if (f) emit('message', {text: 'Disalin: ' + f.path});
        break;
      }
      case 'share':
        emit('message', {text: 'Pada HP Android, tombol ini membuka menu Bagikan sistem.'});
        break;
      case 'duplicates':
        emit('dupWorking', {count: 0, revision}); clearTimeout(dupTimer);
        dupTimer = setTimeout(() => {
          const copies = files.filter(f => !f.removed && (f.id === 9 || f.id === 10));
          if (copies.length === 2) copies.forEach(f => { f.group = 1; });
          emit('dupDone', {groups: copies.length === 2 ? 1 : 0, bytes: copies.length === 2 ? copies[0].bytes : 0, skipped: 0, revision});
        }, 300);
        break;
      case 'cancelDuplicates': clearTimeout(dupTimer); emit('dupCancelled', {}); break;
      case 'smartDupSelect': {
        const copies = files.filter(f => !f.removed && f.group > 0 && !f.locked);
        if (copies.length < 2) { emit('smartDupResult', {rows: [], totalExtras: 0, revision}); break; }
        copies.sort((a, b) => p.policy === 'oldest' ? a.modified - b.modified : b.modified - a.modified);
        emit('smartDupResult', {rows: copies.slice(1), totalExtras: copies.length - 1, revision});
        break;
      }
      case 'emptyDirs': emit('emptyDirs', {revision, total: emptyFolders.length, dirs: emptyFolders}); break;
      case 'removeEmptyDirs': emptyFolders = []; emit('message', {text: 'Folder kosong contoh dihapus.'}); summary(); break;
      case 'quarantineList': emitQuarantine(); break;
      case 'undoQuarantine':
      case 'restoreQuarantine': {
        const keys = p.keys || [p.key];
        for (const k of keys) {
          const item = quarantine.find(x => x.key === k);
          if (item) {
            const orig = files.find(f => f.id === item.id);
            if (orig) orig.removed = false;
          }
        }
        quarantine = quarantine.filter(x => !keys.includes(x.key));
        summary(); emitQuarantine(); device();
        emit('refreshFiles', {revision});
        break;
      }
      case 'restoreAllQuarantine':
        quarantine.forEach(item => { const orig = files.find(f => f.id === item.id); if (orig) orig.removed = false; });
        quarantine = []; summary(); emitQuarantine(); device(); emit('refreshFiles', {revision});
        break;
      case 'purgeQuarantine':
        quarantine = quarantine.filter(x => x.key !== p.key);
        emitQuarantine();
        break;
      case 'purgeAllQuarantine':
        quarantine = []; emitQuarantine();
        break;
      case 'apps': loadApps(); break;
      case 'usage': full = true; loadApps(); break;
      case 'details': emit('message', {text: 'Pada HP, tombol ini membuka info aplikasi di pengaturan Android.'}); break;
      case 'fileAccessSettings': emit('message', {text: 'Pada HP, tombol ini membuka izin akses semua file.'}); break;
      case 'exportHistory': emit('message', {text: 'Pada HP, ringkasan riwayat pembersihan siap dibagikan.'}); break;
      case 'remove': {
        if (p.revision !== revision) break;
        const chosen = files.filter(f => !f.removed && p.ids.includes(f.id));
        if (!chosen.length || chosen.some(f => f.locked)) break;
        window.LegaDemoConfirm(chosen, useQ => {
          const bytes = chosen.reduce((n, f) => n + f.bytes, 0);
          const qKeys = [];
          chosen.forEach(f => {
            f.removed = true;
            if (useQ) {
              const key = 'q_' + f.id;
              qKeys.push(key);
              quarantine.unshift({key, id: f.id, name: f.name, path: f.path, kind: f.kind, bytes: f.bytes, time: Date.now(), daysLeft: 7});
            }
          });
          if (!useQ) free += bytes;
          const result = {time: Date.now(), count: chosen.length, bytes, failed: 0, quarantined: useQ, qKeys};
          history.unshift(result);
          emit('history', history); emit('removed', {result, failedNames: []}); emitQuarantine(); summary(); device();
        });
        break;
      }
      case 'setUpdateRepo':
        repo = (p.repo || '').replace(/^https?:\/\/(www\.)?github\.com\//i, '').replace(/\.git$/i, '').trim() || 'krisdwiantara12/LEGA';
        branch = (p.branch || 'main').trim() || 'main';
        localStorage.setItem('lega-demo-repo', repo);
        localStorage.setItem('lega-demo-branch', branch);
        updateConfig();
        emit('message', {text: 'Sumber GitHub simulasi disimpan.'});
        break;
      case 'checkUpdate':
        emit('updateStatus', {
          state: 'uptodate', source: 'Simulasi (' + branch + ')',
          currentVersion: '1.4', latestVersion: '1.4',
          releasedAt: '2026-11-27', checkedAt: Date.now(),
          message: 'Anda sudah memakai versi terbaru (v1.4) pada simulasi browser.'
        });
        break;
      case 'installPendingApk':
      case 'openUrl':
        emit('message', {text: 'Tautan GitHub dibuka pada perangkat Android.'});
        break;
      case 'exit': break;
    }
  };
})();
