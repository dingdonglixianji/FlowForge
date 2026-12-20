<script setup lang="ts">
import {
  LayoutDashboard,
  Bell,
  ScrollText,
  PackageSearch,
  ShoppingCart,
} from "lucide-vue-next";
import { ListChecks, Workflow } from "lucide-vue-next";
import { Warehouse, Truck, Contact, ClipboardList } from "lucide-vue-next";
const can = (permission: string) =>
  session.me?.permissions.includes(permission);
import zhCn from "element-plus/es/locale/lang/zh-cn";
import { ref, onMounted } from "vue";
import { useSession, type Me } from "./session";
import Status from "./Status.vue";
import { Boxes, LogOut, Users, ShieldCheck, Layers3 } from "lucide-vue-next";
const session = useSession();
const loading = ref(true),
  register = ref(false),
  busy = ref(false);
const email = ref(""),
  password = ref(""),
  company = ref("");
onMounted(async () => {
  try {
    session.me = await session.api<Me>("me");
  } catch {
  } finally {
    loading.value = false;
  }
});
async function submit() {
  if (busy.value) return;
  busy.value = true;
  try {
    session.me = await session.api<Me>(
      register.value ? "auth/register" : "auth/login",
      {
        email: email.value,
        password: password.value,
        ...(register.value ? { company: company.value } : {}),
      },
    );
    password.value = "";
  } catch {
  } finally {
    busy.value = false;
  }
}
async function change(tenantId: string) {
  try {
    const next = await session.api<Me>("me/active-tenant", { tenantId });
    session.me = undefined;
    await router.replace("/dashboard");
    session.me = next;
  } catch {}
}
import { useRouter } from "vue-router";
const router = useRouter();
async function logout() {
  try {
    await session.api("auth/logout", {});
    session.me = undefined;
    await router.replace("/dashboard");
  } catch {}
}
</script>
<template>
  <el-config-provider :locale="zhCn">
    <div v-if="loading">正在连接工作台…</div>
    <div v-else-if="!session.me" class="gate">
      <section class="scene">
        <strong><Layers3 />FlowForge</strong>
        <h1>企业进销存工作台</h1>
        <p>统一管理商品档案、成员与企业权限</p>
        <svg viewBox="0 0 540 332" aria-hidden="true">
          <defs>
            <g
              id="box"
              stroke="#254cd0"
              stroke-width="2"
              stroke-linejoin="round"
            >
              <path fill="#f6fbff" d="M0 0l50 -25 50 25 -50 25z" />
              <path fill="#c6dcff" d="M0 0v55l50 25V25z" />
              <path fill="#87afff" d="M100 0v55L50 80V25z" />
              <path
                fill="#ffbd56"
                stroke="none"
                d="M20 10l50 -25 11 5 -50 26v17l-11 -6z"
              />
              <path stroke="white" stroke-width="6" d="M61 54l18 -9" />
            </g>
          </defs>
          <g fill="none" stroke="#84aaff" stroke-width="1.3">
            <path d="M0 183L260 53 532 189 272 319Z" />
            <path
              stroke-dasharray="5 6"
              d="M15 224l255 -128 246 123M0 140l270 135 270 -135"
            />
          </g>
          <g
            v-for="(x, i) in [161, 265, 109, 213, 317, 161, 265, 213, 265]"
            :key="i"
            :transform="
              'translate(' +
              x +
              ',' +
              [108, 108, 136, 136, 136, 164, 164, 78, 106][i] +
              ')'
            "
          >
            <use href="#box" />
          </g>
          <path
            fill="none"
            stroke="#ffce6a"
            stroke-width="4"
            d="M64 218l62 31 34 -17M389 238l65 -33 39 19"
          />
          <circle cx="64" cy="218" r="6" fill="#ffce6a" />
        </svg>
      </section>
      <section class="entry">
        <form @submit.prevent="submit">
          <h2>{{ register ? "注册企业" : "登录工作台" }}</h2>
          <p>
            {{
              register
                ? "注册后，你将成为该企业的管理员。"
                : "使用你的企业账号继续。"
            }}
          </p>
          <label v-if="register"
            >企业名称<input
              v-model.trim="company"
              required
              maxlength="80"
              placeholder="请输入企业全称"
          /></label>
          <label
            >邮箱<input
              type="email"
              required
              v-model.trim="email"
              placeholder="name@company.com"
              autocomplete="username"
          /></label>
          <label
            >密码<input
              type="password"
              required
              minlength="8"
              v-model="password"
              placeholder="至少 8 位字符"
              :autocomplete="register ? 'new-password' : 'current-password'"
          /></label>
          <el-button type="primary" native-type="submit" :loading="busy">{{
            register ? "创建企业" : "登录"
          }}</el-button>
          <button type="button" class="link" @click="register = !register">
            {{ register ? "已有账号，返回登录" : "首次使用？注册企业" }}
          </button>
          <Status />
        </form>
      </section>
    </div>
    <div v-else class="shell">
      <aside>
        <strong><Layers3 />FlowForge</strong>
        <nav>
          <router-link to="/dashboard"
            ><LayoutDashboard />数据工作台</router-link
          >
          <router-link to="/notifications"><Bell />站内通知</router-link>
          <router-link v-if="can('audit.read')" to="/audit-logs"
            ><ScrollText />操作审计</router-link
          >
          <router-link to="/products"><Boxes />商品管理</router-link>
          <router-link to="/tasks"><ListChecks />审批中心</router-link>
          <router-link v-if="can('org.manage')" to="/workflows"
            ><Workflow />流程设计</router-link
          >
          <router-link v-if="can('warehouse.read')" to="/warehouses"
            ><Warehouse />仓库管理</router-link
          >
          <router-link v-if="can('supplier.read')" to="/suppliers"
            ><Truck />供应商</router-link
          >
          <router-link v-if="can('customer.read')" to="/customers"
            ><Contact />客户管理</router-link
          >
          <router-link
            v-if="
              can('purchase.write') ||
              can('purchase.all') ||
              can('inventory.post')
            "
            to="/purchases"
            ><ClipboardList />采购订单</router-link
          >
          <router-link
            v-if="
              can('sales.write') || can('sales.all') || can('inventory.post')
            "
            to="/sales"
            ><ShoppingCart />销售订单</router-link
          >
          <router-link v-if="can('inventory.read')" to="/inventory"
            ><PackageSearch />库存管理</router-link
          >
          <template v-if="session.me.permissions.includes('org.manage')"
            ><router-link to="/members"><Users />企业成员</router-link
            ><router-link to="/roles"
              ><ShieldCheck />角色权限</router-link
            ></template
          >
        </nav>
        <Status />
      </aside>
      <main>
        <header>
          <el-select
            style="width: 230px"
            :model-value="session.me.tenantId"
            @change="change"
            ><el-option
              v-for="t in session.me.tenants"
              :key="t.id"
              :label="t.name"
              :value="t.id"
          /></el-select>
          <span>{{ session.me.email }} · {{ session.me.roles.join("、") }}</span
          ><button class="link" @click="logout">
            <LogOut :size="16" />退出
          </button>
        </header>
        <router-view :key="session.me.context + $route.fullPath" />
      </main>
    </div>
  </el-config-provider>
</template>
