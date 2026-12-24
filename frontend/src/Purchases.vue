<script setup lang="ts">
import Timeline from "./Timeline.vue";
import { states, type Run } from "./approval";
const rounds = ref<Run[]>([]);
import { computed, onMounted, ref } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { useRoute } from "vue-router";
import { Plus, Search, Trash2 } from "lucide-vue-next";
import Picker from "./Picker.vue";
import { useSession } from "./session";

type Line = {
  productId: string;
  qty: number;
  unitPrice: string;
  sku: string;
  name: string;
  unit: string;
  subtotal?: string;
};
type Order = {
  customerId?: string;
  customerName?: string;
  cancelReason?: string;
  status: string;
  id: string;
  orderNo: string;
  own: boolean;
  applicant: string;
  updatedAt: string;
  amount: string;
  supplierId: string;
  supplierName: string;
  warehouseId: string;
  warehouseName: string;
  note: string;
  version: number;
  items: Line[];
};
const session = useSession();
const route = useRoute();
const sale = route.path === "/sales";
const resource = sale ? "sales" : "purchases";
const title = sale ? "销售" : "采购",
  party = sale ? "客户" : "供应商",
  direction = sale ? "出库" : "入库";
const can = (p: string) => session.me!.permissions.includes(p);
const write = can(sale ? "sales.write" : "purchase.write");
const post = can("inventory.post");
const pending = sale ? "READY" : "APPROVED";
const filter = ref(route.query.status === pending ? pending : "");
const statuses = sale
  ? ["DRAFT", "READY", "SHIPPED", "CANCELLED"]
  : [
      "DRAFT",
      "IN_REVIEW",
      "REJECTED",
      "WITHDRAWN",
      "APPROVED",
      "RECEIVED",
      "CANCELLED",
    ];
const requests = new Map<string, string>();
async function mutate<T>(path: string, body: unknown, method = "POST") {
  const fingerprint = JSON.stringify([method, path, body]);
  const key = requests.get(fingerprint) ?? crypto.randomUUID();
  requests.set(fingerprint, key);
  const data = await session.api<T>(path, body, method, key);
  requests.delete(fingerprint);
  return data;
}
function normalize(row: Order) {
  if (sale) {
    row.supplierId = row.customerId!;
    row.supplierName = row.customerName!;
  }
  return row;
}
const rows = ref<Order[]>([]),
  total = ref(0),
  page = ref(1),
  q = ref(""),
  loading = ref(false);
const open = ref(false),
  busy = ref(false),
  editing = ref(false);
const newLine = (): Line => ({
  productId: "",
  qty: 1,
  unitPrice: "0.00",
  name: "",
  sku: "",
  unit: "",
});
const blank = (): Order => ({
  status: "DRAFT",
  id: "",
  orderNo: "",
  own: true,
  applicant: "",
  updatedAt: "",
  amount: "0.00",
  supplierId: "",
  supplierName: "",
  warehouseId: "",
  warehouseName: "",
  note: "",
  version: 0,
  items: [newLine()],
});
const form = ref(blank());
const date = new Intl.DateTimeFormat("zh-CN", {
  timeZone: "Asia/Shanghai",
  dateStyle: "short",
  timeStyle: "short",
});
let seq = 0;
async function load(reset = false) {
  if (reset) page.value = 1;
  const n = ++seq;
  loading.value = true;
  try {
    const data = await session.api<{ items: Order[]; total: number }>(
      resource +
        "?status=" +
        filter.value +
        "&size=10&page=" +
        page.value +
        "&q=" +
        encodeURIComponent(q.value),
    );
    if (n === seq) {
      rows.value = data.items.map(normalize);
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
  await load();
  if (typeof route.query.id === "string") await show({ id: route.query.id });
});
async function show(row?: Pick<Order, "id">, edit = false) {
  try {
    form.value = row
      ? normalize(await session.api<Order>(resource + "/" + row.id))
      : blank();
    editing.value = edit;
    rounds.value =
      row && !sale && (can("purchase.all") || form.value.own)
        ? await session.api<Run[]>("purchases/" + row.id + "/history")
        : [];
    open.value = true;
  } catch {}
}
async function transition(action: string) {
  if (busy.value) return;
  busy.value = true;
  try {
    const current = form.value;
    const payload: { version: number; reason?: string } = {
      version: current.version,
    };
    if (action === "cancel") {
      const result = await ElMessageBox.prompt(
        "取消后无法继续收发货，请填写原因",
        "取消" + title + "单",
        {
          inputPattern: /\S/,
          inputErrorMessage: "请输入取消原因",
          confirmButtonText: "确认取消",
          cancelButtonText: "返回",
        },
      );
      payload.reason = result.value;
    }
    if (action === "receive" || action === "ship") {
      await ElMessageBox.confirm(
        current.orderNo +
          " · " +
          current.warehouseName +
          "，共 " +
          current.items.length +
          " 种商品" +
          (current.items.length === 1
            ? "（" +
              current.items[0].name +
              " " +
              current.items[0].qty +
              " " +
              current.items[0].unit +
              "）"
            : "") +
          "。确认后将整单" +
          direction +
          "，不可撤销。",
        "确认" + direction,
        {
          confirmButtonText: "确认" + direction,
          cancelButtonText: "返回",
          type: "warning",
        },
      );
    }
    await mutate(resource + "/" + current.id + "/" + action, payload);
    await show(form.value, action === "revise");
    await load();
    ElMessage.success(title + "单状态已更新");
  } catch {
  } finally {
    busy.value = false;
  }
}
// Preview in integer cents. Persisted amounts always come from the API.
function cents(line: Line) {
  if (
    !/^\d{1,16}(\.\d{1,2})?$/.test(line.unitPrice) ||
    !Number.isInteger(line.qty) ||
    line.qty < 1
  )
    return 0n;
  const [whole, part = ""] = line.unitPrice.split(".");
  return BigInt(whole + part.padEnd(2, "0")) * BigInt(line.qty);
}
function money(value: bigint) {
  return (
    (value / 100n).toLocaleString("zh-CN") +
    "." +
    String(value % 100n).padStart(2, "0")
  );
}
const sum = computed(() =>
  money(form.value.items.reduce((a, b) => a + cents(b), 0n)),
);
async function save() {
  if (busy.value) return;
  const { id, supplierId, warehouseId, note, version, items } = form.value;
  if (!supplierId || !warehouseId || items.some((i) => !i.productId))
    return ElMessage.warning("请选齐" + party + "、仓库和商品");
  if (new Set(items.map((i) => i.productId)).size !== items.length)
    return ElMessage.warning("同一商品不可重复，请合并数量");
  busy.value = true;
  try {
    const payload = {
      ...(sale ? { customerId: supplierId } : { supplierId }),
      warehouseId,
      note,
      version,
      items: items.map(({ productId, qty, unitPrice }) => ({
        productId,
        qty,
        unitPrice,
      })),
    };
    const result = await mutate<Order>(
      resource + (id ? "/" + id : ""),
      payload,
      id ? "PATCH" : "POST",
    );
    form.value = normalize(result);
    editing.value = false;
    ElMessage.success("草稿已保存");
    await load(!id);
  } catch {
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <article>
    <div class="bar">
      <h2>{{ title }}订单</h2>
      <el-button v-if="write" type="primary" @click="show(undefined, true)"
        ><Plus :size="17" />新建{{ title }}单</el-button
      >
    </div>
    <section class="sheet">
      <div class="bar tools">
        <el-input
          v-model="q"
          :placeholder="'搜索' + title + '单号或' + party"
          clearable
          @clear="load(true)"
          @keyup.enter="load(true)"
          ><template #prefix><Search :size="16" /></template
        ></el-input>
        <el-select v-model="filter" placeholder="全部状态" @change="load(true)"
          ><el-option label="全部状态" value="" /><el-option
            v-for="s in statuses"
            :key="s"
            :label="states[s]"
            :value="s"
        /></el-select>
        <el-button @click="load(true)">查询</el-button
        ><span>共 {{ total }} 张{{ title }}单</span>
      </div>
      <el-table
        :data="rows"
        v-loading="loading"
        :empty-text="'暂无' + title + '单'"
      >
        <el-table-column :label="title + '单号'" min-width="230"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="show(row)">{{
              row.orderNo
            }}</el-button></template
          ></el-table-column
        >
        <el-table-column
          :label="party + ' / ' + direction + '仓库'"
          min-width="165"
          ><template #default="{ row }"
            >{{ row.supplierName
            }}<small>{{ row.warehouseName }}</small></template
          ></el-table-column
        >
        <el-table-column :label="title + '金额'" min-width="142" align="right"
          ><template #default="{ row }"
            >¥ {{ row.amount }}</template
          ></el-table-column
        >
        <el-table-column label="申请人 / 更新时间" min-width="200"
          ><template #default="{ row }"
            >{{ row.applicant
            }}<small>{{
              date.format(new Date(row.updatedAt))
            }}</small></template
          ></el-table-column
        >
        <el-table-column label="状态" width="94"
          ><template #default="{ row }"
            ><el-tag
              :type="
                row.status === 'APPROVED'
                  ? 'success'
                  : row.status === 'REJECTED'
                    ? 'danger'
                    : row.status === 'IN_REVIEW'
                      ? 'primary'
                      : 'info'
              "
              >{{ states[row.status] }}</el-tag
            ></template
          ></el-table-column
        >
        <el-table-column label="操作" fixed="right" width="90"
          ><template #default="{ row }"
            ><el-button
              type="primary"
              link
              @click="show(row, !!(write && row.own && row.status === 'DRAFT'))"
              >{{
                write && row.own && row.status === "DRAFT" ? "编辑" : "详情"
              }}</el-button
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
      :title="form.orderNo || '新建' + title + '单'"
      size="min(940px,100%)"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <router-link
        v-if="route.query.from === 'movements'"
        to="/inventory?view=movements"
        >← 返回库存流水</router-link
      >
      <form class="order" @submit.prevent="save">
        <div class="targets">
          <div>
            {{ party
            }}<Picker
              :customer="sale"
              v-if="editing"
              v-model="form.supplierId"
              :label="party"
              resource="partners"
              :snapshot="form.supplierName"
            /><b v-else>{{ form.supplierName }}</b>
          </div>
          <div>
            {{ direction }}仓库<Picker
              v-if="editing"
              v-model="form.warehouseId"
              label="仓库"
              resource="warehouses"
              :snapshot="form.warehouseName"
            /><b v-else>{{ form.warehouseName }}</b>
          </div>
        </div>
        <h3>
          {{ title }}明细 <small>{{ form.items.length }} 项</small>
        </h3>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th>商品 / SKU</th>
                <th>单位</th>
                <th>数量</th>
                <th>{{ title }}单价（元）</th>
                <th>小计（元）</th>
                <th v-if="editing"></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(line, i) in form.items" :key="i">
                <td>
                  <Picker
                    v-if="editing"
                    resource="products"
                    label="商品"
                    v-model="line.productId"
                    :snapshot="line.sku + ' · ' + line.name"
                    @select="
                      (item) => {
                        line.unit = item?.unit || '';
                        line.name = item?.name || '';
                        line.sku = item?.sku || '';
                      }
                    "
                  /><template v-else
                    >{{ line.name }}<small>{{ line.sku }}</small></template
                  >
                </td>
                <td>{{ line.unit || "—" }}</td>
                <td>
                  <input
                    v-if="editing"
                    aria-label="数量"
                    required
                    type="number"
                    min="1"
                    step="1"
                    max="2147483647"
                    v-model.number="line.qty"
                  /><template v-else>{{ line.qty }}</template>
                </td>
                <td>
                  <input
                    v-if="editing"
                    aria-label="单价"
                    required
                    inputmode="decimal"
                    pattern="[0-9]{1,16}([.][0-9]{1,2})?"
                    title="请输入非负金额，最多两位小数"
                    v-model.trim="line.unitPrice"
                  /><template v-else>{{ line.unitPrice }}</template>
                </td>
                <td>{{ editing ? money(cents(line)) : line.subtotal }}</td>
                <td v-if="editing">
                  <el-button
                    link
                    aria-label="删除明细"
                    :disabled="form.items.length === 1"
                    @click="form.items.splice(i, 1)"
                    ><Trash2 :size="16"
                  /></el-button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <el-button
          v-if="editing"
          link
          type="primary"
          :disabled="form.items.length >= 100"
          @click="form.items.push(newLine())"
          ><Plus :size="15" />添加明细</el-button
        >
        <div class="total">
          {{ editing ? "预计合计" : title + "合计" }}
          <b>¥ {{ editing ? sum : form.amount }}</b>
        </div>
        <label v-if="editing"
          >订单备注<input
            v-model="form.note"
            maxlength="300"
            placeholder="选填"
        /></label>
        <p v-else>{{ form.note || "无备注" }}</p>
        <p v-if="form.cancelReason">取消原因 · {{ form.cancelReason }}</p>
        <p v-if="sale && form.status === 'READY'">
          提交不预占库存，确认出库时校验整单可用数量。
        </p>
        <div class="actions">
          <el-button @click="open = false">{{
            editing ? "取消" : "关闭"
          }}</el-button>
          <el-button
            v-if="editing"
            type="primary"
            native-type="submit"
            :loading="busy"
            >保存草稿</el-button
          >
          <el-button
            v-else-if="write && form.own && form.status === 'DRAFT'"
            type="primary"
            @click="editing = true"
            >编辑草稿</el-button
          >
          <template v-if="!editing && write && form.own">
            <el-button
              v-if="form.status === 'DRAFT'"
              :loading="busy"
              type="primary"
              @click="transition('submit')"
              >{{ sale ? "提交销售单" : "提交审批" }}</el-button
            >
            <el-button
              v-if="form.status === 'IN_REVIEW'"
              :loading="busy"
              @click="transition('withdraw')"
              >撤回申请</el-button
            >
            <el-button
              v-if="['REJECTED', 'WITHDRAWN'].includes(form.status)"
              :loading="busy"
              type="primary"
              @click="transition('revise')"
              >修订为草稿</el-button
            >
            <el-button
              v-if="
                form.status === pending || (sale && form.status === 'DRAFT')
              "
              :disabled="busy"
              @click="transition('cancel')"
              >取消订单</el-button
            >
          </template>
          <el-button
            v-if="!editing && post && form.status === pending"
            type="primary"
            :loading="busy"
            @click="transition(sale ? 'ship' : 'receive')"
            >{{ sale ? "确认出库" : "确认收货" }}</el-button
          >
        </div>
        <template v-if="!editing && rounds.length"
          ><h3>审批历史</h3>
          <Timeline v-for="run in rounds" :key="run.runId" :run="run" />
        </template></form
    ></el-drawer>
  </article>
</template>
<style scoped>
.order {
  padding: 0 8px;
  font-variant-numeric: tabular-nums;
}
.targets {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 22px;
}
.targets b,
small {
  display: block;
  margin-top: 5px;
}
small {
  color: #677892;
  font-size: 12px;
}
h3 {
  margin: 30px 0 14px;
}
h3 small {
  display: inline;
  font-weight: 400;
}
.scroll {
  overflow: auto;
  margin-bottom: 14px;
}
table {
  border-collapse: collapse;
  width: 100%;
  min-width: 670px;
}
th,
td {
  padding: 12px 9px;
  text-align: right;
  border-bottom: 1px solid #e1e7f0;
}
th {
  font-size: 13px;
  font-weight: 500;
  color: #526480;
  background: #f3f6fb;
}
:is(th, td):first-child {
  text-align: left;
  width: 35%;
}
td input:not([class]) {
  margin: 0;
  padding: 7px;
  width: 98px;
  text-align: right;
  display: inline-block;
}
td .el-select {
  margin: 0;
  text-align: left;
}
.total {
  text-align: right;
  margin: 22px 0;
  color: #526480;
}
.total b {
  font-size: 24px;
  color: #174ebf;
  margin-left: 16px;
}
@media (max-width: 600px) {
  .targets {
    grid-template-columns: 1fr;
  }
}
</style>
