<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  fetchPublication,
  listPublications,
  type Publication,
  type PublicationSummary,
} from '@/api/publications'
import { useRefresh } from '@/utils/refresh'
import { sourceName } from '@/utils/selection'
import { formatTime } from '@/utils/time'

/** The published results of a batch, one publication at a time (FR-06) */
const { batchId } = defineProps<{ batchId: number }>()

const PAGE_SIZE = 50

/** The latest first */
const publications = ref<PublicationSummary[]>()
const shown = ref<Publication>()

let lastRequest = 0
async function show(id: number) {
  const request = ++lastRequest
  const publication = await fetchPublication(id)
  // A slow answer for an earlier choice must not replace the last one
  if (request === lastRequest) shown.value = publication
}

/** Loads the list and shows the given publication, or the latest one if none is shown yet */
async function load(id?: number) {
  publications.value = await listPublications(batchId)
  if (!shown.value) id ??= publications.value[0]?.id
  if (id) await show(id)
}

useRefresh(load)
// For the page on which the administrators publish
defineExpose({ publications, load })

function title({ roundNo, versionNo, publishedAt }: PublicationSummary): string {
  const results = roundNo ? `第 ${roundNo} 轮双选结果` : '最终结果'
  return `${results}，第 ${versionNo} 版，${formatTime(publishedAt)}`
}

const outdated = computed(() => {
  const present = shown.value?.publication
  return publications.value?.some(
    ({ roundNo, versionNo }) => roundNo === present?.roundNo && versionNo > present.versionNo,
  )
})

const keyword = ref('')
const rows = computed(() => {
  const part = keyword.value.trim().toLowerCase()
  const admissions = shown.value?.admissions ?? []
  return admissions.filter(({ studentNo, studentName, topicTitle, teacherName }) =>
    [studentNo, studentName, topicTitle, teacherName].some((text) =>
      text.toLowerCase().includes(part),
    ),
  )
})

const page = ref(1)
watch([shown, keyword], () => (page.value = 1))
</script>

<template>
  <p v-if="publications?.length === 0">暂无公示</p>
  <template v-if="shown">
    <el-form inline @submit.prevent>
      <el-form-item label="公示">
        <el-select :model-value="shown.publication.id" class="select" @update:model-value="show">
          <el-option
            v-for="publication in publications"
            :key="publication.id"
            :value="publication.id"
            :label="title(publication)"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="学号、姓名、题目或教师包含">
        <el-input v-model="keyword" autocomplete="off" />
      </el-form-item>
      <el-form-item>共 {{ rows.length }} 人</el-form-item>
    </el-form>
    <p>{{ formatTime(shown.publication.publishedAt) }}（北京时间）发布</p>
    <p v-if="shown.allocationRuns">调剂共运行 {{ shown.allocationRuns }} 次</p>
    <p v-if="outdated">已有更新的版本</p>
    <el-table
      :data="rows.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE)"
      empty-text="没有符合条件的学生"
    >
      <el-table-column prop="studentNo" label="学号" />
      <el-table-column prop="studentName" label="姓名" />
      <el-table-column prop="majorName" label="专业" />
      <el-table-column prop="className" label="班级" />
      <el-table-column prop="topicTitle" label="题目" min-width="240" />
      <el-table-column prop="teacherName" label="指导教师" />
      <el-table-column label="来源" :formatter="sourceName" />
    </el-table>
    <el-pagination
      v-model:current-page="page"
      class="pages"
      layout="prev, pager, next"
      :page-size="PAGE_SIZE"
      :total="rows.length"
      hide-on-single-page
    />
  </template>
</template>

<style scoped>
.select {
  width: 340px;
}

.pages {
  margin-top: 16px;
}
</style>
