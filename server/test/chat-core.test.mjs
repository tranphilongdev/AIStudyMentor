import test from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {chatSchema,createChatEngine,ChatError,safeError,responseInput} from '../chat-core.mjs';
const payload=()=>({requestId:randomUUID(),conversationId:randomUUID(),messages:[{role:'user',text:'Tính 2 + 2'}]});
const image={mime:'image/jpeg',base64:Buffer.from([255,216,255,217]).toString('base64')};
test('chat validates image-only, empty text, image MIME/header, context and forged fields',()=>{
 const p=payload();assert.ok(chatSchema.safeParse({...p,messages:[{role:'user',text:'',image}]}).success);
 for(const value of [{...p,uid:'forged'},{...p,messages:[{role:'user',text:''}]},{...p,messages:[{role:'assistant',text:'fake last'}]},{...p,messages:[{role:'user',text:'',image:{...image,mime:'image/png'}}]},{...p,messages:Array(14).fill({role:'user',text:'x'})},{...p,messages:Array(5).fill({role:'user',text:'x'.repeat(8000)})}])assert.equal(chatSchema.safeParse(value).success,false);
});
test('provider input keeps multi-turn roles and historical/current images',()=>{
 const input=responseInput([{role:'user',text:'Đề bài',image},{role:'assistant',text:'Lời giải trước'},{role:'user',text:'Giải thích bước hai',image}]);
 assert.equal(input.length,3);assert.equal(input[1].role,'assistant');assert.equal(input[1].content,'Lời giải trước');assert.equal(input[0].content[1].type,'input_image');assert.equal(input[2].content[0].text,'Giải thích bước hai');
});
test('concurrent request replay calls provider once; owner and payload are isolated',async()=>{
 let calls=0;const engine=createChatEngine({verify:async token=>token,profile:async uid=>({uid}),provider:async(d,p)=>{calls++;await new Promise(r=>setTimeout(r,10));return {text:p.uid}}});const p=payload();
 const values=await Promise.all(Array.from({length:12},()=>engine('owner-a',p)));assert.equal(calls,1);assert.ok(values.every(v=>v.text==='owner-a'));
 await assert.rejects(engine('owner-a',{...p,messages:[{role:'user',text:'different'}]}),e=>e.status===409);
 assert.equal((await engine('owner-b',p)).text,'owner-b');assert.equal(calls,2);
});
test('authentication/profile errors never call AI and raw provider errors are not exposed',async()=>{
 let calls=0;const engine=createChatEngine({verify:async()=>{throw new ChatError(401,'UNAUTHENTICATED','Đăng nhập lại')},profile:async()=>({}),provider:async()=>{calls++}});
 await assert.rejects(engine('bad',payload()));assert.equal(calls,0);
 const safe=safeError(new Error('SECRET raw backend exception'));assert.equal(JSON.stringify(safe).includes('SECRET'),false);
 assert.equal(safeError({status:429,code:'credit_balance_exhausted'}).code,'AI_BUDGET_EXHAUSTED');
});
test('uncertain provider failure stays replay-safe, manual retry after no-credit failure can recover',async()=>{
 let calls=0,mode='timeout';const p=payload();const engine=createChatEngine({verify:async()=> 'owner',profile:async()=>({}),provider:async()=>{calls++;if(mode==='timeout')throw new Error('unknown outcome');if(mode==='credits')throw {status:429,code:'credit_balance_exhausted'};return {text:'recovered'}}});
 await assert.rejects(engine('token',p));await assert.rejects(engine('token',p));assert.equal(calls,1);
 mode='credits';const next=payload();await assert.rejects(engine('token',next));mode='ok';assert.equal((await engine('token',next)).text,'recovered');assert.equal(calls,3);
});
test('per-user rate limit resets and successful replay does not spend another admission',async()=>{
 let now=1000,calls=0;const engine=createChatEngine({now:()=>now,verify:async t=>t,profile:async()=>({}),provider:async()=>{calls++;return {text:'fixture'}}});const first=payload();await engine('a',first);for(let i=0;i<5;i++)await engine('a',payload());await engine('a',first);await assert.rejects(engine('a',payload()),e=>e.code==='TOO_MANY_REQUESTS');now+=61000;await engine('a',payload());assert.equal(calls,7);
});
