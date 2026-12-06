import { readFile, writeFile } from "node:fs/promises";
const shell = await readFile(
  new URL("../dist/index.html", import.meta.url),
  "utf8",
);
const product = shell
  .replace(/<meta\b[^>]*(?:name="description"|property="og:[^"]+")[^>]*>/gi, "")
  .replace(
    /<title>[^<]*<\/title>/i,
    '<!--# include virtual="/internal/product-head/$product_slug" -->',
  );
await writeFile(new URL("../dist/product.html", import.meta.url), product);
