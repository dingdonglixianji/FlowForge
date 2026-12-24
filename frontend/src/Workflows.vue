<script setup lang="ts">
import { computed, ref, onMounted } from "vue";
import { ArrowUp, ArrowDown, Trash2, Plus, GitBranch } from "lucide-vue-next";
import { ElMessage } from "element-plus";
import { useSession } from "./session";
import { localTime } from "./approval";
type Role = { id: string; name: string; code: string };
type Design = { threshold: string; low: string[]; high: string[] };
type Version = {
  id: string;
  version: number | null;
  publishedAt: string | null;
  design: Design;
};
const session = useSession();
const roles = ref<Role[]>([]),
  versions = ref<Version[]>([]),
  busy = ref(false);
const design = ref<Design>({ threshold: "10000.00", low: [], high: [] });
const branches = ["low", "high"] as const;
const preview = ref("12000.00");
function cents(x: string) {
  if (!/^\d{1,16}(\.\d{1,2})?$/.test(x)) return -1n;
  const [whole, part = ""] = x.split(".");
  return BigInt(whole + part.padEnd(2, "0"));
}
const path = computed(() =>
  cents(preview.value) >= cents(design.value.threshold) ? "high" : "low",
);
const label = (id: string) =>
  roles.value.find((r) => r.id === id)?.name ?? "角色不可用";
const route = (ids: string[]) => ids.map(label).join(" → ");
async function load() {
  versions.value = (await session.api<{ items: Version[] }>("workflows")).items;
}
function copy(d: Design) {
  design.value = { threshold: d.threshold, low: [...d.low], high: [...d.high] };
}
onMounted(async () => {
  try {
    roles.value = (await session.api<{ items: Role[] }>("roles")).items;
    await load();
    if (versions.value.length) copy(versions.value[0].design);
    else {
      const id = (code: string) => roles.value.find((r) => r.code === code)!.id;
      design.value.low = [id("LEAD")];
      design.value.high = [id("LEAD"), id("FINANCE")];
    }
  } catch {}
});
function move(arr: string[], i: number, delta: number) {
  arr.splice(i + delta, 0, ...arr.splice(i, 1));
}
async function save() {
  if (cents(design.value.threshold) <= 0n)
    return ElMessage.warning("阈值须大于零，最多保留两位小数");
  if (busy.value) return;
  busy.value = true;
  try {
    await session.api("workflows", design.value);
    await load();
    ElMessage.success("已保存为独立草稿，请在版本列表中发布");
  } catch {
  } finally {
    busy.value = false;
  }
}
async function publish(row: Version) {
  if (busy.value) return;
  busy.value = true;
  try {
    await session.api("workflows/" + row.id + "/publish", {});
    await load();
    ElMessage.success("新版本已生效，在途单据继续使用原版本");
  } catch {
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <article>
    <div class="bar">
      <h2>采购审批流程</h2>
      <el-button type="primary" :loading="busy" @click="save"
        >保存流程草稿</el-button
      >
    </div>
    <section class="sheet canvas">
      <div class="start">开始 · 采购员提交</div>
      <label class="gateNode"
        ><GitBranch :size="19" />金额阈值（元）<input
          aria-label="金额阈值"
          v-model.trim="design.threshold"
          inputmode="decimal"
      /></label>
      <div class="branches">
        <section
          v-for="key in branches"
          :key="key"
          :class="{ selected: key === path }"
        >
          <h3>{{ key === "low" ? "低于阈值" : "达到或超过阈值" }}</h3>
          <div v-for="(id, i) in design[key]" :key="i" class="node">
            <span>{{ i + 1 }}</span>
            <el-select v-model="design[key][i]" aria-label="审批角色"
              ><el-option
                v-for="role in roles"
                :key="role.id"
                :label="role.name"
                :value="role.id"
            /></el-select>
            <el-button
              link
              aria-label="上移"
              :disabled="!i"
              @click="move(design[key], i, -1)"
              ><ArrowUp :size="16"
            /></el-button>
            <el-button
              link
              aria-label="下移"
              :disabled="i === design[key].length - 1"
              @click="move(design[key], i, 1)"
              ><ArrowDown :size="16"
            /></el-button>
            <el-button
              link
              aria-label="删除节点"
              :disabled="design[key].length === 1"
              @click="design[key].splice(i, 1)"
              ><Trash2 :size="16"
            /></el-button>
          </div>
          <el-button
            link
            type="primary"
            :disabled="design[key].length >= 10"
            @click="design[key].push(roles[0].id)"
            ><Plus :size="16" />添加审批节点</el-button
          >
        </section>
      </div>
      <div class="start">结束 · 采购批准</div>
      <div class="preview">
        <label
          >试算金额（元）<input
            aria-label="试算金额"
            v-model.trim="preview"
            inputmode="decimal"
        /></label>
        <b>{{
          cents(preview) < 0n || cents(design.threshold) <= 0n
            ? "请检查金额"
            : route(design[path])
        }}</b>
      </div>
    </section>
    <h3>流程版本</h3>
    <p>发布只影响之后提交的采购单。载入版本可修改并另存为新草稿。</p>
    <section class="sheet">
      <div v-if="!versions.length" class="version">
        尚未保存流程，发布后才可提交采购单。
      </div>
      <div
        v-for="v in [...versions].sort(
          (a, b) => Number(!!a.version) - Number(!!b.version),
        )"
        :key="v.id"
        class="version"
      >
        <el-tag
          :type="
            !v.version
              ? 'warning'
              : v.version === versions[0].version
                ? 'success'
                : 'info'
          "
          >{{
            v.version
              ? "V" +
                v.version +
                (v.version === versions[0].version ? " 生效中" : " 历史")
              : "草稿 #" + v.id
          }}</el-tag
        >
        <div>
          ¥ {{ v.design.threshold
          }}<small>{{
            v.publishedAt ? localTime(v.publishedAt) : "未发布"
          }}</small>
        </div>
        <div>
          低于 · {{ route(v.design.low)
          }}<small>达到或超过 · {{ route(v.design.high) }}</small>
        </div>
        <el-button link type="primary" @click="copy(v.design)">载入</el-button>
        <el-button
          v-if="!v.version"
          :disabled="busy"
          type="primary"
          @click="publish(v)"
          >发布</el-button
        >
      </div>
    </section>
  </article>
</template>
<style scoped>
.canvas {
  padding: 25px 5%;
  text-align: center;
  background:
    radial-gradient(#dce5f6 0.85px, transparent 0.9px) 0 0/16px 16px,
    #fafcff;
}
.start,
.gateNode {
  background: white;
  border: 1px solid #ccdaee;
  border-radius: 22px;
  margin: auto;
  width: fit-content;
  padding: 10px 25px;
}
.gateNode,
.preview {
  display: flex;
  gap: 12px;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
}
.gateNode {
  margin: 20px auto 0;
  border-radius: 9px;
  color: #214ea8;
  font-weight: 600;
  position: relative;
}
.gateNode:before,
.branches:before,
.branches:after {
  content: "";
  position: absolute;
  left: 50%;
  top: -21px;
  width: 1px;
  height: 20px;
  background: #acc0df;
}
.branches {
  position: relative;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 22px;
  margin: 20px auto;
  border-top: 1px solid #acc0df;
  border-bottom: 1px solid #acc0df;
  padding: 12px 0;
}
.branches:after {
  top: 100%;
}
.branches section {
  background: white;
  border: 1px solid #d5dfed;
  padding: 16px;
  border-radius: 10px;
}
.branches section.selected {
  border-color: #3265d8;
  box-shadow: 0 0 0 3px #e1ebff;
}
.branches h3 {
  font-size: 14px;
  margin: 0 0 14px;
}
.node {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 14px;
}
.node span {
  color: #8192aa;
  margin-right: 8px;
}
.node button {
  margin: 0;
}
input {
  width: 126px;
  padding: 8px;
  border: 1px solid #ccd7eb;
  border-radius: 5px;
  font: inherit;
  color: #17345c;
}
.preview {
  background: #eaf1ff;
  margin-top: 20px;
  padding: 12px;
  border-radius: 6px;
}
.preview b {
  color: #1949ad;
}
.version {
  display: flex;
  align-items: center;
  padding: 18px 24px;
  gap: 22px;
  flex-wrap: wrap;
  border-bottom: 1px solid #e7edf6;
}
.version div:nth-child(3) {
  flex: 1;
  min-width: 160px;
}
small,
p {
  display: block;
  color: #62758e;
  margin-top: 6px;
}
@media (max-width: 980px) {
  .branches {
    grid-template-columns: 1fr;
  }
}
</style>
