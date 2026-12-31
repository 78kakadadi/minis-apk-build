(function () {
  const P = window.PROTO;
  const h = P.h, icon = P.icon, row = P.row, listCard = P.listCard, capsule = P.capsule;
  const pages = (P.pages = P.pages || {});

  pages.linuxsandbox = function (s) {
    const overlay = s.view === 'dangerConfirm'
      ? P.dialog({ t: '重置运行环境？', b: '将删除本机数据后重新安装运行环境，用于修复无法启动的环境。可选保留界面配置与技能。此操作不可撤销，需要的对话请先导出。', danger: true, acts: ['删除并重置', '取消'] })
      : (s.view === 'permissionExplain'
        ? P.dialog({ t: '开放工作区共享？', b: '允许外部支持 SAF 的文件管理器读写 /root/workspace。关闭后立即收回外部书签权限。电脑 USB（MTP）不会显示这些目录。', acts: ['开启共享', '取消'] })
        : '');

    const install = h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
      h('div', { class: 'card-head' }, icon('download', 's') + '安装运行环境' + h('span', { class: 'metric' }, '约 220 MB')),
      h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6;margin-bottom:10px' }, '在应用内安装 Alpine Linux、Node 与 DSH 运行时，无需 Root，也不用另装 Termux。请预留约 220 MB 空间。'),
      P.kv('校验运行环境', '完成'),
      P.kv('解压 Alpine', '完成'),
      P.kv('安装 Node 22', '进行中'),
      P.kv('写入 DSH 运行时', '等待'),
      P.kv('健康检查', '等待'),
      h('div', { class: 'btn-row', style: 'margin-top:10px' }, h('button', { class: 'btn' }, '取消初始化'), h('button', { class: 'btn ghost' }, '查看日志'))
    ));

    return h('div', { class: 'pane' },
      P.topbar({ left: h('button', { class: 'circle-btn', 'data-back': '1' }, icon('arrowL', 's')), title: 'Linux 沙盒', sub: 'DSH 可调用 · Alpine Linux', dot: '' }),
      h('div', { class: 'scroll' },
        h('div', { class: 'section', style: 'padding-top:12px' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('cpu', 's') + '运行中' + h('span', { class: 'metric' }, '2 小时 14 分')),
          P.kv('系统', 'Alpine Linux 3.21 · aarch64'),
          P.kv('运行时', 'DSH 0.1.0-port · Node 22.14.0'),
          P.kv('监听', '127.0.0.1:3080'),
          P.kv('工作区', '/root/workspace'),
          P.kv('DSH 调用', '已授权 · 4 项能力'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' },
            h('button', { class: 'btn' }, '启动'), h('button', { class: 'btn' }, '停止'), h('button', { class: 'btn' }, '重启'))
        )),
        h('div', { class: 'section', style: 'padding-top:10px' },
          P.banner('warn', '启动方式：兼容启动（tawcroot 失败，可停止后重试）', '重试')
        ),
        install,
        P.sectionTitle('运行环境'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'cpu', n: 'DSH', d: '内置版本 0.1.0-port', val: '运行中' }),
          row({ lead: 'code', n: 'Node.js', d: '内置 22.14.0', val: '运行中' }),
          row({ lead: 'db', n: 'Alpine', d: '3.21 基础系统', val: '已解压' }),
          row({ lead: 'code', n: 'Python', d: '3.11 · /opt/python/bin', val: '可用' }),
          row({ lead: 'refresh', n: '检查更新', d: '引擎随应用更新', val: '已是最新' })
        ])),
        P.sectionTitle('启动与后台'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'rocket', n: '打开 App 时自动启动', right: P.sw(true) }),
          row({ lead: 'x', n: '划掉任务时停止本机引擎', right: P.sw(false) }),
          row({ lead: 'shield', n: '自动进入安全模式', d: '连续两次启动失败后不加载插件', right: P.sw(true) }),
          row({ lead: 'warn', n: '以安全模式启动', val: '手动' })
        ])),
        P.sectionTitle('日志'),
        h('div', { class: 'section' }, h('div', { class: 'code-block' },
          '20:16:01 INFO  runtime unpacked ubuntu=22.04 node=22.14.0\n' +
          '20:16:02 INFO  tawcroot failed code=1, fallback=compat\n' +
          '20:16:03 INFO  engine listening 127.0.0.1:3080\n' +
          '20:18:41 WARN  sandbox.exec denied cap=net.outbound\n' +
          '20:19:05 INFO  workspace mounted /root/workspace'
        )),
        P.sectionTitle('高级'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'globe', n: '网络代理', d: '不含账号密码的 HTTP / HTTPS 地址', val: '未设置' }),
          row({ lead: 'memory', n: '本机引擎堆上限', d: '仅限制 Node 老生代堆', val: '自动' }),
          row({ lead: 'wifi', n: '本机引擎 DNS', d: '最多 3 个 IP，空格或逗号分隔', val: '自动' }),
          row({ lead: 'clock', n: '本机引擎启动超时', val: '3 分钟' }),
          row({ lead: 'terminal', n: '启动方式', val: '直接 / 兼容' }),
          row({ lead: 'history', n: '启用工作区索引救援', d: '索引损坏时用独立救援索引', right: P.sw(false) }),
          row({ lead: 'refresh', n: '恢复使用原索引', val: '可用' })
        ])),
        P.sectionTitle('Alpine 目录共享（SAF）'),
        h('div', { class: 'section' }, listCard([
          row({ lead: 'folderOpen', n: '开放工作区共享', d: '外部文件管理器读写 /root/workspace', right: P.sw(true) }),
          row({ lead: 'warn', n: 'Alpine 根目录（维护模式）', d: '高危检修开关，先彻底停止引擎', right: P.sw(false) }),
          row({ lead: 'folder', n: '在文件管理器中查看', val: '打开' }),
          row({ lead: 'save', n: '备份家目录', d: '仅维护模式可用 · 未加密 ZIP' })
        ])),
        P.sectionTitle('DSH 调用沙盒'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { class: 'card-head' }, icon('shield', 's') + '沙盒调用审计' + h('span', { class: 'metric' }, '今日 42 次')),
          P.kv('本分钟', '17 / 120'),
          P.kv('今日预算', '42 / 2000'),
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.6;margin-bottom:8px' }, 'DSH 在对话里执行的命令与文件改动都落在 Linux 沙盒内；能力未授权时返回错误码并记入审计，不会改用任何未移植的 Linux 二进制。'),
          P.kv('执行命令', '需确认 · 按权限预设'),
          P.kv('文件读写', '/root/workspace'),
          P.kv('拒绝次数', '3'),
          h('div', { class: 'btn-row', style: 'margin-top:10px' }, h('button', { class: 'btn' }, '导出审计'), h('button', { class: 'btn ghost' }, '查看全部'))
        )),
        P.sectionTitle('改进点（相对 DSH Go 沙盒系统）'),
        h('div', { class: 'section' }, h('div', { class: 'card' },
          h('div', { style: 'font-size:13px;color:var(--on-surface-variant);line-height:1.8' },
            '基础系统改用 Alpine（低耗电、约 220 MB，替代 Ubuntu）；能力默认全关，每次调用逐项校验；新增配额与限流（每分钟 120 次、每日 2000 次，超限返回 DSH-E-4006 / DSH-E-4004）；内存与存储硬上限；命令、文件与网络全量审计并可导出；引擎崩溃自动重绑；宿主与沙盒独立进程（:sandbox），仅经 AIDL 受控调用；关闭维护模式共享，工作区共享默认收窄到 /root/workspace；对外标注兼容实现（非官方移植）。')
        )),
        P.sectionTitle('重置与卸载'),
        h('div', { class: 'section', style: 'padding-bottom:24px' }, listCard([
          row({ lead: 'refresh', n: '重置运行环境', d: '删除本机数据后重新安装，用于修复无法启动的环境', val: '需确认', go: 'linuxsandbox' }),
          row({ lead: 'trash', n: '卸载运行环境', d: '释放存储空间；对话、工作区与插件都会删除', val: '需确认' })
        ]))
      ),
      overlay
    );
  };
})();
