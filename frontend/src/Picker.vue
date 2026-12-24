<script setup lang="ts">
import { ref } from "vue";
import { useSession } from "./session";
type Option = {
  id: string;
  name: string;
  code?: string;
  sku?: string;
  unit?: string;
};
const props = defineProps<{
  resource: string;
  label: string;
  snapshot?: string;
  customer?: boolean;
}>();
const model = defineModel<string>();
const emit = defineEmits<{ select: [option: Option | undefined] }>();
const session = useSession();
const choices = ref<Option[]>([]);
let seq = 0;
async function search(q: string) {
  const n = ++seq;
  try {
    const params = new URLSearchParams({ active: "true", size: "50", q });
    if (props.resource === "partners")
      params.set("kind", props.customer ? "CUSTOMER" : "SUPPLIER");
    const data = await session.api<{ items: Option[] }>(
      props.resource + "?" + params,
    );
    if (n === seq) choices.value = data.items;
  } catch {
    if (n === seq) choices.value = [];
  }
}
function change(id: string) {
  emit(
    "select",
    choices.value.find((x) => x.id === id),
  );
}
</script>
<template>
  <el-select
    v-model="model"
    filterable
    remote
    :remote-method="search"
    :placeholder="'搜索' + label + '名称或编码'"
    no-data-text="没有匹配的启用资料"
    @change="change"
    @visible-change="(show: boolean) => show && search('')"
  >
    <el-option
      v-if="model && snapshot && !choices.some((x) => x.id === model)"
      :label="snapshot"
      :value="model"
      disabled
    />
    <el-option
      v-for="item in choices"
      :key="item.id"
      :value="item.id"
      :label="(item.sku || item.code) + ' · ' + item.name"
    />
  </el-select>
</template>
