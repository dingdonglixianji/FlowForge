<script setup lang="ts">
import { onMounted, ref } from "vue";
import { useRoute } from "vue-router";
import { useSession } from "./session";
const route = useRoute(),
  session = useSession();
const audit = route.path === "/audit-logs";
const actions: Record<string, string> = {
  PUBLISH: "发布流程",
  SUBMIT: "提交单据",
  WITHDRAW: "撤回",
  REVISE: "修订",
  APPROVE: "通过",
  REJECT: "拒绝",
  RECEIVE: "收货",
  SHIP: "出库",
  CANCEL: "取消",
};
const empty = { actor: "", action: "", resource: "", traceId: "" };
const filters = ref({ ...empty });
const onlyUnread = ref(route.query.unread === "1");
type Row = {
  id: string;
  createdAt: string;
  seen: boolean;
  message: string;
  action: string;
  actor: string;
  resource: string;
  traceId: string;
};
type Result = { items: Row[]; total: number; unread?: number };
const result = ref<Result>(),
  page = ref(1),
  busy = ref(false);
const time = (s: string) =>
  new Date(s).toLocaleString("zh-CN", {
    timeZone: "Asia/Shanghai",
    hour12: false,
  });
async function load(n = 1) {
  if (busy.value) return;
  busy.value = true;
  try {
    const q = new URLSearchParams(
      audit ? filters.value : { onlyUnread: String(onlyUnread.value) },
    );
    q.set("page", String(n));
    const data = await session.api<Result>(route.path.slice(1) + "?" + q);
    result.value = data;
    page.value = n;
  } catch {
    result.value = undefined;
  } finally {
    busy.value = false;
  }
}
async function read(id: string) {
  try {
    await session.api("notifications/" + id + "/read", {});
    await load(
      onlyUnread.value && result.value?.items.length === 1
        ? Math.max(1, page.value - 1)
        : page.value,
    );
  } catch {}
}
onMounted(() => load());
</script>
<template>
  <article>
    <div class="bar">
      <h1>{{ audit ? "操作审计" : "站内通知" }}</h1>
      <el-button :loading="busy" @click="load(page)">刷新</el-button>
    </div>
    <section class="sheet" v-loading="busy">
      <form v-if="audit" class="tools bar" @submit.prevent="load()">
        <el-select
          v-model="filters.action"
          value-on-clear=""
          clearable
          placeholder="全部动作"
          ><el-option
            v-for="(label, key) in actions"
            :key="key"
            :label="label"
            :value="key"
        /></el-select>
        <el-input
          v-model.trim="filters.actor"
          clearable
          placeholder="操作人邮箱"
        />
        <el-input
          v-model.trim="filters.resource"
          clearable
          placeholder="资源路径"
        />
        <el-input
          v-model.trim="filters.traceId"
          clearable
          placeholder="追踪 ID"
        />
        <el-button native-type="submit" type="primary" :disabled="busy"
          >查询</el-button
        >
        <el-button
          :disabled="busy"
          @click="
            filters = { ...empty };
            load();
          "
          >重置</el-button
        >
      </form>
      <div v-else class="tools bar">
        <el-checkbox v-model="onlyUnread" @change="load()">仅看未读</el-checkbox
        ><span v-if="result">未读 {{ result.unread }} 条</span>
      </div>
      <p v-if="!result && !busy" role="alert" class="tools">
        加载失败，请点击刷新后重试。
      </p>
      <el-table
        v-if="result"
        :data="result.items"
        :empty-text="
          audit
            ? '暂无匹配的操作记录'
            : onlyUnread
              ? '没有未读通知'
              : '暂无站内通知'
        "
      >
        <el-table-column label="时间（上海）" width="195"
          ><template #default="{ row }">{{
            time(row.createdAt)
          }}</template></el-table-column
        >
        <template v-if="audit">
          <el-table-column label="操作人" prop="actor" min-width="185" />
          <el-table-column label="动作" width="106"
            ><template #default="{ row }">{{
              actions[row.action] || row.action
            }}</template></el-table-column
          >
          <el-table-column label="资源" min-width="160"
            ><template #default="{ row }">
              <router-link
                v-if="/^(purchase|sales)\/[0-9]+/.test(row.resource)"
                :to="
                  (row.resource.startsWith('purchase/')
                    ? '/purchases'
                    : '/sales') +
                  '?id=' +
                  row.resource.split('/')[1]
                "
                >{{ row.resource }}</router-link><span v-else>{{
                row.resource
              }}</span>
            </template></el-table-column
          >
          <el-table-column label="追踪 ID" prop="traceId" min-width="190" />
        </template>
        <template v-else>
          <el-table-column label="通知内容" prop="message" min-width="260" />
          <el-table-column label="状态" width="130"
            ><template #default="{ row }"
              ><span v-if="row.seen">已读</span
              ><el-button v-else link type="primary" @click="read(row.id)"
                >标为已读</el-button
              ></template
            ></el-table-column
          >
        </template>
      </el-table>
      <el-pagination
        v-if="result"
        :current-page="page"
        :page-size="20"
        :total="result.total"
        layout="total,prev,pager,next"
        @current-change="load"
      />
    </section>
  </article>
</template>
<style scoped>
.tools .el-input {
  width: 190px;
}
a {
  color: #2255d4;
  text-decoration: none;
}
</style>
