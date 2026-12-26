#!/usr/bin/env node
var __create = Object.create;
var __defProp = Object.defineProperty;
var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __getProtoOf = Object.getPrototypeOf;
var __hasOwnProp = Object.prototype.hasOwnProperty;
var __copyProps = (to, from, except, desc) => {
  if (from && typeof from === "object" || typeof from === "function") {
    for (let key of __getOwnPropNames(from))
      if (!__hasOwnProp.call(to, key) && key !== except)
        __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
  }
  return to;
};
var __toESM = (mod, isNodeMode, target) => (target = mod != null ? __create(__getProtoOf(mod)) : {}, __copyProps(
  // If the importer is in node compatibility mode or this is not an ESM
  // file that has been converted to a CommonJS file using a Babel-
  // compatible transform (i.e. "__esModule" has not been set), then set
  // "default" to the CommonJS "module.exports" for node compatibility.
  isNodeMode || !mod || !mod.__esModule ? __defProp(target, "default", { value: mod, enumerable: true }) : target,
  mod
));

// src/cli.js
var import_node_readline = __toESM(require("node:readline"), 1);
var import_node_path4 = __toESM(require("node:path"), 1);
var import_node_fs4 = require("node:fs");

// src/comments.js
function commentRequestBody(cardCommonId, comment, threadId) {
  const body = { cardCommonId, comment };
  if (threadId) body.threadId = threadId;
  return body;
}
function replyThreadId(comments, replyCommentId) {
  const parent = comments.find((c) => c.commentId === replyCommentId);
  if (!parent) return { error: "not-found" };
  if (!parent.threadId) return { error: "no-thread" };
  return { threadId: parent.threadId, parentId: parent.commentId };
}
function threadRows(comments, nameById = /* @__PURE__ */ new Map()) {
  const byThread = /* @__PURE__ */ new Map();
  for (const c of comments) {
    const key = c.threadId || c.commentId;
    if (!byThread.has(key)) byThread.set(key, []);
    byThread.get(key).push(c);
  }
  for (const list of byThread.values()) {
    list.sort((a, b) => new Date(a.created || 0) - new Date(b.created || 0));
  }
  const threads = [...byThread.values()].sort(
    (a, b) => new Date(a[0].created || 0) - new Date(b[0].created || 0)
  );
  const rows = [];
  for (const list of threads) {
    const rootId = list[0].commentId;
    list.forEach((c, i) => {
      rows.push({
        commentId: c.commentId,
        threadId: c.threadId || null,
        replyTo: i === 0 ? null : rootId,
        author: nameById.get(c.userId) || c.userId,
        userId: c.userId,
        created: c.created || null,
        lastUpdated: c.lastUpdated || null,
        comment: c.comment || "",
        attachments: (c.attachments || []).length
      });
    });
  }
  return rows;
}
function countThreads(rows) {
  return new Set(rows.map((r) => r.threadId || r.commentId)).size;
}
function formatThreadRows(rows) {
  const out = [];
  for (const row of rows) {
    const edited = row.lastUpdated ? " (edited)" : "";
    const files = row.attachments ? ` [${row.attachments} attachment(s)]` : "";
    const indent = row.replyTo ? "    " : "";
    const reply = row.replyTo ? ` (reply to ${row.replyTo})` : "";
    out.push(
      `${indent}[${row.commentId}] ${row.author} - ${row.created || "?"}${edited}${files}${reply}`
    );
    const text = (String(row.comment).trim() || "(empty)").split(/\r?\n/).map((line) => indent + line).join("\n");
    out.push(text);
    out.push("");
  }
  return out;
}

// src/api.js
var DEFAULT_BASE_URL = "https://favro.com/api/v1";
var DEFAULT_WEB_URL = "https://favro.com";
var sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
var FavroError = class extends Error {
  constructor(message, { status, body, url } = {}) {
    super(message);
    this.name = "FavroError";
    this.status = status;
    this.body = body;
    this.url = url;
  }
};
var FavroApi = class {
  constructor({ email, token, organizationId, baseUrl, webUrl, verbose = false, maxRetries = 5 }) {
    this.email = email;
    this.token = token;
    this.organizationId = organizationId;
    this.baseUrl = (baseUrl || DEFAULT_BASE_URL).replace(/\/+$/, "");
    this.webUrl = (webUrl || DEFAULT_WEB_URL).replace(/\/+$/, "");
    this.verbose = verbose;
    this.maxRetries = maxRetries;
    this.backendIdentifier = null;
    this.lastRateLimit = null;
  }
  get authorizationHeader() {
    return "Basic " + Buffer.from(`${this.email}:${this.token}`, "utf8").toString("base64");
  }
  log(message) {
    if (this.verbose) process.stderr.write(`[favro] ${message}
`);
  }
  readRateLimit(headers) {
    const limit = headers.get("x-ratelimit-limt") ?? headers.get("x-ratelimit-limit");
    const remaining = headers.get("x-ratelimit-remaining");
    const reset = headers.get("x-ratelimit-reset");
    const delay = headers.get("x-ratelimit-delay");
    if (limit == null && remaining == null) return;
    this.lastRateLimit = { limit, remaining, reset, delay };
    this.log(`rate limit: ${remaining ?? "?"} of ${limit ?? "?"} left, resets ${reset ?? "?"}`);
    if (remaining != null && Number(remaining) <= 10) {
      process.stderr.write(
        `Warning: only ${remaining} Favro API calls left in this window. Reset: ${reset ?? "unknown"}.
`
      );
    }
  }
  retryDelayMs(response, attempt) {
    const fromApi = response.headers.get("x-ratelimit-delay");
    const retryAfter = response.headers.get("retry-after");
    const seconds = Number(fromApi ?? retryAfter);
    if (Number.isFinite(seconds) && seconds > 0) return Math.min(seconds * 1e3, 3e5);
    return Math.min(1e3 * 2 ** attempt, 6e4);
  }
  async request(pathname, { query = {}, method = "GET", headers = {}, body } = {}) {
    const url = new URL(this.baseUrl + pathname);
    for (const [key, value] of Object.entries(query)) {
      if (value !== void 0 && value !== null) url.searchParams.set(key, String(value));
    }
    const requestHeaders = {
      Authorization: this.authorizationHeader,
      Accept: "application/json",
      "User-Agent": "favroclient/1.0",
      ...headers
    };
    if (this.organizationId) requestHeaders.organizationId = this.organizationId;
    if (this.backendIdentifier) requestHeaders["X-Favro-Backend-Identifier"] = this.backendIdentifier;
    if (body !== void 0) requestHeaders["Content-Type"] = "application/json";
    for (let attempt = 0; ; attempt++) {
      this.log(`${method} ${url.pathname}${url.search}`);
      const response = await fetch(url, {
        method,
        headers: requestHeaders,
        body: body === void 0 ? void 0 : JSON.stringify(body)
      });
      this.readRateLimit(response.headers);
      const identifier = response.headers.get("x-favro-backend-identifier");
      if (identifier) this.backendIdentifier = identifier;
      if (response.status === 429 || response.status >= 500 && response.status < 600) {
        if (attempt >= this.maxRetries) {
          throw new FavroError(
            `Favro API gave HTTP ${response.status} after ${attempt + 1} attempts.`,
            { status: response.status, url: url.toString() }
          );
        }
        const waitMs = this.retryDelayMs(response, attempt);
        process.stderr.write(`HTTP ${response.status}. Waiting ${Math.round(waitMs / 1e3)} s, then retrying.
`);
        await sleep(waitMs);
        continue;
      }
      const text = await response.text();
      let payload = null;
      if (text) {
        try {
          payload = JSON.parse(text);
        } catch {
          payload = text;
        }
      }
      if (!response.ok) {
        const detail = typeof payload === "string" ? payload.slice(0, 200) : payload?.message;
        throw new FavroError(
          `Favro API gave HTTP ${response.status} for ${url.pathname}: ${detail ?? "no message"}`,
          { status: response.status, body: payload, url: url.toString() }
        );
      }
      return payload;
    }
  }
  /** Read every page of a paginated endpoint and return one flat array. */
  async listAll(pathname, query = {}) {
    const entities = [];
    let page = 0;
    let pages = 1;
    let requestId = null;
    do {
      const pageQuery = { ...query };
      if (requestId) {
        pageQuery.requestId = requestId;
        pageQuery.page = page;
      }
      const payload = await this.request(pathname, { query: pageQuery });
      if (Array.isArray(payload)) return payload;
      if (!payload || !Array.isArray(payload.entities)) {
        return payload ? [payload] : [];
      }
      entities.push(...payload.entities);
      pages = Number(payload.pages ?? 1);
      requestId = payload.requestId ?? null;
      page = Number(payload.page ?? page) + 1;
    } while (page < pages && requestId);
    return entities;
  }
  organizations() {
    const saved = this.organizationId;
    this.organizationId = null;
    return this.listAll("/organizations").finally(() => {
      this.organizationId = saved;
    });
  }
  users() {
    return this.listAll("/users");
  }
  customFields() {
    return this.listAll("/customfields");
  }
  tags() {
    return this.listAll("/tags");
  }
  comments(cardCommonId) {
    return this.listAll("/comments", { cardCommonId });
  }
  /** Create one comment on a card. Pass threadId to reply in an existing thread. */
  createComment(cardCommonId, comment, threadId) {
    return this.request("/comments", {
      method: "POST",
      body: commentRequestBody(cardCommonId, comment, threadId)
    });
  }
  /** Create a card. `body` must include name; widgetCommonId places it on a board. */
  createCard(body) {
    return this.request("/cards", { method: "POST", body });
  }
  /** Update a card by its cardId. */
  updateCard(cardId, body) {
    return this.request("/cards/" + encodeURIComponent(cardId), { method: "PUT", body });
  }
  /**
   * Delete a card by its cardId. With no query this removes the addressed
   * placement; a card that is on one board only is then gone entirely. The
   * deleted card goes to the Favro Recycle Bin (restorable for 60 days in the
   * web UI). The `everywhere=true` form is not used: it returns 403 for a
   * personal token here.
   */
  deleteCard(cardId) {
    return this.request("/cards/" + encodeURIComponent(cardId), { method: "DELETE" });
  }
  columns(widgetCommonId) {
    return this.listAll("/columns", { widgetCommonId });
  }
  /**
   * Find a card by its sequential id.
   * The API expects the number. The tool also accepts the "NAV-30603" form and
   * falls back to the raw text if the number returns nothing.
   */
  async cardsBySequentialId(sequentialId) {
    const candidates = [];
    const match = String(sequentialId).trim().match(/^([A-Za-z]+-)?(\d+)$/);
    if (match) candidates.push(match[2]);
    const raw = String(sequentialId).trim();
    if (!candidates.includes(raw)) candidates.push(raw);
    for (const candidate of candidates) {
      const cards = await this.listAll("/cards", {
        cardSequentialId: candidate,
        descriptionFormat: "markdown"
      });
      if (cards.length > 0) return cards;
      this.log(`no card found for cardSequentialId=${candidate}`);
    }
    return [];
  }
  async widget(widgetCommonId) {
    try {
      return await this.request(`/widgets/${encodeURIComponent(widgetCommonId)}`);
    } catch {
      return null;
    }
  }
  async column(columnId) {
    try {
      return await this.request(`/columns/${encodeURIComponent(columnId)}`);
    } catch {
      return null;
    }
  }
};

// src/config.js
var import_node_fs = require("node:fs");
var import_node_os = __toESM(require("node:os"), 1);
var import_node_path = __toESM(require("node:path"), 1);
var IS_WINDOWS = process.platform === "win32";
function configDir() {
  return process.env.FAVRO_CONFIG_DIR || import_node_path.default.join(import_node_os.default.homedir(), ".favrocli");
}
function credentialsPath() {
  return import_node_path.default.join(configDir(), "credentials.json");
}
async function saveCredentials({ email, token, organizationId, baseUrl, webUrl }) {
  const dir = configDir();
  await import_node_fs.promises.mkdir(dir, { recursive: true, mode: 448 });
  const record = {
    email,
    organizationId,
    enc: "base64",
    token: Buffer.from(token, "utf8").toString("base64")
  };
  if (baseUrl && baseUrl.replace(/\/+$/, "") !== DEFAULT_BASE_URL) record.baseUrl = baseUrl;
  if (webUrl && webUrl.replace(/\/+$/, "") !== DEFAULT_WEB_URL) record.webUrl = webUrl;
  const file = credentialsPath();
  await import_node_fs.promises.writeFile(file, JSON.stringify(record, null, 2) + "\n", { mode: 384 });
  if (!IS_WINDOWS) await import_node_fs.promises.chmod(file, 384);
  return file;
}
async function deleteCredentials() {
  try {
    await import_node_fs.promises.unlink(credentialsPath());
    return true;
  } catch (error) {
    if (error.code === "ENOENT") return false;
    throw error;
  }
}
async function readCredentialRecord() {
  try {
    return JSON.parse(await import_node_fs.promises.readFile(credentialsPath(), "utf8"));
  } catch (error) {
    if (error.code === "ENOENT") return null;
    throw error;
  }
}
function decodeRecord(record) {
  if (record.enc === "base64" || !record.enc) {
    return Buffer.from(record.token, "base64").toString("utf8");
  }
  throw new Error(
    'The stored token uses the old encrypted format. Run "favro login" again to store it in the new format.'
  );
}
async function updateConfig(fields) {
  const record = await readCredentialRecord();
  if (!record) throw new Error('No stored credentials. Run "favro login" first.');
  for (const [key, value] of Object.entries(fields)) {
    if (value === null) delete record[key];
    else if (value !== void 0) record[key] = value;
  }
  const file = credentialsPath();
  await import_node_fs.promises.writeFile(file, JSON.stringify(record, null, 2) + "\n", { mode: 384 });
  if (!IS_WINDOWS) await import_node_fs.promises.chmod(file, 384);
  return { file, record };
}
async function readPublicConfig() {
  const record = await readCredentialRecord();
  if (!record) return null;
  return {
    email: record.email || null,
    organizationId: record.organizationId || null,
    baseUrl: record.baseUrl || DEFAULT_BASE_URL,
    webUrl: record.webUrl || DEFAULT_WEB_URL,
    keyPrefix: record.keyPrefix || "",
    storage: record.enc === "base64" || !record.enc ? "file permissions (not encrypted)" : record.enc
  };
}
async function readSecretFile(file) {
  let raw;
  try {
    raw = await import_node_fs.promises.readFile(file, "utf8");
  } catch (error) {
    if (error.code === "ENOENT") throw new Error(`The secret file does not exist: ${file}`);
    throw new Error(`Could not read the secret file ${file}: ${error.message}`);
  }
  const value = raw.split(/\r?\n/).map((line) => line.trim()).find((line) => line && !line.startsWith("#"));
  if (!value) throw new Error(`The file holds no token or password: ${file}`);
  return value;
}
var warnedAboutCommandLine = false;
function warnCommandLine(optionName) {
  if (warnedAboutCommandLine) return;
  warnedAboutCommandLine = true;
  process.stderr.write(
    `Warning: ${optionName} puts the secret in the process list and in the shell history.
         Prefer ${optionName}-file, or run "favro login" once.
`
  );
}
async function resolveSecret(options = {}) {
  if (options.token) {
    warnCommandLine("--token");
    return { value: options.token, source: "--token" };
  }
  if (options.password) {
    warnCommandLine("--password");
    return { value: options.password, source: "--password" };
  }
  if (options.tokenFile) {
    return { value: await readSecretFile(options.tokenFile), source: `--token-file ${options.tokenFile}` };
  }
  if (options.passwordFile) {
    return { value: await readSecretFile(options.passwordFile), source: `--password-file ${options.passwordFile}` };
  }
  if (process.env.FAVRO_TOKEN) return { value: process.env.FAVRO_TOKEN, source: "FAVRO_TOKEN" };
  if (process.env.FAVRO_PASSWORD) return { value: process.env.FAVRO_PASSWORD, source: "FAVRO_PASSWORD" };
  if (process.env.FAVRO_TOKEN_FILE) {
    return { value: await readSecretFile(process.env.FAVRO_TOKEN_FILE), source: "FAVRO_TOKEN_FILE" };
  }
  if (process.env.FAVRO_PASSWORD_FILE) {
    return { value: await readSecretFile(process.env.FAVRO_PASSWORD_FILE), source: "FAVRO_PASSWORD_FILE" };
  }
  return null;
}
function resolveEmail(options = {}, record = null) {
  if (options.email) return { value: options.email, source: "--email" };
  if (process.env.FAVRO_EMAIL) return { value: process.env.FAVRO_EMAIL, source: "FAVRO_EMAIL" };
  if (record?.email) return { value: record.email, source: "credential file" };
  return null;
}
function resolveOrganizationId(options = {}, record = null) {
  return options.org || options.organizationId || process.env.FAVRO_ORGANIZATION_ID || process.env.FAVRO_ORG_ID || record?.organizationId || null;
}
function resolveBaseUrl(options = {}, record = null) {
  return options.baseUrl || process.env.FAVRO_API_BASE_URL || record?.baseUrl || DEFAULT_BASE_URL;
}
function resolveWebUrl(options = {}, record = null) {
  return options.webUrl || process.env.FAVRO_WEB_URL || record?.webUrl || DEFAULT_WEB_URL;
}
function resolveKeyPrefix(options = {}, record = null) {
  return options.keyPrefix ?? process.env.FAVRO_KEY_PREFIX ?? record?.keyPrefix ?? "";
}
async function loadCredentials(options = {}) {
  const record = await readCredentialRecord();
  const email = resolveEmail(options, record);
  const secret = await resolveSecret(options);
  const organizationId = resolveOrganizationId(options, record);
  const baseUrl = resolveBaseUrl(options, record);
  const webUrl = resolveWebUrl(options, record);
  const token = secret ? secret.value : record ? decodeRecord(record) : null;
  const tokenSource = secret ? secret.source : record ? "credential file" : null;
  if (!email || !token) {
    const missing = [!email && "the email", !token && "the token or password"].filter(Boolean).join(" and ");
    throw new Error(
      `No Favro credentials found: ${missing} is missing.
Run "favro login", or pass --email with --token-file, or set FAVRO_EMAIL and FAVRO_TOKEN.`
    );
  }
  return {
    email: email.value,
    token,
    organizationId,
    baseUrl,
    webUrl,
    keyPrefix: resolveKeyPrefix(options, record),
    emailSource: email.source,
    tokenSource,
    source: tokenSource
  };
}

// src/export.js
var import_node_fs3 = require("node:fs");
var import_node_path3 = __toESM(require("node:path"), 1);

// src/assets.js
var import_node_fs2 = require("node:fs");
var import_node_crypto = __toESM(require("node:crypto"), 1);
var import_node_path2 = __toESM(require("node:path"), 1);
var EXTENSION_BY_TYPE = {
  "image/png": ".png",
  "image/jpeg": ".jpg",
  "image/gif": ".gif",
  "image/webp": ".webp",
  "image/svg+xml": ".svg",
  "image/bmp": ".bmp",
  "image/tiff": ".tif",
  "application/pdf": ".pdf",
  "text/plain": ".txt",
  "application/zip": ".zip"
};
function safeFileName(name, fallback = "file") {
  const cleaned = String(name || "").replace(/[<>:"/\|?*\u0000-\u001f]/g, "-").replace(/\s+/g, "_").replace(/^[.\s]+|[.\s]+$/g, "").slice(0, 80);
  return cleaned || fallback;
}
function nameFromUrl(url) {
  try {
    const parsed = new URL(url);
    const base = decodeURIComponent(parsed.pathname.split("/").filter(Boolean).pop() || "");
    return safeFileName(base, "asset");
  } catch {
    return "asset";
  }
}
var EXTRA_HOSTS = (process.env.FAVRO_ASSET_HOSTS || "").split(",").map((host) => host.trim().toLowerCase()).filter(Boolean);
function isFavroUpload(url) {
  try {
    const host = new URL(url).hostname.toLowerCase();
    if (host.includes("favro") || host.includes("amazonaws") || host.includes("s3")) return true;
    return EXTRA_HOSTS.some((allowed) => host === allowed || host.endsWith("." + allowed));
  } catch {
    return false;
  }
}
function findAssetUrls(text) {
  if (!text) return [];
  const found = /* @__PURE__ */ new Set();
  const push = (url) => {
    if (!url) return;
    const trimmed = url.trim().replace(/^<|>$/g, "");
    if (/^https?:\/\//i.test(trimmed)) found.add(trimmed);
  };
  for (const match of text.matchAll(/!\[[^\]]*\]\(([^)\s]+)(?:\s+"[^"]*")?\)/g)) push(match[1]);
  for (const match of text.matchAll(/<img[^>]+src\s*=\s*["']([^"']+)["']/gi)) push(match[1]);
  for (const match of text.matchAll(/(?<!!)\[[^\]]*\]\(([^)\s]+)(?:\s+"[^"]*")?\)/g)) {
    if (isFavroUpload(match[1])) push(match[1]);
  }
  for (const match of text.matchAll(/<a[^>]+href\s*=\s*["']([^"']+)["']/gi)) {
    if (isFavroUpload(match[1])) push(match[1]);
  }
  return [...found];
}
var AssetStore = class {
  constructor({ directory, relativePrefix = "assets", api = null, verbose = false }) {
    this.directory = directory;
    this.relativePrefix = relativePrefix;
    this.api = api;
    this.verbose = verbose;
    this.byUrl = /* @__PURE__ */ new Map();
    this.usedNames = /* @__PURE__ */ new Set();
    this.failures = [];
  }
  log(message) {
    if (this.verbose) process.stderr.write(`[assets] ${message}
`);
  }
  reserveName(base, extension) {
    let candidate = base.toLowerCase().endsWith(extension.toLowerCase()) ? base : base + extension;
    let counter = 2;
    while (this.usedNames.has(candidate.toLowerCase())) {
      const stem = candidate.slice(0, candidate.length - extension.length);
      candidate = `${stem}-${counter}${extension}`;
      counter += 1;
    }
    this.usedNames.add(candidate.toLowerCase());
    return candidate;
  }
  async download(url, preferredName) {
    if (this.byUrl.has(url)) return this.byUrl.get(url);
    let response;
    try {
      response = await fetch(url, { redirect: "follow" });
      if ((response.status === 401 || response.status === 403) && this.api && /favro\.com/i.test(url)) {
        this.log(`retrying ${url} with authentication`);
        response = await fetch(url, {
          redirect: "follow",
          headers: { Authorization: this.api.authorizationHeader }
        });
      }
    } catch (error) {
      this.failures.push({ url, reason: error.message });
      return null;
    }
    if (!response.ok) {
      const reason = `HTTP ${response.status}`;
      this.failures.push({ url, reason });
      process.stderr.write(`Warning: could not download ${url} (${reason}).
`);
      return null;
    }
    const contentType = (response.headers.get("content-type") || "").split(";")[0].trim();
    const fromUrl = nameFromUrl(url);
    let base = safeFileName(preferredName || fromUrl, "asset");
    let extension = import_node_path2.default.extname(base);
    if (!extension) extension = EXTENSION_BY_TYPE[contentType] || import_node_path2.default.extname(fromUrl) || ".bin";
    const hash = import_node_crypto.default.createHash("sha1").update(url).digest("hex").slice(0, 8);
    const stem = base.slice(0, base.length - import_node_path2.default.extname(base).length) || "asset";
    const fileName = this.reserveName(`${stem}-${hash}`, extension);
    await import_node_fs2.promises.mkdir(this.directory, { recursive: true });
    const absolutePath = import_node_path2.default.join(this.directory, fileName);
    const buffer = Buffer.from(await response.arrayBuffer());
    await import_node_fs2.promises.writeFile(absolutePath, buffer);
    this.log(`saved ${fileName} (${buffer.length} bytes)`);
    const record = {
      url,
      fileName,
      absolutePath,
      relativePath: `${this.relativePrefix}/${fileName}`,
      bytes: buffer.length,
      contentType
    };
    this.byUrl.set(url, record);
    return record;
  }
  /** Download every asset in the text and point the links at the local copies. */
  async localiseText(text) {
    if (!text) return text;
    let result = text;
    for (const url of findAssetUrls(text)) {
      const record = await this.download(url);
      if (!record) continue;
      result = result.split(url).join(record.relativePath);
    }
    return result;
  }
};

// src/export.js
var yamlString = (value) => '"' + String(value ?? "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
function formatDate(value) {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toISOString();
}
function formatDuration(milliseconds) {
  const total = Number(milliseconds);
  if (!Number.isFinite(total) || total <= 0) return null;
  const days = Math.floor(total / 864e5);
  const hours = Math.floor(total % 864e5 / 36e5);
  const minutes = Math.floor(total % 36e5 / 6e4);
  const parts = [];
  if (days) parts.push(days + " d");
  if (hours) parts.push(hours + " h");
  if (minutes || parts.length === 0) parts.push(minutes + " min");
  return parts.join(" ");
}
function formatCustomField(entry, definition, lookup) {
  const type = definition?.type || entry.type || "Unknown";
  const items = definition?.customFieldItems || [];
  const itemName = (id) => items.find((item) => item.customFieldItemId === id)?.name || id;
  const asList2 = (value) => Array.isArray(value) ? value : value == null ? [] : [value];
  switch (type) {
    case "Rating": {
      const score = Number(entry.total ?? entry.value ?? 0);
      const stars = score > 0 ? " (" + "*".repeat(Math.min(5, Math.round(score))) + ")" : "";
      return score + " / 5" + stars;
    }
    case "Checkbox":
      return entry.value ? "yes" : "no";
    case "Members":
      return asList2(entry.value).map((id) => lookup.userName(id)).join(", ") || "-";
    case "Created by":
      return lookup.userName(entry.value) || "-";
    case "Voting":
    case "Vote": {
      const voters = asList2(entry.value).map((id) => lookup.userName(id));
      const count = entry.total ?? voters.length;
      return count + " vote(s)" + (voters.length ? ": " + voters.join(", ") : "");
    }
    case "Tags":
      return asList2(entry.value).map((id) => lookup.tagName(id)).join(", ") || "-";
    case "Single select":
    case "Multiple select":
    case "Status":
      return asList2(entry.value).map(itemName).join(", ") || "-";
    case "Relations":
      return asList2(entry.value).join(", ") || "-";
    case "Link":
      return entry.value?.url ? "[" + (entry.value.text || entry.value.url) + "](" + entry.value.url + ")" : "-";
    case "Date":
    case "Date created":
      return formatDate(entry.value) || "-";
    case "Timeline": {
      const start = formatDate(entry.value?.startDate);
      const end = formatDate(entry.value?.endDate);
      return start || end ? (start || "?") + " to " + (end || "?") : "-";
    }
    case "Time": {
      const reports = entry.reports ? Object.values(entry.reports) : [];
      const total = reports.reduce((sum, report) => sum + Number(report.value || 0), 0);
      return formatDuration(total) || "0 min";
    }
    case "Progress": {
      const current = entry.value?.current ?? entry.value;
      const total = entry.value?.total;
      if (current == null) return "-";
      return total != null ? current + " / " + total : String(current);
    }
    case "Number":
    case "Sequential ID":
      return entry.total ?? entry.value ?? "-";
    case "Color":
    case "Text":
      return entry.value || "-";
    default:
      if (entry.value === void 0 && entry.total === void 0) return "-";
      return typeof entry.value === "object" ? JSON.stringify(entry.value) : String(entry.value ?? entry.total);
  }
}
function attachmentUrl(attachment) {
  return attachment?.fileURL || attachment?.fileUrl || attachment?.url || attachment?.href || null;
}
function attachmentName(attachment) {
  return attachment?.name || attachment?.fileName || attachment?.filename || null;
}
async function buildLookup(api, { verbose = false } = {}) {
  const safely = async (label, promise) => {
    try {
      return await promise;
    } catch (error) {
      if (verbose) process.stderr.write("[lookup] could not read " + label + ": " + error.message + "\n");
      return [];
    }
  };
  const [users, customFields, tags] = await Promise.all([
    safely("users", api.users()),
    safely("custom fields", api.customFields()),
    safely("tags", api.tags())
  ]);
  const userById = new Map(users.map((user) => [user.userId, user]));
  const fieldById = new Map(customFields.map((field) => [field.customFieldId, field]));
  const tagById = new Map(tags.map((tag) => [tag.tagId, tag]));
  return {
    users,
    customFields,
    tags,
    userName: (id) => userById.get(id)?.name || id || "unknown user",
    userEmail: (id) => userById.get(id)?.email || null,
    fieldDefinition: (id) => fieldById.get(id) || null,
    tagName: (id) => tagById.get(id)?.name || id
  };
}
function renderTags(card, lookup) {
  const raw = card.tags || [];
  return raw.map((tag) => typeof tag === "string" ? lookup.tagName(tag) : tag?.name || String(tag));
}
async function exportCard({ api, lookup, cards, label, outputDir, verbose = false }) {
  const card = cards[0];
  const cardDir = import_node_path3.default.join(outputDir, safeFileName(label, "card"));
  const assets = new AssetStore({
    directory: import_node_path3.default.join(cardDir, "assets"),
    relativePrefix: "assets",
    api,
    verbose
  });
  await import_node_fs3.promises.mkdir(cardDir, { recursive: true });
  const comments = await api.comments(card.cardCommonId);
  comments.sort((a, b) => new Date(a.created || 0) - new Date(b.created || 0));
  const placements = [];
  let collectionId = null;
  for (const entity of cards) {
    if (!entity.widgetCommonId) continue;
    const widget = await api.widget(entity.widgetCommonId);
    const column = entity.columnId ? await api.column(entity.columnId) : null;
    if (!collectionId && widget?.collectionIds?.length) collectionId = widget.collectionIds[0];
    placements.push({
      widget: widget?.name || entity.widgetCommonId,
      column: column?.name || entity.columnId || "-",
      archived: Boolean(entity.archived)
    });
  }
  const webUrl = (api.webUrl || "https://favro.com").replace(/\/+$/, "");
  const cardUrl = collectionId ? `${webUrl}/organization/${card.organizationId}/${collectionId}?card=${encodeURIComponent(label)}` : null;
  const description = await assets.localiseText(card.detailedDescription || "");
  const localisedComments = [];
  for (const comment of comments) {
    const body = await assets.localiseText(comment.comment || "");
    const files = [];
    for (const attachment of comment.attachments || []) {
      const url = attachmentUrl(attachment);
      if (!url) continue;
      const record = await assets.download(url, attachmentName(attachment));
      files.push({ name: attachmentName(attachment) || url, record, url });
    }
    localisedComments.push({ comment, body, files });
  }
  const cardAttachments = [];
  for (const attachment of card.attachments || []) {
    const url = attachmentUrl(attachment);
    if (!url) continue;
    const record = await assets.download(url, attachmentName(attachment));
    cardAttachments.push({
      name: attachmentName(attachment) || record?.fileName || url,
      record,
      url
    });
  }
  const tagNames = renderTags(card, lookup);
  const assignees = (card.assignments || []).map((assignment) => ({
    name: lookup.userName(assignment.userId),
    completed: Boolean(assignment.completed)
  }));
  const customFieldRows = (card.customFields || []).map((entry) => {
    const definition = lookup.fieldDefinition(entry.customFieldId);
    return {
      name: definition?.name || entry.customFieldId,
      type: definition?.type || entry.type || "Unknown",
      value: formatCustomField(entry, definition, lookup)
    };
  });
  const ratingRows = customFieldRows.filter((row) => row.type === "Rating");
  const lines = [];
  lines.push("---");
  lines.push("title: " + yamlString(card.name));
  lines.push("sequentialId: " + yamlString(label));
  lines.push("cardId: " + yamlString(card.cardId));
  lines.push("cardCommonId: " + yamlString(card.cardCommonId));
  lines.push("organizationId: " + yamlString(card.organizationId));
  if (cardUrl) lines.push("url: " + yamlString(cardUrl));
  if (card.startDate) lines.push("startDate: " + yamlString(formatDate(card.startDate)));
  if (card.dueDate) lines.push("dueDate: " + yamlString(formatDate(card.dueDate)));
  lines.push("archived: " + Boolean(card.archived));
  if (tagNames.length) lines.push("tags: [" + tagNames.map(yamlString).join(", ") + "]");
  if (assignees.length) {
    lines.push("assignees: [" + assignees.map((person) => yamlString(person.name)).join(", ") + "]");
  }
  if (ratingRows.length) {
    lines.push("ratings: [" + ratingRows.map((row) => yamlString(row.name + ": " + row.value)).join(", ") + "]");
  }
  lines.push("commentCount: " + comments.length);
  lines.push("attachmentCount: " + cardAttachments.length);
  lines.push("exportedAt: " + yamlString((/* @__PURE__ */ new Date()).toISOString()));
  lines.push("---");
  lines.push("");
  lines.push("# " + label + " " + card.name);
  lines.push("");
  if (cardUrl) {
    lines.push("[Open in Favro](" + cardUrl + ")");
    lines.push("");
  }
  if (placements.length) {
    lines.push("## Board placement");
    lines.push("");
    lines.push("| Board | Column | Archived |");
    lines.push("| --- | --- | --- |");
    for (const placement of placements) {
      lines.push(
        "| " + placement.widget + " | " + placement.column + " | " + (placement.archived ? "yes" : "no") + " |"
      );
    }
    lines.push("");
  }
  const facts = [];
  if (tagNames.length) facts.push("| Tags | " + tagNames.join(", ") + " |");
  if (assignees.length) {
    const text = assignees.map((person) => person.name + (person.completed ? " (done)" : "")).join(", ");
    facts.push("| Assignees | " + text + " |");
  }
  if (card.startDate) facts.push("| Start date | " + formatDate(card.startDate) + " |");
  if (card.dueDate) facts.push("| Due date | " + formatDate(card.dueDate) + " |");
  const timeOnBoard = formatDuration(card.timeOnBoard?.time);
  if (timeOnBoard) {
    facts.push("| Time on board | " + timeOnBoard + (card.timeOnBoard?.isStopped ? " (stopped)" : "") + " |");
  }
  if (card.favroAttachments?.length) {
    facts.push("| Linked Favro items | " + card.favroAttachments.length + " |");
  }
  if (facts.length) {
    lines.push("## Card data");
    lines.push("");
    lines.push("| Field | Value |");
    lines.push("| --- | --- |");
    lines.push(...facts);
    lines.push("");
  }
  if (customFieldRows.length) {
    lines.push("## Custom fields");
    lines.push("");
    lines.push("| Field | Type | Value |");
    lines.push("| --- | --- | --- |");
    for (const row of customFieldRows) {
      lines.push("| " + row.name + " | " + row.type + " | " + String(row.value).replace(/\|/g, "\\|") + " |");
    }
    lines.push("");
  }
  lines.push("## Description");
  lines.push("");
  lines.push(description.trim() ? description.trim() : "_The card has no description._");
  lines.push("");
  const tasklists = card.tasklists || [];
  if (tasklists.length) {
    lines.push("## Tasks");
    lines.push("");
    for (const tasklist of tasklists) {
      if (tasklist.name) lines.push("### " + tasklist.name);
      for (const task of tasklist.tasks || []) {
        lines.push("- [" + (task.completed ? "x" : " ") + "] " + task.name);
      }
      lines.push("");
    }
  }
  if (cardAttachments.length) {
    lines.push("## Attachments");
    lines.push("");
    for (const file of cardAttachments) {
      if (file.record) {
        lines.push("- [" + file.name + "](" + file.record.relativePath + ") (" + file.record.bytes + " bytes)");
      } else {
        lines.push("- " + file.name + " (download failed, source: " + file.url + ")");
      }
    }
    lines.push("");
  }
  lines.push("## Comments");
  lines.push("");
  if (localisedComments.length === 0) {
    lines.push("_The card has no comments._");
    lines.push("");
  }
  for (const [index, item] of localisedComments.entries()) {
    const author = lookup.userName(item.comment.userId);
    const created = formatDate(item.comment.created) || "unknown date";
    const edited = item.comment.lastUpdated ? " (edited " + formatDate(item.comment.lastUpdated) + ")" : "";
    lines.push("### Comment " + (index + 1) + " - " + author + " - " + created + edited);
    lines.push("");
    lines.push(item.body.trim() || "_empty comment_");
    lines.push("");
    for (const file of item.files) {
      if (file.record) {
        lines.push("- Attachment: [" + file.name + "](" + file.record.relativePath + ")");
      } else {
        lines.push("- Attachment: " + file.name + " (download failed)");
      }
    }
    if (item.files.length) lines.push("");
  }
  if (assets.failures.length) {
    lines.push("## Download problems");
    lines.push("");
    lines.push("These files did not download. A Favro link expires after a short time. Export the card again.");
    lines.push("");
    for (const failure of assets.failures) {
      lines.push("- " + failure.reason + ": " + failure.url);
    }
    lines.push("");
  }
  const markdownPath = import_node_path3.default.join(cardDir, "card.md");
  await import_node_fs3.promises.writeFile(markdownPath, lines.join("\n"), "utf8");
  const rawPath = import_node_path3.default.join(cardDir, "card.raw.json");
  await import_node_fs3.promises.writeFile(
    rawPath,
    JSON.stringify({ cards, comments, exportedAt: (/* @__PURE__ */ new Date()).toISOString() }, null, 2),
    "utf8"
  );
  return {
    cardDir,
    markdownPath,
    rawPath,
    cardUrl,
    assetCount: assets.byUrl.size,
    failedAssets: assets.failures.length,
    commentCount: comments.length
  };
}

// src/list.js
var ciIncludes = (haystack, needle) => String(haystack || "").toLowerCase().includes(String(needle).toLowerCase());
async function buildLightLookup(api) {
  const [users, tags] = await Promise.all([
    api.users().catch(() => []),
    api.tags().catch(() => [])
  ]);
  const userById = new Map(users.map((user) => [user.userId, user.name]));
  const tagById = new Map(tags.map((tag) => [tag.tagId, tag.name]));
  return {
    userName: (id) => userById.get(id) || id,
    tagName: (id) => tagById.get(id) || id
  };
}
function boardIdFromUrl(text) {
  if (!/https?:\/\//i.test(text) && !/favro\.com/i.test(text) && !text.includes("/organization/")) {
    return null;
  }
  try {
    const parts = new URL(text).pathname.split("/").filter(Boolean);
    const index = parts.indexOf("organization");
    if (index >= 0 && parts[index + 2]) return parts[index + 2];
  } catch {
  }
  const match = text.match(/organization\/[^/]+\/([0-9a-f]{16,})/i);
  return match ? match[1] : null;
}
async function resolveBoard(api, argument) {
  const candidate = boardIdFromUrl(argument) || String(argument).trim();
  if (/^[0-9a-f]{16,}$/i.test(candidate)) {
    try {
      const widget = await api.request("/widgets/" + candidate);
      return { kind: "widget", id: candidate, name: widget.name };
    } catch (error) {
      if (!(error instanceof FavroError)) throw error;
    }
    try {
      const collection = await api.request("/collections/" + candidate);
      return { kind: "collection", id: candidate, name: collection.name };
    } catch (error) {
      if (!(error instanceof FavroError)) throw error;
    }
    throw new Error(`No board or collection with id ${candidate}. Check your access to it.`);
  }
  const widgets = await api.listAll("/widgets", {}).catch(() => []);
  const collections = await api.listAll("/collections", {}).catch(() => []);
  const asWidget = (w) => ({ kind: "widget", id: w.widgetCommonId, name: w.name });
  const asCollection = (c) => ({ kind: "collection", id: c.collectionId, name: c.name });
  const lower = candidate.toLowerCase();
  const pick = (widgetHits, collectionHits, label) => {
    const hits = [...widgetHits.map(asWidget), ...collectionHits.map(asCollection)];
    if (hits.length === 1) return hits[0];
    if (hits.length > 1) {
      throw new Error(
        `Several ${label} "${candidate}": ${hits.map((h) => `${h.name} (${h.kind})`).join(", ")}. Use the exact name or the id.`
      );
    }
    return null;
  };
  const exact = pick(
    widgets.filter((w) => String(w.name).toLowerCase() === lower),
    collections.filter((c) => String(c.name).toLowerCase() === lower),
    "boards match"
  );
  if (exact) return exact;
  const contains = pick(
    widgets.filter((w) => ciIncludes(w.name, candidate)),
    collections.filter((c) => ciIncludes(c.name, candidate)),
    "boards contain"
  );
  if (contains) return contains;
  throw new Error(`No board matches "${candidate}". Give an exact board name, a board id, or a board URL.`);
}
async function buildColumnMap(api, board, cards) {
  const widgetIds = board.kind === "widget" ? [board.id] : [...new Set(cards.map((card) => card.widgetCommonId).filter(Boolean))];
  const map = /* @__PURE__ */ new Map();
  for (const widgetId of widgetIds) {
    try {
      const columns = await api.listAll("/columns", { widgetCommonId: widgetId });
      for (const column of columns) map.set(column.columnId, column.name);
    } catch {
    }
  }
  return map;
}
async function listCards({ api, options }) {
  if (!options.board) throw new Error("Give --board <name, id or URL>.");
  const board = await resolveBoard(api, options.board);
  const lookup = await buildLightLookup(api);
  const query = board.kind === "widget" ? { widgetCommonId: board.id } : { collectionId: board.id };
  const raw = await api.listAll("/cards", query);
  const columns = await buildColumnMap(api, board, raw);
  const seen = /* @__PURE__ */ new Set();
  let rows = [];
  for (const card of raw) {
    if (seen.has(card.cardCommonId)) continue;
    seen.add(card.cardCommonId);
    rows.push({
      sequentialId: card.sequentialId,
      cardCommonId: card.cardCommonId,
      cardId: card.cardId,
      column: columns.get(card.columnId) || card.columnId || "-",
      tags: (card.tags || []).map((tag) => typeof tag === "string" ? lookup.tagName(tag) : tag?.name || String(tag)),
      assignees: (card.assignments || []).map((assignment) => lookup.userName(assignment.userId)),
      title: card.name,
      archived: Boolean(card.archived)
    });
  }
  if (options.column) rows = rows.filter((row) => ciIncludes(row.column, options.column));
  if (options.tag) rows = rows.filter((row) => row.tags.some((tag) => ciIncludes(tag, options.tag)));
  if (options.assignee) {
    rows = rows.filter((row) => row.assignees.some((name) => ciIncludes(name, options.assignee)));
  }
  rows.sort((a, b) => Number(a.sequentialId) - Number(b.sequentialId));
  const limit = Number(options.limit);
  if (Number.isInteger(limit) && limit > 0) rows = rows.slice(0, limit);
  return { board, rows, total: seen.size };
}

// src/links.js
function summariseCard(card) {
  return {
    sequentialId: card.sequentialId,
    cardCommonId: card.cardCommonId,
    cardId: card.cardId,
    title: card.name,
    archived: Boolean(card.archived)
  };
}
function descriptionCardRefs(text) {
  if (!text) return [];
  const numbers = /* @__PURE__ */ new Set();
  for (const match of text.matchAll(/[?&]card=([A-Za-z]*-?\d+)/g)) {
    numbers.add(match[1].replace(/\D/g, ""));
  }
  return [...numbers];
}
async function cardLinks({ api, cardId, board = null, verbose = false }) {
  const note = (message) => {
    if (verbose) process.stderr.write(`[links] ${message}
`);
  };
  const targetEntities = await api.cardsBySequentialId(cardId);
  if (targetEntities.length === 0) {
    throw new Error(`Card not found: ${cardId}. Check the id and your access to the board.`);
  }
  const target = targetEntities[0];
  const targetCardIds = new Set(targetEntities.map((entity) => entity.cardId).filter(Boolean));
  const parentCardId = targetEntities.map((entity) => entity.parentCardId).find(Boolean) || null;
  const dependencyList = [];
  const dependencySeenIds = /* @__PURE__ */ new Set();
  for (const entity of targetEntities) {
    for (const dependency of entity.dependencies || []) {
      if (dependency.cardId && !dependencySeenIds.has(dependency.cardId)) {
        dependencySeenIds.add(dependency.cardId);
        dependencyList.push(dependency);
      }
    }
  }
  const description = targetEntities.map((entity) => entity.detailedDescription || "").sort((a, b) => b.length - a.length)[0] || "";
  const idCache = /* @__PURE__ */ new Map();
  const getById = async (id) => {
    if (!id) return null;
    if (idCache.has(id)) return idCache.get(id);
    try {
      const card = await api.request("/cards/" + encodeURIComponent(id));
      idCache.set(id, card);
      return card;
    } catch (error) {
      if (error instanceof FavroError && (error.status === 403 || error.status === 404)) {
        note(`cannot read card ${id}: HTTP ${error.status}`);
        idCache.set(id, null);
        return null;
      }
      throw error;
    }
  };
  const scanQueries = [];
  let scannedBoardName = null;
  if (board) {
    const resolved = await resolveBoard(api, board);
    scannedBoardName = resolved.name;
    scanQueries.push(
      resolved.kind === "widget" ? { widgetCommonId: resolved.id } : { collectionId: resolved.id }
    );
  } else {
    const collectionIds = /* @__PURE__ */ new Set();
    for (const entity of targetEntities) {
      if (!entity.widgetCommonId) continue;
      try {
        const widget = await api.widget(entity.widgetCommonId);
        for (const id of widget?.collectionIds || []) collectionIds.add(id);
      } catch (error) {
        if (!(error instanceof FavroError)) throw error;
      }
    }
    for (const collectionId of collectionIds) scanQueries.push({ collectionId });
  }
  const scanCards = [];
  const bySeq = /* @__PURE__ */ new Map();
  let scanReadFailed = false;
  for (const query of scanQueries) {
    try {
      const cards = await api.listAll("/cards", { ...query, descriptionFormat: "plaintext" });
      for (const card of cards) {
        scanCards.push(card);
        if (!bySeq.has(Number(card.sequentialId))) bySeq.set(Number(card.sequentialId), card);
      }
    } catch (error) {
      if (!(error instanceof FavroError)) throw error;
      scanReadFailed = true;
      note(`could not read ${JSON.stringify(query)}: HTTP ${error.status}`);
    }
  }
  let parent = null;
  if (parentCardId) {
    const card = await getById(parentCardId);
    parent = card ? summariseCard(card) : { cardId: parentCardId, unreadable: true };
  }
  const children = [];
  const childrenSeen = /* @__PURE__ */ new Set();
  for (const card of scanCards) {
    if (!targetCardIds.has(card.parentCardId)) continue;
    if (childrenSeen.has(card.cardCommonId)) continue;
    childrenSeen.add(card.cardCommonId);
    children.push(summariseCard(card));
  }
  children.sort((a, b) => Number(a.sequentialId) - Number(b.sequentialId));
  const dependencies = [];
  for (const dependency of dependencyList) {
    const card = await getById(dependency.cardId);
    dependencies.push({
      // isBefore describes the OTHER card: true means the other card comes
      // before this card, so this card is after it.
      direction: dependency.isBefore ? "this card is after" : "this card is before",
      ...card ? summariseCard(card) : { cardId: dependency.cardId, unreadable: true }
    });
  }
  const descriptionLinks = [];
  const linkSeen = /* @__PURE__ */ new Set();
  for (const seq of descriptionCardRefs(description)) {
    if (Number(seq) === Number(target.sequentialId) || linkSeen.has(seq)) continue;
    linkSeen.add(seq);
    let card = bySeq.get(Number(seq));
    if (!card) {
      try {
        card = (await api.cardsBySequentialId(String(seq)))[0] || null;
      } catch (error) {
        if (error instanceof FavroError && (error.status === 403 || error.status === 404)) {
          note(`cannot read card ${seq}: HTTP ${error.status}`);
          card = null;
        } else {
          throw error;
        }
      }
    }
    if (card) descriptionLinks.push(summariseCard(card));
  }
  descriptionLinks.sort((a, b) => Number(a.sequentialId) - Number(b.sequentialId));
  return {
    card: summariseCard(target),
    parent,
    children,
    dependencies,
    descriptionLinks,
    scannedCards: scanCards.length,
    scannedBoard: scannedBoardName,
    childrenComplete: scanQueries.length > 0 && !scanReadFailed
  };
}

// src/mine.js
var SNAPSHOT_VERSION = 1;
var asList = (value) => Array.isArray(value) ? value : value == null ? [] : [value];
function stableText(text) {
  return String(text || "").replace(/(https:\/\/[^\s)"'<>]*amazonaws\.com\/[^\s?)"'<>]+)\?[^\s)"'<>]*/g, "$1");
}
function mentions(text, name) {
  if (!text || !name) return false;
  return String(text).toLowerCase().includes("@" + name.toLowerCase());
}
function makeBoardCache(api) {
  const widgets = /* @__PURE__ */ new Map();
  const columnsByWidget = /* @__PURE__ */ new Map();
  return {
    async widget(widgetCommonId) {
      if (!widgets.has(widgetCommonId)) widgets.set(widgetCommonId, await api.widget(widgetCommonId));
      return widgets.get(widgetCommonId);
    },
    async columnName(widgetCommonId, columnId) {
      if (!columnId) return null;
      if (!columnsByWidget.has(widgetCommonId)) {
        const map = /* @__PURE__ */ new Map();
        try {
          for (const column of await api.columns(widgetCommonId)) map.set(column.columnId, column.name);
        } catch {
        }
        columnsByWidget.set(widgetCommonId, map);
      }
      return columnsByWidget.get(widgetCommonId).get(columnId) || columnId;
    }
  };
}
function findMe(lookup, email) {
  const me = lookup.users.find((user) => user.email?.toLowerCase() === String(email).toLowerCase());
  if (!me) throw new Error(`No Favro user with the email ${email} in this organization.`);
  return { id: me.userId, name: me.name, email: me.email };
}
function reasonsFromCard(instances, me, lookup) {
  const why = /* @__PURE__ */ new Set();
  for (const card of instances) {
    if ((card.assignments || []).some((a) => a.userId === me.id)) why.add("assignee");
    if (card.todoListUserId === me.id) why.add("assignee");
    if (card.createdByUserId === me.id) why.add("created");
    if (mentions(card.detailedDescription, me.name)) why.add("mentioned");
    for (const entry of card.customFields || []) {
      const definition = lookup.fieldDefinition(entry.customFieldId);
      if (definition?.type === "Members" && asList(entry.value).includes(me.id)) {
        why.add("member-field:" + (definition.name || entry.customFieldId));
      }
    }
  }
  return why;
}
function reasonsFromComments(comments, me) {
  const why = /* @__PURE__ */ new Set();
  for (const comment of comments) {
    if (comment.userId === me.id) why.add("commented");
    if (mentions(comment.comment, me.name)) why.add("mentioned");
  }
  return why;
}
async function buildFields(instances, lookup, boards) {
  const main2 = instances.find((card) => card.widgetCommonId) || instances[0];
  const placements = [];
  let collectionId = null;
  for (const card of instances) {
    if (!card.widgetCommonId) continue;
    const widget = await boards.widget(card.widgetCommonId);
    const column = await boards.columnName(card.widgetCommonId, card.columnId);
    if (!collectionId && widget?.collectionIds?.length) collectionId = widget.collectionIds[0];
    placements.push({ board: widget?.name || card.widgetCommonId, column: column || "-" });
  }
  placements.sort((a, b) => a.board.localeCompare(b.board));
  const fields = {};
  fields.Board = placements.map((p) => p.board).join(", ") || "-";
  fields.Column = placements.length > 1 ? placements.map((p) => `${p.board}: ${p.column}`).join("; ") : placements[0]?.column || "-";
  fields.Archived = String(instances.every((card) => card.archived));
  fields.Members = (main2.assignments || []).map((a) => lookup.userName(a.userId) + (a.completed ? " (done)" : "")).sort().join(", ") || "-";
  fields.Tags = asList(main2.tags).map((tag) => typeof tag === "string" ? lookup.tagName(tag) : tag?.name || String(tag)).sort().join(", ") || "-";
  fields.Tasks = main2.tasksTotal ? `${main2.tasksDone || 0}/${main2.tasksTotal}` : "-";
  fields.Dependencies = String((main2.dependencies || []).length);
  fields.Attachments = asList(main2.attachments).map((a) => a?.name || a?.fileName || "?").sort().join(", ") || "-";
  if (main2.startDate) fields.Start = main2.startDate;
  if (main2.dueDate) fields.Due = main2.dueDate;
  const named = [];
  for (const entry of main2.customFields || []) {
    const definition = lookup.fieldDefinition(entry.customFieldId);
    named.push({ name: definition?.name || entry.customFieldId, id: entry.customFieldId, entry, definition });
  }
  const counts = /* @__PURE__ */ new Map();
  for (const item of named) counts.set(item.name, (counts.get(item.name) || 0) + 1);
  for (const item of named) {
    const key = counts.get(item.name) > 1 ? `${item.name} (${item.id.slice(0, 6)})` : item.name;
    fields[key] = String(formatCustomField(item.entry, item.definition, lookup));
  }
  fields.Description = stableText(main2.detailedDescription);
  return { fields, collectionId, main: main2 };
}
async function collectMine({ api, lookup, email, boardArgs = [], pins = [], prev = null, keyPrefix = "", log = () => {
} }) {
  const me = findMe(lookup, email);
  const boards = makeBoardCache(api);
  const prevCards = new Map((prev?.cards || []).map((card) => [card.id, card]));
  const prevCommentCounts = prev?.scan?.numComments || {};
  const instancesById = /* @__PURE__ */ new Map();
  const addInstance = (card) => {
    const list = instancesById.get(card.cardCommonId) || [];
    if (!list.some((c) => c.cardId === card.cardId)) list.push(card);
    instancesById.set(card.cardCommonId, list);
  };
  const todo = await api.listAll("/cards", { todoList: true, descriptionFormat: "markdown" });
  log(`${todo.length} card(s) in the todo list`);
  todo.forEach(addInstance);
  const scanTargets = [];
  if (boardArgs.length) {
    for (const argument of boardArgs) scanTargets.push(await resolveBoard(api, argument));
  } else {
    const known = new Map((prev?.scan?.boards || []).map((b) => [b.id, b]));
    const unplaced = new Set(todo.map((card) => card.cardCommonId));
    for (const target of known.values()) scanTargets.push(target);
    for (const target of scanTargets) await scanBoard(target);
    for (const [id, list] of instancesById) if (list.some((c) => c.widgetCommonId)) unplaced.delete(id);
    for (const id of unplaced) {
      for (const card of await api.listAll("/cards", { cardCommonId: id, descriptionFormat: "markdown" })) {
        addInstance(card);
        if (card.widgetCommonId && !known.has(card.widgetCommonId)) {
          const widget = await boards.widget(card.widgetCommonId);
          const target = { kind: "widget", id: card.widgetCommonId, name: widget?.name || card.widgetCommonId };
          known.set(target.id, target);
          scanTargets.push(target);
          await scanBoard(target);
        }
      }
    }
  }
  if (boardArgs.length) for (const target of scanTargets) await scanBoard(target);
  async function scanBoard(target) {
    if (target.scanned) return;
    target.scanned = true;
    const query = target.kind === "widget" ? { widgetCommonId: target.id } : { collectionId: target.id };
    const cards = await api.listAll("/cards", { ...query, descriptionFormat: "markdown" });
    log(`${cards.length} card instance(s) on ${target.name}`);
    cards.forEach(addInstance);
  }
  const pinnedIds = /* @__PURE__ */ new Set();
  for (const pin of pins) {
    const found = await api.cardsBySequentialId(pin);
    if (found.length === 0) {
      log(`pinned card not found: ${pin}`);
      continue;
    }
    for (const card of found) {
      addInstance(card);
      pinnedIds.add(card.cardCommonId);
    }
  }
  for (const id of prevCards.keys()) {
    if (!instancesById.has(id)) {
      const found = await api.listAll("/cards", { cardCommonId: id, descriptionFormat: "markdown" }).catch(() => []);
      found.forEach(addInstance);
    }
  }
  const numComments = {};
  const result = [];
  for (const [id, instances] of instancesById) {
    const main2 = instances.find((card) => card.widgetCommonId) || instances[0];
    const archived = instances.every((card) => card.archived);
    numComments[id] = main2.numComments || 0;
    const why = reasonsFromCard(instances, me, lookup);
    if (pinnedIds.has(id)) why.add("pinned");
    const wasMine = prevCards.has(id);
    const countChanged = prevCommentCounts[id] !== numComments[id];
    const inSet = why.size > 0 || wasMine;
    let comments = null;
    if (main2.numComments > 0 && (inSet || !archived && countChanged)) {
      comments = await api.comments(id);
      for (const reason of reasonsFromComments(comments, me)) why.add(reason);
    }
    if (why.size === 0 && !wasMine) continue;
    if (why.size === 0 && wasMine) why.add("previous");
    if (archived && prevCards.get(id)?.fields?.Archived === "true" && !pinnedIds.has(id)) continue;
    if (archived && !wasMine && !pinnedIds.has(id)) continue;
    const { fields, collectionId } = await buildFields(instances, lookup, boards);
    const key = keyPrefix + main2.sequentialId;
    const webUrl = (api.webUrl || "https://favro.com").replace(/\/+$/, "");
    result.push({
      id,
      key,
      title: main2.name,
      url: collectionId ? `${webUrl}/organization/${main2.organizationId}/${collectionId}?card=${encodeURIComponent(key)}` : null,
      why: [...why].sort(),
      fields,
      comments: (comments || []).slice().sort((a, b) => new Date(a.created || 0) - new Date(b.created || 0)).map((c) => ({
        id: c.commentId,
        author: lookup.userName(c.userId),
        authorId: c.userId,
        mine: c.userId === me.id,
        created: c.created || null,
        lastUpdated: c.lastUpdated || null,
        text: stableText(c.comment),
        mentionsMe: mentions(c.comment, me.name)
      }))
    });
  }
  result.sort((a, b) => a.key.localeCompare(b.key, void 0, { numeric: true }));
  return {
    version: SNAPSHOT_VERSION,
    provider: "favro",
    me: { id: me.id, name: me.name },
    takenAt: (/* @__PURE__ */ new Date()).toISOString(),
    cards: result,
    // State for the next run. A consumer passes the whole snapshot back with --prev.
    scan: {
      boards: scanTargets.map(({ kind, id, name }) => ({ kind, id, name })),
      numComments
    }
  };
}

// src/fields.js
async function listBoardFields({ api, board }) {
  const resolved = await resolveBoard(api, board);
  const query = resolved.kind === "widget" ? { widgetCommonId: resolved.id } : { collectionId: resolved.id };
  const cards = await api.listAll("/cards", query);
  const counts = /* @__PURE__ */ new Map();
  for (const card of cards) {
    for (const entry of card.customFields || []) {
      counts.set(entry.customFieldId, (counts.get(entry.customFieldId) || 0) + 1);
    }
  }
  const defCache = /* @__PURE__ */ new Map();
  const fields = [];
  for (const [customFieldId, usedOnCards] of counts) {
    let def = defCache.get(customFieldId);
    if (def === void 0) {
      try {
        def = await api.request("/customfields/" + encodeURIComponent(customFieldId));
      } catch (error) {
        if (!(error instanceof FavroError)) throw error;
        def = null;
      }
      defCache.set(customFieldId, def);
    }
    fields.push({
      customFieldId,
      name: def?.name || "(unknown)",
      type: def?.type || "unknown",
      enabled: def?.enabled ?? null,
      usedOnCards,
      items: (def?.customFieldItems || []).map((item) => ({
        customFieldItemId: item.customFieldItemId,
        name: item.name
      }))
    });
  }
  fields.sort((a, b) => b.usedOnCards - a.usedOnCards || String(a.name).localeCompare(b.name));
  return { board: resolved, fields, scannedCards: cards.length };
}
async function fieldsForCard(api, cardEntities) {
  const widgetIds = [...new Set(cardEntities.map((e) => e.widgetCommonId).filter(Boolean))];
  const byId = /* @__PURE__ */ new Map();
  for (const widgetId of widgetIds) {
    const { fields } = await listBoardFields({ api, board: widgetId });
    for (const field of fields) if (!byId.has(field.customFieldId)) byId.set(field.customFieldId, field);
  }
  return [...byId.values()];
}
function resolveField(fieldName, boardFields) {
  const byId = boardFields.filter((f) => f.customFieldId === fieldName);
  if (byId.length === 1) return byId[0];
  const byName = boardFields.filter((f) => String(f.name).toLowerCase() === fieldName.toLowerCase());
  if (byName.length === 1) return byName[0];
  if (byName.length === 0) {
    throw new Error(
      `No custom field named "${fieldName}" on this board. Run "favro field list --board <BOARD>" to see them.`
    );
  }
  throw new Error(
    `"${fieldName}" matches several fields; pass the id instead. Candidates: ` + byName.map((f) => `${f.name} (${f.type}) id=${f.customFieldId}`).join(" | ")
  );
}
function resolveUserId(users, token) {
  const text = String(token).trim();
  const exact = users.filter(
    (u) => String(u.email || "").toLowerCase() === text.toLowerCase() || String(u.name || "").toLowerCase() === text.toLowerCase()
  );
  const hits = exact.length ? exact : users.filter((u) => String(u.name || "").toLowerCase().includes(text.toLowerCase()));
  if (hits.length === 1) return hits[0].userId;
  if (hits.length === 0) throw new Error(`No user matches "${text}".`);
  throw new Error(`"${text}" matches several users: ${hits.map((u) => u.name).join(", ")}.`);
}
async function buildCustomFieldEntry({ def, rawValue, api, current = null }) {
  const id = def.customFieldId;
  const value = String(rawValue).trim();
  const clearing = value === "";
  const currentIds = Array.isArray(current?.value) ? current.value : [];
  const items = def.items || def.customFieldItems || [];
  const toItemId = (name) => {
    const exact = items.filter((i) => String(i.name).toLowerCase() === name.toLowerCase());
    if (exact.length === 1) return exact[0].customFieldItemId;
    if (exact.length === 0) {
      throw new Error(
        `"${name}" is not a value of "${def.name}". Allowed: ${items.map((i) => i.name).join(", ") || "(none)"}.`
      );
    }
    throw new Error(`"${name}" is ambiguous among the values of "${def.name}".`);
  };
  const parts = (text) => text.split(",").map((s) => s.trim()).filter(Boolean);
  switch (def.type) {
    case "Single select":
      return { customFieldId: id, value: clearing ? null : [toItemId(value)] };
    case "Multiple select":
      return { customFieldId: id, value: clearing ? null : parts(value).map(toItemId) };
    case "Rating": {
      if (clearing) return { customFieldId: id, total: 0 };
      const n = Number(value);
      if (!Number.isInteger(n) || n < 0 || n > 5) throw new Error(`"${def.name}" is a rating 0-5, got "${value}".`);
      return { customFieldId: id, total: n };
    }
    case "Number": {
      if (clearing) return { customFieldId: id, total: 0 };
      const n = Number(value);
      if (!Number.isFinite(n)) throw new Error(`"${def.name}" takes a number, got "${value}".`);
      return { customFieldId: id, total: n };
    }
    case "Members": {
      if (clearing) return { customFieldId: id, members: { addUserIds: [], removeUserIds: currentIds } };
      const users = await api.users();
      const ids = parts(value).map((token) => {
        const exact = users.filter(
          (u) => String(u.email || "").toLowerCase() === token.toLowerCase() || String(u.name || "").toLowerCase() === token.toLowerCase()
        );
        const hits = exact.length ? exact : users.filter((u) => String(u.name || "").toLowerCase().includes(token.toLowerCase()));
        if (hits.length === 1) return hits[0].userId;
        if (hits.length === 0) throw new Error(`No user matches "${token}" for "${def.name}".`);
        throw new Error(`"${token}" matches several users for "${def.name}": ${hits.map((u) => u.name).join(", ")}.`);
      });
      return { customFieldId: id, members: { addUserIds: ids, removeUserIds: [] } };
    }
    case "Tags":
      if (clearing) return { customFieldId: id, tags: { addTags: [], removeTagIds: currentIds } };
      return { customFieldId: id, tags: { addTags: parts(value), removeTagIds: [] } };
    case "Text":
      return { customFieldId: id, value: clearing ? null : value };
    case "Link":
      return { customFieldId: id, link: clearing ? null : { url: value } };
    case "Date":
      return { customFieldId: id, value: clearing ? null : value };
    case "Checkbox":
    case "Voting":
    case "Vote": {
      if (clearing) return { customFieldId: id, value: false };
      const yes = ["true", "yes", "1", "ja", "on"].includes(value.toLowerCase());
      const no = ["false", "no", "0", "nei", "off"].includes(value.toLowerCase());
      if (!yes && !no) throw new Error(`"${def.name}" takes true or false, got "${value}".`);
      return { customFieldId: id, value: yes };
    }
    default:
      throw new Error(`Setting a "${def.type}" field ("${def.name}") is not supported yet.`);
  }
}

// src/tags.js
function normalizeTagName(name) {
  return String(name ?? "").normalize("NFC").replace(/️/g, "").trim().toLowerCase();
}
function resolveTag(token, orgTags) {
  const raw = String(token ?? "").trim();
  if (!raw) throw new Error("A tag name is empty.");
  const byId = orgTags.filter((t) => t.tagId === raw);
  if (byId.length === 1) return byId[0];
  const wanted = normalizeTagName(raw);
  const byName = orgTags.filter((t) => normalizeTagName(t.name) === wanted);
  if (byName.length === 1) return byName[0];
  if (byName.length > 1) {
    const exact = byName.filter((t) => t.name === raw);
    if (exact.length === 1) return exact[0];
    throw new Error(
      `Several tags match "${raw}": ${byName.map((t) => `"${t.name}" (id=${t.tagId})`).join(", ")}. Pass the tag id in place of the name.`
    );
  }
  const near = orgTags.filter((t) => normalizeTagName(t.name).includes(wanted)).slice(0, 10);
  const hint = near.length ? ` Tags that contain the text: ${near.map((t) => `"${t.name}"`).join(", ")}.` : " No tag contains the text.";
  throw new Error(`No tag "${raw}" in the organization.${hint}`);
}
function planTagChange({ cardTagIds, addTokens = [], removeTokens = [], orgTags }) {
  const current = new Set(cardTagIds || []);
  const add = [];
  const remove = [];
  const unchanged = [];
  const seen = /* @__PURE__ */ new Set();
  const addResolved = addTokens.map((token) => resolveTag(token, orgTags));
  const removeResolved = removeTokens.map((token) => resolveTag(token, orgTags));
  for (const tag of addResolved) {
    if (removeResolved.some((r) => r.tagId === tag.tagId)) {
      throw new Error(`Tag "${tag.name}" is in both --tag and --untag.`);
    }
  }
  for (const tag of addResolved) {
    if (seen.has(tag.tagId)) continue;
    seen.add(tag.tagId);
    if (current.has(tag.tagId)) unchanged.push({ tagId: tag.tagId, name: tag.name, reason: "already on the card" });
    else add.push({ tagId: tag.tagId, name: tag.name });
  }
  for (const tag of removeResolved) {
    if (seen.has(tag.tagId)) continue;
    seen.add(tag.tagId);
    if (current.has(tag.tagId)) remove.push({ tagId: tag.tagId, name: tag.name });
    else unchanged.push({ tagId: tag.tagId, name: tag.name, reason: "not on the card" });
  }
  const expected = new Set(current);
  for (const tag of add) expected.add(tag.tagId);
  for (const tag of remove) expected.delete(tag.tagId);
  return { add, remove, unchanged, expectedTagIds: [...expected] };
}
function tagRequestBody(plan) {
  const body = {};
  if (plan.add.length) body.addTagIds = plan.add.map((t) => t.tagId);
  if (plan.remove.length) body.removeTagIds = plan.remove.map((t) => t.tagId);
  return body;
}
function formatTagPlan(plan, { planned = true } = {}) {
  const lines = [];
  const names = (list) => list.map((t) => `"${t.name}"`).join(", ");
  if (plan.add.length) lines.push(`${planned ? "Would add" : "Added"} tags: ${names(plan.add)}.`);
  if (plan.remove.length) lines.push(`${planned ? "Would remove" : "Removed"} tags: ${names(plan.remove)}.`);
  for (const tag of plan.unchanged) lines.push(`Tag "${tag.name}" unchanged: ${tag.reason}.`);
  return lines;
}
function tagPlanJson(plan) {
  const strip = (list) => list.map((t) => ({ tagId: t.tagId, name: t.name }));
  return {
    added: strip(plan.add),
    removed: strip(plan.remove),
    unchanged: plan.unchanged.map((t) => ({ tagId: t.tagId, name: t.name, reason: t.reason }))
  };
}
function tagDifferences(actualTagIds, expectedTagIds) {
  const actual = new Set(actualTagIds || []);
  const expected = new Set(expectedTagIds || []);
  return {
    missing: [...expected].filter((id) => !actual.has(id)),
    extra: [...actual].filter((id) => !expected.has(id))
  };
}

// src/template.js
var CARD_TEMPLATE_CAPTURED = "2026-09-18";
var CARD_TEMPLATE_SOURCE = "Hovedboard Bidrag (live default template)";
var CARD_TEMPLATE = [
  "## \u{1F464} Hvorfor skal oppgaven prioriteres?",
  "",
  '"Denne oppgaven er viktig for \xE5 kunne behandle saker av type x"',
  "",
  "---",
  "",
  "## \u{1F4DD} Hva skal gj\xF8res?",
  "",
  "- [ ] I denne oppgaven skal du...",
  "",
  "- [ ] ",
  "",
  "<br>",
  "",
  "## \u{1F4A1}L\xF8sningsbeskrivelse",
  "",
  '"...Enkel og spesifikk forklaring/oppsummering av l\xF8sningen. ',
  "",
  "Eksempler p\xE5 hva som b\xF8r med, avhengig av hva som skal gj\xF8res:",
  "",
  "* Logikk/regler",
  "",
  "* Validering m. tilh\xF8rende feilmeldinger",
  "",
  "* Behandlingsflyt ",
  "",
  '..."',
  "",
  "<br>",
  "",
  "---",
  "",
  "## \u{1F3A8}Design, innsikt",
  "",
  "Lenke til Figma/skjermbilde",
  "",
  "<br>",
  "",
  "---",
  "",
  "## \u{1F50E} Fra test gjennomgang",
  "",
  "**Scenario 1:** lorum lipsum",
  "",
  "**Lenke:** ",
  "",
  "<br>"
].join("\n");

// src/cli.js
var VERSION = "1.12.0";
var USAGE = `favro ${VERSION} - read Favro cards from the command line.

Usage:
  favro login    [credential options]
  favro logout
  favro whoami   [credential options]
  favro orgs     [credential options]
  favro config   [show | set <key> <value> | path]
  favro list     --board <name|id|url> [list options] [credential options]
  favro field list --board <name|id|url> [--json] [credential options]
  favro links <cardId|url> [--board <name|id|url>] [--json] [credential options]
  favro card <cardId|url> [<cardId|url> ...] [options] [credential options]
  favro depend <cardId|url> (--on <OTHER> [--before|--after] | --remove <OTHER>) --yes
  favro delete <cardId|url> [--board <name|id|url> | --all-boards] --yes [--json]
  favro comments <cardId|url> [--json] [credential options]
  favro mine     [--board <name|id|url>]... [--pin <cardId>]... [--prev <file>] [--out <file>]
  favro comment <cardId|url> --body <text> [--reply <commentId>] --yes [credential options]
  favro template [show | builtin | info | save [--force] | sync --board <b> --yes]
  favro create --board <name|id> --name <text> [create options] --yes
  favro update <cardId|url> [--name <text>] [--template] [--field "name=value"]
               [--assign <user>] [--unassign <user>]
               [--tag <name>] [--untag <name>]
               [--column <name|id> [--board <name|id|url>]] --yes
  favro version
  favro help [--llm]

Create options:
  --board <name|id|url>   The board (widget) to create the card on. Required.
  --name <text>           The card title. Required.
  --column <name>         The column to place the card in.
  --template              Add the tool's card skeleton as the description.
  --template-file <path>  Use this file as the template.
  --description <text>    Use this text as the description.
  --description-file <p>  Read the description from a file.
  --tag <name>            Add a tag. Repeat --tag for several.
  --yes                   Apply the write. Without it, the tool resolves
                          everything, prints the plan, and exits 2 (no write).

Note: if the board has a default card template, Favro applies it and IGNORES the
description you send at create. On Hovedboard Bidrag it does: --template,
--description and --description-file are all dropped, and the board template is
used. Use --template only on a board with no default template. To set your own
text on a templated board, create the card, then run
"favro update <CARD> --description-file <path>". Update replaces the description;
the template's tasks and custom fields stay on the card.

Update options: --name, --template, --template-file, --description,
  --description-file, --field, --assign, --unassign, --complete, --uncomplete,
  --tag, --untag, --column, --board, --yes. The card is a sequential id or a URL.
  --tag "<name>" adds a card tag; --untag "<name>" removes one. Repeat either for
  several. The name is matched against the organization's tags (case-insensitive,
  emoji included); a tag id works too. An unknown or ambiguous name changes
  nothing. A tag the card already has (--tag) or lacks (--untag) is "unchanged".
  --assign "<user>" adds an assignee; --unassign "<user>" removes one. The user
  is a name or an e-mail (case-insensitive). Repeat either for several. An
  assignee is the person on the card, not the "Meldt av" field (that is --field).
  --complete "<user>" marks that assignee done; --uncomplete "<user>" undoes it.
  The user must already be an assignee, so pass --assign in the same call if new.
  --column "<name or id>" moves the card to that column on its board. A card can
  sit on several boards; without --board the tool uses the only board, and
  refuses if the card is on more than one. --board <name|id|url> chooses the
  board. An unknown or ambiguous column changes nothing. It prints the old and
  the new column.
  --field "<name>=<value>" sets a custom field. Repeat --field for several.
  The field is matched by name (case-insensitive) among the board's fields, and
  the value by name too: a select takes the value name, a rating a number 0-5, a
  members field a user name or e-mail, a tags field a tag name (comma-separate
  several). An empty value clears the field: --field "Business Priority=".
  A name that matches several fields (this board has three "Status") is refused
  with the ids listed; use the id in place of the name. An unknown field or a
  value that is not allowed fails before anything is written.
  Run "favro field list --board <BOARD>" to see the fields and their values.

Depend options:
  --on <OTHER>         Add a dependency: CARD depends on OTHER. OTHER is a
                       sequential id, a number or a card URL.
  --before             CARD comes before OTHER (CARD blocks OTHER).
  --after              CARD comes after OTHER (CARD depends on OTHER). Default.
  --remove <OTHER>     Remove the dependency between CARD and OTHER.
  --yes                Apply the write. Without it, the tool resolves both cards,
                       prints the plan, and exits 2 (no write).

Comment options:
  --body <text>        The comment text.
  --body-file <path>   Read the comment text from a file.
  --reply <commentId>  Post a threaded reply under this comment, the same as
                       "Reply" in the Favro web interface. Get the id with
                       "favro comments <CARD>".
  --yes                Apply the write. Without it, the tool resolves everything,
                       prints the plan, and exits 2 (no write).
  --json               Print the new comment id and card URL as JSON.

Note: on a card with a description, Favro adds a block "<user> started a comment
thread via API" at the top of the description for every comment posted through
the API. It cannot be avoided. Remove it in the web interface with its delete
icon, or select several blocks and press Backspace; the comment stays.

"favro comments <CARD>" lists the comments on a card with their ids, the author,
the date and the text. It is read only. Add --json for a JSON array.

List options:
  --board <name|id|url>   The board (widget) or collection to list. Required.
  --column <name>         Keep cards whose column name contains this text.
  --tag <name>            Keep cards with a tag name that contains this text.
  --assignee <name>       Keep cards with an assignee name that contains this text.
  --limit <n>             Show at most n cards.
  --json                  Print the cards as a JSON array on stdout.

Field list options (read only):
  --board <name|id|url>   The board to read the custom fields from. Required.
  --json                  Print the fields as a JSON array on stdout.
  It lists the custom fields in use on the board's cards: name, type, usage
  count, id, and for a select field its values with their ids. Duplicate names
  (for example several "Status") each show with their own id.

Give one or more cards. Each one is a sequential id (NAV-30603 or 30603) or a
full Favro card URL. Add as many as fit on the command line.

Config keys for "favro config set": base-url, web-url, org, email.
Example: favro config set web-url https://favro.com

Credential options (they work with every command):
  --email <address>        Favro account email.
  --token <value>          API token. It appears in the process list.
  --token-file <path>      File that holds the API token. Safer.
  --password <value>       Account password instead of a token.
  --password-file <path>   File that holds the account password. Safer.
  --org <id>               organizationId to use.
  --base-url <url>         Favro API location. Default https://favro.com/api/v1
  --web-url <url>          Favro web location for card links. Default https://favro.com

Card options:
  --out <directory>   Where to write. Default: ~/.favrocli/cards
                      The default is protected by your Windows user profile.
  --json              Print the result as JSON on stdout.
  --verbose           Print every API call and every download to stderr.

When an option is omitted:
  - Credentials: the tool uses the stored login. Run "favro whoami" to see it.
  - --json: the command prints human text. Pass --json for machine output.
  - --yes: a write command (comment, create, update, template sync) resolves
    everything first (card, board, column, fields, assignees). Without --yes it
    prints the planned change and exits 2 without writing. A resolution error
    (wrong card, unknown column, bad value) exits 1, the same as with --yes. Pass
    --yes to apply. Exit 2 means "resolved, not applied"; exit 1 means an error.
  - card --out: cards go to ~/.favrocli/cards.
  - list filters (--column/--tag/--assignee): no filter, so all cards. --board
    is required. --limit: all cards.
  - links --board: scans the card's own collections. Pass --board for an epic
    whose children are on another board.
  - create --column: the board's default column. On a board with a default
    template (Hovedboard Bidrag), any description you pass at create is ignored
    and the board template is used; set your own text with "favro update" after.
    --tag: no tag.
  - update: only the fields you pass change; pass at least one.

Order of precedence: command line, then environment, then stored credentials.

Environment:
  FAVRO_EMAIL, FAVRO_TOKEN, FAVRO_TOKEN_FILE, FAVRO_PASSWORD,
  FAVRO_PASSWORD_FILE, FAVRO_ORGANIZATION_ID, FAVRO_API_BASE_URL,
  FAVRO_WEB_URL, FAVRO_KEY_PREFIX, FAVRO_CONFIG_DIR, FAVRO_ASSET_HOSTS

The credentials and the Favro locations live in ~/.favrocli/credentials.json.

A card id is the sequential id, for example NAV-30603 or 30603.

Create an API token in Favro: click your avatar, then "My profile",
then the "API tokens" tab.

Run "favro help --llm" for a compact contract written for an LLM agent.
`;
var LLM_HELP = `# favro ${VERSION} - tool contract

PURPOSE
  Export one or more Favro cards to local Markdown with every image and
  attachment already downloaded. Use it to read a Favro card. Do not fetch
  favro.com yourself: the card page is a single page application and returns
  no card data to an HTTP client.

HOW TO INVOKE
  Windows cmd:  <INSTALL_DIR>\\dist\\favro.cmd <args>
  PowerShell:   <INSTALL_DIR>\\dist\\favro.ps1 <args>
  Replace <INSTALL_DIR> with the folder that holds this tool. Run
  "favro config" to print the config file location.

DEFAULTS WHEN AN OPTION IS OMITTED (read this before guessing)
  Credentials: omit --email/--token/--org and the tool uses the stored login
    ("favro whoami" shows it). Omit --base-url/--web-url to use favro.com.
  --json: omit it and the command prints human text to stdout. Pass it for a
    JSON object or array instead.
  --yes: a write command (comment, create, update, template sync) first resolves
    EVERYTHING (card, board, column, fields, assignees). Without --yes it prints
    the planned change ("Would ...") and exits 2 WITHOUT writing. A resolution
    error (wrong card, unknown column, ambiguous name, bad value) exits 1, the
    SAME as with --yes, so the first real error shows without writing. Pass --yes
    to apply. Exit 2 = resolved but not applied; exit 1 = resolution error.
    With --json the plan is a JSON object with "applied": false.
  card <CARD>: omit --out and the cards go to ~/.favrocli/cards.
  list: --board is REQUIRED. Omit --column/--tag/--assignee and no filter runs
    (all cards). Omit --limit and every card is returned.
  field list: --board is REQUIRED. Omit --json and it prints text. Read only.
  field list: --board is REQUIRED. Omit --json and it prints text. Read only.
  links <CARD>: omit --board and the tool scans the card's own collections for
    children. An epic's children usually live on another board, so pass --board
    to scan there.
  create: --board and --name are REQUIRED. Omit --column and Favro uses the
    board's default column. On a board with a default card template (Hovedboard
    Bidrag), the description you pass at create is IGNORED (dropped, not doubled);
    the board template is used. Set your own text with "favro update" afterwards.
    On a board with no default template, omit the description options and the
    card is empty. Omit --tag and no tag is added.
  depend <CARD>: give --on <OTHER> to add or --remove <OTHER> to remove a
    dependency. --after (default) = CARD depends on OTHER; --before = CARD before
    OTHER. --on with a dependency that already exists in the other direction
    changes the direction (remove then add; a plain add is ignored). Without --yes
    it prints the plan (exit 2); --yes applies.
  delete <CARD>: deletes a card. Default deletes one board placement (a card on one
    board is then gone); on several boards it refuses, so pass --board to pick one
    or --all-boards to delete every placement. The card goes to the Favro Recycle
    Bin, restorable for 60 days in the web UI only. Without --yes it prints the plan
    (exit 2); --yes applies.
  comments <CARD>: read only; omit --json for text. comment <CARD>: omit --reply
    for a normal top-level comment. --reply <commentId> quotes a comment, because
    Favro has no threads. --yes is required to post. To mention a person, write
    [@<their name>] WITH the square brackets (e.g. "[@Tonje Sunde]"); a plain
    "@Tonje Sunde" stays plain text. Put each URL on its own line after a blank
    line, or it may not show as a link. Read the comment back to check.
  update <CARD>: it changes only what you pass. Omit every one of --name/
    --template/--description/--description-file/--field and it errors (nothing to
    do). --field "name=value" sets a custom field; repeat for several. A field
    name that matches several fields on the board (three "Status" here) is
    refused with the ids; pass the id. --assign/--unassign <user> add or remove
    an assignee (a name or e-mail); repeat for several. --complete/--uncomplete
    <user> mark an existing assignee done or not done. --column <name|id> moves
    the card to a column on its board; without --board it uses the card's only
    board and refuses if the card is on more than one. --yes is required.
  comment <CARD>: give exactly one of --body or --body-file.
  template: with no subcommand it prints the active template.

MAIN COMMAND
  favro card <CARD> [<CARD> ...] [--out <DIR>] [--json]

  CARD      A sequential id ("NAV-30603" or "30603") or a full Favro card URL.
            Pass one card, or many cards separated by spaces.
  --out     Output directory. Default: ~/.favrocli/cards, which is protected by
            the user's Windows profile. Read the absolute paths from --json.
  --json    Print a JSON result object on stdout instead of plain text.

LIST COMMAND (read only, no export)
  favro list --board <BOARD> [--column <C>] [--tag <T>] [--assignee <A>]
             [--limit <N>] [--json]

  BOARD     A board (widget) name, a widget id, a collection id, or a board URL.
            A widget is one board. A collection groups several boards.
  Use it to find card ids. A sequential id is org-wide, not per board, so
  guessing neighbour numbers hits cards on boards you cannot read.

  Plain output: one line per card, in this order, separated by " | ":
    <sequentialId> | <column> | <tags> | <assignees> | <title>
  The sequentialId is the number, for example 30603. Pass it to "favro card".
  A missing tag or assignee shows as "-". The count goes to stderr.

  JSON output (--json): an array of
    {"sequentialId":30603,"cardCommonId":"...","cardId":"...","column":"...",
     "tags":[...],"assignees":[...],"title":"...","archived":false}

LINKS COMMAND (read only)
  favro links <CARD> [--board <BOARD>] [--json]

  Show the cards related to one card: its parent, its children, its
  dependencies, and any card linked from its description. Use it to see what
  hangs under an epic.
  Children come from a scan. Without --board the tool scans the card's own
  collections. An epic's children usually live on a different board, so pass
  --board <name|id|url> to scan that board for the children.
  The API refuses a lookup by cardCommonId (HTTP 403), so a parent or a
  dependency that is not in the scanned scope shows as "(no access)". Pass the
  board where it lives to resolve it. A read that fails is skipped and noted on
  stderr with --verbose.
  Plain output has one section each: Parent, Children, Dependencies, and Linked
  in description. Each card line is:
    <sequentialId>  <title>
  JSON output (--json): {card, parent, children:[...], dependencies:[...],
  descriptionLinks:[...], scannedBoard, childrenComplete}.
  "childrenComplete" is false when the scan read nothing or a read failed.
  parentCardId is the parent's cardId. A child is a card whose parentCardId is
  this card's cardId. GET /cards/{cardId} resolves a parent or dependency.

TEMPLATE COMMAND
  favro template                 Print the active skeleton to stdout.
  favro template builtin         Print the built-in default skeleton.
  favro template info            Show the active source, the built-in capture
                                 date, and the editable-copy path.
  favro template save [--force]  Save the active skeleton to
                                 ~/.favrocli/card-template.md to edit.
  favro template sync --board <BOARD> --yes
                                 Refresh the saved skeleton from a board. WRITES:
                                 it creates one temporary card, reads the applied
                                 template, then deletes the card. It resolves the
                                 board first; without --yes it prints the plan and
                                 exits 2 without writing. If the board has no
                                 default template, it keeps the skeleton (exit 1).

  A board with a default card template applies it over the API too, so a card
  created there is not empty. A board without one starts empty; use --template
  for that case. The active template is configurable: --template-file, then
  FAVRO_CARD_TEMPLATE_FILE, then ~/.favrocli/card-template.md, then the built-in.

CREATE COMMAND (writes to a shared board)
  favro create --board <BOARD> --name <TITLE> [--column <C>]
               [--template | --description <text> | --description-file <path>]
               [--template-file <path>] [--tag <name> ...] --yes [--json]

  --board must be a board (widget), not a collection. It resolves the board, the
  column and the description first. Without --yes it prints the plan ("Would
  create ...") and exits 2 without creating; a resolution error exits 1. Pass
  --yes to create.
  TEMPLATE COLLISION (measured 2026-09-19): if the board has a default card
  template, Favro applies it and IGNORES the description you pass at create.
  Hovedboard Bidrag does this: --template, --description and --description-file
  are DROPPED; the new card gets the board template, not your text. It is not
  doubled, it is discarded. So on such a board do not pass a description at
  create. To set your own text, create the card, then run
  "favro update <CARD> --description-file <path>": update REPLACES the description
  text, though the template's tasks and custom fields stay on the card.
  On a board with NO default template, create uses the description you pass, or
  --template for the skeleton. It prints the new card's sequentialId, cardId, URL.

UPDATE COMMAND (writes to a shared board)
  favro update <CARD> [--name <text>]
               [--template | --description <text> | --description-file <path>]
               [--template-file <path>] [--field "name=value" ...]
               [--assign <user> ...] [--unassign <user> ...]
               [--complete <user> ...] [--uncomplete <user> ...]
               [--tag <name> ...] [--untag <name> ...]
               [--column <name|id> [--board <name|id|url>]] --yes [--json]

  Changes the card name, its description, its custom fields, its assignees, its
  tags and/or its column. It resolves the card and every --field, --assign,
  --unassign, --complete, --uncomplete, --tag, --untag and --column before the
  write, so a wrong
  id, an unknown field, an ambiguous name, or a bad value changes nothing.
  Without --yes it prints the plan ("Would move ..." / "Would update ...") and
  exits 2 without writing; a resolution error exits 1. Pass --yes to apply.
  --field "<name>=<value>" sets a custom field. Repeat for several. Matching:
    - the field by name (case-insensitive) among the board's fields, or by id;
      a name that matches several fields is REFUSED with the ids (this board has
      three "Status" and several "Rating"); pass the id to disambiguate.
    - the value by type: Single select -> the value name; Multiple select ->
      comma-separated value names; Rating -> a number 0-5; Number -> a number;
      Members -> a user name or e-mail (comma-separate several); Tags -> tag
      names (comma-separated); Text/Date/Link -> the literal; Checkbox/Vote ->
      true or false. An unknown value lists the allowed ones and writes nothing.
    - an EMPTY value clears the field: --field "Business Priority=" removes the
      value (for members and tags it removes what is on the card).
  --assign "<user>" / --unassign "<user>" add or remove an assignee (the person
    on the card). The user is a name or an e-mail, matched case-insensitively;
    repeat either for several. This is the card's assignee, NOT the "Meldt av"
    custom field (set that with --field "Meldt av=...").
  --complete "<user>" / --uncomplete "<user>" mark an assignee's work done or not
    done (the checkmark on the avatar). The user must already be an assignee, so
    pass --assign in the same call when the user is new.
  --column "<name or id>" moves the card to a column on its board. The move needs
    the board, because a card has one instance per board. Without --board the
    tool uses the card's only board, and REFUSES if the card is on more than one
    (it lists the boards). --board <name|id|url> chooses the board. The column is
    matched by name (case-insensitive) or id; several matches are refused with
    the ids. The API move uses PUT /cards with columnId AND widgetCommonId.
  --tag "<name>" / --untag "<name>" add or remove a CARD TAG (the tags the board
    shows on the card, e.g. "\u{1F41B} Bug", "\u26A0\uFE0F Sak i prod"). Repeat for several. The
    name is matched against the organization's tags (GET /tags),
    case-insensitive; the emoji variation selector U+FE0F is ignored. A tag id
    works too. An unknown name is REFUSED with the tags that contain the text; a
    name that matches several tags is REFUSED with their ids. A tag the card
    already has (--tag) or does not have (--untag) is NOT an error: it is
    reported as unchanged ("Tag ... unchanged: already on the card"). If every
    tag is unchanged and nothing else changes, the plan says "Nothing to
    change." (still exit 2 without --yes; exit 0 with --yes and no write).
    After the write the tool reads the card back and exits 1 if the tags are not
    as planned. --json adds "tags": {"added":[{tagId,name}], "removed":[...],
    "unchanged":[{tagId,name,reason}]}. A card tag is NOT a Tags custom field
    (set that with --field). API (measured 2026-11-12): PUT /cards takes
    addTagIds/removeTagIds (the tool sends these) or addTags/removeTags (names);
    "tags" in a PUT is ignored (200, no change).
  "changed" lists what changed, e.g. ["name","field:Business Priority",
    "assign:Cristiano Sadun","tag:\u{1F41B} Bug","untag:Epic"].
  Find fields and values with "favro field list --board <BOARD>".

FIELD COMMAND (read only)
  favro field list --board <BOARD> [--json]

  List the custom fields in use on the board's cards. For each field it prints
  the name, the type (Single select, Rating, Members, Tags, ...), how many cards
  use it, and the field id. For a select field it also prints each value with its
  id. Custom fields are org-level and Favro hides an empty field, so the list is
  built by scanning the board's cards; a field with no value anywhere will not
  appear. Duplicate names are real: this board has three "Status" and two
  "Rating" fields, each with a different id.
  Plain output: one line per field
    <name> | <type> | used <N> | id <customFieldId>
  and, for a select, an indented line of "<value>=<customFieldItemId>" pairs.
  JSON output (--json): an array of {customFieldId, name, type, enabled,
  usedOnCards, items:[{customFieldItemId, name}]}.

DEPEND COMMAND (writes to a shared board)
  favro depend <CARD> --on <OTHER> [--before|--after] --yes [--json]
  favro depend <CARD> --remove <OTHER> --yes [--json]

  Make CARD depend on OTHER, or remove that. Both CARD and OTHER are a sequential
  id, a number or a card URL. It resolves both cards first. Without --yes it
  prints the plan and exits 2 without writing; a resolution error exits 1.
  Direction: --after (default) means CARD depends on OTHER (CARD is after OTHER);
  --before means CARD comes before OTHER. The read side is "favro links <CARD>",
  which lists dependencies as "this card is before/after". In the API, isBefore
  describes the OTHER card: isBefore=true means the other card comes before this
  card (so this card is after). --after stores isBefore=true; --before false.
  The API move is PUT /cards/{cardId} with addDependencies ({cardId, isBefore})
  or removeDependencies ([cardId]), using each card's BOARD placement cardId (a
  card can have several instances; a non-board one is ignored). If --on is given
  and a dependency to OTHER already exists in the other direction, it CHANGES the
  direction: the API ignores addDependencies for a pair that already has a
  dependency, so the tool removes it first, then adds the new direction. After the
  write it re-reads the card and FAILS (exit 1) if the dependency is not there, or
  for --on if its direction did not change, because the API can accept a request
  and silently ignore it. It changes nothing else.
  JSON output: {applied, card, other, action, isBefore}.

DELETE COMMAND (writes to a shared board)
  favro delete <CARD> [--board <name|id|url> | --all-boards] --yes [--json]

  Delete a card. CARD is a sequential id, a number or a card URL. It resolves the
  card first; without --yes it prints the plan and exits 2 without deleting, and a
  resolution error exits 1. By default it deletes ONE board placement: if the card
  is on one board it is then gone; if it is on several boards it refuses and lists
  them, so use --board to pick one, or --all-boards to delete every placement.
  The deleted card goes to the Favro Recycle Bin and is restorable for 60 days in
  the web UI (avatar menu > Recycle bin); the API has no restore endpoint. The API
  move is DELETE /cards/{cardId} with no query (the everywhere=true form returns
  403 for a personal token here). After the write it re-reads the card and FAILS
  (exit 1) if it is still there, because the API can accept a request and silently
  ignore it. It changes nothing else.
  JSON output: {applied, card, cardCommonId, scope, boards}.

MINE COMMAND (read only)
  favro mine [--board <B>]... [--pin <CARD>]... [--prev <file>] [--out <file>]
             [--key-prefix <text>]

  Print one JSON snapshot of every card that the user takes part in. A card is
  in the set when the user is an assignee, created it, is in a members custom
  field, is mentioned ("@<name>") in the description or a comment, or wrote a
  comment. A card from --prev stays in the set until it was archived in two
  snapshots in a row. --pin adds a card always.
  --board   Boards to scan (repeat). Omitted: the boards from --prev plus the
            boards that hold the user's todo-list cards.
  --prev    The previous snapshot. Comments are read only for cards in the set
            and for active cards whose comment count changed, so a run with
            --prev costs fewer API calls. Pass the whole previous output back.
            A missing file counts as no previous snapshot.
  --out     Write the snapshot to this file (atomic) instead of stdout.
  --key-prefix  Text before the sequential id in "key", for example "NAV-".
            Omitted: FAVRO_KEY_PREFIX, then the stored "key-prefix" config
            value, else none.
  JSON: {version, provider, me:{id,name}, takenAt, cards:[{id, key, title, url,
  why:[...], fields:{<name>: <text>}, comments:[{id, author, authorId, mine,
  created, lastUpdated, text, mentionsMe}]}], scan:{boards, numComments}}.
  "why" values: assignee, created, mentioned, commented, member-field:<name>,
  pinned, previous. "fields" is a flat map of readable text (Board, Column,
  Archived, Members, Tags, Tasks, Dependencies, Attachments, Start, Due, every
  custom field, Description), so two snapshots compare without Favro knowledge.

COMMENTS COMMAND (read only)
  favro comments <CARD> [--json]

  List the comments on a card, grouped into threads. Threads are ordered by the
  first comment's date; inside a thread the replies follow the root in date
  order. Plain output per comment: "[<commentId>] <author> - <ISO date>" then the
  text; a reply is indented and marked "(reply to <rootCommentId>)". JSON output
  (--json): an array of {commentId, threadId, replyTo, author, userId, created,
  lastUpdated, comment, attachments}. replyTo is the root comment's id for a
  reply, or null for the first comment of a thread. Use it to get a commentId for
  "comment --reply".

COMMENT COMMAND (writes to a shared board)
  favro comment <CARD> --body <text> [--reply <commentId>] --yes [--json]
  favro comment <CARD> --body-file <path> --yes [--json]

  WARNING (measured 2026-11-12): on a card with a description, every comment
  posted through the API also adds a block "<user> started a comment thread via
  API on <date>" at the top of the description. A web comment does not. Headers
  do not change it; there is no API to remove it. It clutters the card, so post
  one comment, not many small ones. The user removes a block in the web
  interface (delete icon, or select several and Backspace); the comment stays.

  CARD      A sequential id or a full Favro card URL.
  --body / --body-file   The comment text. Give exactly one.
  --reply <commentId>    Post a threaded reply, the same as "Reply" in the Favro
            web interface. The tool reads the parent comment's threadId and posts
            the new comment in that thread (measured 2026-12-09: POST /comments
            with a threadId makes a real thread). Reply to any comment in a thread
            and the reply lands in that thread. Get the id with "favro comments
            <CARD>". A wrong id fails before any write.
  --yes     Applies the post. It resolves the card (and the --reply parent)
            first. Without --yes it prints the plan ("Would post ...") and exits
            2 without posting; a resolution error exits 1.
  MENTIONS: write the person's name with @ inside square brackets, as Favro shows
  it (for example "[@Tonje Sunde]"). A plain "@Tonje Sunde" without brackets stays
  plain text and is not a mention (measured 2026-11-09). The name must match a
  member of the workspace.
  LINKS: put each URL on its own line, after a blank line. A URL at the end of a
  sentence did not show as a link. Read the comment back with
  "favro comments <CARD> --json" to check the mention and the links.
  It adds one comment and changes nothing else. It prints the new commentId and
  the card URL, or a JSON object with commentId, repliedTo, cardCommonId,
  created, cardUrl.
  Do not post a comment unless the user asked for that exact comment.

OUTPUT LAYOUT
  <DIR>/<CARD_ID>/card.md          The card as Markdown. Read this file.
  <DIR>/<CARD_ID>/card.raw.json    The raw API response. Read it only if
                                   card.md is missing something.
  <DIR>/<CARD_ID>/assets/<file>    Every image and attachment, already on disk.

STRUCTURE OF card.md
  1. YAML front matter: title, sequentialId, cardId, cardCommonId,
     organizationId, url (the card in the web app), startDate, dueDate,
     archived, tags, assignees, ratings, commentCount, attachmentCount,
     exportedAt.
  2. "# <CARD_ID> <title>"
  3. "## Board placement"  table of board, column, archived.
  4. "## Card data"        table of tags, assignees, dates, time on board.
  5. "## Custom fields"    table of field name, type, value. Rating fields
                           read as "4 / 5".
  6. "## Description"      the card description, verbatim Markdown.
  7. "## Tasks"            tasklists as "- [x]" check boxes.
  8. "## Attachments"      links to files in assets/.
  9. "## Comments"         one "### Comment N - <author> - <ISO date>" per
                           comment, in date order, with its attachments.
 10. "## Download problems" appears only when a file failed to download.

IMAGES
  Every image link in card.md is a relative path such as
  "assets/diagram-c213c4ba.png". The file is already on disk. Read it from
  disk. Never request the original URL: Favro signs it and it expires.

EXIT CODES
  0  every card was exported
  1  a card was not found, or authentication failed, or the run errored
  2  the command was not recognised

STREAMS
  stdout  progress lines, or the JSON result with --json
  stderr  warnings and errors

JSON RESULT (with --json)
  {"outputDir":"...","cards":[{"cardId":"NAV-30603","status":"ok",
   "title":"...","url":"<card web URL or null>","markdown":"<absolute path>",
   "raw":"<absolute path>","assetDir":"...","assets":4,"comments":3}],
   "failed":0}
  A failed card has "status":"not-found" and no paths.

AUTHENTICATION
  The tool reads stored credentials first, so normally no flag is needed.
  Check with: favro whoami
  If that fails, the user must run "favro login". Do not invent a token.
  Never print the token and never pass it on a command line if a file exists:
  use --token-file <path>.

LIMITS
  The token carries the user's Favro permissions. A card the user cannot open
  in Favro is not readable here and returns "not-found".
`;
var FLAGS = /* @__PURE__ */ new Set(["verbose", "help", "version", "json", "llm", "yes", "template", "force", "before", "after", "allBoards"]);
var asArray = (value) => value === void 0 ? [] : Array.isArray(value) ? value : [value];
function toCamelCase(name) {
  return name.replace(/-([a-z])/g, (_, letter) => letter.toUpperCase());
}
function parseArguments(argv) {
  const positional = [];
  const options = {};
  for (let index = 0; index < argv.length; index++) {
    const item = argv[index];
    if (item === "--") {
      positional.push(...argv.slice(index + 1));
      break;
    }
    if (item.startsWith("--")) {
      const [rawName, inlineValue] = item.slice(2).split(/=(.*)/s);
      const name = toCamelCase(rawName);
      let value;
      if (inlineValue !== void 0) value = inlineValue;
      else if (FLAGS.has(name)) value = true;
      else value = argv[++index];
      if (Object.prototype.hasOwnProperty.call(options, name)) {
        options[name] = [...asArray(options[name]), value];
      } else {
        options[name] = value;
      }
    } else if (item === "-h") {
      options.help = true;
    } else if (item === "-v") {
      options.verbose = true;
    } else {
      positional.push(item);
    }
  }
  return { positional, options };
}
function ask(question, { hidden = false } = {}) {
  return new Promise((resolve) => {
    const rl = import_node_readline.default.createInterface({ input: process.stdin, output: process.stdout, terminal: true });
    if (hidden) {
      rl._writeToOutput = function writeToOutput(text) {
        if (text.includes(question)) rl.output.write(question);
      };
    }
    rl.question(question, (answer) => {
      if (hidden) rl.output.write("\n");
      rl.close();
      resolve(answer.trim());
    });
  });
}
async function makeApi(options) {
  const credentials = await loadCredentials(options);
  return {
    api: new FavroApi({
      email: credentials.email,
      token: credentials.token,
      organizationId: credentials.organizationId,
      baseUrl: credentials.baseUrl,
      webUrl: credentials.webUrl,
      verbose: Boolean(options.verbose)
    }),
    credentials
  };
}
async function commandLogin(options) {
  const fromOptions = resolveEmail(options);
  const email = fromOptions ? fromOptions.value : await ask("Favro user email: ");
  if (!email) throw new Error("The email address is required.");
  const secret = await resolveSecret(options);
  let token = secret?.value;
  if (!token) {
    process.stdout.write('Create the token in Favro under "My profile" > "API tokens".\n');
    token = await ask("Favro API token (hidden): ", { hidden: true });
  }
  if (!token) throw new Error("The API token or password is required.");
  const baseUrl = resolveBaseUrl(options);
  const api = new FavroApi({ email, token, baseUrl, verbose: Boolean(options.verbose) });
  process.stdout.write(`Checking the credentials against ${baseUrl}...
`);
  const organizations = await api.organizations();
  if (organizations.length === 0) {
    throw new Error("The credentials work, but no organization is shared with this user.");
  }
  let organizationId = resolveOrganizationId(options);
  if (!organizationId) {
    if (organizations.length === 1) {
      organizationId = organizations[0].organizationId;
      process.stdout.write(`Using the only organization: ${organizations[0].name}
`);
    } else {
      process.stdout.write("\nAvailable organizations:\n");
      organizations.forEach((organization, index) => {
        process.stdout.write(`  ${index + 1}. ${organization.name}  (${organization.organizationId})
`);
      });
      const choice = await ask("Select a number, or paste an organizationId: ");
      const asNumber = Number(choice);
      organizationId = Number.isInteger(asNumber) && organizations[asNumber - 1] ? organizations[asNumber - 1].organizationId : choice;
    }
  }
  const webUrl = resolveWebUrl(options);
  const file = await saveCredentials({ email, token, organizationId, baseUrl, webUrl });
  process.stdout.write(`
Login complete. Credentials saved to ${file}
`);
  process.stdout.write(`Organization: ${organizationId}
`);
  if (baseUrl !== DEFAULT_BASE_URL) process.stdout.write(`Favro API location: ${baseUrl}
`);
  if (webUrl !== DEFAULT_WEB_URL) process.stdout.write(`Favro web location: ${webUrl}
`);
  process.stdout.write(
    "The token is stored base64 encoded, not encrypted. The file sits in your\nuser profile, so your Windows account permissions protect it. Keep the\nfile private. Revoke the token in Favro if it leaks.\n"
  );
}
async function commandLogout() {
  const removed = await deleteCredentials();
  process.stdout.write(
    removed ? `Credentials removed from ${credentialsPath()}
` : "No stored credentials found.\n"
  );
  process.stdout.write("Remember to revoke the token in Favro if it is no longer needed.\n");
}
async function commandWhoami(options) {
  const { api, credentials } = await makeApi(options);
  const organizations = await api.organizations();
  const current = organizations.find((item) => item.organizationId === credentials.organizationId);
  process.stdout.write(`Email:          ${credentials.email}  (from ${credentials.emailSource})
`);
  process.stdout.write(`Token:          from ${credentials.tokenSource}
`);
  process.stdout.write(
    `Organization:   ${current ? current.name + " (" + current.organizationId + ")" : credentials.organizationId || "not set"}
`
  );
  process.stdout.write(`Favro API:      ${credentials.baseUrl}
`);
  process.stdout.write(`Favro web:      ${credentials.webUrl}
`);
  process.stdout.write(`Config file:    ${credentialsPath()}
`);
  if (credentials.organizationId) {
    const users = await api.users();
    const me = users.find((user) => user.email?.toLowerCase() === credentials.email.toLowerCase());
    if (me) {
      process.stdout.write(`Favro user:   ${me.name} (${me.userId})
`);
      process.stdout.write(`Role:         ${me.organizationRole}
`);
    }
  }
  if (api.lastRateLimit) {
    const rate = api.lastRateLimit;
    process.stdout.write(`Rate limit:   ${rate.remaining} of ${rate.limit} left, resets ${rate.reset}
`);
  }
}
async function commandField(args, options) {
  const action = args[0] || "list";
  if (action !== "list") {
    throw new Error(`Unknown field action: ${action}. Use "favro field list".`);
  }
  if (!options.board) throw new Error("Give --board <name, id or URL>.");
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const { board, fields } = await listBoardFields({ api, board: options.board });
  process.stderr.write(`${fields.length} custom field(s) in use on ${board.name}.
`);
  if (options.json) {
    process.stdout.write(JSON.stringify(fields, null, 2) + "\n");
    return;
  }
  for (const field of fields) {
    process.stdout.write(
      `${field.name} | ${field.type} | used ${field.usedOnCards} | id ${field.customFieldId}
`
    );
    if (field.items.length) {
      process.stdout.write("    " + field.items.map((i) => `${i.name}=${i.customFieldItemId}`).join("  ") + "\n");
    }
  }
}
async function commandConfig(args, options) {
  const action = args[0];
  if (!action || action === "show") {
    const config = await readPublicConfig();
    process.stdout.write(`Config directory: ${configDir()}
`);
    process.stdout.write(`Config file:      ${credentialsPath()}
`);
    if (!config) {
      process.stdout.write('Status:           no stored credentials. Run "favro login".\n');
      return;
    }
    process.stdout.write(`Email:            ${config.email || "not set"}
`);
    process.stdout.write(`Organization:     ${config.organizationId || "not set"}
`);
    process.stdout.write(`Favro API:        ${config.baseUrl}
`);
    process.stdout.write(`Favro web:        ${config.webUrl}
`);
    process.stdout.write(`Key prefix:       ${config.keyPrefix || "(none)"}
`);
    process.stdout.write(`Token storage:    ${config.storage}
`);
    return;
  }
  if (action === "set") {
    const key = args[1];
    const value = args[2];
    if (!key || value === void 0) {
      throw new Error("Usage: favro config set <base-url|web-url|org|email|key-prefix> <value>");
    }
    const keyMap = {
      "base-url": "baseUrl",
      baseurl: "baseUrl",
      "web-url": "webUrl",
      weburl: "webUrl",
      org: "organizationId",
      email: "email",
      "key-prefix": "keyPrefix",
      keyprefix: "keyPrefix"
    };
    const field = keyMap[key.toLowerCase()];
    if (!field) throw new Error(`Unknown config key: ${key}. Use base-url, web-url, org, email or key-prefix.`);
    const { file } = await updateConfig({ [field]: value });
    process.stdout.write(`Set ${key} = ${value}
Saved to ${file}
`);
    return;
  }
  if (action === "path") {
    process.stdout.write(credentialsPath() + "\n");
    return;
  }
  throw new Error(`Unknown config action: ${action}. Use show, set or path.`);
}
async function commandOrgs(options) {
  const { api } = await makeApi(options);
  for (const organization of await api.organizations()) {
    process.stdout.write(`${organization.organizationId}  ${organization.name}
`);
  }
}
async function commandList(options) {
  const asJson = Boolean(options.json);
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const { board, rows } = await listCards({ api, options });
  process.stderr.write(`${rows.length} card(s) on ${board.name} (${board.kind}).
`);
  if (asJson) {
    process.stdout.write(JSON.stringify(rows, null, 2) + "\n");
    return;
  }
  const width = rows.length ? Math.max(...rows.map((row) => String(row.sequentialId).length)) : 4;
  for (const row of rows) {
    const seq = String(row.sequentialId).padStart(width);
    const tags = row.tags.length ? row.tags.join(", ") : "-";
    const assignees = row.assignees.length ? row.assignees.join(", ") : "-";
    process.stdout.write(`${seq} | ${row.column} | ${tags} | ${assignees} | ${row.title}
`);
  }
}
function extractCardId(argument) {
  const text = String(argument).trim();
  if (/^[A-Za-z]+-\d+$/.test(text) || /^\d+$/.test(text)) return text;
  if (/https?:\/\//i.test(text) || /favro\.com/i.test(text) || text.includes("card=")) {
    try {
      const fromParam = new URL(text).searchParams.get("card");
      if (fromParam) return fromParam;
    } catch {
      const inQuery = text.match(/[?&]card=([^&\s]+)/);
      if (inQuery) return decodeURIComponent(inQuery[1]);
    }
    const pattern = text.match(/([A-Za-z]+-\d+)/);
    if (pattern) return pattern[1];
  }
  return text;
}
async function commandCard(cardArgs, options) {
  if (cardArgs.length === 0) throw new Error("Give at least one card id or URL, for example NAV-30603.");
  const cardIds = cardArgs.map(extractCardId);
  const asJson = Boolean(options.json);
  const say = (text) => {
    if (!asJson) process.stdout.write(text);
  };
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro orgs", then "favro login --org <id>".');
  }
  const usingDefault = !options.out;
  const outputDir = import_node_path4.default.resolve(options.out || import_node_path4.default.join(configDir(), "cards"));
  await import_node_fs4.promises.mkdir(outputDir, { recursive: true, mode: 448 });
  if (process.platform !== "win32") await import_node_fs4.promises.chmod(outputDir, 448);
  if (usingDefault && !options.json) {
    process.stdout.write(`Writing to ${outputDir} (protected by your user profile).
`);
  }
  const lookup = await buildLookup(api, { verbose: Boolean(options.verbose) });
  const results = [];
  for (const cardId of cardIds) {
    say(`Reading ${cardId}...
`);
    try {
      const cards = await api.cardsBySequentialId(cardId);
      if (cards.length === 0) {
        process.stderr.write(`Not found: ${cardId}. Check the id and your access to the board.
`);
        results.push({ cardId, status: "not-found" });
        continue;
      }
      const result = await exportCard({
        api,
        lookup,
        cards,
        label: cardId,
        outputDir,
        verbose: Boolean(options.verbose)
      });
      results.push({
        cardId,
        status: "ok",
        title: cards[0].name,
        url: result.cardUrl || null,
        markdown: result.markdownPath,
        raw: result.rawPath,
        assetDir: import_node_path4.default.join(result.cardDir, "assets"),
        assets: result.assetCount,
        failedAssets: result.failedAssets,
        comments: result.commentCount
      });
      say(`  Written: ${result.markdownPath}
`);
      say(
        `  ${result.commentCount} comment(s), ${result.assetCount} file(s) downloaded` + (result.failedAssets ? `, ${result.failedAssets} failed` : "") + "\n"
      );
    } catch (error) {
      const status = error instanceof FavroError && error.status === 403 ? "forbidden" : "error";
      process.stderr.write(`Skipped ${cardId}: ${error.message.split("\n")[0]}
`);
      results.push({ cardId, status, error: error.message.split("\n")[0] });
    }
  }
  const failed = results.filter((item) => item.status !== "ok").length;
  if (asJson) {
    process.stdout.write(JSON.stringify({ outputDir, cards: results, failed }, null, 2) + "\n");
  }
  if (failed > 0) process.exitCode = 1;
}
async function commandLinks(args, options) {
  const cardArg = args[0];
  if (!cardArg) throw new Error("Give a card id or URL: favro links <CARD>");
  const cardId = extractCardId(cardArg);
  const asJson = Boolean(options.json);
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const result = await cardLinks({
    api,
    cardId,
    board: options.board || null,
    verbose: Boolean(options.verbose)
  });
  if (asJson) {
    process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    return;
  }
  const line = (card) => {
    if (card.unreadable) return `  ${card.cardCommonId} (no access)`;
    const archived = card.archived ? " [archived]" : "";
    return `  ${card.sequentialId}  ${card.title}${archived}`;
  };
  process.stdout.write(`Card ${cardId}  ${result.card.title}

`);
  process.stdout.write("Parent:\n");
  process.stdout.write((result.parent ? line(result.parent) : "  (none)") + "\n\n");
  const childHeader = result.childrenComplete ? `Children (${result.children.length}):` : `Children (${result.children.length}, board scan incomplete):`;
  process.stdout.write(childHeader + "\n");
  process.stdout.write((result.children.length ? result.children.map(line).join("\n") : "  (none)") + "\n\n");
  process.stdout.write(`Dependencies (${result.dependencies.length}):
`);
  process.stdout.write(
    (result.dependencies.length ? result.dependencies.map((d) => `  ${d.direction}: ${line(d).trim()}`).join("\n") : "  (none)") + "\n\n"
  );
  process.stdout.write(`Linked in description (${result.descriptionLinks.length}):
`);
  process.stdout.write(
    (result.descriptionLinks.length ? result.descriptionLinks.map(line).join("\n") : "  (none)") + "\n"
  );
}
function customTemplatePath() {
  return import_node_path4.default.join(configDir(), "card-template.md");
}
async function resolveTemplate(options = {}) {
  if (options.templateFile) return { text: await import_node_fs4.promises.readFile(options.templateFile, "utf8"), source: options.templateFile };
  if (process.env.FAVRO_CARD_TEMPLATE_FILE) {
    return { text: await import_node_fs4.promises.readFile(process.env.FAVRO_CARD_TEMPLATE_FILE, "utf8"), source: "FAVRO_CARD_TEMPLATE_FILE" };
  }
  try {
    const text = await import_node_fs4.promises.readFile(customTemplatePath(), "utf8");
    return { text, source: customTemplatePath() };
  } catch (error) {
    if (error.code !== "ENOENT") throw error;
  }
  return { text: CARD_TEMPLATE, source: "built-in default" };
}
async function resolveDescription(options) {
  const hasTemplate = Boolean(options.template || options.templateFile);
  const sources = [hasTemplate, options.description !== void 0, Boolean(options.descriptionFile)].filter(
    Boolean
  ).length;
  if (sources > 1) {
    throw new Error("Use only one of --template, --description, --description-file.");
  }
  if (hasTemplate) return (await resolveTemplate(options)).text;
  if (options.description !== void 0) return String(options.description);
  if (options.descriptionFile) return await import_node_fs4.promises.readFile(options.descriptionFile, "utf8");
  return void 0;
}
async function resolveColumnId(api, widgetCommonId, name) {
  const columns = await api.columns(widgetCommonId);
  const lower = String(name).toLowerCase();
  let hits = columns.filter((c) => String(c.name).toLowerCase() === lower);
  if (hits.length === 0) hits = columns.filter((c) => String(c.name).toLowerCase().includes(lower));
  if (hits.length === 1) return hits[0].columnId;
  if (hits.length === 0) {
    throw new Error(`No column matches "${name}". Columns: ${columns.map((c) => c.name).join(", ")}.`);
  }
  throw new Error(`Several columns match "${name}": ${hits.map((c) => c.name).join(", ")}.`);
}
function cardUrlFrom(webUrl, organizationId, collectionId, sequentialId) {
  if (!collectionId) return null;
  const base = (webUrl || "https://favro.com").replace(/\/+$/, "");
  return `${base}/organization/${organizationId}/${collectionId}?card=${encodeURIComponent(sequentialId)}`;
}
async function fileExists(file) {
  try {
    await import_node_fs4.promises.access(file);
    return true;
  } catch {
    return false;
  }
}
async function commandTemplate(args, options) {
  const action = args[0] || "show";
  if (action === "builtin") {
    process.stdout.write(CARD_TEMPLATE + "\n");
    return;
  }
  if (action === "info") {
    const resolved2 = await resolveTemplate(options);
    const file = customTemplatePath();
    process.stdout.write(`Active template source: ${resolved2.source}
`);
    process.stdout.write(`Active template length: ${resolved2.text.length} chars
`);
    process.stdout.write(`Built-in captured:      ${CARD_TEMPLATE_CAPTURED} from ${CARD_TEMPLATE_SOURCE}
`);
    process.stdout.write(`Built-in length:        ${CARD_TEMPLATE.length} chars
`);
    process.stdout.write(`Editable copy:          ${file} (${await fileExists(file) ? "present" : "not saved"})
`);
    return;
  }
  if (action === "save") {
    const resolved2 = await resolveTemplate(options);
    const file = customTemplatePath();
    if (await fileExists(file) && !options.force) {
      process.stderr.write(`${file} exists. Re-run "favro template save --force" to overwrite it.
`);
      process.exitCode = 2;
      return;
    }
    await import_node_fs4.promises.mkdir(configDir(), { recursive: true, mode: 448 });
    await import_node_fs4.promises.writeFile(file, resolved2.text, { mode: 384 });
    process.stdout.write(`Saved the template to ${file}
`);
    process.stdout.write('Edit that file to change what "--template" emits.\n');
    return;
  }
  if (action === "sync") {
    await commandTemplateSync(options);
    return;
  }
  if (action !== "show") {
    throw new Error(
      `Unknown template action: ${action}. Use show, builtin, info, save or sync.`
    );
  }
  const resolved = await resolveTemplate(options);
  process.stderr.write(`template source: ${resolved.source}
`);
  process.stdout.write(resolved.text + "\n");
}
async function commandTemplateSync(options) {
  if (!options.board) throw new Error("Give --board <name, id or URL> to sync the template from.");
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const board = await resolveBoard(api, options.board);
  if (board.kind !== "widget") {
    throw new Error(`--board must be a board, not a collection. "${board.name}" is a collection.`);
  }
  if (!options.yes) {
    if (options.json) {
      process.stdout.write(JSON.stringify({ applied: false, board: board.name }, null, 2) + "\n");
    } else {
      process.stdout.write(
        `Would sync the template from ${board.name} by creating and deleting one probe card.
Re-run with --yes to apply.
`
      );
    }
    process.exitCode = 2;
    return;
  }
  const probeName = "favrocli template sync - slett meg";
  let created = null;
  let description = "";
  try {
    created = await api.createCard({ name: probeName, widgetCommonId: board.id, descriptionFormat: "markdown" });
    if (!created?.cardId) throw new Error("No cardId returned; aborting.");
    const read = await api.request("/cards/" + created.cardId, { query: { descriptionFormat: "markdown" } });
    if (read.cardId !== created.cardId || read.cardCommonId !== created.cardCommonId || read.name !== probeName) {
      throw new Error("SAFETY: the read card does not match the created one.");
    }
    description = read.detailedDescription || "";
  } finally {
    if (created?.cardId) {
      try {
        await api.request("/cards/" + created.cardId, { method: "DELETE", query: { everywhere: true } });
      } catch (error) {
        process.stderr.write(
          `WARNING: could not delete the probe card. Delete it by hand: cardId ${created.cardId} seq ${created.sequentialId} (HTTP ${error.status}).
`
        );
      }
    }
  }
  if (!description.trim()) {
    process.stderr.write(
      `The board "${board.name}" has no default card template. Nothing to sync.
Kept the existing template. Use --template only where a board has no default.
`
    );
    process.exitCode = 1;
    return;
  }
  const file = customTemplatePath();
  await import_node_fs4.promises.mkdir(configDir(), { recursive: true, mode: 448 });
  await import_node_fs4.promises.writeFile(file, description, { mode: 384 });
  process.stdout.write(`Synced the template from ${board.name} (${description.length} chars).
`);
  process.stdout.write(`Saved to ${file}. "--template" now uses it.
`);
}
async function commandCreate(options) {
  if (!options.board) throw new Error("Give --board <name, id or URL>.");
  const name = options.name || options.title;
  if (!name) throw new Error("Give --name <text> for the card title.");
  const description = await resolveDescription(options);
  const tags = asArray(options.tag);
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const board = await resolveBoard(api, options.board);
  if (board.kind !== "widget") {
    throw new Error(
      `--board must be a board, not a collection. "${board.name}" is a collection. Pass a board name, a widget id, or a board URL of a single board.`
    );
  }
  const widgetCommonId = board.id;
  const body = { name, widgetCommonId, descriptionFormat: "markdown" };
  let columnName = null;
  if (options.column) {
    body.columnId = await resolveColumnId(api, widgetCommonId, options.column);
    const columns = await api.columns(widgetCommonId).catch(() => []);
    columnName = columns.find((c) => c.columnId === body.columnId)?.name || options.column;
  }
  if (description !== void 0) body.detailedDescription = description;
  if (tags.length) body.tags = tags;
  if (!options.yes) {
    if (options.json) {
      process.stdout.write(
        JSON.stringify(
          { applied: false, board: board.name, name, column: columnName, tags: tags.length ? tags : void 0 },
          null,
          2
        ) + "\n"
      );
    } else {
      const where = columnName ? ` in column "${columnName}"` : "";
      const withTags = tags.length ? ` with tags ${tags.join(", ")}` : "";
      process.stdout.write(`Would create a card "${name}" on ${board.name}${where}${withTags}.
`);
      process.stdout.write("Re-run with --yes to apply.\n");
    }
    process.exitCode = 2;
    return;
  }
  const created = await api.createCard(body);
  const widget = await api.widget(widgetCommonId).catch(() => null);
  const collectionId = widget?.collectionIds?.[0] || null;
  const url = cardUrlFrom(credentials.webUrl, created.organizationId, collectionId, created.sequentialId);
  const result = {
    applied: true,
    sequentialId: created.sequentialId,
    cardId: created.cardId,
    cardCommonId: created.cardCommonId,
    board: board.name,
    url
  };
  if (options.json) {
    process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    return;
  }
  process.stdout.write(`Created card ${created.sequentialId} on ${board.name}.
`);
  process.stdout.write(`cardId: ${created.cardId}
`);
  process.stdout.write(`card:   ${url || "(no link)"}
`);
}
async function commandUpdate(args, options) {
  const cardArg = args[0];
  if (!cardArg) throw new Error("Give a card: favro update <CARD> [--name ...] [--template] --yes");
  const cardId = extractCardId(cardArg);
  const name = options.name || options.title;
  const description = await resolveDescription(options);
  const fieldArgs = asArray(options.field);
  const assignTokens = asArray(options.assign);
  const unassignTokens = asArray(options.unassign);
  const completeTokens = asArray(options.complete);
  const uncompleteTokens = asArray(options.uncomplete);
  const moveColumn = options.column;
  const tagTokens = asArray(options.tag);
  const untagTokens = asArray(options.untag);
  if (!name && description === void 0 && fieldArgs.length === 0 && assignTokens.length === 0 && unassignTokens.length === 0 && completeTokens.length === 0 && uncompleteTokens.length === 0 && tagTokens.length === 0 && untagTokens.length === 0 && !moveColumn) {
    throw new Error(
      "Nothing to update. Give --name, --description, --description-file, --template, --field, --assign, --unassign, --complete, --uncomplete, --tag, --untag, or --column."
    );
  }
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const cards = await api.cardsBySequentialId(cardId);
  if (cards.length === 0) {
    throw new Error(`Card not found: ${cardId}. The tool did not change anything.`);
  }
  const card = cards[0];
  const body = {};
  const changed = [];
  if (name) {
    body.name = name;
    changed.push("name");
  }
  if (description !== void 0) {
    body.detailedDescription = description;
    body.descriptionFormat = "markdown";
    changed.push("detailedDescription");
  }
  if (fieldArgs.length > 0) {
    const boardFields = await fieldsForCard(api, cards);
    const currentByField = /* @__PURE__ */ new Map();
    for (const entry of cards.flatMap((x) => x.customFields || [])) {
      if (!currentByField.has(entry.customFieldId)) currentByField.set(entry.customFieldId, entry);
    }
    const entries = [];
    for (const arg of fieldArgs) {
      const eq = String(arg).indexOf("=");
      if (eq < 0) throw new Error(`--field must be "name=value" (use "name=" to clear), got "${arg}".`);
      const fieldName = String(arg).slice(0, eq).trim();
      const rawValue = String(arg).slice(eq + 1);
      const def = resolveField(fieldName, boardFields);
      const current = currentByField.get(def.customFieldId) || null;
      entries.push(await buildCustomFieldEntry({ def, rawValue, api, current }));
      changed.push("field:" + def.name + (rawValue.trim() === "" ? " (cleared)" : ""));
    }
    body.customFields = entries;
  }
  if (assignTokens.length > 0 || unassignTokens.length > 0 || completeTokens.length > 0 || uncompleteTokens.length > 0) {
    const users = await api.users();
    if (assignTokens.length > 0) {
      body.addAssignmentIds = assignTokens.map((token) => {
        const id = resolveUserId(users, token);
        changed.push("assign:" + token);
        return id;
      });
    }
    if (unassignTokens.length > 0) {
      body.removeAssignmentIds = unassignTokens.map((token) => {
        const id = resolveUserId(users, token);
        changed.push("unassign:" + token);
        return id;
      });
    }
    const completions = [];
    for (const token of completeTokens) {
      completions.push({ userId: resolveUserId(users, token), completed: true });
      changed.push("complete:" + token);
    }
    for (const token of uncompleteTokens) {
      completions.push({ userId: resolveUserId(users, token), completed: false });
      changed.push("uncomplete:" + token);
    }
    if (completions.length) body.completeAssignments = completions;
  }
  let targetCardId = card.cardId;
  let move = null;
  if (moveColumn) {
    const widgetEntities = cards.filter((e) => e.widgetCommonId);
    let widgetId;
    let boardName;
    if (options.board) {
      const resolved = await resolveBoard(api, options.board);
      if (resolved.kind !== "widget") {
        throw new Error(`--board must be a board, not a collection. "${resolved.name}" is a collection.`);
      }
      widgetId = resolved.id;
      boardName = resolved.name;
    } else {
      const widgetIds = [...new Set(widgetEntities.map((e) => e.widgetCommonId))];
      if (widgetIds.length === 0) {
        throw new Error(`Card ${cardId} is not on a board, so it cannot move to a column.`);
      }
      if (widgetIds.length > 1) {
        const names = [];
        for (const id of widgetIds) {
          const widget2 = await api.widget(id).catch(() => null);
          names.push(widget2?.name || id);
        }
        throw new Error(
          `Card ${cardId} is on several boards. Use --board to choose: ${names.join(", ")}.`
        );
      }
      widgetId = widgetIds[0];
      const widget = await api.widget(widgetId).catch(() => null);
      boardName = widget?.name || widgetId;
    }
    const entity = widgetEntities.find((e) => e.widgetCommonId === widgetId);
    if (!entity) {
      throw new Error(`Card ${cardId} is not on board "${boardName || widgetId}", so it cannot move there.`);
    }
    const columns = await api.columns(widgetId);
    const byId = columns.filter((c) => c.columnId === moveColumn);
    const byName = columns.filter((c) => String(c.name).toLowerCase() === String(moveColumn).toLowerCase());
    let targetColumn;
    if (byId.length === 1) {
      targetColumn = byId[0];
    } else if (byName.length === 1) {
      targetColumn = byName[0];
    } else if (byName.length > 1) {
      throw new Error(
        `Several columns match "${moveColumn}": ${byName.map((c) => `${c.name} (id=${c.columnId})`).join(", ")}. Use the id.`
      );
    } else {
      throw new Error(
        `No column "${moveColumn}" on the board. Columns: ${columns.map((c) => c.name).join(", ")}.`
      );
    }
    const fromName = columns.find((c) => c.columnId === entity.columnId)?.name || entity.columnId || "(none)";
    body.columnId = targetColumn.columnId;
    body.widgetCommonId = widgetId;
    targetCardId = entity.cardId;
    move = { board: boardName || widgetId, from: fromName, to: targetColumn.name };
    changed.push(`column:${fromName} -> ${targetColumn.name}`);
  }
  let tagPlan = null;
  if (tagTokens.length > 0 || untagTokens.length > 0) {
    const orgTags = await api.tags();
    tagPlan = planTagChange({
      cardTagIds: card.tags || [],
      addTokens: tagTokens,
      removeTokens: untagTokens,
      orgTags
    });
    Object.assign(body, tagRequestBody(tagPlan));
    for (const tag of tagPlan.add) changed.push("tag:" + tag.name);
    for (const tag of tagPlan.remove) changed.push("untag:" + tag.name);
    if (!move) {
      const boardPlacement = cards.find((e) => e.widgetCommonId);
      if (boardPlacement) targetCardId = boardPlacement.cardId;
    }
  }
  const result = {
    sequentialId: card.sequentialId,
    cardId: targetCardId,
    cardCommonId: card.cardCommonId,
    changed,
    move,
    tags: tagPlan ? tagPlanJson(tagPlan) : void 0,
    applied: Boolean(options.yes)
  };
  const isTagChange = (c) => c.startsWith("tag:") || c.startsWith("untag:");
  const nothingToWrite = Object.keys(body).length === 0;
  if (!options.yes) {
    if (options.json) {
      process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    } else {
      const others = changed.filter((c) => !c.startsWith("column:") && !isTagChange(c));
      if (move) {
        process.stdout.write(
          `Would move ${card.sequentialId} on ${move.board} from "${move.from}" to "${move.to}".
`
        );
      }
      if (others.length) process.stdout.write(`Would update ${card.sequentialId}: ${others.join(", ")}.
`);
      if (tagPlan) {
        for (const line of formatTagPlan(tagPlan)) process.stdout.write(`${card.sequentialId}: ${line}
`);
      }
      process.stdout.write(nothingToWrite ? "Nothing to change.\n" : "Re-run with --yes to apply.\n");
    }
    process.exitCode = 2;
    return;
  }
  if (!nothingToWrite) await api.updateCard(targetCardId, body);
  if (tagPlan && (tagPlan.add.length || tagPlan.remove.length)) {
    const after = await api.cardsBySequentialId(String(card.sequentialId));
    const entity = after.find((e) => e.cardId === targetCardId) || after[0];
    const diff = tagDifferences(entity?.tags || [], tagPlan.expectedTagIds);
    if (diff.missing.length || diff.extra.length) {
      throw new Error(
        `Card ${card.sequentialId}: the tags are not as planned after the write. Missing tag ids: ${diff.missing.join(", ") || "-"}. Unexpected tag ids: ${diff.extra.join(", ") || "-"}.`
      );
    }
  }
  if (options.json) {
    process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    return;
  }
  const notTags = result.changed.filter((c) => !isTagChange(c));
  if (nothingToWrite) process.stdout.write(`Card ${card.sequentialId}: nothing to change.
`);
  else if (notTags.length) process.stdout.write(`Updated card ${card.sequentialId}. Changed: ${notTags.join(", ")}.
`);
  if (move) process.stdout.write(`Moved from "${move.from}" to "${move.to}".
`);
  if (tagPlan) {
    for (const line of formatTagPlan(tagPlan, { planned: false })) {
      process.stdout.write(`${card.sequentialId}: ${line}
`);
    }
    if (tagPlan.add.length || tagPlan.remove.length) process.stdout.write("Read back: the tags are as planned.\n");
  }
}
async function commandDepend(args, options) {
  const cardArg = args[0];
  if (!cardArg) throw new Error("Give a card: favro depend <CARD> --on <OTHER> --yes");
  const cardId = extractCardId(cardArg);
  const adding = options.on !== void 0;
  const removing = options.remove !== void 0;
  if (adding === removing) {
    throw new Error("Give exactly one of --on <OTHER> (add) or --remove <OTHER> (remove).");
  }
  if (options.before && options.after) throw new Error("Use either --before or --after, not both.");
  if (removing && (options.before || options.after)) {
    throw new Error("--before and --after apply only to --on.");
  }
  const otherId = extractCardId(adding ? options.on : options.remove);
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const aCards = await api.cardsBySequentialId(cardId);
  if (aCards.length === 0) throw new Error(`Card not found: ${cardId}. The tool did not change anything.`);
  const bCards = await api.cardsBySequentialId(otherId);
  if (bCards.length === 0) throw new Error(`Card not found: ${otherId}. The tool did not change anything.`);
  if (aCards[0].cardCommonId === bCards[0].cardCommonId) throw new Error("A card cannot depend on itself.");
  const aBoards = aCards.filter((e) => e.widgetCommonId);
  const bBoards = bCards.filter((e) => e.widgetCommonId);
  if (aBoards.length === 0) throw new Error(`Card ${cardId} is not on a board, so it cannot have a dependency.`);
  if (bBoards.length === 0) throw new Error(`Card ${otherId} is not on a board, so it cannot have a dependency.`);
  const bWidgets = new Set(bBoards.map((e) => e.widgetCommonId));
  const aEnt = aBoards.find((e) => bWidgets.has(e.widgetCommonId)) || aBoards[0];
  const bEnt = bBoards.find((e) => e.widgetCommonId === aEnt.widgetCommonId) || bBoards[0];
  const subjectCardId = aEnt.cardId;
  const otherCardId = bEnt.cardId;
  const otherCommonId = bCards[0].cardCommonId;
  const otherName = bCards[0].name;
  const readDeps = async () => {
    const full = await api.request("/cards/" + subjectCardId, { query: { descriptionFormat: "plaintext" } });
    return full.dependencies || [];
  };
  const existing = (await readDeps()).find((d) => d.cardCommonId === otherCommonId) || null;
  let isBefore;
  let flipping = false;
  let planLine;
  let doneLine;
  if (adding) {
    const cardBefore = Boolean(options.before);
    isBefore = !cardBefore;
    const rel = cardBefore ? "before" : "after";
    if (existing && Boolean(existing.isBefore) === isBefore) {
      process.stdout.write(`${cardId} is already ${rel} ${otherId}. Nothing to do.
`);
      return;
    }
    flipping = Boolean(existing);
    if (flipping) {
      planLine = `Would change the direction: ${cardId} comes ${rel} ${otherId} (${otherName}).`;
      doneLine = `${cardId} now comes ${rel} ${otherId}.`;
    } else {
      planLine = cardBefore ? `Would make ${cardId} come before ${otherId} (${otherName}).` : `Would make ${cardId} depend on ${otherId} (${otherName}); ${cardId} is after ${otherId}.`;
      doneLine = cardBefore ? `${cardId} now comes before ${otherId}.` : `${cardId} now depends on ${otherId} (${cardId} is after ${otherId}).`;
    }
  } else {
    if (!existing) {
      throw new Error(`${cardId} has no dependency on ${otherId}. Nothing to remove.`);
    }
    planLine = `Would remove the dependency between ${cardId} and ${otherId} (${otherName}).`;
    doneLine = `Removed the dependency between ${cardId} and ${otherId}.`;
  }
  const result = {
    applied: Boolean(options.yes),
    card: cardId,
    other: otherId,
    action: adding ? "add" : "remove",
    isBefore: adding ? isBefore : void 0
  };
  if (!options.yes) {
    if (options.json) {
      process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    } else {
      process.stdout.write(planLine + "\nRe-run with --yes to apply.\n");
    }
    process.exitCode = 2;
    return;
  }
  if (adding) {
    if (flipping) {
      await api.updateCard(subjectCardId, { removeDependencies: [existing.cardId] });
    }
    await api.updateCard(subjectCardId, { addDependencies: [{ cardId: otherCardId, isBefore }] });
  } else {
    await api.updateCard(subjectCardId, { removeDependencies: [existing.cardId] });
  }
  const after = (await readDeps()).find((d) => d.cardCommonId === otherCommonId) || null;
  if (adding) {
    if (!after) {
      throw new Error(
        `The dependency was not created: Favro accepted the request but ${cardId} still has no dependency on ${otherId}. Nothing changed.`
      );
    }
    if (Boolean(after.isBefore) !== isBefore) {
      throw new Error(
        `The dependency direction did not change: ${cardId} is still on the other side of ${otherId}. Nothing changed.`
      );
    }
  } else if (after) {
    throw new Error(
      `The dependency was not removed: ${cardId} still depends on ${otherId} after the request. Nothing changed.`
    );
  }
  if (options.json) {
    process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    return;
  }
  process.stdout.write(doneLine + "\n");
  process.stdout.write(`Run "favro links ${cardId}" to see the dependencies.
`);
}
async function commandDelete(args, options) {
  const cardArg = args[0];
  if (!cardArg) throw new Error("Give a card: favro delete <CARD> --yes");
  const cardId = extractCardId(cardArg);
  const allBoards = Boolean(options.allBoards);
  if (options.board && allBoards) {
    throw new Error("Use either --board (one placement) or --all-boards, not both.");
  }
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  let cards;
  try {
    cards = await api.cardsBySequentialId(cardId);
  } catch (error) {
    if (error instanceof FavroError && error.status === 403) {
      throw new Error(`Card not found, or you cannot access it: ${cardId}. The tool did not delete anything.`);
    }
    throw error;
  }
  if (cards.length === 0) throw new Error(`Card not found: ${cardId}. The tool did not delete anything.`);
  const cardCommonId = cards[0].cardCommonId;
  const name = cards[0].name;
  const boardEntities = cards.filter((e) => e.widgetCommonId);
  const widgetName = async (id) => (await api.widget(id).catch(() => null))?.name || id;
  let targetCardIds;
  let boardNames;
  let scope;
  if (allBoards) {
    targetCardIds = cards.map((e) => e.cardId);
    boardNames = [];
    for (const e of boardEntities) boardNames.push(await widgetName(e.widgetCommonId));
    scope = "all-boards";
  } else if (options.board) {
    const resolved = await resolveBoard(api, options.board);
    if (resolved.kind !== "widget") {
      throw new Error(`--board must be a board, not a collection. "${resolved.name}" is a collection.`);
    }
    const entity = boardEntities.find((e) => e.widgetCommonId === resolved.id);
    if (!entity) throw new Error(`Card ${cardId} is not on board "${resolved.name}", so there is nothing to delete there.`);
    targetCardIds = [entity.cardId];
    boardNames = [resolved.name];
    scope = "one-board";
  } else {
    const widgetIds = [...new Set(boardEntities.map((e) => e.widgetCommonId))];
    if (widgetIds.length > 1) {
      const names = [];
      for (const id of widgetIds) names.push(await widgetName(id));
      throw new Error(
        `Card ${cardId} is on several boards. Use --board to delete one placement, or --all-boards to delete it everywhere. Boards: ${names.join(", ")}.`
      );
    }
    if (widgetIds.length === 0) {
      targetCardIds = [cards[0].cardId];
      boardNames = [];
    } else {
      const entity = boardEntities.find((e) => e.widgetCommonId === widgetIds[0]);
      targetCardIds = [entity.cardId];
      boardNames = [await widgetName(widgetIds[0])];
    }
    scope = "one-board";
  }
  const where = scope === "all-boards" ? boardNames.length ? `from all boards (${boardNames.join(", ")})` : "everywhere" : boardNames.length ? `from board "${boardNames[0]}"` : "";
  const tail = "It goes to the Favro Recycle Bin, restorable for 60 days in the web UI.";
  const planLine = `Would delete card ${cardId} (${name})${where ? " " + where : ""}. ${tail}`;
  const doneLine = `Deleted card ${cardId} (${name})${where ? " " + where : ""}. ${tail}`;
  const result = {
    applied: Boolean(options.yes),
    card: cardId,
    cardCommonId,
    scope,
    boards: boardNames
  };
  if (!options.yes) {
    if (options.json) process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    else process.stdout.write(planLine + "\nRe-run with --yes to apply.\n");
    process.exitCode = 2;
    return;
  }
  for (const id of targetCardIds) {
    try {
      await api.deleteCard(id);
    } catch (error) {
      if (scope !== "all-boards") throw error;
    }
  }
  let after;
  try {
    after = await api.cardsBySequentialId(cardId);
  } catch {
    after = null;
  }
  if (after === null || after.length === 0) {
  } else if (scope === "all-boards") {
    throw new Error(`The card was not fully deleted: ${cardId} still exists after the request. Some placements may remain.`);
  } else {
    const targetWidget = boardEntities.find((e) => targetCardIds.includes(e.cardId))?.widgetCommonId || null;
    if (targetWidget && after.some((e) => e.widgetCommonId === targetWidget)) {
      throw new Error(`The card was not deleted: ${cardId} is still on board "${boardNames[0]}".`);
    }
    if (!targetWidget) {
      throw new Error(`The card was not deleted: ${cardId} still exists after the request.`);
    }
  }
  if (options.json) {
    process.stdout.write(JSON.stringify(result, null, 2) + "\n");
    return;
  }
  process.stdout.write(doneLine + "\n");
}
async function commandMine(options) {
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  let prev = null;
  if (options.prev) {
    try {
      prev = JSON.parse(await import_node_fs4.promises.readFile(options.prev, "utf8"));
    } catch (error) {
      if (error.code !== "ENOENT") throw new Error(`Could not read --prev ${options.prev}: ${error.message}`);
    }
  }
  const log = (message) => {
    if (options.verbose) process.stderr.write(`[mine] ${message}
`);
  };
  const lookup = await buildLookup(api, { verbose: Boolean(options.verbose) });
  const snapshot = await collectMine({
    api,
    lookup,
    email: credentials.email,
    boardArgs: asArray(options.board),
    pins: asArray(options.pin).map(extractCardId),
    prev,
    keyPrefix: credentials.keyPrefix,
    log
  });
  const text = JSON.stringify(snapshot, null, 2) + "\n";
  process.stderr.write(`${snapshot.cards.length} card(s) in the set.
`);
  if (options.out) {
    const temp = options.out + ".tmp";
    await import_node_fs4.promises.writeFile(temp, text, "utf8");
    await import_node_fs4.promises.rename(temp, options.out);
    return;
  }
  process.stdout.write(text);
}
async function commandComments(args, options) {
  const cardArg = args[0];
  if (!cardArg) throw new Error("Give a card: favro comments <CARD>");
  const cardId = extractCardId(cardArg);
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const cards = await api.cardsBySequentialId(cardId);
  if (cards.length === 0) throw new Error(`Card not found: ${cardId}.`);
  const card = cards[0];
  const comments = await api.comments(card.cardCommonId);
  const users = await api.users().catch(() => []);
  const nameById = new Map(users.map((u) => [u.userId, u.name]));
  const rows = threadRows(comments, nameById);
  const threads = countThreads(rows);
  process.stderr.write(
    `${rows.length} comment(s) in ${threads} thread(s) on ${cardId} (${card.name}).
`
  );
  if (options.json) {
    process.stdout.write(JSON.stringify(rows, null, 2) + "\n");
    return;
  }
  for (const line of formatThreadRows(rows)) process.stdout.write(line + "\n");
}
async function commandComment(args, options) {
  const cardArg = args[0];
  if (!cardArg) {
    throw new Error("Give a card: favro comment <CARD> --body <text> --yes");
  }
  const cardId = extractCardId(cardArg);
  if (options.body !== void 0 && options.bodyFile) {
    throw new Error("Use either --body or --body-file, not both.");
  }
  let body;
  if (options.body !== void 0) {
    body = options.body;
  } else if (options.bodyFile) {
    body = await import_node_fs4.promises.readFile(options.bodyFile, "utf8");
  } else {
    throw new Error("Give the comment text with --body <text> or --body-file <path>.");
  }
  body = body.replace(/\s+$/, "");
  if (!body.trim()) throw new Error("The comment body is empty.");
  const { api, credentials } = await makeApi(options);
  if (!credentials.organizationId) {
    throw new Error('No organizationId. Run "favro login", or pass --org <id>.');
  }
  const cards = await api.cardsBySequentialId(cardId);
  if (cards.length === 0) {
    throw new Error(`Card not found: ${cardId}. The tool did not post anything.`);
  }
  const card = cards[0];
  let repliedTo = null;
  let threadId = null;
  if (options.reply) {
    const existing = await api.comments(card.cardCommonId);
    const resolved = replyThreadId(existing, options.reply);
    if (resolved.error === "not-found") {
      throw new Error(
        `No comment with id ${options.reply} on ${cardId}. Run "favro comments ${cardId}" to see the ids.`
      );
    }
    if (resolved.error === "no-thread") {
      throw new Error(`Comment ${options.reply} has no threadId, so the tool cannot reply to it.`);
    }
    repliedTo = resolved.parentId;
    threadId = resolved.threadId;
  }
  let collectionId = null;
  for (const entity of cards) {
    if (!entity.widgetCommonId) continue;
    const widget = await api.widget(entity.widgetCommonId);
    if (widget?.collectionIds?.length) {
      collectionId = widget.collectionIds[0];
      break;
    }
  }
  const webUrl = (api.webUrl || "https://favro.com").replace(/\/+$/, "");
  const cardUrl = collectionId ? `${webUrl}/organization/${card.organizationId}/${collectionId}?card=${encodeURIComponent(cardId)}` : null;
  if (!options.yes) {
    if (options.json) {
      process.stdout.write(
        JSON.stringify(
          { applied: false, cardId, cardCommonId: card.cardCommonId, repliedTo, threadId, cardUrl },
          null,
          2
        ) + "\n"
      );
    } else {
      const what = repliedTo ? `a reply to ${repliedTo}` : "a comment";
      process.stdout.write(`Would post ${what} to ${cardId} (${card.name}).
`);
      process.stdout.write("Re-run with --yes to apply.\n");
    }
    process.exitCode = 2;
    return;
  }
  const result = await api.createComment(card.cardCommonId, body, threadId);
  if (options.json) {
    process.stdout.write(
      JSON.stringify(
        {
          applied: true,
          cardId,
          cardCommonId: card.cardCommonId,
          commentId: result.commentId,
          repliedTo,
          threadId: result.threadId || threadId || null,
          created: result.created || null,
          cardUrl
        },
        null,
        2
      ) + "\n"
    );
    return;
  }
  process.stdout.write(`Comment posted to ${cardId} (${card.name}).
`);
  if (repliedTo) {
    process.stdout.write(`(threaded reply to ${repliedTo}, thread ${result.threadId || threadId})
`);
  }
  process.stdout.write(`commentId: ${result.commentId}
`);
  process.stdout.write(`card:      ${cardUrl || "(no link)"}
`);
}
async function main() {
  const { positional, options } = parseArguments(process.argv.slice(2));
  const command = positional[0];
  if (options.version || command === "version") {
    process.stdout.write(`favro ${VERSION}
`);
    return;
  }
  if (command === "help" || options.help || !command) {
    const wantsLlm = options.llm || positional[1] === "llm" || positional[1] === "--llm";
    process.stdout.write(wantsLlm ? LLM_HELP : USAGE);
    return;
  }
  switch (command) {
    case "login":
      return commandLogin(options);
    case "logout":
      return commandLogout();
    case "whoami":
      return commandWhoami(options);
    case "orgs":
    case "organizations":
      return commandOrgs(options);
    case "list":
      return commandList(options);
    case "field":
    case "fields":
      return commandField(positional.slice(1), options);
    case "links":
      return commandLinks(positional.slice(1), options);
    case "template":
      return commandTemplate(positional.slice(1), options);
    case "create":
      return commandCreate(options);
    case "update":
      return commandUpdate(positional.slice(1), options);
    case "depend":
      return commandDepend(positional.slice(1), options);
    case "delete":
      return commandDelete(positional.slice(1), options);
    case "mine":
      return commandMine(options);
    case "comments":
      return commandComments(positional.slice(1), options);
    case "comment":
      return commandComment(positional.slice(1), options);
    case "config":
      return commandConfig(positional.slice(1), options);
    case "card":
    case "cards":
      return commandCard(positional.slice(1), options);
    default:
      process.stderr.write(`Unknown command: ${command}

${USAGE}`);
      process.exitCode = 2;
  }
}
main().catch((error) => {
  if (error instanceof FavroError && error.status === 401) {
    process.stderr.write("Authentication failed. The email, the token or the password is wrong or revoked.\n");
    process.stderr.write('Run "favro login" again.\n');
  } else if (error instanceof FavroError && error.status === 403) {
    process.stderr.write("The Favro API refused the request. Check your access to that organization or board.\n");
  } else {
    process.stderr.write(`Error: ${error.message}
`);
  }
  process.exitCode = 1;
});
