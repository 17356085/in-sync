import { ensureSyntaxTree, syntaxTree } from '@codemirror/language'
import { StateEffect, StateField, type EditorState, type Range } from '@codemirror/state'
import { Decoration, EditorView, WidgetType, type DecorationSet } from '@codemirror/view'
import { createMarkdownRenderer, renderInlineMarkdown, renderMarkdown } from '@/utils/markdown'

const renderer = createMarkdownRenderer({ katex: true, normalizeImages: true })
const changeFocus = StateEffect.define<boolean>()
const editorFocused = StateField.define<boolean>({
  create: () => false,
  update(focused, transaction) {
    return transaction.effects.find(effect => effect.is(changeFocus))?.value ?? focused
  },
})

const inlineStyles: Record<string, string> = {
  StrongEmphasis: 'cm-md-strong',
  Emphasis: 'cm-md-emphasis',
  Strikethrough: 'cm-md-strike',
  InlineCode: 'cm-md-code',
  Link: 'cm-md-link',
  Autolink: 'cm-md-link',
}
const blockPreviews = new Set(['FencedCode', 'CodeBlock', 'Table', 'HorizontalRule', 'HTMLBlock'])
const hiddenSyntax = Decoration.replace({ inclusive: false })
const quoteLine = Decoration.line({ class: 'cm-md-quote' })
const inlineTokens = new Set(['EmphasisMark', 'StrikethroughMark', 'CodeMark', 'LinkMark', 'LinkTitle', 'URL'])

class MarkdownPreview extends WidgetType {
  constructor(readonly markdown: string, readonly start: number, readonly block: boolean) {
    super()
  }

  eq(other: MarkdownPreview): boolean {
    return this.markdown === other.markdown && this.start === other.start && this.block === other.block
  }

  toDOM(view: EditorView): HTMLElement {
    const element: HTMLElement = view.dom.ownerDocument.createElement(this.block ? 'div' : 'span')
    element.className = this.block ? 'cm-md-block prose dark:prose-invert' : 'cm-md-inline-preview'
    element.innerHTML = this.block
      ? renderMarkdown(renderer, this.markdown)
      : renderInlineMarkdown(renderer, this.markdown)
    element.querySelectorAll<HTMLElement>('a, button, input, select, textarea, [tabindex]').forEach(control => {
      control.tabIndex = -1
    })
    element.addEventListener('click', event => event.preventDefault())
    element.addEventListener('mousedown', event => {
      if (event.button !== 0) return
      event.preventDefault()
      view.dispatch({ selection: { anchor: this.start } })
      view.focus()
    })
    return element
  }
}

class ListBullet extends WidgetType {
  toDOM(view: EditorView): HTMLElement {
    const element = view.dom.ownerDocument.createElement('span')
    element.className = 'cm-md-bullet'
    element.textContent = '•'
    element.setAttribute('aria-hidden', 'true')
    return element
  }
}

function buildDecorations(state: EditorState): DecorationSet {
  const result: Range<Decoration>[] = []
  const focused = state.field(editorFocused)
  const touchesSelection = (from: number, to: number): boolean => focused
    && state.selection.ranges.some(range => range.from <= to && range.to >= from)
  const hide = (from: number, to: number): void => {
    if (from < to) result.push(hiddenSyntax.range(from, to))
  }
  const afterSpace = (from: number, to: number): number => (
    from + (state.sliceDoc(from, to).match(/^[ \t]*/)?.[0].length ?? 0)
  )
  const tree = ensureSyntaxTree(state, state.doc.length, 25) ?? syntaxTree(state)

  tree.iterate({
    enter({ name, from, to, node }) {
      const parentName = node.parent?.name
      const heading = /^(?:ATX|Setext)Heading([1-6])$/.exec(name)
      const active = touchesSelection(from, to)
      if (heading) {
        result.push(Decoration.line({ class: 'cm-md-heading cm-md-heading-' + heading[1] })
          .range(state.doc.lineAt(from).from))
      }
      if (parentName === 'Document' && !active) {
        const source = state.sliceDoc(from, to)
        if (blockPreviews.has(name) || (name === 'Paragraph' && /^\s*\$\$[\s\S]+\$\$\s*$/.test(source))) {
          result.push(Decoration.replace({ widget: new MarkdownPreview(source, from, true), block: true })
            .range(state.doc.lineAt(from).from, state.doc.lineAt(to).to))
          return false
        }
      }
      if (name === 'Image' && !active) {
        result.push(Decoration.replace({ widget: new MarkdownPreview(state.sliceDoc(from, to), from, false) })
          .range(from, to))
        return false
      }
      if (inlineStyles[name] && to > from) {
        result.push(Decoration.mark({ class: inlineStyles[name] }).range(from, to))
      }

      if (name === 'QuoteMark') {
        result.push(quoteLine.range(state.doc.lineAt(from).from))
        if (!active) hide(from, afterSpace(to, state.doc.lineAt(to).to))
      } else if (name === 'ListMark') {
        if (!active && node.parent?.parent?.name === 'BulletList') {
          result.push(Decoration.replace({ widget: new ListBullet() }).range(from, to))
        }
      } else if (name === 'HeaderMark') {
        if (!active) hide(from, afterSpace(to, state.doc.lineAt(to).to))
      } else if (node.parent && inlineStyles[parentName ?? ''] && inlineTokens.has(name)
          && !touchesSelection(node.parent.from, node.parent.to)
          && !(name === 'URL' && parentName === 'Autolink')) {
        hide(from, to)
      }
    },
  })
  return Decoration.set(result, true)
}

const liveDecorations = StateField.define<DecorationSet>({
  create: buildDecorations,
  update(value, transaction) {
    if (transaction.docChanged || transaction.selection || transaction.effects.some(effect => effect.is(changeFocus))
        || syntaxTree(transaction.startState) !== syntaxTree(transaction.state)) {
      return buildDecorations(transaction.state)
    }
    return value
  },
  provide: field => EditorView.decorations.from(field),
})

export const liveMarkdown = [
  editorFocused,
  liveDecorations,
  EditorView.focusChangeEffect.of((_state, focusing) => changeFocus.of(focusing)),
]
