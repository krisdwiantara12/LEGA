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
  let savedView = 'list';
  try { savedView = localStorage.getItem('lega-view-mode') === 'grid' ? 'grid' : 'list'; } catch (_) { }

  const state = {
    tab: 'home', theme: 'light', viewMode: savedView,
    prefs: {
      lang: 'id', langSetting: 'auto', themeSetting: 'light',
      quarantineMode: true, autoCheckUpdate: true, lowSpaceAlert: false, notificationsAllowed: true
    },
    device: null, summary: null, scanning: false, scannedCount: 0,
    quarantine: {items: [], count: 0, bytes: 0, keepDays: 7},
    lastQuarantineKeys: [], recChecked: new Set(), recRows: [],
    apps: null, appBusy: false, appError: false, appSort: 'size_desc', appFilter: 'all',
    history: [], kind: 'all', query: '', folder: '', source: 'all', sort: 'size_desc', olderDays: 0,
    appQuery: '', token: 0, offset: 0, total: 0, rows: [], selected: new Map(), removing: false,
    scope: 'all', min: 0, dup: null, dupWorking: false, dupCount: 0,
    updateConfig: {
      repo: 'krisdwiantara12/LEGA', branch: 'main', defaultRepo: 'krisdwiantara12/LEGA',
      configured: true, lastCheck: 0, versionName: '1.4', versionCode: 5, hasPendingApk: false
    },
    updateStatus: null, updateProgress: null
  };

  const I18N = {
    id: {
      appTitle: 'Lega · Penyimpanan', navHome: 'Ringkasan', navFiles: 'Berkas', navApps: 'Aplikasi', navAbout: 'Tentang',
      storageTitle: 'Penyimpanan', freeSpace: 'Ruang tersedia', used: 'terpakai', total: 'total',
      readingCap: 'Membaca kapasitas...', scanBtn: 'Pindai berkas', rescanBtn: 'Pindai ulang berkas',
      scanningBtn: 'Memindai berkas...', scanProgress: 'berkas ditemukan...', scanChecking: 'Memeriksa penyimpanan bersama...',
      lastScan: 'Pemindaian terakhir', skippedLoc: 'lokasi gagal dibaca.',
      demoNote: 'Simulasi dengan berkas contoh. Berkas Anda tetap aman.', deviceNote: 'Pindai penyimpanan bersama di perangkat ini.',
      browseSection: 'Telusuri penyimpanan', largestFiles: 'Berkas terbesar', largestSub: 'Video, foto, dokumen, dan berkas lain',
      apkInstallers: 'Installer APK', apkSub: 'Paket instalasi yang tersimpan', dupFiles: 'Berkas duplikat',
      dupSub: 'Bandingkan isi berkas yang sama besar', tempEmpty: 'File sementara & kosong',
      tempEmptySub: 'File .tmp, .log, 0 byte, dan folder kosong', quarantineTitle: 'Karantina lokal',
      quarantineEmptySub: 'Simpan sementara 7 hari sebelum hapus permanen',
      installedApps: 'Aplikasi terpasang', appsSub: 'Ukuran aplikasi dan cache',
      recTitle: 'Rekomendasi pembersihan aman', recBtn: 'Tinjau rincian',
      shortcutsSection: 'Pintas cepat', scWaSent: 'WhatsApp Terkirim', scWa: 'Media WhatsApp',
      scTg: 'Media Telegram', scShot: 'Screenshot', scRec: 'Rekam Layar',
      compSection: 'Proporsi ruang terpakai', compFiles: 'Berkas & media terpindai',
      compAppsFull: 'Aplikasi, data & cache', compAppsApk: 'Paket APK aplikasi',
      compSystem: 'Sistem & area privat', compNote: 'Area privat termasuk Android/data, Android/obb, serta partisi sistem Android.',
      catSection: 'Rincian kategori', folderSection: 'Folder paling boros', seeAll: 'Lihat semua',
      topFiles: 'Berkas teratas', filesTitle: 'Berkas', noScanTitle: 'Belum ada hasil pemindaian',
      scanningTitle: 'Memindai penyimpanan...', noScanDesc: 'Pindai berkas di penyimpanan internal untuk melihat daftar dan pratinjau.',
      searchPlaceholder: 'Cari nama atau folder', scopeLbl: 'Tampilkan', scopeAll: 'Semua berkas',
      scopeDup: 'Duplikat', scopeLocked: 'Dilindungi', scopeJunk: 'Sementara & 0 B', scopeApkInst: 'APK sudah terpasang',
      sortLbl: 'Urutkan', sortSizeDesc: 'Terbesar dahulu', sortSizeAsc: 'Terkecil dahulu',
      sortDateDesc: 'Terbaru diubah', sortDateAsc: 'Terlama diubah', sortNameAsc: 'Nama A-Z',
      minLbl: 'Ukuran min.', minAll: 'Semua ukuran', ageLbl: 'Umur berkas', ageAll: 'Semua waktu',
      age30: '> 30 hari', age90: '> 3 bulan', age180: '> 6 bulan', age365: '> 1 tahun',
      selectVisible: 'Pilih tampil (maks. 100)', selectedCount: 'dipilih', clearSel: 'Batal pilih',
      reviewSelSafe: 'Tinjau & karantina', reviewSelDel: 'Tinjau & hapus', removing: 'Memproses...', showMore: 'Tampilkan 50 lagi',
      noMatchTitle: 'Tidak ada berkas yang cocok', noMatchQuery: 'Coba ubah kata kunci, folder, atau filter.',
      noMatchDefault: 'Pilih jenis atau ukuran berkas lain.', tapPreviewHint: 'ketuk ikon untuk pratinjau',
      appsTitle: 'Aplikasi terpasang', appsLoadingTitle: 'Membaca aplikasi...',
      appsLoadingDesc: 'Lega menghitung ukuran aplikasi pengguna yang memiliki ikon peluncur.',
      appsErrTitle: 'Daftar belum tersedia', appsErrDesc: 'Coba baca kembali aplikasi pengguna.', retry: 'Coba lagi',
      appSearchPlaceholder: 'Cari nama atau paket aplikasi', appFilterLbl: 'Filter', appFilterAll: 'Semua aplikasi',
      appFilterCache: 'Cache >= 50 MB', sortCacheDesc: 'Cache terbesar',
      aboutTitle: 'Tentang Lega', aboutDesc: 'Alat pemindai penyimpanan bersama dan pratinjau media lokal untuk Android 11 ke atas. Dirancang agar pengguna memeriksa isi foto, video, audio, dokumen, hingga installer APK dengan jelas sebelum memindahkannya ke karantina.',
      githubCardTitle: 'Pembaruan via GitHub', sourceRepo: 'Repositori sumber', lastChecked: 'Pengecekan terakhir',
      neverChecked: 'Belum pernah diperiksa', notConfigured: 'Belum dikonfigurasi',
      checkUpdateBtn: 'Periksa pembaruan', checkingBtn: 'Memeriksa...', downloadInstallBtn: 'Unduh & pasang APK',
      installPendingBtn: 'Pasang APK terunduh', cancelDownloadBtn: 'Batalkan unduhan',
      repoSettingsBtn: 'Atur sumber GitHub', guideBtn: 'Panduan GitHub', openRepoBtn: 'Buka repo',
      prefsTitle: 'Preferensi & pemeliharaan', langLbl: 'Bahasa aplikasi', langDesc: 'Otomatis mengikuti bahasa perangkat atau pilih manual.',
      themeLbl: 'Tema tampilan', themeDesc: 'Otomatis ikuti sistem Android, Terang, atau Gelap.',
      themeAuto: 'Otomatis', themeLight: 'Terang', themeDark: 'Gelap',
      langAuto: 'Otomatis', qModeLbl: 'Karantina sebelum hapus (7 hari)',
      qModeDesc: 'Berkas yang dipilih dipindah aman ke .LegaKarantina agar dapat ditinjau atau dipulihkan kembali.',
      manageQBtn: 'Kelola karantina', autoUpdLbl: 'Cek pembaruan otomatis',
      autoUpdDesc: 'Periksa update GitHub secara ringan maksimal sekali setiap 24 jam saat membuka aplikasi.',
      lowSpaceLbl: 'Pengingat ruang hampir penuh',
      lowSpaceDesc: 'Kirim notifikasi berkala bila ruang tersisa kurang dari 10% atau di bawah 2 GB.',
      devTeamTitle: 'Pengembang & Tim', devLbl: 'Developer', teamLbl: 'Tim', pkgLbl: 'ID Paket',
      privacyLbl: 'Arsitektur privasi',
      privacyDesc: 'Pemindaian 100% luring di perangkat. WebView dibatasi tanpa akses jaringan (connect-src \'none\'). Koneksi internet hanya digunakan modul pembaruan ke domain resmi GitHub.',
      changelogBtn: 'Catatan rilis', exportHistoryBtn: 'Ekspor riwayat',
      envTitle: 'Lingkungan Perangkat & Izin', deviceLbl: 'Perangkat', fileAccessLbl: 'Izin akses semua file',
      usageAccessLbl: 'Izin statistik penggunaan', installAccessLbl: 'Izin pasang pembaruan APK',
      notifAccessLbl: 'Izin notifikasi pengingat', active: 'Aktif', inactive: 'Belum diaktifkan',
      allowed: 'Diizinkan', askOnInstall: 'Ditanyakan saat pasang pembaruan',
      setFileAccess: 'Atur izin berkas', setUsageAccess: 'Atur akses penggunaan',
      updateBannerTitle: 'Pembaruan tersedia', updateNow: 'Perbarui sekarang', openUpdate: 'Detail',
      lowSpaceTitle: 'Ruang penyimpanan menipis', lowSpaceSub: 'Sisa ruang perangkat di bawah batas aman. Periksa berkas besar atau duplikat.',
      on: 'Aktif', off: 'Mati', close: 'Tutup', back: 'Kembali', cancel: 'Batal',
      openPreview: 'Pratinjau', share: 'Bagikan', copyPath: 'Salin lokasi',
      protect: 'Lindungi', unprotect: 'Lepas', selectRemove: 'Pilih hapus',
      deselect: 'Batal pilih', restore: 'Pulihkan', restoreAll: 'Pulihkan semua',
      emptyTrash: 'Kosongkan permanen', undoLast: 'Urungkan barusan'
    },
    en: {
      appTitle: 'Lega · Storage', navHome: 'Overview', navFiles: 'Files', navApps: 'Apps', navAbout: 'About',
      storageTitle: 'Storage', freeSpace: 'Available space', used: 'used', total: 'total',
      readingCap: 'Reading capacity...', scanBtn: 'Scan files', rescanBtn: 'Rescan files',
      scanningBtn: 'Scanning files...', scanProgress: 'files found...', scanChecking: 'Inspecting shared storage...',
      lastScan: 'Last scan', skippedLoc: 'locations unreadable.',
      demoNote: 'Browser simulation with sample files. Your real files stay untouched.', deviceNote: 'Scan shared storage on this device.',
      browseSection: 'Browse storage', largestFiles: 'Largest files', largestSub: 'Videos, photos, documents, and more',
      apkInstallers: 'APK installers', apkSub: 'Saved installer packages', dupFiles: 'Duplicate files',
      dupSub: 'Compare identical file contents', tempEmpty: 'Temp & empty files',
      tempEmptySub: '.tmp, .log, 0-byte files, and empty folders', quarantineTitle: 'Local quarantine',
      quarantineEmptySub: 'Hold files safely for 7 days before permanent removal',
      installedApps: 'Installed apps', appsSub: 'App and cache sizes',
      recTitle: 'Safe cleanup recommendations', recBtn: 'Review details',
      shortcutsSection: 'Quick shortcuts', scWaSent: 'WhatsApp Sent', scWa: 'WhatsApp Media',
      scTg: 'Telegram Media', scShot: 'Screenshots', scRec: 'Screen Record',
      compSection: 'Storage composition', compFiles: 'Scanned files & media',
      compAppsFull: 'Apps, data & cache', compAppsApk: 'App APK packages',
      compSystem: 'System & private data', compNote: 'Private areas include Android/data, Android/obb, and Android system partitions.',
      catSection: 'Category breakdown', folderSection: 'Largest folders', seeAll: 'See all',
      topFiles: 'Top files', filesTitle: 'Files', noScanTitle: 'No scan results yet',
      scanningTitle: 'Scanning storage...', noScanDesc: 'Scan internal shared storage to list files and preview media.',
      searchPlaceholder: 'Search name or folder', scopeLbl: 'Show', scopeAll: 'All files',
      scopeDup: 'Duplicates', scopeLocked: 'Protected', scopeJunk: 'Temp & 0 B', scopeApkInst: 'Installed APKs',
      sortLbl: 'Sort by', sortSizeDesc: 'Largest first', sortSizeAsc: 'Smallest first',
      sortDateDesc: 'Newest modified', sortDateAsc: 'Oldest modified', sortNameAsc: 'Name A-Z',
      minLbl: 'Min. size', minAll: 'Any size', ageLbl: 'File age', ageAll: 'Any time',
      age30: '> 30 days', age90: '> 3 months', age180: '> 6 months', age365: '> 1 year',
      selectVisible: 'Select shown (max 100)', selectedCount: 'selected', clearSel: 'Clear',
      reviewSelSafe: 'Review & quarantine', reviewSelDel: 'Review & delete', removing: 'Processing...', showMore: 'Show 50 more',
      noMatchTitle: 'No matching files', noMatchQuery: 'Try another keyword, folder, or filter.',
      noMatchDefault: 'Try another file type or size filter.', tapPreviewHint: 'tap icon to preview',
      appsTitle: 'Installed apps', appsLoadingTitle: 'Loading apps...',
      appsLoadingDesc: 'Lega measures user apps that provide a launcher icon.',
      appsErrTitle: 'List unavailable', appsErrDesc: 'Try loading user applications again.', retry: 'Try again',
      appSearchPlaceholder: 'Search app or package name', appFilterLbl: 'Filter', appFilterAll: 'All apps',
      appFilterCache: 'Cache >= 50 MB', sortCacheDesc: 'Largest cache',
      aboutTitle: 'About Lega', aboutDesc: 'Offline shared-storage analyzer and media preview utility for Android 11+. Built so you always inspect photos, videos, audio, documents, and APK installers before moving them to quarantine.',
      githubCardTitle: 'Updates via GitHub', sourceRepo: 'Source repository', lastChecked: 'Last checked',
      neverChecked: 'Never checked', notConfigured: 'Not configured',
      checkUpdateBtn: 'Check updates', checkingBtn: 'Checking...', downloadInstallBtn: 'Download & install APK',
      installPendingBtn: 'Install downloaded APK', cancelDownloadBtn: 'Cancel download',
      repoSettingsBtn: 'GitHub source', guideBtn: 'GitHub guide', openRepoBtn: 'Open repo',
      prefsTitle: 'Preferences & maintenance', langLbl: 'App language', langDesc: 'Follow device language automatically or pick manually.',
      themeLbl: 'Display theme', themeDesc: 'Follow Android system, Light, or Dark.',
      themeAuto: 'Auto', themeLight: 'Light', themeDark: 'Dark',
      langAuto: 'Auto', qModeLbl: 'Quarantine before delete (7 days)',
      qModeDesc: 'Move removed files safely to .LegaKarantina so mistakes can be reviewed or restored.',
      manageQBtn: 'Manage quarantine', autoUpdLbl: 'Auto-check updates',
      autoUpdDesc: 'Silently check GitHub at most once every 24 hours on launch.',
      lowSpaceLbl: 'Low-storage reminder',
      lowSpaceDesc: 'Send periodic notifications when free space drops below 10% or 2 GB.',
      devTeamTitle: 'Developer & Team', devLbl: 'Developer', teamLbl: 'Team', pkgLbl: 'Package ID',
      privacyLbl: 'Privacy architecture',
      privacyDesc: '100% offline scanning on device. WebView blocks network calls (connect-src \'none\'). Internet is used only by the native updater against official GitHub domains.',
      changelogBtn: 'Release notes', exportHistoryBtn: 'Export history',
      envTitle: 'Device & Permissions', deviceLbl: 'Device', fileAccessLbl: 'All files access',
      usageAccessLbl: 'Usage stats access', installAccessLbl: 'Install updates permission',
      notifAccessLbl: 'Reminder notifications', active: 'Active', inactive: 'Not granted',
      allowed: 'Allowed', askOnInstall: 'Prompted on update install',
      setFileAccess: 'Manage file access', setUsageAccess: 'Manage usage access',
      updateBannerTitle: 'Update available', updateNow: 'Update now', openUpdate: 'Details',
      lowSpaceTitle: 'Storage running low', lowSpaceSub: 'Available space is below safe threshold. Check large files or duplicates.',
      on: 'On', off: 'Off', close: 'Close', back: 'Back', cancel: 'Cancel',
      openPreview: 'Preview', share: 'Share', copyPath: 'Copy path',
      protect: 'Protect', unprotect: 'Unprotect', selectRemove: 'Select',
      deselect: 'Deselect', restore: 'Restore', restoreAll: 'Restore all',
      emptyTrash: 'Empty permanently', undoLast: 'Undo just moved'
    }
  };

  const tr = key => (I18N[state.prefs.lang] || I18N.id)[key] || I18N.id[key] || key;
  const bi = (idText, enText) => state.prefs.lang === 'en' ? enText : idText;
  const countWord = (n, idWord, enOne, enMany) => count(n) + ' ' + (state.prefs.lang === 'en' ? (Number(n) === 1 ? enOne : enMany) : idWord);

  const categories = () => ({
    all: bi('Semua', 'All'), apk: 'APK', video: 'Video', photo: bi('Foto', 'Photos'),
    audio: 'Audio', archive: bi('Arsip', 'Archives'), doc: bi('Dokumen', 'Docs'), other: bi('Lainnya', 'Other')
  });

  const releases = [
    {ver: '1.4 (Build 5)', date: '27 Nov 2026',
      id: [
        'Tampilan standar internasional berbasis ikon vektor selaras (Daftar & Grid Galeri Foto/Video, bar kontrol Pratinjau ringkas, mode layar penuh, serta geser kiri/kanan).',
        'Rekomendasi Pembersihan Aman dan penanda status APK Sudah Terpasang agar selalu jelas berkas mana yang dipilih beserta alasannya sebelum dipindah.',
        'Pratinjau langsung berkas di dalam Karantina, tombol Urungkan barusan 1 ketukan, pemulihan langsung ke daftar berkas, serta konfirmasi eksplisit saat hapus permanen satuan.',
        'Opsi tema Otomatis ikuti sistem, grid Pintas Cepat 2 kolom, total cache terukur di tab Aplikasi, serta verifikasi tanda tangan APK pembaruan otomatis.'
      ],
      en: [
        'International icon-led UI with Gallery Grid/List switcher, compact Preview toolbar with fullscreen tap and swipe navigation.',
        'Safe Cleanup Recommendations modal and Installed APK status badges showing exact file paths and reasons before any removal.',
        'In-quarantine file preview, 1-tap Undo after quarantine, instant list restore, and explicit file-by-file permanent delete confirmation.',
        'System Auto theme option, 2-column Quick Shortcuts grid, total cache summary in Apps tab, and signature check for GitHub APK self-updates.'
      ]},
    {ver: '1.3 (Build 4)', date: '26 Nov 2026',
      id: [
        'Karantina lokal (.LegaKarantina) 7 hari dengan tombol Pulihkan dan Kosongkan permanen.',
        'Pembaruan indeks & daftar duplikat secara inkremental setelah menghapus berkas tanpa rescan penuh.',
        'Pintas cepat pembersihan (WhatsApp, Telegram, Screenshot, Rekam Layar), proporsi ruang terpakai, dan AndroidX Media3 ExoPlayer.'
      ],
      en: [
        '7-day local quarantine (.LegaKarantina) with Restore and Empty permanently actions.',
        'Incremental index and duplicate pruning after file removal without full disk rescan.',
        'Quick cleanup shortcuts, storage composition breakdown, and AndroidX Media3 ExoPlayer preview.'
      ]},
    {ver: '1.2 (Build 3)', date: '26 Nov 2026',
      id: ['Pratinjau terpadu, rincian kategori, folder terboros, tema Terang/Gelap, dan menu Tentang dengan update GitHub.'],
      en: ['Unified media preview, category & folder insights, Light/Dark mode, and About page with GitHub updates.']},
    {ver: '1.1 (Build 2)', date: '26 Nov 2026',
      id: ['Pemeriksa duplikat SHA-256, perlindungan berkas, dan thumbnail daftar.'],
      en: ['SHA-256 duplicate finder, file protection, and list thumbnails.']},
    {ver: '1.0 (Build 1)', date: '25 Nov 2026',
      id: ['Pemindaian penyimpanan bersama, installer APK, riwayat pembersihan, dan daftar aplikasi.'],
      en: ['Shared storage scanner, APK installers, cleanup history, and app manager.']}
  ];

  const count = n => Number(n || 0).toLocaleString(state.prefs.lang === 'en' ? 'en-US' : 'id-ID');
  const formatNum = v => new Intl.NumberFormat(state.prefs.lang === 'en' ? 'en-US' : 'id-ID', {maximumFractionDigits: 1}).format(v);
  const escape = value => String(value ?? '').replace(/[&<>"']/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  })[c]);

  function sizeParts(n) {
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    let v = Math.max(0, Number(n) || 0), i = 0;
    while (v >= 1000 && i < units.length - 1) { v /= 1000; i++; }
    return [formatNum(v), units[i]];
  }
  const size = bytes => sizeParts(bytes).join(' ');
  const date = ms => new Date(ms).toLocaleString(state.prefs.lang === 'en' ? 'en-US' : 'id-ID', {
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
  const iconButton = (key, label, action, extraCls = '') =>
    `<button type="button" class="icon-btn ${extraCls}" aria-label="${escape(label)}" title="${escape(label)}" data-action="${action}">${icon(key)}</button>`;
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

  function updateChromeLabels() {
    document.documentElement.lang = state.prefs.lang;
    document.title = tr('appTitle');
    const navMap = {home: 'navHome', files: 'navFiles', apps: 'navApps', about: 'navAbout'};
    const hasUpdate = state.updateStatus?.state === 'available';
    document.querySelectorAll('[data-tab]').forEach(btn => {
      const lbl = btn.querySelector('.nav-lbl');
      if (lbl && navMap[btn.dataset.tab]) lbl.textContent = tr(navMap[btn.dataset.tab]);
      const oldDot = btn.querySelector('.nav-update-dot');
      if (btn.dataset.tab === 'about' && hasUpdate && !oldDot) {
        const dot = document.createElement('i');
        dot.className = 'nav-update-dot';
        dot.setAttribute('aria-hidden', 'true');
        btn.append(dot);
      } else if (oldDot && (!hasUpdate || btn.dataset.tab !== 'about')) {
        oldDot.remove();
      }
    });
  }

  function applyTheme(next) {
    state.theme = next === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', state.theme);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', state.theme === 'dark' ? '#121a15' : '#f6f6ef');
    const toggle = $('theme-toggle');
    if (toggle) {
      const toDark = state.theme !== 'dark';
      toggle.setAttribute('aria-label', toDark ? bi('Aktifkan mode gelap', 'Enable dark mode') : bi('Aktifkan mode terang', 'Enable light mode'));
      toggle.setAttribute('title', toDark ? bi('Mode gelap', 'Dark mode') : bi('Mode terang', 'Light mode'));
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
    $('modal').innerHTML = `<div class="dialog-head"><h2 id="modal-title">${escape(title)}</h2>${iconButton('close', tr('close'), 'dismiss')}</div>${body}${buttons ? '<div class="dialog-actions">' + buttons + '</div>' : ''}`;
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
    return `<div class="hero"><div class="hero-main"><div><p class="hero-label">${tr('freeSpace')}</p><div class="capacity">${value}<small>${unit}</small></div></div>
      <canvas class="hero-art" id="disk" aria-hidden="true" width="150" height="118"></canvas></div><div class="meter" aria-hidden="true">${ticks}</div>
      <div class="hero-foot"><span>${c ? size(c.total - c.free) + ' ' + tr('used') : tr('readingCap')}</span><span>${c ? size(c.total) + ' ' + tr('total') : ''}</span></div></div>`;
  }

  function scanLabel() {
    if (state.scanning) return tr('scanningBtn');
    return state.summary ? tr('rescanBtn') : tr('scanBtn');
  }
  function scanButton() {
    return `<button type="button" class="primary scan-button ${state.scanning ? 'scan-active' : ''}" data-action="scan" ${state.scanning || state.removing ? 'disabled' : ''}>${icon('scan', 21)}${scanLabel()}</button>`;
  }
  function scanNote() {
    if (state.scanning) return state.scannedCount ? count(state.scannedCount) + ' ' + tr('scanProgress') : tr('scanChecking');
    if (state.summary) return tr('lastScan') + ' ' + date(state.summary.time) + (state.summary.skipped ? '. ' + count(state.summary.skipped) + ' ' + tr('skippedLoc') : '.');
    return isDemo ? tr('demoNote') : tr('deviceNote');
  }

  function homeBanners() {
    let html = '';
    const up = state.updateStatus;
    if (up?.state === 'available') {
      html += `<div class="banner"><div class="banner-copy">${icon('download', 20)}<div><div class="banner-title">${tr('updateBannerTitle')}: v${escape(up.latestVersion)}</div><div class="banner-sub">${escape(up.message)}</div></div></div>
        <div class="banner-actions">${actionButton(tr('updateNow'), 'quickUpdate', 'primary', 'download')}${iconButton('info', tr('openUpdate'), 'goAbout')}</div></div>`;
    }
    if (state.device?.lowSpace) {
      html += `<div class="banner warn"><div class="banner-copy">${icon('alert', 20)}<div><div class="banner-title">${tr('lowSpaceTitle')}</div><div class="banner-sub">${tr('lowSpaceSub')}</div></div></div>${actionButton(tr('largestFiles'), 'browse', 'secondary-btn')}</div>`;
    }
    return html;
  }

  function recommendationCard(s) {
    if (!s?.recCount) return '';
    return `<section class="section"><div class="rec-card">
      <div class="rec-copy">${icon('shieldCheck', 22)}<div><strong>${tr('recTitle')}</strong>
        <small>${countWord(s.recCount, 'berkas aman ditinjau', 'file safe to review', 'files safe to review')} · ${size(s.recBytes)}</small></div></div>
      ${actionButton(tr('recBtn'), 'openRecommendations', 'primary', 'eye')}
    </div></section>`;
  }

  function compositionSection(s) {
    const cap = state.device?.capacity;
    if (!cap?.total || (!s && !state.apps)) return '';
    const filesBytes = s ? s.bytes : 0;
    const appsBytes = state.apps?.totalBytes || 0;
    const usedBytes = Math.max(0, cap.total - cap.free);
    const systemBytes = Math.max(0, usedBytes - filesBytes - appsBytes);
    const pct = n => Math.max(2, Math.round((n / cap.total) * 1000) / 10);

    return `<section class="section"><div class="section-head"><h2>${tr('compSection')}</h2><span class="muted">${size(cap.total)}</span></div>
      <div class="card">
        <div class="comp-bar" aria-hidden="true">
          ${filesBytes ? `<span class="comp-files" style="flex:${pct(filesBytes)}"></span>` : ''}
          ${appsBytes ? `<span class="comp-apps" style="flex:${pct(appsBytes)}"></span>` : ''}
          ${systemBytes ? `<span class="comp-system" style="flex:${pct(systemBytes)}"></span>` : ''}
          <span class="comp-free" style="flex:${pct(cap.free)}"></span>
        </div>
        <div class="comp-legend">
          <div class="comp-item"><span class="cat-dot comp-files"></span><div><strong>${s ? size(filesBytes) : bi('Belum dipindai', 'Not scanned')}</strong><span class="muted">${tr('compFiles')}</span></div></div>
          <div class="comp-item"><span class="cat-dot comp-apps"></span><div><strong>${state.apps ? size(appsBytes) : '...'}</strong><span class="muted">${state.apps?.usage ? tr('compAppsFull') : tr('compAppsApk')}</span></div></div>
          <div class="comp-item"><span class="cat-dot comp-system"></span><div><strong>${size(systemBytes)}</strong><span class="muted">${tr('compSystem')}</span></div></div>
          <div class="comp-item"><span class="cat-dot comp-free"></span><div><strong>${size(cap.free)}</strong><span class="muted">${tr('freeSpace')}</span></div></div>
        </div>
        <p class="muted" style="margin-top:10px;font-size:12px">${tr('compNote')}</p>
      </div></section>`;
  }

  function shortcutsSection(s) {
    const sc = s?.shortcuts;
    if (!sc) return '';
    const items = [
      ['wa_sent', tr('scWaSent'), 'chat', 'apk'],
      ['wa', tr('scWa'), 'chat', 'doc'],
      ['tg', tr('scTg'), 'chat', 'video'],
      ['screenshot', tr('scShot'), 'photo', 'photo'],
      ['screenrec', tr('scRec'), 'video', 'video']
    ].filter(([key]) => sc[key]?.count > 0);
    if (!items.length) return '';
    return `<section class="section"><div class="section-head"><h2>${tr('shortcutsSection')}</h2></div>
      <div class="shortcut-grid">${items.map(([key, label, ic, cls]) => `<button type="button" class="shortcut-card" data-source-jump="${key}"><span class="icon-tile ${cls}">${icon(ic, 19)}</span><span class="row-copy"><strong>${escape(label)}</strong><small>${count(sc[key].count)} · ${size(sc[key].bytes)}</small></span></button>`).join('')}</div></section>`;
  }

  function categoryBreakdownSection(s) {
    if (!s?.categories?.length || !s.bytes) return '';
    const cats = categories();
    const bar = s.categories.map(c => {
      const pct = Math.max(2, Math.round((c.bytes / s.bytes) * 1000) / 10);
      return `<span class="cat-${c.kind}" style="flex:${pct}" title="${escape(cats[c.kind] || c.kind)}"></span>`;
    }).join('');
    const chips = s.categories.map(c => {
      const pct = Math.round((c.bytes / s.bytes) * 100);
      return `<button type="button" class="cat-chip-card" data-cat-jump="${c.kind}">
        <span class="cat-dot cat-${c.kind}" aria-hidden="true"></span>
        <span class="row-copy"><strong>${escape(cats[c.kind] || c.kind)}</strong><small>${size(c.bytes)} · ${pct}%</small></span></button>`;
    }).join('');
    return `<section class="section"><div class="section-head"><h2>${tr('catSection')}</h2><span class="muted">${size(s.bytes)}</span></div>
      <div class="cat-bar" aria-hidden="true">${bar}</div><div class="cat-grid">${chips}</div></section>`;
  }

  function foldersSection(s) {
    if (!s?.folders?.length) return '';
    const previewFolders = s.folders.slice(0, 4);
    const rows = previewFolders.map(fd => {
      const title = fd.path === '(root)' ? bi('Penyimpanan utama (root)', 'Internal root') : fd.path;
      return `<button type="button" class="cat-row" data-folder-jump="${escape(fd.path)}">${tile('folder')}
        <span class="row-copy"><strong>${escape(title)}</strong><small>${countWord(fd.count, 'berkas', 'file', 'files')}</small></span>
        <span class="bytes">${size(fd.bytes)}</span></button>`;
    }).join('');
    return `<section class="section"><div class="section-head"><h2>${tr('folderSection')}</h2>${s.folders.length > 4 ? actionButton(tr('seeAll'), 'allFolders', 'link-btn') : ''}</div>
      <div class="group">${rows}</div></section>`;
  }

  function home() {
    const s = state.summary;
    const q = state.quarantine;
    const junkNote = s
      ? countWord(s.junkCount || 0, 'file sementara', 'temp file', 'temp files') + ' · ' + countWord(s.emptyDirs || 0, 'folder kosong', 'empty folder', 'empty folders')
      : tr('tempEmptySub');
    const qSub = q?.count
      ? countWord(q.count, 'berkas', 'file', 'files') + ' · ' + size(q.bytes) + ' (' + countWord(q.keepDays, 'hari', 'day', 'days') + ')'
      : tr('quarantineEmptySub');

    return head(tr('storageTitle'), iconButton('history', bi('Riwayat pembersihan', 'Cleanup history'), 'history')) +
      homeBanners() +
      `<div class="home-grid"><div>${hero()}<div class="scan-panel">${scanButton()}<p class="scan-foot">${icon('phone', 15)}<span id="scan-note">${escape(scanNote())}</span></p></div></div>
      <section class="section"><div class="section-head"><h2>${tr('browseSection')}</h2></div><div class="group">
      ${route(tr('largestFiles'), s ? countWord(s.count, 'berkas', 'file', 'files') + ' · ' + size(s.bytes) : tr('largestSub'), 'rank', 'browse')}
      ${route(tr('apkInstallers'), s ? countWord(s.apks, 'installer', 'installer', 'installers') + ' · ' + size(s.apkBytes) : tr('apkSub'), 'apk', 'apks')}
      ${route(tr('dupFiles'), state.dup ? countWord(state.dup.groups, 'grup identik', 'identical group', 'identical groups') : tr('dupSub'), 'layers', 'copies')}
      ${route(tr('tempEmpty'), junkNote, 'broom', 'junkView')}
      ${route(tr('quarantineTitle'), qSub, 'restore', 'openQuarantine')}
      ${route(tr('installedApps'), state.apps ? countWord(state.apps.rows.length, 'aplikasi pengguna', 'user app', 'user apps') : tr('appsSub'), 'apps', 'installed')}</div></section></div>` +
      (!state.scanning ? recommendationCard(s) + compositionSection(s) : '') +
      (s && !state.scanning ? shortcutsSection(s) + categoryBreakdownSection(s) + foldersSection(s) : '') +
      (s?.top?.length && !state.scanning ? `<section class="section"><div class="section-head"><h2>${tr('topFiles')}</h2>${actionButton(tr('seeAll'), 'browse', 'link-btn')}</div>
        <div class="group">${s.top.map(f => `<div class="file-row"><button type="button" class="thumb-btn" data-quick-preview="${f.id}" aria-label="${tr('openPreview') + ' ' + escape(f.name)}">${fileTile(f)}</button><button type="button" class="file-info" data-top="${f.id}"><span class="row-copy"><strong>${escape(f.name)}</strong><small>${escape(f.path)}</small></span><span class="bytes">${size(f.bytes)}</span></button></div>`).join('')}</div></section>` : '');
  }

  const searchBox = (id, label, value) =>
    `<label class="searchbox">${icon('search', 20)}<input type="search" id="${id}" aria-label="${label}" placeholder="${label}" value="${escape(value)}" autocomplete="off"></label>`;

  function empty(title, sub, buttons = '') {
    return `<div class="empty"><h3>${escape(title)}</h3><p>${escape(sub)}</p>${buttons}</div>`;
  }

  function sourceLabel(src) {
    const map = {wa: tr('scWa'), wa_sent: tr('scWaSent'), tg: tr('scTg'), screenshot: tr('scShot'), screenrec: tr('scRec')};
    return map[src] || '';
  }

  function apkBadge(apkState) {
    if (apkState === 'same') return `<span class="pill-tag ok">${bi('Sudah terpasang', 'Installed')}</span>`;
    if (apkState === 'older_apk') return `<span class="pill-tag warn">${bi('Versi lama', 'Older APK')}</span>`;
    if (apkState === 'newer_apk') return `<span class="pill-tag">${bi('Pembaruan APK', 'App update')}</span>`;
    return '';
  }

  function apkPanel() {
    const cnt = state.summary?.apkRedundantCount || 0;
    if (state.kind !== 'apk' || !cnt) return '';
    return `<div class="notice"><h3>${countWord(cnt, 'APK sudah terpasang di perangkat', 'APK already installed on device', 'APKs already installed on device')}</h3>
      <p>${bi('Ukuran ', 'Total ') + size(state.summary.apkRedundantBytes) + bi('. Anda dapat menyaring dan meninjaunya sebelum memindahkan ke karantina.', '. Filter and inspect every APK filename before moving to quarantine.')}</p>
      <div class="notice-actions">${actionButton(bi('Saring APK terpasang', 'Show installed APKs'), 'filterApkInstalled', 'primary', 'checkBox')}</div></div>`;
  }

  function filesView() {
    const cats = categories();
    let body;
    if (!state.summary || state.scanning) {
      const title = state.scanning ? tr('scanningTitle') : tr('noScanTitle');
      body = empty(title, state.scanning ? scanNote() : tr('noScanDesc'), state.scanning ? '' : scanButton());
    } else {
      const chips = [];
      if (state.folder) {
        chips.push(`<button type="button" class="active-chip" data-action="clearFolder">${icon('folder', 16)}<span>${escape(state.folder === '(root)' ? bi('Penyimpanan utama', 'Root') : state.folder)}</span>${icon('close', 15)}</button>`);
      }
      if (state.source && state.source !== 'all') {
        chips.push(`<button type="button" class="active-chip" data-action="clearSource">${icon('chat', 16)}<span>${escape(sourceLabel(state.source))}</span>${icon('close', 15)}</button>`);
      }
      const chipRow = chips.length ? `<div class="active-chip-row">${chips.join('')}</div>` : '';

      body = searchBox('file-search', tr('searchPlaceholder'), state.query) + chipRow +
        `<div class="filters" aria-label="${bi('Jenis berkas', 'File types')}">${Object.entries(cats).map(([k, v]) => `<button type="button" class="filter" data-kind="${k}" aria-pressed="${k === state.kind}">${v}</button>`).join('')}</div>
        <div class="file-tools">
          <label>${tr('scopeLbl')}<select id="scope"><option value="all">${tr('scopeAll')}</option><option value="duplicates">${tr('scopeDup')}</option><option value="apk_installed">${tr('scopeApkInst')}</option><option value="locked">${tr('scopeLocked')}</option><option value="junk">${tr('scopeJunk')}</option></select></label>
          <label>${tr('sortLbl')}<select id="sort-by"><option value="size_desc">${tr('sortSizeDesc')}</option><option value="size_asc">${tr('sortSizeAsc')}</option><option value="date_desc">${tr('sortDateDesc')}</option><option value="date_asc">${tr('sortDateAsc')}</option><option value="name_asc">${tr('sortNameAsc')}</option></select></label>
          <label>${tr('minLbl')}<select id="min-size"><option value="0">${tr('minAll')}</option><option value="10000000">10 MB</option><option value="100000000">100 MB</option><option value="1000000000">1 GB</option></select></label>
          <label>${tr('ageLbl')}<select id="older-days"><option value="0">${tr('ageAll')}</option><option value="30">${tr('age30')}</option><option value="90">${tr('age90')}</option><option value="180">${tr('age180')}</option><option value="365">${tr('age365')}</option></select></label>
        </div>
        ${state.scope === 'duplicates' ? dupPanel() : ''}${state.scope === 'junk' ? junkPanel() : ''}${apkPanel()}
        ${state.scope === 'duplicates' && !state.dup ? '' : '<div id="file-results"></div>'}`;
    }
    return head(state.kind === 'apk' ? tr('apkInstallers') : tr('filesTitle'), iconButton('refresh', bi('Pindai ulang', 'Rescan'), 'scan')) + body;
  }

  function dupPanel() {
    if (state.dupWorking) {
      return `<div class="notice"><h3>${bi('Memeriksa isi berkas...', 'Checking file contents...')}</h3><p id="dup-progress">${countWord(state.dupCount, 'kandidat diperiksa.', 'candidate checked.', 'candidates checked.')}</p>${actionButton(bi('Batalkan pemeriksaan', 'Cancel check'), 'cancelDuplicates')}</div>`;
    }
    if (state.dup) {
      const smartBtns = state.dup.groups > 0
        ? `<div class="notice-actions">${actionButton(bi('Pilih salinan ekstra (sisakan terbaru)', 'Auto-select extras (keep newest)'), 'smartDupNewest', 'primary')}${actionButton(bi('Sisakan terlama', 'Keep oldest'), 'smartDupOldest', 'secondary-btn')}</div>`
        : '';
      return `<div class="notice"><h3>${countWord(state.dup.groups, 'grup duplikat', 'duplicate group', 'duplicate groups')}</h3><p>${size(state.dup.bytes)} ${bi('salinan tambahan. Sisakan satu berkas dari setiap grup.', 'extra copies. Keep one file per group.')}${state.dup.skipped ? ' ' + countWord(state.dup.skipped, 'kandidat gagal dibaca.', 'candidate unreadable.', 'candidates unreadable.') : ''}</p>${smartBtns}</div>`;
    }
    return `<div class="notice"><h3>${bi('Cari berkas dengan isi identik', 'Find identical files')}</h3><p>${bi('Lega membandingkan SHA-256 berkas yang ukurannya sama. Video besar dapat memerlukan waktu lebih lama.', 'Lega compares SHA-256 hashes of same-sized files. Large videos can take longer.')}</p>${actionButton(bi('Periksa duplikat', 'Check duplicates'), 'findDuplicates', 'primary')}</div>`;
  }

  function junkPanel() {
    const emptyCount = state.summary?.emptyDirs || 0;
    return `<div class="notice"><h3>${bi('Kandidat file sementara, log, & kosong (0 B)', 'Temp, log, & empty (0 B) candidates')}</h3>
      <p>${bi('Daftar di bawah berisi berkas .tmp, .log, .bak, .crdownload, .part, dan berkas kosong 0 byte. Tetap pratinjau sebelum menghapus.', 'Shows .tmp, .log, .bak, .crdownload, .part, and 0-byte files. Preview before removing.')} ${emptyCount ? bi('Ditemukan juga ', 'Also found ') + countWord(emptyCount, 'folder kosong.', 'empty folder.', 'empty folders.') : ''}</p>
      ${emptyCount ? `<div class="notice-actions">${actionButton(bi('Lihat ', 'Inspect ') + countWord(emptyCount, 'folder kosong', 'empty folder', 'empty folders'), 'viewEmptyDirs', 'secondary-btn', 'folder')}</div>` : ''}</div>`;
  }

  function fileRow(f) {
    const folder = f.path.includes('/') ? f.path.slice(0, f.path.lastIndexOf('/')) : bi('Penyimpanan bersama', 'Shared storage');
    const prefix = (f.locked ? bi('Dilindungi · ', 'Protected · ') : '') + (f.group ? bi('Grup ', 'Group ') + f.group + ' · ' : '');
    const badge = f.kind === 'apk' ? apkBadge(f.apkState) : '';
    return `<div class="file-row">
      <button type="button" class="thumb-btn" data-quick-preview="${f.id}" aria-label="${tr('openPreview') + ' ' + escape(f.name)}">${fileTile(f)}</button>
      <button type="button" class="file-info" data-file="${f.id}" aria-label="${bi('Detail ', 'Details ') + escape(f.name)}"><span class="row-copy"><strong>${escape(f.name)}</strong><small>${badge}${escape(prefix + folder)}</small></span><span class="bytes">${size(f.bytes)}</span></button>
      <label class="check"><input type="checkbox" data-select="${f.id}" aria-label="${bi('Pilih ', 'Select ') + escape(f.name)}" ${f.locked ? 'disabled' : ''} ${state.selected.has(f.id) ? 'checked' : ''}></label>
    </div>`;
  }

  function gridRow(f) {
    const folder = f.path.includes('/') ? f.path.slice(0, f.path.lastIndexOf('/')) : bi('Penyimpanan bersama', 'Shared storage');
    return `<article class="grid-card">
      <div class="grid-head">
        <button type="button" class="grid-preview-btn" data-quick-preview="${f.id}" aria-label="${tr('openPreview') + ' ' + escape(f.name)}">${fileTile(f)}</button>
        <span class="grid-size">${size(f.bytes)}</span>
        <label class="grid-check"><span class="grid-check-bg"><input type="checkbox" data-select="${f.id}" aria-label="${bi('Pilih ', 'Select ') + escape(f.name)}" ${f.locked ? 'disabled' : ''} ${state.selected.has(f.id) ? 'checked' : ''}></span></label>
      </div>
      <button type="button" class="grid-foot" data-file="${f.id}"><strong>${escape(f.name)}</strong><small>${escape(folder)}</small></button>
    </article>`;
  }

  function paintFiles() {
    if (!$('file-results')) return;
    const isGrid = state.viewMode === 'grid';
    const list = state.rows.length
      ? (isGrid ? `<div class="file-grid">${state.rows.map(gridRow).join('')}</div>` : `<div class="group">${state.rows.map(fileRow).join('')}</div>`)
      : empty(tr('noMatchTitle'), state.query || state.folder || state.source !== 'all' ? tr('noMatchQuery') : tr('noMatchDefault'));
    const sortLabels = {
      size_desc: tr('sortSizeDesc'), size_asc: tr('sortSizeAsc'),
      date_desc: tr('sortDateDesc'), date_asc: tr('sortDateAsc'), name_asc: tr('sortNameAsc')
    };
    const batch = `<div class="batch-bar">
      <div class="batch-left">
        ${state.total > 0 ? actionButton(tr('selectVisible'), 'selectVisible', 'secondary-btn', 'checkBox') : ''}
        ${state.selected.size > 0 ? iconButton('close', tr('clearSel'), 'clearSelected') : ''}
      </div>
      <div class="view-switch">
        ${iconButton('list', bi('Tampilan daftar', 'List view'), 'viewList', !isGrid ? 'active' : '')}
        ${iconButton('grid', bi('Tampilan galeri grid', 'Gallery grid view'), 'viewGrid', isGrid ? 'active' : '')}
      </div>
    </div>`;
    $('file-results').innerHTML = `<div class="result-count"><span>${countWord(state.total, 'berkas', 'file', 'files')} · ${tr('tapPreviewHint')}</span><span>${sortLabels[state.sort] || ''}</span></div>${batch}${list}${state.total > state.rows.length ? actionButton(tr('showMore'), 'more', 'secondary-btn more') : ''}`;
    LegaIcons.decorate($('file-results'));
  }

  function page(append = false) {
    if (!$('file-results')) return;
    state.offset = append ? state.rows.length : 0;
    send('page', {
      kind: state.kind, query: state.query.trim(), folder: state.folder, source: state.source,
      scope: state.scope, sort: state.sort, min: state.min,
      olderDays: state.olderDays, offset: state.offset, token: ++state.token
    });
  }

  function appsView() {
    let body;
    if (state.appBusy || !state.apps) {
      body = state.appError
        ? empty(tr('appsErrTitle'), tr('appsErrDesc'), actionButton(tr('retry'), 'refreshApps'))
        : empty(tr('appsLoadingTitle'), tr('appsLoadingDesc'));
    } else {
      const access = state.apps.usage;
      const totalAppBytes = state.apps.rows.reduce((n, a) => n + a.bytes, 0);
      const totalCache = state.apps.totalCacheBytes || 0;
      const note = access
        ? bi('Total ukuran ', 'Total measured ') + size(totalAppBytes) + bi(' · Total cache: ', ' · Total cache: ') + size(totalCache) + '.'
        : bi('Urutan memakai ukuran paket APK (', 'Sorted by APK package size (') + size(totalAppBytes) + bi('). Aktifkan akses penggunaan untuk melihat data dan cache.', '). Grant usage access to inspect app data and cache.');
      body = `<div class="notice"><h3>${access ? tr('compAppsFull') : tr('compAppsApk')}</h3><p>${note}</p>${access ? '' : actionButton(bi('Hitung beserta data', 'Include app data'), 'usage')}</div>` +
        searchBox('app-search', tr('appSearchPlaceholder'), state.appQuery) +
        `<div class="file-tools"><label>${tr('sortLbl')}<select id="app-sort"><option value="size_desc">${tr('sortSizeDesc')}</option><option value="cache_desc">${tr('sortCacheDesc')}</option><option value="name_asc">${tr('sortNameAsc')}</option></select></label>
        <label>${tr('appFilterLbl')}<select id="app-filter"><option value="all">${tr('appFilterAll')}</option><option value="heavy_cache">${tr('appFilterCache')}</option></select></label></div>
        <div id="app-results"></div>`;
    }
    return head(tr('appsTitle'), iconButton('refresh', bi('Muat ulang aplikasi', 'Refresh apps'), 'refreshApps')) + body;
  }

  function paintApps() {
    if (!$('app-results') || !state.apps) return;
    let rows = state.apps.rows.filter(a => (a.name + ' ' + a.pkg).toLowerCase().includes(state.appQuery.toLowerCase().trim()));
    if (state.appFilter === 'heavy_cache') rows = rows.filter(a => a.cache >= 50 * 1000 * 1000);
    rows = [...rows];
    if (state.appSort === 'cache_desc') rows.sort((a, b) => b.cache - a.cache || b.bytes - a.bytes);
    else if (state.appSort === 'name_asc') rows.sort((a, b) => a.name.localeCompare(b.name));
    else rows.sort((a, b) => b.bytes - a.bytes);

    $('app-results').innerHTML = `<div class="result-count"><span>${countWord(rows.length, 'aplikasi pengguna', 'user app', 'user apps')}</span><span>${state.appSort === 'name_asc' ? 'A-Z' : tr('sortSizeDesc')}</span></div>` +
      (rows.length
        ? `<div class="group">${rows.map(a => {
            const heavy = a.full && a.cache >= 50 * 1000 * 1000 ? `<span class="pill-tag warn">${bi('Cache besar', 'Heavy cache')}</span>` : '';
            return `<button type="button" class="app-row" data-pkg="${escape(a.pkg)}">${appTile(a)}<span class="row-copy"><strong>${escape(a.name)}</strong><small>${heavy}${a.version ? 'v' + escape(a.version) + ' · ' : ''}${a.full ? 'Cache ' + size(a.cache) : 'APK'}</small></span><span class="bytes">${size(a.bytes)}</span><span class="end">${icon('chevron', 16)}</span></button>`;
          }).join('')}</div>`
        : empty(bi('Tidak ada aplikasi yang cocok', 'No matching apps'), state.appFilter === 'heavy_cache' && !state.apps.usage ? bi('Aktifkan akses penggunaan terlebih dahulu untuk membaca cache.', 'Grant usage access first to read cache sizes.') : bi('Daftar mencakup aplikasi pengguna dengan ikon peluncur.', 'Lists user apps with a launcher icon.')));
    LegaIcons.decorate($('app-results'));
  }

  function aboutView() {
    const dev = state.device || {};
    const cfg = state.updateConfig || {};
    const up = state.updateStatus;
    const prog = state.updateProgress;
    const pr = state.prefs;
    const q = state.quarantine;
    const verName = dev.versionName || cfg.versionName || '1.4';
    const verCode = dev.versionCode || cfg.versionCode || 5;
    const pkg = dev.packageName || 'id.lega.storage';

    let updateBody = '';
    if (prog && prog.percent < 100) {
      const indet = prog.percent < 0 || prog.total <= 0;
      const pctStyle = indet ? '' : `style="width:${prog.percent}%"`;
      const fillCls = indet ? 'progress-fill indeterminate' : 'progress-fill';
      updateBody = `<p class="muted">${bi('Mengunduh pembaruan dari GitHub...', 'Downloading update from GitHub...')}</p>
        <div class="progress-track"><div class="${fillCls}" ${pctStyle}></div></div>
        <p class="muted">${prog.total > 0 ? size(prog.downloaded) + ' / ' + size(prog.total) + ' (' + prog.percent + '%)' : size(prog.downloaded)}</p>
        <div class="inline-actions">${actionButton(tr('cancelDownloadBtn'), 'cancelUpdate', 'secondary-btn', 'close')}</div>`;
    } else if (up) {
      const cls = up.state === 'error' || up.state === 'incompatible' ? 'status-err' : '';
      updateBody = `<p class="${cls}">${escape(up.message)}</p>`;
      if (up.state === 'available') {
        updateBody += `<dl class="details">
          <div><dt>${bi('Versi tersedia', 'Available version')}</dt><dd>v${escape(up.latestVersion)}${up.latestCode ? ' (Build ' + up.latestCode + ')' : ''}</dd></div>
          ${up.releasedAt ? `<div><dt>${bi('Tanggal rilis', 'Release date')}</dt><dd>${escape(up.releasedAt)}</dd></div>` : ''}
          ${up.source ? `<div><dt>${bi('Sumber', 'Source')}</dt><dd>${escape(up.source)}</dd></div>` : ''}
        </dl>`;
        if (up.changelog) {
          updateBody += `<p class="muted">${bi('Catatan pembaruan:', 'Release notes:')}</p><pre class="muted" style="white-space:pre-wrap;font:inherit;margin:6px 0 0">${escape(up.changelog)}</pre>`;
        }
        updateBody += `<div class="inline-actions">${actionButton(cfg.hasPendingApk ? tr('installPendingBtn') : tr('downloadInstallBtn'), cfg.hasPendingApk ? 'installPendingApk' : 'downloadUpdate', 'primary', 'download')}</div>`;
      }
    } else {
      updateBody = `<p class="muted">${cfg.configured ? bi('Tekan tombol di bawah untuk memeriksa dan memasang rilis terbaru langsung dari GitHub.', 'Tap below to check and install the latest build straight from GitHub.') : bi('Atur repositori GitHub (username/nama-repo) untuk mengaktifkan pembaruan.', 'Configure owner/repo to enable update checks.')}</p>`;
      if (cfg.hasPendingApk) {
        updateBody += `<div class="inline-actions">${actionButton(tr('installPendingBtn'), 'installPendingApk', 'primary', 'download')}</div>`;
      }
    }

    return head(tr('aboutTitle'), iconButton('settings', tr('repoSettingsBtn'), 'configRepo')) +
      `<section class="card">
        <div class="about-head">
          <div class="about-logo">${icon('layers', 28)}</div>
          <div>
            <h2>Lega</h2>
            <span class="version-tag">${bi('Versi', 'Version')} ${escape(verName)} (Build ${escape(verCode)})</span>
          </div>
        </div>
        <p class="muted">${tr('aboutDesc')}</p>
      </section>

      <section class="card">
        <div class="section-head"><h2>${tr('githubCardTitle')}</h2></div>
        <dl class="details">
          <div><dt>${tr('sourceRepo')}</dt><dd>${cfg.configured ? escape(cfg.repo + ' (' + cfg.branch + ')') : tr('notConfigured')}</dd></div>
          <div><dt>${tr('lastChecked')}</dt><dd>${up?.checkedAt || cfg.lastCheck ? date(up?.checkedAt || cfg.lastCheck) : tr('neverChecked')}</dd></div>
        </dl>
        ${updateBody}
        <div class="inline-actions">
          <button type="button" class="primary" data-action="checkUpdate" ${up?.state === 'checking' || (prog && prog.percent < 100) ? 'disabled' : ''}>${icon('refresh', 18)}${up?.state === 'checking' ? tr('checkingBtn') : tr('checkUpdateBtn')}</button>
          ${actionButton(tr('repoSettingsBtn'), 'configRepo', 'secondary-btn', 'settings')}
          ${actionButton(tr('guideBtn'), 'githubGuide', 'secondary-btn', 'book')}
          ${cfg.configured ? actionButton(tr('openRepoBtn'), 'openRepo', 'secondary-btn', 'external') : ''}
        </div>
      </section>

      <section class="card">
        <div class="section-head"><h2>${tr('prefsTitle')}</h2></div>
        <div class="toggle-row">
          <div class="toggle-copy"><strong>${tr('langLbl')}</strong><small>${tr('langDesc')}</small></div>
          <select id="lang-select" class="inline-select" style="width:auto;min-width:120px" aria-label="${tr('langLbl')}">
            <option value="auto">${tr('langAuto')}</option>
            <option value="id">Indonesia</option>
            <option value="en">English</option>
          </select>
        </div>
        <div class="toggle-row">
          <div class="toggle-copy"><strong>${tr('themeLbl')}</strong><small>${tr('themeDesc')}</small></div>
          <select id="theme-select" class="inline-select" style="width:auto;min-width:120px" aria-label="${tr('themeLbl')}">
            <option value="auto">${tr('themeAuto')}</option>
            <option value="light">${tr('themeLight')}</option>
            <option value="dark">${tr('themeDark')}</option>
          </select>
        </div>
        <div class="toggle-row">
          <div class="toggle-copy"><strong>${tr('qModeLbl')}</strong><small>${tr('qModeDesc')}</small></div>
          <button type="button" class="switch-btn" data-pref="quarantineMode" aria-pressed="${pr.quarantineMode}">${pr.quarantineMode ? tr('on') : tr('off')}</button>
        </div>
        <div class="toggle-row">
          <div class="toggle-copy"><strong>${tr('autoUpdLbl')}</strong><small>${tr('autoUpdDesc')}</small></div>
          <button type="button" class="switch-btn" data-pref="autoCheckUpdate" aria-pressed="${pr.autoCheckUpdate}">${pr.autoCheckUpdate ? tr('on') : tr('off')}</button>
        </div>
        <div class="toggle-row">
          <div class="toggle-copy"><strong>${tr('lowSpaceLbl')}</strong><small>${tr('lowSpaceDesc')}</small></div>
          <button type="button" class="switch-btn" data-pref="lowSpaceAlert" aria-pressed="${pr.lowSpaceAlert}">${pr.lowSpaceAlert ? tr('on') : tr('off')}</button>
        </div>
        <div class="inline-actions">
          ${actionButton(tr('manageQBtn') + ' (' + count(q?.count || 0) + ')', 'openQuarantine', 'secondary-btn', 'restore')}
        </div>
      </section>

      <section class="card">
        <div class="section-head"><h2>${tr('devTeamTitle')}</h2></div>
        <dl class="details">
          <div><dt>${tr('devLbl')}</dt><dd>Kris Dwi Antara</dd></div>
          <div><dt>${tr('teamLbl')}</dt><dd>Sanepo Media</dd></div>
          <div><dt>${tr('pkgLbl')}</dt><dd>${escape(pkg)}</dd></div>
          <div><dt>${tr('privacyLbl')}</dt><dd>${tr('privacyDesc')}</dd></div>
        </dl>
        <div class="inline-actions">
          ${actionButton(tr('changelogBtn'), 'changelog', 'secondary-btn', 'book')}
          ${state.history.length ? actionButton(tr('exportHistoryBtn'), 'exportHistory', 'secondary-btn', 'share') : ''}
        </div>
      </section>

      <section class="card">
        <div class="section-head"><h2>${tr('envTitle')}</h2></div>
        <dl class="details">
          <div><dt>${tr('deviceLbl')}</dt><dd>${escape(dev.model || 'Android')} · Android ${escape(dev.androidVersion || '-')} (API ${escape(dev.sdkInt || '-')})</dd></div>
          <div><dt>${tr('fileAccessLbl')}</dt><dd>${dev.access ? tr('active') : tr('inactive')}</dd></div>
          <div><dt>${tr('usageAccessLbl')}</dt><dd>${dev.usage ? tr('active') : tr('inactive')}</dd></div>
          <div><dt>${tr('installAccessLbl')}</dt><dd>${dev.canInstall ? tr('allowed') : tr('askOnInstall')}</dd></div>
          <div><dt>${tr('notifAccessLbl')}</dt><dd>${pr.notificationsAllowed ? tr('allowed') : tr('inactive')}</dd></div>
        </dl>
        <div class="inline-actions">
          ${!dev.access ? actionButton(tr('setFileAccess'), 'fileAccessSettings', 'secondary-btn') : ''}
          ${!dev.usage ? actionButton(tr('setUsageAccess'), 'usage', 'secondary-btn') : ''}
        </div>
      </section>`;
  }

  function selection() {
    const visible = state.tab === 'files' && state.selected.size > 0 && !state.scanning;
    $('selection').hidden = !visible;
    document.body.classList.toggle('selecting', visible);
    if (!visible) return;
    const bytes = [...state.selected.values()].reduce((n, f) => n + f.bytes, 0);
    const qOn = Boolean(state.prefs.quarantineMode);
    const cls = qOn ? 'primary' : 'danger';
    const actIcon = qOn ? 'shield' : 'trash';
    const actLabel = state.removing ? tr('removing') : (qOn ? tr('reviewSelSafe') : tr('reviewSelDel'));
    $('selection').innerHTML = `<div><strong>${count(state.selected.size)} ${tr('selectedCount')}</strong><small>${size(bytes)} ${tr('total')}</small></div>
      <div class="sel-actions">${actionButton(tr('clearSel'), 'clearSelected', 'secondary-btn')}${actionButton(actLabel, 'remove', cls, actIcon)}</div>`;
    LegaIcons.decorate($('selection'));
  }

  function render() {
    updateChromeLabels();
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

    if (state.tab === 'files' && $('scope')) {
      $('scope').value = state.scope;
      $('sort-by').value = state.sort;
      $('min-size').value = String(state.min);
      $('older-days').value = String(state.olderDays);
      page();
    }
    if (state.tab === 'apps') {
      if ($('app-sort')) {
        $('app-sort').value = state.appSort;
        $('app-filter').value = state.appFilter;
      }
      paintApps();
    }
    if (state.tab === 'about') {
      if ($('lang-select')) $('lang-select').value = state.prefs.langSetting || 'auto';
      if ($('theme-select')) $('theme-select').value = state.prefs.themeSetting || 'light';
    }
    selection();
  }

  function navigate(tab, kind, scope = 'all', folder = '', source = 'all') {
    closeModal();
    clearTimeout(searchTimer);
    if (kind) {
      state.kind = kind;
      state.query = '';
      state.scope = scope;
      state.folder = folder;
      state.source = source;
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
    if (checked && f.locked) { message(bi('Berkas ini dilindungi.', 'This file is protected.')); return false; }
    if (checked && state.selected.size >= 100) { message(bi('Tinjau maksimal 100 berkas sekaligus.', 'Select up to 100 files at once.')); return false; }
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
      id: file.id, revision: state.summary.revision,
      selected: [...state.selected.keys()], queue: queue.slice(0, 500)
    });
  }

  function showFile(f, fromReview = false) {
    reviewing = fromReview;
    const cats = categories();
    const info = [
      [bi('Lokasi', 'Location'), f.path],
      [bi('Ukuran', 'Size'), size(f.bytes)],
      [bi('Jenis', 'Type'), cats[f.kind] || cats.other],
      [bi('Terakhir diubah', 'Last modified'), date(f.modified)]
    ];
    if (f.group) info.push([bi('Duplikat', 'Duplicate'), bi('Grup ', 'Group ') + f.group]);
    const actionsRow = `<div class="icon-bar">
      ${actionButton(tr('openPreview'), 'preview', 'primary', 'eye')}
      ${actionButton(tr('share'), 'shareFile', 'secondary-btn', 'share')}
      ${actionButton(tr('copyPath'), 'copyPath', 'secondary-btn', 'copy')}
      ${actionButton(f.locked ? tr('unprotect') : tr('protect'), 'protect', 'secondary-btn', 'shield')}
    </div>`;
    modal(f.name, actionsRow + details(info) +
      (f.locked ? `<p class="muted">${bi('Berkas ini dilindungi dari penghapusan di Lega.', 'Protected from deletion in Lega.')}</p>` : ''),
      (fromReview ? actionButton(bi('Kembali ke pilihan', 'Back to selection'), 'review') : '') +
      (f.locked ? '' : actionButton(state.selected.has(f.id) ? tr('deselect') : tr('selectRemove'), 'modalAction', 'secondary-btn')),
      () => {
        selectFile(f, !state.selected.has(f.id));
        closeModal();
        if (fromReview && state.selected.size) review();
        if (state.tab === 'home') navigate('files', 'all');
        else paintFiles();
      });
    activeFile = f;
  }

  function reasonText(reason) {
    if (reason === 'duplicate') return bi('Duplikat identik (salinan ekstra)', 'Identical duplicate (extra copy)');
    if (reason === 'apk_same') return bi('APK sudah terpasang versi sama', 'APK same version already installed');
    if (reason === 'apk_older') return bi('APK versi lama (terpasang lebih baru)', 'Older APK (newer app installed)');
    return bi('File sementara / 0 B', 'Temporary / 0 B file');
  }

  function showRecommendationsModal(d) {
    state.recRows = d.rows || [];
    state.recChecked = new Set(state.recRows.map(f => f.id));
    paintRecModal(d);
  }

  function paintRecModal() {
    const rows = state.recRows;
    if (!rows.length) {
      modal(tr('recTitle'), empty(bi('Semua bersih', 'All clean'), bi('Tidak ditemukan file sementara, APK terpasang, maupun salinan duplikat tambahan saat ini.', 'No temporary files, redundant APKs, or extra duplicate copies detected.')),
        actionButton(tr('close'), 'dismiss', 'primary'));
      return;
    }
    const chosen = rows.filter(f => state.recChecked.has(f.id));
    const chosenBytes = chosen.reduce((sum, f) => sum + f.bytes, 0);
    const listHtml = rows.map(f => `<div class="file-row">
      <button type="button" class="thumb-btn" data-rec-preview="${f.id}" aria-label="${tr('openPreview') + ' ' + escape(f.name)}">${fileTile(f)}</button>
      <div class="file-info" style="cursor:default">
        <span class="row-copy"><strong>${escape(f.name)}</strong><small>${escape(reasonText(f.reason))} · ${escape(f.path)}</small></span>
        <span class="bytes">${size(f.bytes)}</span>
      </div>
      <label class="check"><input type="checkbox" data-rec-select="${f.id}" aria-label="${bi('Pilih ', 'Select ') + escape(f.name)}" ${state.recChecked.has(f.id) ? 'checked' : ''}></label>
    </div>`).join('');

    const qOn = Boolean(state.prefs.quarantineMode);
    const actBtn = chosen.length
      ? actionButton(
          (qOn ? bi('Lanjut (Karantina ', 'Continue (Quarantine ') : bi('Lanjut hapus ', 'Continue delete ')) + chosen.length + ')',
          'confirmRecSelection', qOn ? 'primary' : 'danger', qOn ? 'shield' : 'trash')
      : '';
    modal(tr('recTitle'),
      `<p class="muted">${bi('Tinjau setiap berkas dan alasan di bawah ini. Ketuk ikon untuk pratinjau; hapus centang jika tidak ingin dipindah.', 'Inspect each file and reason below. Tap icon to preview; uncheck anything you want to keep.')}</p>
      <div class="inline-actions">${actionButton(bi('Pilih semua', 'Select all'), 'recAll', 'secondary-btn', 'checkBox')}${actionButton(bi('Kosongkan centang', 'Uncheck all'), 'recNone', 'secondary-btn', 'close')}</div>
      <div class="group review-list">${listHtml}</div>
      <p class="muted" style="margin-top:10px" id="rec-summary-line">${countWord(chosen.length, 'berkas dipilih', 'file selected', 'files selected')} · ${size(chosenBytes)}</p>`,
      actionButton(tr('cancel'), 'dismiss') + actBtn);
  }

  function review() {
    if (!state.selected.size) { closeModal(); return; }
    const rows = [...state.selected.values()];
    const bytes = rows.reduce((sum, f) => sum + f.bytes, 0);
    const qOn = Boolean(state.prefs.quarantineMode);
    const nextLabel = qOn
      ? bi('Lanjut (Karantina)', 'Continue (Quarantine)')
      : bi('Lanjut ke konfirmasi', 'Continue to confirm');
    modal(tr('reviewSelSafe'),
      `<p class="muted">${countWord(rows.length, 'berkas', 'file', 'files')} · ${size(bytes)}. ${bi('Pastikan daftar di bawah sudah sesuai sebelum dilanjutkan. Ketuk ikon untuk pratinjau.', 'Verify every file below before continuing. Tap icon to preview.')}</p>
      <div class="group review-list">${rows.map(f => `<div class="file-row"><button type="button" class="thumb-btn" data-review-preview="${f.id}" aria-label="${tr('openPreview') + ' ' + escape(f.name)}">${fileTile(f)}</button><button type="button" class="file-info" data-review-id="${f.id}"><span class="row-copy"><strong>${escape(f.name)}</strong><small>${escape(f.path)}</small></span><span class="bytes">${size(f.bytes)}</span></button></div>`).join('')}</div>`,
      actionButton(tr('back'), 'dismiss') + actionButton(nextLabel, 'confirmRemoval', qOn ? 'primary' : 'danger', qOn ? 'shield' : 'trash'));
  }

  function showQuarantineModal() {
    const q = state.quarantine || {items: [], count: 0, bytes: 0, keepDays: 7};
    const body = q.items.length
      ? `<p class="muted">${countWord(q.count, 'berkas', 'file', 'files')} · ${size(q.bytes)}. ${bi('Ketuk nama berkas untuk pratinjau isi sebelum memulihkan atau menghapus permanen (' + q.keepDays + ' hari batas simpan).', 'Tap any file to preview before restoring or permanently deleting (' + q.keepDays + '-day retention).')}</p>
        <div class="group review-list">${q.items.map(item => `<div class="q-row"><button type="button" class="q-main" data-q-preview="${escape(item.key)}" aria-label="${tr('openPreview') + ' ' + escape(item.name)}">${tile(item.kind || 'other')}<span class="row-copy"><strong>${escape(item.name)}</strong><small>${size(item.bytes)} · ${countWord(item.daysLeft, 'hari lagi', 'day left', 'days left')} · ${escape(item.path)}</small></span></button><span class="q-actions"><button type="button" class="q-icon-btn" data-restore-key="${escape(item.key)}" aria-label="${tr('restore') + ' ' + escape(item.name)}" title="${tr('restore')}">${icon('restore', 18)}</button><button type="button" class="q-icon-btn danger-outline" data-purge-key="${escape(item.key)}" aria-label="${bi('Hapus permanen ', 'Delete permanently ') + escape(item.name)}" title="${tr('emptyTrash')}">${icon('trash', 18)}</button></span></div>`).join('')}</div>`
      : empty(bi('Karantina kosong', 'Quarantine is empty'), bi('Saat mode karantina aktif, berkas yang Anda hapus disimpan di sini terlebih dahulu agar aman dipulihkan.', 'With quarantine mode enabled, removed files wait here safely so they can be restored.'));
    const actions = q.items.length
      ? actionButton(tr('restoreAll'), 'restoreAllQ', 'secondary-btn', 'restore') + actionButton(tr('emptyTrash'), 'purgeAllQ', 'danger', 'trash')
      : actionButton(tr('close'), 'dismiss', 'primary');
    modal(tr('quarantineTitle'), body, actions);
  }

  function showApp(a) {
    const info = [
      [tr('pkgLbl'), a.pkg],
      [bi('Versi', 'Version'), a.version ? 'v' + a.version : '-'],
      [a.full ? tr('appsTitle') : tr('compAppsApk'), size(a.code)]
    ];
    if (a.full) info.push([bi('Data termasuk cache', 'Data including cache'), size(a.data)], [bi('Cache di dalam data', 'Cache inside data'), size(a.cache)], [bi('Total', 'Total'), size(a.bytes)]);
    modal(a.name, details(info) + `<p class="muted">${bi('Kelola penyimpanan, bersihkan cache, atau copot aplikasi melalui info aplikasi Android.', 'Manage storage, clear cache, or uninstall via Android App Info.')}</p>`,
      actionButton(bi('Buka info aplikasi', 'Open app info'), 'modalAction', 'primary', 'external'), () => { closeModal(); send('details', {pkg: a.pkg}); });
  }

  function showHistory() {
    const rows = state.history.map(r => {
      const verb = r.quarantined ? bi('dikarantina', 'quarantined') : bi('dihapus', 'deleted');
      return `<div class="log-row"><div><strong>${countWord(r.count, 'berkas ' + verb, 'file ' + verb, 'files ' + verb)}</strong>
        <small class="muted">${date(r.time)}${r.failed ? ' · ' + count(r.failed) + ' ' + bi('gagal', 'failed') : ''}</small></div><span class="bytes">${size(r.bytes)}</span></div>`;
    }).join('');
    modal(bi('Riwayat pembersihan', 'Cleanup history'),
      rows ? `<div class="log">${rows}</div>` : empty(bi('Belum ada pembersihan', 'No cleanups yet'), bi('Setelah Anda menghapus atau mengkarantina berkas, jumlah dan ukurannya muncul di sini.', 'After removing or quarantining files, counts and sizes appear here.')),
      rows ? actionButton(bi('Bagikan ringkasan', 'Share summary'), 'exportHistory', 'secondary-btn', 'share') + actionButton(tr('close'), 'dismiss', 'primary') : '');
  }

  function showAllFolders() {
    const folders = state.summary?.folders || [];
    const list = folders.map(fd => {
      const title = fd.path === '(root)' ? bi('Penyimpanan utama (root)', 'Internal root') : fd.path;
      return `<button type="button" class="cat-row" data-folder-jump="${escape(fd.path)}">${tile('folder')}
        <span class="row-copy"><strong>${escape(title)}</strong><small>${countWord(fd.count, 'berkas', 'file', 'files')}</small></span>
        <span class="bytes">${size(fd.bytes)}</span></button>`;
    }).join('');
    modal(bi('20 folder paling boros', 'Top 20 largest folders'), `<p class="muted">${bi('Ketuk folder untuk menelusuri seluruh berkas di dalamnya.', 'Tap any folder to browse its files.')}</p><div class="group review-list">${list}</div>`,
      actionButton(tr('close'), 'dismiss', 'primary'));
  }

  function showRepoConfigModal() {
    const cfg = state.updateConfig || {};
    modal(tr('repoSettingsBtn'),
      `<p class="muted">${bi('Masukkan repositori GitHub tempat berkas <code>update.json</code> dan APK rilis diunggah.', 'Enter the GitHub repository hosting <code>update.json</code> and release APKs.')}</p>
      <label class="form-field"><span>${bi('Repositori (username/nama-repo)', 'Repository (owner/repo)')}</span><input type="text" id="repo-input" placeholder="contoh: krisdwiantara12/LEGA" value="${escape(cfg.repo || '')}" autocomplete="off"></label>
      <label class="form-field"><span>${bi('Cabang (branch)', 'Branch')}</span><input type="text" id="branch-input" placeholder="main" value="${escape(cfg.branch || 'main')}" autocomplete="off"></label>`,
      actionButton(tr('cancel'), 'dismiss') + actionButton(bi('Simpan sumber', 'Save source'), 'modalAction', 'primary'),
      () => {
        const repo = $('repo-input')?.value || '';
        const branch = $('branch-input')?.value || 'main';
        closeModal();
        send('setUpdateRepo', {repo, branch});
      });
  }

  function showGitHubGuide() {
    modal(tr('guideBtn'),
      `<p class="muted">${bi('Alur rilis agar HP langsung bisa update melalui tombol Periksa pembaruan di dalam aplikasi:', 'Steps so Android phones update directly via Check updates inside the app:')}</p>
      <ol class="changelog-list">
        <li>${bi('Bangun rilis baru dengan <code>.\\prepare-release.ps1 -VersionName 1.4</code> sehingga <code>update.json</code> dan APK memakai kunci tanda tangan yang sama.', 'Run <code>.\\prepare-release.ps1 -VersionName 1.4</code> so <code>update.json</code> and the APK keep the matching signature.')}</li>
        <li>${bi('Commit dan <strong>Push origin</strong> di <strong>GitHub Desktop</strong> ke cabang <code>main</code>.', 'Commit and <strong>Push origin</strong> in <strong>GitHub Desktop</strong> to branch <code>main</code>.')}</li>
        <li>${bi('Di HP Android, cukup buka <strong>Tentang &gt; Periksa pembaruan &gt; Unduh &amp; pasang APK</strong> tanpa perlu memindahkan file APK lewat kabel/ADB.', 'On Android, tap <strong>About &gt; Check updates &gt; Download &amp; install APK</strong> without manually copying APK files.')}</li>
      </ol>`,
      actionButton(tr('close'), 'dismiss', 'primary'));
  }

  function showChangelog() {
    const isEn = state.prefs.lang === 'en';
    const html = releases.map(r => {
      const list = isEn ? r.en : r.id;
      return `<div style="margin-top:12px"><h3>${bi('Versi', 'Version')} ${escape(r.ver)} <span class="muted">(${escape(r.date)})</span></h3>
        <ul class="changelog-list">${list.map(i => `<li>${escape(i)}</li>`).join('')}</ul></div>`;
    }).join('');
    modal(tr('changelogBtn'), html, actionButton(tr('close'), 'dismiss', 'primary'));
  }

  window.LegaDemoConfirm = (files, confirm) => modal(
    (state.prefs.quarantineMode ? bi('Karantina ', 'Quarantine ') : bi('Hapus ', 'Delete ')) + countWord(files.length, 'berkas contoh?', 'sample file?', 'sample files?'),
    `<p>${bi('Simulasi hanya mengubah daftar contoh di halaman ini:', 'Simulation only changes sample data on this page:')}</p>` + details(files.map(f => [f.name + ' (' + size(f.bytes) + ')', f.path])),
    actionButton(tr('cancel'), 'dismiss') +
    (state.prefs.quarantineMode ? actionButton(bi('Hapus permanen', 'Delete permanently'), 'demoPurgeConfirm', 'secondary-btn') : '') +
    actionButton(state.prefs.quarantineMode ? bi('Karantina', 'Quarantine') : bi('Hapus contoh', 'Delete sample'), 'modalAction', state.prefs.quarantineMode ? 'primary' : 'danger'),
    () => { closeModal(); confirm(state.prefs.quarantineMode); });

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
      ? [['Paket contoh', 'id.contoh.editor (v2.1)'], ['Status', 'Sudah terpasang'], ['Isi arsip', 'AndroidManifest.xml, classes.dex']]
      : [['Isi arsip contoh', 'rancangan.pdf (2,1 MB), anggaran.csv (140 KB)']]);

    const navBar = queueIds.length > 1
      ? `<div class="inline-actions">
          <button type="button" class="secondary-btn" data-demo-step="-1" ${idx <= 0 ? 'disabled' : ''}>${bi('Sebelumnya', 'Previous')}</button>
          <span class="muted">${idx + 1} / ${queueIds.length}</span>
          <button type="button" class="secondary-btn" data-demo-step="1" ${idx + 1 >= queueIds.length ? 'disabled' : ''}>${bi('Berikutnya', 'Next')}</button>
        </div>` : '';

    const triageBar = `<div class="inline-actions">
      <button type="button" class="secondary-btn" data-demo-protect="${f.id}">${f.locked ? tr('unprotect') : tr('protect')}</button>
      <button type="button" class="${state.selected.has(f.id) ? 'danger' : 'primary'}" data-demo-select="${f.id}" ${f.locked ? 'disabled' : ''}>${f.locked ? bi('Terkunci', 'Locked') : state.selected.has(f.id) ? tr('deselect') : tr('selectRemove')}</button>
    </div>`;

    modal(f.name, content + triageBar + navBar + `<p class="muted" style="margin-top:8px">${bi('Media contoh simulasi browser. APK Android memutar dengan ExoPlayer & membaca berkas nyata.', 'Browser demo media. Android APK uses ExoPlayer on device files.')}</p>`,
      actionButton(bi('Kembali ke detail', 'Back to details'), 'modalAction', 'primary'), () => showFile(f, fromReview));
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
      document.querySelector('h1').textContent = state.kind === 'apk' ? tr('apkInstallers') : tr('filesTitle');
      document.querySelectorAll('[data-kind]').forEach(k => k.setAttribute('aria-pressed', String(k === b)));
      page();
      return;
    }
    if (b.dataset.pref) {
      const key = b.dataset.pref;
      send('setPrefs', {[key]: !state.prefs[key]});
      return;
    }
    if (b.dataset.catJump) { navigate('files', b.dataset.catJump, 'all', '', 'all'); return; }
    if (b.dataset.folderJump) { navigate('files', 'all', 'all', b.dataset.folderJump, 'all'); return; }
    if (b.dataset.sourceJump) { navigate('files', 'all', 'all', '', b.dataset.sourceJump); return; }
    if (b.dataset.qPreview) { send('previewQuarantine', {key: b.dataset.qPreview}); return; }
    if (b.dataset.restoreKey) { send('restoreQuarantine', {key: b.dataset.restoreKey}); return; }
    if (b.dataset.purgeKey) { send('purgeQuarantine', {key: b.dataset.purgeKey}); return; }
    if (b.hasAttribute('data-rec-preview')) {
      const id = Number(b.dataset.recPreview);
      const f = state.recRows.find(x => x.id === id);
      if (f) triggerPreview(f, state.recRows.map(x => x.id));
      return;
    }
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
      case 'viewList':
        state.viewMode = 'list';
        try { localStorage.setItem('lega-view-mode', 'list'); } catch (_) { }
        paintFiles();
        break;
      case 'viewGrid':
        state.viewMode = 'grid';
        try { localStorage.setItem('lega-view-mode', 'grid'); } catch (_) { }
        paintFiles();
        break;
      case 'history': showHistory(); break;
      case 'allFolders': showAllFolders(); break;
      case 'clearFolder': state.folder = ''; render(); break;
      case 'clearSource': state.source = 'all'; render(); break;
      case 'scan': if (!state.scanning && !state.removing) send('scan'); break;
      case 'browse': navigate('files', 'all', 'all', '', 'all'); break;
      case 'apks': navigate('files', 'apk', 'all', '', 'all'); break;
      case 'filterApkInstalled':
        state.scope = 'apk_installed';
        render();
        break;
      case 'copies': navigate('files', 'all', 'duplicates', '', 'all'); break;
      case 'junkView': navigate('files', 'all', 'junk', '', 'all'); break;
      case 'openRecommendations':
        if (state.summary) send('recommendations', {revision: state.summary.revision});
        break;
      case 'recAll':
        state.recChecked = new Set(state.recRows.map(f => f.id));
        paintRecModal();
        break;
      case 'recNone':
        state.recChecked.clear();
        paintRecModal();
        break;
      case 'confirmRecSelection': {
        const picked = state.recRows.filter(f => state.recChecked.has(f.id) && !f.locked).slice(0, 100);
        if (!picked.length) break;
        state.selected.clear();
        for (const f of picked) state.selected.set(f.id, f);
        closeModal();
        review();
        break;
      }
      case 'openQuarantine': send('quarantineList'); showQuarantineModal(); break;
      case 'restoreAllQ': send('restoreAllQuarantine'); break;
      case 'purgeAllQ': send('purgeAllQuarantine'); break;
      case 'undoLastQ':
        if (state.lastQuarantineKeys.length) {
          closeModal();
          send('undoQuarantine', {keys: state.lastQuarantineKeys});
          state.lastQuarantineKeys = [];
        }
        break;
      case 'goAbout': navigate('about'); break;
      case 'quickUpdate':
        navigate('about');
        if (state.updateConfig?.hasPendingApk) send('installPendingApk');
        else if (state.updateStatus?.apkUrl) send('downloadUpdate', {apkUrl: state.updateStatus.apkUrl, sha256: state.updateStatus.sha256 || ''});
        break;
      case 'findDuplicates': if (state.summary) send('duplicates', {revision: state.summary.revision}); break;
      case 'cancelDuplicates': send('cancelDuplicates'); break;
      case 'smartDupNewest': if (state.summary) send('smartDupSelect', {revision: state.summary.revision, policy: 'newest'}); break;
      case 'smartDupOldest': if (state.summary) send('smartDupSelect', {revision: state.summary.revision, policy: 'oldest'}); break;
      case 'selectVisible':
        if (state.summary) {
          send('selectVisible', {
            revision: state.summary.revision, kind: state.kind, query: state.query.trim(),
            folder: state.folder, source: state.source, scope: state.scope,
            sort: state.sort, min: state.min, olderDays: state.olderDays
          });
        }
        break;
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
          send('remove', {ids: [...state.selected.keys()], revision: state.summary.revision, quarantine: state.prefs.quarantineMode});
        }
        break;
      case 'demoPurgeConfirm':
        if (isDemo && state.summary && state.selected.size) {
          closeModal();
          send('remove', {ids: [...state.selected.keys()], revision: state.summary.revision, quarantine: false});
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
      case 'copyPath':
        if (activeFile && state.summary) send('copyPath', {id: activeFile.id, revision: state.summary.revision});
        break;
      case 'protect':
        if (activeFile && state.summary) send('protect', {id: activeFile.id, revision: state.summary.revision, locked: !activeFile.locked});
        break;
      case 'exportHistory': send('exportHistory'); break;
      case 'checkUpdate': send('checkUpdate'); break;
      case 'downloadUpdate':
        if (state.updateStatus?.apkUrl) send('downloadUpdate', {apkUrl: state.updateStatus.apkUrl, sha256: state.updateStatus.sha256 || ''});
        break;
      case 'installPendingApk': send('installPendingApk'); break;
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
    if (e.target.id === 'lang-select') { send('setPrefs', {lang: e.target.value}); return; }
    if (e.target.id === 'theme-select') { send('setPrefs', {theme: e.target.value}); return; }
    if (e.target.matches('[data-rec-select]')) {
      const id = Number(e.target.dataset.recSelect);
      if (e.target.checked) state.recChecked.add(id);
      else state.recChecked.delete(id);
      paintRecModal();
      return;
    }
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
      const items = $('modal').querySelectorAll('button:not(:disabled),input,select');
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
      case 'prefs': {
        const langChanged = d.lang && d.lang !== state.prefs.lang;
        state.prefs = d;
        if (langChanged || state.tab === 'about') render();
        else { updateChromeLabels(); selection(); }
        break;
      }
      case 'device': {
        const prior = state.device;
        state.device = d;
        $('device-name').textContent = d.model;
        if (state.tab === 'home' && (!prior || prior.capacity.free !== d.capacity.free || prior.capacity.total !== d.capacity.total || prior.lowSpace !== d.lowSpace)) render();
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
        state.summary = d; state.scanning = false;
        state.selected.clear(); state.rows = [];
        if (state.tab === 'files' || state.tab === 'home') render();
        announce(bi('Pemindaian selesai. ', 'Scan finished. ') + countWord(d.count, 'berkas ditemukan.', 'file found.', 'files found.'));
        break;
      case 'refreshFiles':
        if (state.tab === 'files' && d.revision === state.summary?.revision) page();
        break;
      case 'reset':
        closeModal(); state.summary = null; state.dup = null; state.dupWorking = false;
        state.rows = []; state.selected.clear(); state.scanning = false;
        render();
        break;
      case 'quarantine':
        state.quarantine = d;
        if (!$('modal-wrap').hidden && $('modal-title')?.textContent === tr('quarantineTitle')) {
          showQuarantineModal();
        } else if (state.tab === 'home' || state.tab === 'about') {
          render();
        }
        break;
      case 'recommendations':
        if (d.revision === state.summary?.revision) showRecommendationsModal(d);
        break;
      case 'protected':
        if (d.revision !== state.summary?.revision) break;
        for (const f of [...state.rows, ...(state.summary.top || []), ...state.selected.values()]) {
          if (f.id === d.id) f.locked = d.locked;
        }
        if (d.locked) state.selected.delete(d.id);
        if (activeFile?.id === d.id) { activeFile.locked = d.locked; showFile(activeFile, reviewing); }
        selection(); page();
        if (!activeFile) message(d.locked ? bi('Berkas dilindungi.', 'File protected.') : bi('Perlindungan dilepas.', 'Protection removed.'));
        break;
      case 'previewSelect':
        if (d.revision !== state.summary?.revision || !d.file) break;
        if (d.selected && !d.file.locked) state.selected.set(d.file.id, d.file);
        else state.selected.delete(d.file.id);
        selection();
        if (state.tab === 'files') paintFiles();
        break;
      case 'previewRemoved':
        if (d.revision !== state.summary?.revision) break;
        state.selected.delete(d.id);
        if (d.quarantined && d.qKeys?.length) state.lastQuarantineKeys = d.qKeys;
        selection();
        if (state.tab === 'files') page();
        break;
      case 'dupWorking':
        if (d.revision !== state.summary?.revision || state.scanning) break;
        state.dupCount = d.count;
        if (!state.dupWorking) { state.dupWorking = true; if (state.tab === 'files') render(); }
        if ($('dup-progress')) $('dup-progress').textContent = countWord(d.count, 'kandidat diperiksa.', 'candidate checked.', 'candidates checked.');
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
          ? countWord(d.rows.length, 'salinan ekstra dipilih', 'extra copy selected', 'extra copies selected') + (d.totalExtras > 100 ? ' (maks. 100 / ' + count(d.totalExtras) + ').' : '.')
          : bi('Tidak ada salinan ekstra yang dapat dipilih.', 'No extra copies available to select.'));
        break;
      case 'bulkSelected':
        if (d.revision !== state.summary?.revision) break;
        state.selected.clear();
        for (const f of d.rows || []) state.selected.set(f.id, f);
        selection(); paintFiles();
        message(d.rows?.length
          ? countWord(d.rows.length, 'berkas dipilih', 'file selected', 'files selected') + (d.totalSelectable > 100 ? ' (maks. 100 / ' + count(d.totalSelectable) + ').' : '.')
          : bi('Tidak ada berkas yang dapat dipilih (mungkin dilindungi).', 'No selectable files in view.'));
        break;
      case 'emptyDirs':
        if (d.revision !== state.summary?.revision) break;
        modal(bi('Folder kosong (', 'Empty folders (') + count(d.total) + ')',
          d.dirs?.length
            ? `<p class="muted">${bi('Menampilkan ', 'Showing ') + count(d.dirs.length) + bi(' dari ', ' of ') + countWord(d.total, 'folder yang benar-benar kosong.', 'truly empty folder.', 'truly empty folders.')}</p><div class="log review-list">${d.dirs.map(p => `<div class="log-row"><span class="break">${escape(p)}</span></div>`).join('')}</div>`
            : empty(bi('Tidak ada folder kosong', 'No empty folders'), bi('Semua folder pada penyimpanan bersama memiliki isi.', 'All folders in shared storage contain files.')),
          d.dirs?.length ? actionButton(tr('close'), 'dismiss') + actionButton(bi('Hapus folder kosong', 'Delete empty folders'), 'removeEmptyDirs', 'danger') : '');
        break;
      case 'page':
        if (d.token !== state.token || d.revision !== state.summary?.revision || state.tab !== 'files') break;
        state.rows = state.offset ? state.rows.concat(d.rows) : d.rows;
        state.total = d.total;
        paintFiles();
        break;
      case 'loadingApps': state.appBusy = true; state.appError = false; if (state.tab === 'apps') render(); break;
      case 'apps':
        state.apps = d; state.appBusy = false; state.appError = false;
        if (state.tab === 'apps' || state.tab === 'home') render();
        break;
      case 'appsError': state.apps = null; state.appBusy = false; state.appError = true; if (state.tab === 'apps') render(); break;
      case 'removing': state.removing = true; selection(); break;
      case 'removed':
        state.removing = false; state.selected.clear(); selection();
        state.lastQuarantineKeys = (d.result.quarantined && d.result.qKeys?.length) ? d.result.qKeys : [];
        modal(d.result.quarantined ? bi('Dipindahkan ke karantina', 'Moved to quarantine') : bi('Hasil pembersihan', 'Cleanup result'),
          details([
            [d.result.quarantined ? bi('Berkas dikarantina', 'Files quarantined') : bi('Berkas berhasil dihapus', 'Files deleted'), count(d.result.count)],
            [bi('Ukuran berkas', 'Total size'), size(d.result.bytes)]
          ]) +
          (d.failedNames.length ? '<h3>' + bi('Berkas yang gagal diproses', 'Failed files') + '</h3><ul>' + d.failedNames.map(n => '<li>' + escape(n) + '</li>').join('') + '</ul><p class="muted">' + bi('Berkas mungkin sudah berubah atau tidak bisa ditulis.', 'Files may have changed or cannot be modified.') + '</p>' : ''),
          (state.lastQuarantineKeys.length ? actionButton(tr('undoLast'), 'undoLastQ', 'secondary-btn', 'undo') : '') +
          (d.result.quarantined ? actionButton(tr('manageQBtn'), 'openQuarantine', 'secondary-btn', 'restore') : '') +
          actionButton(bi('Selesai', 'Done'), 'dismiss', 'primary'));
        break;
      case 'history': state.history = d; break;
      case 'updateConfig':
        state.updateConfig = d;
        if (state.tab === 'about') render();
        break;
      case 'updateStatus':
        state.updateStatus = d;
        state.updateProgress = null;
        updateChromeLabels();
        if (state.tab === 'about' || (state.tab === 'home' && d.state === 'available')) render();
        else if (d.state === 'available' && !d.silent) message(d.message);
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
