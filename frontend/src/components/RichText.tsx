import { Fragment, type ReactNode } from "react";

/** Renders the bits of Markdown that recipes use: **bold**, *italic*, links and line breaks. */
export function RichText({ text }: { text: string }) {
  return (
    <>
      {text.split("\n").map((line, i, lines) => (
        <Fragment key={i}>
          {inline(line)}
          {i < lines.length - 1 && <br />}
        </Fragment>
      ))}
    </>
  );
}

const pattern = /\*\*(.+?)\*\*|__(.+?)__|\*(.+?)\*|\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/g;

function inline(line: string): ReactNode[] {
  const out: ReactNode[] = [];
  let last = 0;
  for (const m of line.matchAll(pattern)) {
    if (m.index! > last) out.push(line.slice(last, m.index));
    if (m[1] ?? m[2]) out.push(<strong key={m.index}>{m[1] ?? m[2]}</strong>);
    else if (m[3]) out.push(<em key={m.index}>{m[3]}</em>);
    else out.push(<a key={m.index} href={m[5]} target="_blank" rel="noreferrer" className="text-brand-700 underline">{m[4]}</a>);
    last = m.index! + m[0].length;
  }
  if (last < line.length) out.push(line.slice(last));
  return out;
}
