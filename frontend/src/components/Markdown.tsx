import { useMemo } from 'react';
import { marked } from 'marked';
import DOMPurify from 'dompurify';

marked.setOptions({ breaks: true, gfm: true });

export function Markdown({ content }: { content: string }) {
  const html = useMemo(() => {
    const raw = marked.parse(content || '', { async: false }) as string;
    return DOMPurify.sanitize(raw);
  }, [content]);
  return <div className="markdown" dangerouslySetInnerHTML={{ __html: html }} />;
}
