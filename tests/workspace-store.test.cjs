const {test} = require('node:test');
const assert = require('node:assert/strict');
const Store = require('../workspace-store.js');
function setup() {
  const values = new Map();
  const storage = {getItem:key=>values.get(key)||null,setItem:(key,value)=>values.set(key,value)};
  return {storage,store:new Store(storage)};
}
const scene = (text='original') => ({elements:[{type:'text',text,x:0,y:0}],background:'#ffffff',name:'Notes',view:{x:15,y:30,zoom:1.2}});
test('boards remain separate and the active board survives reopening',()=>{
  const {storage,store}=setup();store.create(scene(),'First');const first=store.current().id;
  store.create(scene('second'),'Second');const second=store.current().id;
  const reopened=new Store(storage);assert.equal(reopened.current().id,second);
  assert.equal(reopened.open(first).elements[0].text,'original');
  assert.equal(reopened.open(second).elements[0].text,'second');
  assert.deepEqual(reopened.read().scene.view,{x:15,y:30,zoom:1.2});
});
test('renaming and folders persist and search matches both names and folders',()=>{
  const {storage,store}=setup();store.create(scene(),'First');
  store.organize('Design ideas','Work');store.create(scene(),'Weekend','Home');
  const reopened=new Store(storage);
  assert.equal(reopened.list('DESIGN')[0].name,'Design ideas');
  assert.equal(reopened.list('work')[0].folder,'Work');
  assert.deepEqual(reopened.list('','Home').map(b=>b.name),['Weekend']);
  assert.equal(reopened.list('missing').length,0);
});
test('duplicating a board preserves the original and creates an independent editable copy',()=>{
  const {store}=setup();store.create(scene(),'First','Projects');const first=store.current().id;
  const copy=store.duplicate(first);copy.elements[0].text='changed';store.save(copy);
  assert.equal(store.current().folder,'Projects');assert.equal(store.current().name,'First (copy)');
  assert.equal(store.open(first).elements[0].text,'original');assert.equal(store.list().length,2);
});
test('restoring a version preserves current work as a recoverable version',()=>{
  const {storage,store}=setup();store.create(scene(),'Notes');store.checkpoint(scene());
  store.save(scene('new work'));store.restore(0,scene('new work'));
  assert.equal(store.read().scene.elements[0].text,'original');
  const reopened=new Store(storage);
  assert(reopened.history().some(v=>v.scene.elements[0].text==='new work'));
  const newer=reopened.history().findIndex(v=>v.scene.elements[0].text==='new work');
  reopened.restore(newer,reopened.read().scene);
  assert.equal(reopened.read().scene.elements[0].text,'new work');
});
test('history retains earlier versions and repeated saves do not make duplicates',()=>{
  const {store}=setup();store.create(scene(),'Notes');
  for(let i=0;i<28;i++)store.checkpoint(scene('edit '+i));
  assert.equal(store.history().length,29);
  const count=store.history().length;store.checkpoint(scene('edit 27'));
  assert.equal(store.history().length,count);
  assert.equal(store.history()[0].scene.elements[0].text,'edit 27');
});
test('storage exhaustion does not switch away from the current board or corrupt it',()=>{
  const {storage,store}=setup();store.create(scene(),'First');const first=store.current().id;
  const set=storage.setItem;storage.setItem=()=>{throw new Error('Quota exceeded');};
  assert.throws(()=>store.create(scene('new'),'Second'),/Quota/);
  assert.equal(store.current().id,first);assert.equal(store.read().scene.elements[0].text,'original');
  storage.setItem=set;assert.equal(new Store(storage).list().length,1);
});
// Browser storage: a fixed number of characters shared by every key.
function limited(quota) {
  const {storage}=setup(), values=new Map();
  storage.getItem=key=>values.get(key)??null;
  storage.setItem=(key,value)=>{
    let used=value.length;for(const [k,v] of values)if(k!==key)used+=v.length;
    if(used>quota)throw Error('Quota exceeded');
    values.set(key,value);
  };
  return storage;
}
test('full browser storage drops the oldest versions and keeps saving the drawing',()=>{
  const store=new Store(limited(12000));
  store.create(scene('start'),'Notes');
  for(let i=0;i<60;i++)store.checkpoint(scene('edit '+i+' '+'x'.repeat(500)));
  assert.match(store.readScene().elements[0].text,/^edit 59 /);
  const history=store.history().map(v=>v.scene.elements[0].text.split(' ')[1]);
  assert.equal(history[0],'59');assert.ok(history.length>3&&history.length<60);
});
test('a new board can use room held by the history of another board',()=>{
  const store=new Store(limited(12000));
  store.create(scene('start'),'Old');const old=store.current().id;
  for(let i=0;i<12;i++)store.checkpoint(scene('edit '+i+' '+'x'.repeat(500)));
  store.create(scene('y'.repeat(6000)),'New');
  assert.equal(store.readScene().elements[0].text.length,6000);
  assert.match(store.readScene(old).elements[0].text,/^edit 11 /);
});
test('a drawing too large for the device fails without costing any history',()=>{
  const store=new Store(limited(12000));
  store.create(scene('start'),'Old');const old=store.current().id;
  for(let i=0;i<5;i++)store.checkpoint(scene('edit '+i));
  const kept=store.history().length;
  assert.throws(()=>store.create(scene('y'.repeat(20000)),'Huge'),/Quota/);
  assert.equal(store.current().id,old);assert.equal(store.history().length,kept);
});
test('boards made in two open windows are all listed',()=>{
  const {storage,store}=setup();store.create(scene(),'First');
  const other=new Store(storage);
  store.create(scene(),'Window one');other.create(scene(),'Window two');
  store.save(scene('edited'));
  assert.deepEqual(new Store(storage).list().map(b=>b.name).sort(),['First','Notes','Window two']);
});
test('editing one board in two windows keeps the overwritten drawing in history',()=>{
  const {storage,store}=setup();store.create(scene(),'Notes');store.checkpoint(scene());
  const other=new Store(storage),now=Date.now;
  try{
    Date.now=()=>now()+50;store.save(scene('from window one'));
    Date.now=()=>now()+90;other.save(scene('from window two'));
  }finally{Date.now=now;}
  assert.equal(other.readScene().elements[0].text,'from window two');
  assert.ok(other.history().some(v=>v.scene.elements[0].text==='from window one'));
});
test('missing boards are rejected without changing the active board',()=>{
  const {store}=setup();store.create(scene(),'First');const first=store.current().id;
  assert.throws(()=>store.open('missing'),/not found/);assert.equal(store.current().id,first);
});
test('reloading with new element IDs and normalized property order does not consume history',()=>{
  const {store}=setup();
  const initial={elements:[{id:'s1',type:'rectangle',x:1,y:2,w:100,h:50}],background:'#ffffff',name:'Notes'};
  store.create(initial,'Notes');store.checkpoint(initial);
  const reloaded={...initial,elements:[{h:50,w:100,y:2,x:1,type:'rectangle',id:'s2',text:''}]};
  store.save(reloaded,true);store.checkpoint(reloaded);
  assert.equal(store.history().length,1);
});

test('native autosave keeps legacy history readable and leaves archived scenes off the hot path',()=>{
  const {store,storage}=setup();
  store.create(scene(),'Notes');
  for(let i=0;i<21;i++)store.checkpoint(scene('version '+i));
  const expected=store.history();
  storage.separateHistory=true;
  store.save(store.readScene());
  assert.deepEqual(new Store(storage).history(),expected);
  const get=storage.getItem,set=storage.setItem,access=[];
  storage.getItem=key=>{access.push(key);return get(key);};
  storage.setItem=(key,value)=>{access.push(key);set(key,value);};
  assert.deepEqual(store.historySummaries(),expected.map(v=>({at:v.at,count:v.scene.elements.length,name:v.scene.name})));
  store.save(scene('next stroke'));
  assert.ok(access.every(key=>!key.includes(':history:')));
  const key=store.key(store.current().id);
  storage.setItem=(k,value)=>{if(k===key)throw Error('Disk full');set(k,value);};
  assert.throws(()=>store.save(scene('next edit'),true),/Disk full/);
  assert.deepEqual(new Store(storage).history(),expected);
  assert.deepEqual(store.readScene(),scene('next stroke'));
  storage.setItem=set;
  store.save(scene('next edit'),true);
  assert.deepEqual(store.history()[0].scene,scene('next stroke'));
  assert.equal(store.history().length,expected.length+1);
});
test('a picture is stored once per board however many versions keep it',()=>{
  const {storage,store}=setup();
  const src='data:image/webp;base64,'+'A'.repeat(5000);
  const page=(note)=>({elements:[{type:'image',src,x:0,y:0,w:640,h:905},{type:'text',text:note,x:0,y:0}],background:'#ffffff',name:'Lesson',view:{x:0,y:0,zoom:1}});
  store.create(page('one'),'Lesson');const id=store.current().id;
  store.checkpoint(page('two'));store.checkpoint(page('three'));store.checkpoint(page('four'));
  const raw=storage.getItem(store.key(id));
  assert.equal(raw.split(src).length-1,1);
  assert.ok(JSON.parse(raw).versions.length>=2);
  const reopened=new Store(storage);
  assert.equal(reopened.readScene(id).elements[0].src,src);
  assert.ok(reopened.history().every(version=>version.scene.elements[0].src===src));
  assert.equal(reopened.duplicate(id).elements[0].src,src);
  assert.equal(reopened.organize('Renamed','Science'),'Renamed');
  assert.equal(reopened.readScene(reopened.current().id).elements[0].src,src);
});
test('boards saved before pictures were shared still open',()=>{
  const {storage,store}=setup();
  const src='data:image/png;base64,'+'B'.repeat(200);
  store.create(scene(),'Old');const id=store.current().id;
  const old={scene:{elements:[{type:'image',src,x:0,y:0}],background:'#ffffff',name:'Old'},versions:[{at:1,scene:{elements:[{type:'image',src,x:5,y:5}],background:'#ffffff',name:'Old'}}]};
  storage.setItem(store.key(id),JSON.stringify(old));
  assert.equal(store.readScene(id).elements[0].src,src);
  assert.equal(store.history()[0].scene.elements[0].src,src);
});
