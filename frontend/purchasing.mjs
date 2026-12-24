import { chromium } from "playwright";
import { randomUUID } from "node:crypto";
import assert from "node:assert/strict";
const browser = await chromium.launch({ channel: "chrome" });
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
page.setDefaultTimeout(6000);
const text = (name) => page.getByText(name, { exact: true }).first();
const button = (name) =>
  page.getByRole("button", { name, exact: true }).first();
const click = (name) => button(name).click();
const input = (label, value) =>
  page
    .locator("form>label")
    .filter({ hasText: label })
    .locator("input")
    .fill(value);
const pick = async (index, name) => {
  const target = page.locator(".order .el-select").nth(index);
  await target.click();
  const list = await target
    .locator("[role=combobox]")
    .getAttribute("aria-controls");
  await page
    .locator("#" + list + " .el-select-dropdown__item")
    .filter({ hasText: name })
    .first()
    .click();
};
const failures = [];
page.on("pageerror", (e) => failures.push(e.message));
try {
  await page.goto("http://127.0.0.1:5174");
  await text("首次使用？注册企业").click();
  await input("企业名称", "星河供应链");
  await input("邮箱", randomUUID().slice(0, 8) + "@example.test");
  await input("密码", randomUUID());
  await click("创建企业");
  for (const [nav, title, code, name] of [
    ["商品管理", "商品", "A001", "精密轴承"],
    ["商品管理", "商品", "A002", "工业电缆"],
    ["仓库管理", "仓库", "SH01", "上海中心仓"],
    ["供应商", "供应商", "S01", "海川机电"],
    ["客户管理", "客户", "C01", "华东工贸"],
  ]) {
    await page.getByRole("link", { name: nav }).click();
    await click("新增" + title);
    await input("编码", code);
    await input("名称", name);
    await click("保存");
    await text(name).waitFor();
  }
  await click("编辑");
  await input("联系人", "张经理");
  await click("保存");
  await text("张经理").waitFor();
  await text("采购订单").click();
  await click("新建采购单");
  await pick(0, "海川机电");
  await pick(1, "上海中心仓");
  await pick(2, "精密轴承");
  await page.getByLabel("数量", { exact: true }).fill("3");
  await page.getByLabel("单价", { exact: true }).fill("0.10");
  await click("添加明细");
  await pick(3, "工业电缆");
  await page.getByLabel("数量", { exact: true }).last().fill("2");
  await page.getByLabel("单价", { exact: true }).last().fill("19.99");
  await input("订单备注", "到货前请联系仓库");
  await text("¥ 40.28").waitFor();
  await click("保存草稿");
  await button("编辑草稿").waitFor();
  await page.reload();
  await text("¥ 40.28").waitFor();
  await page.getByRole("button", { name: /PO-/ }).click();
  await text("到货前请联系仓库").waitFor();
  await page.waitForTimeout(450);
  await page.screenshot({ path: "../.local/purchase.png" });
  await click("编辑草稿");
  await page.getByLabel("数量", { exact: true }).first().fill("5");
  await click("保存草稿");
  await page.locator(".order .total").getByText("¥ 40.48").waitFor();
  await click("关闭");
  await text("商品管理").click();
  await page
    .getByRole("row")
    .filter({ hasText: "精密轴承" })
    .getByText("编辑")
    .click();
  await page.locator(".el-switch").click();
  await click("保存");
  await text("停用").waitFor();
  await text("采购订单").click();
  await click("编辑");
  await click("保存草稿");
  await text("商品已停用，请重新选择").waitFor();
  await click("取消");
  await click("新建采购单");
  const product = page.locator(".order .el-select").nth(2);
  await product.click();
  const list = await product
    .locator("[role=combobox]")
    .getAttribute("aria-controls");
  await page
    .locator("#" + list + " .el-select-dropdown__item")
    .filter({ hasText: "工业电缆" })
    .waitFor();
  assert.equal(
    await page
      .locator("#" + list + " .el-select-dropdown__item")
      .filter({ hasText: "精密轴承" })
      .count(),
    0,
  );
  assert.deepEqual(failures, []);
  console.log("M2 Chrome passed");
} catch (e) {
  console.log((await page.locator("body").innerText()).slice(-700), failures);
  throw e;
} finally {
  await browser.close();
}
