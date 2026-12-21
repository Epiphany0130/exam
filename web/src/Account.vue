<script setup lang="ts">
import Countdown from "./Countdown.vue";
import {
  Coins,
  Megaphone,
  SlidersHorizontal,
  ShieldCheck,
  MessagesSquare,
  LogOut,
} from "lucide-vue-next";
import { ref, onMounted } from "vue";
import { api, use, when, type Row } from "./store";
const s = use(),
  m = s.me,
  notice = ref<Row>({}),
  members = ref<Row>({}),
  rows = ref<Row[]>([]),
  profile = ref<Row>({ email: m.email }),
  cfg = ref({ ...m.config });
onMounted(async () => {
  if (m.admin)
    members.value = Object.fromEntries(
      (await api("users")).items.map((u) => [u.id, u.name || u.studentId]),
    );
});
onMounted(
  async () =>
    (rows.value = (await api("ledger")).items.sort((a, b) => b.at - a.at)),
);
async function logout() {
  await api("logout");
  localStorage.removeItem("passup");
  location.href = location.pathname;
}
async function update() {
  await api("profile", profile.value);
  if (profile.value.password) await logout();
  else {
    profile.value.old = "";
    await s.refresh();
  }
}
</script>
<template>
  <div class="stack">
    <div class="hero">
      <div>
        <h1>{{ m.admin ? "运营中心" : m.name }}</h1>
        <p>
          {{ m.studentId }} ·
          {{ m.admin ? "管理员" : s.name(m.major) + " / " + s.name(m.group) }}
        </p>
      </div>
      <a-button @click="logout"><LogOut :size="15" />退出登录</a-button>
    </div>
    <div class="split">
      <div class="stack">
        <Countdown v-if="m.admin" />
        <div v-if="m.admin" class="card stack">
          <h2><Megaphone />公告管理</h2>
          <a-input v-model:value="notice.title" placeholder="标题" /><a-textarea
            v-model:value="notice.text"
            :rows="3"
            placeholder="内容"
          /><a-button
            type="primary"
            @click="
              async () => {
                await s.act('notice', notice);
                notice = {};
              }
            "
            >发布公告</a-button
          >
          <div class="row between" v-for="n in s.news.notices">
            {{ n.title }}<a-button @click="notice = { ...n }">编辑</a-button
            ><a-popconfirm
              title="确认删除？"
              @confirm="s.act('notice', { id: n.id, remove: true })"
              ><a-button danger>删除</a-button></a-popconfirm
            >
          </div>
        </div>
        <div class="card stack">
          <h2><Coins />积分中心</h2>
          <div v-if="m.admin" class="stack">
            <div class="row">
              赠送<a-input-number
                :min="0"
                v-model:value="cfg.gift"
              />每元积分<a-input-number :min="1" v-model:value="cfg.rate" />
            </div>
            <a-input
              v-model:value="cfg.contact"
              placeholder="购买联系方式"
            /><a-button @click="s.act('config', cfg)">更新规则</a-button>
          </div>
          <template v-else
            ><b class="metric">{{ s.me.balance }} 积分</b>
            <p>
              1 元 = {{ s.me.config.rate }} 积分 · {{ s.me.config.contact }}
            </p></template
          >
          <h3>积分明细</h3>
          <div class="scroll ledger">
            <div class="row line between" v-for="r in rows">
              <div>
                {{ r.reason }}
                <p>{{ when(r.at) }} · 余额 {{ r.balance }}</p>
                <small v-if="m.admin"
                  >{{ members[r.owner] || "已删除用户" }}
                  <span v-if="r.id.startsWith('cash-')">
                    · {{ r.id.slice(5) }}</span
                  ></small
                >
              </div>
              <b :class="r.amount > 0 ? 'ok' : ''"
                >{{ r.amount > 0 ? "+" : "" }}{{ r.amount }}</b
              >
            </div>
          </div>
        </div>
        <div class="card">
          <h2><MessagesSquare />纠错记录</h2>
          <a-empty v-if="!s.news.feedback.length" description="暂无反馈" />
          <div v-for="x in s.news.feedback" class="line stack">
            <b>{{ x.title }}</b>{{ x.text }}
            <p>{{ x.result || "待处理" }}</p>
            <template v-if="m.admin"
              ><a-button
                @click="
                  s.edit = x.question;
                  $router.push('/bank');
                "
                >打开原题</a-button
              ><a-input
                v-model:value="x.reply"
                placeholder="修正或驳回说明"
              /><a-button
                @click="s.act('resolve', { id: x.id, result: x.reply })"
                >回复</a-button
              ></template
            >
          </div>
        </div>
      </div>
      <div class="card stack">
        <h3><SlidersHorizontal />偏好设置</h3>
        <template v-if="!m.admin">
          <small>单选、多选、判断提交后答对自动进入下一题，答错停留查看解析。</small>
          <b>练习提交方式（单选、判断）</b>
          <a-radio-group
            aria-label="练习提交方式"
            :value="!!s.me.manualSubmit"
            @change="s.act('profile', { manualSubmit: $event.target.value })"
          >
            <a-radio :value="false">点选即提交</a-radio>
            <a-radio :value="true">手动提交</a-radio>
          </a-radio-group>
          <small v-if="s.me.manualSubmit"
            >可反复改选，点击底部「提交」后判分。</small
          >
        </template>
        <label
          class="row between"
          v-for="[key, label] in m.admin
            ? [['dark', '深色模式']]
            : [
                ['dark', '深色模式'],
                ['auto', '填空、计算、简答、编程答对自动下一题'],
                ['shuffle', '打乱选项'],
              ]"
          >{{ label
          }}<a-switch
            :checked="!!s.me[key]"
            @change="(v) => s.act('profile', { [key]: v })"
        /></label>
        <hr />
        <h3><ShieldCheck />账号安全</h3>
        <a-input
          v-model:value="profile.email"
          placeholder="预留邮箱"
        /><a-input-password
          v-model:value="profile.old"
          placeholder="当前密码"
        /><a-input-password
          v-model:value="profile.password"
          placeholder="新密码"
        /><a-button @click="update">保存账号设置</a-button>
      </div>
    </div>
  </div>
</template>
