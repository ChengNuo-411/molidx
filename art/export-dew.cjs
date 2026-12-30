// From project root: npm install --prefix .gradle/skin-tools @resvg/resvg-js@2.6.2
// node art/export-dew.cjs
const fs = require("node:fs");
const { Resvg } = require("../.gradle/skin-tools/node_modules/@resvg/resvg-js");
const svg = fs.readFileSync("art/dew.svg", "utf8");
const defs = svg.slice(0, svg.indexOf("</defs>") + 7);
function render(path, source) {
  fs.writeFileSync(path, new Resvg(source).render().asPng());
}
render("art/dew.png", svg);
// Artboard bounds, with a transparent border for bilinear filtering.
const parts = {
  tail: [22, 116, 164, 352],
  body: [144, 280, 368, 480],
  arm: [134, 303, 221, 395],
  bell: [232, 326, 280, 379],
  sprout: [205, 3, 322, 72],
  head: [89, 43, 423, 324],
  eye: [148, 182, 237, 259],
  closed: [152, 210, 233, 243],
  smile: [230, 255, 282, 276],
  mouth: [230, 248, 283, 290],
  fringe: [80, 38, 431, 285],
  flower: [284, 46, 417, 169],
};
for (const [id, [x, y, right, bottom]] of Object.entries(parts)) {
  const w = right - x, h = bottom - y;
  const crop = defs.replace('width="512" height="512" viewBox="0 0 512 512"',
    `width="${w}" height="${h}" viewBox="${x} ${y} ${w} ${h}"`);
  render(`app/src/main/res/drawable-nodpi/dew_${id}.png`,
    `${crop}<use xlink:href="#${id}"/></svg>`);
}
