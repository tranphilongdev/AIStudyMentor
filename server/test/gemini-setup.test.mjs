import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,writeFileSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {createServer} from 'node:http';
import {saveGeminiConfig,createGeminiSetupHandler} from '../gemini-setup-core.mjs';

function cleanup(directory){
 const resolved=path.resolve(directory);
 assert.equal(path.dirname(resolved),path.resolve(tmpdir()));
 assert.ok(path.basename(resolved).startsWith('mentor-gemini-'));
 rmSync(resolved,{recursive:true});
}

test('Gemini setup updates only provider fields and preserves existing server configuration',()=>{
 const directory=mkdtempSync(path.join(tmpdir(),'mentor-gemini-config-'));const file=path.join(directory,'.env.local');
 try{
  writeFileSync(file,'OPENAI_API_KEY=EXISTING_TEST_VALUE\nMENTOR_AI_PROVIDER=openai\nGEMINI_API_KEY=OLD_TEST_VALUE\n');
  saveGeminiConfig(file,'NEW_FAKE_GEMINI_KEY_FOR_TESTS');const result=readFileSync(file,'utf8');
  assert.ok(result.includes('OPENAI_API_KEY=EXISTING_TEST_VALUE'));assert.ok(result.includes('MENTOR_AI_PROVIDER=gemini'));assert.ok(result.includes('GEMINI_MODEL=gemini-3.5-flash-lite'));assert.equal(result.match(/GEMINI_API_KEY=/g).length,1);
  assert.throws(()=>saveGeminiConfig(file,'bad\nINJECTED=value'));assert.equal(readFileSync(file,'utf8'),result);
 }finally{cleanup(directory);}
});
test('Gemini setup rejects cross-origin/CSRF requests and never renders the saved key',async()=>{
 const directory=mkdtempSync(path.join(tmpdir(),'mentor-gemini-http-'));const file=path.join(directory,'.env.local');
 let handler;const server=createServer((req,res)=>handler(req,res));await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const origin=`http://127.0.0.1:${server.address().port}`;const token='unit-test-token';handler=createGeminiSetupHandler({file,token,origin});
 const url=`${origin}/setup/${token}`,key='FAKE_PRIVATE_KEY_FOR_FORM_TEST';
 const post=(source,csrf=token)=>fetch(url,{method:'POST',headers:{Origin:source,'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({apiKey:key,csrf})});
 try{
  const page=await fetch(url);assert.equal(page.headers.get('Referrer-Policy'),'same-origin');
  assert.equal((await fetch(`${origin}/setup/wrong`)).status,404);assert.equal((await post('https://unrelated.example')).status,403);assert.equal((await post(origin,'wrong')).status,403);
  const response=await post(origin);assert.equal(response.status,200);assert.ok(!(await response.text()).includes(key));assert.ok(!(await (await fetch(url)).text()).includes(key));assert.ok(readFileSync(file,'utf8').includes(key));assert.equal((await post(origin)).status,409);
 }finally{server.closeAllConnections();await new Promise(resolve=>server.close(resolve));cleanup(directory);}
});
