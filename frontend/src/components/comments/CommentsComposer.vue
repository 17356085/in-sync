<script setup lang="ts">
import { computed, inject, ref, type InjectionKey, type Ref } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import CommentBody from './CommentBody.vue'

const props = withDefaults(defineProps<{
  isLoggedIn: boolean
  isSubmitting?: boolean
  isUploading?: boolean
  modelValue: string
  previewMode: boolean
  replyToPostId?: string | number | null
  widthClass?: string
}>(), {
  replyToPostId: null,
  widthClass: 'w-full',
  isUploading: false,
})

const emit = defineEmits<{
  'cancel-reply': []
  'submit': []
  'update:modelValue': [value: string]
  'update:previewMode': [value: boolean]
  'upload-image': [event: Event]
}>()

const commentSubmissionKey = Symbol.for('bluealbum.comments.submitting') as InjectionKey<Ref<boolean>>
const inheritedSubmitting = inject(commentSubmissionKey, ref(false))
const isSubmitting = computed(() => props.isSubmitting || inheritedSubmitting.value)
const isBusy = computed(() => isSubmitting.value || props.isUploading)
const isSubmitDisabled = computed(() => isBusy.value || !props.modelValue.trim())
const previewLabel = computed(() => props.previewMode ? '退出预览' : '预览')
const inputClass = computed(() =>
  `${props.widthClass} ui-field h-[120px] min-h-[120px] resize-none overflow-y-auto text-base leading-6 lg:h-[140px] lg:min-h-[140px]`,
)

function requestLogin(): void {
  try {
    window.dispatchEvent(new CustomEvent('open-login-modal', { detail: { source: 'comment-composer' } }))
  } catch (_) {}
}
</script>

<template>
  <div>
    <div v-if="!isLoggedIn" class="flex flex-wrap items-center gap-2 text-sm">
      <span class="ui-muted">登录后可发表评论</span>
      <button type="button" class="ui-button min-h-11 px-3 py-2 text-sm" @click="requestLogin">立即登录</button>
    </div>
    <div v-else>
      <textarea
        v-if="!previewMode"
        :value="modelValue"
        :class="inputClass"
        aria-label="评论内容"
        placeholder="写下你的评论，支持 Markdown"
        :disabled="isBusy"
        @input="emit('update:modelValue', ($event.target as HTMLTextAreaElement).value)"
      />
      <CommentBody
        v-else
        :class="`${widthClass} ui-field ui-scroll !mt-0 !max-w-none h-[120px] min-h-[120px] overflow-auto px-3 py-3 lg:h-[140px] lg:min-h-[140px]`"
        role="region"
        aria-label="评论预览"
        :content="modelValue"
      />
      <div class="mt-3 flex flex-wrap items-center gap-2">
        <label class="inline-flex cursor-pointer items-center rounded-lg focus-within:ring-2 focus-within:ring-[var(--ui-accent)] focus-within:ring-offset-2" title="添加图片">
          <input type="file" accept="image/*" class="sr-only" aria-label="添加评论图片" :disabled="isBusy" @change="emit('upload-image', $event)" />
          <span class="ui-icon-button" aria-hidden="true"><UiIcon name="image" /></span>
        </label>
        <button type="button" class="ui-icon-button" :disabled="isBusy" :aria-pressed="previewMode" :aria-label="previewLabel" :title="previewLabel" @click="emit('update:previewMode', !previewMode)">
          <UiIcon name="eye" />
          <span class="sr-only">{{ previewLabel }}</span>
        </button>
        <button
          type="button"
          :disabled="isSubmitDisabled"
          class="ui-button-primary min-h-12 px-3 py-2 text-sm disabled:opacity-60"
          @click="emit('submit')"
        >
          {{ isSubmitting ? '发送中...' : (isUploading ? '上传中...' : '发送评论') }}
        </button>
        <span v-if="replyToPostId != null" class="ui-muted text-xs">
          回复：#{{ replyToPostId }}
          <button type="button" class="ui-button min-h-11 px-3 py-2 text-sm" :disabled="isBusy" @click="emit('cancel-reply')">取消</button>
        </span>
      </div>
    </div>
  </div>
</template>
