import { useEffect, useRef } from 'react'
import { Editor, rootCtx, defaultValueCtx } from '@milkdown/core'
import { commonmark } from '@milkdown/preset-commonmark'
import { gfm } from '@milkdown/preset-gfm'
import { history } from '@milkdown/plugin-history'
import { listener, listenerCtx } from '@milkdown/plugin-listener'

interface MarkdownEditorProps {
  value: string
  onChange: (value: string) => void
  placeholder?: string
  theme?: 'light' | 'dark'
}

export default function MarkdownEditor({
  value,
  onChange,
  placeholder = '写点什么...',
  theme = 'light'
}: MarkdownEditorProps) {
  const editorRef = useRef<HTMLDivElement>(null)
  const editorInstanceRef = useRef<Editor | null>(null)
  const isInternalChange = useRef(false)
  const lastValueRef = useRef(value)

  const isDark = theme === 'dark'

  // 初始化编辑器
  useEffect(() => {
    if (!editorRef.current) return

    const initEditor = async () => {
      editorInstanceRef.current = await Editor.make()
        .config((ctx) => {
          ctx.set(rootCtx, editorRef.current!)
          ctx.set(defaultValueCtx, value || '')

          // 监听内容变化
          ctx.get(listenerCtx).markdownUpdated((_, markdown) => {
            isInternalChange.current = true
            lastValueRef.current = markdown
            onChange(markdown)
            // 延迟重置标志
            setTimeout(() => {
              isInternalChange.current = false
            }, 0)
          })
        })
        .use(commonmark)
        .use(gfm)
        .use(history)
        .use(listener)
        .create()
    }

    initEditor()

    return () => {
      editorInstanceRef.current?.destroy()
    }
  }, []) // 只在挂载时初始化

  // 当外部 value 变化时更新编辑器（避免循环更新）
  useEffect(() => {
    if (isInternalChange.current) return
    if (value === lastValueRef.current) return

    // 外部值变化，需要重新创建编辑器
    if (editorInstanceRef.current && editorRef.current) {
      lastValueRef.current = value
      editorInstanceRef.current.destroy()

      Editor.make()
        .config((ctx) => {
          ctx.set(rootCtx, editorRef.current!)
          ctx.set(defaultValueCtx, value || '')

          ctx.get(listenerCtx).markdownUpdated((_, markdown) => {
            isInternalChange.current = true
            lastValueRef.current = markdown
            onChange(markdown)
            setTimeout(() => {
              isInternalChange.current = false
            }, 0)
          })
        })
        .use(commonmark)
        .use(gfm)
        .use(history)
        .use(listener)
        .create()
        .then(editor => {
          editorInstanceRef.current = editor
        })
    }
  }, [value, onChange])

  return (
    <div className="h-full flex flex-col">
      <div
        ref={editorRef}
        data-placeholder={placeholder}
        className={`milkdown-editor flex-1 overflow-y-auto ${isDark ? 'dark' : 'light'}`}
      />
      <style>{`
        .milkdown-editor {
          --font-size: 15px;
          --line-height: 1.8;
          --font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
        }

        .milkdown-editor.light {
          --bg-color: #fff;
          --text-color: #333;
          --heading-color: #1a1a1a;
          --link-color: #0066cc;
          --code-bg: #f5f5f5;
          --code-color: #e83e8c;
          --blockquote-border: #ddd;
          --blockquote-color: #666;
          --hr-color: #eee;
          --selection-bg: rgba(0, 102, 204, 0.2);
        }

        .milkdown-editor.dark {
          --bg-color: transparent;
          --text-color: #e5e5e5;
          --heading-color: #fff;
          --link-color: #6bb3f8;
          --code-bg: #2d2d2d;
          --code-color: #f8a5c2;
          --blockquote-border: #444;
          --blockquote-color: #999;
          --hr-color: #333;
          --selection-bg: rgba(107, 179, 248, 0.3);
        }

        .milkdown-editor .editor {
          padding: 24px 32px;
          min-height: 100%;
          font-size: var(--font-size);
          line-height: var(--line-height);
          font-family: var(--font-family);
          color: var(--text-color);
          background: var(--bg-color);
          outline: none;
        }

        .milkdown-editor .editor:empty::before {
          content: attr(data-placeholder);
          color: #999;
          pointer-events: none;
        }

        .milkdown-editor .editor ::selection {
          background: var(--selection-bg);
        }

        /* 标题 */
        .milkdown-editor h1 {
          font-size: 1.8em;
          font-weight: 700;
          color: var(--heading-color);
          margin: 1em 0 0.5em;
          padding-bottom: 0.3em;
          border-bottom: 1px solid var(--hr-color);
        }

        .milkdown-editor h2 {
          font-size: 1.5em;
          font-weight: 600;
          color: var(--heading-color);
          margin: 1em 0 0.5em;
        }

        .milkdown-editor h3 {
          font-size: 1.25em;
          font-weight: 600;
          color: var(--heading-color);
          margin: 1em 0 0.5em;
        }

        .milkdown-editor h4, .milkdown-editor h5, .milkdown-editor h6 {
          font-size: 1em;
          font-weight: 600;
          color: var(--heading-color);
          margin: 1em 0 0.5em;
        }

        /* 段落 */
        .milkdown-editor p {
          margin: 0.8em 0;
        }

        /* 链接 */
        .milkdown-editor a {
          color: var(--link-color);
          text-decoration: none;
        }

        .milkdown-editor a:hover {
          text-decoration: underline;
        }

        /* 粗体和斜体 */
        .milkdown-editor strong {
          font-weight: 600;
          color: var(--heading-color);
        }

        .milkdown-editor em {
          font-style: italic;
        }

        /* 行内代码 */
        .milkdown-editor code {
          background: var(--code-bg);
          color: var(--code-color);
          padding: 0.2em 0.4em;
          border-radius: 4px;
          font-size: 0.9em;
          font-family: 'SF Mono', Monaco, 'Courier New', monospace;
        }

        /* 代码块 */
        .milkdown-editor pre {
          background: var(--code-bg);
          padding: 1em;
          border-radius: 8px;
          overflow-x: auto;
          margin: 1em 0;
        }

        .milkdown-editor pre code {
          background: none;
          color: var(--text-color);
          padding: 0;
        }

        /* 引用 */
        .milkdown-editor blockquote {
          border-left: 4px solid var(--blockquote-border);
          padding-left: 1em;
          margin: 1em 0;
          color: var(--blockquote-color);
          font-style: italic;
        }

        /* 列表 */
        .milkdown-editor ul, .milkdown-editor ol {
          padding-left: 1.5em;
          margin: 0.8em 0;
        }

        .milkdown-editor li {
          margin: 0.3em 0;
        }

        .milkdown-editor ul {
          list-style-type: disc;
        }

        .milkdown-editor ol {
          list-style-type: decimal;
        }

        /* 任务列表 */
        .milkdown-editor ul.task-list {
          list-style: none;
          padding-left: 0;
        }

        .milkdown-editor .task-list-item {
          display: flex;
          align-items: flex-start;
          gap: 0.5em;
        }

        .milkdown-editor .task-list-item input[type="checkbox"] {
          margin-top: 0.35em;
        }

        /* 分割线 */
        .milkdown-editor hr {
          border: none;
          border-top: 1px solid var(--hr-color);
          margin: 1.5em 0;
        }

        /* 表格 */
        .milkdown-editor table {
          border-collapse: collapse;
          width: 100%;
          margin: 1em 0;
        }

        .milkdown-editor th, .milkdown-editor td {
          border: 1px solid var(--blockquote-border);
          padding: 0.5em 1em;
          text-align: left;
        }

        .milkdown-editor th {
          background: var(--code-bg);
          font-weight: 600;
        }

        /* 图片 */
        .milkdown-editor img {
          max-width: 100%;
          border-radius: 8px;
          margin: 1em 0;
        }

        /* 删除线 */
        .milkdown-editor del {
          text-decoration: line-through;
          opacity: 0.7;
        }
      `}</style>
    </div>
  )
}
