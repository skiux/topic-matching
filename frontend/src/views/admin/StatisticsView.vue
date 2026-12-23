<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import {
  fetchRoundStatistics,
  type RoundStatistics,
  type TopicStatistics,
} from '@/api/roundStatistics'
import BatchHeader from '@/components/BatchHeader.vue'
import { stageText } from '@/utils/batch'
import { PAGE_SIZE } from '@/utils/pages'
import { matchStatusText } from '@/utils/participant'
import { admissionStatusText, applicationStatusText } from '@/utils/selection'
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

/** For example 已提交（SUBMITTED）3，已撤回（WITHDRAWN）1; without those that do not occur */
function text<Status extends string>(
  numbers: Record<string, number>,
  name: (status: Status) => string,
): string {
  const parts = Object.entries(numbers)
    .filter(([, count]) => count)
    .map(([status, count]) => `${name(status as Status)} ${count}`)
  return parts.join('，') || '无'
}

const CHOICES = [
  { key: 'firstChoices', label: '第一志愿' },
  { key: 'secondChoices', label: '第二志愿' },
  { key: 'thirdChoices', label: '第三志愿' },
] as const
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <p v-if="!rounds.length">第一轮填报开始后可以查看统计。</p>
    <template v-if="round && statistics">
      <el-radio-group v-model="roundId" aria-label="轮次" @change="search">
        <el-radio-button
          v-for="other in rounds"
          :key="other.id"
          :value="other.id"
          :label="`第 ${other.roundNo} 轮`"
        />
      </el-radio-group>
      <p>阶段：{{ stageText({ roundNo: round.roundNo, stage: round.stage! }) }}</p>
      <p>参与学生（现在）：{{ text(statistics.participants, matchStatusText) }}</p>
      <p>本轮志愿：{{ text(statistics.applications, applicationStatusText) }}</p>
      <p>本轮录取：{{ text(statistics.admissions, admissionStatusText) }}</p>
      <p v-if="statistics.settlement">
        结算（{{ formatTime(statistics.settlement.settledAt) }}）时未匹配
        {{ statistics.settlement.unmatched }} 人，可录余量 {{ statistics.settlement.freePlaces }}
      </p>

      <h2>各题的有效志愿</h2>
      <p class="hint">
        有效志愿为已提交、已录取和已确认的志愿，每题的选报上限对各志愿顺位一样计数。
      </p>
      <el-form inline @submit.prevent="search">
        <el-form-item label="题目名称或教师姓名包含">
          <el-input v-model="keyword" autocomplete="off" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
        </el-form-item>
      </el-form>
      <el-table :data="statistics.topics.items" row-key="id" empty-text="没有符合条件的题目">
        <el-table-column label="题目">
          <template #default="{ row }">
            <RouterLink :to="{ name: 'topic', params: { id: row.id } }">{{ row.title }}</RouterLink>
          </template>
        </el-table-column>
        <el-table-column prop="teacherName" label="指导教师" width="120" />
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
        class="pages"
        layout="total, prev, pager, next"
        :page-size="PAGE_SIZE"
        :total="statistics.topics.total"
        @current-change="load"
      />
    </template>
  </template>
</template>

<style scoped>
.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.pages {
  margin-top: 16px;
}
</style>
