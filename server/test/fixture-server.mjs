// UI QA ONLY: explicitly labelled responses, separate port, actual Firebase auth, no API key/provider.
import {createRequire} from 'node:module';import {readFileSync} from 'node:fs';import {createServer} from 'node:http';
import {createChatEngine,ChatError} from '../chat-core.mjs';import {createChatHandler} from '../http-handler.mjs';
const require=createRequire(new URL('../package.json',import.meta.url));
const projectId='application-development-f2577';require('firebase-admin/app').initializeApp({projectId});
const allowed=JSON.parse(readFileSync(new URL('../../.local/qa/cloud-qa-account.json',import.meta.url),'utf8')).uid;
const engine=createChatEngine({verify:async token=>{const user=await require('firebase-admin/auth').getAuth().verifyIdToken(token);if(user.uid!==allowed)throw new ChatError(403,'TEST_ONLY','Tài khoản không thuộc ca kiểm thử.');return user.uid;},profile:async()=>({}),provider:async data=>({requestId:data.requestId,text:`MÔ PHỎNG KIỂM THỬ UI — không phải phản hồi AI thật. Đã nhận ${data.messages.length} lượt và ${data.messages.filter(m=>m.image).length} ảnh. Câu hỏi cuối: ${data.messages.at(-1).text||'(chỉ ảnh)'}`})});
createServer(createChatHandler(engine,{ok:true,fixtureOnly:true})).listen(8788,'127.0.0.1',()=>console.log('UI fixture server 127.0.0.1:8788; not a real AI provider'));
