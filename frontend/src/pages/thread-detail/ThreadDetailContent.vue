<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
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
  <section class="thread-content-section border-b border-[var(--ui-border)] px-5 py-7 sm:px-8 sm:py-9">
    <div class="thread-content-layout" :class="{ 'thread-content-layout--with-toc': tableOfContents.length }">
      <div class="thread-content-main">
        <div
          ref="contentRef"
          class="prose prose-base max-w-none leading-7 prose-a:text-[var(--ui-accent)] prose-headings:font-bold prose-img:rounded-lg dark:prose-invert"
          v-html="contentMarkdownHtml"
        />
      </div>
      <nav v-if="tableOfContents.length" class="thread-toc" aria-label="文章目录">
        <p class="thread-toc-title">文章目录</p>
        <ol>
          <li v-for="entry in tableOfContents" :key="entry.id" :class="entry.level === 3 ? 'thread-toc-subitem' : ''">
            <a :href="`#${entry.id}`">{{ entry.text }}</a>
          </li>
        </ol>
      </nav>
    </div>
  </section>
</template>

<style scoped>
.thread-content-section {
  background: var(--ui-surface);
}

.thread-content-layout {
  width: min(100%, 1280px);
  margin-inline: auto;
}

.thread-content-main {
  width: min(100%, 1000px);
  min-width: 0;
  margin-inline: auto;
}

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
  max-width: 74ch;
}

.thread-content-main .prose :deep(pre),
.thread-content-main .prose :deep(table),
.thread-content-main .prose :deep(figure),
.thread-content-main .prose :deep(img) {
  max-width: 100%;
}

.thread-toc {
  width: 100%;
  margin: 0;
  padding: 0.875rem 1rem;
  border: 1px solid var(--ui-border);
  border-radius: 0.75rem;
  background: var(--ui-subtle);
  position: sticky;
  top: 6rem;
}

.thread-toc-title {
  margin: 0 0 0.5rem;
  color: var(--ui-ink);
  font-size: 0.8125rem;
  font-weight: 650;
}

.thread-toc ol {
  display: grid;
  gap: 0.25rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.thread-toc li {
  min-width: 0;
}

.thread-toc-subitem {
  padding-left: 1rem;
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

@media (min-width: 1180px) {
  .thread-content-layout--with-toc {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(190px, 240px);
    align-items: start;
    gap: clamp(2rem, 4vw, 4.5rem);
  }

  .thread-content-main {
    width: 100%;
  }
}

@media (max-width: 1179px) {
  .thread-content-layout {
    display: flex;
    flex-direction: column;
  }

  .thread-toc {
    width: min(100%, 74ch);
    margin: 0 auto 2rem;
    position: static;
    order: 1;
  }

  .thread-content-main {
    width: min(100%, 1000px);
    order: 2;
  }
}
</style>
