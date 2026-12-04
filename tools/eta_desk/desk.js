"use strict";

const STRINGS = {
  title: ["Eta · 任务桌面", "Eta · Task desk"],
  heading: ["任务桌面", "Task desk"],
  displayLanguage: ["界面语言", "Language"],
  browserLanguage: ["跟随浏览器", "Browser default"],
  desktopAlerts: ["电脑提醒", "Desktop notifications"],
  alertScope: [
    "任务需手机接管、完成或停止时提醒。后台标签页也有效。",
    "Get alerts when a task needs takeover, finishes, or stops, even in a background tab."
  ],
  alertBlocked: [
    "通知已被阻止。请在浏览器的网站设置中允许通知，再开启提醒。",
    "Notifications are blocked. Allow them in your browser's site settings, then turn alerts on."
  ],
  alertUnavailable: [
    "当前浏览器环境不支持桌面通知。",
    "Desktop notifications are unavailable in this browser context."
  ],
  alertOpen: ["点击查看对应任务。", "Click to open this task."],
  refreshTasks: ["同步任务", "Sync tasks"],
  recentChats: ["活跃与近期任务", "Active & recent tasks"],
  conversations: ["任务列表", "Tasks"],
  currentChat: ["当前任务", "Current task"],
  openNav: ["打开任务导航", "Open tasks"],
  closeNav: ["关闭任务导航", "Close navigation"],
  myPhone: ["我的手机", "My phone"],
  networkPhone: ["局域网手机", "LAN phone"],
  localPhone: ["本机 / USB 手机", "Local / USB phone"],
  connectionDetails: ["连接配置与设备", "Connection & device"],
  connectedPhone: ["手机地址", "Phone URL"],
  taskService: ["任务服务", "Task service"],
  phoneState: ["连接模式", "Mode"],
  baseUrlLabel: ["服务地址 (Base URL)", "Base URL"],
  tokenLabel: ["访问令牌 (Bearer Token)", "Bearer Token"],
  connectSave: ["连接并保存", "Connect & save"],
  wakeScreen: ["唤醒屏幕", "Wake screen"],
  unlockLabel: ["远程解锁 PIN", "Remote unlock PIN"],
  unlockAction: ["解锁", "Unlock"],
  refreshNow: ["立即更新", "Update now"],
  updated: ["更新于 {time}", "Updated {time}"],
  connecting: ["连接中", "Connecting"],
  connected: ["已连接", "Connected"],
  online: ["在线", "Online"],
  offline: ["未连接", "Offline"],
  authNeeded: ["需令牌", "Auth needed"],
  lanMode: ["局域网可见", "LAN enabled"],
  usbMode: ["仅本机 / ADB 转发", "Localhost / ADB"],
  unknown: ["未知", "Unknown"],
  recentHint: ["展示本页会话期间观测到的活跃与已结束任务", "Active tasks and tasks observed in this session"],
  noChats: ["当前没有活跃任务", "No active tasks"],
  loading: ["正在连接手机…", "Connecting to phone…"],
  emptyTitle: ["已连接，当前没有运行中的任务", "Connected, no active tasks"],
  emptyHint: [
    "在手机上启动 Eta 任务后，这里会自动同步进展；你也可以在这里随时补充纠偏指令、取消任务或唤醒屏幕。",
    "Start a task on your phone with Eta and progress will appear here automatically. You can steer, cancel, or wake the device from this desk."
  ],
  connectTitle: ["连接到手机上的 Eta", "Connect to Eta on your phone"],
  connectHint: [
    "点击左下角「我的手机」填写手机端地址（默认 http://127.0.0.1:18765）与 Bearer Token 即可实时同步任务。",
    "Open My phone at the bottom-left to set the phone Base URL (default http://127.0.0.1:18765) and Bearer Token."
  ],
  openSettings: ["打开连接配置", "Open connection settings"],
  remoteTask: ["远程任务", "Remote task"],
  activeCount: ["{n} 个活跃", "{n} active"],
  totalCount: ["共 {n} 个任务", "{n} tasks"],
  turnHeader: ["任务 #{n}", "Task #{n}"],
  starting: ["准备中", "Preparing"],
  running: ["进行中", "Running"],
  committing: ["提交中", "Committing"],
  paused: ["已暂停", "Paused"],
  waiting_on_phone: ["需手机接管", "Needs phone"],
  done: ["已结束", "Finished"],
  cancelled: ["已取消", "Cancelled"],
  failed: ["未能完成", "Failed"],
  handoff: ["接管", "On phone"],
  msgStarting: ["Eta 正在准备执行环境。", "Eta is preparing the execution environment."],
  msgRunning: ["Eta 正在执行任务。", "Eta is working on this task."],
  msgCommitting: ["Eta 正在整理并提交结果。", "Eta is committing the result."],
  msgPaused: ["任务已暂停，等待继续。", "Task is paused."],
  msgHandoff: ["当前步骤需要你在手机界面上确认或接管。", "This step requires your action on the phone."],
  msgDone: ["任务已从活跃列表结束。", "This task is no longer in the active list."],
  msgCancelled: ["已向手机发送取消指令，任务已停止。", "Cancellation requested; task stopped."],
  handoffGuide: ["可在手机上处理当前界面，或点击下方快捷按钮唤醒屏幕。", "Handle the current screen on your phone, or wake the screen below."],
  expandGoal: ["展开详情", "Show full text"],
  collapseGoal: ["收起详情", "Collapse"],
  viewProcess: ["查看过程", "View process"],
  closeProcess: ["收起过程", "Hide process"],
  process: ["执行过程", "Execution timeline"],
  copyResult: ["复制状态", "Copy status"],
  copied: ["已复制当前状态文本。", "Status text copied."],
  copyFailed: ["未能复制，可直接选中文本复制。", "Could not copy. Select the text manually."],
  cancelTask: ["取消任务", "Cancel task"],
  confirmCancel: ["确认向手机发送取消此任务的请求？", "Send a cancel request to the phone for this task?"],
  message: ["给 Eta 的补充指令", "Instructions to Eta"],
  steerPlaceholder: ["输入纠偏或补充指令（Enter 发送，Shift+Enter 换行）…", "Add steer instructions (Enter to send, Shift+Enter for newline)…"],
  inactivePlaceholder: ["当前任务已结束，无法继续纠偏。", "This task has ended and cannot be steered."],
  emptyPlaceholder: ["选中一个活跃任务后，可在此发送补充指令…", "Select an active task to send steer instructions…"],
  offlinePlaceholder: ["请先在左下角连接手机并配置 Bearer Token…", "Connect your phone and set the Bearer Token first…"],
  steerMode: ["纠偏指令 (Steer)", "Steer active task"],
  idleMode: ["等待活跃任务", "Waiting for active task"],
  endedMode: ["任务已结束", "Task ended"],
  offlineMode: ["未连接手机", "Phone offline"],
  sendSteer: ["发送纠偏指令", "Send steer"],
  observed: ["本页观测到的时间线", "Observed timeline in this tab"],
  observationText: ["选中时刻详情", "Selected snapshot"],
  observingNow: ["后续收到的阶段与状态变化会实时记录在这里。", "Phase and status changes will appear here as they arrive."],
  noSteps: ["本页尚未记录到更多步骤变化。", "No additional transitions were observed in this tab."],
  recentChanges: ["保留最近 {n} 次状态变化。", "Showing the last {n} transitions."],
  steerRecords: ["已发送的纠偏记录", "Sent steer instructions"],
  yourSteer: ["你的纠偏指令", "Your steer instruction"],
  original: ["任务元信息", "Task details"],
  startAt: ["首次观测", "First seen"],
  lastSeenAt: ["最近更新", "Last seen"],
  targetPkg: ["目标应用", "Target app"],
  taskPhase: ["运行阶段", "Phase"],
  taskId: ["任务编号", "Task ID"],
  steerSent: ["纠偏指令已送达手机。", "Steer instruction accepted by phone."],
  steerRejected: ["手机未接受该纠偏指令（任务可能已结束）。", "Phone rejected steer (task may have ended)."],
  cancelSent: ["已送出取消请求，正在同步最新状态。", "Cancel request sent. Syncing latest status."],
  cancelRejected: ["手机未找到该活跃任务，可能已结束。", "Active task not found on phone."],
  wakeOk: ["已发送唤醒屏幕指令：{detail}", "Wake screen sent: {detail}"],
  wakeFail: ["唤醒屏幕失败：{detail}", "Failed to wake screen: {detail}"],
  unlockOk: ["远程解锁成功：{detail}", "Unlock succeeded: {detail}"],
  unlockFail: ["远程解锁失败：{detail}", "Unlock failed: {detail}"],
  pinRequired: ["请先输入解锁 PIN。", "Enter a PIN to unlock."],
  configSaved: ["连接配置已保存，正在刷新…", "Connection settings saved. Refreshing…"],
  errUrl: ["请输入合法的 HTTP/HTTPS 服务地址。", "Enter a valid HTTP/HTTPS Base URL."],
  errAuth: ["令牌校验失败 (HTTP 401)。请在左下角「我的手机」中核对 Bearer Token。", "Unauthorized (HTTP 401). Check your Bearer Token under My phone."],
  errTokenMissing: ["服务在线，但尚未填写 Bearer Token。请在左下角填入手机端令牌。", "Service is reachable, but Bearer Token is empty. Enter it under My phone."],
  errOffline: ["无法连接到 {url}，请确认手机端远程服务已开启且网络/ADB 端口转发正常。", "Cannot reach {url}. Check that Eta remote server is running and reachable."],
  errHttp: ["请求失败 (HTTP {status})。", "Request failed (HTTP {status})."],
  keptList: ["已保留上次读取的任务列表。", "Showing the last successful read."]
};

const STORAGE = {
  baseUrl: "etaDeskBaseUrl",
  token: "etaDeskBearerToken",
  lang: "etaDeskLanguage",
  alerts: "etaDeskNotifications",
  selected: "etaDeskSelectedTask"
};

const DEFAULT_BASE_URL = "http://127.0.0.1:18765";
const $ = id => document.getElementById(id);
const processContent = $("process-content");
const processSlotId = id => "turn-process-" + id;

// Allow ?url=...&token=... or #token=... bootstrap, then strip credentials from address bar.
(function bootstrapFromUrl() {
  try {
    const params = new URLSearchParams(location.search);
    const hashParams = new URLSearchParams(location.hash.replace(/^#/, ""));
    const urlParam = params.get("url") || hashParams.get("url");
    const tokenParam = params.get("token") || hashParams.get("token");
    if (urlParam) localStorage.setItem(STORAGE.baseUrl, normalizeBaseUrl(urlParam));
    if (tokenParam) localStorage.setItem(STORAGE.token, tokenParam.trim());
    if (urlParam || tokenParam) history.replaceState(null, "", location.pathname);
  } catch {
    // Ignore storage or history errors in restricted origins.
  }
})();

function normalizeBaseUrl(raw) {
  return (raw || "").trim().replace(/\/+$/, "");
}

const browserLanguage = navigator.languages?.[0] || navigator.language || "zh-CN";
let lang = 0;
const t = (key, vars = {}) => {
  const entry = STRINGS[key];
  if (!entry) return key;
  return entry[lang].replace(/\{(\w+)\}/g, (_, name) => (vars[name] != null ? vars[name] : ""));
};

function applyLanguage() {
  const pref = localStorage.getItem(STORAGE.lang);
  $("language").value = pref === "zh" || pref === "en" ? pref : "auto";
  lang = (pref === "zh" || pref === "en" ? pref : browserLanguage).toLowerCase().startsWith("zh") ? 0 : 1;
  document.documentElement.lang = lang ? "en" : "zh-CN";
  document.title = t("title");
  for (const node of document.querySelectorAll("[data-i18n]")) {
    node.textContent = t(node.dataset.i18n);
  }
  for (const node of document.querySelectorAll("[data-i18n-label]")) {
    node.setAttribute("aria-label", t(node.dataset.i18nLabel));
  }
}

// Config state
let baseUrl = normalizeBaseUrl(localStorage.getItem(STORAGE.baseUrl)) || DEFAULT_BASE_URL;
let bearerToken = (localStorage.getItem(STORAGE.token) || "").trim();
$("base-url").value = baseUrl;
$("bearer-token").value = bearerToken;

// Runtime state
const terminal = new Set(["done", "failed", "cancelled"]);
const tones = {
  starting: "active",
  running: "active",
  committing: "active",
  paused: "warn",
  waiting_on_phone: "attention",
  done: "good",
  failed: "bad",
  cancelled: "muted"
};

let healthInfo = null;
let tasksById = new Map(); // id -> normalized task (retains ended tasks observed in session)
let taskOrder = []; // ordered list of task IDs
let selectedId = sessionStorage.getItem(STORAGE.selected) || null;
let inspectId = null;
let selectedObservation = null;
let online = false;
let busy = false;
let observing = false;
let revision = 0;
let updateTimer = null;
let retryDelay = 0;
let autoDisclosure = false;
let hasLoadedOnce = false;

const drafts = new Map();
const observed = new Map(); // id -> { rows: [{ status, phase, statusText, pkg, at }], trimmed: boolean }
const exchanges = new Map(); // id -> [{ text, at, accepted }]
const expandedGoals = new Set();
const previousAlertState = new Map();

let navSignature = "";
let transcriptSignature = "";
let processSignature = "";
let optionsSignature = "";
let transcriptKey = "";
let composerKey = "";

const isActive = task => !!task && !terminal.has(task.status);
const urgency = task => (tones[task.status] === "attention" ? 0 : isActive(task) ? 1 : 2);
const dateFmt = ms =>
  new Date(ms).toLocaleString(undefined, { month: "short", day: "numeric", hour: "2-digit", minute: "2-digit" });
const clockFmt = ms =>
  new Date(ms).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit", second: "2-digit" });

function mapPhaseToStatus(phase) {
  const p = String(phase || "").toLowerCase();
  if (p === "preparing" || p === "starting") return "starting";
  if (p === "waitingforgui" || p === "waiting_for_gui" || p === "waiting_on_phone") return "waiting_on_phone";
  if (p === "paused") return "paused";
  if (p === "committing") return "committing";
  if (p === "done" || p === "completed") return "done";
  if (p === "cancelled" || p === "canceled") return "cancelled";
  if (p === "failed" || p === "error") return "failed";
  return "running";
}

function taskLabel(task) {
  if (!task) return t("remoteTask");
  const candidate = (task.goal || task.statusText || task.pkg || task.id || "").trim();
  const firstLine = candidate.split(/[\r\n。！？!?；;]/, 1)[0].trim();
  return firstLine || task.id || t("remoteTask");
}

function taskMessage(task) {
  if (!task) return "";
  if (task.statusText && task.status !== "cancelled") return task.statusText;
  switch (task.status) {
    case "starting":
      return t("msgStarting");
    case "running":
      return t("msgRunning");
    case "committing":
      return t("msgCommitting");
    case "paused":
      return t("msgPaused");
    case "waiting_on_phone":
      return t("msgHandoff");
    case "cancelled":
      return t("msgCancelled");
    case "done":
      return task.statusText || t("msgDone");
    default:
      return task.statusText || t("msgRunning");
  }
}

function el(tag, cls, text) {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  if (text != null) n.textContent = text;
  return n;
}

function icon(name, cls = "ico") {
  const ns = "http://www.w3.org/2000/svg";
  const n = document.createElementNS(ns, "svg");
  const use = document.createElementNS(ns, "use");
  n.setAttribute("class", cls);
  n.setAttribute("aria-hidden", "true");
  use.setAttribute("href", "#i-" + name);
  n.append(use);
  return n;
}

function commandButton(action, name, glyph, id) {
  const b = el("button");
  b.type = "button";
  b.dataset.action = action;
  if (id) b.dataset.task = id;
  if (glyph) b.append(icon(glyph));
  b.append(el("span", "", name));
  return b;
}

function message(id, text) {
  const node = $(id);
  if (!node) return;
  if (node.textContent !== text) node.textContent = text;
  node.hidden = !text;
}

// Desktop notifications (lightweight browser Notification API)
const alertsSupported = "Notification" in window;
function alertsEnabled() {
  return alertsSupported && Notification.permission === "granted" && localStorage.getItem(STORAGE.alerts) === "1";
}
function syncAlertsUi() {
  const toggle = $("notifications");
  const blocked = alertsSupported && Notification.permission === "denied";
  const on = alertsEnabled();
  toggle.checked = on;
  toggle.disabled = !alertsSupported || blocked;
  const hintKey = !alertsSupported ? "alertUnavailable" : blocked ? "alertBlocked" : "alertScope";
  message("notification-hint", t(hintKey));
}
$("notifications").addEventListener("change", async () => {
  const toggle = $("notifications");
  if (!toggle.checked) {
    localStorage.removeItem(STORAGE.alerts);
  } else if (alertsSupported) {
    try {
      const perm = Notification.permission === "granted" ? "granted" : await Notification.requestPermission();
      if (perm === "granted") localStorage.setItem(STORAGE.alerts, "1");
    } catch {
      localStorage.removeItem(STORAGE.alerts);
    }
  }
  syncAlertsUi();
  schedule();
});

function checkAlerts(tasks) {
  if (!alertsEnabled()) return;
  const notifyStatuses = new Set(["waiting_on_phone", "done", "failed"]);
  for (const task of tasks) {
    const prev = previousAlertState.get(task.id);
    if (prev && prev !== task.status && notifyStatuses.has(task.status)) {
      try {
        const note = new Notification("Eta · " + t(task.status), {
          body: taskLabel(task) + " — " + t("alertOpen")
        });
        note.onclick = () => {
          window.focus();
          selectTask(task.id);
          note.close();
        };
      } catch {
        // Ignore notification delivery errors.
      }
    }
    previousAlertState.set(task.id, task.status);
  }
}

// HTTP API v1 client
async function apiFetch(method, path, body, { requireAuth = true } = {}) {
  const url = normalizeBaseUrl(baseUrl) + path;
  const headers = { "Content-Type": "application/json" };
  if (requireAuth && bearerToken) headers.Authorization = "Bearer " + bearerToken;
  let response;
  try {
    response = await fetch(url, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined
    });
  } catch {
    throw { code: "offline", url: baseUrl };
  }
  const data = await response.json().catch(() => ({}));
  if (response.status === 401) throw { code: "unauthorized", status: 401, data };
  return { ok: response.ok, status: response.status, data };
}

function noteProgress(task) {
  let history = observed.get(task.id);
  if (!history) {
    history = { rows: [], trimmed: false };
    observed.set(task.id, history);
  }
  const item = {
    status: task.status,
    phase: task.phase,
    statusText: task.statusText,
    pkg: task.pkg
  };
  const prev = history.rows.at(-1);
  if (
    prev &&
    prev.status === item.status &&
    prev.phase === item.phase &&
    prev.statusText === item.statusText &&
    prev.pkg === item.pkg
  ) {
    return;
  }
  history.rows.push({ ...item, at: Date.now() });
  if (history.rows.length > 60) {
    history.rows.shift();
    history.trimmed = true;
  }
}

function mergeTasks(rawList) {
  const now = Date.now();
  const seenIds = new Set();

  for (const raw of rawList) {
    const id = String(raw.id || raw.task_id || "");
    if (!id) continue;
    seenIds.add(id);
    const prev = tasksById.get(id);
    const phase = raw.phase || prev?.phase || "Running";
    const status = mapPhaseToStatus(phase);
    const next = {
      id,
      phase,
      status,
      statusText: raw.status || raw.progress || prev?.statusText || "",
      pkg: raw.package || raw.target_app_package || prev?.pkg || "",
      goal: raw.goal || raw.request_text || prev?.goal || "",
      startedAt: raw.started_at_ms || prev?.startedAt || now,
      lastSeenAt: now
    };
    tasksById.set(id, next);
    noteProgress(next);
  }

  // Keep tasks that finished during this session visible as ended history
  for (const [id, existing] of tasksById.entries()) {
    if (!seenIds.has(id) && isActive(existing)) {
      const nextStatus = existing.cancelRequested ? "cancelled" : "done";
      const ended = {
        ...existing,
        status: nextStatus,
        lastSeenAt: now
      };
      tasksById.set(id, ended);
      noteProgress(ended);
    }
  }

  const all = [...tasksById.values()].sort(
    (a, b) => urgency(a) - urgency(b) || b.lastSeenAt - a.lastSeenAt
  );
  taskOrder = all.map(item => item.id);

  if (!selectedId || !tasksById.has(selectedId)) {
    selectedId = taskOrder[0] || null;
    if (selectedId) sessionStorage.setItem(STORAGE.selected, selectedId);
    else sessionStorage.removeItem(STORAGE.selected);
  }

  checkAlerts(all);
}

function selectedTask() {
  return selectedId ? tasksById.get(selectedId) || null : null;
}

function selectTask(id) {
  selectedId = id;
  inspectId = null;
  selectedObservation = null;
  if (id) sessionStorage.setItem(STORAGE.selected, id);
  else sessionStorage.removeItem(STORAGE.selected);
  setNav(false);
  render();
}

function setNav(open) {
  const closing = !open && $("workspace").classList.contains("nav-open");
  $("workspace").classList.toggle("nav-open", open);
  $("open-nav").setAttribute("aria-expanded", String(open));
  if (open) ($("threads").querySelector('[aria-current="true"]') || $("overview-btn")).focus();
  if (closing) $("open-nav").focus();
}

function connectionState(phase, labelKey) {
  const d = $("connection-details");
  if (d.dataset.phase !== phase) {
    if (phase !== "connected" && !d.open) {
      d.open = true;
      autoDisclosure = true;
    } else if (phase === "connected" && autoDisclosure) {
      d.open = false;
      autoDisclosure = false;
    }
    d.dataset.phase = phase;
  }
  $("connection-line").textContent = t(labelKey);
}

function updateDevicePanel(health) {
  const isLan = Boolean(health?.lan);
  $("device-label").textContent = t(isLan ? "networkPhone" : "localPhone");
  $("target").textContent = baseUrl || "—";
  $("connection").textContent = t("connected") + (health?.service ? " · " + health.service : "");
  $("device").textContent = t(isLan ? "lanMode" : "usbMode");
  connectionState("connected", "online");
  $("updated").textContent = t("updated", { time: clockFmt(Date.now()) });
}

function showConnectionError(err) {
  online = false;
  if (err.code === "unauthorized" || err.code === "token_missing") {
    retryDelay = 30000;
    $("target").textContent = baseUrl || "—";
    $("connection").textContent = t("authNeeded");
    $("device").textContent = healthInfo ? t(healthInfo.lan ? "lanMode" : "usbMode") : "—";
    connectionState("auth", "authNeeded");
    message(
      "error",
      [t(err.code === "token_missing" ? "errTokenMissing" : "errAuth"), hasLoadedOnce && t("keptList")]
        .filter(Boolean)
        .join(" ")
    );
    return;
  }
  retryDelay = Math.min(30000, retryDelay ? retryDelay * 2 : 2500);
  $("target").textContent = baseUrl || "—";
  $("connection").textContent = t("offline");
  $("device").textContent = "—";
  connectionState("retry", "offline");
  const detail =
    err.code === "offline"
      ? t("errOffline", { url: baseUrl })
      : t("errHttp", { status: err.status || "?" });
  message("error", [detail, hasLoadedOnce && t("keptList")].filter(Boolean).join(" "));
}

// Rendering
function renderNav() {
  const all = taskOrder.map(id => tasksById.get(id)).filter(Boolean);
  const activeCount = all.filter(isActive).length;
  $("count").textContent = all.length ? String(all.length) : "";
  $("count").title = t("recentHint");

  const rows = all.map(task => ({
    id: task.id,
    name: taskLabel(task),
    marker: task.status === "waiting_on_phone" ? t("handoff") : t(task.status),
    tone: tones[task.status] || ""
  }));

  const signature = JSON.stringify([rows, selectedId, busy, online, hasLoadedOnce, lang]);
  if (signature === navSignature) return;
  navSignature = signature;

  const list = $("threads");
  const focusedId = document.activeElement?.dataset.taskId;
  list.replaceChildren();

  if (!rows.length) {
    list.append(el("p", "nav-empty", t(hasLoadedOnce || !online ? "noChats" : "loading")));
    return;
  }

  for (const row of rows) {
    const b = el("button", "conversation");
    b.type = "button";
    b.dataset.taskId = row.id;
    b.disabled = busy;
    b.setAttribute("aria-current", String(row.id === selectedId));
    b.title = row.name + " · " + row.marker;
    const badge = el("small", "", row.marker);
    if (row.tone) badge.dataset.tone = row.tone;
    b.append(icon("chat"), el("span", "name", row.name), badge);
    list.append(b);
    if (focusedId === row.id && !busy) b.focus({ preventScroll: true });
  }
}

function buildTaskTurn(task, index) {
  const node = el("article", "turn");
  node.dataset.id = task.id;
  const headerText =
    t("turnHeader", { n: index + 1 }) + (task.startedAt ? " · " + dateFmt(task.startedAt) : "");
  node.setAttribute("aria-label", headerText);
  node.append(el("div", "turn-label", headerText));

  // Request / task summary bubble
  const request = el("div", "request");
  const goalText = task.goal || (task.pkg ? task.pkg + " · " + task.id : task.id);
  const chars = Array.from(goalText);
  const isLong = chars.length > 160;
  request.append(
    el("p", "", isLong && !expandedGoals.has(task.id) ? chars.slice(0, 150).join("") + "…" : goalText)
  );
  if (isLong) {
    const toggleBtn = commandButton("goal", t(expandedGoals.has(task.id) ? "collapseGoal" : "expandGoal"), "", task.id);
    toggleBtn.className = "expand-text";
    toggleBtn.setAttribute("aria-expanded", String(expandedGoals.has(task.id)));
    request.append(toggleBtn);
  }
  node.append(request);

  // Sent steer messages
  for (const item of exchanges.get(task.id) || []) {
    const msg = el("div", "request extra-input");
    msg.append(el("small", "", t("yourSteer") + " · " + clockFmt(item.at)), el("p", "", item.text));
    node.append(msg);
  }

  // Author row
  const author = el("div", "author");
  const logo = icon("eta", "author-logo");
  logo.setAttribute("width", "18");
  logo.setAttribute("height", "18");
  const state = el("span", "state", t(task.status));
  state.dataset.tone = tones[task.status] || "";
  author.append(logo, el("span", "", "Eta"), state);
  if (task.pkg) author.append(el("span", "pkg-badge", task.pkg));

  // Inline process toggle & slot
  const procBtn = commandButton("process", t("viewProcess"), "chevron", task.id);
  procBtn.className = "turn-process";
  const slot = el("div");
  slot.id = processSlotId(task.id);
  slot.hidden = true;
  procBtn.setAttribute("aria-controls", slot.id);
  procBtn.setAttribute("aria-expanded", "false");

  node.append(author, procBtn, slot, el("p", "answer", taskMessage(task)));

  if (task.status === "waiting_on_phone") {
    node.append(el("p", "guidance", t("handoffGuide")));
  }

  // Turn tools
  const tools = el("div", "turn-tools");
  tools.append(commandButton("copy", t("copyResult"), "copy", task.id));
  if (isActive(task)) {
    const stopBtn = commandButton("cancel", t("cancelTask"), "", task.id);
    stopBtn.disabled = busy || !online;
    tools.append(stopBtn);
  }
  node.append(tools);

  return node;
}

function renderTurns() {
  const task = selectedTask();
  const container = $("transcript");
  const historyRows = task ? observed.get(task.id)?.rows || [] : [];
  const sig = JSON.stringify([
    selectedId,
    task,
    online,
    busy,
    hasLoadedOnce,
    lang,
    [...expandedGoals],
    exchanges.get(selectedId)?.length || 0,
    historyRows.length
  ]);
  if (sig === transcriptSignature) {
    renderProcess();
    return;
  }
  transcriptSignature = sig;

  const sc = $("scroll-thread");
  const reset = transcriptKey !== selectedId;
  transcriptKey = selectedId;
  const nearBottom = sc.scrollHeight - sc.clientHeight - sc.scrollTop < 28;

  container.replaceChildren();
  if (task) {
    const index = Math.max(0, taskOrder.indexOf(task.id));
    container.append(buildTaskTurn(task, index));
  } else {
    const empty = el("div", "empty");
    if (!online && !hasLoadedOnce) {
      empty.append(el("h2", "", t("connectTitle")), el("p", "", t("connectHint")));
      const actions = el("div", "empty-actions");
      const openBtn = el("button", "btn-subtle", t("openSettings"));
      openBtn.type = "button";
      openBtn.addEventListener("click", () => {
        $("connection-details").open = true;
        $("base-url").focus();
      });
      actions.append(openBtn);
      empty.append(actions);
    } else {
      empty.append(el("h2", "", t("emptyTitle")), el("p", "", t("emptyHint")));
      const actions = el("div", "empty-actions");
      const syncBtn = el("button", "btn-subtle", t("refreshNow"));
      syncBtn.type = "button";
      syncBtn.disabled = busy;
      syncBtn.addEventListener("click", () => work(() => refresh()));
      const wakeBtn = el("button", "btn-subtle", t("wakeScreen"));
      wakeBtn.type = "button";
      wakeBtn.disabled = busy || !online;
      wakeBtn.addEventListener("click", () => triggerWake());
      actions.append(syncBtn, wakeBtn);
      empty.append(actions);
    }
    container.append(empty);
  }

  renderProcess();
  if (reset || nearBottom) sc.scrollTop = sc.scrollHeight;
}

function processSection(name, child) {
  const sec = el("section", "process-section");
  sec.append(el("h3", "", name), child);
  return sec;
}

function renderProcess() {
  const task = selectedTask();
  if (inspectId && (!task || task.id !== inspectId)) inspectId = null;
  const open = !!inspectId && !!task;

  const toggle = $("toggle-process");
  toggle.hidden = !task;
  if (task) toggle.setAttribute("aria-controls", processSlotId(task.id));
  else toggle.removeAttribute("aria-controls");
  toggle.setAttribute("aria-expanded", String(open));
  toggle.querySelector("span").textContent = t(open ? "closeProcess" : "viewProcess");

  for (const button of $("transcript").querySelectorAll('[data-action="process"]')) {
    const expanded = open && button.dataset.task === inspectId;
    const slot = $(button.getAttribute("aria-controls"));
    button.setAttribute("aria-expanded", String(expanded));
    button.querySelector("span").textContent = t(expanded ? "closeProcess" : "viewProcess");
    if (slot) {
      slot.hidden = !expanded;
      if (expanded && processContent.parentElement !== slot) slot.append(processContent);
    }
  }

  processContent.hidden = !open;
  if (!open) {
    processSignature = "";
    return;
  }

  const hist = observed.get(task.id);
  const rows = hist?.rows || [];
  const focusedRow = rows.includes(selectedObservation) ? selectedObservation : rows.at(-1);
  const steers = exchanges.get(task.id) || [];
  const sig = JSON.stringify([task, rows.length, rows.at(-1)?.at, rows.indexOf(focusedRow), steers.length, lang]);
  if (sig === processSignature) return;
  processSignature = sig;

  const keepDetails = processContent.dataset.id === task.id && processContent.querySelector(".process-facts")?.open;
  processContent.dataset.id = task.id;
  processContent.replaceChildren();

  // Timeline list
  const timeline = el("div");
  if (rows.length) {
    const list = el("ol", "events");
    for (const [i, row] of rows.entries()) {
      const li = el("li");
      const btn = el("button", "event-choice");
      btn.type = "button";
      btn.dataset.observation = String(i);
      btn.setAttribute("aria-pressed", String(row === focusedRow));
      const desc = row.statusText || t(row.status);
      btn.append(el("span", "event-step", clockFmt(row.at)), el("span", "event-title", desc));
      btn.title = desc;
      li.append(btn);
      list.append(li);
    }
    timeline.append(list);
    if (hist.trimmed) timeline.append(el("p", "process-note", t("recentChanges", { n: rows.length })));
  } else {
    timeline.append(el("p", "process-note", t(isActive(task) ? "observingNow" : "noSteps")));
  }
  processContent.append(processSection(t("observed"), timeline));

  // Selected snapshot details
  if (focusedRow) {
    const reading = el("div", "event-reading");
    reading.append(
      el("div", "observed-at", clockFmt(focusedRow.at) + " · " + t(focusedRow.status) + " (" + focusedRow.phase + ")"),
      el("p", "event-body", focusedRow.statusText || t(focusedRow.status))
    );
    processContent.append(processSection(t("observationText"), reading));
  }

  // Sent steers
  if (steers.length) {
    processContent.append(
      processSection(
        t("steerRecords"),
        el(
          "p",
          "process-value",
          steers.map((s, i) => `${i + 1}. [${clockFmt(s.at)}] ${s.text}`).join("\n")
        )
      )
    );
  }

  // Facts disclosure
  const details = el("details", "process-facts");
  details.open = !!keepDetails;
  details.append(el("summary", "", t("original")));
  const dl = el("dl");
  dl.append(
    el("dt", "", t("taskId")),
    el("dd", "", task.id),
    el("dt", "", t("taskPhase")),
    el("dd", "", task.phase || "—"),
    el("dt", "", t("targetPkg")),
    el("dd", "", task.pkg || "—"),
    el("dt", "", t("startAt")),
    el("dd", "", task.startedAt ? dateFmt(task.startedAt) : "—"),
    el("dt", "", t("lastSeenAt")),
    el("dd", "", task.lastSeenAt ? clockFmt(task.lastSeenAt) : "—")
  );
  details.append(dl);
  processContent.append(details);
}

function toggleProcess(id) {
  const slot = $(processSlotId(id));
  if (!slot) return;
  inspectId = inspectId === id ? null : id;
  selectedObservation = null;
  setNav(false);
  renderProcess();
}

function syncComposer() {
  const task = selectedTask();
  const canSteer = online && isActive(task);
  const goal = $("goal");
  const key = task ? "steer:" + task.id : "idle";

  if (key !== composerKey) {
    goal.value = drafts.get(key) || "";
    composerKey = key;
  }

  if (!online) {
    goal.placeholder = t("offlinePlaceholder");
    $("compose-mode").textContent = t("offlineMode");
  } else if (!task) {
    goal.placeholder = t("emptyPlaceholder");
    $("compose-mode").textContent = t("idleMode");
  } else if (!isActive(task)) {
    goal.placeholder = t("inactivePlaceholder");
    $("compose-mode").textContent = t("endedMode");
  } else {
    goal.placeholder = t("steerPlaceholder");
    $("compose-mode").textContent = t("steerMode") + " · " + taskLabel(task);
  }

  goal.readOnly = busy;
  goal.disabled = !canSteer;
  $("submit-goal").setAttribute("aria-label", t("sendSteer"));
  $("submit-goal").title = t("sendSteer");
  $("submit-goal").disabled = !canSteer || busy || !goal.value.trim();

  const cancelBtn = $("cancel-current");
  cancelBtn.hidden = !canSteer;
  cancelBtn.disabled = busy || !canSteer;

  // Quick option chips when waiting on phone
  const quickOpts = canSteer && task.status === "waiting_on_phone" ? ["wake"] : [];
  const optSig = JSON.stringify([quickOpts, busy, online, lang]);
  if (optSig !== optionsSignature) {
    optionsSignature = optSig;
    const box = $("options");
    box.replaceChildren();
    if (quickOpts.includes("wake")) {
      const b = el("button", "", t("wakeScreen"));
      b.type = "button";
      b.disabled = busy || !online;
      b.addEventListener("click", () => triggerWake());
      box.append(b);
    }
  }
}

function render() {
  const task = selectedTask();
  const title = task ? taskLabel(task) : t("heading");
  $("thread-title").textContent = title;
  $("thread-title").title = title;

  const all = [...tasksById.values()];
  const activeCount = all.filter(isActive).length;
  $("thread-meta").textContent = activeCount
    ? t("activeCount", { n: activeCount })
    : all.length
      ? t("totalCount", { n: all.length })
      : "";

  $("overview-btn").disabled = busy;
  $("refresh").disabled = busy;
  $("save-connect").disabled = busy;
  $("wake-btn").disabled = busy || !online;
  $("unlock-btn").disabled = busy || !online;

  renderNav();
  renderTurns();
  syncComposer();
}

// Refresh & polling lifecycle
function invalidate() {
  revision++;
  clearTimeout(updateTimer);
}

function hasActiveTasks() {
  for (const task of tasksById.values()) {
    if (isActive(task)) return true;
  }
  return false;
}

function schedule(immediate = false) {
  clearTimeout(updateTimer);
  if (busy || observing || (document.hidden && !alertsEnabled())) return;
  const delay = immediate ? 0 : retryDelay || (hasActiveTasks() ? 1500 : 5000);
  updateTimer = setTimeout(() => observe(), delay);
}

async function refresh(at = revision) {
  const healthRes = await apiFetch("GET", "/v1/health", undefined, { requireAuth: false });
  if (at !== revision) return false;
  if (!healthRes.ok) throw { code: "http", status: healthRes.status };
  healthInfo = healthRes.data;

  if (!bearerToken) {
    throw { code: "token_missing" };
  }

  const tasksRes = await apiFetch("GET", "/v1/tasks", undefined, { requireAuth: true });
  if (at !== revision) return false;
  if (!tasksRes.ok) throw { code: "http", status: tasksRes.status };

  const list = Array.isArray(tasksRes.data?.tasks) ? tasksRes.data.tasks : [];
  hasLoadedOnce = true;
  online = true;
  retryDelay = 0;
  mergeTasks(list);
  updateDevicePanel(healthInfo);
  message("error", "");
  return true;
}

async function observe() {
  if (busy || observing || (document.hidden && !alertsEnabled())) return;
  observing = true;
  const at = revision;
  try {
    if (await refresh(at)) render();
  } catch (err) {
    if (at === revision) {
      showConnectionError(err);
      render();
    }
  } finally {
    observing = false;
    schedule(at !== revision);
  }
}

async function work(fn, clearMessages = false) {
  if (busy) return;
  busy = true;
  invalidate();
  if (clearMessages) {
    message("notice", "");
    message("error", "");
  }
  render();
  try {
    await fn();
  } catch (err) {
    showConnectionError(err);
  } finally {
    busy = false;
    render();
    schedule();
  }
}

// Actions
async function submitSteer() {
  const task = selectedTask();
  const goal = $("goal");
  const text = goal.value.trim();
  if (!online || busy || !isActive(task) || !text) return;

  await work(async () => {
    const res = await apiFetch("POST", "/v1/tasks/" + encodeURIComponent(task.id) + "/steer", {
      instruction: text
    });
    if (res.ok && res.data?.accepted) {
      drafts.delete("steer:" + task.id);
      goal.value = "";
      const list = exchanges.get(task.id) || [];
      list.push({ text, at: Date.now(), accepted: true });
      exchanges.set(task.id, list);
      message("notice", t("steerSent"));
    } else {
      message("notice", t("steerRejected"));
    }
    await refresh();
  }, true);
}

async function cancelTaskById(id) {
  const task = tasksById.get(id);
  if (!online || busy || !isActive(task)) return;
  if (!confirm(t("confirmCancel"))) return;

  await work(async () => {
    const res = await apiFetch("POST", "/v1/tasks/" + encodeURIComponent(id) + "/cancel", {});
    if (res.ok && res.data?.cancelled) {
      task.cancelRequested = true;
      message("notice", t("cancelSent"));
    } else {
      message("notice", t("cancelRejected"));
    }
    await refresh();
  }, true);
}

async function triggerWake() {
  if (!online || busy) return;
  await work(async () => {
    const res = await apiFetch("POST", "/v1/device/wake", {});
    if (res.ok) {
      message("notice", t("wakeOk", { detail: res.data?.detail || "OK" }));
    } else {
      message("notice", t("wakeFail", { detail: "HTTP " + res.status }));
    }
  }, true);
}

async function triggerUnlock() {
  const pinInput = $("unlock-pin");
  const pin = pinInput.value.trim();
  if (!pin) {
    message("notice", t("pinRequired"));
    pinInput.focus();
    return;
  }
  if (!online || busy) return;

  await work(async () => {
    const res = await apiFetch("POST", "/v1/device/unlock", { pin });
    pinInput.value = "";
    if (res.ok && res.data?.unlocked) {
      message("notice", t("unlockOk", { detail: res.data?.message || "OK" }));
    } else {
      message("notice", t("unlockFail", { detail: res.data?.message || "HTTP " + res.status }));
    }
  }, true);
}

// Event bindings
$("overview-btn").addEventListener("click", () => {
  if (!busy) work(() => refresh());
});

$("threads").addEventListener("click", ev => {
  const b = ev.target.closest("button[data-task-id]");
  if (b && !busy) selectTask(b.dataset.taskId);
});

$("open-nav").addEventListener("click", () => setNav(true));
$("close-nav").addEventListener("click", () => {
  setNav(false);
  $("open-nav").focus();
});

$("connection-details")
  .querySelector("summary")
  .addEventListener("click", () => {
    autoDisclosure = false;
  });

$("config-form").addEventListener("submit", ev => {
  ev.preventDefault();
  const nextUrl = normalizeBaseUrl($("base-url").value);
  if (!/^https?:\/\/.+/.test(nextUrl)) {
    message("error", t("errUrl"));
    $("base-url").focus();
    return;
  }
  baseUrl = nextUrl;
  bearerToken = $("bearer-token").value.trim();
  localStorage.setItem(STORAGE.baseUrl, baseUrl);
  if (bearerToken) localStorage.setItem(STORAGE.token, bearerToken);
  else localStorage.removeItem(STORAGE.token);

  message("notice", t("configSaved"));
  work(() => refresh(), false);
});

$("wake-btn").addEventListener("click", () => triggerWake());

$("unlock-form").addEventListener("submit", ev => {
  ev.preventDefault();
  triggerUnlock();
});

$("language").addEventListener("change", () => {
  const value = $("language").value;
  if (value === "auto") localStorage.removeItem(STORAGE.lang);
  else localStorage.setItem(STORAGE.lang, value);
  applyLanguage();
  syncAlertsUi();
  navSignature = transcriptSignature = processSignature = optionsSignature = "";
  if (online && healthInfo) updateDevicePanel(healthInfo);
  render();
});

$("refresh").addEventListener("click", () => work(() => refresh()));

$("toggle-process").addEventListener("click", () => {
  const task = selectedTask();
  if (task) toggleProcess(task.id);
});

$("cancel-current").addEventListener("click", () => {
  const task = selectedTask();
  if (task) cancelTaskById(task.id);
});

processContent.addEventListener("click", ev => {
  const b = ev.target.closest("button[data-observation]");
  if (!b || !inspectId) return;
  selectedObservation = observed.get(inspectId)?.rows[Number(b.dataset.observation)] || null;
  renderProcess();
});

$("transcript").addEventListener("click", async ev => {
  const b = ev.target.closest("button[data-action]");
  if (!b) return;
  const id = b.dataset.task;
  const task = tasksById.get(id);
  if (!task) return;

  switch (b.dataset.action) {
    case "process":
      toggleProcess(id);
      break;
    case "goal":
      if (expandedGoals.has(id)) expandedGoals.delete(id);
      else expandedGoals.add(id);
      renderTurns();
      break;
    case "copy":
      try {
        await navigator.clipboard.writeText(taskMessage(task));
        message("notice", t("copied"));
      } catch {
        message("notice", t("copyFailed"));
      }
      break;
    case "cancel":
      await cancelTaskById(id);
      break;
  }
});

$("goal").addEventListener("input", () => {
  if (composerKey) drafts.set(composerKey, $("goal").value);
  syncComposer();
});

$("goal").addEventListener("keydown", ev => {
  if (
    ev.key !== "Enter" ||
    ev.shiftKey ||
    ev.altKey ||
    ev.ctrlKey ||
    ev.metaKey ||
    ev.isComposing ||
    ev.keyCode === 229
  ) {
    return;
  }
  ev.preventDefault();
  if (!ev.repeat && !$("submit-goal").disabled) {
    $("compose").requestSubmit($("submit-goal"));
  }
});

$("compose").addEventListener("submit", ev => {
  ev.preventDefault();
  submitSteer();
});

// Keyboard shortcuts: Escape closes nav drawer, connection popover, or process timeline; Cmd/Ctrl+K focuses steer composer
document.addEventListener("keydown", ev => {
  if ((ev.metaKey || ev.ctrlKey) && ev.key.toLowerCase() === "k") {
    const goal = $("goal");
    if (!goal.disabled) {
      ev.preventDefault();
      goal.focus();
    }
    return;
  }
  if (ev.key !== "Escape") return;
  if ($("workspace").classList.contains("nav-open")) {
    setNav(false);
    $("open-nav").focus();
  } else if ($("connection-details").open && $("connection-details").contains(document.activeElement)) {
    $("connection-details").open = false;
    $("connection-details").querySelector("summary").focus();
  } else if (inspectId) {
    toggleProcess(inspectId);
  }
});

document.addEventListener("visibilitychange", () => {
  syncAlertsUi();
  invalidate();
  schedule(true);
});

// Boot
applyLanguage();
syncAlertsUi();
render();
schedule(true);
