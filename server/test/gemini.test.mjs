import test from 'node:test';
import assert from 'node:assert/strict';
import {geminiContents,createAiProvider} from '../ai-provider.mjs';
import {loadAiConfig,parseEnv} from '../ai-config.mjs';
import {safeError} from '../chat-core.mjs';

const config={provider:'gemini',model:'gemini-3.5-flash-lite',key:'FAKE_KEY_FOR_UNIT_TESTS_ONLY'};
const data={requestId:'test-request',messages:[{role:'user',text:'Tính 2+2'}]};
const success={candidates:[{finishReason:'STOP',content:{parts:[{text:'internal thought',thought:true},{text:'4'}]}}],usageMetadata:{promptTokenCount:7,candidatesTokenCount:1}};

test('Gemini maps assistant history and image-only input without losing image MIME',()=>{
 const image={mime:'image/png',base64:'TEST_IMAGE_DATA'};
 const result=geminiContents([{role:'user',text:'Đề bài',image},{role:'assistant',text:'Lời giải'},{role:'user',text:'',image}]);
 assert.equal(result[1].role,'model');assert.deepEqual(result[0].parts[1],{inlineData:{mimeType:'image/png',data:'TEST_IMAGE_DATA'}});assert.equal(result[2].parts.length,1);
});
test('Gemini sends key only in header, preserves instructions and excludes thought content',async()=>{
 let calls=0;
 const provider=createAiProvider(config,{fetchImpl:async(url,options)=>{
  calls++;assert.ok(!url.includes(config.key));assert.equal(options.headers['x-goog-api-key'],config.key);assert.equal(options.redirect,'error');
  const body=JSON.parse(options.body);assert.ok(body.systemInstruction.parts[0].text.includes('Việt'));assert.equal(body.contents[0].role,'user');assert.ok(!options.body.includes(config.key));
  return new Response(JSON.stringify(success));
 }});
 const result=await provider(data,{});assert.equal(calls,1);assert.equal(result.text,'4');assert.equal(result.provider,'gemini');assert.equal(result.usage.inputTokens,7);
});
test('Gemini quota/auth errors are distinct and never expose a raw provider response',async()=>{
 for(const [status,code] of [[429,'AI_RATE_LIMIT'],[403,'AI_KEY_INVALID'],[404,'AI_MODEL_UNAVAILABLE'],[400,'AI_INPUT_REJECTED'],[500,'AI_UNAVAILABLE']]){
  let calls=0;const provider=createAiProvider(config,{fetchImpl:async()=>{calls++;return new Response(config.key,{status});}});
  await assert.rejects(provider(data,{}),error=>{assert.equal(safeError(error).code,code);assert.ok(!JSON.stringify(safeError(error)).includes(config.key));return true;});assert.equal(calls,1);
 }
});
test('Gemini rejects blocked, truncated and empty replies instead of claiming success',async()=>{
 for(const response of [{promptFeedback:{blockReason:'SAFETY'}},{candidates:[{finishReason:'MAX_TOKENS',content:{parts:[{text:'partial'}]}}]},{candidates:[{finishReason:'STOP',content:{parts:[]}}]}]){
  const provider=createAiProvider(config,{fetchImpl:async()=>new Response(JSON.stringify(response))});await assert.rejects(provider(data,{}));
 }
});
test('Vietnamese output keeps accents in NFC and normalizes line endings',async()=>{
 const response={candidates:[{finishReason:'STOP',content:{parts:[{text:'  Bước 1: Cộng các chữ số.\r\nKết quả: 246.  '}]}}]};
 const provider=createAiProvider(config,{fetchImpl:async()=>new Response(JSON.stringify(response))});
 const result=await provider(data,{});
 assert.equal(result.text,'Bước 1: Cộng các chữ số.\nKết quả: 246.');
});
test('Gemini missing key does not send a request and network errors remain redacted',async()=>{
 let called=false;const missing=createAiProvider({...config,key:null},{fetchImpl:async()=>{called=true;}});await assert.rejects(missing(data,{}),e=>e.code==='AI_KEY_INVALID');assert.equal(called,false);
 for(const name of ['TimeoutError','TypeError']){const provider=createAiProvider(config,{fetchImpl:async()=>{throw Object.assign(new Error(config.key),{name});}});await assert.rejects(provider(data,{}),e=>!e.message.includes(config.key));}
});
test('AI configuration defaults to Gemini and honors explicit environment/provider choice',()=>{
 assert.deepEqual(parseEnv('GEMINI_MODEL="gemini-3.5-flash-lite"\n# ignored\nexport GEMINI_API_KEY=FAKE'),{GEMINI_MODEL:'gemini-3.5-flash-lite',GEMINI_API_KEY:'FAKE'});
 const missing=new URL('./nonexistent.env',import.meta.url);
 assert.equal(loadAiConfig({env:{},file:missing}).provider,'gemini');
 assert.equal(loadAiConfig({env:{MENTOR_AI_PROVIDER:'openai',OPENAI_MODEL:'gpt-5.4-mini',OPENAI_API_KEY:'FAKE'},file:missing}).provider,'openai');
 assert.throws(()=>loadAiConfig({env:{MENTOR_AI_PROVIDER:'other'},file:missing}));
 assert.throws(()=>loadAiConfig({env:{GEMINI_MODEL:'../untrusted/model'},file:missing}));
});
