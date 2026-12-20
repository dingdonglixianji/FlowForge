import { chromium } from "playwright";
import { randomUUID } from "node:crypto";
import { mkdir } from "node:fs/promises";
await mkdir("../.local", { recursive: true });
const browser = await chromium.launch({ channel: "chrome" });
const page = await browser.newPage({ viewport: { width: 1280, height: 800 } });
page.setDefaultTimeout(5500);
const click = (text) => page.getByText(text, { exact: true }).first().click();
const wait = (text) => page.getByText(text, { exact: true }).first().waitFor();
const input = (label, value) =>
  page
    .locator("form>label")
    .filter({ hasText: label })
    .locator("input")
    .fill(value);
const suffix = randomUUID().slice(0, 8);
const email = "a" + suffix + "@example.test";
const password = randomUUID();
async function register(name, user) {
  await click("首次使用？注册企业");
  await input("企业名称", name);
  await input("邮箱", user);
  await input("密码", password);
  await click("创建企业");
  await click("商品管理");
  await wait("新增商品");
}
async function create(name) {
  await click("新增商品");
  await input("商品编码", "W-100");
  await input("商品名称", name);
  await click("保存");
  await wait(name);
}
page.on("pageerror", (e) => console.error(e.message));
try {
  await page.goto("http://127.0.0.1:5174");
  await wait("数据库 正常");
  await page.screenshot({ path: "../.local/login.png" });
  await register("星河供应链", email);
  await create("精密轴承");
  await click("编辑");
  await page.locator(".el-switch").click();
  await click("保存");
  await wait("停用");
  await page.reload();
  await wait("精密轴承");
  await click("退出");
  await register("云帆科技", "b" + suffix + "@example.test");
  await create("温度传感器");
  await click("角色权限");
  await click("新增角色");
  await input("角色名称", "商品专员");
  await click("维护商品");
  await click("保存");
  await wait("商品专员");
  await click("企业成员");
  await click("新增成员");
  await input("已注册邮箱", email);
  await page.locator(".el-drawer .el-select").click();
  await page
    .locator(".el-select-dropdown__item")
    .filter({ hasText: "审计员" })
    .click();
  await page.keyboard.press("Escape");
  await click("保存");
  await wait(email);
  await click("退出");
  await input("邮箱", email);
  await input("密码", password);
  await click("登录");
  await click("商品管理");
  await wait("精密轴承");
  await page.locator("header .el-select").click();
  await page
    .locator(".el-select-dropdown__item")
    .filter({ hasText: "云帆科技" })
    .click();
  await page.getByRole("heading", { name: "数据工作台" }).waitFor();
  await click("商品管理");
  await wait("温度传感器");
  if (await page.getByRole("button", { name: "新增商品" }).count())
    throw Error("unexpected write access");
  await page.mouse.move(0, 0);
  await page.waitForTimeout(500);
  await page.screenshot({ path: "../.local/products.png" });
  console.log("Chrome smoke passed");
} catch (e) {
  console.log(await page.locator("body").innerText());
  throw e;
} finally {
  await browser.close();
}
