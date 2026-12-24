<script setup lang="ts">
import { ref, onMounted } from "vue";
import { useRoute } from "vue-router";
import { ElMessage } from "element-plus";
import { Plus, Search } from "lucide-vue-next";
import { useSession } from "./session";
const session = useSession();
const key = useRoute().path.slice(1, -1);
const title =
  key === "warehouse" ? "仓库" : key === "supplier" ? "供应商" : "客户";
const resource = key === "warehouse" ? "warehouses" : "partners";
const kind = key === "warehouse" ? undefined : key.toUpperCase();
const write = session.me!.permissions.includes(key + ".write");
const blank = () => ({
  code: "",
  name: "",
  address: "",
  phone: "",
  contact: "",
  active: true,
  version: 0,
  kind,
});
type Entry = ReturnType<typeof blank> & { id: string };
const rows = ref<Entry[]>([]),
  form = ref(blank()),
  editing = ref(""),
  open = ref(false);
const total = ref(0),
  page = ref(1),
  filter = ref(""),
  q = ref(""),
  loading = ref(false),
  busy = ref(false);
let seq = 0;
async function load(reset = false) {
  if (reset) page.value = 1;
  const n = ++seq;
  loading.value = true;
  try {
    const params = new URLSearchParams({
      page: String(page.value),
      size: "10",
      q: q.value,
      active: filter.value,
    });
    if (kind) params.set("kind", kind);
    const data = await session.api<{ items: Entry[]; total: number }>(
      resource + "?" + params,
    );
    if (n === seq) {
      rows.value = data.items;
      total.value = data.total;
    }
  } catch {
    if (n === seq) {
      rows.value = [];
      total.value = 0;
    }
  } finally {
    if (n === seq) loading.value = false;
  }
}
onMounted(() => load());
function edit(row?: Entry) {
  editing.value = row?.id ?? "";
  form.value = blank();
  if (row) {
    const { id, ...fields } = row;
    form.value = fields;
  }
  open.value = true;
}
async function save() {
  if (busy.value) return;
  busy.value = true;
  try {
    await session.api(
      resource + (editing.value ? "/" + editing.value : ""),
      form.value,
      editing.value ? "PUT" : "POST",
    );
    open.value = false;
    ElMessage.success(title + "已保存");
    await load(!editing.value);
  } catch {
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <article>
    <div class="bar">
      <h2>{{ title }}管理</h2>
      <el-button v-if="write" type="primary" @click="edit()"
        ><Plus :size="17" />新增{{ title }}</el-button
      >
    </div>
    <section class="sheet">
      <div class="bar tools">
        <el-input
          clearable
          v-model="q"
          placeholder="搜索名称或编码"
          @clear="load(true)"
          @keyup.enter="load(true)"
          ><template #prefix><Search :size="16" /></template
        ></el-input>
        <el-select v-model="filter" placeholder="全部状态" @change="load(true)"
          ><el-option label="全部状态" value="" /><el-option
            label="启用"
            value="true" /><el-option label="停用" value="false"
        /></el-select>
        <el-button @click="load(true)">查询</el-button
        ><span>共 {{ total }} 条记录</span>
      </div>
      <el-table :data="rows" v-loading="loading" empty-text="暂无匹配的资料">
        <el-table-column
          prop="code"
          label="编码"
          min-width="120"
        /><el-table-column
          prop="name"
          :label="title + '名称'"
          min-width="175"
        />
        <el-table-column
          prop="contact"
          label="联系人"
          min-width="112"
        /><el-table-column prop="phone" label="联系电话" min-width="145" />
        <el-table-column
          prop="address"
          label="地址"
          min-width="165"
          show-overflow-tooltip
        />
        <el-table-column label="状态" width="95"
          ><template #default="{ row }"
            ><el-tag :type="row.active ? 'success' : 'info'">{{
              row.active ? "启用" : "停用"
            }}</el-tag></template
          ></el-table-column
        >
        <el-table-column v-if="write" label="操作" width="90" fixed="right"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="edit(row)"
              >编辑</el-button
            ></template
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
      :title="(editing ? '编辑' : '新增') + title"
      size="min(440px,100%)"
    >
      <form @submit.prevent="save">
        <label
          >{{ title }}编码<input
            required
            maxlength="48"
            v-model.trim="form.code"
        /></label>
        <label
          >{{ title }}名称<input
            required
            maxlength="100"
            v-model.trim="form.name"
        /></label>
        <label
          >联系人<input maxlength="48" v-model.trim="form.contact"
        /></label>
        <label
          >联系电话<input maxlength="32" type="tel" v-model.trim="form.phone"
        /></label>
        <label>地址<input maxlength="200" v-model.trim="form.address" /></label>
        启用 <el-switch v-model="form.active" />
        <div class="actions">
          <el-button @click="open = false">取消</el-button
          ><el-button type="primary" native-type="submit" :loading="busy"
            >保存</el-button
          >
        </div>
      </form></el-drawer
    >
  </article>
</template>
