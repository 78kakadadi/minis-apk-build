(function () {
  const P = window.PROTO;
  const h = P.h, icon = P.icon, row = P.row, listCard = P.listCard, capsule = P.capsule;
  const pages = (P.pages = P.pages || {});

  const SESSIONS = [
    { g: '今天', items: [
      { t: '10 月花销表', active: true, badge: '' },
      { t: '周末去杭州的两天行程', badge: '' },
      { t: '帮我比两个房贷方案', badge: '运行中', dot: '' },
      { t: '把会议录音整理成纪要', badge: '待确认', dot: 'warn' }
    ] },
    { g: '昨天', items: [
      { t: '修复登录按钮重复提交', badge: '' },
      { t: '给周报加一页图表', badge: '未读', dot: 'info' }
    ] },
    { g: '本周', items: [
      { t: '整理这周的读书笔记', badge: '' },
      { t: '把 README 翻译成英文', badge: '' }
    ] },
    { g: '更早', items: [
      { t: '重构设置页的状态机', badge: '' },
      { t: '排查构建机产物哈希不一致', badge: '' }
    ] }
  ];

  function sessionGroups(compact) {
    return SESSIONS.map(function (g) {
      return P.sectionTitle(g.g) + g.items.map(function (it) {
        const cls = 'session-item' + (it.active ? ' active' : '') + (it.badge ? ' session-two' : '');
        return h('div', { class: cls, 'data-go': 'chat' },
          h('div', { class: 't' }, it.t) +
          (it.badge ? h('div', { class: 'sub' }, (it.dot ? h('i', { class: 'dot ' + it.dot, style: 'margin-right:5px' }) : '') + it.badge) : '')
        );
      }).join('');
    }).join('');
  }

  function sidebarHead() {
    return h('div', { class: 'sidebar-head' },
      h('button', { class: 'circle-btn', 'data-back': '1', title: '返回' }, icon('arrowL', 's')) +
      h('div', { class: 'brand' }, h('span', { class: 'mark' }, icon('wave', 's')) + 'DSH') +
      h('div', { class: 'spacer' }) +
      h('button', { class: 'circle-btn', 'data-go': 'web', title: '切换模式' }, icon('chevUD', 's')) +
      h('button', { class: 'btn-new', 'data-go': 'chat' }, icon('edit', 's') + '新对话')
    );
  }

  function sidebarBody() {
    return h('div', { class: 'search-box' }, icon('search', 's') + '搜索对话') +
      h('div', { class: 'chips' },
        h('span', { class: 'chip active' }, '全部') +
        h('span', { class: 'chip' }, '运行中') +
        h('span', { class: 'chip' }, '待确认') +
        h('span', { class: 'chip' }, '未读') +
        h('span', { class: 'chip' }, '已完成')
      ) +
      h('div', { class: 'scroll' }, sessionGroups(true));
  }

  function sidebarFoot() {
    return h('div', { class: 'sidebar-foot' },
      h('div', { class: 'host-switch', 'data-go': 'hosts' },
        h('div', { class: 'ico' }, icon('phone', 's')) +
        h('div', null, h('div', { class: 'n' }, '本机') + h('div', { class: 's' }, h('i', { class: 'dot' }) + '运行中'))
      ) +
      h('button', { class: 'icon-btn-plain', 'data-go': 'features', title: '全部功能' }, icon('globe')) +
      h('button', { class: 'icon-btn-plain', 'data-go': 'settings', title: '设置' }, icon('settings'))
    );
  }

  P.sidebar = function () {
    return h('aside', { class: 'sidebar' }, sidebarHead() + sidebarBody() + sidebarFoot());
  };

  pages.sessions = function (s) {
    if (s.view !== 'default') {
      return h('div', { class: 'pane' },
        P.topbar({ left: h('button', { class: 'circle-btn' }, icon('menu', 's')), title: '对话列表', sub: '本机', dot: '' }),
        h('div', { class: 'scroll' }, P.statePane(s.view, { icon: 'chat', t: '还没有对话', d: '对话属于当前主机。点「新对话」开始，或先连上一台主机。' }))
      );
    }
    return h('div', { class: 'pane' },
      sidebarHead(),
      h('div', { class: 'search-box' }, icon('search', 's') + '搜索对话') +
      h('div', { class: 'chips' },
        h('span', { class: 'chip active' }, '全部') +
        h('span', { class: 'chip' }, '运行中') +
        h('span', { class: 'chip' }, '待确认') +
        h('span', { class: 'chip' }, '未读') +
        h('span', { class: 'chip' }, '已完成')
      ) +
      h('div', { class: 'scroll' },
        h('div', { style: 'padding:6px 16px 0;font-size:12px;color:var(--on-surface-muted)' }, '来过 42 天'),
        sessionGroups(false)
      ) +
      sidebarFoot()
    );
  };

  function procRow(tag, text, state) {
    return h('div', { class: 'proc-row' + (state === 'running' ? ' running' : '') },
      icon(state === 'running' ? 'refresh' : 'check', 's') +
      (tag ? h('span', { class: 'step-tag' }, tag) : '') +
      h('span', null, text) +
      h('span', { class: 'chev' }, icon('chevD', 's'))
    );
  }

  function fileRow(iconName, name, desc, right) {
    return h('div', { class: 'file-row' },
      h('div', { class: 'file-tile' }, icon(iconName)) +
      h('div', { class: 'file-meta' }, h('div', { class: 'n' }, name) + h('div', { class: 'd' }, desc)) +
      (right || h('button', { class: 'icon-btn-plain' }, icon('moreH', 's')))
    );
  }

  function petSlot() {
    return h('div', { style: 'align-self:flex-end;display:flex;align-items:center;gap:6px;font-size:11px;color:var(--on-surface-muted)' },
      h('span', { style: 'width:34px;height:26px;border-radius:12px 12px 8px 8px;background:var(--accent-soft);border:1px solid var(--outline-variant);display:inline-flex;align-items:center;justify-content:center;color:var(--primary)' }, icon('spark', 's')),
      '自有桌宠占位'
    );
  }

  function inputDock(phase) {
    const generating = phase === 'generating' || phase === 'queue' || phase === 'timeline';
    let extra = '';
    if (phase === 'timeline') {
      extra = h('div', { class: 'timeline-bar' }, icon('target', 's') + h('span', null, '生成报告') + h('div', { class: 'bar' }, '<i style="width:50%"></i>') + h('span', { style: 'font-family:var(--font-mono)' }, '2/4'));
    }
    if (phase === 'generating' || phase === 'queue') {
      extra = h('div', { class: 'running-bar' }, icon('terminal', 's') + h('span', null, '运行') + h('span', { class: 'mono' }, 'python3 make_chart.py') + h('span', { class: 't' }, '0:20'));
    }
    if (phase === 'queue') {
      extra += h('div', { class: 'queue-bar' },
        icon('clock', 's') + h('span', { class: 'label' }, '排队中 · 本轮结束后发送') +
        h('span', { class: 'acts' }, h('button', null, '立即发送'), h('button', null, '改为插话'), h('button', null, '撤回'))
      ) + h('div', { class: 'bubble-queued' }, '顺便把交通那一栏拆成地铁和打车。');
    }
    return h('div', { class: 'input-dock' },
      extra +
      petSlot() +
      h('div', { class: 'input-pill' },
        h('button', { class: 'plus' }, icon('plus')) +
        h('div', { class: 'ph' }, generating ? '生成中 · 可直接插话' : '给 DSH 发消息…') +
        h('button', { class: 'mic' }, icon('mic')) +
        h('button', { class: 'send' + (generating ? ' stop' : '') }, icon(generating ? 'stop' : 'send', 's'))
      )
    );
  }

  function chatMessages(s) {
    const phase = s.phase;
    let out = '';
    out += h('div', { class: 'bubble-user' }, '把这个月的花销做成表和图，按类别汇总。');
    out += h('div', { class: 'summary-row' }, icon('check', 's') + h('span', null, '已完成 · 3 次工具调用 · 1 条消息') + h('span', { class: 'chev' }, icon('chevD', 's')));
    out += h('div', { class: 'reply' },
      '<p>做好了。10 月一共花了 <b>¥6,842</b>：</p>' +
      '<ul><li>房租 ¥3,200，占 46.8%</li><li>餐饮 ¥1,486，比 9 月多 12%</li><li>交通 ¥612，以通勤为主</li></ul>' +
      '<p>表格和每日趋势图都在下面，点开就能看。</p>'
    );
    out += h('div', { class: 'action-row' },
      icon('copy', 's') + icon('moreH', 's') +
      h('span', { class: 'metric' }, '23 秒 · 4 步 · 3.4 万 tokens' + icon('chevR', 's'))
    );
    out += h('div', { class: 'card' },
      h('div', { class: 'card-head' }, icon('layers', 's') + '交付了 2 个文件'),
      fileRow('grid', '10月花销表.xlsx', '按类别汇总 · 3 个工作表'),
      fileRow('image', '10月花销趋势.png', '每日累计花销')
    );
    out += h('div', { class: 'card' },
      h('div', { class: 'card-head' }, icon('code', 's') + '改动了 2 个文件' +
        h('span', { class: 'metric' }, h('span', { class: 'diff-add' }, '+17') + ' ' + h('span', { class: 'diff-del' }, '-3'))),
      fileRow('file', 'login_controller.dart', 'app/lib/auth', h('span', { class: 'diff-add' }, '+7') + h('span', { class: 'diff-del', style: 'margin-left:6px' }, '-3')),
      fileRow('file', 'login_controller_test.dart', 'app/test/auth', h('span', { class: 'diff-add' }, '+10')),
      h('div', { class: 'link-row' }, '查看改动' + icon('chevR', 's'))
    );

    if (phase === 'generating' || phase === 'queue') {
      out += h('div', { class: 'bubble-user' }, '再按类别做一张占比图。');
      out += procRow('思考', '账单是 CSV，先读它。', 'running');
      out += procRow('读取', '账单-10月.csv', 'running');
      out += procRow('运行', 'python3 make_chart.py', 'running');
    }
    if (phase === 'approval') {
      out += h('div', { class: 'card approval-card' },
        h('div', { class: 'card-head' }, icon('shield', 's') + '需要你确认' + h('span', { class: 'status-capsule', style: 'margin-left:auto' }, '等待中')),
        h('div', { style: 'font-size:13px;color:var(--on-surface-variant)' }, 'DSH 想在 Linux 沙盒的工作目录执行这条命令：'),
        h('div', { class: 'cmd' }, 'python3 tooling/release_assets.py --verify dist/v2.1.0'),
        h('div', { style: 'font-size:12px;color:var(--on-surface-variant);margin-bottom:10px' }, '执行位置：/root/workspace · 原因：核对发布页下载入口与构建产物哈希。'),
        h('div', { class: 'btn-row' },
          h('button', { class: 'btn primary' }, '允许本次'),
          h('button', { class: 'btn' }, '拒绝'),
          h('button', { class: 'btn ghost' }, '本对话都允许'))
      );
    }
    if (phase === 'question') {
      out += h('div', { class: 'card' },
        h('div', { class: 'card-head' }, icon('comment', 's') + 'DSH 有个问题' + h('span', { class: 'status-capsule', style: 'margin-left:auto' }, '限时 2:00')),
        h('div', { style: 'font-size:14px;margin-bottom:10px' }, '趋势图按自然周还是按工作日汇总？'),
        h('div', { class: 'btn-row', style: 'flex-direction:column;align-items:stretch' },
          h('button', { class: 'btn' }, '按自然周'),
          h('button', { class: 'btn' }, '按工作日'),
          h('button', { class: 'btn ghost' }, '其他回答')),
        h('div', { style: 'font-size:12px;color:var(--on-surface-muted);margin-top:8px' }, '倒计时归零不会自动提交，是否还能作答由主机决定。')
      );
    }
    if (phase === 'timeline') {
      out += h('div', { class: 'card' },
        h('div', { class: 'card-head' }, icon('target', 's') + '任务树' + h('span', { class: 'metric' }, '2/4')),
        P.kv('读取账单', '已完成'),
        P.kv('按类别汇总', '已完成'),
        P.kv('生成趋势图', '进行中'),
        P.kv('输出结论', '待开始'),
        h('div', { class: 'btn-row', style: 'margin-top:10px' },
          h('button', { class: 'btn' }, '暂停'), h('button', { class: 'btn' }, '留言'), h('button', { class: 'btn ghost' }, '报告'))
      );
    }
    return out;
  }

  pages.chat = function (s) {
    const phase = s.phase;
    let banners = '';
    if (s.view === 'error') banners = P.banner('err', '这一轮失败了 · DSH-E-2011', '重试');
    if (s.view === 'offline') banners = P.banner('off', '离线 · 历史可读，发送已暂停', '重连');
    if (s.view === 'connecting') banners = P.banner('info', '正在连接本机引擎…', '取消');
    if (s.view === 'experimental') banners = P.banner('info', '实验：HTML 小应用内联渲染', '关闭');

    function chatBody() {
      if (s.view === 'default') return h('div', { class: 'msg-list' }, chatMessages(s));
      if (s.view === 'empty') {
        return P.emptyState({ icon: 'chat', t: '开始一段新对话', d: '可以发图片、文件，或长按麦克风说话。', primary: '试试「把本月花销做成表」' });
      }
      if (s.view === 'loading') {
        return h('div', { class: 'msg-list' }, P.skeleton(3, 40) + P.skeleton(2, 64));
      }
      if (s.view === 'unconfigured') {
        return P.emptyState({ icon: 'key', t: '还没有配置模型渠道', d: '填一次 API Key 就能共享给兼容的 Agent。', primary: '去配置', secondary: '稍后' });
      }
      if (s.view === 'permissionDenied') {
        return P.emptyState({ icon: 'lock', t: '通知权限被拒绝', code: 'DSH-E-3004', d: '后台运行时无法提醒你一轮完成或等你确认。', primary: '去开启', secondary: '受限模式说明' });
      }
      return h('div', { class: 'msg-list' }, chatMessages(s));
    }
    const body = chatBody();

    const overlay = P.stateOverlay(s.view, {
      t: '删除这条回复？', b: '删除后本轮回复与工具记录会从对话中移除，主机记录保留。此操作不可恢复。'
    });

    return h('div', { class: 'pane' },
      P.topbar({
        left: h('button', { class: 'circle-btn', 'data-go': 'sessions' }, icon('menu', 's')),
        title: '10 月花销表',
        sub: phase === 'generating' || phase === 'queue' || phase === 'timeline' ? '生成中' : '本机',
        dot: phase === 'generating' || phase === 'queue' || phase === 'timeline' ? 'info' : '',
        right: h('button', { class: 'model-capsule', 'data-go': 'models' }, icon('spark', 's') + 'V4 Pro · 高' + icon('chevD', 's')) +
          h('button', { class: 'circle-btn', 'data-go': 'chat' }, icon('edit', 's'))
      }) +
      banners +
      h('div', { class: 'scroll' }, body) +
      (s.view === 'offline' ? '' : inputDock(phase)) +
      overlay
    );
  };

  pages.panel = function (s) {
    const tab = s.panelTab;
    const info = h('div', { class: 'scroll' },
      h('div', { class: 'section' },
        h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('info', 's') + '基本信息'),
          P.kv('标题', '10 月花销表', true),
          P.kv('用时', '23 秒', true),
          P.kv('步骤', '4', true),
          P.kv('改动文件', '2', true),
          P.kv('出字速度', '74 tokens/秒', true),
          P.kv('上下文占用', '53K / 128K', true),
          P.kv('已用 tokens', '3.4 万', true)
        )
      ),
      P.sectionTitle('快捷切换'),
      h('div', { class: 'section' }, h('div', { class: 'card' },
        P.kv('工作区', '~/work/dsh'),
        P.kv('执行在', '本机'),
        P.kv('模型', 'V4 Pro', true),
        P.kv('思考深度', '高', true),
        P.kv('权限', '工作区内修改', true),
        P.kv('计划模式', '关', true),
        P.kv('Agent 预设', '标准模式', true),
        P.kv('主机', '本机'),
        P.kv('DSH 版本', '0.1.0-port')
      )),
      P.sectionTitle('PR'),
      h('div', { class: 'section' }, h('div', { class: 'card' },
        h('div', { class: 'kv' }, h('span', { class: 'k' }, '#123') + h('span', { class: 'v' }, h('i', { class: 'dot warn', style: 'margin-right:5px' }) + 'CI 4/5 · 待审'))
      )),
      P.sectionTitle('状态卡片'),
      h('div', { class: 'section' }, h('div', { class: 'card' },
        h('div', { class: 'card-head' }, icon('target', 's') + '进度' + h('span', { class: 'metric' }, '2/4')),
        h('div', { style: 'font-size:13px;color:var(--on-surface-variant)' }, '目标：把 10 月花销做成表和图。待办：生成趋势图、输出结论。')
      )),
      h('div', { class: 'section', style: 'margin-top:10px' }, h('div', { class: 'card' },
        h('div', { class: 'card-head' }, icon('terminal', 's') + '后台任务' + h('span', { class: 'metric' }, '1 运行中')),
        h('div', { style: 'font-size:13px' }, 'python3 make_chart.py · 0:20')
      )),
      h('div', { class: 'section', style: 'margin-top:10px;padding-bottom:16px' }, h('div', { class: 'card' },
        h('div', { class: 'card-head' }, icon('users', 's') + '子代理' + h('span', { class: 'metric' }, '1')),
        h('div', { style: 'font-size:13px' }, '图表生成 · 一次性')
      ))
    );

    const plugins = h('div', { class: 'scroll' },
      h('div', { class: 'section', style: 'padding-top:12px' },
        h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('plugin', 's') + '图表面板' + capsule('已启用', '')),
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '由 dsh-chart 插件提供。面板内容随对话更新，多个插件时在顶部切换。')
        ),
        h('div', { class: 'card', style: 'margin-top:10px' },
          h('div', { class: 'card-head' }, icon('plugin', 's') + '表格面板' + capsule('已启用', '')),
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '按类别汇总 · 3 个工作表。')
        )
      ),
      P.sectionTitle('快捷入口'),
      h('div', { class: 'section', style: 'padding-bottom:16px' }, h('div', { class: 'list-card' },
        row({ lead: 'plugin', n: '插件', val: '2' }),
        row({ lead: 'cpu', n: '本机引擎', val: '运行中' }),
        row({ lead: 'settings', n: '设置' })
      ))
    );

    return h('div', { class: 'pane' },
      h('div', { class: 'panel-tabs' },
        h('button', { class: 'circle-btn', 'data-back': '1', title: '返回', style: 'margin-right:4px' }, icon('arrowL', 's')),
        h('button', { class: 'tab' + (tab === 'info' ? ' active' : ''), 'data-tab': 'info' }, '信息'),
        h('button', { class: 'tab' + (tab === 'plugins' ? ' active' : ''), 'data-tab': 'plugins' }, '插件'),
        h('div', { class: 'spacer' }),
        h('button', { class: 'icon-btn-plain', 'data-go': 'terminal' }, icon('terminal')),
        h('button', { class: 'icon-btn-plain', 'data-go': 'chat' }, icon('expand'))
      ),
      tab === 'info' ? info : plugins
    );
  };

  pages.hosts = function () {
    const body = h('div', null,
      row({ lead: 'phone', n: '本机', d: '这台手机上的 DSH · 沙盒内移植版', val: '运行中', right: h('i', { class: 'dot', style: 'margin-right:6px' }) }),
      row({ lead: 'laptop', n: '电脑', d: 'SSH · me@192.168.1.20', val: '已连接', right: h('i', { class: 'dot', style: 'margin-right:6px' }) }),
      row({ lead: 'server', n: '工作室 Mac', d: '远程 · macOS', val: '在线', right: h('i', { class: 'dot', style: 'margin-right:6px' }) }),
      row({ lead: 'plus', n: '管理远程主机', go: 'remote' })
    );
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: '切换主机', sub: '对话属于当前主机', dot: '' }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'list-card' }, body)),
        h('div', { class: 'section', style: 'padding-top:12px' },
          h('div', { class: 'card' },
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '换了主机，列表里就是那台主机的对话。远程主机不需要预装 DSH，走 SSH 也能连。')
          )
        )
      )
    );
  };

  pages.models = function () {
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: '模型与渠道', sub: '填一次 Key，兼容的 Agent 共用', dot: '' }),
      h('div', { class: 'scroll' },
        P.sectionTitle('当前对话'),
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'spark', n: 'V4 Pro', d: 'DeepSeek · 支持思考深度', val: '使用中', right: h('i', { class: 'dot', style: 'margin-right:6px' }) }),
          row({ lead: 'spark', n: 'V4 Flash', d: 'DeepSeek · 更快', val: '' }),
          row({ lead: 'spark', n: 'Claude Sonnet', d: 'Anthropic 渠道', val: '' })
        )),
        P.sectionTitle('思考深度'),
        h('div', { class: 'section' }, P.seg([{ id: 'low', label: '低' }, { id: 'mid', label: '中' }, { id: 'high', label: '高' }], 'high')),
        P.sectionTitle('模型渠道'),
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'key', n: 'DeepSeek', d: '已验证 · 余额 ¥42.10', val: '默认' }),
          row({ lead: 'key', n: 'OpenAI', d: '未验证', val: '' }),
          row({ lead: 'key', n: 'OpenRouter', d: '未验证', val: '' }),
          row({ lead: 'plus', n: '添加渠道', d: 'OpenAI 兼容或自定义地址' })
        )),
        h('div', { class: 'section', style: 'padding:12px 16px 20px' },
          h('div', { class: 'card' },
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, 'API Key 只以 Keystore 密文保存，配置里只存别名。删除 Key 后，引用它的对话会变为不可发送。')
          )
        )
      )
    );
  };

  pages.agent = function () {
    const agents = [
      { n: 'DSH', d: '本项目内置 · 沙盒内移植版', val: '用它聊天', dot: '' },
      { n: 'Claude Code', d: '2.3.46 · API Key · DeepSeek', val: '可用' },
      { n: 'Codex', d: '0.9 · API Key · OpenAI', val: '可用' },
      { n: 'Antigravity', d: 'ACP · 需配对主机', val: '未连接', dot: 'idle' },
      { n: 'Gemini CLI', d: 'ACP · 需配对主机', val: '未连接', dot: 'idle' },
      { n: 'OpenCode', d: 'ACP · 需配对主机', val: '未连接', dot: 'idle' },
      { n: 'Pi', d: 'ACP · 需配对主机', val: '未连接', dot: 'idle' },
      { n: 'Qwen Code', d: 'ACP · 需配对主机', val: '未连接', dot: 'idle' }
    ];
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-go': 'chat' }, icon('arrowL', 's')) }),
      h('div', { class: 'scroll' },
        h('div', { class: 'page-head' }, h('div', null, h('div', { class: 'page-title' }, 'Agent') + h('div', { class: 'page-sub' }, '本机 · 8 个可用'))),
        h('div', { class: 'section', style: 'padding-top:12px' },
          h('div', { class: 'card', 'data-go': 'hive' },
            h('div', { class: 'card-head' }, icon('users', 's') + '蜂巢' + h('span', { class: 'metric' }, '5 台设备')),
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant)' }, '把手机、电脑和服务器上的 Agent 放到同一张图里协作。')
          ),
          h('div', { class: 'card', style: 'margin-top:10px', 'data-go': 'models' },
            h('div', { class: 'card-head' }, icon('key', 's') + '模型渠道'),
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant)' }, 'DeepSeek、OpenAI、OpenRouter')
          )
        ),
        P.sectionTitle('Agent'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          agents.map(function (a) {
            return row({ lead: 'bot', n: a.n, d: a.d, val: a.val, right: a.dot === undefined ? '' : h('i', { class: 'dot ' + a.dot, style: 'margin-right:6px' }) });
          }).join('') +
          row({ lead: 'plus', n: '自定义 ACP Agent', d: '填地址与凭据' })
        ))
      )
    );
  };

  pages.web = function (s) {
    const menu = s.overlay === 'appmenu'
      ? P.sheet({ t: 'DSH 菜单', close: true, body: h('div', { class: 'list-card' },
        row({ lead: 'phone', n: '切回原生界面', d: '回到当前对话', go: 'chat' }),
        row({ lead: 'settings', n: 'App 设置', go: 'settings' }),
        row({ lead: 'server', n: '切换主机', d: '本机', go: 'hosts' })
      ) })
      : '';
    return h('div', { class: 'pane' },
      h('div', { class: 'webview-bar' },
        icon('lock', 's') +
        h('div', { class: 'url' }, 'http://127.0.0.1:8787/chat/10-月花销表'),
        h('button', { class: 'icon-btn-plain' }, icon('refresh', 's'))
      ),
      h('div', { class: 'web-page' },
        h('div', { class: 'web-topbar' },
          h('button', { class: 'circle-btn', 'data-back': '1', title: '返回' }, icon('arrowL', 's')),
          h('button', { class: 'circle-btn', 'data-overlay': 'appmenu' }, icon('menu', 's')),
          h('div', { class: 't' }, '10 月花销表'),
          h('button', { class: 'icon-btn-plain' }, icon('moreH', 's')),
          h('button', { class: 'icon-btn-plain' }, icon('split', 's'))
        ),
        h('div', { class: 'web-tabs' }, h('span', { class: 'active' }, '对话'), h('span', null, '轨迹')),
        h('div', { class: 'web-body' },
          h('div', { class: 'web-bubble' }, '把这个月的花销做成表和图，按类别汇总。'),
          h('div', { class: 'web-meta' }, '16:40' + icon('copy', 's')),
          h('div', { class: 'web-fold' }, '已完成，用时 13 秒' + icon('chevU', 's')),
          h('div', { style: 'font-size:13px;color:#6b7280' }, '完成分析'),
          h('div', null, '先读一下账单，再按类别汇总、画图。'),
          h('div', { style: 'font-size:13px;color:#6b7280' }, '执行了命令并已读取文件'),
          h('div', null, '10 月一共花了 ¥6,842：房租 ¥3,200 占 46.8%，餐饮 ¥1,486 比 9 月多 12%，交通 ¥612 以通勤为主。'),
          h('div', null, '表格和每日趋势图都在 ' + h('span', { style: 'font-family:var(--font-mono);background:#f2f5fc;border-radius:6px;padding:1px 6px' }, 'out/') + ' 里，点开就能看。'),
          h('div', { style: 'display:flex;gap:14px;color:#8a909c;font-size:12px;align-items:center' },
            icon('thumbUp', 's') + icon('thumbDown', 's') + icon('comment', 's') + icon('share', 's') + icon('db', 's') + '16:40')
        ),
        h('div', { class: 'web-dock' },
          h('div', { class: 'web-input' }, '发消息或创建任务，/ 调用指令，@ 文件或对话'),
          h('div', { class: 'web-tools' },
            icon('at', 's') + icon('chevD', 's') +
            h('div', { class: 'spacer' }),
            h('span', null, 'DeepSeek-V4-P… H…'),
            icon('chevD', 's'),
            h('button', { class: 'web-send' }, icon('send', 's'))
          ),
          h('div', { class: 'web-status' },
            h('span', null, '1 轮 4 步 · 74 t/s'),
            icon('db', 's') + h('span', null, '53K tok · 缓存命中 62%'),
            h('div', { class: 'spacer', style: 'flex:1' }),
            h('span', null, '1%')
          )
        )
      ),
      menu
    );
  };

  pages.features = function () {
    const tiles = [
      { i: 'chat', n: '对话', d: '当前对话' },
      { i: 'history', n: '轨迹', d: '按轮查看' },
      { i: 'terminal', n: '终端', d: '对话的终端' },
      { i: 'folder', n: '工作区', d: '文件与预览' },
      { i: 'spark', n: '技能', d: 'SKILL.md' },
      { i: 'plugin', n: '插件', d: '已装 2 个' },
      { i: 'link', n: '连接器与 MCP', d: '5 个连接器' },
      { i: 'calendar', n: '自动化任务', d: '定时与周期' },
      { i: 'share', n: '分享', d: '链接 / 图片 / 文件' },
      { i: 'globe', n: '网页版', d: '宿主前端' },
      { i: 'bot', n: 'DS Bot', d: '引用片段' },
      { i: 'target', n: '诊断', d: '环境与日志' }
    ];
    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: '全部功能', sub: '网页版功能总目录', dot: '' }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'search-box', style: 'margin:0 0 12px' }, icon('search', 's') + '搜索功能')),
        h('div', { class: 'section', style: 'padding-bottom:20px' },
          h('div', { class: 'grid3' }, tiles.map(function (t) {
            return h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon(t.i, 's')) + h('span', null, t.n) + h('span', { class: 'd' }, t.d));
          }).join(''))
        )
      )
    );
  };

  pages.splash = function (s) {
    const stepText = s.view === 'error' ? '启动失败' : (s.view === 'connecting' ? '正在连接本机引擎…' : '正在检查配置…');
    return h('div', { class: 'pane', style: 'align-items:center;justify-content:center;gap:14px' },
      h('div', { style: 'width:88px;height:88px;border-radius:28px;background:var(--primary);color:var(--on-primary);display:flex;align-items:center;justify-content:center' }, icon('wave', 'l')),
      h('div', { style: 'font-size:22px;font-weight:600' }, 'DSH'),
      h('div', { style: 'font-size:12px;color:var(--on-surface-variant)' }, 'v0.1.1-ui-beta'),
      h('div', { style: 'display:flex;align-items:center;gap:10px;margin-top:10px;font-size:13px;color:var(--on-surface-variant)' },
        h('div', { class: 'skeleton', style: 'width:20px;height:20px;border-radius:50%' }),
        stepText
      ),
      s.view === 'error' ? h('div', { class: 'code-chip', style: 'font-family:var(--font-mono);font-size:12px' }, 'DSH-E-1002') : '',
      h('div', { style: 'position:absolute;bottom:26px;left:0;right:0;display:flex;flex-direction:column;align-items:center;gap:10px' },
        capsule('本机 · 沙盒内移植版', ''),
        h('button', { class: 'btn primary', 'data-go': 'chat', style: 'min-width:160px' }, '进入'),
        h('button', { class: 'btn ghost', 'data-go': 'diagnostics' }, '查看启动时间线')
      )
    );
  };

  pages.firstrun = function () {
    return h('div', { class: 'pane' },
      h('div', { class: 'scroll' },
        h('div', { class: 'page-head', style: 'padding-top:18px;justify-content:space-between' },
          h('div', null, h('div', { class: 'page-title' }, '选择运行方式') + h('div', { class: 'page-sub' }, '之后随时可以在设置里切换')),
          h('button', { class: 'btn ghost', 'data-go': 'chat' }, '跳过')),
        h('div', { class: 'section', style: 'padding-top:14px' }, h('div', { class: 'list-card' },
          row({ lead: 'phone', n: '这台手机', d: '在应用内沙盒里运行 DSH Linux 版 Android 移植版', go: 'chat' }),
          row({ lead: 'laptop', n: '远程主机', d: '通过 SSH 或 DSH Remote 使用电脑、服务器上的 DSH', go: 'remote' }),
          row({ lead: 'book', n: '只开酒馆', d: '跳过运行环境，只用角色扮演对话', go: 'tavern' })
        )),
        P.sectionTitle('要精简一点吗？'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6;margin-bottom:10px' }, '关掉的模块会从侧栏、模式与设置里收起，数据都留着，随时可以再打开。'),
          P.seg([{ id: 'full', label: '完整' }, { id: 'slim', label: '精简模式' }], 'full')
        )),
        h('div', { class: 'section', style: 'padding:14px 16px 24px' }, h('div', { class: 'list-card' },
          row({ lead: 'heart', n: '伙伴小屋', right: P.sw(true) }),
          row({ lead: 'book', n: '酒馆', right: P.sw(true) }),
          row({ lead: 'spark', n: '桌宠', right: P.sw(true) }),
          row({ lead: 'globe', n: '鲸屿卡片', right: P.sw(true) }),
          row({ lead: 'users', n: '社区', right: P.sw(true) })
        ))
      )
    );
  };
})();
