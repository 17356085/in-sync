<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import { applyRuntimeHighlight, createMarkdownRenderer, renderMarkdown, sanitizeHtml } from '@/utils/markdown'
import type { Thread } from '@/types'

const props = defineProps<{
  thread: Thread
}>()

const markdownRenderer = createMarkdownRenderer({ katex: true, normalizeImages: true })
const contentRef = ref<HTMLElement | null>(null)

interface TocEntry {
  id: string
  level: number
  text: string
}

const contentMarkdownHtml = computed(() => {
  const raw = props.thread.content
  if (typeof raw === 'string' && raw.length > 0) {
    return renderMarkdown(markdownRenderer, raw)
  }
  const serverHtml = props.thread.contentHtml
  if (typeof serverHtml === 'string' && serverHtml.length > 0) {
    return sanitizeHtml(serverHtml)
  }
  return ''
})

const tableOfContents = ref<TocEntry[]>([])
const useSideTableOfContents = computed(() => tableOfContents.value.length >= 3)

function enhanceRenderedContent(): void {
  const element = contentRef.value
  applyRuntimeHighlight(element)
  if (!element) return

  const nodes = element.querySelectorAll<HTMLElement>('pre code')
  nodes.forEach((node) => {
    const pre = node.closest('pre')
    if (pre && !pre.querySelector('.code-copy-btn')) {
      const button = document.createElement('button')
      button.type = 'button'
      button.className = 'code-copy-btn'
      button.setAttribute('aria-label', '复制代码')
      button.textContent = '复制'
      button.addEventListener('click', async (event) => {
        event.preventDefault()
        try {
          const text = node.innerText || node.textContent || ''
          await navigator.clipboard.writeText(text)
          button.textContent = '已复制'
          setTimeout(() => {
            button.textContent = '复制'
          }, 1500)
        } catch (_) {
          button.textContent = '复制失败'
          setTimeout(() => {
            button.textContent = '复制'
          }, 1500)
        }
      })
      pre.style.position = 'relative'
      pre.appendChild(button)
    }
  })

  const headings = element.querySelectorAll<HTMLElement>('h2, h3')
  tableOfContents.value = Array.from(headings).flatMap((heading, index) => {
    const text = heading.textContent?.trim()
    if (!text) return []
    const id = `thread-heading-${index + 1}`
    heading.id = id
    return [{ id, level: heading.tagName === 'H3' ? 3 : 2, text }]
  })
}

onMounted(async () => {
  await nextTick()
  enhanceRenderedContent()
})

watch(contentMarkdownHtml, async () => {
  await nextTick()
  enhanceRenderedContent()
})
</script>

<template>
  <section class="thread-content-section border-b border-[var(--ui-border)]">
    <div
      class="thread-content-layout"
      :class="{
        'thread-content-layout--with-toc': tableOfContents.length,
        'thread-content-layout--side-toc': useSideTableOfContents,
      }"
    >
      <div class="thread-content-main">
        <div
          ref="contentRef"
          class="prose prose-base max-w-none leading-7 prose-a:text-[var(--ui-accent)] prose-headings:font-bold prose-img:rounded-lg dark:prose-invert"
          v-html="contentMarkdownHtml"
        />
      </div>
      <nav v-if="tableOfContents.length" class="thread-toc" aria-label="文章目录">
        <span class="thread-toc-title" title="文章目录"><UiIcon name="list" /></span>
        <ol>
          <li v-for="entry in tableOfContents" :key="entry.id" :class="entry.level === 3 ? 'thread-toc-subitem' : ''">
            <a :href="`#${entry.id}`" :title="entry.text">{{ entry.text }}</a>
          </li>
        </ol>
      </nav>
    </div>
  </section>
</template>

<style scoped>
.thread-content-section {
  padding: clamp(1rem, 2vw, 1.6rem) var(--thread-reading-inset);
  background: var(--ui-surface);
}

.thread-content-layout {
  display: flex;
  flex-direction: column;
  gap: .875rem;
}

.thread-content-main { width: 100%; min-width: 0; }

.thread-content-main .prose {
  width: 100%;
}

.thread-content-main .prose :deep(p),
.thread-content-main .prose :deep(ul),
.thread-content-main .prose :deep(ol),
.thread-content-main .prose :deep(blockquote),
.thread-content-main .prose :deep(h1),
.thread-content-main .prose :deep(h2),
.thread-content-main .prose :deep(h3),
.thread-content-main .prose :deep(h4) {
  max-width: min(96ch, 62ic);
}

.thread-content-main .prose :deep(pre),
.thread-content-main .prose :deep(table),
.thread-content-main .prose :deep(figure),
.thread-content-main .prose :deep(img) {
  max-width: 100%;
}

.thread-toc {
  order: -1;
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: .25rem .75rem;
  max-height: 7rem;
  overflow-y: auto;
  padding-block-end: .625rem;
  border-bottom: 1px solid color-mix(in srgb, var(--ui-border) 72%, transparent);
}

.thread-toc-title {
  display: inline-flex;
  align-self: center;
  color: var(--ui-muted);
}

.thread-toc-title svg { width: 16px; height: 16px; }
.thread-toc ol {
  display: flex;
  min-width: 0;
  flex-wrap: wrap;
  gap: .25rem .75rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.thread-toc li {
  min-width: 0;
  max-width: 100%;
}

.thread-toc a {
  display: block;
  overflow: hidden;
  color: var(--ui-muted);
  font-size: 0.8125rem;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.thread-toc a:hover {
  color: var(--ui-accent);
}

.prose :deep(h1) { font-size: clamp(1.25rem, 2.6vw, 1.65rem); margin-block: 1.25em .55em; }
.prose :deep(h2) { font-size: clamp(1.125rem, 2.35vw, 1.375rem); margin-block: 1.2em .5em; }

.prose > :deep(:first-child),
.prose :deep(p:first-child > img:first-child) { margin-block-start: 0; }

.prose :deep(h2),
.prose :deep(h3) {
  scroll-margin-top: 5rem;
}

.prose :deep(pre) { position: relative; }
.prose :deep(.code-copy-btn) {
  position: absolute;
  top: 0.5rem;
  right: 0.5rem;
  padding: 0.25rem 0.5rem;
  font-size: 0.75rem;
  border-radius: 0.25rem;
  background: rgba(255, 255, 255, 0.8);
  color: #111827;
  border: 1px solid #e5e7eb;
}
.dark :deep(.code-copy-btn) {
  background: rgba(31, 41, 55, 0.7);
  color: #e5e7eb;
  border-color: #374151;
}

@container article (min-width: 54rem) {
  .thread-content-layout--side-toc {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(110px, 14%);
    align-items: start;
    gap: 1.5rem;
  }

  .thread-content-layout--side-toc .thread-toc {
    order: 0;
    display: block;
    position: sticky;
    top: 6rem;
    max-height: calc(100dvh - 8rem);
    padding: 0 0 0 .875rem;
    border-bottom: 0;
    border-inline-start: 1px solid color-mix(in srgb, var(--ui-border) 72%, transparent);
  }

  .thread-content-layout--side-toc .thread-toc-title { margin-block-end: .375rem; }
  .thread-content-layout--side-toc .thread-toc ol { display: grid; }
  .thread-content-layout--side-toc .thread-toc-subitem { padding-inline-start: .65rem; }
}
</style>
