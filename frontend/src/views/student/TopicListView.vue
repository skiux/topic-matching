<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { listStudentTopics, type StudentTopic, type StudentTopics } from '@/api/studentTopics'
import ApplyDialog from '@/components/ApplyDialog.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { stageName } from '@/utils/batch'
import { useRefresh } from '@/utils/refresh'
import {
  choosesPreferences,
  countText,
  isFilling,
  roundReason,
  topicReason,
} from '@/utils/studentTopic'

const PAGE_SIZE = 20

/** All of them come from the address, so that they survive a visit to the page of a topic */
const { id, keyword, availableOnly, page } = defineProps<{
  id: number
  keyword: string
  availableOnly: boolean
  page: number
}>()

const router = useRouter()
const data = ref<StudentTopics>()
/** The topic that the dialog is open for */
const chosen = ref<StudentTopic>()

let latest = 0
async function load() {
  const request = ++latest
  const filter = { batchId: id, keyword: keyword || undefined, availableOnly }
  const loaded = await listStudentTopics(filter, page, PAGE_SIZE)
  // A slow answer for earlier filters must not replace that for the present ones
  if (request === latest) data.value = loaded
}

useRefresh(load, () => isFilling(data.value?.round))
watch([() => id, () => keyword, () => availableOnly, () => page], load)

/** What is being entered */
const entered = ref(keyword)
watch(
  () => keyword,
  (value) => (entered.value = value),
)

/** Changed filters lead to the first page */
function show(changes: { keyword?: string; availableOnly?: boolean; page?: number }) {
  const next = { keyword, availableOnly, page: 1, ...changes }
  return router.push({
    query: {
      keyword: next.keyword || undefined,
      availableOnly: next.availableOnly ? 'true' : undefined,
      page: next.page > 1 ? next.page : undefined,
    },
  })
}
</script>

<template>
  <UserBatchHeader :id="id" :stage="data?.round?.stage" />
  <template v-if="data">
    <h1>可选题目</h1>
    <p v-if="!data.round">题目尚未发布，第一轮填报开始后可以查看。</p>
    <template v-else>
      <p>{{ stageName(data.round) }}，{{ countText(data.round) }}</p>
      <p v-if="data.round.unavailableReason">{{ roundReason(data.round) }}</p>
      <p v-if="choosesPreferences(data.round)">
        现在填报调剂志愿：从还有余量的题目中选择至多 {{ data.round.preferenceLimit }}
        个，按您的顺序优先分配。不填写视为服从随机分配。调剂结果提交后直接生效，不需要确认，也不能拒绝。
      </p>

      <el-form inline @submit.prevent="show({ keyword: entered.trim() })">
        <el-form-item label="题目名称或教师姓名包含">
          <el-input v-model="entered" autocomplete="off" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
        </el-form-item>
        <el-form-item>
          <el-checkbox
            :model-value="availableOnly"
            @update:model-value="show({ availableOnly: !!$event })"
          >
            仅显示可报
          </el-checkbox>
        </el-form-item>
      </el-form>

      <el-table
        :data="data.topics.items"
        row-key="id"
        empty-text="没有符合条件的题目"
        :row-class-name="({ row }) => (row.unavailableReason ? 'unavailable' : '')"
      >
        <el-table-column label="题目">
          <template #default="{ row }">
            <RouterLink
              :to="{
                name: 'student-topic',
                params: { id: row.id },
                query: { ...$route.query, batch: id },
              }"
            >
              {{ row.title }}
            </RouterLink>
          </template>
        </el-table-column>
        <el-table-column prop="teacherName" label="指导教师" width="120" />
        <el-table-column prop="capacity" label="容量" width="70" />
        <el-table-column prop="remainingPlaces" label="余量" width="70" />
        <el-table-column
          label="已报 / 上限"
          width="110"
          :formatter="
            (topic: StudentTopic) => `${topic.activeApplications} / ${topic.applicationLimit}`
          "
        />
        <el-table-column label="说明" width="240">
          <template #default="{ row }">
            <el-tag v-if="row.applied" size="small">本人已报</el-tag>
            {{ topicReason(row as StudentTopic) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button
              v-if="!row.applied"
              size="small"
              type="primary"
              :disabled="!!(row.unavailableReason || data.round.unavailableReason)"
              @click="chosen = row as StudentTopic"
            >
              填报
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        class="pages"
        layout="total, prev, pager, next"
        :current-page="page"
        :page-size="PAGE_SIZE"
        :total="data.topics.total"
        @update:current-page="show({ page: $event })"
      />
      <ApplyDialog
        v-if="chosen"
        :round="data.round"
        :topic="chosen"
        :reload="load"
        @close="chosen = undefined"
      />
    </template>
  </template>
</template>

<style scoped>
.el-table :deep(.unavailable),
.el-table :deep(.unavailable a) {
  color: var(--el-text-color-secondary);
}

.pages {
  margin-top: 16px;
}
</style>
