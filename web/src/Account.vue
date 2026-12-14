<script setup lang="ts">
import { ref, onMounted } from "vue";
import { api, use, when, type Row } from "./store";
const s = use(),
  m = s.me,
  notice = ref<Row>({}),
  rows = ref<Row[]>([]),
  profile = ref<Row>({ email: m.email }),
  cfg = ref({ ...m.config });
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
        <h1>{{ m.name }}</h1>
        <p>
          {{ m.username }} ·
          {{ m.admin ? "管理员" : s.name(m.major) + " / " + s.name(m.group) }}
        </p>
      </div>
      <a-button @click="logout">退出登录</a-button>
    </div>
    <div class="split">
      <div class="stack">
        <div v-if="m.admin" class="card stack">
          <h2>公告管理</h2>
          <a-input v-model:value="notice.title" placeholder="标题" /><a-textarea
            v-model:value="notice.text"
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
          <h2>积分中心</h2>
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
          <div class="scroll">
            <div class="row line between" v-for="r in rows">
              <div>
                {{ r.reason }}
                <p>{{ when(r.at) }} · 余额 {{ r.balance }}</p>
                <small v-if="m.admin">{{ r.owner }} · {{ r.id }}</small>
              </div>
              <b>{{ r.amount > 0 ? "+" : "" }}{{ r.amount }}</b>
            </div>
          </div>
        </div>
        <div class="card">
          <h2>纠错记录</h2>
          <a-empty v-if="!s.news.feedback.length" description="暂无反馈" />
          <div v-for="x in s.news.feedback" class="line stack">
            <b>{{ x.title }}</b
            >{{ x.text }}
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
        <h3>偏好设置</h3>
        <label
          class="row between"
          v-for="[key, label] in [
            ['dark', '深色模式'],
            ['auto', '答对自动下一题'],
            ['shuffle', '打乱选项'],
          ]"
          >{{ label
          }}<a-switch
            :checked="!!s.me[key]"
            @change="(v) => s.act('profile', { [key]: v })"
        /></label>
        <h3>账号安全</h3>
        <a-input
          v-model:value="profile.email"
          placeholder="私密邮箱（选填）"
        /><a-input-password
          v-model:value="profile.old"
          placeholder="当前密码"
        /><a-input-password
          v-model:value="profile.password"
          placeholder="新密码（留空不改）"
        /><a-button @click="update">保存账号设置</a-button>
      </div>
    </div>
  </div>
</template>
