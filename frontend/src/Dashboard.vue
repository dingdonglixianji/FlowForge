<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { useSession } from "./session";
import { ChevronRight, RefreshCw } from "lucide-vue-next";
type Day = { dayLabel: string; inbound: number; outbound: number };
type Summary = {
  pending: number;
  receive?: number;
  ship?: number;
  unread: number;
  days?: Day[];
};
const session = useSession(),
  data = ref<Summary>(),
  busy = ref(false);
const links = [
  ["pending", "我的待办", "/tasks"],
  ["receive", "待收货", "/purchases?status=APPROVED"],
  ["ship", "待出库", "/sales?status=READY"],
  ["unread", "未读通知", "/notifications?unread=1"],
] as const;
const sums = computed(() =>
  data.value?.days?.reduce(
    (acc, d) => ({
      inbound: acc.inbound + d.inbound,
      outbound: acc.outbound + d.outbound,
    }),
    { inbound: 0, outbound: 0 },
  ),
);
const peak = computed(() =>
  Math.max(
    0,
    ...(data.value?.days ?? []).flatMap((d) => [d.inbound, d.outbound]),
  ),
);
async function load() {
  busy.value = true;
  try {
    data.value = await session.api<Summary>("dashboard");
  } catch {
    data.value = undefined;
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <article>
    <div class="bar">
      <h1>数据工作台</h1>
      <el-button :loading="busy" @click="load"
        ><RefreshCw :size="15" />　刷新</el-button
      >
    </div>
    <template v-if="data">
      <section class="sheet queue">
        <template v-for="[key, label, path] in links" :key="key">
          <router-link v-if="data[key] != null" :to="path"
            >{{ label }}<ChevronRight :size="17" /><b>{{
              data[key]
            }}</b></router-link
          >
        </template>
      </section>
      <p
        v-if="!data.pending && !data.receive && !data.ship && !data.unread"
        class="quiet"
      >
        当前没有待处理事项
      </p>
      <section v-if="data.days" class="sheet chart">
        <div class="bar">
          <h2>近七日出入库</h2>
          <router-link to="/inventory?view=movements">核对库存流水</router-link>
        </div>
        <p>按上海时间统计各仓库的过账数量，跨商品汇总</p>
        <template v-if="peak">
          <div class="line">
            <span>日期</span><span>入库数量 · 共 {{ sums?.inbound }}</span
            ><span>出库数量 · 共 {{ sums?.outbound }}</span>
          </div>
          <div v-for="d in data.days" :key="d.dayLabel" class="line">
            <time>{{ d.dayLabel.slice(5) }}</time>
            <div v-for="key in ['inbound', 'outbound'] as const" :key="key">
              <i
                :class="key"
                :style="{ width: (d[key] / peak) * 75 + '%' }"
              />{{ d[key] }}
            </div>
          </div>
        </template>
        <p v-else class="empty">
          近七日暂无库存流水，确认收货或出库后将在这里显示。
        </p>
      </section>
    </template>
    <p v-else-if="!busy" class="quiet">工作台加载失败，请刷新重试。</p>
  </article>
</template>
<style scoped>
.queue {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(165px, 100%), 1fr));
}
a {
  text-decoration: none;
  color: #2255d4;
}
.queue a {
  padding: 22px 26px;
  color: #465d7e;
  border-right: 1px solid #e4eaf3;
}
.queue a:hover {
  background: #eff5ff;
}
.queue svg {
  float: right;
}
b {
  display: block;
  color: #163768;
  font: 600 34px "Segoe UI";
  margin-top: 9px;
}
.chart {
  padding: 24px;
}
h2 {
  font-size: 18px;
}
p,
.line span {
  color: #607694;
}
p {
  margin: 10px 0 18px;
}
.line {
  display: grid;
  grid-template-columns: 15% 42% 43%;
  padding: 12px 0;
  border-top: 1px solid #edf1f6;
  font-variant-numeric: tabular-nums;
}
.line div {
  display: flex;
  gap: 10px;
  align-items: center;
}
i {
  height: 12px;
  background: #3168db;
  border-radius: 2px;
}
.outbound {
  background: #098474;
}
.empty {
  text-align: center;
  padding: 55px 0;
}
.quiet {
  margin-top: 18px;
}
</style>
