(function () {
  const P = window.PROTO;
  const h = P.h, icon = P.icon, row = P.row, listCard = P.listCard, capsule = P.capsule;
  const pages = (P.pages = P.pages || {});

  function pageHead(back, title, sub) {
    return P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: title, sub: sub || '', dot: '' });
  }

  pages.terminal = function (s) {
    const body = h('div', { class: 'terminal' },
      h('div', { class: 'm' }, '# 对话的终端 · 命令在当前工作区执行'),
      h('div', null, h('span', { class: 'p' }, 'dsh@phone') + ':~/work/dsh$ python3 make_chart.py'),
      h('div', null, '读取 账单-10月.csv … 31 行'),
      h('div', null, '按类别汇总 … 4 类'),
      h('div', null, '写出 out/10月花销趋势.png'),
      h('div', { class: 'm' }, '完成 · 用时 1.8s'),
      h('div', null, h('span', { class: 'p' }, 'dsh@phone') + ':~/work/dsh$ ')
    );
    return h('div', { class: 'pane' },
      pageHead('chat', '终端', '本机 · ~/work/dsh'),
      h('div', { class: 'chips', style: 'padding-top:4px' },
        h('span', { class: 'chip active' }, '终端 1'),
        h('span', { class: 'chip' }, '终端 2'),
        h('span', { class: 'chip' }, '+')
      ),
      h('div', { class: 'scroll' }, h('div', { class: 'section', style: 'padding-top:8px' }, body)),
      h('div', { class: 'input-dock' },
        h('div', { class: 'chips', style: 'padding:0' },
          h('span', { class: 'chip' }, 'Esc'), h('span', { class: 'chip' }, 'Tab'), h('span', { class: 'chip' }, 'Ctrl'), h('span', { class: 'chip' }, '↑'), h('span', { class: 'chip' }, '↓'), h('span', { class: 'chip' }, '中断')
        ),
        h('div', { class: 'input-pill' },
          h('div', { class: 'ph typing' }, 'python3 '),
          h('button', { class: 'send' }, icon('send', 's'))
        )
      )
    );
  };

  pages.workspace = function () {
    return h('div', { class: 'pane' },
      pageHead('chat', '工作区', '~/work/dsh · 12 项'),
      h('div', { class: 'section', style: 'padding-top:10px' },
        h('div', { class: 'search-box', style: 'margin:0 0 10px' }, icon('search', 's') + '搜索文件名'),
        h('div', { class: 'chips', style: 'padding:0 0 10px' },
          h('span', { class: 'chip active' }, '名称'), h('span', { class: 'chip' }, '最近修改'), h('span', { class: 'chip' }, '大小')
        )
      ),
      h('div', { class: 'scroll' },
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'folderOpen', n: 'out', d: '2 个文件 · 刚刚', val: '' }),
          row({ lead: 'folderOpen', n: 'app', d: '18 个文件 · 昨天', val: '' }),
          row({ lead: 'file', n: '账单-10月.csv', d: '31 行 · 12 KB', val: '' }),
          row({ lead: 'file', n: 'README.md', d: '2.1 KB', val: '' }),
          row({ lead: 'file', n: '10月花销表.xlsx', d: '3 个工作表 · 48 KB', val: '' })
        )),
        P.sectionTitle('最近查看'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          row({ lead: 'file', n: '账单-10月.csv', d: '本对话 · 5 分钟前' }),
          row({ lead: 'image', n: '10月花销趋势.png', d: '本对话 · 2 分钟前' })
        ))
      )
    );
  };

  pages.plugins = function (s) {
    return h('div', { class: 'pane' },
      pageHead('settings', '插件', '装在当前使用的主机上'),
      h('div', { class: 'section', style: 'padding-top:10px' },
        h('div', { class: 'search-box', style: 'margin:0 0 10px' }, icon('search', 's') + '搜索插件'),
        h('div', { class: 'chips', style: 'padding:0' },
          h('span', { class: 'chip active' }, '全部'), h('span', { class: 'chip' }, '已安装'), h('span', { class: 'chip' }, '可更新'), h('span', { class: 'chip' }, '实验')
        )
      ),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'list-card' },
          row({ lead: 'plugin', n: 'dsh-chart', d: '图表与表格卡片 · v1.4.0 · 权限 2 项', val: '已启用' }),
          row({ lead: 'plugin', n: 'dsh-table', d: '表格渲染 · v1.1.2 · 权限 1 项', val: '已启用' }),
          row({ lead: 'plugin', n: 'dsh-voice', d: '语音输入与朗读 · v0.9.0', val: '可更新' }),
          row({ lead: 'plugin', n: 'dsh-canvas', d: 'HTML 小应用 · 实验', val: '未安装', right: h('span', { class: 'status-capsule exp', style: 'margin-right:6px' }, '实验') })
        )),
        P.sectionTitle('插件详情'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('plugin', 's') + 'dsh-chart' + h('span', { class: 'metric' }, 'v1.4.0')),
          P.kv('来源', '插件市场 · 签名已校验'),
          P.kv('权限', '读取回复内容 · 渲染卡片'),
          P.kv('原生界面', '工具卡 / 面板'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' },
            h('button', { class: 'btn' }, '原生设置'), h('button', { class: 'btn' }, '它的网页界面'), h('button', { class: 'btn danger' }, '卸载'))
        ))
      )
    );
  };

  pages.mcp = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '连接器与 MCP', '5 个连接器 · 2 个 MCP 服务器'),
      h('div', { class: 'scroll' },
        P.sectionTitle('连接器'),
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'link', n: '飞书', d: '未授权', val: '连接' }),
          row({ lead: 'link', n: '企业微信', d: '未授权', val: '连接' }),
          row({ lead: 'link', n: '钉钉', d: '已过期', val: '重新授权' }),
          row({ lead: 'link', n: 'Notion', d: '已连接 · 3 个页面', val: '已连接' }),
          row({ lead: 'link', n: 'Linear', d: '未授权', val: '连接' })
        )),
        P.sectionTitle('MCP 服务器'),
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'server', n: 'filesystem', d: 'HTTP/SSE · 6 个工具', val: '已启用' }),
          row({ lead: 'server', n: 'github', d: 'HTTP/SSE · 14 个工具', val: '已启用' }),
          row({ lead: 'plus', n: '添加 MCP 服务器', d: 'HTTP / SSE / stdio 远程桥接' }),
          row({ lead: 'download', n: '从 Codex / Claude Code 导入', d: '读取本机已有配置' })
        )),
        h('div', { class: 'section', style: 'padding:12px 16px 20px' },
          h('div', { class: 'card' },
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, 'stdio 需要远程桥接，本机不提供 stdio 运行环境。授权走 Custom Tabs 与 PKCE，回调地址由应用注册。')
          )
        )
      )
    );
  };

  pages.phonecontrol = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '手机操控', '看屏幕、帮你点按，随时可以停'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('shield', 's') + '可以操作手机' + h('span', { style: 'margin-left:auto' }, P.sw(false))),
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '开启后本机引擎可以读取屏幕、点按与输入。密码、验证码、付款与系统设置默认交还给你。')
        )),
        P.sectionTitle('确认方式'),
        h('div', { class: 'section' }, P.seg([{ id: 'always', label: '每次都询问' }, { id: 'task', label: '本任务免确认' }, { id: 'never', label: '始终免确认' }], 'always')),
        P.sectionTitle('应用名单'),
        h('div', { class: 'section' }, h('div', { class: 'list-card' },
          row({ lead: 'lock', n: '银行与支付', d: '4 个不碰', val: '已拦截' }),
          row({ lead: 'warn', n: '社交与通讯', d: '1 个每步确认', val: '每步确认' }),
          row({ lead: 'check', n: '日历与时钟', d: '2 个允许', val: '允许' })
        )),
        P.sectionTitle('最近操作'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          row({ lead: 'calendar', n: '新建「周五 15:00 看牙」', d: '日历 · 点按 · 20:41', val: '已执行' }),
          row({ lead: 'bell', n: '设一个 7:30 的闹钟', d: '时钟 · 打开 App · 20:40', val: '已执行' })
        ))
      )
    );
  };

  pages.schedules = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '自动化任务', '定时与周期任务'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'list-card' },
          row({ lead: 'calendar', n: '每天 9:00 汇总昨日提交', d: '工作区 ~/work/dsh · 关联对话 1 个', val: '已启用' }),
          row({ lead: 'calendar', n: '每周一生成周报草稿', d: '需单独授权', val: '待授权' }),
          row({ lead: 'plus', n: '新建自动化任务', d: '定时或周期' })
        )),
        P.sectionTitle('运行历史'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          row({ lead: 'check', n: '今天 9:00 · 汇总昨日提交', d: '用时 41 秒 · 3 步', val: '成功' }),
          row({ lead: 'warn', n: '昨天 9:00 · 汇总昨日提交', d: '主机未连接', val: '失败' })
        ))
      )
    );
  };

  pages.bots = function () {
    return h('div', { class: 'pane' },
      pageHead('features', 'DS Bot', '引用片段 · 工作目录'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'list-card' },
          row({ lead: 'bot', n: '发布检查 Bot', d: '工作目录 ~/work/dsh · 引用 3 段', val: '打开' }),
          row({ lead: 'bot', n: '周报 Bot', d: '工作目录 ~/work/dsh', val: '打开' }),
          row({ lead: 'plus', n: '复制一个 Bot', d: '从已有对话创建' })
        )),
        h('div', { class: 'section', style: 'padding:12px 16px 20px' },
          h('div', { class: 'card' },
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '在对话里选中一段文字，点「引用」即可把片段带进 Bot 对话。')
          )
        )
      )
    );
  };

  pages.share = function (s) {
    const overlay = s.view === 'dangerConfirm'
      ? P.dialog({ t: '撤销这个分享链接？', b: '撤销后拿到链接的人将无法再打开回放。已保存过内容的人不受影响。', danger: true, acts: ['撤销链接', '取消'] })
      : '';
    return h('div', { class: 'pane' },
      pageHead('features', '分享与回放', '一个面板：链接 / 图片 / 文件 / 文字'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, P.seg([{ id: 'link', label: '链接' }, { id: 'image', label: '图片' }, { id: 'file', label: '文件' }, { id: 'text', label: '文字' }], 'link')),
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('link', 's') + '端到端加密回放链接'),
          h('div', { class: 'code-block' }, 'https://share.example/r/9f2c#k=8b1e…'),
          h('div', { style: 'font-size:12px;color:var(--on-surface-variant);margin:8px 0' }, '密钥只在链接的 # 之后，服务器看不到内容。过期：7 天。脱敏已开启。'),
          h('div', { class: 'btn-row' },
            h('button', { class: 'btn primary' }, '复制链接'), h('button', { class: 'btn' }, '二维码'), h('button', { class: 'btn danger' }, '撤销'))
        )),
        P.sectionTitle('我的分享链接'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          row({ lead: 'link', n: '10 月花销表 · 回放', d: '12 条消息 · 7 天后过期', val: '有效' }),
          row({ lead: 'link', n: '修复登录按钮重复提交 · 回放', d: '已撤销', val: '失效' })
        ))
      ),
      overlay
    );
  };

  pages.hive = function () {
    const cells = [
      { n: 'DSH · 这台手机', s: '1 在忙 · 10 分钟', busy: true },
      { n: 'Codex · 书房主机', s: '补全蜂巢跨端测试', busy: true },
      { n: 'Claude · MacBook', s: '等你允许一个操作', busy: true },
      { n: 'Qwen Code · 云主机 2', s: '校对构建机产物哈希', busy: true },
      { n: 'Gemini CLI · MacBook', s: '扫完依赖锁文件', busy: false },
      { n: 'Goose · 书房主机', s: '整理六语发布说明', busy: false }
    ];
    return h('div', { class: 'pane' },
      pageHead('agent', '蜂巢', '4 台设备 · 7 个在忙'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'honeycomb' }, cells.map(function (c) {
          return h('div', { class: 'hex' + (c.busy ? ' busy' : '') }, h('div', { class: 'n' }, c.n) + h('div', { class: 's' }, c.s));
        }).join(''))),
        P.sectionTitle('房间'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('users', 's') + '安全与发版门禁' + h('span', { class: 'metric' }, '拆分工作')),
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6;margin-bottom:8px' }, '共享任务板：修复登录重复提交 2/4、补全蜂巢跨端测试 2/3、手机端实机冒烟 1/2。'),
          h('div', { class: 'btn-row' }, h('button', { class: 'btn' }, '任务板'), h('button', { class: 'btn' }, '各自作答'))
        )),
        P.sectionTitle('等你决定'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'card', style: 'border:1px solid var(--status-warning)' },
          h('div', { class: 'card-head' }, icon('warn', 's') + 'Claude 等你允许' + h('span', { class: 'metric' }, '15 分钟')),
          h('div', { class: 'code-block', style: 'margin:8px 0' }, 'python3 tooling/release_assets.py --verify dist/v2.1.0'),
          h('div', { class: 'btn-row' },
            h('button', { class: 'btn primary' }, '允许'), h('button', { class: 'btn' }, '拒绝'),
            h('button', { class: 'btn ghost' }, '允许此类 · 本房间放行'))
        ))
      )
    );
  };

  pages.tavern = function () {
    return h('div', { class: 'pane' },
      pageHead('features', '酒馆', '角色卡 · 舞台 · 群聊'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'grid2' },
          h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon('book', 's')), h('span', null, '书架'), h('span', { class: 'd' }, '12 个角色')),
          h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon('users', 's')), h('span', null, '群聊'), h('span', { class: 'd' }, '3 个进行中')),
          h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon('image', 's')), h('span', null, '舞台'), h('span', { class: 'd' }, '背景与立绘')),
          h('button', { class: 'tile' }, h('span', { class: 'ico' }, icon('upload', 's')), h('span', null, '导入角色卡'), h('span', { class: 'd' }, 'PNG / JSON'))
        )),
        P.sectionTitle('最近对话'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          row({ lead: 'book', n: '深夜便利店', d: '32 条消息 · 昨天', val: '继续' }),
          row({ lead: 'book', n: '星际信使', d: '8 条消息 · 上周', val: '继续' })
        ))
      )
    );
  };

  pages.pets = function () {
    return h('div', { class: 'pane' },
      pageHead('settings', '宠物与创意工坊', '自有素材 · 不使用第三方形象'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('spark', 's') + '状态宠物' + h('span', { class: 'metric' }, '已选：像素鲸')),
          h('div', { style: 'display:flex;gap:10px;align-items:center;padding:6px 0' },
            h('span', { style: 'width:52px;height:40px;border-radius:16px 16px 12px 12px;background:var(--accent-soft);border:1px solid var(--outline-variant);display:inline-flex;align-items:center;justify-content:center;color:var(--primary)' }, icon('spark')),
            h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '干活时敲代码、做完翻跟头、闲下来打盹。形象与动效均为本项目自有占位素材。')
          ),
          h('div', { class: 'btn-row', style: 'margin-top:10px' },
            h('button', { class: 'btn' }, 'App 外悬浮'), h('button', { class: 'btn' }, '画中画'), h('button', { class: 'btn ghost' }, '让 AI 做宠物'))
        )),
        P.sectionTitle('创意工坊'),
        h('div', { class: 'section', style: 'padding-bottom:20px' }, h('div', { class: 'list-card' },
          row({ lead: 'palette', n: '主题包', d: '12 个社区主题 · 支持临时预览', val: '浏览' }),
          row({ lead: 'spark', n: '宠物包', d: '5 个社区宠物', val: '浏览' }),
          row({ lead: 'upload', n: '我的投稿', d: '2 个已发布', val: '' })
        ))
      )
    );
  };

  pages.companion = function () {
    return h('div', { class: 'pane' },
      pageHead('features', '伙伴小屋', '五页签 · 记忆留在手机本地'),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card', style: 'text-align:center;padding:24px 16px' },
          h('div', { style: 'width:96px;height:96px;border-radius:50%;background:var(--accent-soft);border:1px solid var(--outline-variant);margin:0 auto 12px;display:flex;align-items:center;justify-content:center;color:var(--primary)' }, icon('spark', 'l')),
          h('div', { style: 'font-size:15px;font-weight:600;margin-bottom:4px' }, '全屏玻璃球 · 自有占位形象'),
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6' }, '平时闲聊；干活时也能让她在蜂巢里拉人处理，做完再叫你。记忆只保存在这台手机上。')
        )),
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'list-card' },
          row({ lead: 'heart', n: '她一直在', d: '看屏与通知留意', right: P.sw(true) }),
          row({ lead: 'users', n: '门廊', d: '结契串门 · 明信片', val: '3 位好友' }),
          row({ lead: 'globe', n: '鲸屿', d: '3D 盒庭 · 纸面卡片', val: '已领取' })
        )),
        h('div', { class: 'bottom-nav', style: 'margin-top:14px;border-radius:16px;border:1px solid var(--outline-variant)' },
          h('button', { class: 'nav-item active' }, h('span', { class: 'pill' }, icon('heart', 's')), '小屋'),
          h('button', { class: 'nav-item' }, h('span', { class: 'pill' }, icon('book', 's')), '记忆'),
          h('button', { class: 'nav-item' }, h('span', { class: 'pill' }, icon('comment', 's')), '交代'),
          h('button', { class: 'nav-item' }, h('span', { class: 'pill' }, icon('spark', 's')), '她')
        )
      )
    );
  };
})();
