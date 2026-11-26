(() => {
  if (window.LegaAndroid) return;
  const MB = 1000000;
  const DAY = 86400000;
  const now = Date.now();
  const names = [
    ['DCIM/Camera/Video liburan.mp4', 2840, 'video', 12],
    ['Download/Cadangan proyek.zip', 1680, 'archive', 45],
    ['Movies/Rekaman kelas.mkv', 940, 'video', 110],
    ['Download/Editor video.apk', 386, 'apk', 200],
    ['Music/Arsip konser.flac', 216, 'audio', 65],
    ['Download/Peta offline.apk', 148, 'apk', 400],
    ['Documents/Portofolio cetak.pdf', 86, 'doc', 25],
    ['DCIM/Camera/Panorama pantai.dng', 52, 'photo', 5],
    ['Pictures/Poster acara.png', 18, 'photo', 14],
    ['Download/Poster acara (salinan).png', 18, 'photo', 2],
    ['Download/unduhan_rusak.crdownload', 4, 'other', 95]
  ];
  let files = names.map(([path, size, kind, age], id) => ({
    id, path, folder: path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : '',
    name: path.split('/').pop(), bytes: size * MB, kind, modified: now - age * DAY
  }));
  let emptyFolders = ['Download/FolderKosong', 'Pictures/CacheLama'];
  let free = 28.4e9, revision = 0, full = false, working = false, dupTimer;
  let theme = localStorage.getItem('lega-demo-theme') === 'dark' ? 'dark' : 'light';
  let repo = localStorage.getItem('lega-demo-repo') || '';
  let branch = localStorage.getItem('lega-demo-branch') || 'main';
  const history = [];
  const apps = [
    ['Studio Video', 'contoh.studio', '4.2.1', 365, 2180, 195],
    ['Peta Kota', 'contoh.peta', '2.8.0', 140, 1260, 180],
    ['Ruang Musik', 'contoh.musik', '1.9.4', 215, 742, 105]
  ];
  const emit = (type, data) => window.LegaEvent(type, data);
  const isJunk = f => f.bytes === 0 || /\.(tmp|temp|bak|old|part|crdownload|chk|exo|log)$/i.test(f.name);
  const folderBucket = rel => {
    const parts = rel.split('/');
    if (parts.length <= 1) return '(root)';
    if (parts.length === 2) return parts[0];
    return parts[0] + '/' + parts[1];
  };
  function device() {
    emit('device', {
      model: 'Perangkat contoh', androidVersion: '14', sdkInt: 34,
      packageName: 'id.lega.storage', versionName: '1.2', versionCode: 3,
      access: true, usage: full, canInstall: true, capacity: {free, total: 128e9}
    });
  }
  function updateConfig() {
    emit('updateConfig', {
      repo, branch, defaultRepo: '', configured: Boolean(repo),
      lastCheck: 0, versionName: '1.2', versionCode: 3
    });
  }
  function summary() {
    clearTimeout(dupTimer);
    files.forEach(f => { f.group = 0; });
    const apks = files.filter(f => f.kind === 'apk');
    const junk = files.filter(isJunk);
    const sum = rows => rows.reduce((a, f) => a + f.bytes, 0);
    const catMap = new Map(), folderMap = new Map();
    for (const f of files) {
      const c = catMap.get(f.kind) || {kind: f.kind, count: 0, bytes: 0};
      c.count++; c.bytes += f.bytes; catMap.set(f.kind, c);
      const b = folderBucket(f.path);
      const fd = folderMap.get(b) || {path: b, count: 0, bytes: 0};
      fd.count++; fd.bytes += f.bytes; folderMap.set(b, fd);
    }
    emit('summary', {
      revision: ++revision, time: Date.now(), count: files.length, bytes: sum(files),
      top: files.slice(0, 3), apks: apks.length, apkBytes: sum(apks),
      junkCount: junk.length, junkBytes: sum(junk), emptyDirs: emptyFolders.length,
      categories: [...catMap.values()].sort((a, b) => b.bytes - a.bytes),
      folders: [...folderMap.values()].sort((a, b) => b.bytes - a.bytes),
      skipped: 0
    });
  }
  function filterAndSort(p) {
    const cutoff = p.olderDays ? Date.now() - p.olderDays * DAY : Infinity;
    const list = files.filter(f =>
      (p.kind === 'all' || f.kind === p.kind) &&
      f.bytes >= (p.min || 0) &&
      (!p.olderDays || f.modified <= cutoff) &&
      (p.scope !== 'locked' || f.locked) &&
      (p.scope !== 'duplicates' || f.group) &&
      (p.scope !== 'junk' || isJunk(f)) &&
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
      name, pkg, version, full, code: code * MB, data: data * MB, cache: cache * MB,
      bytes: (code + (full ? data : 0)) * MB
    })).sort((a, b) => b.bytes - a.bytes);
    emit('apps', {usage: full, rows});
  }
  window.LegaDemo = (command, p) => {
    switch (command) {
      case 'init':
        device(); emit('theme', {theme}); emit('history', history); updateConfig();
        break;
      case 'setTheme':
        theme = p.theme === 'dark' ? 'dark' : 'light';
        localStorage.setItem('lega-demo-theme', theme);
        emit('theme', {theme});
        break;
      case 'scan':
        if (working) break;
        working = true; emit('scanning', {count: 0});
        setTimeout(() => { working = false; summary(); device(); }, 350);
        break;
      case 'page': {
        const filtered = filterAndSort(p);
        emit('page', {rows: filtered.slice(p.offset, p.offset + 50), total: filtered.length, token: p.token, revision});
        break;
      }
      case 'preview': {
        const f = files.find(x => x.id === p.id);
        if (f && p.revision === revision) window.LegaDemoPreview(f, p.queue || [f.id]);
        break;
      }
      case 'protect': {
        const f = files.find(x => x.id === p.id);
        if (f && p.revision === revision) { f.locked = p.locked; emit('protected', {id: f.id, locked: f.locked, revision}); }
        break;
      }
      case 'share':
        emit('message', {text: 'Pada HP Android, tombol ini membuka menu Bagikan sistem.'});
        break;
      case 'duplicates':
        emit('dupWorking', {count: 0, revision}); clearTimeout(dupTimer);
        dupTimer = setTimeout(() => {
          const copies = files.filter(f => f.id === 8 || f.id === 9);
          if (copies.length === 2) copies.forEach(f => { f.group = 1; });
          emit('dupDone', {groups: copies.length === 2 ? 1 : 0, bytes: copies.length === 2 ? copies[0].bytes : 0, skipped: 0, revision});
        }, 350);
        break;
      case 'cancelDuplicates': clearTimeout(dupTimer); emit('dupCancelled', {}); break;
      case 'smartDupSelect': {
        const copies = files.filter(f => f.group > 0 && !f.locked);
        if (copies.length < 2) { emit('smartDupResult', {rows: [], totalExtras: 0, revision}); break; }
        copies.sort((a, b) => p.policy === 'oldest' ? a.modified - b.modified : b.modified - a.modified);
        emit('smartDupResult', {rows: copies.slice(1), totalExtras: copies.length - 1, revision});
        break;
      }
      case 'emptyDirs':
        emit('emptyDirs', {revision, total: emptyFolders.length, dirs: emptyFolders});
        break;
      case 'removeEmptyDirs':
        emptyFolders = [];
        emit('message', {text: 'Folder kosong contoh dihapus.'});
        summary();
        break;
      case 'apps': loadApps(); break;
      case 'usage': full = true; loadApps(); break;
      case 'details': emit('message', {text: 'Pada HP, tombol ini membuka info aplikasi di pengaturan Android.'}); break;
      case 'fileAccessSettings': emit('message', {text: 'Pada HP, tombol ini membuka izin akses semua file.'}); break;
      case 'exportHistory': emit('message', {text: 'Pada HP, ringkasan riwayat pembersihan siap dibagikan.'}); break;
      case 'remove': {
        if (p.revision !== revision) break;
        const chosen = files.filter(f => p.ids.includes(f.id));
        if (!chosen.length || chosen.some(f => f.locked)) break;
        window.LegaDemoConfirm(chosen, () => {
          const bytes = chosen.reduce((n, f) => n + f.bytes, 0);
          files = files.filter(f => !p.ids.includes(f.id));
          free += bytes;
          const result = {time: Date.now(), count: chosen.length, bytes, failed: 0};
          history.unshift(result);
          emit('history', history); emit('removed', {result, failedNames: []}); summary(); device();
        });
        break;
      }
      case 'setUpdateRepo':
        repo = (p.repo || '').replace(/^https?:\/\/(www\.)?github\.com\//i, '').replace(/\.git$/i, '').trim();
        branch = (p.branch || 'main').trim() || 'main';
        localStorage.setItem('lega-demo-repo', repo);
        localStorage.setItem('lega-demo-branch', branch);
        updateConfig();
        emit('message', {text: repo ? 'Sumber GitHub simulasi disimpan.' : 'Sumber GitHub dikembalikan ke kosong.'});
        break;
      case 'checkUpdate':
        if (!repo) {
          emit('updateStatus', {state: 'unconfigured', message: 'Repositori GitHub belum diatur. Isi username/nama-repo untuk simulasi atau uji di HP.'});
        } else {
          emit('updateStatus', {
            state: 'uptodate', source: 'Simulasi (' + branch + ')',
            currentVersion: '1.2', latestVersion: '1.2',
            releasedAt: '2026-11-26', checkedAt: Date.now(),
            message: 'Anda sudah memakai versi terbaru (v1.2) pada simulasi browser.'
          });
        }
        break;
      case 'openUrl':
        emit('message', {text: 'Tautan GitHub dibuka pada perangkat Android.'});
        break;
      case 'exit': break;
    }
  };
})();
