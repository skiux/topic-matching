<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { createMajor, listMajors, type Major } from '@/api/majors'
import { useSubmit } from '@/utils/submit'
import PageSection from './PageSection.vue'

const { submitting, errors, submit } = useSubmit()

const majors = ref<Major[]>()
const name = ref('')

async function load() {
  majors.value = await listMajors()
}

onMounted(load)

function add() {
  return submit(async () => {
    await createMajor(name.value)
    name.value = ''
    await load()
  })
}
</script>

<template>
  <PageSection
    v-if="majors"
    title="专业"
    hint="学生文件中的专业须已在这里。专业新增后不能修改或删除。"
  >
    <ul v-if="majors.length">
      <li v-for="major in majors" :key="major.id">
        <el-tag type="info" disable-transitions>{{ major.name }}</el-tag>
      </li>
    </ul>
    <p v-else class="hint">暂无专业</p>
    <el-form inline @submit.prevent="add">
      <el-form-item label="新专业的名称" :error="errors.name">
        <el-input v-model="name" maxlength="100" required autocomplete="off" />
      </el-form-item>
      <el-form-item>
        <el-button native-type="submit" :loading="submitting">新增专业</el-button>
      </el-form-item>
    </el-form>
  </PageSection>
</template>

<style scoped>
ul {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 0;
  list-style: none;
}
</style>
