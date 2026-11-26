<script setup lang="ts">
import { defineAsyncComponent, ref, useId, watch } from 'vue'
import { useMarkdownTextareaState } from '@/components/markdown/useMarkdownTextareaState'

const LiveMarkdownSurface = defineAsyncComponent(() => import('@/components/LiveMarkdownSurface.vue'))

const props = withDefaults(defineProps<{
  modelValue: string
  live?: boolean
  id?: string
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
      <div
        :class="mobilePreviewExclusive && showPreview ? 'hidden lg:flex' : 'markdown-editor-primary-tools'"
        class="min-w-0"
        aria-label="常用格式"
      >
        <button type="button" class="markdown-editor-tool ui-button" title="粗体" :disabled="disabled" @click="insertMarkdown('bold')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 4h6.2a4.3 4.3 0 0 1 2.2 8 4.5 4.5 0 0 1-2.2 8H7V4Zm3 2.8v4.1h3c1.2 0 2-.8 2-2s-.8-2.1-2-2.1h-3Zm0 6.9v5.5h3.1c1.5 0 2.5-1 2.5-2.7s-1-2.8-2.5-2.8H10Z" /></svg>
          <span>粗体</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="插入链接" :disabled="disabled" @click="insertMarkdown('link')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9.4 14.6 8 16a3.5 3.5 0 0 1-5-5l3-3a3.5 3.5 0 0 1 5 0l.8.8-1.4 1.4-.8-.8a1.5 1.5 0 0 0-2.2 0l-3 3a1.5 1.5 0 0 0 2.2 2.2l1.4-1.4 1.4 1.4Zm5.2-5.2L16 8a3.5 3.5 0 0 1 5 5l-3 3a3.5 3.5 0 0 1-5 0l-.8-.8 1.4-1.4.8.8a1.5 1.5 0 0 0 2.2 0l3-3a1.5 1.5 0 0 0-2.2-2.2L16 10.8l-1.4-1.4Zm-5.1 4.3 5-5 1.4 1.4-5 5-1.4-1.4Z" /></svg>
          <span>链接</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="插入图片" :disabled="disabled" @click="insertMarkdown('image')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 5.5A1.5 1.5 0 0 1 5.5 4h13A1.5 1.5 0 0 1 20 5.5v13a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18.5v-13Zm2 .5v9.9l3.5-3.5 2.7 2.7 2.1-2.1 4.2 4.2V6H6Zm2.8 3.5a1.7 1.7 0 1 0 3.4 0 1.7 1.7 0 0 0-3.4 0Z" /></svg>
          <span>图片</span>
        </button>
        <button
          type="button"
          class="markdown-editor-tool markdown-editor-more ui-button lg:hidden"
          :disabled="disabled"
          :title="showMoreFormats ? '收起更多格式' : '更多格式'"
          :aria-expanded="showMoreFormats"
          :aria-controls="moreFormatsId"
          @click="showMoreFormats = !showMoreFormats"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4Zm6 0a2 2 0 1 0 0-4 2 2 0 0 0 0 4Zm6 0a2 2 0 1 0 0-4 2 2 0 0 0 0 4Z" /></svg>
          <span>{{ showMoreFormats ? '收起' : '更多' }}</span>
        </button>
      </div>
      <div
        :id="moreFormatsId"
        class="markdown-editor-more-tools"
        :class="mobilePreviewExclusive && showPreview ? 'hidden lg:flex' : (showMoreFormats ? 'flex' : 'hidden lg:flex')"
        aria-label="更多格式"
      >
        <button type="button" class="markdown-editor-tool ui-button" title="斜体" :disabled="disabled" @click="insertMarkdown('italic')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M10 4h9v2.8h-3.1l-3.7 10.4H15V20H6v-2.8h3.1l3.7-10.4H10V4Z" /></svg>
          <span>斜体</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="标题" :disabled="disabled" @click="insertMarkdown('heading')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 5h3.2v5.3h7.6V5H19v14h-3.2v-5.8H8.2V19H5V5Z" /></svg>
          <span>标题</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="引用" :disabled="disabled" @click="insertMarkdown('quote')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 5h2v14H5V5Zm4 0h10v2H9V5Zm0 6h8v2H9v-2Zm0 6h10v2H9v-2Z" /></svg>
          <span>引用</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="代码块" :disabled="disabled" @click="insertMarkdown('code')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m8.7 6.3-5.7 5.7 5.7 5.7 1.4-1.4L5.8 12l4.3-4.3-1.4-1.4Zm6.6 0-1.4 1.4 4.3 4.3-4.3 4.3 1.4 1.4 5.7-5.7-5.7-5.7ZM13.3 4l-3 16h2.1l3-16h-2.1Z" /></svg>
          <span>代码块</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="列表" :disabled="disabled" @click="insertMarkdown('list')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 6h2v2H5V6Zm4 0h10v2H9V6ZM5 11h2v2H5v-2Zm4 0h10v2H9v-2ZM5 16h2v2H5v-2Zm4 0h10v2H9v-2Z" /></svg>
          <span>列表</span>
        </button>
        <button type="button" class="markdown-editor-tool ui-button" title="有序列表" :disabled="disabled" @click="insertMarkdown('ordered-list')">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h2v2H4V6Zm4 0h12v2H8V6ZM4 11h2v2H4v-2Zm4 0h12v2H8v-2ZM4 16h2v2H4v-2Zm4 0h12v2H8v-2Z" /></svg>
          <span>有序列表</span>
        </button>
      </div>
      <div class="markdown-editor-mode">
        <button
          v-if="live"
          type="button"
          data-testid="markdown-source-toggle"
          class="markdown-editor-mode-button ui-button"
          :disabled="disabled"
          :aria-pressed="sourceMode"
          @click="toggleSourceMode"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m8.7 7.3-4.7 4.7 4.7 4.7 1.4-1.4L6.8 12l3.3-3.3-1.4-1.4Zm6.6 0-1.4 1.4 3.3 3.3-3.3 3.3 1.4 1.4 4.7-4.7-4.7-4.7ZM13.3 4l-3 16h2.1l3-16h-2.1Z" /></svg>
          <span>{{ sourceMode ? '返回编辑' : '源代码' }}</span>
        </button>
        <button v-if="!live" type="button" class="markdown-editor-mode-button ui-button" :disabled="disabled" :aria-pressed="showPreview" @click="showPreview = !showPreview">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5c5.4 0 9.2 5.2 9.8 6.1a1.5 1.5 0 0 1 0 1.8C21.2 13.8 17.4 19 12 19s-9.2-5.2-9.8-6.1a1.5 1.5 0 0 1 0-1.8C2.8 10.2 6.6 5 12 5Zm0 2c-3.5 0-6.3 3.1-7.5 5 1.2 1.9 4 5 7.5 5s6.3-3.1 7.5-5c-1.2-1.9-4-5-7.5-5Zm0 1.8A3.2 3.2 0 1 1 12 15a3.2 3.2 0 0 1 0-6.2Zm0 2A1.2 1.2 0 1 0 12 13a1.2 1.2 0 0 0 0-2.2Z" /></svg>
          <span v-if="showPreview">
            <span v-if="mobilePreviewExclusive" class="lg:hidden">返回编辑</span>
            <span :class="mobilePreviewExclusive ? 'hidden lg:inline' : ''">隐藏预览</span>
          </span>
          <span v-else>{{ previewLabel }}</span>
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
  flex-wrap: wrap;
  gap: 0.5rem;
  min-height: 3rem;
  padding: 0.5rem 0;
  border-bottom: 1px solid var(--ui-border);
}

.markdown-editor-primary-tools,
.markdown-editor-mode {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.375rem;
}

.markdown-editor-more-tools {
  align-items: center;
  flex-wrap: wrap;
  gap: 0.375rem;
  min-width: 0;
}

.markdown-editor-mode {
  margin-left: auto;
}

.markdown-editor-tool,
.markdown-editor-mode-button {
  min-height: 2.5rem;
  min-width: 2.5rem;
  padding: 0.5rem 0.625rem;
  font-size: 0.8125rem;
  gap: 0.375rem;
}

.markdown-editor-tool svg,
.markdown-editor-mode-button svg {
  width: 1rem;
  height: 1rem;
  flex: none;
  fill: currentColor;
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
  .markdown-editor--writing .markdown-editor-tool {
    position: relative;
    padding-inline: .5rem;
  }
  .markdown-editor--writing .markdown-editor-tool > span {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
    white-space: nowrap;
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
    align-items: stretch;
  }

  .markdown-editor-primary-tools,
  .markdown-editor-more-tools {
    width: 100%;
  }

  .markdown-editor-tool {
    position: relative;
    flex: 0 0 2.75rem;
    width: 2.75rem;
    padding-inline: 0.5rem;
  }

  .markdown-editor-tool > span {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip: rect(0 0 0 0);
    clip-path: inset(50%);
    white-space: nowrap;
  }

  .markdown-editor-mode {
    width: 100%;
    margin-left: 0;
  }

  .markdown-editor-mode-button {
    flex: 1 1 0;
  }

  .markdown-editor-count {
    margin-left: auto;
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
