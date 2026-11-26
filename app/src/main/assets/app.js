(() => {
  'use strict';
  const $ = id => document.getElementById(id);
  const probe = document.createElement('div');
  probe.style.cssText = 'display:flex;flex-direction:column;row-gap:1px;position:absolute;visibility:hidden';
  probe.append(document.createElement('span'), document.createElement('span'));
  document.body.append(probe);
  document.body.classList.toggle('legacy-gap', probe.offsetHeight === 0);
  probe.remove();
  const isDemo = !window.LegaAndroid;
  const state = {
    tab: 'home', theme: 'light', device: null, summary: null, scanning: false, scannedCount: 0,
    apps: null, appBusy: false, appError: false, appSort: 'size_desc', appFilter: 'all',
    history: [], kind: 'all', query: '', folder: '', sort: 'size_desc', olderDays: 0,
    appQuery: '', token: 0, offset: 0, total: 0, rows: [], selected: new Map(), removing: false,
    scope: 'all', min: 0, dup: null, dupWorking: false, dupCount: 0,
    updateConfig: {repo: '', branch: 'main', defaultRepo: '', configured: false, lastCheck: 0, versionName: '1.2', versionCode: 3},
    updateStatus: null, updateProgress: null
  };
  const categories = {
    all: 'Semua', apk: 'APK', video: 'Video', photo: 'Foto',
    audio: 'Audio', archive: 'Arsip', doc: 'Dokumen', other: 'Lainnya'
  };
  const releases = [
    {ver: '1.2 (Build 3)', date: '26 Nov 2026', items: [
      'Pratinjau media lengkap: video (poster & putar otomatis), audio, foto (EXIF + putar 90 derajat), PDF, info APK terpasang, dokumen DOCX/ODT/EPUB, dan teks.',
      'Tindakan langsung di pratinjau: Pilih Hapus, Lindungi, Bagikan, dan navigasi Sebelumnya/Berikutnya.',
      'Rincian kategori penyimpanan, folder paling boros, filter umur berkas, opsi urutkan, deteksi file sementara, dan penghapus folder kosong.',
      'Pemilihan otomatis salinan duplikat ekstra, ikon aplikasi asli, tema Terang dan Gelap, serta menu Tentang dengan pembaruan GitHub.'
    ]},
    {ver: '1.1 (Build 2)', date: '26 Nov 2026', items: [
      'Pratinjau bawaan untuk foto, video, audio, PDF, teks, dan isi arsip ZIP/APK.',
      'Pemeriksa duplikat SHA-256, perlindungan berkas penting, dan thumbnail daftar.'
    ]},
    {ver: '1.0 (Build 1)', date: '25 Nov 2026', items: [
      'Pemindaian penyimpanan bersama, pelacak installer APK, riwayat pembersihan, dan daftar ukuran aplikasi.'
    ]}
  ];

  const numbers = new Intl.NumberFormat('id-ID', {maximumFractionDigits: 1});
  const count = n => Number(n || 0).toLocaleString('id-ID');
  const escape = value => String(value ?? '').replace(/[&<>"']/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  })[c]);

  function sizeParts(n) {
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    let v = Math.max(0, Number(n) || 0), i = 0;
    while (v >= 1000 && i < units.length - 1) { v /= 1000; i++; }
    return [numbers.format(v), units[i]];
  }
  const size = bytes => sizeParts(bytes).join(' ');
  const date = ms => new Date(ms).toLocaleString('id-ID', {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit'
  });
  const icon = (key, n = 22) => `<span aria-hidden="true" data-icon="${key}" data-size="${n}"></span>`;
  const tile = key => `<span class="icon-tile ${key}">${icon(key)}</span>`;

  function fileTile(f) {
    if (f.kind !== 'photo' && f.kind !== 'video') return tile(f.kind);
    const src = isDemo
      ? '../../../../demo-media/' + (f.kind === 'photo' ? 'contoh.jpg' : 'bingkai.jpg')
      : 'mini/' + state.summary.revision + '/' + f.id;
    return `<span class="icon-tile thumb ${f.kind}">${icon(f.kind)}<img alt="" loading="lazy" decoding="async" src="${src}"></span>`;
  }

  function appTile(a) {
    if (isDemo) return tile('apps');
    return `<span class="icon-tile thumb app-icon-tile">${icon('apps')}<img alt="" loading="lazy" decoding="async" src="appicon/${encodeURIComponent(a.pkg)}"></span>`;
  }

  document.addEventListener('load', e => {
    if (e.target.matches?.('.thumb img')) {
      e.target.classList.add('ready');
      e.target.parentElement?.classList.add('loaded');
    }
  }, true);

  const actionButton = (label, action, cls = 'secondary-btn', glyph = '') =>
    `<button type="button" class="${cls}" data-action="${action}">${glyph ? icon(glyph, 18) : ''}${label}</button>`;
  const iconButton = (key, label, action) =>
    `<button type="button" class="icon-btn" aria-label="${label}" title="${label}" data-action="${action}">${icon(key)}</button>`;
  const head = (title, button = '') => `<div class="page-head"><h1>${title}</h1>${button}</div>`;

  function send(command, args = {}) {
    if (isDemo) window.LegaDemo(command, args);
    else window.LegaAndroid.send(command, JSON.stringify(args));
  }

  let toastTimer, searchTimer, returnFocus, modalHandler, activeFile, reviewing = false;
  function message(text) {
    clearTimeout(toastTimer);
    $('toast').textContent = text;
    toastTimer = setTimeout(() => { $('toast').textContent = ''; }, 4500);
  }
  function announce(text) { $('announcer').textContent = text; }

  function applyTheme(next) {
    state.theme = next === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', state.theme);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', state.theme === 'dark' ? '#121a15' : '#f6f6ef');
    const toggle = $('theme-toggle');
    if (toggle) {
      const toDark = state.theme !== 'dark';
      toggle.setAttribute('aria-label', toDark ? 'Aktifkan mode gelap' : 'Aktifkan mode terang');
      toggle.setAttribute('title', toDark ? 'Mode gelap' : 'Mode terang');
      toggle.innerHTML = icon(toDark ? 'moon' : 'sun', 20);
      LegaIcons.decorate(toggle);
    }
    LegaIcons.decorate(document.querySelector('header'));
    LegaIcons.decorate($('nav'));
    LegaIcons.decorate($('screen'));
  }

  function modal(title, body, buttons = '', handler = null) {
    activeFile = null;
    if ($('modal-wrap').hidden) returnFocus = document.activeElement;
    modalHandler = handler;
    $('modal').innerHTML = `<div class="dialog-head"><h2 id="modal-title">${escape(title)}</h2>${iconButton('close', 'Tutup', 'dismiss')}</div>${body}${buttons ? '<div class="dialog-actions">' + buttons + '</div>' : ''}`;
    $('modal-wrap').hidden = false;
    document.body.style.overflow = 'hidden';
    LegaIcons.decorate($('modal'));
    $('modal').focus();
  }

  function closeModal() {
    if ($('modal-wrap').hidden) return false;
    $('modal-wrap').hidden = true;
    document.body.style.overflow = '';
    modalHandler = null;
    activeFile = null;
    reviewing = false;
    $('modal').textContent = '';
    if (returnFocus && returnFocus.isConnected) returnFocus.focus({preventScroll: true});
    else $('screen').focus({preventScroll: true});
    return true;
  }

  function route(title, sub, key, act) {
    return `<button type="button" class="route" data-action="${act}">${tile(key)}<span class="row-copy"><strong>${escape(title)}</strong><small>${escape(sub)}</small></span><span class="end">${icon('chevron', 18)}</span></button>`;
  }

  function hero() {
    const c = state.device?.capacity;
    const [value, unit] = c ? sizeParts(c.free) : ['...', ''];
    const usedFraction = c?.total ? 1 - c.free / c.total : 0;
    const ticks = Array.from({length: 36}, (_, i) => i < Math.round(36 * usedFraction) ? '<i></i>' : '<i class="free"></i>').join('');
    return `<div class="hero"><div class="hero-main"><div><p class="hero-label">Ruang tersedia</p><div class="capacity">${value}<small>${unit}</small></div></div>
      <canvas class="hero-art" id="disk" aria-hidden="true" width="150" height="118"></canvas></div><div class="meter" aria-hidden="true">${ticks}</div>
      <div class="hero-foot"><span>${c ? size(c.total - c.free) + ' terpakai' : 'Membaca kapasitas...'}</span><span>${c ? size(c.total) + ' total' : ''}</span></div></div>`;
  }

  function scanLabel() {
    if (state.scanning) return 'Memindai berkas...';
    return state.summary ? 'Pindai ulang berkas' : 'Pindai berkas';
  }
  function scanButton() {
    return `<button type="button" class="primary scan-button ${state.scanning ? 'scan-active' : ''}" data-action="scan" ${state.scanning || state.removing ? 'disabled' : ''}>${icon('scan', 21)}${scanLabel()}</button>`;
  }
  function scanNote() {
    if (state.scanning) return state.scannedCount ? count(state.scannedCount) + ' berkas ditemukan...' : 'Memeriksa penyimpanan bersama...';
    if (state.summary) return 'Pemindaian terakhir ' + date(state.summary.time) + (state.summary.skipped ? '. ' + count(state.summary.skipped) + ' lokasi gagal dibaca.' : '.');
    return isDemo ? 'Simulasi dengan berkas contoh. Berkas Anda tetap aman.' : 'Pindai penyimpanan bersama di perangkat ini.';
  }

  function categoryBreakdownSection(s) {
    if (!s?.categories?.length || !s.bytes) return '';
    const bar = s.categories.map(c => {
      const pct = Math.max(2, Math.round((c.bytes / s.bytes) * 1000) / 10);
      return `<span class="cat-${c.kind}" style="flex:${pct}" title="${escape(categories[c.kind] || c.kind)}"></span>`;
    }).join('');
    const rows = s.categories.map(c => {
      const pct = Math.round((c.bytes / s.bytes) * 100);
      return `<button type="button" class="cat-row" data-cat-jump="${c.kind}">
        <span class="cat-dot cat-${c.kind}" aria-hidden="true"></span>
        <span class="row-copy"><strong>${escape(categories[c.kind] || c.kind)}</strong><small>${count(c.count)} berkas · ${pct}%</small></span>
        <span class="bytes">${size(c.bytes)}</span></button>`;
    }).join('');
    return `<section class="section"><div class="section-head"><h2>Rincian kategori</h2><span class="muted">${size(s.bytes)}</span></div>
      <div class="cat-bar" aria-hidden="true">${bar}</div><div class="group">${rows}</div></section>`;
  }

  function foldersSection(s) {
    if (!s?.folders?.length) return '';
    const previewFolders = s.folders.slice(0, 5);
    const rows = previewFolders.map(fd => {
      const title = fd.path === '(root)' ? 'Penyimpanan utama (root)' : fd.path;
      return `<button type="button" class="cat-row" data-folder-jump="${escape(fd.path)}">${tile('folder')}
        <span class="row-copy"><strong>${escape(title)}</strong><small>${count(fd.count)} berkas</small></span>
        <span class="bytes">${size(fd.bytes)}</span></button>`;
    }).join('');
    return `<section class="section"><div class="section-head"><h2>Folder paling boros</h2>${s.folders.length > 5 ? actionButton('Lihat semua', 'allFolders', 'link-btn') : ''}</div>
      <div class="group">${rows}</div></section>`;
  }

  function home() {
    const s = state.summary;
    const junkNote = s
      ? count(s.junkCount || 0) + ' file sementara · ' + count(s.emptyDirs || 0) + ' folder kosong'
      : 'File .tmp, .log, 0 byte, dan folder kosong';
    return head('Penyimpanan', iconButton('history', 'Riwayat pembersihan', 'history')) +
      `<div class="home-grid"><div>${hero()}<div class="scan-panel">${scanButton()}<p class="scan-foot">${icon('phone', 15)}<span id="scan-note">${escape(scanNote())}</span></p></div></div>
      <section class="section"><div class="section-head"><h2>Telusuri penyimpanan</h2></div><div class="group">
      ${route('Berkas terbesar', s ? count(s.count) + ' berkas · ' + size(s.bytes) : 'Video, foto, dokumen, dan berkas lain', 'rank', 'browse')}
      ${route('Installer APK', s ? count(s.apks) + ' installer · ' + size(s.apkBytes) : 'Paket instalasi yang tersimpan', 'apk', 'apks')}
      ${route('Berkas duplikat', state.dup ? count(state.dup.groups) + ' grup isi identik' : 'Bandingkan isi berkas yang sama besar', 'layers', 'copies')}
      ${route('File sementara & kosong', junkNote, 'broom', 'junkView')}
      ${route('Aplikasi terpasang', state.apps ? count(state.apps.rows.length) + ' aplikasi pengguna' : 'Ukuran aplikasi dan cache', 'apps', 'installed')}</div></section></div>` +
      (s && !state.scanning ? categoryBreakdownSection(s) + foldersSection(s) : '') +
      (s?.top?.length && !state.scanning ? `<section class="section"><div class="section-head"><h2>Berkas teratas</h2>${actionButton('Lihat semua', 'browse', 'link-btn')}</div>
        <div class="group">${s.top.map(f => `<div class="file-row"><button type="button" class="thumb-btn" data-quick-preview="${f.id}" aria-label="Pratinjau cepat ${escape(f.name)}">${fileTile(f)}</button><button type="button" class="file-info" data-top="${f.id}"><span class="row-copy"><strong>${escape(f.name)}</strong><small>${escape(f.path)}</small></span><span class="bytes">${size(f.bytes)}</span></button></div>`).join('')}</div></section>` : '');
  }

  const searchBox = (id, label, value) =>
    `<label class="searchbox">${icon('search', 20)}<input type="search" id="${id}" aria-label="${label}" placeholder="${label}" value="${escape(value)}" autocomplete="off"></label>`;

  function empty(title, sub, buttons = '') {
    return `<div class="empty"><h3>${escape(title)}</h3><p>${escape(sub)}</p>${buttons}</div>`;
  }

  function filesView() {
    let body;
    if (!state.summary || state.scanning) {
      const title = state.scanning ? 'Memindai penyimpanan...' : 'Belum ada hasil pemindaian';
      body = empty(title, state.scanning ? scanNote() : 'Pindai berkas di penyimpanan internal untuk melihat daftar dan pratinjau.', state.scanning ? '' : scanButton());
    } else {
      const folderChip = state.folder
        ? `<div class="active-chip-row"><button type="button" class="active-chip" data-action="clearFolder">${icon('folder', 16)}<span>Folder: ${escape(state.folder === '(root)' ? 'Penyimpanan utama' : state.folder)}</span>${icon('close', 15)}</button></div>`
        : '';
      body = searchBox('file-search', 'Cari nama atau folder', state.query) + folderChip +
        `<div class="filters" aria-label="Jenis berkas">${Object.entries(categories).map(([k, v]) => `<button type="button" class="filter" data-kind="${k}" aria-pressed="${k === state.kind}">${v}</button>`).join('')}</div>
        <div class="file-tools">
          <label>Tampilkan<select id="scope"><option value="all">Semua berkas</option><option value="duplicates">Duplikat</option><option value="locked">Dilindungi</option><option value="junk">Sementara & 0 B</option></select></label>
          <label>Urutkan<select id="sort-by"><option value="size_desc">Terbesar dahulu</option><option value="size_asc">Terkecil dahulu</option><option value="date_desc">Terbaru diubah</option><option value="date_asc">Terlama diubah</option><option value="name_asc">Nama A-Z</option></select></label>
          <label>Ukuran min.<select id="min-size"><option value="0">Semua ukuran</option><option value="10000000">10 MB</option><option value="100000000">100 MB</option><option value="1000000000">1 GB</option></select></label>
          <label>Umur berkas<select id="older-days"><option value="0">Semua waktu</option><option value="30">&gt; 30 hari</option><option value="90">&gt; 3 bulan</option><option value="180">&gt; 6 bulan</option><option value="365">&gt; 1 tahun</option></select></label>
        </div>
        ${state.scope === 'duplicates' ? dupPanel() : ''}${state.scope === 'junk' ? junkPanel() : ''}
        ${state.scope === 'duplicates' && !state.dup ? '' : '<div id="file-results"></div>'}`;
    }
    return head(state.kind === 'apk' ? 'Installer APK' : 'Berkas', iconButton('refresh', 'Pindai ulang', 'scan')) + body;
  }

  function dupPanel() {
    if (state.dupWorking) {
      return `<div class="notice"><h3>Memeriksa isi berkas...</h3><p id="dup-progress">${count(state.dupCount)} kandidat diperiksa.</p>${actionButton('Batalkan pemeriksaan', 'cancelDuplicates')}</div>`;
    }
    if (state.dup) {
      const smartBtns = state.dup.groups > 0
        ? `<div class="notice-actions">${actionButton('Pilih salinan ekstra (sisakan terbaru)', 'smartDupNewest', 'primary')}${actionButton('Sisakan terlama', 'smartDupOldest', 'secondary-btn')}</div>`
        : '';
      return `<div class="notice"><h3>${count(state.dup.groups)} grup duplikat</h3><p>${size(state.dup.bytes)} salinan tambahan. Sisakan satu berkas dari setiap grup.${state.dup.skipped ? ' ' + count(state.dup.skipped) + ' kandidat gagal dibaca.' : ''}</p>${smartBtns}</div>`;
    }
    return `<div class="notice"><h3>Cari berkas dengan isi identik</h3><p>Lega membandingkan SHA-256 berkas yang ukurannya sama. Video besar dapat memerlukan waktu lebih lama.</p>${actionButton('Periksa duplikat', 'findDuplicates', 'primary')}</div>`;
  }

  function junkPanel() {
    const emptyCount = state.summary?.emptyDirs || 0;
    return `<div class="notice"><h3>Kandidat file sementara, log, &amp; kosong (0 B)</h3>
      <p>Daftar di bawah berisi berkas .tmp, .log, .bak, .crdownload, .part, dan berkas kosong 0 byte. Tetap pratinjau sebelum menghapus. ${emptyCount ? 'Ditemukan juga ' + count(emptyCount) + ' folder kosong.' : ''}</p>
      ${emptyCount ? `<div class="notice-actions">${actionButton('Lihat ' + count(emptyCount) + ' folder kosong', 'viewEmptyDirs', 'secondary-btn', 'folder')}</div>` : ''}</div>`;
  }

  function fileRow(f) {
    const folder = f.path.includes('/') ? f.path.slice(0, f.path.lastIndexOf('/')) : 'Penyimpanan bersama';
    const prefix = (f.locked ? 'Dilindungi · ' : '') + (f.group ? 'Grup ' + f.group + ' · ' : '');
    return `<div class="file-row">
      <button type="button" class="thumb-btn" data-quick-preview="${f.id}" aria-label="Pratinjau ${escape(f.name)}" title="Ketuk untuk pratinjau">${fileTile(f)}</button>
      <button type="button" class="file-info" data-file="${f.id}" aria-label="Detail ${escape(f.name)}"><span class="row-copy"><strong>${escape(f.name)}</strong><small>${escape(prefix + folder)}</small></span><span class="bytes">${size(f.bytes)}</span></button>
      <label class="check"><input type="checkbox" data-select="${f.id}" aria-label="Pilih ${escape(f.name)}" ${f.locked ? 'disabled' : ''} ${state.selected.has(f.id) ? 'checked' : ''}></label>
    </div>`;
  }

  function paintFiles() {
    if (!$('file-results')) return;
    const list = state.rows.length
      ? `<div class="group">${state.rows.map(fileRow).join('')}</div>`
      : empty('Tidak ada berkas yang cocok', state.query || state.folder ? 'Coba ubah kata kunci, folder, atau filter.' : 'Pilih jenis atau ukuran berkas lain.');
    const sortLabels = {
      size_desc: 'Terbesar dahulu', size_asc: 'Terkecil dahulu',
      date_desc: 'Terbaru dahulu', date_asc: 'Terlama dahulu', name_asc: 'Nama A-Z'
    };
    $('file-results').innerHTML = `<div class="result-count"><span>${count(state.total)} berkas · ketuk ikon untuk pratinjau cepat</span><span>${sortLabels[state.sort] || ''}</span></div>${list}${state.total > state.rows.length ? actionButton('Tampilkan 50 lagi', 'more', 'secondary-btn more') : ''}`;
    LegaIcons.decorate($('file-results'));
  }

  function page(append = false) {
    if (!$('file-results')) return;
    state.offset = append ? state.rows.length : 0;
    send('page', {
      kind: state.kind, query: state.query.trim(), folder: state.folder,
      scope: state.scope, sort: state.sort, min: state.min,
      olderDays: state.olderDays, offset: state.offset, token: ++state.token
    });
  }

  function appsView() {
    let body;
    if (state.appBusy || !state.apps) {
      body = state.appError
        ? empty('Daftar belum tersedia', 'Coba baca kembali aplikasi pengguna.', actionButton('Coba lagi', 'refreshApps'))
        : empty('Membaca aplikasi...', 'Lega menghitung ukuran aplikasi pengguna yang memiliki ikon peluncur.');
    } else {
      const access = state.apps.usage;
      const totalAppBytes = state.apps.rows.reduce((n, a) => n + a.bytes, 0);
      const note = access
        ? 'Total terukur ' + size(totalAppBytes) + ' pada ' + count(state.apps.rows.length) + ' aplikasi (termasuk data dan cache).'
        : 'Urutan memakai ukuran paket APK (' + size(totalAppBytes) + '). Aktifkan akses penggunaan untuk melihat ukuran data dan cache.';
      body = `<div class="notice"><h3>${access ? 'Aplikasi, data, & cache' : 'Ukuran paket aplikasi'}</h3><p>${note}</p>${access ? '' : actionButton('Hitung beserta data', 'usage')}</div>` +
        searchBox('app-search', 'Cari nama atau paket aplikasi', state.appQuery) +
        `<div class="file-tools"><label>Urutkan<select id="app-sort"><option value="size_desc">Total terbesar</option><option value="cache_desc">Cache terbesar</option><option value="name_asc">Nama A-Z</option></select></label>
        <label>Filter<select id="app-filter"><option value="all">Semua aplikasi</option><option value="heavy_cache">Cache &ge; 50 MB</option></select></label></div>
        <div id="app-results"></div>`;
    }
    return head('Aplikasi terpasang', iconButton('refresh', 'Muat ulang aplikasi', 'refreshApps')) + body;
  }

  function paintApps() {
    if (!$('app-results') || !state.apps) return;
    let rows = state.apps.rows.filter(a => (a.name + ' ' + a.pkg).toLowerCase().includes(state.appQuery.toLowerCase().trim()));
    if (state.appFilter === 'heavy_cache') rows = rows.filter(a => a.cache >= 50 * 1000 * 1000);
    rows = [...rows];
    if (state.appSort === 'cache_desc') rows.sort((a, b) => b.cache - a.cache || b.bytes - a.bytes);
    else if (state.appSort === 'name_asc') rows.sort((a, b) => a.name.localeCompare(b.name));
    else rows.sort((a, b) => b.bytes - a.bytes);

    $('app-results').innerHTML = `<div class="result-count"><span>${count(rows.length)} aplikasi pengguna</span><span>${state.appSort === 'name_asc' ? 'Abjad' : 'Terbesar dahulu'}</span></div>` +
      (rows.length
        ? `<div class="group">${rows.map(a => `<button type="button" class="app-row" data-pkg="${escape(a.pkg)}">${appTile(a)}<span class="row-copy"><strong>${escape(a.name)}</strong><small>${a.version ? 'v' + escape(a.version) + ' · ' : ''}${a.full ? 'Cache ' + size(a.cache) : 'Paket APK'}</small></span><span class="bytes">${size(a.bytes)}</span><span class="end">${icon('chevron', 16)}</span></button>`).join('')}</div>`
        : empty('Tidak ada aplikasi yang cocok', state.appFilter === 'heavy_cache' && !state.apps.usage ? 'Aktifkan akses penggunaan terlebih dahulu untuk membaca ukuran cache.' : 'Daftar mencakup aplikasi pengguna dengan ikon peluncur.'));
    LegaIcons.decorate($('app-results'));
  }

  function aboutView() {
    const dev = state.device || {};
    const cfg = state.updateConfig || {};
    const up = state.updateStatus;
    const prog = state.updateProgress;
    const verName = dev.versionName || cfg.versionName || '1.2';
    const verCode = dev.versionCode || cfg.versionCode || 3;
    const pkg = dev.packageName || 'id.lega.storage';

    let updateBody = '';
    if (prog && prog.percent < 100) {
      updateBody = `<p class="muted">Mengunduh pembaruan dari GitHub...</p>
        <div class="progress-track"><div class="progress-fill" style="width:${prog.percent}%"></div></div>
        <p class="muted">${prog.total > 0 ? size(prog.downloaded) + ' / ' + size(prog.total) + ' (' + prog.percent + '%)' : size(prog.downloaded)}</p>
        <div class="inline-actions">${actionButton('Batalkan unduhan', 'cancelUpdate', 'secondary-btn')}</div>`;
    } else if (up) {
      const cls = up.state === 'error' || up.state === 'incompatible' ? 'status-err' : '';
      updateBody = `<p class="${cls}">${escape(up.message)}</p>`;
      if (up.state === 'available') {
        updateBody += `<dl class="details">
          <div><dt>Versi tersedia</dt><dd>v${escape(up.latestVersion)}${up.latestCode ? ' (Build ' + up.latestCode + ')' : ''}</dd></div>
          ${up.releasedAt ? `<div><dt>Tanggal rilis</dt><dd>${escape(up.releasedAt)}</dd></div>` : ''}
          ${up.source ? `<div><dt>Sumber</dt><dd>${escape(up.source)}</dd></div>` : ''}
        </dl>`;
        if (up.changelog) {
          updateBody += `<p class="muted">Catatan pembaruan:</p><pre class="muted" style="white-space:pre-wrap;font:inherit;margin:6px 0 0">${escape(up.changelog)}</pre>`;
        }
        updateBody += `<div class="inline-actions">${actionButton('Unduh & pasang APK', 'downloadUpdate', 'primary', 'download')}</div>`;
      }
    } else {
      updateBody = `<p class="muted">${cfg.configured ? 'Tekan tombol di bawah untuk memeriksa rilis terbaru dari repositori GitHub Anda.' : 'Atur repositori GitHub (username/nama-repo) untuk mengaktifkan pembaruan otomatis.'}</p>`;
    }

    const accessText = dev.access ? 'Aktif' : 'Belum diaktifkan';
    const usageText = dev.usage ? 'Aktif' : 'Belum diaktifkan';
    const installText = dev.canInstall ? 'Diizinkan' : 'Ditanyakan saat pasang pembaruan';

    return head('Tentang Lega', iconButton('settings', 'Atur sumber GitHub', 'configRepo')) +
      `<section class="card">
        <div class="about-head">
          <div class="about-logo">${icon('layers', 28)}</div>
          <div>
            <h2>Lega</h2>
            <span class="version-tag">Versi ${escape(verName)} (Build ${escape(verCode)})</span>
          </div>
        </div>
        <p class="muted">Alat pemindai penyimpanan bersama dan pratinjau media lokal untuk Android 11 ke atas. Dirancang agar pengguna dapat memeriksa isi foto, video, audio, dokumen, hingga installer APK sebelum memutuskan untuk menghapusnya.</p>
      </section>

      <section class="card">
        <div class="section-head"><h2>Pembaruan via GitHub</h2></div>
        <dl class="details">
          <div><dt>Repositori sumber</dt><dd>${cfg.configured ? escape(cfg.repo + ' (' + cfg.branch + ')') : 'Belum dikonfigurasi'}</dd></div>
          <div><dt>Pengecekan terakhir</dt><dd>${up?.checkedAt || cfg.lastCheck ? date(up?.checkedAt || cfg.lastCheck) : 'Belum pernah diperiksa'}</dd></div>
        </dl>
        ${updateBody}
        <div class="inline-actions">
          <button type="button" class="primary" data-action="checkUpdate" ${up?.state === 'checking' || (prog && prog.percent < 100) ? 'disabled' : ''}>${icon('refresh', 18)}${up?.state === 'checking' ? 'Memeriksa...' : 'Periksa pembaruan'}</button>
          ${actionButton('Atur sumber GitHub', 'configRepo', 'secondary-btn', 'settings')}
          ${actionButton('Panduan GitHub Desktop', 'githubGuide', 'secondary-btn')}
          ${cfg.configured ? actionButton('Buka repo', 'openRepo', 'secondary-btn') : ''}
        </div>
      </section>

      <section class="card">
        <div class="section-head"><h2>Pengembang &amp; Tim</h2></div>
        <dl class="details">
          <div><dt>Developer</dt><dd>Kris Dwi Antara</dd></div>
          <div><dt>Tim</dt><dd>Sanepo Media</dd></div>
          <div><dt>ID Paket</dt><dd>${escape(pkg)}</dd></div>
          <div><dt>Arsitektur privasi</dt><dd>Pemindaian 100% luring di perangkat. WebView dibatasi tanpa akses jaringan (connect-src 'none'). Koneksi internet hanya digunakan oleh modul pembaruan ke domain resmi GitHub saat diminta pengguna.</dd></div>
        </dl>
        <div class="inline-actions">
          ${actionButton('Catatan rilis', 'changelog', 'secondary-btn')}
          ${state.history.length ? actionButton('Ekspor riwayat bersih', 'exportHistory', 'secondary-btn', 'share') : ''}
        </div>
      </section>

      <section class="card">
        <div class="section-head"><h2>Lingkungan Perangkat &amp; Izin</h2></div>
        <dl class="details">
          <div><dt>Perangkat</dt><dd>${escape(dev.model || 'Perangkat Android')} · Android ${escape(dev.androidVersion || '-')} (API ${escape(dev.sdkInt || '-')})</dd></div>
          <div><dt>Izin akses semua file</dt><dd>${accessText}</dd></div>
          <div><dt>Izin statistik penggunaan</dt><dd>${usageText}</dd></div>
          <div><dt>Izin pasang pembaruan APK</dt><dd>${installText}</dd></div>
        </dl>
        <div class="inline-actions">
          ${!dev.access ? actionButton('Atur izin berkas', 'fileAccessSettings', 'secondary-btn') : ''}
          ${!dev.usage ? actionButton('Atur akses penggunaan', 'usage', 'secondary-btn') : ''}
        </div>
      </section>`;
  }

  function selection() {
    const visible = state.tab === 'files' && state.selected.size > 0 && !state.scanning;
    $('selection').hidden = !visible;
    document.body.classList.toggle('selecting', visible);
    if (!visible) return;
    const bytes = [...state.selected.values()].reduce((n, f) => n + f.bytes, 0);
    $('selection').innerHTML = `<div><strong>${count(state.selected.size)} dipilih</strong><small>${size(bytes)} total</small></div>
      <div class="sel-actions">${actionButton('Bersihkan', 'clearSelected', 'secondary-btn')}${actionButton(state.removing ? 'Menghapus...' : 'Tinjau pilihan', 'remove', 'danger', 'trash')}</div>`;
    LegaIcons.decorate($('selection'));
  }

  function render() {
    $('screen').innerHTML = state.tab === 'home' ? home()
      : state.tab === 'files' ? filesView()
      : state.tab === 'apps' ? appsView()
      : aboutView();

    document.querySelectorAll('[data-tab]').forEach(el => {
      if (el.dataset.tab === state.tab) el.setAttribute('aria-current', 'page');
      else el.removeAttribute('aria-current');
    });
    LegaIcons.decorate();
    if ($('disk')) LegaIcons.disk($('disk'));

    if (state.tab === 'files') {
      if ($('scope')) {
        $('scope').value = state.scope;
        $('sort-by').value = state.sort;
        $('min-size').value = String(state.min);
        $('older-days').value = String(state.olderDays);
      }
      page();
    }
    if (state.tab === 'apps') {
      if ($('app-sort')) {
        $('app-sort').value = state.appSort;
        $('app-filter').value = state.appFilter;
      }
      paintApps();
    }
    selection();
  }

  function navigate(tab, kind, scope = 'all', folder = '') {
    closeModal();
    clearTimeout(searchTimer);
    if (kind) {
      state.kind = kind;
      state.query = '';
      state.scope = scope;
      state.folder = folder;
      state.min = 0;
      state.olderDays = 0;
    }
    state.tab = tab;
    state.token++;
    render();
    window.scrollTo(0, 0);
    $('screen').focus({preventScroll: true});
    if (tab === 'apps' && !state.apps && !state.appBusy) send('apps');
  }

  function selectFile(f, checked) {
    if (checked && f.locked) { message('Berkas ini dilindungi.'); return false; }
    if (checked && state.selected.size >= 100) { message('Tinjau maksimal 100 berkas sekaligus.'); return false; }
    if (checked) state.selected.set(f.id, f);
    else state.selected.delete(f.id);
    selection();
    return true;
  }

  function details(pairs) {
    return `<dl class="details">${pairs.map(([k, v]) => `<div><dt>${escape(k)}</dt><dd>${escape(v)}</dd></div>`).join('')}</dl>`;
  }

  function triggerPreview(file, queueIds = null) {
    if (!file || !state.summary) return;
    const queue = queueIds && queueIds.length ? queueIds : state.rows.map(r => r.id);
    send('preview', {
      id: file.id,
      revision: state.summary.revision,
      selected: [...state.selected.keys()],
      queue: queue.slice(0, 500)
    });
  }

  function showFile(f, fromReview = false) {
    reviewing = fromReview;
    const info = [
      ['Lokasi', f.path],
      ['Ukuran', size(f.bytes)],
      ['Jenis', categories[f.kind] || 'Lainnya'],
      ['Terakhir diubah', date(f.modified)]
    ];
    if (f.group) info.push(['Duplikat', 'Grup ' + f.group]);
    const actionsRow = `<div class="inline-actions">
      ${actionButton('Buka pratinjau', 'preview', 'primary', 'eye')}
      ${actionButton('Bagikan', 'shareFile', 'secondary-btn', 'share')}
      ${actionButton(f.locked ? 'Lepas perlindungan' : 'Lindungi berkas', 'protect', 'secondary-btn', 'lock')}
    </div>`;
    modal(f.name, actionsRow + details(info) +
      (f.locked ? '<p class="muted">Berkas ini dilindungi dari penghapusan di Lega.</p>' : ''),
      (fromReview ? actionButton('Kembali ke pilihan', 'review') : '') +
      (f.locked ? '' : actionButton(state.selected.has(f.id) ? 'Batalkan pilihan' : 'Pilih hapus', 'modalAction', 'secondary-btn')),
      () => {
        selectFile(f, !state.selected.has(f.id));
        closeModal();
        if (fromReview && state.selected.size) review();
        if (state.tab === 'home') navigate('files', 'all');
        else paintFiles();
      });
    activeFile = f;
  }

  function review() {
    if (!state.selected.size) { closeModal(); return; }
    const rows = [...state.selected.values()];
    const bytes = rows.reduce((sum, f) => sum + f.bytes, 0);
    modal('Tinjau pilihan',
      `<p class="muted">${count(rows.length)} berkas · ${size(bytes)}. Ketuk ikon untuk pratinjau cepat atau nama berkas untuk detail.</p>
      <div class="group review-list">${rows.map(f => `<div class="file-row"><button type="button" class="thumb-btn" data-review-preview="${f.id}" aria-label="Pratinjau ${escape(f.name)}">${fileTile(f)}</button><button type="button" class="file-info" data-review-id="${f.id}"><span class="row-copy"><strong>${escape(f.name)}</strong><small>${escape(f.path)}</small></span><span class="bytes">${size(f.bytes)}</span></button></div>`).join('')}</div>`,
      actionButton('Kembali', 'dismiss') + actionButton('Lanjut ke konfirmasi', 'confirmRemoval', 'danger'));
  }

  function showApp(a) {
    const info = [
      ['Nama paket', a.pkg],
      ['Versi', a.version ? 'v' + a.version : '-'],
      [a.full ? 'Aplikasi' : 'Ukuran paket APK', size(a.code)]
    ];
    if (a.full) info.push(['Data termasuk cache', size(a.data)], ['Cache di dalam data', size(a.cache)], ['Total', size(a.bytes)]);
    modal(a.name, details(info) + '<p class="muted">Kelola penyimpanan, bersihkan cache, atau copot aplikasi melalui info aplikasi Android.</p>',
      actionButton('Buka info aplikasi', 'modalAction', 'primary'), () => { closeModal(); send('details', {pkg: a.pkg}); });
  }

  function showHistory() {
    const rows = state.history.map(r => `<div class="log-row"><div><strong>${count(r.count)} berkas dihapus</strong>
      <small class="muted">${date(r.time)}${r.failed ? ' · ' + count(r.failed) + ' gagal' : ''}</small></div><span class="bytes">${size(r.bytes)}</span></div>`).join('');
    modal('Riwayat pembersihan',
      rows ? `<div class="log">${rows}</div>` : empty('Belum ada pembersihan', 'Setelah Anda menghapus berkas, jumlah dan ukurannya muncul di sini.'),
      rows ? actionButton('Bagikan ringkasan', 'exportHistory', 'secondary-btn', 'share') + actionButton('Tutup', 'dismiss', 'primary') : '');
  }

  function showAllFolders() {
    const folders = state.summary?.folders || [];
    const list = folders.map(fd => {
      const title = fd.path === '(root)' ? 'Penyimpanan utama (root)' : fd.path;
      return `<button type="button" class="cat-row" data-folder-jump="${escape(fd.path)}">${tile('folder')}
        <span class="row-copy"><strong>${escape(title)}</strong><small>${count(fd.count)} berkas</small></span>
        <span class="bytes">${size(fd.bytes)}</span></button>`;
    }).join('');
    modal('20 folder paling boros', `<p class="muted">Ketuk folder untuk menelusuri seluruh berkas di dalamnya.</p><div class="group review-list">${list}</div>`,
      actionButton('Tutup', 'dismiss', 'primary'));
  }

  function showRepoConfigModal() {
    const cfg = state.updateConfig || {};
    modal('Atur sumber pembaruan GitHub',
      `<p class="muted">Masukkan repositori GitHub tempat Anda mengunggah APK dan berkas <code>update.json</code> melalui GitHub Desktop.</p>
      <label class="form-field"><span>Repositori (username/nama-repo)</span><input type="text" id="repo-input" placeholder="contoh: krisdwiantara/Lega" value="${escape(cfg.repo || '')}" autocomplete="off"></label>
      <label class="form-field"><span>Cabang (branch)</span><input type="text" id="branch-input" placeholder="main" value="${escape(cfg.branch || 'main')}" autocomplete="off"></label>`,
      actionButton('Batal', 'dismiss') + actionButton('Simpan sumber', 'modalAction', 'primary'),
      () => {
        const repo = $('repo-input')?.value || '';
        const branch = $('branch-input')?.value || 'main';
        closeModal();
        send('setUpdateRepo', {repo, branch});
      });
  }

  function showGitHubGuide() {
    modal('Panduan update via GitHub Desktop',
      `<p class="muted">Alur menerbitkan versi baru agar pengguna mendapat pembaruan otomatis di menu Tentang:</p>
      <ol class="changelog-list">
        <li>Salin APK baru (misal <code>Lega-v1.3.apk</code>) ke folder repositori lokal Anda.</li>
        <li>Buka berkas <code>update.json</code> di root repositori, lalu perbarui nilai <code>versionCode</code>, <code>versionName</code>, <code>apkFile</code>, dan <code>changelog</code>.</li>
        <li>Buka <strong>GitHub Desktop</strong>, periksa perubahan, lalu klik <strong>Commit to main</strong> dan <strong>Push origin</strong>.</li>
        <li>Di HP, buka menu <strong>Tentang &gt; Periksa pembaruan</strong>. Lega membaca <code>update.json</code> tersebut atau GitHub Releases bila tersedia.</li>
      </ol>`,
      actionButton('Tutup', 'dismiss', 'primary'));
  }

  function showChangelog() {
    const html = releases.map(r => `<div style="margin-top:12px"><h3>Versi ${escape(r.ver)} <span class="muted">(${escape(r.date)})</span></h3>
      <ul class="changelog-list">${r.items.map(i => `<li>${escape(i)}</li>`).join('')}</ul></div>`).join('');
    modal('Catatan rilis Lega', html, actionButton('Tutup', 'dismiss', 'primary'));
  }

  window.LegaDemoConfirm = (files, confirm) => modal('Hapus ' + count(files.length) + ' berkas contoh?',
    '<p>Simulasi hanya mengubah daftar contoh di halaman ini.</p>' + details(files.map(f => [size(f.bytes), f.path])),
    actionButton('Batal', 'dismiss') + actionButton('Hapus contoh', 'modalAction', 'danger'), () => { closeModal(); confirm(); });

  window.LegaDemoPreview = (f, queueIds = [f.id]) => {
    const dir = '../../../../demo-media/';
    const fromReview = reviewing;
    const idx = queueIds.indexOf(f.id);
    let content;
    if (f.kind === 'video') content = `<video class="demo-preview" controls playsinline preload="metadata" src="${dir}contoh.mp4"></video>`;
    else if (f.kind === 'audio') content = `<audio class="demo-preview" controls preload="metadata" src="${dir}contoh.wav"></audio>`;
    else if (f.kind === 'photo') content = `<img class="demo-preview" src="${dir}contoh.jpg" alt="Gambar pratinjau contoh">`;
    else if (f.kind === 'doc') content = `<img class="demo-preview" src="${dir}halaman.png" alt="Halaman contoh dokumen">`;
    else content = details(f.kind === 'apk'
      ? [['Paket contoh', 'id.contoh.editor (v2.1)'], ['Status', 'Belum terpasang'], ['Isi arsip', 'AndroidManifest.xml, classes.dex']]
      : [['Isi arsip contoh', 'rancangan.pdf (2,1 MB), anggaran.csv (140 KB)']]);

    const navBar = queueIds.length > 1
      ? `<div class="inline-actions">
          <button type="button" class="secondary-btn" data-demo-step="-1" ${idx <= 0 ? 'disabled' : ''}>Sebelumnya</button>
          <span class="muted">${idx + 1} dari ${queueIds.length}</span>
          <button type="button" class="secondary-btn" data-demo-step="1" ${idx + 1 >= queueIds.length ? 'disabled' : ''}>Berikutnya</button>
        </div>` : '';

    const triageBar = `<div class="inline-actions">
      <button type="button" class="secondary-btn" data-demo-protect="${f.id}">${f.locked ? 'Lepas perlindungan' : 'Lindungi'}</button>
      <button type="button" class="${state.selected.has(f.id) ? 'danger' : 'primary'}" data-demo-select="${f.id}" ${f.locked ? 'disabled' : ''}>${f.locked ? 'Terkunci' : state.selected.has(f.id) ? 'Dipilih hapus' : 'Pilih hapus'}</button>
    </div>`;

    modal(f.name, content + triageBar + navBar + '<p class="muted" style="margin-top:8px">Media contoh untuk simulasi browser. APK Android memutar &amp; menampilkan berkas nyata di perangkat Anda.</p>',
      actionButton('Kembali ke detail', 'modalAction', 'primary'), () => showFile(f, fromReview));
    activeFile = f;
    activeFile._demoQueue = queueIds;
  };

  function back() {
    if (closeModal()) return;
    if (state.tab === 'files' && state.selected.size) { state.selected.clear(); paintFiles(); selection(); return; }
    if (state.tab !== 'home') navigate('home');
    else send('exit');
  }

  document.addEventListener('click', e => {
    if (e.target === $('modal-wrap')) { closeModal(); return; }
    const b = e.target.closest('button');
    if (!b) return;
    if (b.dataset.tab) { navigate(b.dataset.tab); return; }
    if (b.dataset.kind) {
      state.kind = b.dataset.kind;
      document.querySelector('h1').textContent = state.kind === 'apk' ? 'Installer APK' : 'Berkas';
      document.querySelectorAll('[data-kind]').forEach(k => k.setAttribute('aria-pressed', String(k === b)));
      page();
      return;
    }
    if (b.dataset.catJump) { navigate('files', b.dataset.catJump, 'all', ''); return; }
    if (b.dataset.folderJump) { navigate('files', 'all', 'all', b.dataset.folderJump); return; }
    if (b.hasAttribute('data-quick-preview')) {
      const id = Number(b.dataset.quickPreview);
      const f = state.tab === 'home' ? state.summary?.top.find(x => x.id === id) : state.rows.find(x => x.id === id);
      if (f) triggerPreview(f, state.tab === 'home' ? state.summary.top.map(t => t.id) : null);
      return;
    }
    if (b.hasAttribute('data-review-preview')) {
      const f = state.selected.get(Number(b.dataset.reviewPreview));
      if (f) { reviewing = true; triggerPreview(f, [...state.selected.keys()]); }
      return;
    }
    if (b.hasAttribute('data-file')) { const f = state.rows.find(f => f.id === Number(b.dataset.file)); if (f) showFile(f); return; }
    if (b.hasAttribute('data-review-id')) { const f = state.selected.get(Number(b.dataset.reviewId)); if (f) showFile(f, true); return; }
    if (b.hasAttribute('data-top')) { const f = state.summary?.top.find(f => f.id === Number(b.dataset.top)); if (f) showFile(f); return; }
    if (b.dataset.pkg) { const a = state.apps.rows.find(a => a.pkg === b.dataset.pkg); if (a) showApp(a); return; }
    if (b.hasAttribute('data-demo-step') && activeFile) {
      const q = activeFile._demoQueue || [activeFile.id];
      const nextId = q[q.indexOf(activeFile.id) + Number(b.dataset.demoStep)];
      if (nextId !== undefined) send('preview', {id: nextId, revision: state.summary.revision, queue: q});
      return;
    }
    if (b.hasAttribute('data-demo-protect') && activeFile) {
      const q = activeFile._demoQueue || [activeFile.id];
      send('protect', {id: activeFile.id, revision: state.summary.revision, locked: !activeFile.locked});
      setTimeout(() => send('preview', {id: activeFile.id, revision: state.summary.revision, queue: q}), 10);
      return;
    }
    if (b.hasAttribute('data-demo-select') && activeFile) {
      const q = activeFile._demoQueue || [activeFile.id];
      selectFile(activeFile, !state.selected.has(activeFile.id));
      paintFiles();
      window.LegaDemoPreview(activeFile, q);
      return;
    }

    switch (b.dataset.action) {
      case 'toggleTheme': send('setTheme', {theme: state.theme === 'dark' ? 'light' : 'dark'}); break;
      case 'history': showHistory(); break;
      case 'allFolders': showAllFolders(); break;
      case 'clearFolder': state.folder = ''; render(); break;
      case 'scan': if (!state.scanning && !state.removing) send('scan'); break;
      case 'browse': navigate('files', 'all', 'all', ''); break;
      case 'apks': navigate('files', 'apk', 'all', ''); break;
      case 'copies': navigate('files', 'all', 'duplicates', ''); break;
      case 'junkView': navigate('files', 'all', 'junk', ''); break;
      case 'findDuplicates': if (state.summary) send('duplicates', {revision: state.summary.revision}); break;
      case 'cancelDuplicates': send('cancelDuplicates'); break;
      case 'smartDupNewest': if (state.summary) send('smartDupSelect', {revision: state.summary.revision, policy: 'newest'}); break;
      case 'smartDupOldest': if (state.summary) send('smartDupSelect', {revision: state.summary.revision, policy: 'oldest'}); break;
      case 'viewEmptyDirs': if (state.summary) send('emptyDirs', {revision: state.summary.revision}); break;
      case 'removeEmptyDirs': if (state.summary) { closeModal(); send('removeEmptyDirs', {revision: state.summary.revision}); } break;
      case 'installed': navigate('apps'); break;
      case 'refreshApps': if (!state.appBusy) send('apps'); break;
      case 'usage': send('usage'); break;
      case 'fileAccessSettings': send('fileAccessSettings'); break;
      case 'more': page(true); break;
      case 'clearSelected': state.selected.clear(); paintFiles(); selection(); break;
      case 'remove': case 'review': review(); break;
      case 'confirmRemoval':
        if (!state.removing && state.summary && state.selected.size) {
          closeModal();
          send('remove', {ids: [...state.selected.keys()], revision: state.summary.revision});
        }
        break;
      case 'preview':
        if (activeFile && state.summary) {
          const q = reviewing ? [...state.selected.keys()] : state.rows.map(r => r.id);
          triggerPreview(activeFile, q);
        }
        break;
      case 'shareFile':
        if (activeFile && state.summary) send('share', {id: activeFile.id, revision: state.summary.revision});
        break;
      case 'protect':
        if (activeFile && state.summary) send('protect', {id: activeFile.id, revision: state.summary.revision, locked: !activeFile.locked});
        break;
      case 'exportHistory': send('exportHistory'); break;
      case 'checkUpdate': send('checkUpdate'); break;
      case 'downloadUpdate':
        if (state.updateStatus?.apkUrl) send('downloadUpdate', {apkUrl: state.updateStatus.apkUrl, sha256: state.updateStatus.sha256 || ''});
        break;
      case 'cancelUpdate': send('cancelUpdate'); break;
      case 'configRepo': showRepoConfigModal(); break;
      case 'githubGuide': showGitHubGuide(); break;
      case 'changelog': showChangelog(); break;
      case 'openRepo':
        if (state.updateConfig?.repo) send('openUrl', {url: 'https://github.com/' + state.updateConfig.repo});
        break;
      case 'dismiss': closeModal(); break;
      case 'modalAction': if (modalHandler) modalHandler(); break;
    }
  });

  document.addEventListener('change', e => {
    if (e.target.id === 'scope') { state.scope = e.target.value; render(); return; }
    if (e.target.id === 'sort-by') { state.sort = e.target.value; page(); return; }
    if (e.target.id === 'min-size') { state.min = Number(e.target.value); page(); return; }
    if (e.target.id === 'older-days') { state.olderDays = Number(e.target.value); page(); return; }
    if (e.target.id === 'app-sort') { state.appSort = e.target.value; paintApps(); return; }
    if (e.target.id === 'app-filter') { state.appFilter = e.target.value; paintApps(); return; }
    if (!e.target.matches('[data-select]')) return;
    const f = state.rows.find(f => f.id === Number(e.target.dataset.select));
    if (f && !selectFile(f, e.target.checked)) e.target.checked = false;
  });

  document.addEventListener('input', e => {
    if (e.target.id === 'file-search') {
      state.query = e.target.value; state.token++; clearTimeout(searchTimer);
      searchTimer = setTimeout(() => page(), 160);
    } else if (e.target.id === 'app-search') {
      state.appQuery = e.target.value; paintApps();
    }
  });

  document.addEventListener('keydown', e => {
    if (e.key === 'Escape') { e.preventDefault(); back(); }
    if (e.key === 'Tab' && !$('modal-wrap').hidden) {
      const items = $('modal').querySelectorAll('button:not(:disabled),input');
      if (!items.length) return;
      const first = items[0], last = items[items.length - 1];
      if (e.shiftKey && (document.activeElement === first || document.activeElement === $('modal'))) {
        e.preventDefault(); last.focus();
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault(); first.focus();
      }
    }
  });

  window.LegaEvent = (type, d) => {
    switch (type) {
      case 'theme':
        applyTheme(d.theme);
        break;
      case 'device': {
        const prior = state.device;
        state.device = d;
        $('device-name').textContent = d.model;
        if (state.tab === 'home' && (!prior || prior.capacity.free !== d.capacity.free || prior.capacity.total !== d.capacity.total)) render();
        else if (state.tab === 'about') render();
        break;
      }
      case 'scanning':
        state.scannedCount = d.count;
        if (!state.scanning) {
          if (activeFile || reviewing) closeModal();
          state.scanning = true; state.dup = null; state.dupWorking = false; state.selected.clear();
          if (state.tab !== 'apps' && state.tab !== 'about') render();
        }
        if ($('scan-note')) $('scan-note').textContent = scanNote();
        break;
      case 'summary':
        state.summary = d; state.scanning = false; state.dup = null; state.dupWorking = false;
        state.selected.clear(); state.rows = [];
        if (state.tab !== 'apps' && state.tab !== 'about') render();
        announce('Pemindaian selesai. ' + count(d.count) + ' berkas ditemukan.');
        break;
      case 'reset':
        closeModal(); state.summary = null; state.dup = null; state.dupWorking = false;
        state.rows = []; state.selected.clear(); state.scanning = false;
        render();
        break;
      case 'protected':
        if (d.revision !== state.summary?.revision) break;
        for (const f of [...state.rows, ...(state.summary.top || []), ...state.selected.values()]) {
          if (f.id === d.id) f.locked = d.locked;
        }
        if (d.locked) state.selected.delete(d.id);
        if (activeFile?.id === d.id) { activeFile.locked = d.locked; showFile(activeFile, reviewing); }
        selection(); page();
        if (!activeFile) message(d.locked ? 'Berkas dilindungi.' : 'Perlindungan dilepas.');
        break;
      case 'previewSelect':
        if (d.revision !== state.summary?.revision || !d.file) break;
        if (d.selected && !d.file.locked) state.selected.set(d.file.id, d.file);
        else state.selected.delete(d.file.id);
        selection();
        if (state.tab === 'files') paintFiles();
        break;
      case 'dupWorking':
        if (d.revision !== state.summary?.revision || state.scanning) break;
        state.dupCount = d.count;
        if (!state.dupWorking) { state.dupWorking = true; if (state.tab === 'files') render(); }
        if ($('dup-progress')) $('dup-progress').textContent = count(d.count) + ' kandidat diperiksa.';
        break;
      case 'dupDone':
        if (d.revision !== state.summary?.revision || state.scanning) break;
        state.dupWorking = false; state.dup = d;
        if (state.tab === 'files' || state.tab === 'home') render();
        break;
      case 'dupCancelled':
        state.dupWorking = false;
        if (state.tab === 'files') render();
        break;
      case 'smartDupResult':
        if (d.revision !== state.summary?.revision) break;
        state.selected.clear();
        for (const f of d.rows || []) state.selected.set(f.id, f);
        selection(); paintFiles();
        message(d.rows?.length
          ? count(d.rows.length) + ' salinan ekstra dipilih' + (d.totalExtras > 100 ? ' (maks. 100 dari ' + count(d.totalExtras) + ').' : '.')
          : 'Tidak ada salinan ekstra yang dapat dipilih.');
        break;
      case 'emptyDirs':
        if (d.revision !== state.summary?.revision) break;
        modal('Folder kosong (' + count(d.total) + ')',
          d.dirs?.length
            ? `<p class="muted">Menampilkan ${count(d.dirs.length)} dari ${count(d.total)} folder yang benar-benar kosong (tanpa file tersembunyi).</p><div class="log review-list">${d.dirs.map(p => `<div class="log-row"><span class="break">${escape(p)}</span></div>`).join('')}</div>`
            : empty('Tidak ada folder kosong', 'Semua folder pada penyimpanan bersama memiliki isi.'),
          d.dirs?.length ? actionButton('Tutup', 'dismiss') + actionButton('Hapus folder kosong', 'removeEmptyDirs', 'danger') : '');
        break;
      case 'page':
        if (d.token !== state.token || d.revision !== state.summary?.revision || state.tab !== 'files') break;
        state.rows = state.offset ? state.rows.concat(d.rows) : d.rows;
        state.total = d.total;
        paintFiles();
        break;
      case 'loadingApps': state.appBusy = true; state.appError = false; if (state.tab === 'apps') render(); break;
      case 'apps': state.apps = d; state.appBusy = false; state.appError = false; if (state.tab === 'apps' || state.tab === 'home') render(); break;
      case 'appsError': state.apps = null; state.appBusy = false; state.appError = true; if (state.tab === 'apps') render(); break;
      case 'removing': state.removing = true; selection(); break;
      case 'removed':
        state.removing = false; state.selected.clear(); selection();
        modal('Hasil pembersihan',
          details([['Berkas berhasil dihapus', count(d.result.count)], ['Ukuran berkas terhapus', size(d.result.bytes)]]) +
          (d.failedNames.length ? '<h3>Berkas yang gagal dihapus</h3><ul>' + d.failedNames.map(n => '<li>' + escape(n) + '</li>').join('') + '</ul><p class="muted">Berkas mungkin sudah berubah, hilang, atau tidak bisa ditulis.</p>' : ''),
          actionButton('Selesai', 'dismiss', 'primary'));
        break;
      case 'history': state.history = d; break;
      case 'updateConfig':
        state.updateConfig = d;
        if (state.tab === 'about') render();
        break;
      case 'updateStatus':
        state.updateStatus = d;
        state.updateProgress = null;
        if (state.tab === 'about') render();
        else if (d.state === 'available') message(d.message);
        break;
      case 'updateProgress':
        state.updateProgress = d;
        if (state.tab === 'about') render();
        break;
      case 'message': message(d.text); break;
      case 'back': back(); break;
    }
  };

  render();
  send('init');
})();
