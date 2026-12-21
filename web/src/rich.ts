import MarkdownIt from "markdown-it";
import katex from "katex";

const parser = new MarkdownIt({ html: false, breaks: true }).disable("image");
const delimiters = [["$$", "$$"], ["\\[", "\\]"], ["\\(", "\\)"], ["$", "$"]];

// Tokenize before Markdown handles escapes or emphasis inside a formula.
parser.inline.ruler.before("escape", "math", (state, silent) => {
  const { src, pos } = state;
  if (src[pos] !== "$" && src[pos] !== "\\") return false;
  const pair = delimiters.find(([open]) => src.startsWith(open, pos));
  if (!pair) return false;
  const [open, close] = pair;
  const start = pos + open.length;
  let end = src.indexOf(close, start);
  while (end > start && src[end - 1] === "\\")
    end = src.indexOf(close, end + close.length);
  if (end <= start || end + close.length > state.posMax) return false;
  const expression = src.slice(start, end).trim();
  if (!expression) return false;
  if (!silent) {
    const token = state.push("math", "", 0);
    token.content = expression;
    token.markup = open;
  }
  state.pos = end + close.length;
  return true;
});

parser.renderer.rules.math = (tokens, i) => {
  const token = tokens[i];
  return katex.renderToString(token.content, {
    displayMode: token.markup === "$$" || token.markup === "\\[",
    throwOnError: false,
    maxExpand: 300,
    maxSize: 20,
  });
};

export const renderRich = (text: string) => parser.render(text);
