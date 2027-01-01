/* Minis Pro Web UI
 * 纯原生，无依赖：桌面窗口（WebKitGTK）和手机浏览器跑同一份。
 */
(() => {
  "use strict";

  const $ = (sel) => document.querySelector(sel);
  const el = (tag, cls, text) => {
    const n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined) n.textContent = text;
    return n;
  };

  const S = {
    token: "",
    base: "",
    models: [],
    conversations: [],
    currentId: "",
    current: null,
    hosts: [],
    providers: [],
    settings: {},
    activeMsg: "",
    sending: false,
    es: null,
    unread: {},
  };

  // 启动阶段的白屏最难查：把异常直接显示出来，用户能截图给我们
  function fatal(msg) {
    let bar = document.getElementById("fatal");
    if (!bar) {
      bar = document.createElement("div");
      bar.id = "fatal";
      bar.style.cssText =
        "position:fixed;left:0;right:0;top:0;z-index:99;background:#5a1f1f;color:#ffd7d3;" +
        "padding:8px 12px;font:12px/1.5 sans-serif;white-space:pre-wrap";
      document.body.prepend(bar);
    }
    bar.textContent = "启动出错：" + msg;
  }
  window.addEventListener("error", (e) => fatal(e.message || "脚本错误"));
  window.addEventListener("unhandledrejection", (e) =>
    fatal((e.reason && (e.reason.message || e.reason)) || "未处理的异常")
  );

  // ------------------------------------------------------------ 网络

  function api(path, options) {
    const opt = options || {};
    const headers = Object.assign(
      { "Content-Type": "application/json" },
      opt.headers || {},
      { Authorization: "Bearer " + S.token }
    );
    return fetch(path, Object.assign({}, opt, { headers })).then(async (r) => {
      const text = await r.text();
      let data = {};
      try { data = text ? JSON.parse(text) : {}; } catch (e) { data = { error: text.slice(0, 200) }; }
      if (!r.ok) throw new Error(data.error || ("HTTP " + r.status));
      return data;
    });
  }

  function toast(msg, ms) {
    const t = $("#toast");
    t.textContent = msg;
    t.classList.remove("hidden");
    clearTimeout(toast._t);
    toast._t = setTimeout(() => t.classList.add("hidden"), ms || 2600);
  }

  function fmtTime(ms) {
    if (!ms) return "";
    const d = new Date(ms);
    const now = new Date();
    const sameDay = d.toDateString() === now.toDateString();
    const hh = String(d.getHours()).padStart(2, "0");
    const mm = String(d.getMinutes()).padStart(2, "0");
    if (sameDay) return hh + ":" + mm;
    return (d.getMonth() + 1) + "-" + d.getDate() + " " + hh + ":" + mm;
  }

  // ------------------------------------------------------------ 初始化

  async function boot() {
    const params = new URLSearchParams(location.search);
    const qk = params.get("k");
    if (qk) {
      localStorage.setItem("minis_token", qk);
      history.replaceState(null, "", location.pathname);
    }
    S.token = localStorage.getItem("minis_token") || "";
    if (!S.token) {
      document.body.innerHTML =
        '<div style="padding:40px;color:#9aa3b2;font-family:sans-serif">' +
        "需要配对：请在电脑上用带 <code>?k=令牌</code> 的地址打开一次，或到设置里复制配对地址。</div>";
      return;
    }
    try {
      await refreshState();
    } catch (e) {
      toast(e.message);
      return;
    }
    if (!new URLSearchParams(location.search).get("nosse")) connectEvents();
    renderConversations();
    renderModels();
    renderHosts();
    renderProviders();
    renderSettings();
    bindUI();
  }

  async function refreshState() {
    const data = await api("/api/state");
    S.settings = data;
    S.models = data.models || [];
    S.providers = data.providers || [];
    S.hosts = data.hosts || [];
    $("#device-line").textContent =
      data.deviceName + " · " + (data.lan && data.lan[0] ? data.lan[0] : "127.0.0.1") + ":" + data.port;
    const convs = await api("/api/conversations");
    S.conversations = convs.conversations || [];
  }

  function connectEvents() {
    if (S.es) S.es.close();
    S.es = new EventSource("/events?k=" + encodeURIComponent(S.token));
    S.es.addEventListener("delta", (ev) => onDelta(JSON.parse(ev.data)));
    S.es.addEventListener("done", (ev) => onDone(JSON.parse(ev.data)));
    S.es.addEventListener("install", (ev) => onInstall(JSON.parse(ev.data)));
    S.es.addEventListener("host", (ev) => onHostEvent(JSON.parse(ev.data)));
    S.es.onerror = () => { /* EventSource 自己会重连 */ };
  }

  // ------------------------------------------------------------ 会话列表

  function renderConversations() {
    const box = $("#conv-list");
    box.innerHTML = "";
    if (!S.conversations.length) {
      const tip = el("div", "conv");
      tip.style.color = "var(--muted)";
      tip.style.cursor = "default";
      tip.textContent = "还没有对话";
      box.appendChild(tip);
      return;
    }
    S.conversations.forEach((c) => {
      const row = el("div", "conv" + (c.id === S.currentId ? " active" : ""));
      const del = el("span", "del", "✕");
      del.onclick = async (e) => {
        e.stopPropagation();
        if (!confirm("删除这个对话？")) return;
        await api("/api/conversations/" + c.id, { method: "DELETE" });
        if (S.currentId === c.id) { S.currentId = ""; S.current = null; showEmpty(); }
        await refreshState();
        renderConversations();
      };
      const t = el("div", "t", c.title || "新对话");
      const s = el("div", "s");
      s.appendChild(el("span", null, fmtTime(c.updatedAt)));
      s.appendChild(el("span", null, (c.messageCount || 0) + " 条"));
      row.appendChild(del);
      row.appendChild(t);
      row.appendChild(s);
      row.onclick = () => openConversation(c.id);
      box.appendChild(row);
    });
  }

  function showEmpty() {
    $("#messages").innerHTML = "";
    const empty = el("div", "empty");
    empty.innerHTML =
      '<div class="empty-card"><div class="empty-logo">M</div><h1>先打开一个对话</h1>' +
      "<p>左边选一个已有对话，或点左上角 ＋ 新建。<br>这里会自动同步手机端的对话与供应商。</p>" +
      '<button id="btn-empty-new2" class="primary">新建对话</button></div>';
    $("#messages").appendChild(empty);
    const b = $("#btn-empty-new2");
    if (b) b.onclick = newConversation;
    $("#conv-title").textContent = "Minis Pro";
  }

  async function newConversation() {
    const data = await api("/api/conversations", { method: "POST", body: JSON.stringify({}) });
    await refreshState();
    renderConversations();
    openConversation(data.conversation.id);
    closeNav();
  }

  async function openConversation(id) {
    S.currentId = id;
    renderConversations();
    try {
      const data = await api("/api/conversations/" + id);
      S.current = data.conversation;
      $("#conv-title").textContent = S.current.title || "对话";
      renderMessages();
      closeNav();
    } catch (e) {
      toast(e.message);
    }
  }

  // ------------------------------------------------------------ 消息

  function renderMessages() {
    const box = $("#messages");
    box.innerHTML = "";
    const msgs = (S.current && S.current.messages) || [];
    msgs.forEach((m) => box.appendChild(renderMessage(m)));
    scrollBottom();
    const last = msgs[msgs.length - 1];
    if (last && last.role === "assistant" && last.pending) {
      S.activeMsg = last.id;
      S.sending = true;
      toggleSending(true);
    } else {
      S.activeMsg = "";
      S.sending = false;
      toggleSending(false);
    }
  }

  function renderMessage(m) {
    const wrap = el("div", "msg " + (m.role === "user" ? "user" : "assistant"));
    wrap.dataset.id = m.id;
    const b = el("div", "bubble");
    if (m.role === "assistant" && m.reasoning) {
      const d = document.createElement("details");
      d.className = "thinking";
      const sum = document.createElement("summary");
      sum.textContent = "思考过程";
      d.appendChild(sum);
      d.appendChild(el("div", "reason-text", m.reasoning));
      b.appendChild(d);
    }
    const tools = m.tools || [];
    tools.forEach((tool) => {
      const box = el("div", "tool");
      const n = el("div", "n", (tool.name || "tool") + (tool.status ? " · " + tool.status : ""));
      box.appendChild(n);
      const out = tool.output || "";
      if (out) {
        const pre = el("pre", null, out);
        box.appendChild(pre);
      }
      b.appendChild(box);
    });
    const textNode = el("div", "text");
    textNode.textContent = m.text || "";
    if (m.pending) textNode.classList.add("cursor");
    b.appendChild(textNode);
    if (m.error) b.appendChild(el("div", "err", m.error));
    const meta = el("div", "meta");
    const modelName = m.model && (m.model.name || m.model.id);
    meta.textContent = [modelName, m.at ? fmtTime(m.at) : "", m.elapsedMs ? (m.elapsedMs / 1000).toFixed(1) + "s" : ""]
      .filter(Boolean).join(" · ");
    if (meta.textContent) b.appendChild(meta);
    wrap.appendChild(b);
    return wrap;
  }

  function scrollBottom() {
    const box = $("#messages");
    box.scrollTop = box.scrollHeight;
  }

  function nearBottom() {
    const box = $("#messages");
    return box.scrollHeight - box.scrollTop - box.clientHeight < 120;
  }

  function ensureAssistantBubble(mid) {
    let node = document.querySelector('.msg[data-id="' + mid + '"]');
    if (!node) {
      node = renderMessage({ id: mid, role: "assistant", text: "", pending: true });
      $("#messages").appendChild(node);
    }
    return node;
  }

  function onDelta(d) {
    if (d.conversationId !== S.currentId) return;
    const stick = nearBottom();
    const node = ensureAssistantBubble(d.messageId);
    const textNode = node.querySelector(".text");
    if (d.kind === "reasoning") {
      let details = node.querySelector("details.thinking");
      if (!details) {
        details = document.createElement("details");
        details.className = "thinking";
        const sum = document.createElement("summary");
        sum.textContent = "思考过程";
        details.appendChild(sum);
        details.appendChild(el("div", "reason-text", ""));
        const bubble = node.querySelector(".bubble");
        bubble.insertBefore(details, bubble.firstChild);
      }
      details.querySelector(".reason-text").textContent += d.text;
    } else {
      textNode.textContent += d.text;
      textNode.classList.add("cursor");
    }
    if (stick) scrollBottom();
  }

  function onDone(d) {
    if (d.conversationId !== S.currentId) {
      refreshState().then(renderConversations);
      return;
    }
    const node = document.querySelector('.msg[data-id="' + d.messageId + '"]');
    if (node) {
      const textNode = node.querySelector(".text");
      if (textNode) textNode.classList.remove("cursor");
      if (d.error) {
        const b = node.querySelector(".bubble");
        if (!node.querySelector(".err")) b.appendChild(el("div", "err", d.error));
      }
    }
    S.sending = false;
    S.activeMsg = "";
    toggleSending(false);
    refreshState().then(() => { renderConversations(); });
  }

  // ------------------------------------------------------------ 发送

  function toggleSending(on) {
    $("#btn-send").classList.toggle("hidden", on);
    $("#btn-stop").classList.toggle("hidden", !on);
  }

  async function send() {
    const input = $("#input");
    const text = input.value.trim();
    if (!text || S.sending) return;
    if (!S.currentId) {
      const data = await api("/api/conversations", { method: "POST", body: JSON.stringify({}) });
      S.currentId = data.conversation.id;
      S.current = data.conversation;
      $("#conv-title").textContent = S.current.title || "对话";
      $("#messages").innerHTML = "";
      await refreshState();
      renderConversations();
    }
    const model = currentModel();
    if (!model) { toast("先选一个模型"); return; }

    const target = $("#target-select").value || "local";
    input.value = "";
    input.style.height = "auto";
    S.sending = true;
    toggleSending(true);

    // 先本地渲染，别等服务器回包
    const now = Date.now();
    const userNode = renderMessage({ id: "tmp_u_" + now, role: "user", text: text, at: now, model: model });
    $("#messages").appendChild(userNode);
    const aNode = renderMessage({ id: "tmp_a_" + now, role: "assistant", text: "", pending: true, at: now, model: model });
    $("#messages").appendChild(aNode);
    scrollBottom();

    try {
      const res = await api("/api/chat", {
        method: "POST",
        body: JSON.stringify({
          conversationId: S.currentId,
          text: text,
          model: model,
          target: target,
        }),
      });
      S.activeMsg = res.assistantMessage.id;
      aNode.dataset.id = res.assistantMessage.id;
      userNode.dataset.id = res.userMessage.id;
      if (S.current) {
        S.current.messages = S.current.messages || [];
        S.current.messages.push(res.userMessage, res.assistantMessage);
        if (!S.current.title || S.current.title === "新对话") {
          S.current.title = text.slice(0, 24);
          $("#conv-title").textContent = S.current.title;
        }
      }
    } catch (e) {
      S.sending = false;
      toggleSending(false);
      aNode.querySelector(".text").classList.remove("cursor");
      const b = aNode.querySelector(".bubble");
      b.appendChild(el("div", "err", e.message));
    }
  }

  async function stop() {
    if (!S.activeMsg) return;
    try {
      await api("/api/stop", { method: "POST", body: JSON.stringify({ messageId: S.activeMsg }) });
    } catch (e) { /* 忽略：可能刚好结束 */ }
  }

  function currentModel() {
    const val = $("#model-select").value;
    if (!val) return S.models[0] || null;
    return S.models.find((m) => keyOf(m) === val) || null;
  }

  function keyOf(m) {
    return (m.providerId || "") + "::" + (m.id || "");
  }

  function renderModels() {
    const sel = $("#model-select");
    const keep = sel.value || (S.settings.lastModel || "");
    sel.innerHTML = "";
    if (!S.models.length) {
      sel.appendChild(new Option("没有可用模型（检查 OpenCode）", ""));
      return;
    }
    const free = S.models.filter((m) => m.free);
    const other = S.models.filter((m) => !m.free);
    if (free.length) {
      const g = document.createElement("optgroup");
      g.label = "免费通道";
      free.forEach((m) => g.appendChild(new Option(m.name + (m.id !== m.name ? " · " + m.id : ""), keyOf(m))));
      sel.appendChild(g);
    }
    if (other.length) {
      const g = document.createElement("optgroup");
      g.label = "自定义供应商";
      other.forEach((m) => g.appendChild(new Option(m.name, keyOf(m))));
      sel.appendChild(g);
    }
    if (keep && Array.from(sel.options).some((o) => o.value === keep)) sel.value = keep;
    sel.onchange = () => {
      const m = currentModel();
      if (m) api("/api/settings", { method: "PUT", body: JSON.stringify({ lastModel: m.id }) }).catch(() => {});
    };
  }

  function renderTargets() {
    const sel = $("#target-select");
    const keep = sel.value;
    sel.innerHTML = "";
    sel.appendChild(new Option("本机", "local"));
    S.hosts.forEach((h) => {
      const online = h.status && h.status.online;
      sel.appendChild(new Option((h.name || h.address) + (online ? "" : "（离线）"), "host:" + h.id));
    });
    if (keep) sel.value = keep;
  }

  // ------------------------------------------------------------ 设置

  function renderSettings() {
    const s = S.settings;
    $("#set-name").value = s.deviceName || "";
    $("#set-pair").textContent = s.pairCode || "—";
    $("#set-version").textContent = s.version || "";
    const lan = s.lan || [];
    const box = $("#lan-list");
    box.innerHTML = "";
    if (!lan.length) box.appendChild(el("div", "lan-item", "没检测到局域网地址，检查网卡"));
    lan.forEach((ip) => {
      const url = "http://" + ip + ":" + s.port + "/?k=" + encodeURIComponent(S.token);
      const row = el("div", "lan-item", url);
      row.style.cursor = "pointer";
      row.title = "点击复制";
      row.onclick = () => { navigator.clipboard.writeText(url).then(() => toast("已复制")); };
      box.appendChild(row);
    });
    document.querySelectorAll(".seg-btn").forEach((b) => {
      b.classList.toggle("on", b.dataset.mode === (s.workMode || "host"));
    });
    const oc = s.opencode || {};
    $("#oc-state").textContent = oc.ready ? "运行中" : (oc.error || "未启动");
    $("#oc-path").textContent = oc.binary || "未找到";
    refreshWechat();
  }

  function renderProviders() {
    const box = $("#providers");
    box.innerHTML = "";
    if (!S.providers.length) {
      box.appendChild(el("div", "lan-item", "还没有自定义供应商"));
      return;
    }
    S.providers.forEach((p) => {
      const d = el("div", "p");
      const h = el("div", "h");
      h.appendChild(el("b", null, p.name || p.id));
      const x = el("button", "x", "删除");
      x.onclick = async () => {
        const data = await api("/api/providers?id=" + encodeURIComponent(p.id), { method: "DELETE" });
        S.providers = data.providers || [];
        renderProviders();
      };
      h.appendChild(x);
      d.appendChild(h);
      d.appendChild(el("div", "u", p.baseUrl || "（未填地址）"));
      const models = (p.models || []).join(", ");
      if (models) d.appendChild(el("div", "u", models));
      if (p.hostHeader) d.appendChild(el("div", "u", "Host: " + p.hostHeader));
      box.appendChild(d);
    });
  }

  async function saveSettings(patch) {
    try {
      await api("/api/settings", { method: "PUT", body: JSON.stringify(patch) });
      toast("已保存");
    } catch (e) { toast(e.message); }
  }

  // ------------------------------------------------------------ 远程主机

  function renderHosts() {
    const box = $("#host-list");
    box.innerHTML = "";
    if (!S.hosts.length) {
      box.appendChild(el("div", "lan-item", "还没有远程主机"));
      return;
    }
    S.hosts.forEach((h) => {
      const st = h.status || {};
      const d = el("div", "h");
      const top = el("div", "top");
      top.appendChild(el("div", "name", h.name || h.address));
      const pill = el("span", "pill " + (st.online ? "on" : "off"), st.online ? "在线" : "离线");
      top.appendChild(pill);
      if (st.installed) top.appendChild(el("span", "pill", "已装"));
      d.appendChild(top);

      const info = [];
      if (h.address) info.push(h.user ? h.user + "@" + h.address : h.address);
      if (st.distroName) info.push(st.distroName);
      if (st.arch) info.push(st.arch);
      if (st.error) info.push(st.error);
      d.appendChild(el("div", "info", info.join(" · ")));

      const prog = el("div", "progress");
      const bar = el("i");
      prog.appendChild(bar);
      prog.classList.add("hidden");
      d.appendChild(prog);

      const acts = el("div", "acts");
      const probeBtn = el("button", "ghost", "探测");
      probeBtn.onclick = async () => {
        probeBtn.disabled = true;
        probeBtn.textContent = "探测中…";
        try {
          const data = await api("/api/hosts/" + h.id + "/probe", { method: "POST" });
          h.status = data.info;
          renderHosts();
          renderTargets();
          if (!data.info.online) toast(data.info.error || "离线");
        } catch (e) { toast(e.message); }
        probeBtn.disabled = false;
      };
      acts.appendChild(probeBtn);

      const installBtn = el("button", "ghost", st.installed ? "重装" : "安装 Minis Pro");
      installBtn.onclick = async () => {
        const ok = confirm(
          "将在这台主机上安装 Minis Pro：\n" +
            (st.distroName || "未知系统") + " · " + (st.arch || "未知架构") +
            "\n\n安装需要该用户有免密 sudo。继续？"
        );
        if (!ok) {
          toast("已取消，将按 SSH 模式使用（对话存本地，只调用远程工具）");
          return;
        }
        prog.classList.remove("hidden");
        bar.style.width = "2%";
        try {
          await api("/api/hosts/" + h.id + "/install", { method: "POST" });
        } catch (e) { toast(e.message); }
      };
      acts.appendChild(installBtn);

      if (st.installed) {
        const startBtn = el("button", "ghost", "启动服务");
        startBtn.onclick = async () => {
          try {
            const r = await api("/api/hosts/" + h.id + "/start", { method: "POST" });
            toast(r.ok ? "已启动" : "启动失败，看远程 /tmp/minispro.log");
          } catch (e) { toast(e.message); }
        };
        acts.appendChild(startBtn);
      }

      const delBtn = el("button", "ghost", "移除");
      delBtn.onclick = async () => {
        if (!confirm("移除这台主机？")) return;
        const data = await api("/api/hosts/" + h.id, { method: "DELETE" });
        S.hosts = data.hosts || [];
        renderHosts();
        renderTargets();
      };
      acts.appendChild(delBtn);
      d.appendChild(acts);
      d.dataset.host = h.id;
      box.appendChild(d);
    });
  }

  function onInstall(d) {
    const row = document.querySelector('.host-list .h[data-host="' + d.hostId + '"]');
    if (!row) return;
    const prog = row.querySelector(".progress");
    const bar = prog.querySelector("i");
    prog.classList.remove("hidden");
    bar.style.width = Math.max(2, d.percent || 0) + "%";
    if (d.text) {
      let info = row.querySelector(".info");
      info.textContent = d.text;
    }
    if (d.percent >= 100) {
      toast(d.ok === false ? d.text : "安装完成");
      setTimeout(async () => {
        await refreshState();
        renderHosts();
        renderTargets();
      }, 800);
    }
  }

  function onHostEvent(d) {
    const h = S.hosts.find((x) => x.id === d.id);
    if (!h) return;
    h.status = Object.assign({}, h.status, {
      online: d.online,
      installed: d.installed,
      distroName: d.distroName,
      arch: d.arch,
      error: d.error,
    });
    renderHosts();
    renderTargets();
  }

  // ------------------------------------------------------------ 交互

  function closeNav() {
    $("#app").classList.remove("nav-open");
    $("#scrim").classList.add("hidden");
  }

  function openSheet(id) {
    document.querySelectorAll(".sheet").forEach((s) => s.classList.add("hidden"));
    $(id).classList.remove("hidden");
    $("#scrim").classList.remove("hidden");
  }


  // ------------------------------------------------------------ 微信 ClawBot

  const WX = { status: null, qrcode: "", url: "", verify: "", looping: false, gen: 0 };

  async function refreshWechat() {
    try {
      WX.status = await api("/api/wechat/status");
      renderWechat();
    } catch (e) { /* 未登录时静默 */ }
  }

  function renderWechat() {
    const st = WX.status;
    if (!st) return;
    $("#wx-state").textContent = st.connected ? "已连接微信" :
      (st.loggedIn ? (st.enabled ? "已登录，等待连接" : "已登录（未启用）") : "未登录");
    const botRow = $("#wx-bot-row");
    if (st.botId || st.userId) {
      botRow.style.display = "";
      $("#wx-bot").textContent = (st.botId || "") + (st.userId ? " · " + st.userId : "");
    } else {
      botRow.style.display = "none";
    }
    $("#btn-wx-toggle").textContent = st.enabled ? "关闭通道" : "开启通道";
    $("#btn-wx-login").textContent = st.loggedIn ? "重新扫码登录" : "扫码登录微信";
  }

  function closeWxSheet() {
    WX.gen++;
    WX.looping = false;
    closeSheets();
  }

  async function wxStartLogin() {
    openSheet("#sheet-wxqr");
    $("#wx-qr-box").innerHTML = "";
    $("#wx-qr-status").textContent = "正在获取二维码…";
    $("#wx-verify-row").style.display = "none";
    WX.verify = "";
    WX.gen++;
    const gen = WX.gen;
    try {
      const r = await api("/api/wechat/login/start", { method: "POST", body: "{}" });
      if (gen !== WX.gen) return;
      WX.qrcode = r.qrcode;
      WX.url = r.url;
      $("#wx-qr-link").textContent = r.url || "";
      const qr = qrcode(0, "M");
      qr.addData(r.url);
      qr.make();
      $("#wx-qr-box").innerHTML = qr.createSvgTag({ cellSize: 5, margin: 2 });
      $("#wx-qr-status").textContent = "请用微信扫码";
      WX.looping = true;
      wxPoll(gen);
    } catch (e) {
      $("#wx-qr-status").textContent = "获取二维码失败：" + e.message;
    }
  }

  async function wxPoll(gen) {
    while (WX.looping && gen === WX.gen) {
      let r;
      try {
        r = await api("/api/wechat/login/poll", {
          method: "POST",
          body: JSON.stringify({ qrcode: WX.qrcode, verifyCode: WX.verify }),
        });
      } catch (e) {
        $("#wx-qr-status").textContent = "轮询出错：" + e.message + "（重试中）";
        await new Promise((res) => setTimeout(res, 2000));
        continue;
      }
      if (gen !== WX.gen) return;
      const st = r.status;
      if (st === "confirmed") {
        WX.looping = false;
        $("#wx-qr-status").textContent = r.message || "已连接";
        toast("微信 ClawBot 已连接");
        setTimeout(() => { closeWxSheet(); refreshWechat(); }, 600);
        return;
      }
      if (st === "scaned") {
        $("#wx-qr-status").textContent = "已扫码，请在手机微信里确认授权…";
        $("#wx-verify-row").style.display = "none";
      } else if (st === "need_verifycode") {
        $("#wx-qr-status").textContent = "需要输入手机微信上显示的数字";
        $("#wx-verify-row").style.display = "";
      } else if (st === "expired") {
        $("#wx-qr-status").textContent = "二维码已过期，正在刷新…";
        wxStartLogin();
        return;
      } else if (st === "verify_code_blocked") {
        $("#wx-qr-status").textContent = "多次输错，请稍后重新扫码";
        WX.looping = false;
        return;
      } else if (!r.ok) {
        $("#wx-qr-status").textContent = r.message || "登录失败";
        WX.looping = false;
        return;
      } else {
        if ($("#wx-qr-status").textContent === "请用微信扫码") { /* 保持 */ }
      }
    }
  }

  function bindWechat() {
    $("#btn-wx-login").onclick = wxStartLogin;
    $("#btn-wx-toggle").onclick = async () => {
      const st = WX.status || {};
      const data = await api("/api/wechat/enable", {
        method: "POST", body: JSON.stringify({ enabled: !st.enabled }),
      });
      WX.status = data;
      renderWechat();
      toast(data.enabled ? "微信通道已开启" : "微信通道已关闭");
    };
    $("#btn-wx-verify").onclick = () => {
      const v = $("#wx-verify").value.trim();
      if (!v) { toast("请输入数字"); return; }
      WX.verify = v;
      $("#wx-verify-row").style.display = "none";
      $("#wx-qr-status").textContent = "验证中…";
    };
  }

  function closeSheets() {
    document.querySelectorAll(".sheet").forEach((s) => s.classList.add("hidden"));
    $("#scrim").classList.add("hidden");
  }

  function bindUI() {
    $("#btn-new").onclick = newConversation;
    $("#btn-empty-new").onclick = newConversation;
    $("#btn-send").onclick = send;
    $("#btn-stop").onclick = stop;

    const input = $("#input");
    input.addEventListener("keydown", (e) => {
      if (e.key === "Enter" && !e.shiftKey) {
        e.preventDefault();
        send();
      }
    });
    input.addEventListener("input", () => {
      input.style.height = "auto";
      input.style.height = Math.min(180, input.scrollHeight) + "px";
    });

    $("#btn-menu").onclick = () => {
      $("#app").classList.toggle("nav-open");
      $("#scrim").classList.toggle("hidden", !$("#app").classList.contains("nav-open"));
    };
    $("#scrim").onclick = closeNav;
    $("#btn-settings").onclick = () => openSheet("#sheet-settings");
    $("#btn-hosts").onclick = () => openSheet("#sheet-hosts");
    document.querySelectorAll("[data-close]").forEach((b) => (b.onclick = closeSheets));

    $("#set-name").addEventListener("change", () => saveSettings({ deviceName: $("#set-name").value }));
    document.querySelectorAll(".seg-btn").forEach((b) => {
      b.onclick = () => {
        document.querySelectorAll(".seg-btn").forEach((x) => x.classList.remove("on"));
        b.classList.add("on");
        saveSettings({ workMode: b.dataset.mode });
      };
    });

    bindWechat();
    refreshWechat();
    $("#btn-provider-add").onclick = async () => {
      const name = prompt("供应商名称（例如 中转站 A）");
      if (!name) return;
      const baseUrl = prompt("接口地址（到 /v1 为止）");
      if (!baseUrl) return;
      const apiKey = prompt("API Key") || "";
      const modelsRaw = prompt("模型名，逗号分隔（可留空）") || "";
      const hostHeader = prompt("自定义 Host 头（可留空）") || "";
      const models = modelsRaw.split(",").map((s) => s.trim()).filter(Boolean);
      const data = await api("/api/providers", {
        method: "POST",
        body: JSON.stringify({
          name: name, baseUrl: baseUrl, apiKey: apiKey, models: models, hostHeader: hostHeader,
        }),
      });
      S.providers = data.providers || [];
      renderProviders();
      await refreshState();
      renderModels();
    };

    $("#btn-host-add").onclick = async () => {
      const address = $("#host-addr").value.trim();
      if (!address) { toast("填地址"); return; }
      await api("/api/hosts", {
        method: "POST",
        body: JSON.stringify({
          name: $("#host-name").value.trim() || address,
          address: address,
          user: $("#host-user").value.trim(),
          port: parseInt($("#host-port").value || "22", 10),
          keyPath: $("#host-key").value.trim(),
        }),
      });
      $("#host-name").value = "";
      $("#host-addr").value = "";
      await refreshState();
      renderHosts();
      renderTargets();
    };
  }

  boot();
})();
