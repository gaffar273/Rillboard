const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

test('offline Settings shows the current Rillboard license', () => {
  const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8').replace(/\r/g, '');
  const settings = read('drawing.html').split('id="settings-dialog"')[1].split('</dialog>')[0];
  const terms = read('LICENSE').trim().replaceAll('&', '&amp;').replaceAll('<', '&lt;');
  assert.equal(settings.match(/<pre[^>]*>([\s\S]*?)<\/pre>/)[1], terms);
});
