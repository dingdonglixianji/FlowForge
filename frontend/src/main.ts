import { createApp } from "vue";
import { createPinia } from "pinia";
import { createRouter, createWebHashHistory } from "vue-router";
import {
  ElButton,
  ElInput,
  ElDrawer,
  ElTable,
  ElTableColumn,
  ElPagination,
  ElCheckbox,
  ElCheckboxGroup,
  ElSelect,
  ElOption,
  ElSwitch,
  ElTag,
  ElLoading,
  ElConfigProvider,
} from "element-plus";

import "element-plus/dist/index.css";
import "./style.css";
import App from "./App.vue";
import Records from "./Records.vue";

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: "/dashboard", component: () => import("./Dashboard.vue") },
    {
      path: "/:kind(notifications|audit-logs)",
      component: () => import("./Activity.vue"),
    },
    { path: "/tasks", component: () => import("./Tasks.vue") },
    { path: "/workflows", component: () => import("./Workflows.vue") },
    {
      path: "/:kind(warehouses|suppliers|customers)",
      component: () => import("./Directory.vue"),
    },
    { path: "/purchases", component: () => import("./Purchases.vue") },
    { path: "/sales", component: () => import("./Purchases.vue") },
    { path: "/inventory", component: () => import("./Inventory.vue") },
    { path: "/:kind(products|members|roles)", component: Records },
    { path: "/:any(.*)*", redirect: "/dashboard" },
  ],
});
const app = createApp(App).use(createPinia()).use(router);
for (const plugin of [
  ElButton,
  ElInput,
  ElDrawer,
  ElTable,
  ElTableColumn,
  ElPagination,
  ElCheckbox,
  ElCheckboxGroup,
  ElSelect,
  ElOption,
  ElSwitch,
  ElTag,
  ElLoading,
  ElConfigProvider,
])
  app.use(plugin);
app.mount("#app");
