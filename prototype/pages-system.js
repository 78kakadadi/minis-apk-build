(function () {
  const P = window.PROTO;
  const h = P.h, icon = P.icon, row = P.row, listCard = P.listCard, capsule = P.capsule;
  const pages = (P.pages = P.pages || {});

  function pageHead(back, title, sub) {
    return P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: title, sub: sub || '', dot: '' });
  }

  pages.settings = function (s) {
    return h('div', { class: 'pane' },
      h('div', { class: 'scroll' },
        h('div', { class: 'page-head', style: 'padding-top:10px' },
          h('button', { class: 'circle-btn', 'data-back': '1', title: '返回' }, icon('arrowL', 's')),
          h('div', { class: 'page-title' }, '设置')),
        h('div', { class: 'section', style: 'padding-top:8px' },
          h('div', { class: 'search-box', style: 'margin:0 0 12px' }, icon('search', 's') + '搜索设置'),
          h('div', { class: 'card' },
            h('div', { class: 'card-head' }, icon('key', 's') + 'DeepSeek · API Key' + h('span', { class: 'metric' }, '余额 ¥42.10')),
            h('div', { style: 'display:flex;align-items:center;gap:8px;font-size:13px;color:var(--on-surface-variant)' },
              h('i', { class: 'dot' }), '本机引擎 · 运行中 · 沙盒内移植版 0.1.0-port')
          )
        ),
        P.sectionTitle('AI'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'spark', n: '模型', val: 'V4 Pro', go: 'models' }),
          row({ lead: 'shield', n: '权限', val: '工作区内修改' }),
          row({ lead: 'heart', n: '个性化', val: '个人偏好 · 可视化回复' }),
          row({ lead: 'bot', n: 'Agent 预设', val: '标准模式' })
        ])),
        P.sectionTitle('能力'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'phone', n: '手机操控', val: '未开启', go: 'phonecontrol' }),
          row({ lead: 'globe', n: '联网搜索', val: '主机已注册 2 个' }),
          row({ lead: 'plugin', n: '插件', val: '2 个已启用', go: 'plugins' }),
          row({ lead: 'link', n: '连接器与 MCP', val: '5 + 2', go: 'mcp' }),
          row({ lead: 'image', n: '图像与视频', val: '未配置' }),
          row({ lead: 'calendar', n: '自动化任务', val: '2 个', go: 'schedules' })
        ])),
        P.sectionTitle('外观'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'palette', n: '主题', val: '雾蓝 · 浅色', go: 'theme' }),
          row({ lead: 'chat', n: '对话字号', val: '16' }),
          row({ lead: 'layers', n: '完成后收起过程', right: P.sw(true) }),
          row({ lead: 'spark', n: '宠物', val: '像素鲸', go: 'pets' })
        ])),
        P.sectionTitle('通用'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'settings', n: '界面', val: '原生 · 精简模式关', go: 'interface' }),
          row({ lead: 'volume', n: '声音与触感', val: '标准' }),
          row({ lead: 'globe', n: '语言', val: '简体中文' }),
          row({ lead: 'bell', n: '通知', val: '已开启' }),
          row({ lead: 'mic', n: '语音', val: '自动' }),
          row({ lead: 'speed', n: '性能', val: '自动' }),
          row({ lead: 'battery', n: '后台运行', val: '需设置' }),
          row({ lead: 'lock', n: '系统权限', val: '3 项' }),
          row({ lead: 'share', n: '隐私与分享', val: '我的分享链接', go: 'share' })
        ])),
        P.sectionTitle('主机'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'cpu', n: '本机引擎', val: '运行中', go: 'engine' }),
          row({ lead: 'terminal', n: 'Linux 沙盒（DSH 可调用）', val: '运行中 · Alpine', go: 'linuxsandbox' }),
          row({ lead: 'server', n: '远程主机', val: '2 台', go: 'remote' }),
          row({ lead: 'shield', n: '沙盒与移植版', val: '就绪 · 4 项能力', go: 'sandbox' }),
          row({ lead: 'settings', n: '引擎参数', val: '运行 / 插件' })
        ])),
        P.sectionTitle('帮助与关于'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, listCard([
          row({ lead: 'comment', n: '使用帮助', d: '把「这个 App 能做什么」带入新对话' }),
          row({ lead: 'users', n: '社区', val: '论坛与交流群' }),
          row({ lead: 'target', n: '诊断', val: '环境 · 导出诊断包', go: 'diagnostics' }),
          row({ lead: 'db', n: '应用存储占用', val: '312 MB' }),
          row({ lead: 'info', n: '关于', val: 'v0.1.1-ui-beta', go: 'about' })
        ]))
      )
    );
  };

  pages.interface = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '界面', '模式 · 首页 · 快捷入口'),
      h('div', { class: 'scroll' },
        P.sectionTitle('精简模式'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6;margin-bottom:10px' }, '关掉一项，它就从侧栏、模式、设置与全部功能里收起；数据都留着。'),
          h('div', { class: 'btn-row' }, h('button', { class: 'btn' }, '伙伴小屋'), h('button', { class: 'btn' }, '酒馆'), h('button', { class: 'btn' }, '桌宠'), h('button', { class: 'btn' }, '鲸屿卡片'), h('button', { class: 'btn' }, '社区'))
        )),
        P.sectionTitle('模式与首页'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'rocket', n: '启动时进入', val: '工作' }),
          row({ lead: 'globe', n: '首页界面', val: '原生', go: 'web' }),
          row({ lead: 'phone', n: '手机布局', d: '为手机屏幕重排网页版', right: P.sw(true) }),
          row({ lead: 'expand', n: '小屏并排布局', d: '空间足够时对话列表与聊天并排', right: P.sw(false) }),
          row({ lead: 'split', n: '右侧对话详情', val: '记住上次' })
        ])),
        P.sectionTitle('对话与快捷'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'chat', n: '聊天建议', right: P.sw(true) }),
          row({ lead: 'terminal', n: '外接键盘按 Enter 发送', right: P.sw(false) }),
          row({ lead: 'grid', n: '表格底色', right: P.sw(true) }),
          row({ lead: 'layers', n: '生成中默认排队发送', d: '关闭时默认插话', right: P.sw(false) }),
          row({ lead: 'arrowL', n: '左滑快捷入口', val: '插件 · 本机引擎 · 设置' })
        ])),
        P.sectionTitle('网页版显示与发送'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'code', n: '显示代码工作视图', right: P.sw(true) }),
          row({ lead: 'layers', n: '工作步骤展示与收起时机', val: '完成后收起' }),
          row({ lead: 'speed', n: '性能与用量', val: '显示' }),
          row({ lead: 'send2', n: 'AI 工作时怎么发送', val: '插话' }),
          row({ lead: 'link', n: '链接怎么打开', val: '应用内标签页' }),
          row({ lead: 'terminal', n: '手机网页界面按回车发送', right: P.sw(false) })
        ])),
        P.sectionTitle('声音与触感'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, listCard([
          row({ lead: 'volume', n: '触感反馈', right: P.sw(true) }),
          row({ lead: 'volume', n: '界面音效', right: P.sw(true) }),
          row({ lead: 'volume', n: '回复输出时轻震', right: P.sw(true) }),
          row({ lead: 'speed', n: '点击触感强度', val: '标准' })
        ]))
      )
    );
  };

  pages.theme = function (s) {
    const accents = P.ACCENTS.map(function (a) {
      return h('button', { class: 'proto-dot', style: 'width:34px;height:34px;border-radius:50%;border:2px solid ' + (a.id === s.accent ? 'var(--on-surface)' : 'transparent') + ';background:' + a.color + ';padding:0', 'data-accent': a.id, title: a.name });
    }).join('');
    return h('div', { class: 'pane' },
      pageHead('settings', '主题', '明暗 · 配色 · 图标 · 壁纸'),
      h('div', { class: 'scroll' },
        P.sectionTitle('外观'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { class: 'grid3' },
            h('button', { class: 'tile', 'data-theme-btn': 'light', style: s.theme === 'light' ? 'border-color:var(--primary)' : '' },
              h('span', { style: 'width:100%;height:54px;border-radius:10px;background:#fff;border:1px solid #e3e6ee' }),
              h('span', null, '浅色')),
            h('button', { class: 'tile', 'data-theme-btn': 'dark', style: s.theme === 'dark' ? 'border-color:var(--primary)' : '' },
              h('span', { style: 'width:100%;height:54px;border-radius:10px;background:#1f2228' }),
              h('span', null, '深色')),
            h('button', { class: 'tile' },
              h('span', { style: 'width:100%;height:54px;border-radius:10px;background:linear-gradient(90deg,#fff 50%,#1f2228 50%)' }),
              h('span', null, '跟随系统'))
          )
        )),
        P.sectionTitle('配色'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { style: 'display:flex;gap:12px;flex-wrap:wrap;margin-bottom:6px' }, accents),
          h('div', { style: 'display:flex;gap:14px;font-size:11px;color:var(--on-surface-variant);margin-bottom:12px' },
            P.ACCENTS.map(function (a) { return h('span', { style: 'width:34px;text-align:center' }, a.name); }).join('')),
          h('div', { class: 'row', style: 'padding:0' }, h('span', { class: 'lead' }, icon('image', 's')), h('div', { class: 'txt' }, h('div', { class: 'n' }, '跟随壁纸')), P.sw(false)),
          h('div', { class: 'row', style: 'padding:0;margin-top:8px' }, h('span', { class: 'lead' }, icon('palette', 's')), h('div', { class: 'txt' }, h('div', { class: 'n' }, '自定义'), h('div', { class: 'd' }, '拖动色相条或粘贴六位色值')))
        )),
        P.sectionTitle('功能图标'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { class: 'grid3' },
            h('button', { class: 'tile', style: 'border-color:var(--primary)' }, h('span', { class: 'ico' }, icon('terminal', 's')), h('span', null, '扁平双色')),
            h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon('grid', 's')), h('span', null, '极简几何')),
            h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon('spark', 's')), h('span', null, '玻璃渐变'))
          )
        )),
        P.sectionTitle('桌面图标与启动画面'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'phone', n: '桌面图标', val: '雾蓝' }),
          row({ lead: 'image', n: '启动画面', val: '默认' }),
          row({ lead: 'image', n: '壁纸', val: '默认' })
        ])),
        P.sectionTitle('对话阅读'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, listCard([
          row({ lead: 'chat', n: '对话字号', val: '16' }),
          row({ lead: 'layers', n: '助手回复样式', val: '无框' }),
          row({ lead: 'layers', n: '生成中保留条数', val: '7' }),
          row({ lead: 'history', n: '回复结束后回到开头', right: P.sw(false) }),
          row({ lead: 'eye', n: '隐藏行内思考', right: P.sw(false) })
        ]))
      )
    );
  };

  pages.engine = function (s) {
    const steps = ['校验移植版清单', '准备沙盒目录', '启动引擎进程', '健康检查', '恢复上次对话'];
    return h('div', { class: 'pane' },
      pageHead('settings', '本机引擎', '沙盒内 DSH Linux 版 Android 移植版'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('cpu', 's') + '运行中' + h('span', { class: 'metric' }, '2 小时 14 分')),
          P.kv('移植版', 'DSH Linux 版 Android 移植版'),
          P.kv('版本', '0.1.0-port'),
          P.kv('协议版本', '1.0.0'),
          P.kv('标注', '兼容实现（非官方移植）'),
          P.kv('运行位置', ':sandbox 独立进程'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' },
            h('button', { class: 'btn' }, '重启'), h('button', { class: 'btn' }, '停止'), h('button', { class: 'btn danger' }, '重置本机数据'))
        )),
        P.sectionTitle('启动分步'),
        h('div', { class: 'section' }, h('div', { class: 'card' }, steps.map(function (st, i) {
          return h('div', { class: 'kv' },
            h('span', { class: 'k', style: 'width:24px' }, i < 4 ? icon('check', 's') : icon('refresh', 's')),
            h('span', { class: 'v', style: 'text-align:left;flex:1' }, st),
            h('span', { style: 'font-family:var(--font-mono);font-size:12px;color:var(--on-surface-variant)' }, (i + 1) * 120 + 'ms'));
        }).join('') +
          h('div', { class: 'btn-row', style: 'margin-top:10px' }, h('button', { class: 'btn' }, '取消初始化')))),
        P.sectionTitle('启动模式'),
        h('div', { class: 'section' }, P.seg([{ id: 'compat', label: '兼容' }, { id: 'fast', label: '实验加速' }, { id: 'direct', label: '直接' }], 'compat')),
        P.sectionTitle('最近日志'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, h('div', { class: 'code-block' },
          '20:16:02 INFO  engine ready port=0.1.0-port proto=1.0.0\n' +
          '20:16:03 INFO  session restored id=01J9…\n' +
          '20:18:41 WARN  capability denied cap=net.outbound\n' +
          '20:19:05 INFO  stream closed chunks=42'
        ))
      )
    );
  };

  pages.sandbox = function (s) {
    const caps = [
      ['session.read', '读取会话', true],
      ['session.write', '写入会话', true],
      ['model.invoke', '调用模型', true],
      ['tool.invoke', '调用工具', true],
      ['fs.read', '读取沙盒文件', true],
      ['fs.write', '写入沙盒文件', false],
      ['net.outbound', '出站网络', false],
      ['share.export', '导出分享', false],
      ['audit.export', '导出审计', false],
      ['web.serve', '网页版服务', true]
    ];
    const overlay = s.view === 'dangerConfirm'
      ? P.dialog({ t: '关闭沙盒？', b: '关闭后移植版不可用，相关能力会返回明确错误码，不会改用任何 Linux 版二进制执行。', danger: true, acts: ['关闭沙盒', '取消'] })
      : '';
    return h('div', { class: 'pane' },
      pageHead('settings', '沙盒与移植版', '能力授权 · 用量 · 审计'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('shield', 's') + '就绪' + h('span', { style: 'margin-left:auto' }, P.sw(true))),
          P.kv('移植版', 'DSH Linux 版 Android 移植版'),
          P.kv('版本', '0.1.0-port'),
          P.kv('协议版本', '1.0.0'),
          P.kv('进程', ':sandbox'),
          h('div', { style: 'font-size:12px;color:var(--on-surface-variant);margin-top:6px' }, '沙盒默认不开放任何能力；宿主只能通过 AIDL 受控接口调用移植版。')
        )),
        P.sectionTitle('能力授权'),
        h('div', { class: 'section' }, listCard(caps.map(function (c) {
          return h('div', { class: 'row' },
            h('span', { class: 'lead' }, icon('lock', 's')),
            h('div', { class: 'txt' }, h('div', { class: 'n' }, c[1]), h('div', { class: 'd' }, c[0])),
            P.sw(c[2]));
        }))),
        P.sectionTitle('用量'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { style: 'font-size:13px;margin-bottom:6px' }, '内存 148 MB / 512 MB'),
          h('div', { class: 'progress', style: 'margin-bottom:12px' }, '<i style="width:29%"></i>'),
          h('div', { style: 'font-size:13px;margin-bottom:6px' }, '文件配额 1.2 GB / 4 GB'),
          h('div', { class: 'progress', style: 'margin-bottom:12px' }, '<i style="width:30%"></i>'),
          h('div', { style: 'font-size:13px;margin-bottom:6px' }, '出站次数 0 / 200（未授权）'),
          h('div', { class: 'progress' }, '<i style="width:0%"></i>')
        )),
        P.sectionTitle('最近调用'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, h('div', { class: 'code-block' },
          '20:16:02 invoke port.selftest → ok\n' +
          '20:16:03 stream port.stream.echo → 42 chunks\n' +
          '20:18:41 invoke model.invoke → denied (cap)\n' +
          '20:19:05 cancel 01J9… → ok'
        ))
      ),
      overlay
    );
  };

  pages.remote = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '远程主机', 'SSH · DSH Remote'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, listCard([
          row({ lead: 'laptop', n: '电脑', d: 'me@192.168.1.20:22 · 密钥认证', val: '已连接' }),
          row({ lead: 'server', n: '工作室 Mac', d: 'DSH Remote · macOS', val: '在线' }),
          row({ lead: 'plus', n: '添加主机', d: 'SSH 或 DSH Remote' })
        ])),
        P.sectionTitle('添加 SSH 主机'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          P.kv('名称', '书房主机'),
          P.kv('Host', '192.168.1.20'),
          P.kv('Port', '22'),
          P.kv('User', 'me'),
          P.kv('认证', '密钥'),
          P.kv('主机指纹', 'SHA-256 9f:2c:…（首次需手动比对）'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' },
            h('button', { class: 'btn primary' }, '测试连接'), h('button', { class: 'btn' }, '保存'))
        )),
        P.sectionTitle('测试分步'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, h('div', { class: 'card' },
          P.kv('DNS', '12 ms'),
          P.kv('TCP', '38 ms'),
          P.kv('SSH 握手', '96 ms'),
          P.kv('认证', '142 ms'),
          P.kv('健康检查', '210 ms')
        ))
      )
    );
  };

  pages.diagnostics = function (s) {
    const overlay = s.view === 'logPreview' ? P.statePane('logPreview') : '';
    return h('div', { class: 'pane' },
      pageHead('settings', '诊断', '环境 · 启动时间线 · 日志'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('info', 's') + '环境'),
          P.kv('应用版本', 'v0.1.1-ui-beta'),
          P.kv('系统', 'Android 15 · API 35'),
          P.kv('移植版', '0.1.0-port · 协议 1.0.0'),
          P.kv('沙盒', '就绪'),
          P.kv('WebView', '宿主前端 · 127.0.0.1:8787')
        )),
        P.sectionTitle('启动时间线'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          P.kv('检查配置', '0 ms'),
          P.kv('绑定沙盒', '120 ms'),
          P.kv('握手与版本协商', '260 ms'),
          P.kv('健康检查', '410 ms'),
          P.kv('首帧可操作', '780 ms')
        )),
        P.sectionTitle('错误码'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'warn', n: 'DSH-E-4001', d: '能力未授权 · 3 次', val: '复制' }),
          row({ lead: 'warn', n: 'DSH-E-2011', d: '流式中断 · 1 次', val: '复制' })
        ])),
        P.sectionTitle('操作'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, listCard([
          row({ lead: 'download', n: '导出诊断包', d: '默认脱敏，不可关闭' }),
          row({ lead: 'spark', n: '让 AI 看诊断', d: '把诊断摘要带入新对话' }),
          row({ lead: 'refresh', n: '重启引擎', val: '需确认' }),
          row({ lead: 'trash', n: '清除缓存', val: '需确认' })
        ]))
      ),
      overlay
    );
  };

  pages.about = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '关于', 'v0.1.1-ui-beta'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card', style: 'text-align:center;padding:22px 16px' },
          h('div', { style: 'width:64px;height:64px;border-radius:20px;background:var(--primary);color:var(--on-primary);display:flex;align-items:center;justify-content:center;margin:0 auto 10px' }, icon('wave', 'l')),
          h('div', { style: 'font-size:17px;font-weight:600' }, 'DSH'),
          h('div', { style: 'font-size:12px;color:var(--on-surface-variant);margin-top:4px' }, 'v0.1.1-ui-beta (2)')
        )),
        h('div', { class: 'section', style: 'padding-top:12px;padding-bottom:24px' }, listCard([
          row({ lead: 'refresh', n: '检查更新', val: '已是最新' }),
          row({ lead: 'download', n: '更新下载源', val: '自动' }),
          row({ lead: 'book', n: '开源许可', val: '第三方组件' }),
          row({ lead: 'users', n: '项目贡献者', val: '' }),
          row({ lead: 'info', n: '项目许可与素材', d: '不使用第三方名称、标识与吉祥物' })
        ]))
      )
    );
  };

  pages.states = function () {
    const items = [
      ['empty', '空', '还没有对话', '点「新对话」开始'],
      ['loading', '加载', '骨架占位', '首屏骨架，次级内联 loading'],
      ['error', '错误', '错误码 + 重试 + 诊断', 'DSH-E-2001'],
      ['offline', '离线', '横幅 + 发送暂停', '历史可读'],
      ['unconfigured', '未配置', '缺模型渠道或主机', '给出主操作'],
      ['permissionDenied', '权限拒绝', '内联说明 + 去设置', 'DSH-E-3004'],
      ['connecting', '连接中', '分步进度 + 可取消', '本机 / 远程'],
      ['experimental', '实验', '紫虚线 + 实验胶囊', '首次启用需确认'],
      ['dangerConfirm', '危险确认', '不可恢复 + 默认取消', '遮罩不关闭'],
      ['permissionExplain', '权限说明', '逐项说明用途', '可暂不开启'],
      ['logPreview', '日志预览', '前 50 行 + 脱敏不可关', '导出走系统分享']
    ];
    return h('div', { class: 'pane' },
      pageHead('chat', '全局状态样例', '11 类 + 默认态'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px;padding-bottom:24px' }, listCard(items.map(function (it) {
          return row({ lead: 'info', n: it[1], d: it[2] + ' · ' + it[3], val: '查看', go: 'chat' });
        })))
      )
    );
  };

  pages.ds = function () {
    const T = P.T;
    const skin = T.skins.dshgo;
    const swatches = [];
    Object.keys(skin.light.color).forEach(function (k) {
      const v = skin.light.color[k];
      if (typeof v === 'string' && v.charAt(0) === '#') {
        swatches.push(h('div', { class: 'ds-swatch', style: 'background:' + v + ';color:' + (isDark(v) ? '#fff' : '#1f2228') }, k + '<br>' + v));
      }
    });
    Object.keys(skin.light.status).forEach(function (k) {
      const v = skin.light.status[k];
      swatches.push(h('div', { class: 'ds-swatch', style: 'background:' + v + ';color:' + (isDark(v) ? '#fff' : '#1f2228') }, 'status.' + k + '<br>' + v));
    });
    const accents = P.ACCENTS.map(function (a) {
      return h('div', { class: 'ds-swatch', style: 'background:' + a.color + ';color:#fff' }, a.name + '<br>' + a.color);
    }).join('');
    const typo = Object.keys(skin.typography).map(function (k) {
      const t = skin.typography[k];
      return h('div', { style: 'font-size:' + t.size + 'px;line-height:' + t.lineHeight + 'px;font-weight:' + t.weight + ';font-family:' + (t.family === 'mono' ? 'var(--font-mono)' : 'var(--font-sans)') + ';margin-bottom:6px' }, k + ' · ' + t.size + '/' + t.lineHeight + ' · ' + t.weight);
    }).join('');
    const comp = Object.keys(skin.components).map(function (k) {
      return h('div', { style: 'font-family:var(--font-mono);font-size:11px;padding:4px 0;border-bottom:1px solid rgba(0,0,0,.06)' }, k + ' = ' + JSON.stringify(skin.components[k]));
    }).join('');
    return h('div', { class: 'ds-wrap' },
      h('button', { class: 'btn', 'data-back': '1', style: 'margin-bottom:14px' }, '返回聊天'),
      h('div', { style: 'font-size:22px;font-weight:700;margin-bottom:4px' }, '设计系统 · 三套皮肤'),
      h('div', { style: 'font-size:12px;color:#5b6270;margin-bottom:16px' }, '数据源 design/tokens.json · schema ' + T.meta.schemaVersion + ' · 皮肤 ' + T.meta.skins.join(' / ') + ' · DSH Go 配色 ' + T.meta.accents.length + ' 套 · 明暗 2 套'),
      h('div', { style: 'font-size:13px;font-weight:600;margin:14px 0 8px' }, '配色（浅色）'),
      h('div', { class: 'ds-grid' }, swatches.join('')),
      h('div', { style: 'font-size:13px;font-weight:600;margin:18px 0 8px' }, '六套主题配色'),
      h('div', { class: 'ds-grid' }, accents),
      h('div', { style: 'font-size:13px;font-weight:600;margin:18px 0 8px' }, '排印'),
      h('div', { class: 'card', style: 'background:#fff' }, typo),
      h('div', { style: 'font-size:13px;font-weight:600;margin:18px 0 8px' }, '组件度量'),
      h('div', { class: 'card', style: 'background:#fff' }, comp),
      h('div', { style: 'font-size:13px;font-weight:600;margin:18px 0 8px' }, '组件样例'),
      h('div', { class: 'card', style: 'background:#fff' },
        h('div', { class: 'btn-row', style: 'margin-bottom:12px' },
          h('button', { class: 'btn primary' }, '主按钮'), h('button', { class: 'btn' }, '次按钮'),
          h('button', { class: 'btn danger' }, '危险'), h('button', { class: 'btn ghost' }, '文字按钮')),
        h('div', { class: 'btn-row', style: 'margin-bottom:12px' },
          capsule('运行中', ''), capsule('待确认', 'warn'), capsule('已失败', 'err'), capsule('实验', 'exp'), capsule('离线', 'idle')),
        h('div', { class: 'input-pill', style: 'margin-bottom:12px' },
          h('button', { class: 'plus' }, icon('plus')),
          h('div', { class: 'ph' }, '给 DSH 发消息…'),
          h('button', { class: 'mic' }, icon('mic')),
          h('button', { class: 'send' }, icon('send', 's'))),
        h('div', { class: 'summary-row' }, icon('check', 's') + '已完成 · 3 次工具调用 · 1 条消息' + h('span', { class: 'chev' }, icon('chevD', 's'))),
        h('div', { class: 'proc-row' }, icon('refresh', 's') + h('span', { class: 'step-tag' }, '运行') + 'python3 make_chart.py'),
        h('div', { class: 'bubble-user', style: 'margin:10px 0' }, '用户气泡 · 右对齐 · 最大宽 80%'),
        h('div', { class: 'reply' }, '助手回复默认无框，可切换为卡片或左竖线。'),
        h('div', { class: 'card', style: 'margin-top:10px' },
          h('div', { class: 'card-head' }, icon('layers', 's') + '交付了 2 个文件'),
          h('div', { class: 'file-row' }, h('div', { class: 'file-tile' }, icon('grid')), h('div', { class: 'file-meta' }, h('div', { class: 'n' }, '10月花销表.xlsx'), h('div', { class: 'd' }, '按类别汇总 · 3 个工作表'))))
      )
    );
  };

  function isDark(hex) {
    const v = hex.replace('#', '');
    const r = parseInt(v.substring(0, 2), 16), g = parseInt(v.substring(2, 4), 16), b = parseInt(v.substring(4, 6), 16);
    return (r * 0.299 + g * 0.587 + b * 0.114) < 140;
  }
})();
