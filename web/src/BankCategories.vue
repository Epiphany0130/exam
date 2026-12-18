<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { use, type Row } from "./store";

const s = use();
const emit = defineEmits(["open"]);
const group = ref<string>();
const subject = ref<string>();
const type = ref("subject");
const draft = ref<Row>();
const sharing = ref(false);
const saving = ref(false);
const classes = computed(() => s.groups.filter(g => g.type === "class"));
const classOptions = computed(() => classes.value.map(g => ({
  value: g.id, label: g.name + (classes.value.some(x => x.id !== g.id && x.name === g.name) ? " · " + s.name(g.parent) : ""),
})));
function assigned(x: Row) {
  return classes.value.filter(g => x.audience?.includes(g.id) || x.audience?.includes(g.parent)).map(g => g.id);
}
function scope(x: Row) {
  const ids = assigned(x);
  return classOptions.value.filter(g => ids.includes(g.value)).map(g => g.label).join("、") || "未分配，仅管理员可见";
}
const banks = computed(() => s.subjects.filter(x => !group.value || assigned(x).includes(group.value)));
const options = computed(() => s.subjectOptions.filter(x => banks.value.some(b => b.id === x.value)));
const available = computed(() => s.subjectOptions.filter(x => !banks.value.some(b => b.id === x.value)));
const selected = computed(() => s.subjects.find(x => x.id === subject.value));
const source = computed(() => s.subjects.find(x => x.id === draft.value?.id));
const legacy = computed(() => s.groups.some(g => g.type === "major" && source.value?.audience?.includes(g.id)));
const items = computed(() => type.value === "subject"
  ? banks.value.filter(x => !subject.value || x.id === subject.value)
  : s.cats(type.value, subject.value));
function reset() {
  subject.value = undefined;
  type.value = "subject";
}
watch(group, reset);
watch(subject, id => {
  if (id) s.subject = id;
  else type.value = "subject";
});
function edit(x?: Row, share = false) {
  sharing.value = share;
  draft.value = x ? { ...x, audience: assigned(x) } : {
    type: type.value, name: "", audience: group.value ? [group.value] : [],
  };
}
async function save() {
  if (!draft.value || saving.value) return;
  saving.value = true;
  try {
    const d = draft.value;
    const result = await s.act("category", sharing.value
      ? { id: source.value!.id, name: source.value!.name, type: "subject",
          audience: [...new Set([...(source.value!.audience || []), group.value])] }
      : { type: d.type, id: d.id, name: d.name.trim(),
          ...(d.type === "subject" ? { audience: d.audience } : { subject: subject.value }) });
    if (d.type === "subject") subject.value = banks.value.find(b => b.id === result.id)?.id;
    draft.value = undefined;
  } finally {
    saving.value = false;
  }
}
async function remove(x: Row) {
  await s.act("category", { ...x, remove: true });
  if (x.id === subject.value) reset();
}
</script>

<template>
  <section class="card stack">
    <div class="pickers">
      <div class="stack">
        <strong>班级</strong>
        <a-select v-model:value="group" placeholder="全部班级" allow-clear show-search
          option-filter-prop="label" :options="classOptions" />
      </div>
      <div class="stack">
        <strong>科目</strong>
        <a-select v-model:value="subject" placeholder="全部科目" allow-clear show-search
          option-filter-prop="label" :options="options" />
      </div>
    </div>
    <div class="row between">
      <a-radio-group v-model:value="type" button-style="solid">
        <a-radio-button value="subject">题库</a-radio-button>
        <a-radio-button value="chapter" :disabled="!selected">章节</a-radio-button>
        <a-radio-button value="tag" :disabled="!selected">知识点</a-radio-button>
      </a-radio-group>
      <div class="row">
        <a-button v-if="type === 'subject'" :disabled="!group || !available.length" @click="edit(undefined, true)">共享已有题库</a-button>
        <a-button type="primary" @click="edit()">{{ type === 'subject' ? '新建独立题库' : type === 'chapter' ? '新增章节' : '新增知识点' }}</a-button>
      </div>
    </div>
    <small v-if="type === 'subject'">独立题库可使用相同科目名，题目互不影响。共享题库的修改会同步给所有关联班级。</small>
    <small v-else>{{ selected?.name }} · {{ selected && scope(selected) }}</small>
    <a-empty v-if="!items.length" :description="type === 'subject' ? '该班暂无题库，可新建或共享已有题库' : '暂无分类'" />
    <div class="row between line" v-for="x in items" :key="x.id">
      <div class="grow">
        <strong>{{ x.name }}</strong>
        <template v-if="type === 'subject'">
          <span class="muted">　{{ s.bank.questions.filter(q => q.subject === x.id).length }} 题</span>
          <div>{{ assigned(x).length > 1 ? '共享 · ' : '' }}{{ scope(x) }}</div>
        </template>
      </div>
      <div class="row">
        <a-button v-if="type === 'subject'" @click="emit('open', x.id)">查看题目</a-button>
        <a-button @click="edit(x)">{{ type === 'subject' ? '编辑班级与名称' : '改名' }}</a-button>
        <a-popconfirm :title="type === 'subject' ? '删除整个题库？仅解除班级关联请编辑班级。' : '确认删除？'" @confirm="remove(x)">
          <a-button danger>删除</a-button>
        </a-popconfirm>
      </div>
    </div>
    <a-modal v-if="draft" open :title="sharing ? '共享已有题库' : draft.id ? '编辑分类' : type === 'subject' ? '新建独立题库' : '新增分类'"
      :confirm-loading="saving" :ok-text="sharing ? '确认共享' : '保存'" cancel-text="取消"
      :ok-button-props="{ disabled: sharing ? !source : !draft.name?.trim() }"
      @cancel="!saving && (draft = undefined)" @ok="save">
      <div class="stack">
        <template v-if="sharing">
          <strong>共享给 {{ s.name(group) }}</strong>
          <a-select v-model:value="draft.id" placeholder="选择已有科目题库" show-search option-filter-prop="label" :options="available" />
          <small v-if="source">当前班级范围　{{ scope(source) }}</small>
          <small>保留原班级，共用同一份题目、章节和知识点。</small>
        </template>
        <template v-else>
          <template v-if="type === 'subject'">
            <strong>关联班级</strong>
            <a-select mode="multiple" v-model:value="draft.audience" allow-clear option-filter-prop="label"
              placeholder="选择班级，可多选" :options="classOptions" />
            <small v-if="legacy">保存后将按当前班级分配，今后新增班级需手动勾选。</small>
            <small>{{ draft.audience.length ? '多选班级将共用这份题库。' : '留空时学生不可见，关联考试也会隐藏。' }}</small>
          </template>
          <a-input v-model:value="draft.name" :placeholder="type === 'subject' ? '科目名称' : '名称'" />
        </template>
      </div>
    </a-modal>
  </section>
</template>

<style scoped>
.pickers { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.pickers .stack { min-width: 0; gap: 8px; }
.pickers .ant-select { width: 100%; }
@media (max-width: 640px) { .pickers { grid-template-columns: 1fr; } }
</style>
