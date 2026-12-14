<script setup lang="ts">
import { ref, onMounted } from "vue";
import { use, api, when, opts, type Row } from "./store";
const s = use(),
  tab = ref("用户"),
  users = ref<Row[]>([]),
  codes = ref<Row[]>([]),
  search = ref(""),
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
    await refresh();
  } finally {
    uploading.value = false;
  }
}
async function refresh() {
  users.value = (await api("users")).items;
  codes.value = (await api("invites")).items;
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
    <a-segmented
      v-model:value="tab"
      :options="['用户', '名单导入', '专业班级', '邀请码', '积分充值']"
    />
    <div v-if="tab === '名单导入'" class="card stack">
      <div class="row between">
        <h2>导入学生名单</h2>
        <a href="/roster.csv" download="学生名单模板.csv">下载名单模板</a>
      </div>
      <p>
        支持 Excel 和 UTF-8
        CSV。首行需包含学号，建议将学号列设为文本。可附真实姓名、专业和班级。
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
      <div class="row">
        <a-input
          class="grow"
          v-model:value="search"
          placeholder="搜索姓名或学号"
        /><a-button type="primary" @click="edit({})">新增学生</a-button>
      </div>
      <div
        class="line row between"
        v-for="u in users.filter(
          (x) => !x.admin && (x.name + x.studentId).includes(search),
        )"
      >
        <div>
          {{ u.name || "待设置" }} · {{ u.studentId }}
          <span class="pill" v-if="u.pending">待激活</span>
          <p>
            {{ s.name(u.major) }} / {{ s.name(u.group) }} · {{ u.balance }} 积分
          </p>
        </div>
        <div class="row">
          <a-button @click="edit(u)">修改</a-button
          ><a-button @click="toggle(u, { disabled: !u.disabled })">{{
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
    <div v-if="tab === '积分充值'" class="card stack">
      <h3>单笔 / 批量充值</h3>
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
</template>
