(function () {
  const P = window.PROTO;
  const h = P.h, icon = P.icon, row = P.row, listCard = P.listCard, capsule = P.capsule;
  const L = (P.legacy = {});

  function topbar(title, sub, right) {
    return h('div', { class: 'topbar' },
      h('button', { class: 'circle-btn', 'data-back': '1', title: '返回', style: 'margin-right:2px' }, icon('arrowL', 's')) +
      h('div', { style: 'min-width:0;flex:1' }, h('div', { style: 'font-size:19px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis' }, title) + (sub ? h('div', { style: 'font-size:12px;color:var(--on-surface-variant)' }, sub) : '')),
      right || ''
    );
  }

  function bottomNav(active) {
    const items = [['chat', '会话', 'chat'], ['plugin', '插件', 'plugins'], ['share', '分享', 'share'], ['settings', '设置', 'settings']];
    return h('div', { class: 'bottom-nav' }, items.map(function (it) {
      return h('button', { class: 'nav-item' + (it[0] === active ? ' active' : ''), 'data-go': it[2] },
        h('span', { class: 'pill' }, icon(it[2] === 'chat' ? 'chat' : it[2] === 'plugins' ? 'plugin' : it[2] === 'share' ? 'share' : 'settings', 's')),
        it[1]);
    }).join(''));
  }

  L.sessions = function (s) {
    if (s.view !== 'default') {
      return h('div', { class: 'pane' }, topbar('会话', '本机'), h('div', { class: 'scroll' }, P.statePane(s.view)), bottomNav('chat'));
    }
    return h('div', { class: 'pane' },
      topbar('会话', '本机', h('button', { class: 'circle-btn', 'data-go': 'chat' }, icon('plus', 's'))),
      h('div', { class: 'section', style: 'padding-top:8px' }, h('div', { class: 'search-box', style: 'margin:0 0 10px' }, icon('search', 's') + '搜索会话')),
      h('div', { class: 'chips', style: 'padding:0 12px 8px' },
        h('span', { class: 'chip active' }, '全部'), h('span', { class: 'chip' }, '未读'), h('span', { class: 'chip' }, '错误'), h('span', { class: 'chip' }, '置顶')),
      h('div', { class: 'scroll' },
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'chat', n: '10 月花销表', d: '2 分钟前 · 本机', val: '运行中' }),
          row({ lead: 'chat', n: '修复登录按钮重复提交', d: '昨天 · 本机', val: '已完成' }),
          row({ lead: 'chat', n: '给周报加一页图表', d: '昨天 · 本机', val: '已完成' })
        ))
      ),
      bottomNav('chat')
    );
  };

  L.chat = function (s) {
    const msgs = h('div', { class: 'msg-list' },
      h('div', { class: 'bubble-user' }, '把这个月的花销做成表和图，按类别汇总。'),
      h('div', { class: 'summary-row' }, icon('check', 's') + '已完成 · 3 次工具调用 · 1 条消息' + h('span', { class: 'chev' }, icon('chevD', 's'))),
      h('div', { class: 'reply' }, '<p>做好了。10 月一共花了 <b>¥6,842</b>：</p><ul><li>房租 ¥3,200，占 46.8%</li><li>餐饮 ¥1,486，比 9 月多 12%</li><li>交通 ¥612，以通勤为主</li></ul>'),
      h('div', { class: 'action-row' }, icon('copy', 's') + icon('moreH', 's') + h('span', { class: 'metric' }, '23 秒 · 4 步 · 3.4 万 tokens' + icon('chevR', 's'))),
      h('div', { class: 'card' }, h('div', { class: 'card-head' }, icon('layers', 's') + '交付了 2 个文件'),
        h('div', { class: 'file-row' }, h('div', { class: 'file-tile' }, icon('grid')), h('div', { class: 'file-meta' }, h('div', { class: 'n' }, '10月花销表.xlsx'), h('div', { class: 'd' }, '按类别汇总 · 3 个工作表'))))
    );
    const banner = s.view === 'offline' ? P.banner('off', '离线 · 历史可读，发送已暂停', '重连')
      : s.view === 'error' ? P.banner('err', '这一轮失败了 · DSH-E-2011', '重试')
        : s.view === 'connecting' ? P.banner('info', '正在连接本机引擎…', '取消') : '';
    const body = (s.view === 'empty' || s.view === 'unconfigured' || s.view === 'permissionDenied')
      ? P.statePane(s.view, { icon: 'chat', t: '还没有会话' }) : msgs;
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-go': 'sessions' }, icon('back', 's')), title: '10 月花销表', sub: '本机 · V4 Pro', dot: '', right: h('button', { class: 'circle-btn', 'data-go': 'diagnostics' }, icon('activity', 's')) }),
      banner,
      h('div', { class: 'scroll' }, body),
      h('div', { class: 'input-dock' },
        h('div', { class: 'input-pill' },
          h('button', { class: 'plus' }, icon('plus')),
          h('div', { class: 'ph' }, '给 DSH 发消息…'),
          h('button', { class: 'send' }, icon('send', 's'))),
        h('div', { style: 'display:flex;gap:8px;margin-top:6px' },
          h('span', { class: 'chip' }, 'V4 Pro'), h('span', { class: 'chip' }, '上下文 53K/128K'))
      ),
      P.stateOverlay(s.view, { t: '删除这条回复？', b: '将删除本轮回复与工具记录。此操作不可恢复。' })
    );
  };

  L.settings = function () {
    return h('div', { class: 'pane' },
      topbar('设置', ''),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:8px' }, h('div', { class: 'search-box', style: 'margin:0 0 10px' }, icon('search', 's') + '搜索设置')),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'palette', n: '外观', d: '界面风格：DSH Go / Material 3 / Liquid Glass', val: 'DSH Go', go: 'theme' })
        ])),
        P.sectionTitle('主机与安全'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'key', n: 'API Key 管理', val: '1 个已验证', go: 'models' }),
          row({ lead: 'laptop', n: '远程 SSH', val: '2 台', go: 'remote' }),
          row({ lead: 'cpu', n: '本机引擎', val: 'Alpine · 运行中', go: 'engine' }),
          row({ lead: 'shield', n: '沙盒（DSH Linux 版移植）', val: '就绪', go: 'sandbox' }),
          row({ lead: 'target', n: '诊断', val: '', go: 'diagnostics' })
        ])),
        P.sectionTitle('通用'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, listCard([
          row({ lead: 'bell', n: '通知', val: '已开启' }),
          row({ lead: 'globe', n: '语言与地区', val: '简体中文' }),
          row({ lead: 'info', n: '关于', val: 'v0.1.1-ui-beta' })
        ]))
      ),
      bottomNav('settings')
    );
  };

  L.appearance = function (s) {
    const skins = [['dshgo', 'DSH Go 形态'], ['m3', 'Material 3'], ['glass', 'Liquid Glass']];
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: '外观 · 界面风格', sub: '切换不重启、不中断会话', dot: '' }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'list-card' },
          skins.map(function (sk) {
            return h('div', { class: 'row', 'data-set-skin': sk[0] },
              h('span', { class: 'lead' }, icon(sk[0] === 'dshgo' ? 'wave' : sk[0] === 'm3' ? 'grid' : 'spark', 's')),
              h('div', { class: 'txt' }, h('div', { class: 'n' }, sk[1]), h('div', { class: 'd' }, sk[0] === 'dshgo' ? 'DSH Go 的信息架构与页面' : '原文档 08 的页面与结构')),
              h('span', { class: 'val' }, s.skin === sk[0] ? '已使用' : ''),
              s.skin === sk[0] ? h('i', { class: 'dot', style: 'margin-left:6px' }) : '');
          }).join('')
        )),
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('palette', 's') + '配色与明暗'),
          P.kv('明暗', s.theme === 'dark' ? '深色' : '浅色'),
          P.kv('配色', s.accent === 'wulan' ? '雾蓝' : s.accent),
          h('div', { style: 'font-size:12px;color:var(--on-surface-variant);margin-top:6px' }, 'Material 3 支持动态取色；Liquid Glass 使用系统强调色。')
        ))
      )
    );
  };

  L.engine = function () {
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: '本机引擎', sub: 'Linux 沙盒 · Alpine', dot: '' }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('cpu', 's') + '运行中' + h('span', { class: 'metric' }, '2 小时 14 分')),
          P.kv('系统', 'Alpine Linux 3.21 · aarch64'),
          P.kv('运行时', 'DSH 0.1.0-port · Node 22'),
          P.kv('监听', '127.0.0.1:3080'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' }, h('button', { class: 'btn' }, '启动'), h('button', { class: 'btn' }, '停止'), h('button', { class: 'btn' }, '重启'))
        )),
        P.sectionTitle('安装与共享'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, listCard([
          row({ lead: 'download', n: '安装运行环境', val: '约 220 MB' }),
          row({ lead: 'folderOpen', n: '开放工作区共享（SAF）', right: P.sw(true) }),
          row({ lead: 'save', n: '备份家目录', val: '需要维护模式' }),
          row({ lead: 'refresh', n: '重置运行环境', val: '需确认', go: 'engine' })
        ]))
      )
    );
  };

  L.apikeys = function () {
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: 'API Key 管理', sub: 'Keystore 加密存储', dot: '', right: h('button', { class: 'circle-btn' }, icon('plus', 's')) }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, listCard([
          row({ lead: 'key', n: 'DeepSeek', d: '••••••••1a2b · 已验证', val: '默认' }),
          row({ lead: 'key', n: 'OpenAI', d: '••••••••9f3c · 未验证', val: '' })
        ])),
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' }, h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, 'Key 以 AES-256-GCM 存于 Android Keystore，应用配置只保存别名，导出与日志默认脱敏。')))
      )
    );
  };

  L.sandbox = function () {
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: '沙盒', sub: 'DSH Linux 版移植版', dot: '' }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('shield', 's') + '就绪' + h('span', { style: 'margin-left:auto' }, P.sw(true))),
          P.kv('移植版', 'DSH Linux 版 Android 移植版'),
          P.kv('版本', '0.1.0-port'), P.kv('协议', '1.0.0'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' }, h('button', { class: 'btn' }, '重启'), h('button', { class: 'btn danger' }, '关闭沙盒'))
        )),
        P.sectionTitle('能力授权'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, listCard([
          row({ lead: 'lock', n: '读取会话', d: 'session.read', right: P.sw(true) }),
          row({ lead: 'lock', n: '写入会话', d: 'session.write', right: P.sw(true) }),
          row({ lead: 'lock', n: '调用模型', d: 'model.invoke', right: P.sw(true) }),
          row({ lead: 'lock', n: '出站网络', d: 'net.outbound', right: P.sw(false) })
        ]))
      )
    );
  };

  L.misc = function (s) {
    const map = { plugins: ['插件市场', '搜索 · 已安装 · 可更新', 'plugin'], remote: ['远程 SSH', 'TOFU 主机指纹', 'laptop'], diagnostics: ['诊断', '启动时间线 · 日志导出', 'target'], share: ['分享与回放', '端到端加密', 'share'], states: ['全局状态样例', '11 类状态', 'info'] };
    const m = map[s.page] || ['页面', '', 'info'];
    return h('div', { class: 'pane' }, topbar(m[0], m[1], h('button', { class: 'circle-btn', 'data-back': '1', title: '返回' }, icon('arrowL', 's'))), h('div', { class: 'scroll' }, P.statePane(s.view === 'default' ? 'empty' : s.view, { icon: m[2], t: m[0], d: '旧版页面：' + m[1] })));
  };

  L.resolve = function (s) {
    if (s.page === 'chat') return L.chat(s);
    if (s.page === 'sessions' || s.page === 'features' || s.page === 'panel' || s.page === 'hosts' || s.page === 'agent' || s.page === 'web') return L.sessions(s);
    if (s.page === 'settings' || s.page === 'interface' || s.page === 'about') return L.settings(s);
    if (s.page === 'theme') return L.appearance(s);
    if (s.page === 'engine' || s.page === 'linuxsandbox') return L.engine(s);
    if (s.page === 'models') return L.apikeys(s);
    if (s.page === 'sandbox') return L.sandbox(s);
    return L.misc(s);
  };
})();
