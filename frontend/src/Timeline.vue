<script setup lang="ts">
import { states, localTime, type Run } from "./approval";
defineProps<{ run: Run; expanded?: boolean }>();
</script>
<template>
  <section class="round">
    <div class="bar">
      <b>第 {{ run.roundNo }} 轮 · 流程 V{{ run.version }}</b
      ><el-tag
        :type="
          run.status === 'REJECTED'
            ? 'danger'
            : run.status === 'APPROVED'
              ? 'success'
              : 'info'
        "
        >{{ states[run.status] }}</el-tag
      >
    </div>
    <details :open="expanded">
      <summary>提交快照 · ¥ {{ run.snapshot.amount }}</summary>
      <p>
        {{ run.snapshot.supplierName }} → {{ run.snapshot.warehouseName }} ·
        {{ run.snapshot.applicant }}
      </p>
      <table>
        <thead>
          <tr>
            <th>商品</th>
            <th>数量</th>
            <th>单价</th>
            <th>小计</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="line in run.snapshot.items" :key="line.sku">
            <td>{{ line.sku }} · {{ line.name }}</td>
            <td>{{ line.qty }} {{ line.unit }}</td>
            <td>{{ line.unitPrice }}</td>
            <td>{{ line.subtotal }}</td>
          </tr>
        </tbody>
      </table>
      <p>{{ run.snapshot.note || "无备注" }}</p>
    </details>
    <ol>
      <li v-for="(event, i) in run.actions" :key="i">
        <div class="bar">
          <b
            >{{
              event.roleName && event.action !== "WITHDRAW"
                ? event.roleName + " · "
                : ""
            }}{{ states[event.action] }}</b
          ><time>{{ localTime(event.happenedAt) }}</time>
        </div>
        <p>{{ event.actor }}</p>
        <blockquote v-if="event.comment">{{ event.comment }}</blockquote>
      </li>
    </ol>
  </section>
</template>
<style scoped>
.round {
  border-top: 1px solid #dfe6ef;
  padding: 20px 0;
  overflow-wrap: anywhere;
}
details {
  padding: 14px;
  background: #f3f7fc;
  margin: 16px 0;
  border-radius: 7px;
}
summary {
  color: #1a50bb;
  cursor: pointer;
}
p,
time {
  color: #586a85;
  font-size: 13px;
}
p {
  margin: 7px 0;
}
table {
  width: 100%;
  border-collapse: collapse;
  background: white;
}
td,
th {
  text-align: right;
  padding: 10px 6px;
  border-bottom: 1px solid #e0e7f3;
}
td:first-child,
th:first-child {
  text-align: left;
}
ol {
  padding: 0 0 0 18px;
  list-style: none;
}
li {
  border-left: 2px solid #dae6fa;
  padding: 0 0 18px 18px;
  position: relative;
}
li:before {
  content: "";
  position: absolute;
  background: #2255d4;
  left: -6px;
  top: 5px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
}
blockquote {
  margin: 8px 0;
  white-space: pre-wrap;
}
</style>
