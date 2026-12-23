<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  listAdmissions,
  revokeAdmission,
  type Admission,
  type AdmissionFilter,
} from '@/api/admissions'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { listParticipants, type Participant } from '@/api/participants'
import AssignDialog from '@/components/AssignDialog.vue'
import BatchHeader from '@/components/BatchHeader.vue'
import ExcludeDialog from '@/components/ExcludeDialog.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import { batchFrozen } from '@/utils/batch'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import { admissionStatusText, sourceName } from '@/utils/selection'

/** Topics are assigned by hand, admissions are revoked (FR-14) */
const { id } = defineProps<{ id: number }>()

const batch = ref<BatchDetails>()
const frozen = computed(() => batch.value && batchFrozen(batch.value))
const allocationClosed = computed(() =>
  batch.value?.rounds.some(({ type, status }) => type === 'ALLOCATION' && status === 'CLOSED'),
)
/** The status of the students who can be given a topic at present; undefined if nobody can */
const matchStatus = computed<Participant['matchStatus'] | undefined>(() => {
  if (batch.value?.currentStage?.stage === 'TOPIC_REVIEW') return 'UNMATCHED'
  // Nobody has this status any more when the batch is closed
  return allocationClosed.value ? 'MANUAL' : undefined
})

const studentKeyword = ref('')
const students = reactive(
  usePages(
    (keyword: string | undefined, page, size) =>
      listParticipants(id, { matchStatus: matchStatus.value, keyword }, page, size),
    () => studentKeyword.value.trim() || undefined,
  ),
)

const SOURCES: Record<Admission['source'], string> = {
  DUAL_SELECTION: '双选',
  ALLOCATION_PREFERENCE: '调剂（志愿命中）',
  ALLOCATION_RANDOM: '调剂（随机分配）',
  MANUAL: '人工',
  PRE_ASSIGNED: '人工（预分配）',
}
const entered = ref<AdmissionFilter>({})
const admissions = reactive(
  usePages(
    (filter: AdmissionFilter, page, size) => listAdmissions(id, filter, page, size),
    () => ({ ...entered.value, keyword: entered.value.keyword?.trim() || undefined }),
  ),
)

async function load() {
  batch.value = await fetchBatch(id)
  await Promise.all([matchStatus.value && students.load(), admissions.load()])
}

onMounted(load)

// What the dialogs are open for
const assigning = ref<Participant>()
const excluding = ref<Participant>()
const revoking = ref<Admission>()

/** Also after a conflict, because the admission cannot be revoked any more then */
function finishRevocation() {
  revoking.value = undefined
  return load()
}

async function revoke(reason: string) {
  await revokeAdmission(revoking.value!.id, reason, finishRevocation)
  await finishRevocation()
}
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <p v-if="frozen" class="hint">{{ frozen }}</p>

    <h2>{{ matchStatus === 'UNMATCHED' ? '预分配' : '待指派的学生' }}</h2>
    <p v-if="matchStatus === 'UNMATCHED'" class="hint">
      双选前已确定导师的学生可以在这里直接指派题目，指派后立即生效，不参加填报。
    </p>
    <p v-if="!matchStatus" class="hint">
      {{
        batch.status === 'DRAFT'
          ? '批次启动后才能指派题目。'
          : '双选和调剂进行中不能指派。调剂结束后，在这里处理没有分到题目的学生。'
      }}
    </p>
    <template v-else>
      <el-form inline @submit.prevent="students.search">
        <el-form-item label="学号或姓名包含">
          <el-input v-model="studentKeyword" autocomplete="off" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="students.loading">
            查询
          </el-button>
        </el-form-item>
      </el-form>
      <template v-if="students.list">
        <el-table :data="students.list.items" empty-text="没有符合条件的学生">
          <el-table-column prop="studentNo" label="学号" />
          <el-table-column prop="name" label="姓名" />
          <el-table-column prop="major.name" label="专业" />
          <el-table-column prop="className" label="班级" />
          <el-table-column label="操作" width="240">
            <template #default="{ row }">
              <el-button size="small" type="primary" @click="assigning = row as Participant">
                指派题目
              </el-button>
              <el-button
                v-if="matchStatus === 'MANUAL'"
                size="small"
                @click="excluding = row as Participant"
              >
                标记排除
              </el-button>
              <RouterLink
                class="log"
                :to="{ name: 'batch-logs', params: { id }, query: { studentNo: row.studentNo } }"
              >
                流水
              </RouterLink>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-model:current-page="students.page"
          class="pages"
          layout="total, prev, pager, next"
          :page-size="PAGE_SIZE"
          :total="students.list.total"
          :disabled="students.loading"
          @current-change="students.load"
        />
      </template>

      <AssignDialog
        v-if="assigning"
        :batch-id="id"
        :student="assigning"
        :reload="load"
        @close="assigning = undefined"
      />
      <ExcludeDialog
        v-if="excluding"
        :batch-id="id"
        :participant="excluding"
        :reload="load"
        @close="excluding = undefined"
      />
    </template>

    <h2>本批次的录取</h2>
    <el-form inline @submit.prevent="admissions.search">
      <el-form-item label="学号、姓名、题目或教师包含">
        <el-input v-model="entered.keyword" autocomplete="off" />
      </el-form-item>
      <el-form-item label="来源">
        <el-select v-model="entered.source" class="select" clearable placeholder="全部">
          <el-option
            v-for="(name, source) in SOURCES"
            :key="source"
            :value="source"
            :label="name"
          />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="admissions.loading">
          查询
        </el-button>
      </el-form-item>
    </el-form>
    <template v-if="admissions.list">
      <el-table :data="admissions.list.items" empty-text="没有符合条件的录取">
        <el-table-column prop="studentNo" label="学号" width="120" />
        <el-table-column prop="studentName" label="姓名" />
        <el-table-column prop="majorName" label="专业" />
        <el-table-column prop="className" label="班级" />
        <el-table-column prop="topicTitle" label="题目" min-width="200" />
        <el-table-column prop="teacherName" label="指导教师" />
        <el-table-column label="来源" min-width="100" :formatter="sourceName" />
        <el-table-column
          label="状态"
          width="170"
          :formatter="({ status }: Admission) => admissionStatusText(status)"
        />
        <el-table-column label="操作" width="80">
          <template #default="{ row }">
            <el-button
              size="small"
              type="danger"
              :disabled="!!frozen"
              @click="revoking = row as Admission"
            >
              解除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="admissions.page"
        class="pages"
        layout="total, prev, pager, next"
        :page-size="PAGE_SIZE"
        :total="admissions.list.total"
        :disabled="admissions.loading"
        @current-change="admissions.load"
      />
    </template>

    <ReasonDialog
      v-if="revoking"
      :title="`解除录取：${revoking.studentNo} ${revoking.studentName}`"
      :request="revoke"
      @close="revoking = undefined"
    >
      <p class="consequence">
        题目“{{ revoking.topicTitle }}”（{{ revoking.teacherName }}）。解除后释放名额，{{
          allocationClosed
            ? '学生转为待指派，仍可以再指派这道题目。'
            : '学生变为未匹配，因录取而取消的其他志愿不恢复；之后仍可以报这道题目。'
        }}
      </p>
    </ReasonDialog>
  </template>
</template>

<style scoped>
.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.consequence {
  margin-top: 0;
}

.log {
  display: inline-block;
  margin-left: 12px;
}

.select {
  width: 200px;
}

.pages {
  margin-top: 16px;
}
</style>
