<script setup lang="ts">
import QuickCredit from "./QuickCredit.vue";
import { Plus, Search, FileInput } from "lucide-vue-next";
import { computed, ref, onMounted, watch } from "vue";
import { use, api, when, opts, type Row } from "./store";
const rosterUrl = import.meta.env.BASE_URL + "roster.csv";
const batchCredit = ref(false);
const s = use(),
  tab = ref("用户"),
  users = ref<Row[]>([]),
  codes = ref<Row[]>([]),
  search = ref(""),
  major = ref<string>(),
  groupFilter = ref<string>(),
  status = ref<string>(),
  selected = ref<string[]>([]),
  historyOnly = ref(false),
  confirming = ref(false),
  blocking = ref(false),
  f = ref<Row>({}),
  visible = ref(false),
  g = ref<Row>({ type: "major" }),
  inv = ref({ count: 1, uses: 1, days: 7 }),
  cash = ref(""),
  preview = ref<Row[]>([]);
const roster = ref<Row[]>([]),
  uploading = ref(false),
  imported = ref(false);
async function previewRoster(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  input.value = "";
  const body = new FormData();
  body.append("file", file);
  roster.value = [];
  imported.value = false;
  uploading.value = true;
  try {
    roster.value = (await api("roster/preview", body)).items;
  } finally {
    uploading.value = false;
  }
}
async function importRoster() {
  uploading.value = true;
  try {
    roster.value = (await api("importRoster", { rows: roster.value })).items;
    imported.value = true;
    s.groups = (await api("groups")).items;
    users.value = (await api("users")).items;
  } finally {
    uploading.value = false;
  }
}
const statuses = ["正常", "待激活", "临时封禁", "永久封禁", "待改名", "已禁用"];
function studentStatus(u: Row) {
  if (u.disabled) return "已禁用";
  if (u.pending) return "待激活";
  if (u.permanent) return "永久封禁";
  if (u.renameAfterRelease) return "待改名";
  return u.nameBlocked ? "临时封禁" : "正常";
}
const unassigned = { value: "none", label: "未分配" };
const majors = computed(() => [...opts(s.groups.filter(x => x.type === "major")), unassigned]);
const classes = computed(() => [
  ...s.groups.filter(x => x.type === "class" && (!major.value || x.parent === major.value))
    .map(x => ({ value: x.id, label: major.value ? x.name : s.name(x.parent) + " · " + x.name })),
  unassigned,
]);
const students = computed(() => users.value.filter(u => !u.admin));
const matches = computed(() => {
  const term = search.value.trim().toLowerCase();
  return students.value.filter(u =>
    (!major.value || (u.major || "none") === major.value) &&
    (!groupFilter.value || (u.group || "none") === groupFilter.value) &&
    (!status.value || studentStatus(u) === status.value) &&
    (!historyOnly.value || u.nameBlockCount > 0) &&
    [u.name, u.studentId].some(value => (value || "").toLowerCase().includes(term)),
  );
});
function resetFilters() {
  major.value = groupFilter.value = status.value = undefined;
  search.value = "";
  historyOnly.value = false;
}
watch(matches, rows => {
  const visibleIds = new Set(rows.filter(eligible).map(u => u.id));
  selected.value = selected.value.filter(id => visibleIds.has(id));
});
const eligible = (u: Row) => !u.admin && !u.pending && !u.disabled && !u.nameBlocked;
const chosen = computed(() => matches.value.filter(u => eligible(u) && selected.value.includes(u.id)));
const repeatCount = computed(() => chosen.value.filter(u => u.nameBlockCount > 0).length);
async function release(u: Row) {
  await api("releaseNameBlock", { id: u.id, nameBlockCount: u.nameBlockCount });
  await refresh();
}
async function blockNames() {
  if (!chosen.value.length || blocking.value) return;
  blocking.value = true;
  try {
    await api("blockNames", { ids: chosen.value.map(u => u.id) });
    confirming.value = false;
    selected.value = [];
    await refresh();
  } finally {
    blocking.value = false;
  }
}
async function refresh() {
  const [students, invites] = await Promise.all([api("users"), api("invites")]);
  users.value = students.items;
  codes.value = invites.items;
}
onMounted(refresh);
function edit(u: Row) {
  f.value = { ...u };
  visible.value = true;
}
async function save() {
  await s.act(f.value.id ? "editUser" : "createUser", f.value);
  visible.value = false;
  await refresh();
}
async function toggle(u, p) {
  await s.act("editUser", { id: u.id, ...p });
  await refresh();
}
async function group() {
  await s.act("group", g.value);
  g.value = { type: "major" };
}
async function invite() {
  await s.act("invite", {
    ...inv.value,
    expires: Date.now() + inv.value.days * 86400000,
  });
  await refresh();
}
function parse() {
  preview.value = cash.value
    .trim()
    .split("\n")
    .map((l) => {
      const [studentId, amount, ref, reason] = l.trim().split(/[,，\t]/);
      return { studentId, amount: Number(amount), ref, reason };
    });
}
async function credit() {
  preview.value = (await s.act("credit", { rows: preview.value })).items;
  await refresh();
}
</script>
<template>
  <div class="stack">
    <h1>用户管理</h1>
    <div class="page-tabs">
      <button
        v-for="item in ['用户', '名单导入', '专业班级', '邀请码', '积分充值']"
        @click="tab = item"
        :class="{ on: item === tab }"
      >
        {{ item }}
      </button>
    </div>
    <div v-if="tab === '名单导入'" class="card stack">
      <div class="row between">
        <h2><FileInput />导入学生名单</h2>
        <a :href="rosterUrl" download="学生名单模板.csv">下载名单模板</a>
      </div>
      <p>
        支持 Excel 和 UTF-8
        CSV。首行需包含学号，建议将学号列设为文本。可附真实姓名、专业和班级。
        确认导入时自动创建缺少的专业及其班级。填写班级时请同时填写专业，否则无法分班。
      </p>
      <p>
        初始账号和密码均为学号。首次登录需设置新密码并补齐资料，无需邀请码。
      </p>
      <input
        type="file"
        accept=".xlsx,.xls,.csv"
        :disabled="uploading"
        @change="previewRoster"
      />
      <template v-if="roster.length">
        <b
          >共 {{ roster.length }} 人 · {{ imported ? "已导入" : "待导入" }}
          {{
            roster.filter((x) => x.result === (imported ? "已导入" : "待导入"))
              .length
          }}
          人</b
        >
        <div class="scroll">
          <div class="line row between" v-for="r in roster">
            <span
              >{{ r.studentId || "缺少学号" }}　{{ r.name }}　{{
                r.majorName
              }}　{{ r.className }}</span
            >
            <span
              class="pill"
              :class="{ warm: !['待导入', '已导入'].includes(r.result) }"
              >{{ r.result }}</span
            >
          </div>
        </div>
        <a-button
          v-if="!imported"
          type="primary"
          :loading="uploading"
          :disabled="!roster.some((r) => r.result === '待导入')"
          @click="importRoster"
          >确认导入</a-button
        >
      </template>
    </div>
    <div v-if="tab === '用户'" class="card">
      <div class="row between">
        <a-input
          class="grow find member-search"
          allow-clear
          v-model:value="search"
          placeholder="搜索姓名或学号"
          ><template #prefix><Search :size="16" /></template></a-input>
        <small>显示 {{ matches.length }} / {{ students.length }} 人</small>
        <a-button danger :disabled="!chosen.length" @click="confirming = true">
          {{ repeatCount ? (repeatCount === chosen.length ? "永久封禁" : "批量封禁") : "临时封禁" }}{{ chosen.length ? "（" + chosen.length + "）" : "" }}
        </a-button>
        <a-button type="primary" @click="edit({})"
          ><Plus :size="16" />新增学生</a-button
        >
      </div>
      <div class="member-filters">
        <a-select v-model:value="major" placeholder="全部专业" allow-clear show-search
          option-filter-prop="label" :options="majors" @change="groupFilter = undefined" />
        <a-select v-model:value="groupFilter" placeholder="全部班级" allow-clear show-search
          option-filter-prop="label" :options="classes" />
        <a-select v-model:value="status" placeholder="全部状态" allow-clear :options="opts(statuses)" />
        <a-checkbox v-model:checked="historyOnly">有封禁记录</a-checkbox>
        <a-button type="link" @click="resetFilters">重置筛选</a-button>
      </div>
      <a-modal v-model:open="confirming" title="确认封禁以下学生？" ok-text="确认封禁"
        cancel-text="取消" :confirm-loading="blocking" @ok="blockNames">
        <p v-if="chosen.length > repeatCount">{{ chosen.length - repeatCount }} 名学生首次临时封禁，修改真实姓名后恢复。</p>
        <p v-if="repeatCount"><b>{{ repeatCount }} 名学生将被永久封禁，改名无法恢复，仅管理员可解除。</b></p>
        <div style="max-height: 40vh; overflow: auto">
          <div v-for="u in chosen" :key="u.id" class="line">
            {{ u.name }} · {{ u.studentId }} <span class="pill warm">{{ u.nameBlockCount ? "永久封禁" : "临时封禁" }}</span>
          </div>
        </div>
      </a-modal>
      <div class="member-table labels">
        <span>学生 / 学号</span><span>专业与班级</span><span>积分</span
        ><span>状态</span><span>操作</span>
      </div>
      <a-empty v-if="!matches.length" description="暂无匹配学生" />
      <div class="member-table line" v-for="u in matches" :key="u.id">
        <div class="row">
          <a-checkbox :checked="selected.includes(u.id)" :disabled="!eligible(u)"
            :aria-label="'选择学生 ' + u.studentId"
            @change="e => selected = e.target.checked ? [...selected, u.id] : selected.filter(id => id !== u.id)" />
          <div>
            <b>{{ u.name || "待设置" }}</b>
            <p>{{ u.studentId }}</p>
            <small v-if="u.nameBlockCount" class="pill warm" :title="'最近封禁：' + when(u.nameBlockedAt)">
              曾封禁 {{ u.nameBlockCount }} 次
            </small>
          </div>
        </div>
        <div>
          {{ s.name(u.major) }}
          <p>{{ s.name(u.group) }}</p>
        </div>
        <div>{{ u.balance }} <small>分</small></div>
        <span class="pill" :class="{ warm: u.disabled || u.pending || u.nameBlocked }">{{
          studentStatus(u)
        }}</span>
        <div class="row commands">
          <a-button @click="edit(u)">修改</a-button
          >
          <a-popconfirm v-if="u.permanent && !u.disabled" :title="'确认解除 ' + u.studentId + ' 的永久封禁？学生须修改真实姓名后才能恢复使用。'"
            ok-text="确认解除" cancel-text="取消" @confirm="release(u)">
            <a-button>解除封禁</a-button>
          </a-popconfirm>
          <a-button v-else @click="toggle(u, { disabled: !u.disabled })">{{
            u.disabled ? "恢复" : "禁用"
          }}</a-button
          ><a-popconfirm
            title="确认删除用户？"
            @confirm="toggle(u, { deleted: true })"
            ><a-button danger>删除</a-button></a-popconfirm
          >
        </div>
      </div>
      <a-modal
        v-model:open="visible"
        title="学生资料"
        ok-text="保存"
        cancel-text="取消"
        @ok="save"
        ><div class="stack">
          <a-input
            v-model:value="f.studentId"
            :disabled="!!f.id"
            placeholder="学号"
          /><a-input v-model:value="f.name" placeholder="真实姓名" /><a-input
            v-if="!f.id"
            type="email"
            v-model:value="f.email"
            placeholder="预留邮箱"
          /><a-select
            v-model:value="f.major"
            placeholder="专业"
            @change="f.group = undefined"
            :options="opts(s.groups.filter((x) => x.type === 'major'))"
          /><a-select
            v-model:value="f.group"
            placeholder="班级"
            :options="
              opts(
                s.groups.filter(
                  (x) => x.type === 'class' && x.parent === f.major,
                ),
              )
            "
          /><a-input-password
            v-if="!f.pending"
            v-model:value="f.password"
            placeholder="设置密码"
          /></div
      ></a-modal>
    </div>
    <div v-if="tab === '专业班级'" class="card stack">
      <div class="row">
        <a-radio-group v-model:value="g.type" :disabled="!!g.id"
          ><a-radio value="major">专业</a-radio
          ><a-radio value="class">班级</a-radio></a-radio-group
        >
        <a-select
          v-if="g.type === 'class'"
          :disabled="!!g.id"
          v-model:value="g.parent"
          placeholder="所属专业"
          :options="opts(s.groups.filter((x) => x.type === 'major'))"
        /><a-input
          class="grow"
          placeholder="名称"
          v-model:value="g.name"
        /><a-button type="primary" @click="group">保存</a-button>
      </div>
      <div v-for="x in s.groups" class="row between">
        {{ x.type === "major" ? "专业" : s.name(x.parent) }} / {{ x.name }}
        <div>
          <a-button @click="g = { ...x }">修改</a-button
          ><a-popconfirm
            title="删除？"
            @confirm="s.act('group', { ...x, remove: true })"
            ><a-button danger>删除</a-button></a-popconfirm
          >
        </div>
      </div>
    </div>
    <div v-if="tab === '邀请码'" class="card stack">
      <div class="row">
        数量<a-input-number
          v-model:value="inv.count"
          :min="1"
        />每码次数<a-input-number
          v-model:value="inv.uses"
          :min="1"
        />有效天数<a-input-number v-model:value="inv.days" :min="1" /><a-button
          type="primary"
          @click="invite"
          >生成</a-button
        >
      </div>
      <div class="row between line" v-for="c in codes">
        <a-typography-text copyable>{{ c.id }}</a-typography-text>剩余
        {{ c.uses }} / {{ c.total }} · {{ when(c.expires) }} 到期
      </div>
    </div>
    <div v-if="tab === '积分充值'" class="stack">
      <div class="switches">
        <button :class="{ on: !batchCredit }" @click="batchCredit = false">
          快捷充值</button
        ><button :class="{ on: batchCredit }" @click="batchCredit = true">
          批量导入
        </button>
      </div>
      <QuickCredit v-show="!batchCredit" :users="users" @refresh="refresh" />
      <div v-if="batchCredit" class="card stack">
        <h3>批量导入充值</h3>
        <p>
          每行填写学号、积分增减数、唯一凭据、原因，用逗号分隔。当前每元
          {{ s.me.config.rate }} 积分。
        </p>
        <input
          type="file"
          accept=".csv,.txt"
          @change="
            async (e) => {
              cash = await (e.target as HTMLInputElement).files![0].text();
              preview = [];
            }
          "
        />
        <a-textarea
          v-model:value="cash"
          :rows="5"
          placeholder="2026001,250,20261214-001,充值5元"
          @change="preview = []"
        /><a-button @click="parse">预览</a-button>
        <div v-for="x in preview">
          {{ x.studentId }} · {{ x.amount }} · {{ x.ref }} · {{ x.reason }}
          {{ x.result }}
        </div>
        <a-button
          type="primary"
          v-if="preview.length && !preview[0].result"
          @click="credit"
          >确认入账</a-button
        >
      </div>
    </div>
  </div>
</template>

<style scoped>
.member-filters {
  display: grid;
  align-items: center;
  grid-template-columns: repeat(3, minmax(0, 1fr)) auto auto;
  gap: 10px;
  margin-top: 12px;
}
@media (max-width: 900px) {
  .member-search { flex-basis: 100%; max-width: none; }
  .member-filters { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .member-filters .ant-btn { justify-self: start; padding-inline: 0; }
}
</style>
