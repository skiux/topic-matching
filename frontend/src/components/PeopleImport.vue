<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { importPeople, type NewAccount, type PeopleImported } from '@/api/imports'
import { downloadCsv } from '@/utils/csv'
import { confirm } from '@/utils/submit'
import FileImport from './FileImport.vue'
import PageSection from './PageSection.vue'

/** Imports people of one kind and hands out the passwords of their new accounts, which are kept nowhere else */
const { kind, title } = defineProps<{
  kind: 'students' | 'teachers'
  title: string
  hint: string
  columns: string[]
}>()

const importing = ref(false)
const result = ref<PeopleImported>()
/** Of all imports since the page was opened, so that another import does not replace passwords */
const accounts = ref<NewAccount[]>([])
const downloaded = ref(true)

async function upload(file: File) {
  importing.value = true
  result.value = undefined
  try {
    result.value = await importPeople(kind, file)
    accounts.value.push(...result.value.accounts)
    if (result.value.accounts.length) downloaded.value = false
  } finally {
    importing.value = false
  }
}

function download() {
  downloadCsv(`${kind}-passwords.csv`, [
    ['用户名', '姓名', '初始密码'],
    ...accounts.value.map(({ username, name, password }) => [username, name, password]),
  ])
  downloaded.value = true
}

/** What is lost when the page is left now */
const risk = computed(() => {
  if (importing.value) return `${title}的导入还没有完成，离开后得不到新账号的初始密码。`
  return downloaded.value ? undefined : `${title}的初始密码清单还没有下载，离开后不能再取得。`
})

onBeforeRouteLeave(() => !risk.value || confirm(`${risk.value}确定离开吗？`))

function warn(event: BeforeUnloadEvent) {
  if (risk.value) event.preventDefault()
}
onMounted(() => window.addEventListener('beforeunload', warn))
onUnmounted(() => window.removeEventListener('beforeunload', warn))
</script>

<template>
  <PageSection :title="title" :hint="hint">
    <FileImport :name="`${kind}-template`" :columns="columns" :upload="upload" />
    <el-alert
      v-if="importing"
      type="info"
      show-icon
      :closable="false"
      title="正在导入。新账号较多时需要几分钟，请不要关闭页面。"
    />
    <el-alert
      v-if="result"
      role="status"
      type="success"
      show-icon
      :closable="false"
      :title="`导入完成：新建 ${result.created} 人，更新 ${result.updated} 人，没有变化 ${result.unchanged} 人。`"
    />
    <p v-if="accounts.length" class="passwords">
      <el-button :type="downloaded ? 'default' : 'primary'" @click="download">
        下载初始密码清单（{{ accounts.length }} 个账号）
      </el-button>
      密码只能在离开本页之前下载，请妥善保存并转交给使用者。
    </p>
  </PageSection>
</template>

<style scoped>
.passwords {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
}
</style>
