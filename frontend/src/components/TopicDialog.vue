<script setup lang="ts">
import { ref } from 'vue'
import type { Major, Topic, TopicRequest } from '@/api/teacherTopics'

/** The form for one topic. Takes over the topic when it is created, so render it anew for another. */
const { topic, majors, readonly } = defineProps<{
  /** Undefined for a new topic */
  topic?: Topic
  majors: Major[]
  readonly: boolean
  submitting: boolean
  errors: Record<string, string>
}>()
const emit = defineEmits<{ save: [request: TopicRequest]; close: [] }>()

/** Not if it has become so while the topic was being edited: the dialog then still holds what was entered */
const openedReadonly = readonly

const chosen = topic?.eligibleMajors ?? majors
/** Also those of the topic that no participant has any more, so that saving does not drop them unseen */
const choices = [...majors, ...chosen.filter(({ id }) => !majors.some((major) => major.id === id))]

const form = ref<TopicRequest & { eligibleMajorIds: number[] }>({
  title: topic?.title ?? '',
  requirements: topic?.requirements,
  topicType: topic?.topicType,
  topicSource: topic?.topicSource,
  content: topic?.content,
  capacity: topic?.capacity ?? 1,
  eligibleMajorIds: chosen.map(({ id }) => id),
})
</script>

<template>
  <el-dialog
    model-value
    :title="readonly ? '查看题目' : topic ? '修改题目' : '新增题目'"
    width="760px"
    top="5vh"
    :close-on-click-modal="false"
    :close-on-press-escape="openedReadonly"
    @update:model-value="emit('close')"
  >
    <el-alert
      v-if="topic?.reviewComment"
      :type="topic.reviewStatus === 'RETURNED' ? 'warning' : 'info'"
      show-icon
      :closable="false"
      class="comment text"
      :title="`审核意见：${topic.reviewComment}`"
    />
    <p v-if="!readonly" class="hint">草稿只须填写名称；提交审核前须填写全部内容。</p>
    <!-- The maximum lengths are those of TopicRequest in the backend -->
    <el-form
      id="topic-form"
      label-position="top"
      :class="{ readonly }"
      :disabled="readonly"
      @submit.prevent="emit('save', form)"
    >
      <el-form-item label="名称" :error="errors.title">
        <el-input v-model="form.title" maxlength="200" required />
      </el-form-item>
      <el-form-item label="要求" :error="errors.requirements">
        <el-input
          v-model="form.requirements"
          type="textarea"
          :rows="3"
          maxlength="2000"
          show-word-limit
        />
      </el-form-item>
      <div class="pair">
        <el-form-item label="类型" :error="errors.topicType">
          <el-input v-model="form.topicType" maxlength="50" />
        </el-form-item>
        <el-form-item label="来源" :error="errors.topicSource">
          <el-input v-model="form.topicSource" maxlength="50" />
        </el-form-item>
      </div>
      <el-form-item label="研究内容" :error="errors.content">
        <el-input
          v-model="form.content"
          type="textarea"
          :rows="6"
          maxlength="5000"
          show-word-limit
        />
      </el-form-item>
      <el-form-item label="面向专业" :error="errors.eligibleMajorIds">
        <el-checkbox-group v-model="form.eligibleMajorIds">
          <el-checkbox v-for="{ id, name } in choices" :key="id" :value="id">{{
            name
          }}</el-checkbox>
        </el-checkbox-group>
        <span v-if="!choices.length" class="hint">
          本批次还没有参与学生，没有可选的专业，暂时不能保存题目
        </span>
      </el-form-item>
      <el-form-item label="容量" :error="errors.capacity">
        <el-input-number
          v-model="form.capacity"
          :min="1"
          :precision="0"
          :value-on-clear="topic?.capacity ?? 1"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="submitting" @click="emit('close')">
        {{ readonly ? '关闭' : '取消' }}
      </el-button>
      <el-button
        v-if="!readonly"
        type="primary"
        native-type="submit"
        form="topic-form"
        :disabled="!choices.length"
        :loading="submitting"
      >
        保存
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.comment {
  margin-bottom: 12px;
}

form {
  margin-top: 12px;
}

.pair {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

/* It is there to be read */
.readonly {
  --el-disabled-text-color: var(--el-text-color-regular);
}
</style>
