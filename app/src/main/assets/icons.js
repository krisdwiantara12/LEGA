(() => {
  const paths = {
    layers: 'M3 8 L12 3.5 21 8 12 12.5 Z M3 12 L12 16.5 21 12 M3 16 L12 20.5 21 16',
    phone: 'M8 3 H16 Q18 3 18 5 V19 Q18 21 16 21 H8 Q6 21 6 19 V5 Q6 3 8 3 Z M11 18 H13',
    dashboard: 'M3.5 3.5 H10 V11.5 H3.5 Z M14 3.5 H20.5 V8 H14 Z M3.5 15.5 H10 V20.5 H3.5 Z M14 12 H20.5 V20.5 H14 Z',
    folder: 'M3 8 V6 Q3 4.5 5 4.5 H9.8 L12 7.5 H19 Q21 7.5 21 9.5 V18 Q21 20 19 20 H5 Q3 20 3 18 Z M3 10.5 H21',
    apps: 'M3.5 3.5 H10 V10 H3.5 Z M14 3.5 H20.5 V10 H14 Z M3.5 14 H10 V20.5 H3.5 Z M14 14 H20.5 V20.5 H14 Z',
    grid: 'M3.5 3.5 H10 V10 H3.5 Z M14 3.5 H20.5 V10 H14 Z M14 14 H20.5 V20.5 H14 Z M3.5 14 H10 V20.5 H3.5 Z',
    list: 'M8 6 H20.5 M8 12 H20.5 M8 18 H20.5 M3.5 6 H4 M3.5 12 H4 M3.5 18 H4',
    info: 'M12 3 A9 9 0 1 1 12 21 A9 9 0 1 1 12 3 Z M12 10.5 V16.5 M12 7.5 V7.7',
    history: 'M3.5 11 A8.5 8.5 0 1 1 5.8 18 M2.5 5.5 V11 H8 M12 7 V12 L15.5 14',
    scan: 'M3 9 V5 Q3 3 5 3 H9 M15 3 H19 Q21 3 21 5 V9 M21 15 V19 Q21 21 19 21 H15 M9 21 H5 Q3 21 3 19 V15 M4 12 H20',
    rank: 'M4 6 H20 M4 12 H15 M4 18 H10',
    apk: 'M11 21.5 Q12 22 13 21.5 L20 17.6 Q21 17 21 16 V8 Q21 7 20 6.4 L13 2.5 Q12 2 11 2.5 L4 6.4 Q3 7 3 8 V16 Q3 17 4 17.6 Z M12 22 V12 M3.4 7 L12 12 L20.6 7',
    chevron: 'M9 6 L15 12 9 18',
    close: 'M6 6 L18 18 M18 6 L6 18',
    search: 'M16.4 10.3 A6.1 6.1 0 1 1 4.2 10.3 A6.1 6.1 0 1 1 16.4 10.3 M15 15 L20.5 20.5',
    video: 'M4 4 H20 V20 H4 Z M9.5 8 L15.5 12 9.5 16 Z',
    photo: 'M3.5 4.5 H20.5 V19.5 H3.5 Z M4 17 L9.5 11.5 14 16 16.5 13.5 20.5 17.5 M15.5 8.5 H15.6',
    audio: 'M9 16 V6 L19 4 V14 M9 16 A3 2.5 0 1 1 3 16 A3 2.5 0 1 1 9 16 M19 14 A3 2.5 0 1 1 13 14 A3 2.5 0 1 1 19 14',
    archive: 'M3 5 H21 V10 H3 Z M5 10 V20 H19 V10 M9 13 H15',
    doc: 'M5 3 H14 L19 8 V21 H5 Z M14 3 V8 H19 M8 12 H16 M8 16 H14',
    other: 'M5 3 H14 L19 8 V21 H5 Z M14 3 V8 H19',
    lock: 'M5 10 H19 V20 H5 Z M8 10 V7 A4 4 0 0 1 16 7 V10 M12 14 V16',
    shield: 'M20 13 C20 18 16.5 20.5 12 22 C7.5 20.5 4 18 4 13 V6 L12 2.5 L20 6 Z',
    shieldCheck: 'M20 13 C20 18 16.5 20.5 12 22 C7.5 20.5 4 18 4 13 V6 L12 2.5 L20 6 Z M9 12 L11 14 L15.5 9.5',
    trash: 'M3 6 H21 M9 6 V3 H15 V6 M6 6 L7 21 H17 L18 6 M10 10 V17 M14 10 V17',
    refresh: 'M20 10 A8 8 0 1 0 19.2 16 M20.5 4 V10 H14.5',
    sort: 'M5 5 H19 M5 11 H15 M5 17 H11',
    check: 'M4 12 L10 18 20 6',
    checkBox: 'M9 11 L12 14 20 6 M20 12 V19 Q20 20.5 18.5 20.5 H5.5 Q4 20.5 4 19 V6 Q4 4.5 5.5 4.5 H15',
    moon: 'M20 14.5 A8.5 8.5 0 1 1 9.5 4 A7 7 0 0 0 20 14.5 Z',
    sun: 'M12 7 A5 5 0 1 1 12 17 A5 5 0 1 1 12 7 Z M12 2 V4 M12 20 V22 M4.9 4.9 L6.3 6.3 M17.7 17.7 L19.1 19.1 M2 12 H4 M20 12 H22 M4.9 19.1 L6.3 17.7 M17.7 6.3 L19.1 4.9',
    share: 'M20.5 5 A2.5 2.5 0 1 1 15.5 5 A2.5 2.5 0 1 1 20.5 5 M8.5 12 A2.5 2.5 0 1 1 3.5 12 A2.5 2.5 0 1 1 8.5 12 M20.5 19 A2.5 2.5 0 1 1 15.5 19 A2.5 2.5 0 1 1 20.5 19 M8.2 10.7 L15.8 6.3 M8.2 13.3 L15.8 17.7',
    external: 'M18 13 V19 Q18 20.5 16.5 20.5 H5.5 Q4 20.5 4 19 V8 Q4 6.5 5.5 6.5 H11 M15 3.5 H20.5 V9 M10 14 L20.5 3.5',
    download: 'M12 3 V15 M7 10 L12 15 17 10 M4 19 H20',
    broom: 'M15 4 L19 8 11 16 7 12 Z M7 12 L3 20 H10 L11 16',
    eye: 'M2.5 12 Q12 5 21.5 12 Q12 19 2.5 12 Z M14.8 12 A2.8 2.8 0 1 1 9.2 12 A2.8 2.8 0 1 1 14.8 12',
    settings: 'M12 9 A3 3 0 1 1 12 15 A3 3 0 1 1 12 9 M10.6 2.5 H13.4 L13.9 5.1 L15.5 5.8 L17.7 4.3 L19.7 6.3 L18.2 8.5 L18.9 10.1 L21.5 10.6 V13.4 L18.9 13.9 L18.2 15.5 L19.7 17.7 L17.7 19.7 L15.5 18.2 L13.9 18.9 L13.4 21.5 H10.6 L10.1 18.9 L8.5 18.2 L6.3 19.7 L4.3 17.7 L5.8 15.5 L5.1 13.9 L2.5 13.4 V10.6 L5.1 10.1 L5.8 8.5 L4.3 6.3 L6.3 4.3 L8.5 5.8 L10.1 5.1 Z',
    restore: 'M4 12 A8 8 0 1 0 7 5.7 M4 4 V9.5 H9.5',
    undo: 'M9 14 L4 9 9 4 M4 9 H14.5 A5.5 5.5 0 0 1 20 14.5 A5.5 5.5 0 0 1 14.5 20 H11',
    copy: 'M9 9 H20 V20 H9 Z M5 15 H4 V4 H15 V5',
    alert: 'M12 3.5 L21 19.5 H3 Z M12 9.5 V13.8 M12 16.6 V16.8',
    chat: 'M4 5.5 H20 V16.5 H9.5 L5 20 V16.5 H4 Z M8 10 H16 M8 13 H13',
    book: 'M4 19 Q4 16.5 6.5 16.5 H20 M6.5 2.5 H20 V21.5 H6.5 Q4 21.5 4 19 V5 Q4 2.5 6.5 2.5 Z'
  };
  function prepare(canvas, width, height) {
    const scale = Math.min(window.devicePixelRatio || 1, 3);
    canvas.width = width * scale;
    canvas.height = height * scale;
    const ctx = canvas.getContext('2d');
    ctx.scale(scale, scale);
    return ctx;
  }
  function decorate(parent = document) {
    parent.querySelectorAll('[data-icon]').forEach(host => {
      const key = host.dataset.icon;
      if (!paths[key]) return;
      host.textContent = '';
      const canvas = document.createElement('canvas');
      canvas.setAttribute('aria-hidden', 'true');
      const size = Number(host.dataset.size || 22);
      canvas.style.width = size + 'px';
      canvas.style.height = size + 'px';
      const ctx = prepare(canvas, size, size);
      ctx.scale(size / 24, size / 24);
      ctx.strokeStyle = getComputedStyle(host).color;
      ctx.lineWidth = key === 'layers' ? 2.1 : 1.85;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.stroke(new Path2D(paths[key]));
      host.append(canvas);
    });
  }
  function disk(canvas) {
    const ctx = prepare(canvas, 150, 118);
    function face(path, fill, stroke) {
      const shape = new Path2D(path);
      ctx.fillStyle = fill; ctx.fill(shape);
      ctx.strokeStyle = stroke; ctx.lineWidth = 1.2; ctx.lineJoin = 'round'; ctx.stroke(shape);
    }
    for (let i = 0; i < 3; i++) {
      ctx.save(); ctx.translate(0, -i * 16);
      const y = 79;
      face('M12 72 L78 96 L139 72 L139 84 L78 109 L12 85 Z', i === 2 ? '#a5c779' : '#769672', '#234c39');
      face('M78 96 L139 72 L139 84 L78 109 Z', i === 2 ? '#81a56a' : '#5c7f63', '#234c39');
      face('M12 72 L73 47 L139 72 L78 97 Z', i === 2 ? '#dfefaa' : '#a4bd8d', '#234c39');
      ctx.fillStyle = '#284e3a'; ctx.beginPath(); ctx.ellipse(26, y + 3, 2.1, 1.4, .35, 0, Math.PI * 2); ctx.fill();
      ctx.restore();
    }
    ctx.strokeStyle = '#8da471'; ctx.lineWidth = 1;
    ctx.stroke(new Path2D('M36 40 L73 25 L113 40 L77 55 Z M59 43 L77 50 92 44'));
  }
  window.LegaIcons = {decorate, disk};
})();
