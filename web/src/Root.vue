<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch, defineAsyncComponent } from "vue";
import { useRoute, useRouter } from "vue-router";
import Brand from "./Brand.vue";
import Desk from "./Desk.vue";
import zhCN from "ant-design-vue/es/locale/zh_CN";
import { theme, message } from "ant-design-vue";
import {
  BookOpen,
  BookPlus,
  ClipboardList,
  ChartNoAxesColumn,
  UserRound,
  ChevronDown,
  Moon,
  Sun,
  Boxes,
  Users,
  Settings,
  GraduationCap,
} from "lucide-vue-next";
import { api, use, opts, recovery, type Row } from "./store";
const s = use(),
  route = useRoute(),
  router = useRouter();
const pages: any = {
  upload: defineAsyncComponent(() => import("./UploadBank.vue")),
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
        ["upload", "添加题库", BookPlus],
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
// Ant Design renders overlays under body, outside the themed app shell.
watch(
  () => s.me.dark,
  (dark) => document.body.classList.toggle("passup-dark", !!dark),
  { immediate: true },
);
onUnmounted(() => document.body.classList.remove("passup-dark"));
const realName = ref("");
async function correctName() {
  if (busy.value || !realName.value.trim()) return;
  busy.value = true;
  try {
    await api("correctName", { name: realName.value.trim() });
    location.replace(location.pathname);
  } finally {
    busy.value = false;
  }
}
async function signOut() {
  await api("logout");
  localStorage.removeItem("passup");
  location.replace(location.pathname);
}
async function checkAccess() {
  if (document.hidden || !s.me.id || s.me.admin || busy.value) return;
  const status = await api("access").catch(() => null);
  if (status && (status.nameBlocked !== !!s.me.nameBlocked || status.permanent !== !!s.me.permanent)) location.reload();
}
const accessTimer = window.setInterval(checkAccess, 15000);
document.addEventListener("visibilitychange", checkAccess);
onUnmounted(() => {
  clearInterval(accessTimer);
  document.removeEventListener("visibilitychange", checkAccess);
});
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
    ).catch(() => null);
    if (!r) return;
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
    :locale="zhCN"
    :auto-insert-space-in-button="false"
    :theme="{
      algorithm: s.me.dark ? theme.darkAlgorithm : theme.defaultAlgorithm,
      token: {
        colorPrimary: s.me.dark ? '#696969' : '#078362',
        colorLink: s.me.dark ? '#dedede' : '#087e60',
        colorText: s.me.dark ? '#f5f5f5' : '#1b2926',
        colorTextPlaceholder: s.me.dark ? '#999999' : '#949e9c',
        colorBorder: s.me.dark ? '#404040' : '#dfe6e3',
        borderRadius: 9,
        controlHeight: 39,
        fontSize: 14,
      },
    }"
  >
    <div
      class="shell"
      :class="{
        dark: s.me.dark,
        admin: s.me.admin,
        student: s.me.id && !s.me.admin,
      }"
    >
      <div v-if="loading" class="center"><a-spin /></div>
      <div v-else-if="!s.me.id" class="center">
        <div class="login">
          <aside>
            <Brand /><Desk />
            <div>
              <h1>今天，再懂一点。</h1>
              <p>分科练习 · 错题回顾 · 模拟考试</p>
            </div>
          </aside>
          <form @submit.prevent="auth" class="stack">
            <Brand />
            <div class="auth-heading">
              <h2>{{ mode === "登录" ? "欢迎回来" : mode }}</h2>
              <p v-if="mode === '登录'">登录 PassUp，继续你的学习进度</p>
            </div>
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
              <small v-if="onboarding">若名单已登记姓名，请填写与名单一致的真实姓名。</small>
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
            <p v-if="mode === '找回密码'">
              如果忘记或遗失恢复码，请联系管理员重置密码。
            </p>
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
      <div v-else-if="s.me.permanent" class="center">
        <section class="card stack" style="width: min(100%, 440px)">
          <Brand />
          <h2>账号已永久封禁</h2>
          <p>由于您多次违反平台规定，您的账号已被永久封禁，如需解除请联系管理员</p>
          <small>学号 {{ s.me.studentId }}</small>
          <a-button @click="signOut">退出登录</a-button>
        </section>
      </div>
      <div v-else-if="s.me.nameBlocked" class="center">
        <form class="card stack" style="width: min(100%, 440px)" @submit.prevent="correctName">
          <Brand />
          <h2>请修改真实姓名</h2>
          <p v-if="s.me.renameAfterRelease">管理员已解除永久封禁。请修改真实姓名，保存后即可恢复使用。</p>
          <p v-else>由于系统检测未使用真实学生信息，您的账号被临时封禁，修改信息后即可恢复账号使用，二次检测发现信息造假将会永久封禁</p>
          <small>学号 {{ s.me.studentId }} · 当前姓名 {{ s.me.name }}</small>
          <a-input v-model:value="realName" placeholder="真实姓名" required :maxlength="80" />
          <a-button type="primary" html-type="submit" :loading="busy"
            :disabled="!realName.trim() || realName.trim() === s.me.name">保存并恢复使用</a-button>
          <a-button type="text" @click="signOut">退出登录</a-button>
        </form>
      </div>
      <template v-else>
        <header class="appbar">
          <div class="wrap">
            <Brand />
            <span v-if="s.me.admin" class="workspace-label">管理工作台</span>
            <nav>
              <button
                v-for="[key, label, icon] in nav"
                :key="key"
                :class="{ active: page === key, addBank: key === 'upload' }"
                :aria-current="page === key ? 'page' : undefined"
                @click="router.push('/' + key)"
              >
                <component :is="icon" :size="19" :stroke-width="1.8" /><span
                  >{{ label
                  }}<span v-if="s.me.admin" class="long-name">{{
                    (
                      {
                        stats: "概览",
                        bank: "管理",
                        exam: "管理",
                        manage: "管理",
                        account: "中心",
                      } as any
                    )[key]
                  }}</span></span
                >
              </button>
            </nav>
            <div class="identity">
              <button
                class="theme-btn"
                :aria-label="s.me.dark ? '切换浅色' : '切换深色'"
                @click="s.act('profile', { dark: !s.me.dark })"
              >
                <component :is="s.me.dark ? Sun : Moon" :size="17" /><span>{{
                  s.me.dark ? "浅色模式" : "深色模式"
                }}</span>
              </button>
              <button class="profile" @click="router.push('/account')">
                <span class="avatar"
                  ><GraduationCap v-if="s.me.admin" :size="19" /><template
                    v-else
                    >{{ s.me.name.slice(0, 1) }}</template
                  ></span
                >
                <span
                  >{{ s.me.name.slice(0, 6)
                  }}<small v-if="s.me.admin">{{ s.me.studentId }}</small></span
                ><ChevronDown :size="14" />
              </button>
            </div>
          </div>
        </header>
        <main class="wrap">
          <Suspense :timeout="0"
            ><component :is="pages[page]" :key="page" /><template #fallback
              ><div class="page-loader"><a-spin /></div></template
          ></Suspense>
        </main>
      </template>
    </div>
  </a-config-provider>
</template>
