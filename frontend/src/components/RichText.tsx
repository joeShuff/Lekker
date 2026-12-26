import { Fragment, type ReactNode } from "react";

/**
 * Renders the bits of Markdown that recipes use: **bold**, *italic*, links and line breaks.
 * `renderText` draws the plain text between them (but not link text), to pick things out of it. It also gets the
 * line up to there.
 */
export function RichText({ text, renderText = (t) => t }: { text: string; renderText?: (text: string, before: string) => ReactNode }) {
  return (
    <>
      {text.split("\n").map((line, i, lines) => (
        <Fragment key={i}>
          {inline(line, renderText)}
          {i < lines.length - 1 && <br />}
        </Fragment>
      ))}
    </>
  );
}

const pattern = /\*\*(.+?)\*\*|__(.+?)__|\*(.+?)\*|\[([^[\]]{1,500})\]\((https?:\/\/[^)\s]{1,2000})\)/g;

function inline(line: string, renderText: (text: string, before: string) => ReactNode): ReactNode[] {
  const plain = (key: string, t: string, at: number) => <Fragment key={key}>{renderText(t, line.slice(0, at))}</Fragment>;
  const out: ReactNode[] = [];
  let last = 0;
  for (const m of line.matchAll(pattern)) {
    if (m.index! > last) out.push(plain(`t${last}`, line.slice(last, m.index), last));
    if (m[1] ?? m[2]) out.push(<strong key={m.index}>{renderText(m[1] ?? m[2], line.slice(0, m.index))}</strong>);
    else if (m[3]) out.push(<em key={m.index}>{renderText(m[3], line.slice(0, m.index))}</em>);
    else out.push(<a key={m.index} href={m[5]} target="_blank" rel="noreferrer" className="text-brand-700 underline">{m[4]}</a>);
    last = m.index! + m[0].length;
  }
  if (last < line.length) out.push(plain(`t${last}`, line.slice(last), last));
  return out;
}
