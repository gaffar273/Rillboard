const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const D = require('../document-import.js');
const B = require('../geometry.js');
const root = path.join(__dirname, '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');

test('documents are recognised by name or type, and old .doc files are told apart', () => {
  assert.equal(D.kind({name:'Lesson 4.PDF', type:''}), 'pdf');
  assert.equal(D.kind({name:'scan', type:'application/pdf'}), 'pdf');
  assert.equal(D.kind({name:'notes.docx', type:''}), 'word');
  assert.equal(D.kind({name:'notes.doc', type:'application/msword'}), 'old-word');
  assert.equal(D.kind({name:'photo.png', type:'image/png'}), null);
  assert.equal(D.kind(null), null);
});

test('a page range is bounded only by the document', () => {
  assert.deepEqual(D.pageRange(1, 2500, 2500), {first:1, last:2500});
  assert.equal(D.pageBreaks([], 1050000, 1000).length, 1050);
  assert.deepEqual(D.pageRange(1, 5, 12), {first:1, last:5});
  assert.deepEqual(D.pageRange(3, 99, 40), {first:3, last:40});
  assert.deepEqual(D.pageRange(9, 2, 12), {first:9, last:9});
  assert.deepEqual(D.pageRange(0, -4, 3), {first:1, last:1});
  assert.deepEqual(D.pageRange('', 'x', 8), {first:1, last:8});
  assert.deepEqual(D.pageRange(50, 60, 8), {first:8, last:8});
});

test('page breaks fall between blocks rather than through them', () => {
  const blocks = [{top:0,bottom:400},{top:400,bottom:900},{top:900,bottom:1100},{top:1100,bottom:1500}];
  assert.deepEqual(D.pageBreaks(blocks, 1500, 1000), [[0,900],[900,1500]]);
  // A table row inside a table: the nested block moves the cut further up.
  assert.deepEqual(D.pageBreaks([{top:800,bottom:1200},{top:950,bottom:1050}], 1300, 1000), [[0,800],[800,1300]]);
});

test('a block taller than a page is cut instead of looping forever', () => {
  const slices = D.pageBreaks([{top:0,bottom:2600}], 2600, 1000);
  assert.deepEqual(slices, [[0,1000],[1000,2000],[2000,2600]]);
  assert.deepEqual(D.pageBreaks([], 0, 1000), []);
});

test('pages stack down the board at one width', () => {
  const boxes = D.layout([{width:1100,height:1556},{width:1100,height:550}], 500, 40, 640, 24);
  assert.equal(boxes[0].x, 180);
  assert.equal(boxes[0].w, 640);
  assert.ok(Math.abs(boxes[0].h - 640*1556/1100) < 1e-9);
  assert.ok(Math.abs(boxes[1].y - (40 + boxes[0].h + 24)) < 1e-9);
  assert.equal(boxes[1].h, 320);
});

test('imported page pictures survive saving and reopening a drawing', () => {
  const src = 'data:image/webp;base64,UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==';
  const scene = B.parseScene({type:'excalidraw',elements:[{type:'image',x:0,y:0,width:640,height:905,src}]});
  assert.equal(scene.elements.length, 1);
  assert.equal(scene.elements[0].src, src);
});

test('PDFs are read without eval', () => {
  // pdf.js 3.x compiles font programs with eval unless told not to (CVE-2024-4367).
  assert.match(read('document-import.js'), /getDocument\(\{[^}]*isEvalSupported:false/);
});

test('the readers ship with every edition', () => {
  const vendor = ['vendor/pdf.min.js', 'vendor/pdf.worker.min.js', 'vendor/mammoth.browser.min.js'];
  for (const file of vendor) {
    assert.ok(fs.statSync(path.join(root, file)).size > 100000, file);
    assert.ok(read('document-import.js').includes(`'${file}'`), file + ' is loaded by the importer');
  }
  const desktop = read('windows/Desktop.cs');
  assert.ok(desktop.includes('GetManifestResourceNames()'));
  assert.ok(desktop.includes('resource.StartsWith("Assets."'));
  assert.match(read('windows/build.ps1'), /Join-Path \$appRoot 'vendor'\) -File -Recurse/);
  assert.ok(read('windows/build.ps1').includes("'document-import.js'"));
  assert.match(read('linux/package.cjs'), /'document-import\.js'[^\n]*'vendor'/);
  const drawing = read('drawing.html');
  assert.ok(drawing.includes('<script src="document-import.js" defer></script>'));
  assert.ok(drawing.indexOf('src="document-import.js"') < drawing.indexOf('src="app.js"'));
});
