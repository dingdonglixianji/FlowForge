import { chromium } from "playwright";
import { randomUUID } from "node:crypto";
import assert from "node:assert/strict";

const browser = await chromium.launch({ channel: "chrome" });
const baseURL = "http://127.0.0.1:5174";
const errors = [];
async function user(company) {
  const ctx = await browser.newContext({
    baseURL,
    viewport: { width: 1420, height: 920 },
  });
  const page = await ctx.newPage();
  page.setDefaultTimeout(12000);
  page.on("pageerror", (e) => errors.push(e.message));
  const email = randomUUID().slice(0, 8) + "@example.test";
  let me;
  async function api(path, body) {
    const headers = { "X-Context": me?.context ?? "" };
    if (body)
      headers["X-CSRF-TOKEN"] = (
        await (await ctx.request.get("/api/v1/csrf")).json()
      ).token;
    const response = await ctx.request.fetch("/api/v1/" + path, {
      headers,
      method: body ? "POST" : "GET",
      data: body,
    });
    const raw = await response.text();
    assert.equal(response.status(), 200, path + " " + raw);
    return raw ? JSON.parse(raw) : null;
  }
  me = await api("auth/register", { company, email, password: randomUUID() });
  return {
    page,
    api,
    email,
    tenant: me.tenantId,
    switchTo: async (tenantId) => {
      me = await api("me/active-tenant", { tenantId });
    },
  };
}
const button = (p, name) =>
  p.getByRole("button", { name, exact: true }).first();
const click = (p, name) => button(p, name).click();
let pages = [];
try {
  const admin = await user("海川制造"),
    lead = await user("北辰仓储"),
    finance = await user("启明商贸");
  const a = admin.page,
    l = lead.page,
    f = finance.page;
  pages = [a, l, f];
  const roles = (await admin.api("roles")).items;
  for (const [member, code] of [
    [lead, "LEAD"],
    [finance, "FINANCE"],
  ]) {
    await admin.api("members", {
      email: member.email,
      roleIds: [roles.find((r) => r.code === code).id],
      active: true,
    });
    await member.switchTo(admin.tenant);
  }
  await admin.api("products", {
    sku: "M01",
    name: "伺服电机",
    unit: "台",
    active: true,
  });
  await admin.api("warehouses", {
    code: "SH",
    name: "上海中心仓",
    active: true,
  });
  await admin.api("partners", {
    code: "GY",
    name: "远航机电",
    kind: "SUPPLIER",
    active: true,
  });
  const first = async (path) => (await admin.api(path)).items[0].id;
  await admin.api("purchases", {
    supplierId: await first("partners?kind=SUPPLIER"),
    warehouseId: await first("warehouses"),
    items: [
      { productId: await first("products"), qty: 20, unitPrice: "600.00" },
    ],
    note: "生产线备件",
  });
  await a.goto("/#/workflows");
  await a.getByText("主管 → 财务", { exact: true }).waitFor();
  await click(a, "保存流程草稿");
  await click(a, "发布");
  await a.getByText("V1 生效中", { exact: true }).waitFor();
  await a.mouse.move(0, 0);
  await a.waitForTimeout(3400);
  await a.screenshot({ path: "../.local/workflow.png" });
  await a.getByText("采购订单", { exact: true }).click();
  await a.getByRole("button", { name: /PO-/ }).click();
  await click(a, "提交审批");
  await click(a, "撤回申请");
  await click(a, "修订为草稿");
  await click(a, "保存草稿");
  await click(a, "提交审批");
  await button(a, "撤回申请").waitFor();
  await l.goto("/#/tasks");
  await click(l, "去审批");
  await l.locator("textarea").fill("数量已核实");
  await click(l, "通过");
  await l.getByText("审批已通过", { exact: true }).waitFor();
  await f.goto("/#/tasks");
  await click(f, "去审批");
  await f.getByText("数量已核实", { exact: true }).waitFor();
  await f.locator("textarea").fill("请补充报价依据");
  await click(f, "拒绝");
  await f.getByText("已拒绝申请", { exact: true }).waitFor();
  await a.reload();
  await click(a, "详情");
  await a.getByText("请补充报价依据", { exact: true }).waitFor();
  await click(a, "修订为草稿");
  await a.getByPlaceholder("选填").fill("报价依据已复核");
  await click(a, "保存草稿");
  await click(a, "提交审批");
  await button(a, "撤回申请").waitFor();
  await l.reload();
  await click(l, "去审批");
  await l.locator("textarea").fill("已核对供应商报价");
  await click(l, "通过");
  await l.getByText("审批已通过", { exact: true }).waitFor();
  await f.reload();
  await click(f, "去审批");
  await f.getByText("已核对供应商报价", { exact: true }).waitFor();
  await f.waitForTimeout(450);
  await f.screenshot({ path: "../.local/approval.png" });
  await click(f, "通过");
  await f.getByText("审批已通过", { exact: true }).waitFor();
  await a.reload();
  await a.locator(".el-table").getByText("已批准", { exact: true }).waitFor();
  await click(a, "详情");
  await a.getByText("第 3 轮 · 流程 V1", { exact: true }).waitFor();
  assert.deepEqual(errors, []);
  console.log("M3 Chrome passed");
  const store = await user("仓储测试");
  await admin.api("members", {
    email: store.email,
    roleIds: [roles.find((r) => r.code === "STORE").id],
    active: true,
  });
  await store.switchTo(admin.tenant);
  const w = store.page;
  pages.push(w);
  assert.equal((await store.api("inventory/balances")).total, 0);
  await w.goto("/#/purchases");
  await click(w, "详情");
  await click(w, "确认收货");
  await w
    .locator(".el-message-box")
    .getByRole("button", { name: "确认入库" })
    .click();
  await w.locator(".el-table").getByText("已收货", { exact: true }).waitFor();
  assert.equal((await store.api("inventory/balances")).items[0].qty, 20);
  await admin.api("partners", {
    code: "KH01",
    name: "星辉工业",
    kind: "CUSTOMER",
    active: true,
  });
  await a.goto("/#/sales");
  await click(a, "新建销售单");
  for (const [i, name] of ["星辉工业", "上海中心仓", "伺服电机"].entries()) {
    const target = a.locator(".order .el-select").nth(i);
    await target.click();
    const list = await target
      .locator("[role=combobox]")
      .getAttribute("aria-controls");
    await a
      .locator("#" + list + " .el-select-dropdown__item")
      .filter({ hasText: name })
      .click();
  }
  await a.getByLabel("数量", { exact: true }).fill("6");
  await a.getByLabel("单价", { exact: true }).fill("900.00");
  await click(a, "保存草稿");
  await click(a, "提交销售单");
  await a.locator(".el-table").getByText("待出库", { exact: true }).waitFor();
  assert.equal((await store.api("inventory/balances")).items[0].qty, 20);
  await w.goto("/#/sales");
  await click(w, "详情");
  await click(w, "确认出库");
  const posted = w.waitForResponse((r) => r.url().endsWith("/ship"));
  await w
    .locator(".el-message-box")
    .getByRole("button", { name: "确认出库" })
    .click();
  const response = await posted;
  assert.equal(response.status(), 200);
  const req = response.request();
  const replay = await w.request.post(req.url(), {
    headers: req.headers(),
    data: req.postData(),
  });
  assert.equal(replay.status(), 200);
  assert.deepEqual(await replay.json(), await response.json());
  await w.goto("/#/inventory");
  await w.getByText("14 台", { exact: true }).first().waitFor();
  await click(w, "查看流水");
  await w.getByText("销售出库", { exact: true }).waitFor();
  await w.getByText("采购入库", { exact: true }).waitFor();
  const movements = await store.api("inventory/movements");
  assert.equal(movements.total, 2);
  assert.deepEqual(
    movements.items.map((r) => r.delta),
    [-6, 20],
  );
  assert.equal(movements.items[0].balanceAfter, 14);
  await w.mouse.move(0, 0);
  await w.waitForTimeout(3300);
  await w.screenshot({ path: "../.local/inventory.png" });
  await w.getByRole("link", { name: /SO-/ }).click();
  await w
    .locator(".el-drawer")
    .getByText("星辉工业", { exact: true })
    .waitFor();
  assert.deepEqual(errors, []);
  console.log(
    "M4 Chrome passed: received 20, shipped 6, replayed HTTP request, 14 remaining, 2 movements",
  );
} catch (e) {
  for (const p of pages)
    console.log((await p.locator("body").innerText()).slice(-400));
  console.log(errors);
  throw e;
} finally {
  await browser.close();
}
