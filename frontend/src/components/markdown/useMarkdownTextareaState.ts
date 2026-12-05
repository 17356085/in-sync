import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { createMarkdownRenderer, renderMarkdown } from '@/utils/markdown'
import { wrapSelection } from '@/utils/markdownEditor'
import { handleMarkdownKeydown } from '@/components/markdown/handleMarkdownKeydown'
import { normalizeAllOrderedLists } from '@/components/markdown/markdownListUtils'
import { useMarkdownUrlPanels } from '@/components/markdown/useMarkdownUrlPanels'

export type InsertAction = 'bold' | 'italic' | 'quote' | 'code' | 'heading' | 'list' | 'ordered-list' | 'link' | 'image'

export interface MarkdownTextareaProps {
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
}

interface MarkdownTextareaEmit {
  (event: 'update:modelValue', value: string): void
}

export interface MarkdownEditorSurface {
  getValue(): string
  getSelection(): { start: number; end: number }
  focus(start?: number, end?: number): void
  applyResult(value: string, start: number, end: number): void
}

export function useMarkdownTextareaState(
  props: MarkdownTextareaProps,
  emit: MarkdownTextareaEmit,
) {
  const textareaRef = ref<HTMLTextAreaElement | null>(null)
  const liveSurfaceRef = ref<MarkdownEditorSurface | null>(null)
  const rootRef = ref<HTMLElement | null>(null)
  const isComposing = ref(false)
  const sourceMode = ref(false)
  const showPreview = ref(!props.previewDefaultCollapsed)
  const markdownRenderer = createMarkdownRenderer({ katex: true, normalizeImages: true })

  const previewHtml = computed(() => props.live ? '' : renderMarkdown(markdownRenderer, props.modelValue))
  const contentLength = computed(() => String(props.modelValue || '').length)

  function isDisabled(): boolean {
    return Boolean(props.disabled)
  }

  function updateValue(value: string): void {
    if (isDisabled()) return
    emit('update:modelValue', value)
  }

  function focusTextarea(start?: number, end?: number, preserveFocus = false): void {
    if (props.live) {
      nextTick(() => {
        const surface = liveSurfaceRef.value
        if (!surface || isComposing.value) return
        surface.focus(start, end)
      })
      return
    }
    nextTick(() => {
      const element = textareaRef.value
      if (!element || isComposing.value) return
      if (preserveFocus && document.activeElement !== element) return
      element.focus()
      if (typeof start === 'number' && typeof end === 'number') {
        element.setSelectionRange(start, end)
      }
    })
  }

  function getSelection() {
    const current = String(props.modelValue || '')
    if (props.live && liveSurfaceRef.value) {
      return liveSurfaceRef.value.getSelection()
    }
    return {
      start: textareaRef.value?.selectionStart ?? current.length,
      end: textareaRef.value?.selectionEnd ?? current.length,
    }
  }

  function applyResult(value: string, start: number, end: number): void {
    if (isDisabled()) return
    if (props.live && liveSurfaceRef.value) {
      // LiveMarkdownSurface applies the transaction and emits one update. Do
      // not emit here as well or a toolbar action would be persisted twice.
      liveSurfaceRef.value.applyResult(value, start, end)
      return
    }
    updateValue(value)
    focusTextarea(start, end)
  }

  function getEditorValue(): string {
    if (props.live && liveSurfaceRef.value) {
      return String(liveSurfaceRef.value.getValue() || '')
    }
    return String(props.modelValue || '')
  }

  function replaceSelectedBlock(
    transform: (selected: string) => { value: string; selectionStart?: number; selectionEnd?: number },
    fallback: string,
  ): void {
    const selection = getSelection()
    const currentValue = getEditorValue()
    const selected = currentValue.slice(selection.start, selection.end) || fallback
    const transformed = transform(selected)
    const nextValue = `${currentValue.slice(0, selection.start)}${transformed.value}${currentValue.slice(selection.end)}`
    const selectionStart = selection.start + (transformed.selectionStart ?? 0)
    const selectionEnd = selection.start + (transformed.selectionEnd ?? transformed.value.length)
    applyResult(nextValue, selectionStart, selectionEnd)
  }

  function addPrefixToLines(selected: string, prefix: string): { value: string } {
    return {
      value: selected.split('\n').map((line) => `${prefix}${line || ''}`).join('\n'),
    }
  }

  function addOrderedPrefixToLines(selected: string): { value: string } {
    const lines = selected.split('\n')
    return {
      value: lines.map((line, index) => `${index + 1}. ${line || ''}`).join('\n'),
    }
  }

  const {
    closeImagePanel,
    closeLinkPanel,
    fileInputRef,
    imageAlt,
    imageAltInputRef,
    imageError,
    imagePanelRef,
    imageUploadInFlight,
    imageUrl,
    linkError,
    linkLabel,
    linkPanelRef,
    linkTextInputRef,
    linkUrl,
    onSelectImage,
    openImagePanel,
    openLinkPanel,
    showImagePanel,
    showLinkPanel,
    submitImagePanel,
    submitLinkPanel,
  } = useMarkdownUrlPanels({
    getValue: getEditorValue,
    getSelection,
    focusTextarea,
    applyResult,
    uploadImage: props.uploadImage,
    isDisabled,
  })

  function insertMarkdown(action: InsertAction): void {
    if (isDisabled()) return
    const selection = getSelection()
    const currentValue = getEditorValue()

    if (action === 'bold') {
      const result = wrapSelection(currentValue, '**', '**', selection, '粗体文本')
      applyResult(result.value, result.selection.start, result.selection.end)
      return
    }
    if (action === 'italic') {
      const result = wrapSelection(currentValue, '*', '*', selection, '斜体文本')
      applyResult(result.value, result.selection.start, result.selection.end)
      return
    }
    if (action === 'quote') {
      replaceSelectedBlock((selected) => addPrefixToLines(selected, '> '), '引用内容')
      return
    }
    if (action === 'code') {
      replaceSelectedBlock((selected) => {
        const content = selected.trim() || '代码块'
        const value = `\`\`\`text\n${content}\n\`\`\``
        return { value, selectionStart: 8, selectionEnd: 8 + content.length }
      }, '代码块')
      return
    }
    if (action === 'heading') {
      replaceSelectedBlock((selected) => {
        const trimmed = selected.trim() || '标题'
        return { value: `## ${trimmed}`, selectionStart: 3, selectionEnd: 3 + trimmed.length }
      }, '标题')
      return
    }
    if (action === 'list') {
      replaceSelectedBlock((selected) => addPrefixToLines(selected, '- '), '列表项')
      return
    }
    if (action === 'ordered-list') {
      replaceSelectedBlock((selected) => addOrderedPrefixToLines(selected), '列表项')
      return
    }
    if (action === 'link') {
      openLinkPanel()
      return
    }
    if (action === 'image') {
      openImagePanel()
    }
  }

  function syncTextareaValue(target: HTMLTextAreaElement, shouldNormalize: boolean): void {
    if (isDisabled()) return
    const rawValue = target.value ?? ''
    const cursor = target.selectionStart ?? rawValue.length
    const normalized = shouldNormalize
      ? normalizeAllOrderedLists(rawValue, cursor)
      : { value: rawValue, cursor }
    const currentValue = String(props.modelValue || '')
    if (normalized.value !== currentValue) updateValue(normalized.value)
    if (shouldNormalize && (normalized.value !== rawValue || normalized.cursor !== cursor)) {
      focusTextarea(normalized.cursor, normalized.cursor, true)
    }
  }

  function onTextareaCompositionStart(): void {
    if (isDisabled()) return
    isComposing.value = true
  }

  function onTextareaCompositionEnd(event: CompositionEvent): void {
    isComposing.value = false
    const target = event.target as HTMLTextAreaElement | null
    if (target) syncTextareaValue(target, true)
  }

  function onTextareaBlur(): void {
    isComposing.value = false
  }

  function onTextareaInput(event: Event): void {
    const target = event.target as HTMLTextAreaElement | null
    if (!target) return
    const inputEvent = event as InputEvent
    syncTextareaValue(target, !(isComposing.value || inputEvent.isComposing))
  }

  function onTextareaKeydown(event: KeyboardEvent): void {
    if (isDisabled()) return
    if (isComposing.value) return
    handleEditorKeydown(event)
  }

  function handleEditorKeydown(event: KeyboardEvent): void {
    if (isDisabled()) return
    if (isComposing.value) return
    handleMarkdownKeydown(event, {
      value: getEditorValue(),
      selection: getSelection(),
      showLinkPanel: showLinkPanel.value,
      showImagePanel: showImagePanel.value,
      closeLinkPanel,
      closeImagePanel,
      applyResult,
    })
  }

  function onLiveUpdate(value: string): void {
    if (!props.live || isDisabled()) return
    updateValue(String(value || ''))
  }

  function onLiveKeydown(event: KeyboardEvent): void {
    if (!props.live) return
    handleEditorKeydown(event)
  }

  function toggleSourceMode(): void {
    if (isDisabled()) return
    sourceMode.value = !sourceMode.value
  }

  function onDocumentPointerDown(event: MouseEvent): void {
    const target = event.target as Node | null
    if (!target) return
    if (showLinkPanel.value) {
      const clickedLinkPanel = linkPanelRef.value?.contains(target)
      const clickedRoot = rootRef.value?.contains(target)
      if (clickedRoot && !clickedLinkPanel) closeLinkPanel()
    }
    if (showImagePanel.value) {
      const clickedImagePanel = imagePanelRef.value?.contains(target)
      const clickedRoot = rootRef.value?.contains(target)
      if (clickedRoot && !clickedImagePanel) closeImagePanel()
    }
  }

  onMounted(() => {
    document.addEventListener('mousedown', onDocumentPointerDown)
  })

  onBeforeUnmount(() => {
    document.removeEventListener('mousedown', onDocumentPointerDown)
  })

  return {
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
    closeImagePanel,
    closeLinkPanel,
  }
}
