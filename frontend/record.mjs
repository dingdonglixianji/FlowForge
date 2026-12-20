import { mkdir, writeFile } from "node:fs/promises";
import { setTimeout as wait } from "node:timers/promises";
import assert from "node:assert/strict";

const button = (p, name) =>
  p.getByRole("button", { name, exact: true }).first();
async function click(p, name) {
  const b = button(p, name);
  await b.hover();
  await wait(480);
  await b.click();
}
const visible = (p, text) =>
  p.getByText(text, { exact: true }).first().waitFor();
export async function record({
  admin,
  buyer,
  seller,
  lead,
  finance,
  store,
  b,
  A,
  stock,
}) {
  const dir = "../.local/movie-" + Date.now();
  await mkdir(dir);
  console.log(dir);
  const scenes = [];
  // Capture only the application viewport. Each chapter is retimed to ten seconds.
  async function shot(p, caption, action) {
    const id = scenes.length + 1;
    console.log(id, caption);
    await p.locator("article").waitFor();
    await p.mouse.move(0, 0);
    await wait(350);
    const frames = [];
    let stop = false;
    const start = performance.now();
    const capture = (async () => {
      while (!stop) {
        const frame = id + "-" + frames.length + ".jpg";
        await p.screenshot({
          path: dir + "/" + frame,
          type: "jpeg",
          quality: 94,
          timeout: 6000,
        });
        frames.push({ frame, at: performance.now() - start });
        await wait(50);
      }
    })();
    try {
      await wait(750);
      await action();
      await wait(1050);
    } finally {
      stop = true;
      await capture;
    }
    scenes.push({ caption, frames });
    await writeFile(dir + "/scenes.json", JSON.stringify(scenes));
  }
  const po = await A.purchase(buyer, 20, "600.00");
  const w = await admin.view("workflows");
  await button(w, "发布").waitFor();
  await shot(
    w,
    "企业 A 管理员    /    一万元以下由主管审批，达到一万元追加财务审批",
    async () => {
      await click(w, "发布");
      await visible(w, "V1 生效中");
    },
  );
  const p = await buyer.view("purchases");
  await shot(
    p,
    "采购员    /    核对采购草稿：伺服电机 20 台，单价 600 元，合计 12,000 元",
    async () => {
      await click(p, po.orderNo);
      await button(p, "提交审批").waitFor();
    },
  );
  await shot(p, "采购员    /    提交后锁定 V1 流程与本轮明细快照", async () => {
    await click(p, "提交审批");
    await button(p, "撤回申请").waitFor();
  });
  const l = await lead.view("tasks");
  await shot(
    l,
    "主管    /    从我的待办查看采购快照，核对数量和报价",
    async () => {
      await click(l, "去审批");
      await l
        .locator("textarea")
        .pressSequentially("数量及报价已核实", { delay: 110 });
    },
  );
  await shot(
    l,
    "主管    /    通过第一节点，12,000 元采购单仍需财务批准",
    async () => {
      await click(l, "通过");
      await visible(l, "审批已通过");
    },
  );
  const f = await finance.view("dashboard");
  await shot(
    f,
    "财务    /    工作台收到待办，站内通知仅对收件人可见",
    async () => {
      await f.getByRole("link", { name: /未读通知/ }).click();
      await click(f, "标为已读");
      await visible(f, "没有未读通知");
    },
  );
  await shot(f, "财务    /    审批中心展示上一节点的审核意见", async () => {
    await f.getByRole("link", { name: "审批中心" }).click();
    await click(f, "去审批");
    await visible(f, "数量及报价已核实");
  });
  const inv = await store.view("inventory");
  await shot(
    inv,
    "仓管    /    审批中没有余额和库存流水，M01 当前库存为 0",
    async () => {
      assert.equal(await stock(store), 0);
      await click(inv, "库存流水");
      await visible(inv, "暂无匹配流水");
    },
  );
  await shot(f, "财务    /    核准预算后通过，批准本身不增加库存", async () => {
    await f.locator("textarea").pressSequentially("预算已确认", { delay: 120 });
    await click(f, "通过");
    await visible(f, "审批已通过");
    assert.equal(await stock(store), 0);
  });
  const r = await store.view("dashboard");
  await shot(
    r,
    "仓管    /    从待收货进入已批准的采购单，确认仓库和实收数量",
    async () => {
      await r.getByRole("link", { name: /待收货/ }).click();
      await click(r, "详情");
      await click(r, "确认收货");
      await r.locator(".el-message-box").waitFor();
    },
  );
  await shot(r, "仓管    /    确认整单入库，上海中心仓现存 20 台", async () => {
    await r
      .locator(".el-message-box")
      .getByRole("button", { name: "确认入库" })
      .click();
    await visible(r, "采购单状态已更新");
    assert.equal(await stock(store), 20);
    await r.goto("/#/inventory");
    await visible(r, "20 台");
  });
  const so = await A.sale(seller);
  const s = await seller.view("sales");
  await shot(
    s,
    "销售员    /    提交 6 台销售单，待出库期间不预扣库存",
    async () => {
      await click(s, so.orderNo);
      await click(s, "提交销售单");
      await visible(s, "销售单状态已更新");
      assert.equal(await stock(store), 20);
    },
  );
  const out = await store.view("sales");
  await shot(
    out,
    "仓管    /    出库前再次核对单号、商品数量与仓库",
    async () => {
      await click(out, "详情");
      await click(out, "确认出库");
      await out.locator(".el-message-box").waitFor();
    },
  );
  let res;
  await shot(
    out,
    "仓管    /    出库 6 台，余额从 20 台变为 14 台",
    async () => {
      const posted = out.waitForResponse((x) => x.url().endsWith("/ship"));
      await out
        .locator(".el-message-box")
        .getByRole("button", { name: "确认出库" })
        .click();
      res = await posted;
      assert.equal(res.status(), 200);
      await visible(out, "销售单状态已更新");
      await out.goto("/#/inventory");
      await visible(out, "14 台");
    },
  );
  await shot(
    out,
    "幂等验证    /    重放同一出库请求，余额仍为 14 台，流水只有两笔",
    async () => {
      const req = res.request(),
        replay = await out.request.post(req.url(), {
          headers: req.headers(),
          data: req.postData(),
        });
      assert.equal(replay.status(), 200);
      assert.deepEqual(await replay.json(), await res.json());
      await click(out, "刷新");
      await click(out, "查看流水");
      await visible(out, "共 2 条记录");
      assert.equal(await stock(store), 14);
    },
  );
  const a = await admin.view("inventory");
  async function change(name) {
    await a.locator("header .el-select").click();
    await a
      .locator(".el-select-dropdown__item")
      .filter({ hasText: name })
      .click();
    await a.getByRole("heading", { name: "数据工作台" }).waitFor();
    await a.getByRole("link", { name: "库存管理" }).click();
  }
  await shot(
    a,
    "租户隔离    /    切换到企业 B，同一 SKU 在北京中心仓独立持有 1 台",
    async () => {
      await visible(a, "14 台");
      await change("北辰工业 B");
      await visible(a, "1 台");
    },
  );
  await shot(
    a,
    "企业 B 审计员    /    请求企业 A 的采购详情，服务端返回 HTTP 404",
    async () => {
      const result = a.waitForResponse((x) =>
        x.url().endsWith("/purchases/" + po.id),
      );
      await a.goto("/#/purchases?id=" + po.id);
      assert.equal((await result).status(), 404);
      await visible(a, "单据不存在");
    },
  );
  await shot(
    a,
    "回到企业 A    /    从入库流水追溯采购单、申请人和两级审批记录",
    async () => {
      await change("海川制造 A");
      await click(a, "查看流水");
      await a.getByRole("link", { name: po.orderNo }).click();
      await a.getByText("预算已确认", { exact: true }).scrollIntoViewIfNeeded();
    },
  );
  assert.equal(scenes.length, 18);
  console.log("18 chapters verified");
}
