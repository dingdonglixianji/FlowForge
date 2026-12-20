<script setup lang="ts">
import { ref, onMounted, onUnmounted } from "vue";
const state = ref<{ api: boolean; database: boolean }>();
async function refresh() {
  try {
    state.value = await (await fetch("/api/v1/health")).json();
  } catch {
    state.value = { api: false, database: false };
  }
}
onMounted(refresh);
const timer = setInterval(refresh, 30000);
onUnmounted(() => clearInterval(timer));
</script>
<template>
  <div class="health" aria-live="polite">
    <span
      v-for="(value, label) in { 后端: state?.api, 数据库: state?.database }"
      :key="label"
      :class="{ ok: value }"
      >{{ label }}
      {{ value === undefined ? "检测中" : value ? "正常" : "异常" }}</span
    >
  </div>
</template>
<style scoped>
.health {
  display: flex;
  gap: 18px;
  font: 12px "Microsoft YaHei";
  color: #63728b;
}
span:before {
  content: "";
  display: inline-block;
  border-radius: 50%;
  background: #e38b39;
  width: 7px;
  height: 7px;
  margin-right: 6px;
}
.ok:before {
  background: #13986a;
}
</style>
