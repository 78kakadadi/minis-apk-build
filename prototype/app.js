(function () {
  const P = window.PROTO;
  const h = P.h, icon = P.icon;
  const s = P.state;

  function panelControls() {
    const groups = {};
    P.PAGES.forEach(function (p) {
      if (!groups[p.group]) groups[p.group] = [];
      groups[p.group].push(p);
    });
    let out = '';
    Object.keys(groups).forEach(function (g) {
      out += '<div class="proto-group"><p class="proto-label">' + g + '</p><div class="proto-seg">';
      groups[g].forEach(function (p) {
        out += '<button data-set-page="' + p.id + '"' + (p.id === s.page ? ' class="active"' : '') + '>' + p.label + '</button>';
      });
      out += '</div></div>';
    });
    return out;
  }

  function viewControls() {
    return P.VIEWS.map(function (v) {
      return '<button data-set-view="' + v.id + '"' + (v.id === s.view ? ' class="active"' : '') + '>' + v.label + '</button>';
    }).join('');
  }

  function phaseControls() {
    const phases = [
      { id: 'idle', label: '已完成' },
      { id: 'generating', label: '生成中' },
      { id: 'queue', label: '插话 / 排队' },
      { id: 'approval', label: '授权卡' },
      { id: 'question', label: '提问卡' },
      { id: 'timeline', label: '时间线' }
    ];
    return phases.map(function (p) {
      return '<button data-set-phase="' + p.id + '"' + (p.id === s.phase ? ' class="active"' : '') + '>' + p.label + '</button>';
    }).join('');
  }

  function accentControls() {
    return P.ACCENTS.map(function (a) {
      return '<button data-set-accent="' + a.id + '" class="' + (a.id === s.accent ? 'active' : '') + '" style="background:' + a.color + '" title="' + a.name + '"></button>';
    }).join('');
  }

  function buildPanel() {
    return h('aside', { class: 'proto-panel' },
      h('div', { class: 'proto-brand' },
        h('div', { class: 'proto-logo' }, 'DS'),
        h('div', null, h('h1', null, 'DSH 原型 · DSH Go 形态'))
      ),
      '<p class="proto-sub">v0.1.1-ui-beta · 网页原型（设计确认稿）<br />仅用于确认结构与视觉，不打包进最终 App；核心 UI 由 Compose 原生实现。网页版为宿主自写前端。</p>',
      '<div class="proto-group"><p class="proto-label">皮肤</p><div class="proto-seg">' +
        '<button data-set-skin="dshgo"' + (s.skin === 'dshgo' ? ' class="active"' : '') + '>DSH Go</button>' +
        '<button data-set-skin="m3"' + (s.skin === 'm3' ? ' class="active"' : '') + '>Material 3</button>' +
        '<button data-set-skin="glass"' + (s.skin === 'glass' ? ' class="active"' : '') + '>Liquid Glass</button>' +
        '</div></div>' +
      '<div class="proto-group"><p class="proto-label">明暗</p><div class="proto-seg">' +
        '<button data-set-theme="light"' + (s.theme === 'light' ? ' class="active"' : '') + '>浅色</button>' +
        '<button data-set-theme="dark"' + (s.theme === 'dark' ? ' class="active"' : '') + '>深色</button>' +
        '<button data-set-theme="system">跟随系统</button></div></div>',
      '<div class="proto-group"><p class="proto-label">配色</p><div class="proto-dots">' + accentControls() + '</div></div>',
      '<div class="proto-group"><p class="proto-label">视口</p><div class="proto-seg">' +
        '<button data-set-viewport="mobile"' + (s.viewport === 'mobile' ? ' class="active"' : '') + '>360×800</button>' +
        '<button data-set-viewport="tablet"' + (s.viewport === 'tablet' ? ' class="active"' : '') + '>平板 1040×820</button>' +
        '<button data-set-viewport="landscape"' + (s.viewport === 'landscape' ? ' class="active"' : '') + '>横屏 800×360</button>' +
        '</div></div>',
      '<div class="proto-group"><p class="proto-label">聊天阶段</p><div class="proto-seg">' + phaseControls() + '</div></div>',
      '<div class="proto-group"><p class="proto-label">状态</p><div class="proto-seg">' + viewControls() + '</div></div>',
      panelControls(),
      '<p class="proto-note">截图模式：在地址后加 <code>?capture=1</code>，例如<br /><code>index.html?page=chat&theme=dark&accent=wulan&capture=1</code></p>'
    );
  }

  function roots() {
    return ['chat'];
  }

  function fallbackBack(page) {
    const inSettings = ['interface', 'theme', 'engine', 'linuxsandbox', 'sandbox', 'remote', 'diagnostics', 'about', 'plugins', 'mcp', 'phonecontrol', 'schedules', 'pets'];
    if (inSettings.indexOf(page) !== -1) return 'settings';
    return 'chat';
  }

  function goBack() {
    if (s.overlay) { s.overlay = ''; return; }
    if (s.view !== 'default') { s.view = 'default'; return; }
    if (s.stack.length > 0) {
      s.page = s.stack.pop();
      return;
    }
    s.page = fallbackBack(s.page);
  }

  function closeLayers() {
    if (s.overlay) {
      s.overlay = '';
      return;
    }
    if (s.view !== 'default') {
      s.view = 'default';
      return;
    }
  }

  function renderDevice() {
    let main;
    if (s.skin !== 'dshgo' && P.legacy) {
      main = P.legacy.resolve(s);
    } else {
      const pageFn = P.pages[s.page] || P.pages.chat;
      main = pageFn(s);
    }
    let extra = '';
    if (s.viewport !== 'mobile' && (s.page === 'chat' || s.page === 'panel')) {
      extra = P.sidebar();
    }
    const isDs = s.page === 'ds';
    return h('div', { class: 'device', 'data-viewport': s.viewport },
      (isDs ? '' : P.statusbar()) +
      h('div', { class: 'app' }, extra + main)
    );
  }

  function render() {
    document.body.setAttribute('data-skin', s.skin);
    document.body.setAttribute('data-theme', s.theme === 'dark' ? 'dark' : 'light');
    document.body.setAttribute('data-accent', s.accent);
    document.body.setAttribute('data-capture', s.capture ? '1' : '0');
    document.body.setAttribute('data-viewport', s.viewport);
    const shell = document.getElementById('protoShell');
    shell.innerHTML = buildPanel() + h('div', { class: 'proto-stage' }, renderDevice());
    if (s.page === 'chat' && s.phase !== 'idle') {
      const sc = shell.querySelector('.device .pane .scroll');
      if (sc) sc.scrollTop = sc.scrollHeight;
    }
  }

  document.addEventListener('click', function (e) {
    const t = e.target.closest('[data-set-page],[data-set-view],[data-set-theme],[data-set-accent],[data-set-viewport],[data-set-phase],[data-go],[data-tab],[data-overlay],[data-theme-btn],[data-accent],[data-set-skin],[data-close],[data-back]');
    if (!t) return;
    const d = t.dataset;
    if (d.setPage) { if (d.setPage !== s.page) { s.stack.push(s.page); } s.page = d.setPage; s.overlay = ''; s.view = 'default'; }
    if (d.setView) { s.view = d.setView; }
    if (d.setTheme) { s.theme = d.setTheme; }
    if (d.setSkin) { s.skin = d.setSkin; }
    if (d.themeBtn) { s.theme = d.themeBtn; }
    if (d.setAccent) { s.accent = d.setAccent; }
    if (d.accent) { s.accent = d.accent; }
    if (d.setViewport) { s.viewport = d.setViewport; }
    if (d.setPhase) { s.phase = d.setPhase; s.page = 'chat'; }
    if (d.tab) { s.panelTab = d.tab; }
    if (d.overlay) { s.overlay = s.overlay === d.overlay ? '' : d.overlay; }
    if (d.go) {
      if (d.go !== s.page) { s.stack.push(s.page); }
      s.page = d.go; s.overlay = ''; s.view = 'default';
    }
    if (d.close) { closeLayers(); }
    if (d.back) { goBack(); }
    render();
  });

  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') {
      goBack();
      render();
    }
  });

  window.PROTO_RENDER = render;
  render();
})();
