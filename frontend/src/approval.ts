export const states: Record<string, string> = {
  DRAFT: "草稿",
  IN_REVIEW: "审批中",
  APPROVED: "已批准",
  READY: "待出库",
  SHIPPED: "已出库",
  RECEIVED: "已收货",
  CANCELLED: "已取消",
  REJECTED: "已拒绝",
  WITHDRAWN: "已撤回",
  SUBMIT: "提交审批",
  APPROVE: "通过",
  REJECT: "拒绝",
  WITHDRAW: "撤回",
};
export type Run = {
  runId: string;
  roundNo: number;
  version: number;
  taskId?: string;
  roleName?: string;
  status: string;
  startedAt: string;
  snapshot: {
    orderNo: string;
    amount: string;
    supplierName: string;
    warehouseName: string;
    applicant: string;
    note: string;
    items: {
      sku: string;
      name: string;
      unit: string;
      qty: number;
      unitPrice: string;
      subtotal: string;
    }[];
  };
  actions: {
    actor: string;
    roleName?: string;
    action: string;
    comment: string;
    happenedAt: string;
  }[];
};
export const localTime = (iso: string) =>
  new Date(iso).toLocaleString("zh-CN", {
    timeZone: "Asia/Shanghai",
    hour12: false,
  });
