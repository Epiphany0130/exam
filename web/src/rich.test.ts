import { expect, test } from "vitest";
import { renderRich } from "./rich";

test("renders mixed markdown, fractions and aligned display equations", () => {
  const html = renderRich("**求导** $x_1^2$ 与 \\(x_2\\)\n\n$$\n\\begin{aligned}y&=x^2\\\\y'&=2x\\end{aligned}\n$$\n\n\\[\\frac{1}{2}\\]");
  expect(html).toContain("<strong>求导</strong>");
  expect(html.match(/class="katex"/g)).toHaveLength(4);
  expect(html.match(/class="katex-display"/g)).toHaveLength(2);
  expect(html).not.toContain("katex-error");
});

test("keeps code, escaped dollars and user HTML literal", () => {
  const html = renderRich("<img> \x60$x$\x60 \\$5 FORMULA0END");
  expect(html).toContain("&lt;img&gt;");
  expect(html).toContain("<code>$x$</code>");
  expect(html).toContain("$5 FORMULA0END");
});
