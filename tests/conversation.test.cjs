const {test}=require('node:test'),assert=require('node:assert/strict');
const Workspace=require('../workspace-store.js'),Store=require('../teacher-store.js'),Core=require('../teacher-core.js');
const {handle,tools}=require('../teacher-bridge/server.cjs');
const Classroom=require('../teacher-classroom.js');
const storage=()=>{const map=new Map();return {getItem:k=>map.get(k)||null,setItem:(k,v)=>map.set(k,v)};};
const scene={elements:[],background:'#ffffff'};
test('chat keys survive reopening and never follow the current board or duplicate',()=>{
  const memory=storage(),w=new Workspace(memory);w.create(scene,'A');const a=w.current().id;w.bindConversation('chat-a');
  w.create(scene,'B');const b=w.current().id;w.bindConversation('chat-b');
  const restored=new Workspace(memory);assert.equal(restored.conversation('chat-a').id,a);assert.equal(restored.conversation('chat-b').id,b);
  assert.throws(()=>restored.bindConversation('chat-a'),/already/);assert.equal(restored.current().id,b);
  restored.duplicate(a);assert.equal(restored.current().conversationId,undefined);assert.equal(restored.conversation('chat-a').id,a);
  assert.throws(()=>restored.bindConversation('bad key'),/Invalid/);
});
test('a selected question stays bounded across 10 and 100 objects and excludes drafts',()=>{
  function payload(n){
    const elements=Array.from({length:n},(_,i)=>({id:'label_'+i,type:'text',text:'Count the cycles.',x:30,y:200*i,w:190,h:20,fontSize:18}));
    const context=Classroom.reference(elements,new Set(['label_0']));
    const turns=[{id:'q',kind:'question',text:'Why here?',step:1,context}];
    return Classroom.sceneForRead({elements},turns,{1:{draft:'private draft'}},1,{});
  }
  const small=payload(10),large=payload(100);
  assert.deepEqual(small.studentTurn,large.studentTurn);
  assert.equal(JSON.stringify(large).length-JSON.stringify(small).length,1);
  assert.equal(large.board.elements.length,0);
  assert.deepEqual(large.responses,{});
  assert.ok(!JSON.stringify(large).includes('private draft'));
});
test('questions and responses persist independently with their saved lesson',()=>{
  const memory=storage(),s=new Store(memory),question={prompt:'Predict what changes.',hint:'Look at the arrow.'};
  const lesson=Core.compile({title:'Practice',steps:[{caption:'Your turn',actions:[],question}]}).lesson;
  s.save('a',lesson,1,true,[],1,{1:{answer:'It moves right.',submittedAt:'2026-11-14',hintUsed:true}});
  s.save('b',{title:'Other',steps:[]},0,false,[]);
  assert.deepEqual(new Store(memory).read('a').lesson.steps[0].question,question);
  assert.equal(new Store(memory).read('a').responses[1].answer,'It moves right.');assert.deepEqual(s.read('b').responses,{});
  assert.throws(()=>Core.compile({title:'Bad',steps:[{caption:'',actions:[],question:{prompt:''}}]}),/prompt/);
});
test('MCP never reads or mutates an arbitrary current board without chat identity',async()=>{
  const call=(name,args={})=>handle({jsonrpc:'2.0',id:1,method:'tools/call',params:{name,arguments:args}});
  const read=await call('teacher_read');assert.equal(JSON.parse(read.result.content[0].text).needsConversation,true);
  for(const name of ['teacher_step','teacher_control','teacher_snapshot']){
    assert.ok(tools.find(t=>t.name===name).inputSchema.required.includes('conversationId'));
    assert.equal((await call(name)).result.isError,true);
  }
});
