<script setup lang="ts">
import { ref } from 'vue'
import { importPeople, type NewAccount, type PeopleImported } from '@/api/imports'
import { downloadCsv } from '@/utils/csv'
import { useRisk } from '@/utils/leave'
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

useRisk(() => {
  if (!downloaded.value) return `${title}的初始密码清单还没有下载，离开后不能再取得。`
  return importing.value ? `${title}的导入还没有完成，离开后得不到新账号的初始密码。` : undefined
})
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
