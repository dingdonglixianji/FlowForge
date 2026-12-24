<script setup lang="ts">
import { ref, onMounted } from "vue";
import { useRoute } from "vue-router";
import { useSession } from "./session";
import { localTime } from "./approval";
import {
  Search,
  RefreshCw,
  ArrowDownLeft,
  ArrowUpRight,
} from "lucide-vue-next";
type Row = {
  warehouseId: string;
  productId: string;
  warehouseName: string;
  warehouseCode: string;
  name: string;
  sku: string;
  unit: string;
  qty: number;
  delta: number;
  balanceAfter: number;
  actor: string;
  source: string;
  orderId: string;
  orderNo: string;
  createdAt: string;
  updatedAt: string;
};
const session = useSession();
const failed = ref(false);
const history = ref(useRoute().query.view === "movements"),
  loading = ref(false),
  page = ref(1),
  total = ref(0);
const product = ref(""),
  warehouse = ref(""),
  selected = ref<Row>(),
  rows = ref<Row[]>([]);
let seq = 0;
async function load(reset = false) {
  if (reset) page.value = 1;
  const n = ++seq;
  failed.value = false;
  loading.value = true;
  const params = new URLSearchParams({
    page: String(page.value),
    size: "10",
    q: product.value,
    warehouse: warehouse.value,
  });
  if (selected.value) {
    params.set("productId", selected.value.productId);
    params.set("warehouseId", selected.value.warehouseId);
  }
  try {
    const data = await session.api<{ items: Row[]; total: number }>(
      "inventory/" + (history.value ? "movements" : "balances") + "?" + params,
    );
    if (n === seq) {
      rows.value = data.items;
      total.value = data.total;
    }
  } catch {
    if (n === seq) {
      failed.value = true;
      rows.value = [];
      total.value = 0;
    }
  } finally {
    if (n === seq) loading.value = false;
  }
}
function change(view: boolean, row?: Row) {
  history.value = view;
  selected.value = row;
  rows.value = [];
  if (row) {
    product.value = "";
    warehouse.value = "";
  }
  load(true);
}
function search() {
  selected.value = undefined;
  load(true);
}
onMounted(() => load());
</script>
<template>
  <article>
    <div class="bar">
      <h2>库存管理</h2>
      <el-button @click="load()"><RefreshCw :size="15" />刷新</el-button>
    </div>
    <section class="sheet">
      <div class="tabs">
        <button :class="{ on: !history }" @click="change(false)">
          库存余额</button
        ><button :class="{ on: history }" @click="change(true)">
          库存流水
        </button>
      </div>
      <div class="bar tools">
        <template v-if="selected">
          <el-tag closable @close="change(true)"
            >{{ selected.warehouseName }} · {{ selected.sku }}
            {{ selected.name }}</el-tag
          >
        </template>
        <template v-else>
          <el-input
            clearable
            placeholder="商品名称或 SKU"
            v-model.trim="product"
            @keyup.enter="search"
            @clear="search"
            ><template #prefix><Search :size="16" /></template
          ></el-input>
          <el-input
            clearable
            placeholder="仓库名称或编码"
            v-model.trim="warehouse"
            @keyup.enter="search"
            @clear="search"
          />
          <el-button @click="search">查询</el-button>
          <el-button
            v-if="product || warehouse"
            @click="
              product = '';
              warehouse = '';
              search();
            "
            >重置</el-button
          >
        </template>
        <span>共 {{ total }} 条记录</span>
      </div>
      <p v-if="failed" role="alert" class="tools">
        库存查询失败，请检查连接后重试。
        <el-button @click="load()">重试</el-button>
      </p>
      <el-table
        v-else
        :data="rows"
        v-loading="loading"
        :empty-text="
          product || warehouse
            ? '没有匹配的记录，请调整商品或仓库条件'
            : history
              ? '暂无匹配流水'
              : '暂无匹配库存，确认采购收货后产生余额'
        "
      >
        <el-table-column label="商品 / SKU" min-width="175"
          ><template #default="{ row }"
            >{{ row.name }}<small>{{ row.sku }}</small></template
          ></el-table-column
        >
        <el-table-column label="仓库" min-width="140"
          ><template #default="{ row }"
            >{{ row.warehouseName
            }}<small>{{ row.warehouseCode }}</small></template
          ></el-table-column
        >
        <template v-if="history">
          <el-table-column label="变动数量" min-width="125" align="right"
            ><template #default="{ row }"
              ><b :class="row.delta > 0 ? 'in' : 'out'"
                ><component
                  :is="row.delta > 0 ? ArrowDownLeft : ArrowUpRight"
                  :size="15"
                />{{ row.delta > 0 ? "+" : "" }}{{ row.delta }}
                {{ row.unit }}</b
              ></template
            ></el-table-column
          >
          <el-table-column label="变动后余额" min-width="135" align="right"
            ><template #default="{ row }"
              >{{ row.balanceAfter }} {{ row.unit }}</template
            ></el-table-column
          >
          <el-table-column label="来源单据" min-width="224"
            ><template #default="{ row }"
              ><router-link
                :to="{
                  path: '/' + row.source,
                  query: { id: row.orderId, from: 'movements' },
                }"
                >{{ row.orderNo }}</router-link
              ><small>{{
                row.source === "sales" ? "销售出库" : "采购入库"
              }}</small></template
            ></el-table-column
          >
          <el-table-column label="操作人 / 时间" min-width="205"
            ><template #default="{ row }"
              >{{ row.actor
              }}<small>{{ localTime(row.createdAt) }}</small></template
            ></el-table-column
          >
        </template>
        <template v-else>
          <el-table-column label="现存数量" min-width="135" align="right"
            ><template #default="{ row }"
              ><b>{{ row.qty }} {{ row.unit }}</b></template
            ></el-table-column
          >
          <el-table-column label="最近变动" min-width="192"
            ><template #default="{ row }">{{
              localTime(row.updatedAt)
            }}</template></el-table-column
          >
          <el-table-column label="操作" width="125" fixed="right"
            ><template #default="{ row }"
              ><el-button type="primary" link @click="change(true, row)"
                >查看流水</el-button
              ></template
            ></el-table-column
          >
        </template> </el-table
      ><el-pagination
        v-model:current-page="page"
        :total="total"
        layout="prev,pager,next"
        @current-change="load()"
      />
    </section>
  </article>
</template>
<style scoped>
.tabs {
  display: flex;
  gap: 26px;
  padding: 0 22px;
  border-bottom: 1px solid #ebeff6;
}
.tabs button {
  color: #526480;
  background: none;
  border: 0;
  border-bottom: 3px solid transparent;
  padding: 18px 0;
}
.tabs button.on {
  color: #2255d4;
  border-color: currentColor;
  font-weight: 600;
}
small {
  display: block;
  color: #687997;
  margin-top: 4px;
}
b {
  font-variant-numeric: tabular-nums;
}
.in,
.out {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}
.in {
  color: #08744f;
}
.out {
  color: #b74820;
}
a {
  color: #2255d4;
  text-decoration: none;
}
a:hover {
  text-decoration: underline;
}
</style>
