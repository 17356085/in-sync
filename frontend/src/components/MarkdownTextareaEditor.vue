<script setup lang="ts">
import { defineAsyncComponent, ref, useId, watch } from 'vue'
import { useMarkdownTextareaState } from '@/components/markdown/useMarkdownTextareaState'
import UiIcon from '@/components/UiIcon.vue'

const LiveMarkdownSurface = defineAsyncComponent(() => import('@/components/LiveMarkdownSurface.vue'))

const props = withDefaults(defineProps<{
  modelValue: string
  live?: boolean
  id?: string
  label?: string
  rows?: number
  maxLength?: number
  placeholder?: string
  previewLabel?: string
  uploading?: boolean
  uploadProgress?: number
  uploadImage?: ((file: File) => Promise<string>) | null
  previewDefaultCollapsed?: boolean
  mobilePreviewExclusive?: boolean
  disabled?: boolean
}>(), {
  rows: 12,
  maxLength: undefined,
  placeholder: '',
  previewLabel: '预览',
  uploading: false,
  uploadProgress: 0,
  uploadImage: null,
  previewDefaultCollapsed: false,
  mobilePreviewExclusive: false,
  disabled: false,
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
const showMoreFormats = ref(false)
const moreFormatsId = useId()
const {
  closeImagePanel,
  closeLinkPanel,
  contentLength,
  fileInputRef,
  imageAlt,
  imageAltInputRef,
  imageError,
  imagePanelRef,
  imageUploadInFlight,
  imageUrl,
  insertMarkdown,
  linkError,
  linkLabel,
  linkPanelRef,
  linkTextInputRef,
  linkUrl,
  onSelectImage,
  onTextareaBlur,
  onTextareaCompositionEnd,
  onTextareaCompositionStart,
  onTextareaInput,
  onTextareaKeydown,
  onLiveKeydown,
  onLiveUpdate,
  previewHtml,
  rootRef,
  liveSurfaceRef,
  sourceMode,
  showImagePanel,
  showLinkPanel,
  showPreview,
  submitImagePanel,
  submitLinkPanel,
  textareaRef,
  toggleSourceMode,
} = useMarkdownTextareaState(props, emit)

watch(showPreview, (isPreviewVisible) => {
  if (isPreviewVisible) showMoreFormats.value = false
})
</script>

<template>
  <div ref="rootRef" class="markdown-editor" :class="{ 'markdown-editor--writing': live }">
    <div class="markdown-editor-toolbar" role="toolbar" aria-label="编辑工具">
      <div class="markdown-editor-format-tools" aria-label="Markdown 格式">
          <div
            :class="mobilePreviewExclusive && showPreview ? 'hidden lg:flex' : 'markdown-editor-primary-tools'"
            class="min-w-0"
            aria-label="常用格式"
          >
            <button type="button" class="markdown-editor-tool ui-icon-button" title="粗体" :disabled="disabled" @click="insertMarkdown('bold')">
              <UiIcon name="bold" />
              <span class="sr-only">粗体</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="插入链接" :disabled="disabled" @click="insertMarkdown('link')">
              <UiIcon name="link" />
              <span class="sr-only">链接</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="插入图片" :disabled="disabled" @click="insertMarkdown('image')">
              <UiIcon name="image" />
              <span class="sr-only">图片</span>
            </button>
            <button
              type="button"
              class="markdown-editor-tool ui-icon-button lg:hidden"
              :disabled="disabled"
              :title="showMoreFormats ? '收起更多格式' : '更多格式'"
              :aria-expanded="showMoreFormats"
              :aria-controls="moreFormatsId"
              @click="showMoreFormats = !showMoreFormats"
            >
              <UiIcon name="more" />
              <span class="sr-only">{{ showMoreFormats ? '收起' : '更多' }}</span>
            </button>
          </div>
          <div
            :id="moreFormatsId"
            class="markdown-editor-more-tools"
            :class="mobilePreviewExclusive && showPreview ? 'hidden lg:flex' : (showMoreFormats ? 'flex' : 'hidden lg:flex')"
            aria-label="更多格式"
          >
            <button type="button" class="markdown-editor-tool ui-icon-button" title="斜体" :disabled="disabled" @click="insertMarkdown('italic')">
              <UiIcon name="italic" />
              <span class="sr-only">斜体</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="标题" :disabled="disabled" @click="insertMarkdown('heading')">
              <UiIcon name="heading" />
              <span class="sr-only">标题</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="引用" :disabled="disabled" @click="insertMarkdown('quote')">
              <UiIcon name="quote" />
              <span class="sr-only">引用</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="代码块" :disabled="disabled" @click="insertMarkdown('code')">
              <UiIcon name="code" />
              <span class="sr-only">代码块</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="列表" :disabled="disabled" @click="insertMarkdown('list')">
              <UiIcon name="list" />
              <span class="sr-only">列表</span>
            </button>
            <button type="button" class="markdown-editor-tool ui-icon-button" title="有序列表" :disabled="disabled" @click="insertMarkdown('ordered-list')">
              <UiIcon name="orderedList" />
              <span class="sr-only">有序列表</span>
            </button>
          </div>
      </div>
      <div class="markdown-editor-mode">
          <button
            v-if="live"
            type="button"
            data-testid="markdown-source-toggle"
            class="markdown-editor-mode-button ui-icon-button"
            :disabled="disabled"
            :aria-label="sourceMode ? '返回排版编辑' : '编辑 Markdown 源码'"
            :title="sourceMode ? '返回排版编辑' : '编辑 Markdown 源码'"
            :aria-pressed="sourceMode"
            @click="toggleSourceMode"
          >
            <UiIcon name="code" />
            <span class="sr-only">{{ sourceMode ? '返回排版编辑' : '编辑 Markdown 源码' }}</span>
          </button>
          <button
            v-if="!live"
            type="button"
            class="markdown-editor-mode-button ui-icon-button"
            :disabled="disabled"
            :aria-label="showPreview ? (mobilePreviewExclusive ? '返回编辑' : '隐藏预览') : previewLabel"
            :title="showPreview ? (mobilePreviewExclusive ? '返回编辑' : '隐藏预览') : previewLabel"
            :aria-pressed="showPreview"
            @click="showPreview = !showPreview"
          >
            <UiIcon name="eye" />
            <span class="sr-only">
              {{ showPreview ? (mobilePreviewExclusive ? '返回编辑' : '隐藏预览') : previewLabel }}
            </span>
          </button>
          <span class="markdown-editor-count ui-muted" aria-live="polite">字数：{{ contentLength }}<template v-if="typeof maxLength === 'number'">/{{ maxLength }}</template></span>
      </div>
    </div>

    <div v-if="showLinkPanel" ref="linkPanelRef" class="markdown-editor-panel ui-panel">
      <div class="markdown-editor-panel-title">插入链接</div>
      <div class="grid gap-3 lg:grid-cols-2">
        <label class="text-sm font-medium">
          链接文本
          <input
            ref="linkTextInputRef"
            v-model="linkLabel"
            type="text"
            class="ui-field mt-1 min-h-11 px-3 py-2 text-base focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            placeholder="请输入链接文本"
            :disabled="disabled"
            @keyup.enter="submitLinkPanel"
            @keyup.esc="closeLinkPanel"
          />
        </label>
        <label class="text-sm font-medium">
          链接地址
          <input
            v-model="linkUrl"
            type="url"
            class="ui-field mt-1 min-h-11 px-3 py-2 text-base focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            placeholder="https://"
            :disabled="disabled"
            @keyup.enter="submitLinkPanel"
            @keyup.esc="closeLinkPanel"
          />
        </label>
      </div>
      <div class="markdown-editor-panel-actions">
        <div v-if="linkError" class="text-xs text-red-600 dark:text-red-400" role="alert">{{ linkError }}</div>
        <div v-else class="ui-muted text-xs">按 Enter 确认，Esc 取消</div>
        <div class="flex items-center gap-2">
          <button type="button" class="ui-button min-h-11 px-3 py-2 text-sm" :disabled="disabled" @click="closeLinkPanel">取消</button>
          <button type="button" class="ui-button-primary min-h-12 px-3 py-2 text-sm" :disabled="disabled" @click="submitLinkPanel">插入链接</button>
        </div>
      </div>
    </div>

    <div v-if="showImagePanel" ref="imagePanelRef" class="markdown-editor-panel ui-panel">
      <div class="markdown-editor-panel-title">插入图片</div>
      <div class="grid gap-3 lg:grid-cols-2">
        <label class="text-sm font-medium">
          图片说明
          <input
            ref="imageAltInputRef"
            v-model="imageAlt"
            type="text"
            class="ui-field mt-1 min-h-11 px-3 py-2 text-base focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            placeholder="请输入图片说明"
            :disabled="disabled"
            @keyup.enter="submitImagePanel"
            @keyup.esc="closeImagePanel"
          />
        </label>
        <label class="text-sm font-medium">
          图片地址
          <input
            v-model="imageUrl"
            type="url"
            class="ui-field mt-1 min-h-11 px-3 py-2 text-base focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            placeholder="https://"
            :disabled="disabled"
            @keyup.enter="submitImagePanel"
            @keyup.esc="closeImagePanel"
          />
        </label>
      </div>
      <div class="markdown-editor-panel-actions">
        <div v-if="imageError" class="text-xs text-red-600 dark:text-red-400" role="alert">{{ imageError }}</div>
        <div v-else class="ui-muted text-xs">可直接填图片 URL，也可选择本地图片上传后插入</div>
        <div class="flex items-center gap-2">
          <button
            type="button"
            class="ui-button min-h-11 px-3 py-2 text-sm"
            :disabled="disabled || !uploadImage || uploading || imageUploadInFlight"
            @click="fileInputRef?.click()"
          >
            {{ uploading ? '上传中...' : '上传图片' }}
          </button>
          <button type="button" class="ui-button min-h-11 px-3 py-2 text-sm" :disabled="disabled" @click="closeImagePanel">取消</button>
          <button type="button" class="ui-button-primary min-h-12 px-3 py-2 text-sm" :disabled="disabled" @click="submitImagePanel">插入图片</button>
        </div>
      </div>
    </div>

    <input ref="fileInputRef" type="file" accept="image/*" class="hidden" :disabled="disabled || uploading || imageUploadInFlight" @change="onSelectImage" />

    <div v-if="live" class="markdown-editor-surface relative">
      <LiveMarkdownSurface
        ref="liveSurfaceRef"
        :id="id"
        :label="label"
        :model-value="modelValue"
        :disabled="disabled"
        :max-length="maxLength"
        :placeholder="placeholder"
        :source-mode="sourceMode"
        @keydown="onLiveKeydown"
        @update:model-value="onLiveUpdate"
      />
      <div v-if="uploading" class="markdown-editor-upload-status ui-panel" role="status" aria-live="polite">
        上传中 {{ uploadProgress }}%
      </div>
    </div>

    <div v-else class="markdown-editor-fallback" :class="{ 'markdown-editor-fallback--split': showPreview }">
      <div :class="['relative', mobilePreviewExclusive && showPreview ? 'hidden lg:block' : '']">
        <textarea
          ref="textareaRef"
          :id="id"
          :aria-label="label"
          :value="modelValue"
          :rows="mobilePreviewExclusive ? Math.min(rows, 7) : rows"
          :maxlength="maxLength"
          :placeholder="placeholder"
          :disabled="disabled"
          :class="mobilePreviewExclusive ? 'h-[40dvh] min-h-[220px] max-h-[480px] lg:h-auto lg:max-h-none lg:min-h-[260px]' : 'min-h-[260px]'"
          class="ui-field w-full resize-none overflow-y-auto px-3 py-3 text-base leading-6 focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
          @blur="onTextareaBlur"
          @compositionend="onTextareaCompositionEnd"
          @compositionstart="onTextareaCompositionStart"
          @input="onTextareaInput"
          @keydown="onTextareaKeydown"
        />
        <div v-if="uploading" class="markdown-editor-upload-status ui-panel" role="status" aria-live="polite">
          上传中 {{ uploadProgress }}%
        </div>
      </div>

      <div v-if="showPreview" :class="['markdown-editor-preview', mobilePreviewExclusive ? 'lg:block' : '']">
        <div class="ui-muted mb-2 text-xs font-medium">{{ previewLabel }}</div>
        <div class="prose max-w-none break-words dark:prose-invert" v-html="previewHtml" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.markdown-editor {
  min-width: 0;
  color: var(--ui-ink);
}

.markdown-editor-toolbar {
  display: flex;
  align-items: center;
  gap: 0.375rem;
  min-height: 3rem;
  padding: 0.25rem 0;
  border-bottom: 1px solid var(--ui-border);
}

.markdown-editor-format-tools {
  display: flex;
  align-items: center;
  min-width: 0;
  flex: 1 1 auto;
  gap: 0.375rem;
  overflow-x: auto;
  scrollbar-width: none;
}

.markdown-editor-format-tools::-webkit-scrollbar {
  display: none;
}

.markdown-editor-primary-tools,
.markdown-editor-mode {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  gap: 0.375rem;
}

.markdown-editor-more-tools {
  align-items: center;
  flex-wrap: nowrap;
  gap: 0.375rem;
  min-width: 0;
}

.markdown-editor-mode {
  flex: none;
  margin-left: auto;
}

.markdown-editor-mode-button {
  width: 2.75rem;
  height: 2.75rem;
  padding: 0;
}

.markdown-editor-tool svg,
.markdown-editor-mode-button svg {
  width: 1rem;
  height: 1rem;
  flex: none;
}

.markdown-editor-count {
  margin-left: 0.25rem;
  white-space: nowrap;
  font-size: 0.75rem;
}

.markdown-editor-panel {
  margin-top: 0.75rem;
  padding: 1rem;
}

.markdown-editor-panel-title {
  margin-bottom: 0.75rem;
  font-size: 0.875rem;
  font-weight: 650;
}

.markdown-editor-panel-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-top: 0.75rem;
}

.markdown-editor-surface,
.markdown-editor-fallback {
  margin-top: 0.75rem;
}

.markdown-editor-surface {
  min-width: 0;
  border: 1px solid var(--ui-border);
  border-radius: 0.75rem;
  background: var(--ui-surface);
  padding: 0.25rem 1rem;
}

.markdown-editor-surface:focus-within {
  border-color: var(--ui-accent);
  box-shadow: 0 0 0 2px var(--ui-accent-soft);
}

.markdown-editor-surface :deep(.live-markdown) {
  border-top: 0;
}

.markdown-editor-surface :deep(.cm-content) {
  padding-top: 1.25rem;
  padding-bottom: 1.5rem;
}

.markdown-editor--writing .markdown-editor-surface {
  padding-inline: clamp(0.75rem, 2vw, 2rem);
}
.markdown-editor--writing .markdown-editor-surface :deep(.cm-content) {
  min-height: max(20rem, calc(100svh - 17rem));
}
@media (min-width: 1024px) {
  .markdown-editor--writing .markdown-editor-surface :deep(.cm-content) {
    min-height: max(27rem, calc(100svh - 16rem));
  }
}

.markdown-editor-upload-status {
  position: absolute;
  top: 0.75rem;
  right: 0.75rem;
  padding: 0.375rem 0.625rem;
  font-size: 0.75rem;
}

.markdown-editor-fallback {
  display: grid;
  gap: 0.75rem;
}

.markdown-editor-preview {
  min-height: 16.25rem;
  max-height: 30rem;
  overflow-y: auto;
  border: 1px solid var(--ui-border);
  border-radius: 0.75rem;
  background: var(--ui-subtle);
  padding: 1rem;
}

@media (min-width: 1024px) {
  .markdown-editor-fallback--split {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  }
}

@media (max-width: 639px) {
  .markdown-editor-toolbar {
    min-width: 0;
  }

  .markdown-editor-mode-button {
    flex: none;
  }

  .markdown-editor-count {
    margin-left: 0;
    align-self: center;
  }

  .markdown-editor-panel-actions {
    align-items: flex-start;
    flex-direction: column;
  }

  .markdown-editor-panel-actions > .flex {
    width: 100%;
    justify-content: flex-end;
  }

  .markdown-editor-surface {
    padding-inline: 0.75rem;
  }
}
</style>
