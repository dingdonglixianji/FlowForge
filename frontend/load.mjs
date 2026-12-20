import { writeFile, mkdir } from "node:fs/promises";
import os from "node:os";
import assert from "node:assert/strict";

async function pool(count, workers, fn) {
  let next = 0;
  await Promise.all(
    Array.from({ length: workers }, async () => {
      while (next < count) await fn(next++);
    }),
  );
}
export async function benchmark({
  admin,
  buyer,
  seller,
  lead,
  store,
  A,
  approve,
  submit,
  receive,
  stock,
}) {
  const count = 320,
    concurrency = 16;
  const out = "../.local/load-" + Date.now();
  await mkdir(out);
  const result = {
    time: new Date(),
    cpu: os.cpus()[0].model,
    threads: os.cpus().length,
    ram: os.totalmem(),
    os: os.release(),
    node: process.version,
    tenant: admin.tenant,
    count,
    concurrency,
    tests: [],
  };
  console.log(out, admin.tenant);
  await A.publish();
  const po = await A.purchase(buyer, count * 6, "1.00");
  await submit(buyer, po);
  await approve(lead, po);
  await receive(store, po);
  const orders = [];
  await pool(count, 6, async () => {
    const so = await A.sale(seller);
    orders.push(
      await seller.api("sales/" + so.id + "/submit", { version: so.version }),
    );
  });
  const send = await store.client(),
    query = await admin.client();
  async function measure(name, n, workers, fn, duration = 0) {
    const rows = [];
    const start = performance.now();
    async function sample(i) {
      const t = performance.now();
      let status = 0;
      try {
        const res = await fn(i);
        status = res.status();
        await res.json();
        await res.dispose();
      } catch {
        status = -1;
      }
      rows.push({ i, startMs: t - start, ms: performance.now() - t, status });
    }
    if (duration) {
      let next = 0;
      await Promise.all(
        Array.from({ length: workers }, async () => {
          while (performance.now() - start < duration) await sample(next++);
        }),
      );
      n = rows.length;
    } else await pool(n, workers, sample);
    const durationMs = performance.now() - start;
    await writeFile(out + "/" + name + ".json", JSON.stringify(rows, null, 2));
    const sorted = rows.map((r) => r.ms).sort((a, b) => a - b);
    const stats = {
      name,
      n,
      workers,
      durationMs,
      rps: (1000 * n) / durationMs,
      p50: sorted[Math.ceil(0.5 * n) - 1],
      p95: sorted[Math.ceil(0.95 * n) - 1],
      errors: rows.filter((r) => r.status !== 200).length,
    };
    stats.errorRate = stats.errors / n;
    result.tests.push(stats);
    console.log(stats);
    await writeFile(out + "/summary.json", JSON.stringify(result, null, 2));
  }
  result.before = await stock(store);
  await measure("ship", count, concurrency, (i) =>
    send("sales/" + orders[i].id + "/ship", orders[i].version),
  );
  const movements = [];
  for (let page = 1; page <= Math.ceil((count + 1) / 100); page++)
    movements.push(
      ...(await store.api("inventory/movements?size=100&page=" + page)).items,
    );
  result.after = await stock(store);
  result.flows = movements.length;
  result.net = movements.reduce((s, r) => s + r.delta, 0);
  result.sources = new Set(movements.map((r) => r.source + r.orderId)).size;
  result.audit = (await admin.api("audit-logs?action=SHIP")).total;
  result.remaining = (await store.api("dashboard")).ship;
  const read = () => query("dashboard");
  await measure("warmup", 40, 4, read);
  for (const n of [1, 8, 16]) await measure("dashboard-" + n, 320, n, read);
  if (process.argv.includes("--sustain"))
    await measure("sustain", 0, 16, read, 30000);
  assert.deepEqual(
    [
      result.before,
      result.after,
      result.flows,
      result.net,
      result.sources,
      result.audit,
      result.remaining,
    ],
    [count * 6, 0, count + 1, 0, count + 1, count, 0],
  );
  assert(result.tests.every((r) => !r.errors));
  console.log("stock and HTTP checks passed");
}
