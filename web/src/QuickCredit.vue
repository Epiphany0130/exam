<script setup lang="ts">
import { computed, ref, watch } from "vue";
import {
  Coins,
  UserRound,
  Check,
  ArrowRight,
  ReceiptText,
  CircleCheck,
} from "lucide-vue-next";
import { api, type Row, use } from "./store";
import { pointsFor, type Operation } from "./credit";
const props = defineProps<{ users: Row[] }>();
const emit = defineEmits(["refresh"]);
const s = use();
const rate = computed(() => s.me.config.rate);
const operation = ref<Operation>("充值"),
  selected = ref<string[]>([]),
  preset = ref<number>(),
  custom = ref<number>(),
  note = ref("");
const confirming = ref(false),
  busy = ref(false),
  results = ref<Row[]>([]),
  uncertain = ref(false);
const students = computed(() =>
  props.users.filter((x) => !x.admin && !x.disabled),
);
const options = computed(() =>
  students.value.map((u) => ({
    value: u.studentId,
    label: [u.name || "待激活", u.studentId, s.name(u.group)].join(" · "),
  })),
);
const amount = computed(() => preset.value ?? custom.value ?? 0);
const money = computed(() => operation.value === "充值");
const delta = computed(() =>
  pointsFor(operation.value, amount.value, rate.value),
);
const preview = computed<Row[]>(() =>
  students.value
    .filter((u) => selected.value.includes(u.studentId))
    .map((u) => ({ ...u, after: u.balance + delta.value })),
);
const issue = computed(() => {
  if (!preview.value.length || !amount.value) return "";
  if (!delta.value) return "请输入可换算为整数积分的正数";
  if (preview.value.some((x) => x.after < 0))
    return "有学生余额不足，请减少扣减积分";
  if (preview.value.some((x) => x.after > 2147483647))
    return "到账积分超过上限";
  return "";
});
const ready = computed(
  () => preview.value.length && delta.value && !issue.value && !busy.value,
);
const total = computed(() => delta.value * preview.value.length);
const successes = computed(
  () => results.value.filter((x) => x.result === "成功").length,
);
const entries = ref<Row[]>([]);
watch(operation, () => {
  preset.value = undefined;
  custom.value = undefined;
});
function review() {
  if (!ready.value) return;
  entries.value = preview.value.map((u) => ({
    studentId: u.studentId,
    name: u.name,
    amount: delta.value,
    ref: crypto.randomUUID(),
    reason: [
      money.value
        ? "线下充值 " + amount.value + " 元"
        : "管理员" + operation.value,
      note.value.trim(),
    ]
      .filter(Boolean)
      .join(" · "),
  }));
  confirming.value = true;
}
async function submit() {
  if (busy.value || !entries.value.length) return;
  busy.value = true;
  try {
    const response = await api("credit", { rows: entries.value });
    results.value = response.items;
    uncertain.value = false;
    confirming.value = false;
    emit("refresh");
  } catch {
    uncertain.value = true;
  } finally {
    busy.value = false;
  }
}
function reset() {
  selected.value = [];
  results.value = [];
  note.value = "";
  custom.value = undefined;
  preset.value = undefined;
  entries.value = [];
}
</script>
<template>
  <div class="quick-credit">
    <section v-if="results.length" class="card stack">
      <h2>
        <CircleCheck />{{
          successes === results.length ? operation + "成功" : "入账结果"
        }}
      </h2>
      <p>{{ successes }} 人成功，{{ results.length - successes }} 人未入账</p>
      <div v-for="x in results" class="row line between">
        <span>{{ x.name }} · {{ x.studentId }}</span
        ><b :class="x.result === '成功' ? 'ok' : 'bad'">{{
          x.result === "成功"
            ? (x.amount > 0 ? "+" : "") + x.amount + " 分"
            : x.result
        }}</b>
      </div>
      <a-button type="primary" @click="reset">继续办理</a-button>
    </section>
    <div v-else class="split">
      <section class="card stack">
        <div class="row between">
          <h2><UserRound />选择学生</h2>
          <small>支持多选</small>
        </div>
        <a-select
          mode="multiple"
          show-search
          allow-clear
          option-filter-prop="label"
          :max-tag-count="3"
          v-model:value="selected"
          :options="options"
          placeholder="搜索姓名、学号或班级"
          not-found-content="暂无匹配学生"
        />
        <hr />
        <div class="row between">
          <h2><Coins />{{ money ? "充值金额" : "调整积分" }}</h2>
          <div class="switches">
            <button
              v-for="op in ['充值', '赠送', '扣减'] as const"
              :class="{ on: operation === op }"
              @click="operation = op"
            >
              {{ op }}
            </button>
          </div>
        </div>
        <div class="amounts">
          <button
            v-for="n in money ? [1, 5, 10, 20] : [10, 50, 100, 200]"
            :aria-pressed="preset === n"
            @click="
              preset = n;
              custom = undefined;
            "
          >
            <Check v-if="preset === n" :size="14" />
            <strong>{{ n }} {{ money ? "元" : "分" }}</strong>
            <small v-if="money">{{ n * rate }} 积分</small>
          </button>
        </div>
        <div class="custom-value">
          <a-input-number
            v-model:value="custom"
            :precision="money ? 2 : 0"
            :min="0"
            :placeholder="money ? '自定义金额' : '自定义积分'"
            @focus="preset = undefined"
            @change="preset = undefined"
          />
          <span>{{ money ? "元" : "积分" }} / 人</span>
        </div>
        <a-input
          v-model:value="note"
          placeholder="备注，选填"
          :maxlength="100"
        />
      </section>
      <section class="card stack credit-summary">
        <h2><ReceiptText />入账预览</h2>
        <div class="credit-total">
          <p>
            {{ selected.length ? selected.length + " 位学生" : "未选择学生" }} ·
            合计
          </p>
          <strong>{{ total > 0 ? "+" : "" }}{{ total }}</strong> 积分
        </div>
        <div class="row between" v-if="money">
          <span class="muted">充值总额</span
          ><b>¥ {{ (amount * preview.length).toFixed(2) }}</b>
        </div>
        <div class="row between">
          <span class="muted">每人{{ operation }}</span
          ><b>{{ delta > 0 ? "+" : "" }}{{ delta }} 分</b>
        </div>
        <div v-if="preview.length" class="scroll balances">
          <div class="line row between" v-for="u in preview" :key="u.id">
            <div>
              <b>{{ u.name || "待激活" }}</b>
              <p>{{ u.studentId }}</p>
            </div>
            <div class="row">
              <span class="muted">{{ u.balance }} 分</span
              ><ArrowRight :size="14" /><b :class="u.after < 0 ? 'bad' : 'ok'"
                >{{ u.after }} 分</b
              >
            </div>
          </div>
        </div>
        <small v-if="issue" class="bad">{{ issue }}</small>
        <small v-else-if="money"
          >每元 {{ rate }} 积分，按线下实收金额充值</small
        >
        <a-button
          :type="'primary'"
          :danger="operation === '扣减'"
          :disabled="!ready"
          @click="review"
          >确认{{ operation }}</a-button
        >
      </section>
    </div>
    <a-modal
      v-model:open="confirming"
      :title="'确认' + operation + '明细'"
      ok-text="确认入账"
      :cancel-text="uncertain ? '关闭并核对流水' : '取消'"
      :confirm-loading="busy"
      :closable="!busy && !uncertain"
      :mask-closable="false"
      :keyboard="!busy && !uncertain"
      :cancel-button-props="{ disabled: busy }"
      @cancel="
        if (uncertain) {
          uncertain = false;
          reset();
          emit('refresh');
        }
      "
      @ok="submit"
    >
      <div class="stack">
        <p>
          {{ entries.length }} 人 · 每人{{ operation }}
          {{ Math.abs(delta) }} 积分{{
            money ? " · 共收款 ¥ " + (amount * entries.length).toFixed(2) : ""
          }}
        </p>
        <div class="scroll">
          <div class="row line between" v-for="x in entries">
            {{ x.name }} · {{ x.studentId
            }}<b>{{ x.amount > 0 ? "+" : "" }}{{ x.amount }} 分</b>
          </div>
        </div>
        <p v-if="uncertain">请求未确认，请使用原凭据重试，或在积分明细核对。</p>
      </div></a-modal
    >
  </div>
</template>
<style scoped lang="scss">
.amounts {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}
.amounts button {
  position: relative;
  border: 1px solid var(--line);
  border-radius: 12px;
  display: grid;
  place-items: center;
  gap: 4px;
  padding: 18px 2px;
  transition: background 0.16s;
}
.amounts strong {
  font-size: 18px;
  font-weight: 650;
}
.amounts button:hover {
  border-color: var(--green);
}
.amounts button[aria-pressed="true"] {
  background: var(--mint);
  color: var(--green);
  border-color: var(--green);
}
.amounts svg {
  position: absolute;
  top: 7px;
  right: 7px;
}
.custom-value {
  position: relative;
}
.custom-value .ant-input-number {
  width: 100%;
  padding-right: 78px;
}
.custom-value span {
  position: absolute;
  right: 13px;
  top: 9px;
  color: var(--quiet);
  pointer-events: none;
}
.credit-total {
  border-radius: 12px;
  padding: 16px 18px;
  background: var(--mint);
  color: var(--green);
}
.credit-total strong {
  font-size: 30px;
}
.balances {
  max-height: 275px;
}
.quick-credit .ant-select {
  width: 100%;
}
@media (max-width: 950px) {
  .amounts {
    grid-template-columns: repeat(2, 1fr);
  }
}
@media (max-width: 760px) {
  .amounts button {
    padding: 10px;
  }
  .amounts strong {
    font-size: 16px;
  }
}
</style>
