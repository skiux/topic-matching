<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { listMajors, type Major } from '@/api/majors'
import {
  importParticipants,
  listParticipants,
  removeParticipant,
  type Participant,
  type ParticipantFilter,
  type ParticipantsImported,
} from '@/api/participants'
import AddParticipantDialog from '@/components/AddParticipantDialog.vue'
import BatchHeader from '@/components/BatchHeader.vue'
import CorrectMajorDialog from '@/components/CorrectMajorDialog.vue'
import FileImport from '@/components/FileImport.vue'
import { participantsFixed, participantsFrozen } from '@/utils/batch'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import { MATCH_STATUSES, matchStatusText } from '@/utils/participant'
import { confirm, useSubmit } from '@/utils/submit'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()

const batch = ref<BatchDetails>()
const majors = ref<Major[]>([])
const imported = ref<ParticipantsImported>()
const adding = ref(false)
const correcting = ref<Participant>()

const entered = ref<ParticipantFilter>({})
const { page, list, loading, load, search } = usePages(
  (filter: ParticipantFilter, page, size) => listParticipants(id, filter, page, size),
  () => ({ ...entered.value, keyword: entered.value.keyword?.trim() || undefined }),
)

async function reload() {
  const [details] = await Promise.all([fetchBatch(id), load()])
  batch.value = details
}

onMounted(() =>
  Promise.all([
    reload(),
    listMajors().then((data) => {
      majors.value = data
    }),
  ]),
)

const frozen = computed(() => batch.value && participantsFrozen(batch.value))
const fixed = computed(() => batch.value && participantsFixed(batch.value))

async function upload(file: File) {
  imported.value = undefined
  imported.value = await importParticipants(id, file, reload)
  await load()
}

async function remove({ studentId, studentNo, name }: Participant) {
  if (!(await confirm(`确定把 ${studentNo} ${name} 从本批次的参与名单中删除吗？`))) return
  await submit(async () => {
    await removeParticipant(id, studentId, reload)
    await load()
  })
}
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />

    <h2>导入名单</h2>
    <FileImport
      name="participants-template"
      :columns="['学号']"
      :upload="upload"
      :disabled="fixed"
    />
    <p v-if="imported" role="status">
      导入完成：加入 {{ imported.added }} 人，{{ imported.unchanged }} 人原来就在名单中。
    </p>

    <h2>参与学生</h2>
    <p>
      <el-button :disabled="!!frozen" @click="adding = true">补充学生</el-button>
      <span class="reason">{{ frozen }}</span>
    </p>
    <el-form inline @submit.prevent="search">
      <el-form-item label="学号或姓名包含">
        <el-input v-model="entered.keyword" autocomplete="off" />
      </el-form-item>
      <el-form-item label="名单中的专业">
        <el-select v-model="entered.majorId" class="select" clearable placeholder="全部">
          <el-option
            v-for="major in majors"
            :key="major.id"
            :value="major.id"
            :label="major.name"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="匹配状态">
        <el-select v-model="entered.matchStatus" class="select" clearable placeholder="全部">
          <el-option
            v-for="status in MATCH_STATUSES"
            :key="status"
            :value="status"
            :label="matchStatusText(status)"
          />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
      </el-form-item>
    </el-form>

    <template v-if="list">
      <p v-if="fixed" class="reason">{{ fixed }}</p>
      <el-table :data="list.items" empty-text="没有符合条件的学生">
        <el-table-column prop="studentNo" label="学号" />
        <el-table-column prop="name" label="姓名" />
        <el-table-column prop="className" label="班级" />
        <el-table-column label="名单中的专业">
          <template #default="{ row }">
            {{ row.major.name }}
            <div v-if="row.presentMajor" class="reason">人员现为 {{ row.presentMajor.name }}</div>
          </template>
        </el-table-column>
        <el-table-column
          label="匹配状态"
          :formatter="(row: Participant) => matchStatusText(row.matchStatus)"
        />
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <el-button size="small" @click="correcting = row as Participant">更正专业</el-button>
            <el-button
              size="small"
              type="danger"
              :disabled="!!fixed || submitting"
              @click="remove(row as Participant)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="page"
        class="pages"
        layout="total, prev, pager, next"
        :page-size="PAGE_SIZE"
        :total="list.total"
        :disabled="loading"
        @current-change="load"
      />
    </template>

    <AddParticipantDialog v-if="adding" :batch-id="id" :reload="reload" @close="adding = false" />
    <CorrectMajorDialog
      v-if="correcting"
      :batch="batch"
      :participant="correcting"
      :majors="majors"
      :reload="reload"
      @close="correcting = undefined"
    />
  </template>
</template>

<style scoped>
p {
  font-size: 14px;
}

.reason {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

span.reason {
  margin-left: 12px;
}

.select {
  width: 200px;
}

.pages {
  margin-top: 16px;
}
</style>
