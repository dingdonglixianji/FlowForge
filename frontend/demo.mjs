import { chromium, request } from "playwright";
import { randomUUID } from "node:crypto";
import { mkdir, writeFile } from "node:fs/promises";
import assert from "node:assert/strict";

const mode = process.argv[2];
const ports = {
  "--test": 5174,
  "--load": 8081,
  "--record": 5174,
  "--compose-test": 8180,
  "--dev": 5173,
  "--compose-dev": 8180,
};
if (!Object.hasOwn(ports, mode))
  throw Error("请指定 --test、--dev、--compose-test、--compose-dev、--load 或 --record");
const testing =
    mode === "--record" || mode === "--test" || mode === "--compose-test",
  baseURL = "http://127.0.0.1:" + ports[mode];
const browser = testing ? await chromium.launch({ channel: "chrome" }) : null;
const suffix = randomUUID().slice(0, 8),
  credentials = {},
  contexts = [],
  errors = [];
async function user(role, company) {
  const ctx = browser
    ? await browser.newContext({
        baseURL,
        viewport: { width: 1440, height: 920 },
      })
    : await request.newContext({ baseURL });
  contexts.push(ctx);
  const http = browser ? ctx.request : ctx;
  const email = role + "-" + suffix + "@example.test",
    password = randomUUID();
  credentials[role] = { email, password };
  let me;
  async function api(path, body, expected = 200, key = randomUUID()) {
    const headers = { "X-Context": me?.context ?? "", "Idempotency-Key": key };
    if (body)
      headers["X-CSRF-TOKEN"] = (
        await (await http.get("/api/v1/csrf")).json()
      ).token;
    const res = await http.fetch("/api/v1/" + path, {
      method: body ? "POST" : "GET",
      headers,
      data: body,
      maxRedirects: 0,
    });
    const raw = await res.text();
    assert.equal(
      res.status(),
      expected,
      path + " " + (res.ok() ? "" : raw.slice(0, 160)),
    );
    return raw ? JSON.parse(raw) : null;
  }
  me = await api("auth/register", { email, password, company });
  return {
    email,
    api,
    async client() {
      const token = (await (await http.get("/api/v1/csrf")).json()).token;
      return (path, version) =>
        http.fetch("/api/v1/" + path, {
          method: version === undefined ? "GET" : "POST",
          data: version === undefined ? undefined : { version },
          headers: {
            "X-Context": me.context,
            "X-CSRF-TOKEN": token,
            "Idempotency-Key": randomUUID(),
          },
          timeout: 30000,
        });
    },
    tenant: me.tenantId,
    switchTo: async (tenantId) => {
      me = await api("me/active-tenant", { tenantId });
    },
    async view(path) {
      const p = await ctx.newPage();
      p.setDefaultTimeout(10000);
      p.on("pageerror", (e) => errors.push(e.message));
      await p.goto("/#/" + path);
      return p;
    },
  };
}
async function company(admin, members, city) {
  const { api } = admin;
  const roles = Object.fromEntries(
    (await api("roles")).items.map((r) => [r.code, r.id]),
  );
  for (const [u, code] of members)
    await api("members", {
      email: u.email,
      roleIds: [roles[code]],
      active: true,
    });
  await api("products", {
    sku: "M01",
    name: "伺服电机",
    unit: "台",
    active: true,
  });
  await api("warehouses", { code: "W01", name: city + "中心仓", active: true });
  for (const [kind, name] of [
    ["SUPPLIER", "远航机电"],
    ["CUSTOMER", "星辉工业"],
  ])
    await api("partners", { kind, code: kind, name, active: true });
  const id = async (path) => (await api(path)).items[0].id;
  const productId = await id("products"),
    warehouseId = await id("warehouses"),
    supplierId = await id("partners?kind=SUPPLIER"),
    customerId = await id("partners?kind=CUSTOMER");
  const workflow = await api("workflows", {
    threshold: "10000.00",
    low: [roles.LEAD],
    high: [roles.LEAD, roles.FINANCE],
  });
  return {
    publish: () => api("workflows/" + workflow.id + "/publish", {}),
    purchase: (u, qty, unitPrice) =>
      u.api("purchases", {
        warehouseId,
        supplierId,
        items: [{ productId, qty, unitPrice }],
      }),
    sale: (u) =>
      u.api("sales", {
        warehouseId,
        customerId,
        items: [{ productId, qty: 6, unitPrice: "900.00" }],
      }),
  };
}
async function approve(u, order) {
  const { items } = await u.api("tasks");
  assert.equal(items.length, 1);
  assert.equal(items[0].snapshot.orderNo, order.orderNo);
  await u.api("tasks/" + items[0].taskId + "/decision", {
    decision: "APPROVE",
    comment: "已核对",
  });
}
const stock = async (u) =>
  (await u.api("inventory/balances")).items[0]?.qty ?? 0;
const submit = (u, o) =>
  u.api("purchases/" + o.id + "/submit", { version: o.version });
async function receive(store, o) {
  const path = "purchases/" + o.id;
  return store.api(path + "/receive", {
    version: (await store.api(path)).version,
  });
}
async function run() {
  await mkdir("../.local", { recursive: true });
  const admin = await user("admin", "海川制造 A"),
    b = await user("adminb", "北辰工业 B"),
    buyer = await user("buy", "采购服务部"),
    seller = await user("sell", "销售服务部"),
    lead = await user("lead", "业务管理部"),
    finance = await user("finance", "财务部"),
    store = await user("store", "仓储部");
  const B = await company(
    b,
    [
      [admin, "AUDIT"],
      [lead, "LEAD"],
      [store, "STORE"],
    ],
    "北京",
  );
  await B.publish();
  for (const u of [lead, store]) await u.switchTo(b.tenant);
  const small = await B.purchase(b, 1, "9999.99");
  await submit(b, small);
  await approve(lead, small);
  await receive(store, small);
  assert.equal(await stock(store), 1);
  const members = [
    [buyer, "BUY"],
    [seller, "SELL"],
    [lead, "LEAD"],
    [finance, "FINANCE"],
    [store, "STORE"],
  ];
  const A = await company(admin, members, "上海");
  for (const [u] of members) await u.switchTo(admin.tenant);
  const fixture = {
    admin,
    buyer,
    seller,
    lead,
    finance,
    store,
    b,
    A,
    approve,
    submit,
    receive,
    stock,
  };
  if (mode === "--load") return (await import("./load.mjs")).benchmark(fixture);
  if (mode === "--record")
    return (await import("./record.mjs")).record(fixture);
  const po = await A.purchase(buyer, 20, "600.00");
  assert.equal(po.amount, "12000.00");
  if (!testing) {
    await A.sale(seller);
    const file = "../.local/demo-" + suffix + ".json";
    await writeFile(file, JSON.stringify({ baseURL, credentials }, null, 2), {
      flag: "wx",
      mode: 0o600,
    });
    console.log("演示资料和草稿已生成，凭据仅保存在 " + file);
    return;
  }
  const page = await admin.view("dashboard");
  await page.getByText(/近七日暂无库存流水/).waitFor();
  await A.publish();
  await submit(buyer, po);
  assert.equal((await lead.api("dashboard")).pending, 1);
  await approve(lead, po);
  assert.equal((await finance.api("dashboard")).pending, 1);
  assert.equal(await stock(store), 0);
  assert.equal((await store.api("dashboard")).receive, 0);
  const f = await finance.view("dashboard");
  await f.getByRole("link", { name: /未读通知.*1/ }).click();
  await f.getByRole("button", { name: "标为已读" }).waitFor();
  await f.screenshot({ path: "../.local/inbox.png" });
  await f.getByRole("button", { name: "标为已读" }).click();
  await f.getByText("没有未读通知").waitFor();
  await approve(finance, po);
  assert.equal(await stock(store), 0);
  assert.equal((await store.api("dashboard")).receive, 1);
  await receive(store, po);
  assert.equal(await stock(store), 20);
  const so = await A.sale(seller),
    path = "sales/" + so.id;
  const ready = await seller.api(path + "/submit", { version: so.version });
  assert.equal((await store.api("dashboard")).ship, 1);
  const key = randomUUID(),
    ship = () =>
      store.api(path + "/ship", { version: ready.version }, 200, key);
  const posted = await ship();
  assert.equal(await stock(store), 14);
  assert.deepEqual(await ship(), posted);
  assert.equal(await stock(store), 14);
  assert.equal((await seller.api("notifications")).total, 1);
  const movements = await store.api("inventory/movements");
  assert.equal(movements.total, 2);
  assert.deepEqual(
    movements.items.map((m) => [m.delta, m.orderId, m.actor]),
    [
      [-6, so.id, store.email],
      [20, po.id, store.email],
    ],
  );
  await admin.switchTo(b.tenant);
  assert.equal(await stock(admin), 1);
  assert.equal((await admin.api("products")).items[0].sku, "M01");
  await admin.api("purchases/" + po.id, null, 404);
  await admin.api(path, null, 404);
  assert.equal((await admin.api("audit-logs?action=SHIP")).total, 0);
  assert.equal(
    (await admin.api("dashboard")).days.reduce((n, d) => n + d.inbound, 0),
    1,
  );
  await admin.switchTo(admin.tenant);
  const history = await admin.api("purchases/" + po.id + "/history");
  assert.deepEqual(
    history[0].actions.map((a) => a.actor),
    [buyer.email, lead.email, finance.email],
  );
  const log = await admin.api(
    "audit-logs?action=SHIP&actor=" + store.email + "&resource=sales/" + so.id,
  );
  assert.equal(log.total, 1);
  const dash = await admin.api("dashboard");
  assert.equal(dash.ship + dash.receive, 0);
  assert.equal(dash.days.length, 7);
  assert.deepEqual(
    ["inbound", "outbound"].map((k) => dash.days.reduce((n, d) => n + d[k], 0)),
    [20, 6],
  );
  await page.reload();
  await page.locator(".line").getByText("20", { exact: true }).waitFor();
  await page.screenshot({ path: "../.local/dashboard.png" });
  await page.getByRole("link", { name: "核对库存流水" }).click();
  await page.getByRole("link", { name: po.orderNo }).click();
  await page.getByRole("link", { name: /返回库存流水/ }).click();
  await page.getByPlaceholder("商品名称或 SKU").fill("missing");
  await page.getByRole("button", { name: "查询" }).click();
  await page.getByText(/没有匹配的记录/).waitFor();
  await page.getByRole("button", { name: "重置" }).click();
  await page.getByRole("link", { name: so.orderNo }).waitFor();
  await page.getByRole("link", { name: "操作审计" }).click();
  await page.getByText(log.items[0].traceId, { exact: true }).waitFor();
  await page.screenshot({ path: "../.local/audit.png" });
  await page.getByPlaceholder("追踪 ID").fill(log.items[0].traceId);
  await page.getByRole("button", { name: "查询" }).click();
  await page.getByText("共 1 条", { exact: true }).waitFor();
  await page.getByRole("button", { name: "重置" }).click();
  await page.getByText("共 7 条", { exact: true }).waitFor();
  await page
    .getByRole("link", { name: "sales/" + so.id })
    .first()
    .click();
  await page
    .locator(".el-drawer")
    .getByText("星辉工业", { exact: true })
    .waitFor();
  assert.deepEqual(errors, []);
  console.log(
    "M5 Chrome passed: B 9999.99 lead only; A 12000 lead + finance; inbox read; 0 -> 20 -> 14 -> 14; 2 movements; B M01=1, PO/SO 404; A actors, audit and source verified",
  );
}
try {
  await run();
} finally {
  if (browser) await browser.close();
  else for (const ctx of contexts) await ctx.dispose();
}
