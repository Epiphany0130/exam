<script setup lang="ts">
import { ref, computed, onMounted, watch, defineAsyncComponent } from "vue";
import { useRoute, useRouter } from "vue-router";
import { theme, message } from "ant-design-vue";
import {
  BookOpen,
  ClipboardList,
  ChartNoAxesColumn,
  UserRound,
  ArrowUpRight,
  Leaf,
  Boxes,
  Users,
  Settings,
  MessagesSquare,
} from "lucide-vue-next";
import { api, use, opts, recovery, type Row } from "./store";
const s = use(),
  route = useRoute(),
  router = useRouter();
const pages: any = {
  study: defineAsyncComponent(() => import("./Study.vue")),
  exam: defineAsyncComponent(() => import("./Exam.vue")),
  stats: defineAsyncComponent(() => import("./Stats.vue")),
  account: defineAsyncComponent(() => import("./Account.vue")),
  bank: defineAsyncComponent(() => import("./Bank.vue")),
  manage: defineAsyncComponent(() => import("./Manage.vue")),
};
const nav = computed<any[][]>(() =>
  s.me.admin
    ? [
        ["stats", "看板", ChartNoAxesColumn],
        ["bank", "题库", Boxes],
        ["exam", "考试", ClipboardList],
        ["manage", "用户", Users],
        ["account", "运营", Settings],
      ]
    : [
        ["study", "练习", BookOpen],
        ["exam", "考试", ClipboardList],
        ["stats", "统计", ChartNoAxesColumn],
        ["account", "我的", UserRound],
      ],
);
const page = computed(
  () =>
    nav.value.find((x) => x[0] === route.params.page)?.[0] || nav.value[0][0],
);
const mode = ref("登录"),
  f = ref<Row>({}),
  loading = ref(true),
  busy = ref(false);
async function boot() {
  try {
    await s.refresh();
  } finally {
    loading.value = false;
  }
}
onMounted(boot);
watch(page, () => window.scrollTo(0, 0));
const onboarding = computed(() => mode.value === "首次设置");
const registering = computed(() => onboarding.value || mode.value === "注册");
async function auth() {
  if (busy.value) return;
  const fields = registering.value
    ? ["studentId", "password", "name", "major", "group", "email"]
    : mode.value === "找回密码"
      ? ["studentId", "password", "email", "recovery"]
      : ["studentId", "password"];
  if (mode.value === "注册") fields.push("code");
  if (fields.some((k) => !f.value[k]?.trim())) {
    message.warning("请填写全部信息");
    return;
  }
  if (
    registering.value &&
    f.value.password.trim() === f.value.studentId.trim()
  ) {
    message.warning("新密码不能与学号相同");
    return;
  }

  busy.value = true;
  try {
    const r = await api(
      onboarding.value
        ? "activate"
        : mode.value === "登录"
          ? "login"
          : mode.value === "注册"
            ? "register"
            : "recover",
      f.value,
    );
    if (r.setupToken) {
      f.value = { studentId: r.studentId, setupToken: r.setupToken };
      mode.value = "首次设置";
      return;
    }
    recovery(r);
    if (r.token) {
      localStorage.passup = r.token;
      await boot();
      router.replace("/");
    }
    f.value = {};
    mode.value = "登录";
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <a-config-provider
    :auto-insert-space-in-button="false"
    :theme="{
      algorithm: s.me.dark ? theme.darkAlgorithm : theme.defaultAlgorithm,
      token: {
        colorPrimary: '#14785c',
        borderRadius: 12,
        controlHeight: 42,
        fontSize: 15,
      },
    }"
  >
    <div class="shell" :class="{ dark: s.me.dark }">
      <div v-if="loading" class="center"><a-spin /></div>
      <div v-else-if="!s.me.id" class="center">
        <div class="login">
          <aside>
            <div class="logo"><Leaf /> PassUp</div>
            <h1>今天，<br />再懂一点。</h1>
            <p>从一道题开始，稳稳准备期末。</p>
            <div class="art"><i /><i /><i /><ArrowUpRight :size="84" /></div>
          </aside>
          <form @submit.prevent="auth" class="stack">
            <h2>{{ mode === "登录" ? "欢迎回来" : mode }}</h2>
            <p v-if="onboarding">请设置新密码并填写全部注册资料。</p>
            <a-input
              required
              autocomplete="username"
              v-model:value="f.studentId"
              :disabled="onboarding"
              placeholder="学号"
            />
            <a-input-password
              required
              :autocomplete="
                mode === '登录' ? 'current-password' : 'new-password'
              "
              v-model:value="f.password"
              :placeholder="mode === '登录' ? '密码' : '设置新密码 · 至少 8 位'"
            />
            <template v-if="registering">
              <a-input required v-model:value="f.name" placeholder="真实姓名" />
              <a-select
                v-model:value="f.major"
                placeholder="专业"
                @change="f.group = undefined"
                :options="opts(s.groups.filter((x) => x.type === 'major'))"
              />
              <a-select
                v-model:value="f.group"
                placeholder="班级"
                :options="
                  opts(
                    s.groups.filter(
                      (x) => x.parent === f.major && x.type === 'class',
                    ),
                  )
                "
              />
              <a-input
                v-if="mode === '注册'"
                required
                v-model:value="f.code"
                placeholder="邀请码"
              />
            </template>
            <a-input
              v-if="mode !== '登录'"
              type="email"
              required
              v-model:value="f.email"
              placeholder="预留邮箱"
            />
            <a-input
              v-if="mode === '找回密码'"
              required
              v-model:value="f.recovery"
              placeholder="恢复码"
            />
            <a-button type="primary" html-type="submit" :loading="busy">{{
              onboarding ? "完成设置" : mode
            }}</a-button>
            <div class="row between">
              <a-button
                type="text"
                v-for="m in onboarding
                  ? ['登录']
                  : ['登录', '注册', '找回密码'].filter((x) => x !== mode)"
                @click="
                  mode = m;
                  f = {};
                "
                >{{ m }}</a-button
              >
            </div>
          </form>
        </div>
      </div>
      <template v-else>
        <header>
          <div class="wrap row between">
            <div class="logo"><Leaf /> PassUp</div>
            <nav>
              <button
                v-for="[key, label, icon] in nav"
                :class="{ active: page === key }"
                @click="router.push('/' + key)"
              >
                <component :is="icon" :size="19" />{{ label }}
              </button>
            </nav>
            <button class="avatar" @click="router.push('/account')">
              {{ s.me.name.slice(0, 4) }}
            </button>
          </div>
        </header>
        <main class="wrap"><component :is="pages[page]" :key="page" /></main>
      </template></div
  ></a-config-provider>
</template>
