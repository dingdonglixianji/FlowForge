<script setup lang="ts">
import { ref, onMounted } from "vue";
import { ElMessage } from "element-plus";
import { RefreshCw } from "lucide-vue-next";
import { useSession } from "./session";
import { states, localTime, type Run } from "./approval";
import Timeline from "./Timeline.vue";
const tabs = { PENDING: "我的待办", DONE: "我的已办", MINE: "我发起的" };
const session = useSession();
const view = ref("PENDING"),
  page = ref(1),
  total = ref(0),
  rows = ref<Run[]>([]),
  selected = ref<Run>(),
  open = ref(false),
  comment = ref(""),
  busy = ref(false),
  loading = ref(false);
let seq = 0;
async function load(key = view.value, reset = false) {
  view.value = key;
  if (reset) page.value = 1;
  const n = ++seq;
  loading.value = true;
  rows.value = [];
  try {
    const data = await session.api<{ items: Run[]; total: number }>(
      "tasks?view=" + key + "&size=10&page=" + page.value,
    );
    if (n === seq) {
      rows.value = data.items;
      total.value = data.total;
    }
  } catch {
    total.value = 0;
  } finally {
    if (n === seq) loading.value = false;
  }
}
onMounted(() => load());
function show(run: Run) {
  selected.value = run;
  comment.value = "";
  open.value = true;
}
async function decide(decision: string) {
  if (!selected.value?.taskId || busy.value) return;
  if (decision === "REJECT" && !comment.value.trim())
    return ElMessage.warning("拒绝必须填写原因");
  busy.value = true;
  try {
    await session.api("tasks/" + selected.value.taskId + "/decision", {
      decision,
      comment: comment.value,
    });
    open.value = false;
    ElMessage.success(decision === "APPROVE" ? "审批已通过" : "已拒绝申请");
    await load(view.value, true);
  } catch {
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <article>
    <div class="bar">
      <h2>审批中心</h2>
      <el-button @click="load()"><RefreshCw :size="15" />刷新</el-button>
    </div>
    <section class="sheet">
      <div class="tabs">
        <button
          v-for="(label, key) in tabs"
          :key="key"
          :class="{ on: view === key }"
          @click="load(key, true)"
        >
          {{ label }}</button><span>共 {{ total }} 条</span>
      </div>
      <el-table v-loading="loading" :data="rows" empty-text="暂无审批记录">
        <el-table-column label="采购单 / 供应商" min-width="230"
          ><template #default="{ row }"
            >{{ row.snapshot.orderNo
            }}<small>{{ row.snapshot.supplierName }}</small></template
          ></el-table-column
        >
        <el-table-column label="申请人 / 提交时间" min-width="200"
          ><template #default="{ row }"
            >{{ row.snapshot.applicant
            }}<small>{{ localTime(row.startedAt) }}</small></template
          ></el-table-column
        >
        <el-table-column label="金额" align="right" min-width="135"
          ><template #default="{ row }"
            >¥ {{ row.snapshot.amount }}</template
          ></el-table-column
        >
        <el-table-column label="审批进度" min-width="160"
          ><template #default="{ row }"
            >{{ row.roleName || states[row.status]
            }}<small
              >V{{ row.version }} · 第 {{ row.roundNo }} 轮</small
            ></template
          ></el-table-column
        >
        <el-table-column label="操作" fixed="right" width="100"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="show(row)">{{
              row.taskId ? "去审批" : "查看"
            }}</el-button></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        v-model:current-page="page"
        :total="total"
        layout="prev,pager,next"
        @current-change="load()"
      />
    </section>
    <el-drawer
      v-model="open"
      :title="'采购审批 · ' + selected?.snapshot.orderNo"
      size="min(690px,100%)"
    >
      <template v-if="selected"
        ><Timeline :run="selected" expanded />
        <template v-if="selected.taskId">
          <label
            >审批意见<textarea
              v-model="comment"
              maxlength="500"
              rows="3"
              placeholder="拒绝时必须填写原因"
            ></textarea>
          </label>
          <div class="actions">
            <el-button
              type="danger"
              plain
              :disabled="busy"
              @click="decide('REJECT')"
              >拒绝</el-button
            ><el-button
              type="primary"
              :loading="busy"
              @click="decide('APPROVE')"
              >通过</el-button
            >
          </div>
        </template></template
      ></el-drawer
    >
  </article>
</template>
<style scoped>
.tabs {
  display: flex;
  gap: 18px;
  padding: 0 22px;
  align-items: center;
}
.tabs button {
  background: none;
  border: none;
  padding: 18px 0;
  border-bottom: 3px solid transparent;
  color: #526480;
}
.tabs button.on {
  color: #2255d4;
  border-color: currentColor;
  font-weight: 600;
}
.tabs span {
  margin-left: auto;
  color: #74829a;
}
small {
  display: block;
  color: #687997;
  margin-top: 6px;
}
textarea {
  display: block;
  width: 100%;
  padding: 12px;
  border: 1px solid #d8e1ef;
  border-radius: 7px;
  margin-top: 9px;
  font: inherit;
}
</style>
