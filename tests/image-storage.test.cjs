const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const crypto=require('node:crypto');
const source=fs.readFileSync(require.resolve('../device-storage.js'),'utf8');

test('autosave reuses immutable image bytes across edits, history and reopening',()=>{
  const files=new Map(),writes=[];
  let fail=true;
  const native={
    Read:key=>files.get(key),
    Write(key,value){
      if(fail)throw Error('Disk full');
      files.set(key,value);writes.push(key);
    }
  };
  function open(){
    const window={chrome:{webview:{hostObjects:{sync:{drawingStorage:native}}}}};
    vm.runInNewContext(source,{window,crypto});
    return window.DrawingStorage.images;
  }
  const images=open(),page={type:'image',id:'original',documentPage:true,src:'data:image/jpeg;base64,YWJj'};
  const undo=images.compact([page],false);
  assert.equal(writes.length,0);
  assert.equal(images.expand(undo)[0].src,page.src);
  assert.throws(()=>images.compact([page],true),/Disk full/);
  fail=false;
  const stored=images.compact([page,{...page,id:'copy'}],true);
  assert.equal(writes.length,1);
  assert.equal(stored[0].src,undefined);
  assert.equal(stored[0].imageRef,stored[1].imageRef);
  const reopened=open(),expanded=reopened.expand(stored);
  expanded[0].x=123;
  const edited=reopened.compact(expanded,true);
  assert.equal(writes.length,1);
  assert.equal(edited[0].x,123);
  assert.equal(expanded[1].src,page.src);
  assert.equal(open().expand([page])[0].src,page.src,'legacy inline page');
});
