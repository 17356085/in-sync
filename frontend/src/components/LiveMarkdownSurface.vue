<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { defaultKeymap, history, historyKeymap } from '@codemirror/commands'
import { markdownLanguage } from '@codemirror/lang-markdown'
import { Compartment, EditorState, Transaction } from '@codemirror/state'
import { EditorView, keymap, placeholder as showPlaceholder } from '@codemirror/view'
import { liveMarkdown } from '@/components/markdown/liveMarkdown'

const props = defineProps<{
  modelValue: string
  disabled?: boolean
  maxLength?: number
  placeholder?: string
  id?: string
  label?: string
  sourceMode?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
  keydown: [event: KeyboardEvent]
}>()

const mountPoint = ref<HTMLElement | null>(null)
const editing = new Compartment()
const presentation = new Compartment()
let view: EditorView | null = null

function currentPresentation() {
  return props.sourceMode ? EditorView.editorAttributes.of({ class: 'cm-markdown-source' }) : liveMarkdown
}

function editability() {
  return [EditorState.readOnly.of(Boolean(props.disabled)), EditorView.editable.of(!props.disabled)]
}

function fits(next: number, previous: number): boolean {
  return props.maxLength == null || next <= props.maxLength || next < previous
}

/** Keep surrounding text and selection intact when applying toolbar or draft changes. */
function changedRange(previous: string, next: string) {
  let from = 0
  while (from < previous.length && from < next.length && previous[from] === next[from]) from += 1
  let to = previous.length
  let nextEnd = next.length
  while (to > from && nextEnd > from && previous[to - 1] === next[nextEnd - 1]) {
    to -= 1
    nextEnd -= 1
  }
  return { from, to, insert: next.slice(from, nextEnd) }
}

function getValue(): string {
  return view?.state.doc.toString() ?? props.modelValue
}

function getSelection(): { start: number; end: number } {
  const selection = view?.state.selection.main
  if (selection) return { start: selection.from, end: selection.to }
  return { start: props.modelValue.length, end: props.modelValue.length }
}

function focus(start?: number, end?: number): void {
  if (!view || props.disabled) return
  if (start != null) {
    const length = view.state.doc.length
    view.dispatch({ selection: { anchor: Math.min(start, length), head: Math.min(end ?? start, length) } })
  }
  view.focus()
}

function applyResult(value: string, start: number, end: number): void {
  if (!view || props.disabled || !fits(value.length, view.state.doc.length)) return
  view.dispatch({
    changes: changedRange(getValue(), value),
    selection: { anchor: Math.min(start, value.length), head: Math.min(end, value.length) },
    userEvent: 'input.format',
    scrollIntoView: true,
  })
  view.focus()
}

defineExpose({ getValue, getSelection, focus, applyResult })

watch(() => props.modelValue, value => {
  if (!view || value === getValue()) return
  view.dispatch({
    changes: changedRange(getValue(), value),
    annotations: Transaction.addToHistory.of(false),
    filter: false,
  })
})
watch(() => props.disabled, () => view?.dispatch({ effects: editing.reconfigure(editability()) }))
watch(() => props.sourceMode, () => view?.dispatch({ effects: presentation.reconfigure(currentPresentation()) }))

onMounted(() => {
  if (!mountPoint.value) return
  view = new EditorView({
    parent: mountPoint.value,
    state: EditorState.create({
      doc: props.modelValue,
      extensions: [
        markdownLanguage,
        history(),
        EditorView.lineWrapping,
        editing.of(editability()),
        presentation.of(currentPresentation()),
        showPlaceholder(props.placeholder ?? '开始写正文'),
        EditorView.contentAttributes.of({
          ...(props.id ? { id: props.id } : {}),
          'aria-label': props.label ?? '帖子正文',
          'aria-multiline': 'true',
        }),
        EditorState.changeFilter.of(transaction => (
          !transaction.docChanged || fits(transaction.newDoc.length, transaction.startState.doc.length)
        )),
        EditorView.domEventHandlers({
          keydown(event) {
            if (!event.isComposing && !view?.composing) emit('keydown', event)
            return event.defaultPrevented
          },
        }),
        keymap.of([...historyKeymap, ...defaultKeymap]),
        EditorView.updateListener.of(update => {
          if (!update.docChanged) return
          const value = update.state.doc.toString()
          if (value !== props.modelValue) emit('update:modelValue', value)
        }),
      ],
    }),
  })
})

onBeforeUnmount(() => {
  view?.destroy()
  view = null
})
</script>

<template>
  <div ref="mountPoint" class="live-markdown" data-testid="live-markdown-surface" />
</template>

<style scoped>
.live-markdown {
  min-width: 0;
  border-top: 1px solid var(--ui-border);
  color: var(--ui-ink);
}

.live-markdown :deep(.cm-editor) {
  background: transparent;
  font-size: 1rem;
}

.live-markdown :deep(.cm-editor.cm-focused) {
  outline: none;
}

.live-markdown:focus-within {
  border-top-color: var(--ui-accent);
}

.live-markdown :deep(.cm-scroller) {
  overflow: visible;
  font: inherit;
}

.live-markdown :deep(.cm-content) {
  min-height: 20rem;
  padding: 18px 0 24px;
  caret-color: var(--ui-ink);
  color: inherit;
  line-height: 1.75;
  cursor: text;
}

.live-markdown :deep(.cm-markdown-source .cm-content) {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: .9rem;
}

.live-markdown :deep(.cm-line) { padding-inline: 1px; }
.live-markdown :deep(.cm-placeholder) { color: var(--ui-muted); }
.live-markdown :deep(.cm-md-heading) { font-weight: 700; line-height: 1.45; padding-block: 3px; }
.live-markdown :deep(.cm-md-heading-1) { font-size: 1.75rem; }
.live-markdown :deep(.cm-md-heading-2) { font-size: 1.45rem; }
.live-markdown :deep(.cm-md-heading-3) { font-size: 1.25rem; }
.live-markdown :deep(.cm-md-heading-4) { font-size: 1.125rem; }
.live-markdown :deep(.cm-md-strong) { font-weight: 700; }
.live-markdown :deep(.cm-md-emphasis) { font-style: italic; }
.live-markdown :deep(.cm-md-strike) { text-decoration: line-through; }
.live-markdown :deep(.cm-md-link) { color: var(--ui-accent); text-decoration: underline; }
.live-markdown :deep(.cm-md-bullet) { color: var(--ui-muted); padding-inline: 2px; }
.live-markdown :deep(.cm-md-code) {
  background: var(--ui-subtle);
  border-radius: 4px;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  padding-inline: 2px;
}

.live-markdown :deep(.cm-md-quote) {
  padding-inline: 12px;
  background: var(--ui-subtle);
  color: var(--ui-muted);
}

.live-markdown :deep(.cm-md-block) {
  max-width: 100%;
  overflow-x: auto;
  color: var(--ui-ink);
  cursor: text;
}

.live-markdown :deep(.cm-md-block > :first-child) { margin-top: 0; }
.live-markdown :deep(.cm-md-block > :last-child) { margin-bottom: 0; }
.live-markdown :deep(.cm-md-inline-preview) { display: inline-block; max-width: 100%; vertical-align: middle; }
.live-markdown :deep(.cm-md-inline-preview img) { display: block; max-width: 100%; max-height: 24rem; border-radius: 8px; }

@media (max-width: 639px) {
  .live-markdown :deep(.cm-content) { min-height: 15rem; padding-block: 14px 20px; }
  .live-markdown :deep(.cm-md-heading-1) { font-size: 1.45rem; }
  .live-markdown :deep(.cm-md-heading-2) { font-size: 1.25rem; }
}
</style>
