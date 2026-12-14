<script setup lang="ts">
import { DatePicker } from "ant-design-vue";
import {
  Users,
  Activity,
  Library,
  CheckCircle2,
  TrendingUp,
  ChartColumn,
  BookOpen,
  BookmarkX,
  Trophy,
  Cpu,
} from "lucide-vue-next";
import { ref, computed, onMounted, watch, onUnmounted, nextTick } from "vue";
import { api, use, type Row } from "./store";
import { rank, streak } from "./rules";
import * as charts from "echarts/core";
import { BarChart, LineChart } from "echarts/charts";
import { GridComponent, TooltipComponent } from "echarts/components";
import { CanvasRenderer } from "echarts/renderers";
charts.use([
  BarChart,
  LineChart,
  GridComponent,
  TooltipComponent,
  CanvasRenderer,
]);
const s = use(),
  admin = s.me.admin,
  report = ref<Row>({ events: [], usage: [], users: [] }),
  start = ref(""),
  end = ref(""),
  period = ref("今日"),
  scope = ref("all"),
  by = ref("count"),
  board = ref<Row[]>([]);
const date = (t) => new Date(Number(t) + 28800000).toISOString().slice(0, 10);
const inside = (t) =>
  !!t &&
  (!start.value || date(t) >= start.value) &&
  (!end.value || date(t) <= end.value);
const events = computed(() =>
  (admin ? report.value : s.stats).events.filter((e) => inside(e.at)),
);
const usage = computed(() => report.value.usage.filter((x) => inside(x.at)));
const active = computed(
  () =>
    new Set([
      ...events.value.map((x) => x.owner),
      ...report.value.users.filter((x) => inside(x.last)).map((x) => x.id),
    ]).size,
);
const days = computed(() => {
  const dates = [
    ...new Set<string>(events.value.map((x) => date(x.at))),
  ].sort();
  if (
    dates.length > 1 ||
    start.value ||
    end.value ||
    (dates.length && dates[0] < date(Date.now() - 6 * 86400000))
  )
    return dates;
  const today = Date.now();
  return Array.from({ length: 7 }, (_, i) => date(today - (6 - i) * 86400000));
});
const exams = computed(() =>
  s.attempts
    .filter((a) => a.state === "已发布" && inside(a.submitted))
    .sort((a, b) => a.submitted - b.submitted),
);
const sections = computed(() =>
  s.subjects.map((c) => {
    const ev = events.value.filter((e) => e.subject === c.id),
      qs = s.bank.questions.filter((q) => q.subject === c.id);
    return {
      ...c,
      count: ev.length,
      rate: ev.length
        ? Math.round((100 * ev.filter((e) => e.right).length) / ev.length) + "%"
        : "—",
      wrong: qs.filter((q) => s.bank.wrong.includes(q.id)).length,
      done: qs.filter((q) => ev.some((e) => e.question === q.id)).length,
      max: qs.length,
    };
  }),
);
const hot = computed(() =>
  s.bank.questions
    .map((q) => ({
      ...q,
      errors: events.value.filter((x) => x.question === q.id && !x.right)
        .length,
    }))
    .filter((q) => q.errors)
    .sort((a, b) => b.errors - a.errors)
    .slice(0, 10),
);
const volume = ref(),
  trend = ref();
let instances: charts.ECharts[] = [];
function plot(el, labels, values, type) {
  const chart = charts.init(el);
  instances.push(chart);
  chart.setOption({
    grid: { left: 34, right: 16, bottom: 30, top: 24 },
    tooltip: { trigger: "axis" },
    xAxis: {
      type: "category",
      data: labels,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: "#82918b", formatter: (v) => v.slice(5, 10) },
    },
    yAxis: {
      type: "value",
      minInterval: 1,
      max: type === "line" ? 100 : undefined,
      axisLabel: {
        color: "#82918b",
        formatter: type === "line" ? "{value}%" : "{value}",
      },
      splitLine: { lineStyle: { type: "dashed", color: "#8da39936" } },
    },
    series: [
      {
        type,
        data: values,
        color: "#20ac82",
        smooth: true,
        areaStyle: type === "line" ? { opacity: 0.06 } : undefined,
        barMaxWidth: 35,
        itemStyle: { borderRadius: [8, 8, 0, 0] },
      },
    ],
  });
}
function draw() {
  instances.forEach((x) => x.dispose());
  instances = [];
  plot(
    volume.value,
    days.value,
    days.value.map((d) => events.value.filter((e) => date(e.at) === d).length),
    "bar",
  );
  if (trend.value)
    plot(
      trend.value,
      exams.value.map(
        (x) => date(x.submitted) + " " + x.title + " " + x.total + "/" + x.max,
      ),
      exams.value.map((x) => Math.round((x.total * 100) / x.max)),
      "line",
    );
}
function resize() {
  instances.forEach((x) => x.resize());
}
async function scores() {
  board.value = (
    await api("stats", { scope: scope.value, period: period.value })
  ).board;
}
onMounted(async () => {
  if (admin) report.value = await api("dashboard");
  else await scores();
  await nextTick();
  if (volume.value) {
    draw();
    window.addEventListener("resize", resize);
  }
});
watch([scope, period], scores);
watch([start, end], async () => {
  await nextTick();
  draw();
});
onUnmounted(() => {
  instances.forEach((x) => x.dispose());
  window.removeEventListener("resize", resize);
});
</script>
<template>
  <div class="stack">
    <div class="row between">
      <h1>{{ admin ? "数据看板" : "学习统计" }}</h1>
      <div class="row stat-dates">
        <DatePicker
          v-model:value="start"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          placeholder="开始日期"
        />至<DatePicker
          v-model:value="end"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          placeholder="结束日期"
        />
      </div>
    </div>
    <div class="metrics">
      <div
        v-for="([name, n], index) in admin
          ? [
              ['用户总数', report.users.length],
              ['活跃用户', active],
              ['在库题目', s.bank.questions.length],
              ['有效练习', events.length],
            ]
          : [
              ['练习次数', events.length],
              ['连续学习', streak(s.stats.events.map((x) => x.at)) + ' 天'],
              ['错题', s.bank.wrong.length],
              ['已完成考试', exams.length],
            ]"
        class="card"
      >
        <p>
          <component :is="[Users, Activity, Library, CheckCircle2][index]" />{{
            name
          }}
        </p>
        <div class="metric">{{ n }}</div>
      </div>
    </div>
    <div class="grid">
      <div class="card">
        <h3><ChartColumn />每日刷题量</h3>
        <div ref="volume" style="height: 225px" />
      </div>
      <div class="card" v-if="!admin">
        <h3><TrendingUp />模拟考试得分率</h3>
        <p class="no-data" v-show="!exams.length">完成考试后可查看成绩变化</p>
        <div
          ref="trend"
          :style="{
            height: exams.length ? '225px' : '1px',
            visibility: exams.length ? 'visible' : 'hidden',
          }"
        />
      </div>
    </div>
    <div class="grid">
      <div class="card">
        <h3><BookOpen />各科练习</h3>
        <p v-if="!sections.length" class="no-data">暂无科目</p>
        <div v-for="x in sections" class="line">
          <b>{{ x.name }}</b> · {{ x.count }} 次 · 正确率 {{ x.rate }}
          <p v-if="!admin">
            进度 {{ x.done }} / {{ x.max }} · {{ x.wrong }} 道错题
          </p>
        </div>
      </div>
      <div v-if="admin" class="card">
        <h3><BookmarkX />高频错题</h3>
        <p v-if="!hot.length" class="no-data">暂无错题</p>
        <div class="line" v-for="q in hot">
          {{ q.errors }} 次 · {{ q.title }}
        </div>
      </div>
      <div v-else class="card stack">
        <h3><Trophy />实名排行榜</h3>
        <a-segmented
          v-model:value="period"
          :options="['今日', '本周', '总榜']"
        />
        <div class="row">
          <a-select
            v-model:value="scope"
            :options="[
              { label: '全站', value: 'all' },
              { label: '专业', value: 'major' },
              { label: '班级', value: 'group' },
            ]"
          /><a-select
            v-model:value="by"
            :options="[
              { label: '刷题量', value: 'count' },
              { label: '正确率', value: 'rate' },
            ]"
          />
        </div>
        <div class="row between" v-for="r in rank(board, by)">
          <b>{{ r.rank }} · {{ r.name }}</b
          >{{ r.count }} 次 · {{ Math.round(r.rate * 100) }}%
        </div>
      </div>
    </div>
    <div class="card stack" v-if="admin">
      <div class="row between">
        <h3><Cpu />MiMo 用量</h3>
        <span class="pill" :class="{ warm: !report.configured }"
          >{{ report.model }} ·
          {{ report.configured ? "已配置" : "未配置" }}</span
        >
      </div>
      <div class="usage-row" v-for="type in ['导入', '讲题']">
        <template v-for="list in [usage.filter((x) => x.type === type)]"
          ><b>{{ type }}</b
          ><span>{{ list.length }} 次调用</span
          ><span>{{ list.filter((x) => !x.success).length }} 次失败</span
          ><span>输入 {{ list.reduce((n, x) => n + x.input, 0) }}</span
          ><span>输出 {{ list.reduce((n, x) => n + x.output, 0) }}</span
          ><b
            >¥ {{ list.reduce((n, x) => n + x.cost, 0).toFixed(5) }}
            {{ list.some((x) => x.estimated) ? "含估算" : "" }}</b
          ></template
        >
      </div>
    </div>
  </div>
</template>
