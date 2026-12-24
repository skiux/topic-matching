<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { assignTopic, listAssignableTopics, type AssignableTopic } from '@/api/admissions'
import type { Participant } from '@/api/participants'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import ReasonDialog from './ReasonDialog.vue'

/** The administrator chooses a topic for a student and then gives the reason (FR-14) */
const { batchId, student, reload } = defineProps<{
  batchId: number
  student: Participant
  reload: () => Promise<void>
}>()
const emit = defineEmits<{ close: [] }>()

const title = `指派题目：${student.studentNo} ${student.name}`

const keyword = ref('')
const { page, list, loading, load, search } = usePages(
  (part: string | undefined, page, size) =>
    listAssignableTopics(batchId, student.studentId, part, page, size),
  () => keyword.value.trim() || undefined,
)

onMounted(load)

const LEVELS = [
  { key: 'topicPlaces', label: '题目' },
  { key: 'majorPlaces', label: '本专业' },
  { key: 'teacherPlaces', label: '教师' },
] as const

/** Why the topic cannot be chosen; empty if there is a place at every level */
function fullReason(topic: AssignableTopic): string {
  const full = LEVELS.filter(({ key }) => topic[key] < 1).map(({ label }) => label)
  return full.length ? `${full.join('、')}已满` : ''
}

const RULED_OUT = '教师退回过该生的志愿，或该生拒绝过这道题'

const chosen = ref<AssignableTopic>()
/** Whether the topic is to be assigned although it is ruled out */
const confirmed = ref(false)

function choose(topic: AssignableTopic) {
  chosen.value = topic
  confirmed.value = false
}

/** After a conflict: the topic may be full by now, then another one can be chosen */
async function chooseAgain() {
  chosen.value = undefined
  await Promise.all([load(), reload()])
}

async function assign(reason: string) {
  const request = {
    studentId: student.studentId,
    topicId: chosen.value!.id,
    reason,
    exclusionConfirmed: confirmed.value,
  }
  await assignTopic(batchId, request, chooseAgain)
  emit('close')
  await reload()
}
</script>

<template>
  <el-dialog
    :model-value="true"
    :title="title"
    width="760px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <div class="topics">
      <p class="hint">
        以下是已通过审核、面向该生专业（{{ student.major.name }}）的题目，三项余量都不为 0
        才能指派。余量不足时，可以先在“名额与供需”页面调增教师名额，在“题目”页面调增题目容量和专业配额。
      </p>
      <el-form inline @submit.prevent="search">
        <el-form-item label="题目名称或教师姓名包含">
          <el-input v-model="keyword" autocomplete="off" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
        </el-form-item>
      </el-form>
      <template v-if="list">
        <el-table :data="list.items" empty-text="没有符合条件的题目">
          <el-table-column prop="title" label="题目" min-width="180" />
          <el-table-column prop="teacherName" label="指导教师" width="90" />
          <el-table-column
            v-for="{ key, label } in LEVELS"
            :key="key"
            :prop="key"
            :label="`${label}余量`"
            :width="label.length * 14 + 54"
          />
          <el-table-column label="说明" min-width="125">
            <template #default="{ row }">
              <div>{{ fullReason(row as AssignableTopic) }}</div>
              <div v-if="row.ruledOut">{{ RULED_OUT }}</div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="60" fixed="right">
            <template #default="{ row }">
              <el-button
                link
                size="small"
                type="primary"
                :disabled="!!fullReason(row as AssignableTopic)"
                @click="choose(row as AssignableTopic)"
              >
                选择
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-model:current-page="page"
          layout="total, prev, pager, next"
          :page-size="PAGE_SIZE"
          :total="list.total"
          :disabled="loading"
          @current-change="load"
        />
      </template>
    </div>
  </el-dialog>

  <ReasonDialog
    v-if="chosen"
    :title="title"
    :request="assign"
    :incomplete="chosen.ruledOut && !confirmed"
    @close="chosen = undefined"
  >
    <p>题目“{{ chosen.title }}”（{{ chosen.teacherName }}）。指派后立即生效，不需要学生确认。</p>
    <template v-if="chosen.ruledOut">
      <el-alert type="warning" show-icon :closable="false" :title="`${RULED_OUT}。`" />
      <el-form-item>
        <el-checkbox v-model="confirmed">已知悉，并在原因中说明</el-checkbox>
      </el-form-item>
    </template>
  </ReasonDialog>
</template>

<style scoped>
.topics {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
