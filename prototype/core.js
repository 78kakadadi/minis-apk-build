(function () {
  const T = window.DSH_TOKENS;

  const ICONS = {
    menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
    search: '<circle cx="11" cy="11" r="6"/><path d="M16 16l4 4"/>',
    more: '<circle cx="5" cy="12" r="1.3"/><circle cx="12" cy="12" r="1.3"/><circle cx="19" cy="12" r="1.3"/>',
    moreH: '<circle cx="6" cy="12" r="1.3"/><circle cx="12" cy="12" r="1.3"/><circle cx="18" cy="12" r="1.3"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    send: '<path d="M12 19V5M6 11l6-6 6 6"/>',
    mic: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0014 0M12 18v3"/>',
    stop: '<rect x="7" y="7" width="10" height="10" rx="2"/>',
    chevR: '<path d="M9 6l6 6-6 6"/>',
    chevD: '<path d="M6 9l6 6 6-6"/>',
    chevU: '<path d="M6 15l6-6 6 6"/>',
    chevUD: '<path d="M8 9l4-4 4 4M8 15l4 4 4-4"/>',
    arrowL: '<path d="M15 5l-7 7 7 7"/>',
    chat: '<path d="M4 5h16v11H9l-5 4V5z"/>',
    terminal: '<rect x="3" y="4" width="18" height="16" rx="3"/><path d="M7 9l3 3-3 3M13 15h4"/>',
    folder: '<path d="M3 7a2 2 0 012-2h4l2 2h8a2 2 0 012 2v8a2 2 0 01-2 2H5a2 2 0 01-2-2V7z"/>',
    file: '<path d="M6 3h8l4 4v14H6z"/><path d="M14 3v4h4"/>',
    plugin: '<rect x="4" y="4" width="7" height="7" rx="1.6"/><rect x="13" y="4" width="7" height="7" rx="1.6"/><rect x="4" y="13" width="7" height="7" rx="1.6"/><rect x="13" y="13" width="7" height="7" rx="1.6"/>',
    share: '<circle cx="6" cy="12" r="2.2"/><circle cx="17" cy="6" r="2.2"/><circle cx="17" cy="18" r="2.2"/><path d="M8 11l7-4M8 13l7 4"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M19.1 4.9L17 7M7 17l-2.1 2.1"/>',
    globe: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 3.5 3 14.5 0 18M12 3c-3 3.5-3 14.5 0 18"/>',
    phone: '<rect x="7" y="2.5" width="10" height="19" rx="2.5"/><path d="M11 18.5h2"/>',
    laptop: '<rect x="4" y="5" width="16" height="11" rx="2"/><path d="M2 19h20"/>',
    server: '<rect x="3" y="4" width="18" height="7" rx="2"/><rect x="3" y="13" width="18" height="7" rx="2"/><path d="M7 7.5h.01M7 16.5h.01"/>',
    check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
    copy: '<rect x="8" y="8" width="12" height="12" rx="2.5"/><path d="M16 8V6a2 2 0 00-2-2H6a2 2 0 00-2 2v8a2 2 0 002 2h2"/>',
    refresh: '<path d="M20 12a8 8 0 11-2.6-5.9"/><path d="M20 4v5h-5"/>',
    bell: '<path d="M6 16V11a6 6 0 1112 0v5l2 2H4l2-2z"/><path d="M10 20a2 2 0 004 0"/>',
    lock: '<rect x="5" y="11" width="14" height="9" rx="2.5"/><path d="M8 11V8a4 4 0 018 0v3"/>',
    eye: '<path d="M2 12s3.6-6.5 10-6.5S22 12 22 12s-3.6 6.5-10 6.5S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
    trash: '<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/>',
    edit: '<path d="M4 20h4L20 8l-4-4L4 16v4z"/>',
    star: '<path d="M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9-5.2-2.8-5.2 2.8 1-5.9L3.5 9.7l5.9-.8z"/>',
    pin: '<path d="M9 3h6l-1 6 3 3v2H7v-2l3-3-1-6z"/><path d="M12 14v7"/>',
    image: '<rect x="3" y="5" width="18" height="14" rx="2.5"/><circle cx="8.5" cy="10" r="1.6"/><path d="M4 18l5-5 4 4 3-3 4 4"/>',
    clip: '<path d="M20 11.5l-8 8a5 5 0 01-7-7l9-9a3.5 3.5 0 015 5l-9 9a2 2 0 01-3-3l8-8"/>',
    play: '<path d="M8 5l11 7-11 7V5z"/>',
    pause: '<path d="M8 5v14M16 5v14"/>',
    download: '<path d="M12 4v11M7 11l5 5 5-5M5 20h14"/>',
    upload: '<path d="M12 20V9M7 12l5-5 5 5M5 4h14"/>',
    code: '<path d="M9 8l-5 4 5 4M15 8l5 4-5 4"/>',
    spark: '<path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"/>',
    layers: '<path d="M12 3l9 5-9 5-9-5 9-5z"/><path d="M3 13l9 5 9-5"/>',
    users: '<circle cx="9" cy="8" r="3.2"/><path d="M3 20c0-3.3 2.7-5.5 6-5.5s6 2.2 6 5.5"/><circle cx="17.5" cy="9.5" r="2.5"/><path d="M16 14.6c2.8.3 5 2.2 5 5.4"/>',
    calendar: '<rect x="3" y="5" width="18" height="16" rx="2.5"/><path d="M3 10h18M8 3v4M16 3v4"/>',
    bot: '<rect x="4" y="8" width="16" height="11" rx="3"/><path d="M12 4v4M9 13h.01M15 13h.01M9.5 16.5h5"/>',
    book: '<path d="M4 5a2 2 0 012-2h13v16H6a2 2 0 00-2 2V5z"/><path d="M4 19a2 2 0 012-2h13"/>',
    heart: '<path d="M12 20s-7-4.4-7-9.5A4 4 0 0112 7a4 4 0 017 3.5C19 15.6 12 20 12 20z"/>',
    grid: '<rect x="3" y="3" width="7" height="7" rx="1.6"/><rect x="14" y="3" width="7" height="7" rx="1.6"/><rect x="3" y="14" width="7" height="7" rx="1.6"/><rect x="14" y="14" width="7" height="7" rx="1.6"/>',
    link: '<path d="M10 14a4 4 0 006 .5l2-2a4 4 0 00-5.7-5.7l-1 1"/><path d="M14 10a4 4 0 00-6-.5l-2 2A4 4 0 0011.7 17l1-1"/>',
    qr: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><path d="M14 14h3v3h-3zM19 19h2v2h-2zM19 14h2M14 19v2"/>',
    key: '<circle cx="8" cy="14" r="4"/><path d="M11 11l9-9M17 5l3 3"/>',
    shield: '<path d="M12 3l8 3v6c0 5-3.4 8.3-8 9.5C7.4 20.3 4 17 4 12V6l8-3z"/>',
    warn: '<path d="M12 4l9 16H3z"/><path d="M12 10v4M12 17h.01"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/>',
    x: '<path d="M6 6l12 12M18 6L6 18"/>',
    filter: '<path d="M4 5h16l-6 7v6l-4 2v-8z"/>',
    sort: '<path d="M7 4v16M7 20l-3-3M7 20l3-3M17 20V4M17 4l-3 3M17 4l3 3"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5L19 19M19 5l-1.5 1.5M6.5 17.5L5 19"/>',
    moon: '<path d="M20 14.5A8 8 0 019.5 4a8 8 0 1010.5 10.5z"/>',
    palette: '<path d="M12 3a9 9 0 100 18c1.7 0 2.5-1.2 2.5-2.4 0-1.4-1-2-1-3.3 0-1.2 1-2.1 2.3-2.1H18a3 3 0 003-3c0-4-4-7.2-9-7.2z"/><circle cx="7.5" cy="11.5" r="1"/><circle cx="10.5" cy="7.5" r="1"/><circle cx="15" cy="8.5" r="1"/>',
    rocket: '<path d="M12 3c3.5 2 5.5 5.5 5.5 9.5L12 18l-5.5-5.5C6.5 8.5 8.5 5 12 3z"/><path d="M9 18l-2 3M15 18l2 3"/>',
    activity: '<path d="M3 12h4l2.5-7 5 14 2.5-7h4"/>',
    db: '<ellipse cx="12" cy="6" rx="8" ry="3"/><path d="M4 6v12c0 1.7 3.6 3 8 3s8-1.3 8-3V6M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3"/>',
    thumbUp: '<path d="M7 11v9H4v-9zM7 11l4-7a2 2 0 013 2v4h4a2 2 0 012 2.4l-1.2 6A2 2 0 0117 20H7"/>',
    thumbDown: '<path d="M17 13V4h3v9zM17 13l-4 7a2 2 0 01-3-2v-4H6a2 2 0 01-2-2.4l1.2-6A2 2 0 017 4h10"/>',
    comment: '<path d="M4 5h16v11H9l-5 4V5z"/>',
    cpu: '<rect x="7" y="7" width="10" height="10" rx="2"/><path d="M10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4"/>',
    wifi: '<path d="M3 9a14 14 0 0118 0M6.5 12.5a9 9 0 0111 0M10 16a4 4 0 014 0M12 19h.01"/>',
    split: '<rect x="3" y="4" width="18" height="16" rx="2.5"/><path d="M12 4v16"/>',
    expand: '<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/>',
    history: '<path d="M4 12a8 8 0 108-8H6"/><path d="M6 4v4h4M12 8v4l3 2"/>',
    send2: '<path d="M4 12l16-8-6 16-3-7z"/>',
    at: '<circle cx="12" cy="12" r="4"/><path d="M16 8v5a3 3 0 006 0v-1a10 10 0 10-4 8"/>',
    hash: '<path d="M5 9h14M5 15h14M10 4l-2 16M16 4l-2 16"/>',
    speed: '<path d="M12 15l4-5"/><path d="M4 18a9 9 0 1116 0"/>',
    memory: '<rect x="3" y="7" width="18" height="10" rx="2"/><path d="M7 11v2M11 11v2M15 11v2"/>',
    target: '<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3"/>',
    save: '<path d="M5 4h11l3 3v13H5z"/><path d="M8 4v5h7V4M8 20v-6h8v6"/>',
    folderOpen: '<path d="M3 7a2 2 0 012-2h4l2 2h8a2 2 0 012 2v2H3z"/><path d="M3 11h18l-2 8H5z"/>',
    wave: '<path d="M4 12h2l2-5 3 10 3-8 2 3h4"/>',
    camera: '<rect x="3" y="7" width="18" height="12" rx="2.5"/><circle cx="12" cy="13" r="3.4"/><path d="M8 7l1.5-2h5L16 7"/>',
    video: '<rect x="3" y="6" width="12" height="12" rx="2.5"/><path d="M15 10l6-3v10l-6-3z"/>',
    volume: '<path d="M4 9v6h4l5 4V5L8 9z"/><path d="M16 9a4 4 0 010 6"/>',
    bluetooth: '<path d="M7 8l10 8-5 4V4l5 4-10 8"/>',
    battery: '<rect x="3" y="8" width="16" height="8" rx="2"/><path d="M21 11v2"/>',
    signal: '<path d="M4 18v-3M9 18v-6M14 18V9M19 18V5"/>'
  };

  function icon(name, cls) {
    const p = ICONS[name] || ICONS.info;
    return '<svg class="icon ' + (cls || '') + '" viewBox="0 0 24 24">' + p + '</svg>';
  }

  const PAGES = [
    { id: 'splash', label: '启动页', group: '流程' },
    { id: 'firstrun', label: '首启选择', group: '流程' },
    { id: 'sessions', label: '对话列表', group: '核心' },
    { id: 'chat', label: '聊天', group: '核心' },
    { id: 'panel', label: '右侧面板（信息 / 插件）', group: '核心' },
    { id: 'hosts', label: '切换主机', group: '核心' },
    { id: 'models', label: '模型与渠道', group: '核心' },
    { id: 'agent', label: 'Agent 列表', group: '核心' },
    { id: 'web', label: '网页版（宿主前端）', group: '核心' },
    { id: 'features', label: '全部功能', group: '核心' },
    { id: 'terminal', label: '终端', group: '能力' },
    { id: 'workspace', label: '工作区', group: '能力' },
    { id: 'plugins', label: '插件市场', group: '能力' },
    { id: 'mcp', label: '连接器与 MCP', group: '能力' },
    { id: 'phonecontrol', label: '手机操控', group: '能力' },
    { id: 'schedules', label: '自动化任务', group: '能力' },
    { id: 'bots', label: 'DS Bot', group: '能力' },
    { id: 'share', label: '分享与回放', group: '能力' },
    { id: 'hive', label: '蜂巢', group: '社区' },
    { id: 'tavern', label: '酒馆', group: '社区' },
    { id: 'pets', label: '宠物与创意工坊', group: '社区' },
    { id: 'companion', label: '伙伴小屋 / 门廊 / 鲸屿', group: '社区' },
    { id: 'settings', label: '设置', group: '系统' },
    { id: 'interface', label: '设置 › 界面', group: '系统' },
    { id: 'theme', label: '设置 › 主题', group: '系统' },
    { id: 'engine', label: '设置 › 本机引擎', group: '系统' },
    { id: 'linuxsandbox', label: 'Linux 沙盒（DSH 可调用）', group: '系统' },
    { id: 'sandbox', label: '设置 › 沙盒与移植版', group: '系统' },
    { id: 'remote', label: '设置 › 远程主机', group: '系统' },
    { id: 'diagnostics', label: '设置 › 诊断', group: '系统' },
    { id: 'about', label: '设置 › 关于', group: '系统' },
    { id: 'states', label: '全局状态样例', group: '系统' },
    { id: 'ds', label: '设计系统', group: '系统' }
  ];

  const VIEWS = [
    { id: 'default', label: '默认态' },
    { id: 'empty', label: '空' },
    { id: 'loading', label: '加载' },
    { id: 'error', label: '错误' },
    { id: 'offline', label: '离线' },
    { id: 'unconfigured', label: '未配置' },
    { id: 'permissionDenied', label: '权限拒绝' },
    { id: 'connecting', label: '连接中' },
    { id: 'experimental', label: '实验功能' },
    { id: 'dangerConfirm', label: '危险确认' },
    { id: 'permissionExplain', label: '权限说明' },
    { id: 'logPreview', label: '日志预览' }
  ];

  const ACCENTS = [
    { id: 'wulan', name: '雾蓝', color: '#4B67B4' },
    { id: 'daiqing', name: '黛青', color: '#236185' },
    { id: 'muzi', name: '暮紫', color: '#736291' },
    { id: 'songshi', name: '松石', color: '#347770' },
    { id: 'hupo', name: '琥珀', color: '#8E6636' },
    { id: 'shimo', name: '石墨', color: '#2B2F37' }
  ];

  const params = new URLSearchParams(location.search);
  const state = {
    page: params.get('page') || 'chat',
    skin: params.get('skin') || 'dshgo',
    view: params.get('view') || 'default',
    theme: params.get('theme') || 'light',
    accent: params.get('accent') || 'wulan',
    viewport: params.get('viewport') || 'mobile',
    capture: params.get('capture') === '1',
    phase: params.get('phase') || 'idle',
    panelTab: params.get('tab') || 'info',
    overlay: params.get('overlay') || '',
    host: params.get('host') || 'local',
    mode: params.get('mode') || 'native',
    sandboxEnabled: true,
    caps: { 'session.read': true, 'session.write': true, 'model.invoke': true, 'tool.invoke': true, 'fs.read': true, 'fs.write': false, 'net.outbound': false, 'share.export': false, 'audit.export': false, 'web.serve': true },
    overlayStack: [],
    stack: []
  };

  function h(tag, attrs) {
    const a = attrs ? Object.keys(attrs).map(function (k) { return ' ' + k + '="' + attrs[k] + '"'; }).join('') : '';
    let inner = '';
    for (let i = 2; i < arguments.length; i++) {
      const part = arguments[i];
      if (part === null || part === undefined || part === false) continue;
      inner += part;
    }
    return '<' + tag + a + '>' + inner + '</' + tag + '>';
  }

  function capsule(text, dotCls) {
    return h('span', { class: 'status-capsule' }, (dotCls ? h('i', { class: 'dot ' + dotCls }) : '') + text);
  }

  function row(o) {
    const cls = 'row' + (o.danger ? ' danger' : '') + (o.disabled ? ' disabled' : '');
    return h('div', { class: cls, 'data-go': o.go || '' },
      (o.lead ? h('span', { class: 'lead' }, icon(o.lead)) : '') +
      h('div', { class: 'txt' }, h('div', { class: 'n' }, o.n) + (o.d ? h('div', { class: 'd' }, o.d) : '')) +
      (o.val ? h('span', { class: 'val' }, o.val) : '') +
      (o.right || '') +
      (o.chev === false ? '' : h('span', { class: 'chev' }, icon('chevR', 's')))
    );
  }

  function listCard(rows) {
    return h('div', { class: 'list-card' }, rows.join(''));
  }

  function sectionTitle(t) {
    return h('div', { class: 'section-title' }, t);
  }

  function banner(kind, text, act) {
    const ic = kind === 'err' ? 'warn' : kind === 'warn' ? 'warn' : kind === 'off' ? 'wifi' : 'info';
    return h('div', { class: 'banner ' + kind }, icon(ic, 's') + h('span', null, text) + (act ? h('button', { class: 'act' }, act) : ''));
  }

  function emptyState(o) {
    return h('div', { class: 'empty' },
      h('div', { class: 'ico' }, icon(o.icon || 'chat', 'l')) +
      h('div', { class: 't' }, o.t) +
      (o.code ? h('div', { class: 'code-chip' }, o.code) : '') +
      h('div', { class: 'd' }, o.d) +
      h('div', { class: 'btn-row', style: 'justify-content:center' }, (o.primary ? h('button', { class: 'btn primary' }, o.primary) : '') + (o.secondary ? h('button', { class: 'btn' }, o.secondary) : ''))
    );
  }

  function skeleton(n, hgt) {
    let out = '';
    for (let i = 0; i < n; i++) {
      out += h('div', { class: 'skeleton', style: 'height:' + (hgt || 44) + 'px;margin-bottom:10px' });
    }
    return out;
  }

  function kv(k, v, link) {
    return h('div', { class: 'kv' }, h('span', { class: 'k' }, k) + h('span', { class: 'v' + (link ? ' link' : '') }, v));
  }

  function sw(on) {
    return h('button', { class: 'switch' + (on ? ' on' : '') }, '<i></i>');
  }

  function seg(items, active) {
    return h('div', { class: 'seg' }, items.map(function (it) {
      return h('button', { class: it.id === active ? 'active' : '' }, it.label);
    }).join(''));
  }

  function topbar(o) {
    return h('div', { class: 'topbar' },
      (o.left || '') +
      (o.title ? h('div', { class: 'title-capsule' }, h('div', { class: 't' }, o.title) + (o.sub ? h('div', { class: 's' }, (o.dot ? h('i', { class: 'dot ' + o.dot }) : '') + o.sub) : '')) : '') +
      h('div', { class: 'spacer' }) +
      (o.right || '')
    );
  }

  function dialog(o) {
    return h('div', { class: 'dialog-mask' },
      h('div', { class: 'dialog' },
        h('div', { class: 't' }, o.t) +
        h('div', { class: 'b' }, o.b) +
        h('div', { class: 'acts' }, (o.acts || []).map(function (a, i) {
          return h('button', { class: 'btn block ' + (i === 0 ? (o.danger ? 'danger' : 'primary') : ''), 'data-close': '1' }, a);
        }).join(''))
      )
    );
  }

  function sheet(o) {
    return h('div', { class: 'sheet-mask' },
      h('div', { class: 'sheet' },
        h('div', { class: 'handle' }) +
        h('div', { class: 'sheet-head' }, h('div', { class: 't' }, o.t) + (o.close ? h('button', { class: 'icon-btn-plain', 'data-close': '1' }, icon('x', 's')) : '')) +
        (o.body || '')
      )
    );
  }

  function statusbar(center) {
    return h('div', { class: 'statusbar' },
      h('span', null, '20:16') +
      (center || '') +
      h('div', { class: 'sb-right' }, icon('signal', 's') + icon('wifi', 's') + icon('battery', 's'))
    );
  }

  function statePane(view, ctx) {
    const c = ctx || {};
    switch (view) {
      case 'empty':
        return emptyState({ icon: c.icon || 'chat', t: c.t || '还没有对话', d: c.d || '点「新对话」开始，或先在设置里连上一台主机。', primary: '新对话', secondary: '连接主机' });
      case 'loading':
        return h('div', { class: 'section', style: 'padding-top:16px' }, skeleton(5, c.h || 52));
      case 'error':
        return emptyState({ icon: 'warn', t: c.t || '加载失败', code: c.code || 'DSH-E-2001', d: c.d || '主机没有回应。请检查网络后重试，或到诊断页查看错误码。', primary: '重试', secondary: '诊断' });
      case 'offline':
        return h('div', null, banner('off', '离线 · 历史可读，发送已暂停', '重连') + emptyState({ icon: 'wifi', t: '当前离线', d: '网络恢复后会自动重连并续上未完成的流。', primary: '重试', secondary: '诊断' }));
      case 'unconfigured':
        return emptyState({ icon: 'key', t: c.t || '还没有配置模型渠道', d: c.d || '填一次 API Key 就能共享给兼容的 Agent。', primary: '去配置', secondary: '稍后' });
      case 'permissionDenied':
        return emptyState({ icon: 'lock', t: c.t || '没有权限', code: c.code || 'DSH-E-3004', d: c.d || '需要通知权限才能在后台提醒你一轮完成或等你确认。', primary: '去开启', secondary: '受限模式说明' });
      case 'connecting':
        return h('div', null, banner('info', '正在连接主机 · 本机', '取消') + h('div', { class: 'section', style: 'padding-top:16px' }, skeleton(4, 52)));
      case 'experimental':
        return h('div', { class: 'section', style: 'padding-top:16px' },
          h('div', { class: 'card', style: 'border:1px dashed var(--status-experimental)' },
            h('div', { class: 'card-head' }, icon('spark', 's') + '实验功能' + h('span', { class: 'status-capsule exp', style: 'margin-left:auto' }, '实验')),
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '该能力仍在验证，可能在部分设备上不可用或行为不一致。首次启用需确认风险。'),
            h('div', { class: 'btn-row', style: 'margin-top:12px' }, h('button', { class: 'btn primary' }, '我已了解，启用'), h('button', { class: 'btn' }, '取消'))
          )
        );
      case 'dangerConfirm':
        return dialog({ t: c.t || '永久删除这个对话？', b: c.b || '将删除主机上的对话记录与随附子代理对话，工作目录与产出文件保留。此操作不可恢复。', danger: true, acts: ['永久删除', '取消'] });
      case 'permissionExplain':
        return dialog({ t: c.t || '手机操控需要这些权限', b: c.b || '无障碍服务：读取屏幕内容并模拟点按。开启后 AI 可以在你的手机上执行操作，密码、验证码与付款界面默认交还给你。', acts: ['去开启', '暂不开启'] });
      case 'logPreview':
        return dialog({ t: '导出脱敏日志', b: '将导出前 50 行预览。脱敏已开启且不可关闭，密钥与凭据不会出现在导出内容里。', acts: ['导出并分享', '取消'] });
      default:
        return '';
    }
  }

  function stateOverlay(view, ctx) {
    if (view === 'dangerConfirm' || view === 'permissionExplain' || view === 'logPreview') {
      return statePane(view, ctx);
    }
    return '';
  }

  window.PROTO = {
    T: T, ICONS: ICONS, PAGES: PAGES, VIEWS: VIEWS, ACCENTS: ACCENTS, state: state,
    icon: icon, h: h, capsule: capsule, row: row, listCard: listCard, sectionTitle: sectionTitle,
    banner: banner, emptyState: emptyState, skeleton: skeleton, kv: kv, sw: sw, seg: seg,
    topbar: topbar, dialog: dialog, sheet: sheet, statusbar: statusbar,
    statePane: statePane, stateOverlay: stateOverlay
  };
})();
