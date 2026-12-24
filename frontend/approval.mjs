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
} catch (e) {
  for (const p of pages)
    console.log((await p.locator("body").innerText()).slice(-400));
  console.log(errors);
  throw e;
} finally {
  await browser.close();
}
