import { defineStore } from "pinia";
import { ref } from "vue";
import { ElMessage } from "element-plus";

export type Me = {
  tenantId: string;
  context: string;
  tenants: { name: string; id: string }[];
  roles: string[];
  email: string;
  permissions: string[];
};
export const useSession = defineStore("session", () => {
  const me = ref<Me>();
  async function api<T = void>(
    path: string,
    body?: unknown,
    method = body ? "POST" : "GET",
    requestKey?: string,
  ): Promise<T> {
    const headers: Record<string, string> = {
      "X-Context": me.value?.context ?? "",
    };
    try {
      if (requestKey) headers["Idempotency-Key"] = requestKey;
      if (body) {
        headers["Content-Type"] = "application/json";
        headers["X-CSRF-TOKEN"] = (
          await (await fetch("/api/v1/csrf")).json()
        ).token;
      }
      const res = await fetch("/api/v1/" + path, {
        method,
        headers,
        body: JSON.stringify(body),
      });
      const raw = await res.text();
      const data = raw ? JSON.parse(raw) : undefined;
      if (!res.ok) {
        if (res.status === 401) me.value = undefined;
        throw Error(data?.message || "服务暂不可用");
      }
      return data;
    } catch (e) {
      if (path !== "me")
        ElMessage.error(
          e instanceof Error && !(e instanceof SyntaxError)
            ? e.message
            : "连接失败，请检查后端服务",
        );
      throw e;
    }
  }
  return { api, me };
});
