<script setup lang="ts">
import { computed, ref, onMounted } from "vue";
import { useSession } from "./session";
import { useRoute } from "vue-router";
import { ElMessage } from "element-plus";
import { Plus, Search } from "lucide-vue-next";
type Row = {
  id: string;
  name: string;
  sku: string;
  unit: string;
  active: boolean;
  version: number;
  email: string;
  roleIds: string;
  roles: string;
  permissions: string;
  code: string;
};
type Page = { items: Row[]; total: number };
const session = useSession();
const kind = useRoute().path.slice(1);
const product = kind === "products",
  member = kind === "members";
const title = product ? "商品" : member ? "成员" : "角色";
const write = !product || session.me!.permissions.includes("product.write");
const rows = ref<Row[]>([]),
  roles = ref<Row[]>([]),
  total = ref(0),
  page = ref(1),
  query = ref(""),
  filter = ref("");
const open = ref(false),
  busy = ref(false),
  loading = ref(false),
  editing = ref("");
const blank = () => ({
  sku: "",
  name: "",
  unit: "件",
  active: true,
  version: 0,
  email: "",
  roleIds: [] as string[],
  permissions: ["product.read"],
});
const form = ref(blank());
const grants: Record<string, string> = {
  "product.read": "查看商品",
  "product.write": "维护商品",
  "org.manage": "管理成员与角色",
  "warehouse.read": "查看仓库",
  "warehouse.write": "维护仓库",
  "supplier.read": "查看供应商",
  "supplier.write": "维护供应商",
  "customer.read": "查看客户",
  "customer.write": "维护客户",
  "purchase.write": "维护本人采购草稿",
  "purchase.all": "查看全企业采购单",
  "sales.write": "维护本人销售单",
  "sales.all": "查看全企业销售单",
  "audit.read": "查询企业操作审计",
  "inventory.read": "核对库存和已过账单据",
  "inventory.post": "执行收货与出库",
};
const offset = computed(() => (page.value - 1) * 10);
let seq = 0;
async function load(reset = false) {
  if (reset) page.value = 1;
  const n = ++seq;
  loading.value = true;
  try {
    const data = await session.api<Page>(
      kind +
        (product
          ? "?size=10&page=" +
            page.value +
            "&q=" +
            encodeURIComponent(query.value) +
            "&active=" +
            filter.value
          : ""),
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
onMounted(async () => {
  if (!product && !session.me?.permissions.includes("org.manage")) {
    location.hash = "/products";
    return;
  }
  await load();
  if (member)
    try {
      roles.value = (await session.api<Page>("roles")).items;
    } catch {}
});
function edit(row?: Row) {
  editing.value = row?.id ?? "";
  form.value = row
    ? {
        ...blank(),
        ...row,
        active: !!row.active,
        roleIds: row.roleIds?.split(",") ?? [],
        permissions: row.permissions?.split(",") ?? [],
      }
    : blank();
  open.value = true;
}
async function save() {
  if (busy.value) return;
  busy.value = true;
  const { name, unit, sku, active, version, email, roleIds, permissions } =
    form.value;
  try {
    await session.api(
      kind + (editing.value ? "/" + editing.value : ""),
      product
        ? { name, unit, sku, active, version }
        : member
          ? { email, roleIds, active }
          : { name, permissions },
      editing.value ? "PUT" : "POST",
    );
    open.value = false;
    ElMessage.success(title + "已保存");
    if (member || !product) {
      location.reload();
      return;
    }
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
      <h2>{{ product ? "商品管理" : member ? "企业成员" : "角色权限" }}</h2>
      <el-button v-if="write" type="primary" @click="edit()"
        ><Plus :size="17" />新增{{ title }}</el-button
      >
    </div>
    <section class="sheet">
      <div class="bar tools">
        <template v-if="product"
          ><el-input
            clearable
            v-model="query"
            placeholder="搜索商品名称或 SKU"
            @clear="load(true)"
            @keyup.enter="load(true)"
            ><template #prefix><Search :size="16" /></template
          ></el-input>
          <el-select
            v-model="filter"
            placeholder="全部状态"
            @change="load(true)"
            ><el-option label="全部状态" value="" /><el-option
              label="启用"
              value="true" /><el-option label="停用" value="false"
          /></el-select>
          <el-button @click="load(true)">查询</el-button></template
        >
        <span
          >共 {{ total }}
          {{ product ? "种商品" : member ? "名成员" : "个角色" }}</span
        >
      </div>
      <el-table
        :data="product ? rows : rows.slice(offset, offset + 10)"
        v-loading="loading"
        :empty-text="
          query || filter ? '没有匹配的商品，请调整筛选条件' : '暂无记录'
        "
      >
        <template v-if="product"
          ><el-table-column
            prop="sku"
            label="商品编码 / SKU"
            min-width="155" /><el-table-column
            prop="name"
            label="商品名称"
            min-width="180" /><el-table-column
            prop="unit"
            label="单位"
            width="85"
        /></template>
        <template v-else-if="member"
          ><el-table-column
            prop="email"
            label="成员邮箱"
            min-width="220" /><el-table-column
            prop="roles"
            label="企业角色"
            min-width="150"
        /></template>
        <template v-else
          ><el-table-column
            prop="name"
            label="角色名称"
            min-width="140"
          /><el-table-column label="授权范围" min-width="230"
            ><template #default="{ row }">{{
              row.permissions
                .split(",")
                .map((p: string) => grants[p])
                .join("、")
            }}</template></el-table-column
          ></template
        >
        <el-table-column v-if="product || member" label="状态" width="110"
          ><template #default="{ row }"
            ><el-tag :type="row.active ? 'success' : 'info'">{{
              row.active ? "启用" : "停用"
            }}</el-tag></template
          ></el-table-column
        >
        <el-table-column v-if="write" label="操作" width="100" fixed="right"
          ><template #default="{ row }"
            ><el-button
              link
              type="primary"
              @click="edit(row)"
              :disabled="row.code === 'ADMIN'"
              >{{ row.code === "ADMIN" ? "系统保留" : "编辑" }}</el-button
            ></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        v-model:current-page="page"
        :total="total"
        layout="prev,pager,next"
        @current-change="() => product && load()"
      />
    </section>
    <el-drawer
      v-model="open"
      :title="(editing ? '编辑' : '新增') + title"
      size="min(430px,100%)"
    >
      <form @submit.prevent="save">
        <label v-if="product"
          >商品编码 / SKU<input required v-model.trim="form.sku" maxlength="48"
        /></label>
        <label v-if="!member"
          >{{ title }}名称<input
            required
            v-model.trim="form.name"
            :maxlength="product ? 100 : 32"
        /></label>
        <label v-if="product"
          >单位<input required v-model.trim="form.unit" maxlength="12"
        /></label>
        <template v-else-if="member"
          ><label
            >已注册邮箱<input
              type="email"
              required
              v-model.trim="form.email"
              :disabled="!!editing"
          /></label>
          <label
            >企业角色<el-select
              multiple
              v-model="form.roleIds"
              placeholder="至少选择一个角色"
              ><el-option
                v-for="role in roles"
                :key="role.id"
                :label="role.name"
                :value="role.id" /></el-select></label
        ></template>
        <el-checkbox-group v-else v-model="form.permissions"
          ><el-checkbox
            v-for="(label, key) in grants"
            :key="key"
            :value="key"
            :disabled="key === 'product.read'"
            >{{ label }}</el-checkbox
          ></el-checkbox-group
        >
        <div v-if="product || member">
          启用 <el-switch v-model="form.active" />
        </div>
        <div class="actions">
          <el-button @click="open = false">取消</el-button
          ><el-button
            type="primary"
            native-type="submit"
            :loading="busy"
            :disabled="member && !form.roleIds.length"
            >保存</el-button
          >
        </div>
      </form></el-drawer
    >
  </article>
</template>
