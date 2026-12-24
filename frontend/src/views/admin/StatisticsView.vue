<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import {
  fetchRoundStatistics,
  type RoundStatistics,
  type TopicStatistics,
} from '@/api/roundStatistics'
import BatchHeader from '@/components/BatchHeader.vue'
import PageSection from '@/components/PageSection.vue'
import StatList from '@/components/StatList.vue'
import { stageName } from '@/utils/batch'
import { PAGE_SIZE } from '@/utils/pages'
import {
  ADMISSION_STATUSES,
  APPLICATION_STATUSES,
  MATCH_STATUSES,
  type Status,
} from '@/utils/status'
import { formatTime } from '@/utils/time'

const { id } = defineProps<{ id: number }>()

const batch = ref<BatchDetails>()
/** The rounds that have started */
const rounds = computed(() => batch.value?.rounds.filter(({ stage }) => stage) ?? [])
const roundId = ref<number>()
const round = computed(() => rounds.value.find((other) => other.id === roundId.value))
const statistics = ref<RoundStatistics>()
const keyword = ref('')
const page = ref(1)

let latest = 0
async function load() {
  const request = ++latest
  const part = keyword.value.trim() || undefined
  const loaded = await fetchRoundStatistics(roundId.value!, part, page.value, PAGE_SIZE)
  // A slow answer for another round or page must not replace the present one
  if (request === latest) statistics.value = loaded
}

function search() {
  page.value = 1
  return load()
}

onMounted(async () => {
  batch.value = await fetchBatch(id)
  roundId.value = rounds.value.at(-1)?.id
  if (roundId.value) await load()
})

/** One figure for each status that occurs */
function figures<Code extends string>(
  numbers: Record<string, number>,
  statuses: Record<Code, Status>,
) {
  return Object.entries(numbers)
    .filter(([, value]) => value)
    .map(([code, value]) => ({ label: statuses[code as Code].text, value, code }))
}

const groups = computed(() => {
  if (!statistics.value) return []
  const { participants, applications, admissions, settlement } = statistics.value
  const present = [
    { name: '参与学生（现在）', items: figures(participants, MATCH_STATUSES) },
    { name: '本轮志愿', items: figures(applications, APPLICATION_STATUSES) },
    { name: '本轮录取', items: figures(admissions, ADMISSION_STATUSES) },
  ]
  if (!settlement) return present
  const items = [
    { label: '未匹配', value: settlement.unmatched },
    { label: '可录余量', value: settlement.freePlaces },
  ]
  return [...present, { name: `结算时（${formatTime(settlement.settledAt)}）`, items }]
})

const CHOICES = [
  { key: 'firstChoices', label: '第一志愿' },
  { key: 'secondChoices', label: '第二志愿' },
  { key: 'thirdChoices', label: '第三志愿' },
] as const
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <PageSection v-if="!rounds.length">
      <el-alert type="info" show-icon :closable="false" title="第一轮填报开始后可以查看统计" />
    </PageSection>
    <template v-if="round && statistics">
      <PageSection
        :title="`第 ${round.roundNo} 轮（${round.type === 'ALLOCATION' ? '调剂' : '双选'}）`"
        :hint="`阶段：${stageName({ roundNo: null, stage: round.stage! })}`"
      >
        <template v-if="rounds.length > 1" #actions>
          <el-radio-group v-model="roundId" aria-label="轮次" @change="search">
            <el-radio-button
              v-for="other in rounds"
              :key="other.id"
              :value="other.id"
              :label="`第 ${other.roundNo} 轮`"
            />
          </el-radio-group>
        </template>
        <div class="groups">
          <div v-for="{ name, items } in groups" :key="name">
            <h3>{{ name }}</h3>
            <StatList v-if="items.length" :items="items" />
            <p v-else class="hint">无</p>
          </div>
        </div>
      </PageSection>

      <PageSection
        title="各题的有效志愿"
        hint="有效志愿为已提交、已录取和已确认的志愿，不论第几志愿都计入每题的选报上限。"
      >
        <el-form inline @submit.prevent="search">
          <el-form-item label="题目名称或教师姓名包含">
            <el-input v-model="keyword" autocomplete="off" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" native-type="submit">查询</el-button>
          </el-form-item>
        </el-form>
        <el-table :data="statistics.topics.items" row-key="id" empty-text="没有符合条件的题目">
          <el-table-column label="题目" min-width="220">
            <template #default="{ row }">
              <RouterLink :to="{ name: 'topic', params: { id: row.id } }">{{
                row.title
              }}</RouterLink>
            </template>
          </el-table-column>
          <el-table-column prop="teacherName" label="指导教师" width="100" />
          <el-table-column
            label="已占用 / 容量"
            width="120"
            :formatter="(topic: TopicStatistics) => `${topic.occupied} / ${topic.capacity}`"
          />
          <el-table-column
            label="有效志愿 / 上限"
            width="130"
            :formatter="
              (topic: TopicStatistics) =>
                `${topic.activeApplications} / ${topic.applicationLimit ?? '—'}`
            "
          />
          <el-table-column
            v-for="{ key, label } in CHOICES.slice(0, round.preferenceLimit)"
            :key="key"
            :prop="key"
            :label="label"
            width="90"
          />
        </el-table>
        <el-pagination
          v-model:current-page="page"
          layout="total, prev, pager, next"
          :page-size="PAGE_SIZE"
          :total="statistics.topics.total"
          @current-change="load"
        />
      </PageSection>
    </template>
  </template>
</template>

<style scoped>
.groups {
  display: flex;
  flex-wrap: wrap;
  gap: 16px 40px;
}

h3 {
  margin-bottom: 8px;
  font-size: 14px;
}
</style>
